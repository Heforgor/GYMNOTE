package com.gymnote.app.metrics

import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutDetailRecord
import com.gymnote.app.data.WorkoutSet

internal data class Lift(val workout: Workout, val movement: WorkoutExercise, val set: WorkoutSet) {
    val kg get() = set.weightMg?.div(1_000_000.0)
    val volume get() = (kg ?: 0.0) * (set.reps ?: 0)
    val key get() = movement.exerciseId + "/" + movement.weightMode
    fun estimatedOneRm(formula: String): Double? = FitnessMath.oneRm(kg ?: 0.0, set.reps ?: 0, formula)
}
internal fun lifts(workouts: List<Workout>, instances: List<WorkoutExercise>, sets: List<WorkoutSet>,
                   warmup: Boolean, drop: Boolean): List<Lift> {
    val byWorkout = workouts.filter { it.status == "FINISHED" && it.deletedAt == null }.associateBy { it.id }
    val byInstance = instances.associateBy { it.id }
    return sets.mapNotNull {
        if (!it.done || (!warmup && it.type == "웜업") || (!drop && it.type == "드랍")) return@mapNotNull null
        val move = byInstance[it.instanceId] ?: return@mapNotNull null
        val workout = byWorkout[move.workoutId] ?: return@mapNotNull null
        Lift(workout, move, it)
    }
}
internal fun committedRecordLifts(
    snapshots: List<WorkoutDetailRecord>, warmup: Boolean, drop: Boolean, place: String = "",
): List<Lift> {
    val selected = snapshots.filter { place.isEmpty() || it.workout.gymId == place }
    val exercises = selected.flatMap { it.exercises }
    val sets = exercises.flatMap { it.sets }
        .sortedWith(compareBy<WorkoutSet> { it.instanceId }.thenBy { it.position }.thenBy { it.id })
    return lifts(selected.map { it.workout }, exercises.map { it.exercise }, sets, warmup, drop)
}

internal data class Achievement(
    val date: String, val movement: WorkoutExercise?, val kind: RecordKind,
    val value: Double, val weightMg: Long? = null
)

internal enum class RecordKind { DailyVolume, ExerciseVolume, MaximumWeight, EstimatedOneRm, Repetitions }
internal fun accomplishments(rows: List<Lift>, formula: String): List<Achievement> {
    val result = mutableListOf<Achievement>()
    val records = mutableMapOf<Triple<String, RecordKind, Long?>, Double>()
    fun record(key: String, kind: RecordKind, row: Lift, value: Double?, weightMg: Long? = null) {
        val k = Triple(key, kind, weightMg)
        if (value != null && value > 0 && value > (records[k] ?: 0.0)) {
            records[k] = value
            result.add(Achievement(row.workout.date, row.movement.takeUnless { kind == RecordKind.DailyVolume }, kind, value, weightMg))
        }
    }
    for ((_, daily) in rows.groupBy { it.workout.date }.toSortedMap()) {
        record("day", RecordKind.DailyVolume, daily.first(), daily.sumOf { it.volume })
        for (session in daily.groupBy { it.workout.id }.values.sortedBy { it.first().workout.startedAt ?: it.first().workout.createdAt }) {
            for ((key, moves) in session.groupBy { it.key }) {
                val sample = moves.first()
                record(key, RecordKind.ExerciseVolume, sample, moves.sumOf { it.volume })
                record(key, RecordKind.MaximumWeight, sample, moves.mapNotNull { it.kg }.maxOrNull())
                record(key, RecordKind.EstimatedOneRm, sample, moves.mapNotNull { it.estimatedOneRm(formula) }.maxOrNull())
                for ((mg, equal) in moves.groupBy { it.set.weightMg }) {
                    if (mg == null) continue
                    record(key, RecordKind.Repetitions, sample, equal.mapNotNull { it.set.reps }.maxOrNull()?.toDouble(), mg)
                }
            }
        }
    }
    return result.asReversed()
}
