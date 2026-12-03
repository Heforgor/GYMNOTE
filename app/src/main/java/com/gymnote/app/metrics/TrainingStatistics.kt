package com.gymnote.app.metrics

import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet

internal data class Lift(val workout: Workout, val movement: WorkoutExercise, val set: WorkoutSet) {
    val kg get() = set.weightMg?.div(1_000_000.0)
    val volume get() = (kg ?: 0.0) * (set.reps ?: 0)
    val key get() = movement.exerciseId + "/" + movement.weightMode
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
internal data class Achievement(val date: String, val name: String, val metric: String, val value: Double, val unit: String)
internal fun accomplishments(rows: List<Lift>, formula: String): List<Achievement> {
    val result = mutableListOf<Achievement>()
    val records = mutableMapOf<Pair<String, String>, Double>()
    fun record(key: String, metric: String, row: Lift, value: Double?, unit: String, name: String = row.movement.nameKo) {
        val k = key to metric
        if (value != null && value > 0 && value > (records[k] ?: 0.0)) {
            records[k] = value
            result.add(Achievement(row.workout.date, name, metric, value, unit))
        }
    }
    for ((_, daily) in rows.groupBy { it.workout.date }.toSortedMap()) {
        record("day", "하루 총 볼륨", daily.first(), daily.sumOf { it.volume }, "kg", "전체")
        for ((_, session) in daily.groupBy { it.workout.id }.values.sortedBy { it.first().workout.startedAt ?: it.first().workout.createdAt }.withIndex()) {
            for ((key, moves) in session.groupBy { it.key }) {
                val sample = moves.first()
                record(key, "종목 볼륨", sample, moves.sumOf { it.volume }, "kg")
                record(key, "최대 중량", sample, moves.mapNotNull { it.kg }.maxOrNull(), "kg")
                record(key, "예상 1RM", sample, moves.mapNotNull { FitnessMath.oneRm(it.kg ?: 0.0, it.set.reps ?: 0, formula) }.maxOrNull(), "kg")
                for ((mg, equal) in moves.groupBy { it.set.weightMg }) {
                    if (mg == null) continue
                    record(key, "${(mg / 1e6).fmt(3)}kg 최대 반복", sample, equal.mapNotNull { it.set.reps }.maxOrNull()?.toDouble(), "회")
                }
            }
        }
    }
    return result.asReversed()
}
