package com.gymnote.app.metrics

import com.gymnote.app.data.Exercise
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.data.isTimedHold
import com.gymnote.app.training.planKey
import com.gymnote.app.training.storedProgressionPlan
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

internal object GrowthRules {
    val weeks = listOf(4, 8, 12)
    const val phaseSessions = 2
    const val plateauSessions = 6
    const val plateauDays = 28L
    const val loadChange = .025
    const val estimateChange = .03
    const val minimumKgChange = .5
    const val repChange = 1.0
    const val effortChange = 1.0
    const val estimateMaxReps = 10
    const val estimateMinRpe = 8.0
    const val lighterPlan = .9
}

internal enum class GrowthStatus { Growing, Stable, Plateau, Declining, Insufficient }
internal enum class GrowthMetric { Load, Reps, Estimate, Effort, Sets, Volume }

internal data class GrowthSession(
    val date: LocalDate,
    val workout: Workout,
    val movement: WorkoutExercise,
    val sets: List<Lift>,
    val planned: Int,
    val goalChanged: Boolean,
    val context: GrowthContext,
    val peak: Lift,
    val estimate: Double?,
    val maxReps: Map<Long, Int>,
    val efforts: Map<Pair<Long, Int>, Double>,
) {
    val load get() = peak.kg ?: 0.0
    val peakReps get() = peak.set.reps!!
    val volume get() = sets.sumOf { it.volume }.takeIf { movement.weightMode == "external" }
    val complete get() = sets.size == planned && !goalChanged
    val plannedKg = sets.mapNotNull { it.set.plannedWeightMg }.maxOrNull()?.div(1_000_000.0)
}

internal data class GrowthContext(
    val routine: String?,
    val groupedWith: List<List<String>>,
    val roles: List<List<Pair<String, IntRange?>>>,
    val positions: List<Int>,
)

internal data class GrowthReport(
    val latest: GrowthSession,
    val previous: GrowthSession?,
    val sessionCount: Int,
    val comparable: List<GrowthSession>,
    val status: GrowthStatus,
    val trends: Map<GrowthMetric, Int>,
    val repLoad: Long?,
    val effortLoad: Pair<Long, Int>?,
    val conditionsChanged: Boolean,
) {
    fun values(metric: GrowthMetric): List<Pair<LocalDate, Double>> = comparable.mapNotNull { session ->
        val value = when (metric) {
            GrowthMetric.Load -> session.load
            GrowthMetric.Reps -> session.maxReps[repLoad]?.toDouble()
            GrowthMetric.Estimate -> session.estimate
            GrowthMetric.Effort -> session.efforts[effortLoad]
            GrowthMetric.Sets -> session.sets.size.toDouble()
            GrowthMetric.Volume -> session.volume
        }
        value?.let { session.date to it }
    }
}

private val stretchName = Regex("\\bstretch(?:ing)?\\b", RegexOption.IGNORE_CASE)

internal fun growthReports(
    workouts: List<Workout>, instances: List<WorkoutExercise>, sets: List<WorkoutSet>, catalog: List<Exercise>,
    from: LocalDate, to: LocalDate, place: String, byGym: Boolean, formula: String,
    snapshots: Map<String, String> = emptyMap(),
): List<GrowthReport> {
    val excluded = catalog.asSequence().filter { exercise ->
        exercise.category.contains("유산소") || exercise.category.contains("스트레칭") ||
            exercise.category.equals("cardio", true) || exercise.category.equals("stretching", true) ||
            exercise.nameKo.contains("스트레칭") || stretchName.containsMatchIn(exercise.nameEn)
    }.map { it.id }.toSet()
    val datedWorkouts = workouts.mapNotNull { workout ->
        if (workout.status != "FINISHED" || workout.deletedAt != null || (place.isNotBlank() && workout.gymId != place)) null
        else dateOrNull(workout.date)?.takeIf { it in from..to }?.let { workout to it }
    }
    if (datedWorkouts.isEmpty()) return emptyList()
    val workoutIds = datedWorkouts.mapTo(hashSetOf()) { it.first.id }
    val periodItems = instances.filter { it.workoutId in workoutIds }
    val periodIds = periodItems.mapTo(hashSetOf()) { it.id }
    val movements = periodItems.groupBy { it.workoutId }
    val regular = sets.asSequence().filter { it.instanceId in periodIds && it.type == "일반" }.groupBy { it.instanceId }
    val sessions = datedWorkouts.flatMap { (workout, date) ->
        val items = movements[workout.id].orEmpty().sortedBy { it.position }
        items.filter { item ->
            item.exerciseId !in excluded && !item.isTimedHold &&
                item.weightMode in setOf("external", "bodyweight", "assisted")
        }.groupBy { it.exerciseId to it.weightMode }.values.mapNotNull { sameExercise ->
            val item = sameExercise.first()
            val planned = sameExercise.map { instance -> regular[instance.id].orEmpty().sortedBy { it.position } }
            val goals = sameExercise.map { instance -> storedProgressionPlan(snapshots[planKey(instance)], instance.exerciseId) }
            val valid = sameExercise.zip(planned).flatMap { (instance, rows) ->
                rows.filter { row ->
                    row.done && (row.reps ?: 0) > 0 && if (item.weightMode == "bodyweight")
                        (row.weightMg ?: 0L) >= 0 else (row.weightMg ?: 0L) > 0
                }.map { Lift(workout, instance, it) }
            }
            val assisted = item.weightMode == "assisted"
            val peak = valid.maxWithOrNull(compareBy<Lift> { lift -> (lift.kg ?: 0.0) * if (assisted) -1 else 1 }
                .thenBy { it.set.reps }) ?: return@mapNotNull null
            val context = GrowthContext(workout.routineId,
                sameExercise.map { instance ->
                    items.filter { other -> instance.groupId != null && instance.groupId == other.groupId && other.id != instance.id }
                        .map { it.exerciseId + "/" + it.weightMode }
                },
                planned.zip(goals).map { (rows, goal) ->
                    rows.map { row ->
                        val routine = workout.routineId != null
                        val range = goal?.target(row, routine)?.reps ?: row.plannedReps
                            ?.takeIf { routine && it > 0 }?.let { it..it }
                        row.grip to range
                    }
                }, sameExercise.map { it.position })
            val estimates = if (item.weightMode == "external") valid.asSequence()
                .filter { (it.set.reps ?: 0) <= GrowthRules.estimateMaxReps && (it.set.rpe ?: GrowthRules.estimateMinRpe) >= GrowthRules.estimateMinRpe }
                .mapNotNull { it.estimatedOneRm(formula) }.maxOrNull() else null
            val reps = valid.groupBy { it.set.weightMg ?: 0L }.mapValues { (_, rows) -> rows.maxOf { it.set.reps!! } }
            val efforts = valid.filter { it.set.rpe?.let { value -> value in 1.0..10.0 } == true }
                .groupBy { (it.set.weightMg ?: 0L) to it.set.reps!! }
                .mapValues { (_, rows) -> rows.mapNotNull { it.set.rpe }.average() }
            val expected = planned.zip(goals).sumOf { (rows, goal) ->
                maxOf(rows.size, goal?.expected ?: 0, goal?.count ?: 0)
            }
            GrowthSession(date, workout, item, valid, expected, goals.any { it?.changedAfterCompletion == true },
                context, peak, estimates, reps, efforts)
        }
    }
    return sessions.groupBy { it.movement.exerciseId }.values.map { all ->
        val ordered = all.sortedWith(compareBy<GrowthSession> { it.date }
            .thenBy { it.workout.endedAt ?: it.workout.startedAt ?: it.workout.createdAt }.thenBy { it.workout.id })
        val latest = ordered.last()
        val matching = ordered.filter { session ->
            latest.movement.weightMode == session.movement.weightMode && (!byGym || latest.workout.gymId == session.workout.gymId)
        }
        analyzeGrowth(latest, matching)
    }.sortedWith(compareByDescending<GrowthReport> { it.latest.date }.thenBy { it.latest.movement.nameKo })
}

private fun analyzeGrowth(latest: GrowthSession, sessions: List<GrowthSession>): GrowthReport {
    val same = sessions.takeLastWhile { it.context == latest.context && it.complete }
    val before = same.take(GrowthRules.phaseSessions)
    val after = same.takeLast(GrowthRules.phaseSessions)
    val compare = before + after
    val enough = same.size >= GrowthRules.phaseSessions * 2
    val assisted = latest.movement.weightMode == "assisted"
    fun <T> common(keys: (GrowthSession) -> Set<T>): Set<T> =
        (if (enough) compare else same).map(keys).reduceOrNull { a, b -> a intersect b }.orEmpty()
    fun <T> available(keys: (GrowthSession) -> Set<T>): Set<T> = common(keys).ifEmpty {
        same.flatMap { keys(it) }.groupingBy { it }.eachCount().filterValues { it >= 2 }.keys
    }
    val repLoad = available { it.maxReps.keys }.let { if (assisted) it.minOrNull() else it.maxOrNull() }
    val effortLoad = available { it.efforts.keys }.maxWithOrNull(
        compareBy<Pair<Long, Int>> { if (assisted) -it.first else it.first }.thenBy { it.second })
    val trends = mutableMapOf<GrowthMetric, Int>()
    val fluctuating = mutableSetOf<GrowthMetric>()
    fun compare(metric: GrowthMetric, threshold: (Double) -> Double, value: (GrowthSession) -> Double?) {
        if (!enough) return
        val initial = before.mapNotNull(value)
        val recent = after.mapNotNull(value)
        if (initial.size != GrowthRules.phaseSessions || recent.size != GrowthRules.phaseSessions) return
        val first = initial.first()
        if (same.mapNotNull(value).any { abs(it - first) >= threshold(first) }) fluctuating += metric
        val differences = initial.flatMap { old -> recent.map { new ->
            if (abs(new - old) < threshold(old)) 0 else if (new > old) 1 else -1
        } }
        trends[metric] = when {
            differences.all { it == 1 } -> 1
            differences.all { it == -1 } -> -1
            differences.all { it == 0 } -> 0
            else -> 2
        }
    }

    if (compare.map { it.peakReps }.distinct().size == 1 && compare.any { it.load > 0 }) {
        compare(GrowthMetric.Load, { maxOf(GrowthRules.minimumKgChange, abs(it) * GrowthRules.loadChange) }) {
            if (assisted) -it.load else it.load
        }
    }
    compare(GrowthMetric.Reps, { GrowthRules.repChange }) { it.maxReps[repLoad]?.toDouble() }
    compare(GrowthMetric.Estimate, { maxOf(GrowthRules.minimumKgChange, it * GrowthRules.estimateChange) }) { it.estimate }
    compare(GrowthMetric.Effort, { GrowthRules.effortChange }) { it.efforts[effortLoad]?.let { value -> -value } }
    val performance = trends.filterKeys { it != GrowthMetric.Effort }.values
    val lowerPlan = latest.movement.weightMode == "external" && enough &&
        before.mapNotNull { it.plannedKg }.takeIf { it.size == GrowthRules.phaseSessions }?.minOrNull()?.let { earlyLoad ->
            earlyLoad > 0 && after.all { (it.plannedKg ?: Double.POSITIVE_INFINITY) <= earlyLoad * GrowthRules.lighterPlan }
        } == true
    val recordedLowerEffort = enough && before.mapNotNull { it.peak.set.rpe }
        .takeIf { it.size == GrowthRules.phaseSessions }?.minOrNull()?.let { early ->
            after.all { (it.peak.set.rpe ?: Double.POSITIVE_INFINITY) <= early - GrowthRules.effortChange }
        } == true
    val effortsBetter = trends[GrowthMetric.Effort] == 1
    val effortsWorse = trends[GrowthMetric.Effort] == -1
    val span = same.firstOrNull()?.let { ChronoUnit.DAYS.between(it.date, latest.date) } ?: 0L
    val status = when {
        lowerPlan || performance.isEmpty() -> GrowthStatus.Insufficient
        1 in performance && (-1 in performance || effortsWorse) -> GrowthStatus.Insufficient
        -1 in performance && (effortsBetter || recordedLowerEffort) -> GrowthStatus.Insufficient
        1 in performance -> GrowthStatus.Growing
        -1 in performance -> GrowthStatus.Declining
        performance.all { it == 0 } && fluctuating.isEmpty() && trends[GrowthMetric.Effort] in listOf(null, 0) &&
            same.size >= GrowthRules.plateauSessions && span >= GrowthRules.plateauDays -> GrowthStatus.Plateau
        else -> GrowthStatus.Stable
    }
    return GrowthReport(latest, sessions.dropLast(1).lastOrNull(), sessions.size, same,
        status, trends, repLoad, effortLoad, same.size < sessions.size || lowerPlan)
}
