package com.gymnote.app.training

import com.gymnote.app.data.GymDao
import com.gymnote.app.data.Setting
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet

private fun validRange(min: Int?, max: Int?) =
    if (min != null && max != null && min > 0 && max >= min) min..max else null

internal fun progressionDefault(options: Map<String, String>, exerciseId: String) = ProgressionPlan(
    exerciseId,
    enabled = options["overloadEnabled:$exerciseId"] != "false",
    reps = validRange(options["overloadMin:$exerciseId"]?.toIntOrNull(), options["overloadMax:$exerciseId"]?.toIntOrNull()),
    stepMg = options["stepMg:$exerciseId"]?.toLongOrNull()?.takeIf { it > 0 },
    count = options["overloadSets:$exerciseId"]?.toIntOrNull()?.takeIf { it > 0 },
)

internal fun planKey(item: WorkoutExercise) = "overloadPlan:${item.id}"

internal fun storedProgressionPlan(value: String?, exerciseId: String): ProgressionPlan? {
    val fields = value?.split('|') ?: return null
    if (fields.size !in 8..9 || fields[0] != "1" || fields[1] != exerciseId) return null
    val ends = fields[3].split(',')
    return ProgressionPlan(exerciseId, fields[2] == "true",
        validRange(ends.firstOrNull()?.toIntOrNull(), ends.getOrNull(1)?.toIntOrNull()),
        fields[4].toLongOrNull()?.takeIf { it > 0 }, fields[5].toIntOrNull()?.takeIf { it > 0 },
        fields[6].toIntOrNull()?.coerceAtLeast(0) ?: 0,
        fields[7].split(';').mapNotNull { entry ->
            val parts = entry.split(',')
            if (parts.size != 4 || parts[0].isBlank()) return@mapNotNull null
            parts[0] to SetProgressionTarget(validRange(parts[1].toIntOrNull(), parts[2].toIntOrNull()),
                parts[3].toLongOrNull()?.takeIf { it > 0 })
        }.toMap(), fields.getOrNull(8) == "true")
}

internal suspend fun GymDao.progressionPlan(item: WorkoutExercise): ProgressionPlan? =
    storedProgressionPlan(setting(planKey(item)), item.exerciseId)

internal suspend fun GymDao.progressionDefault(exerciseId: String): ProgressionPlan {
    val keys = listOf("overloadEnabled", "overloadMin", "overloadMax", "stepMg", "overloadSets")
        .map { "$it:$exerciseId" }
    val options = progressionSettings(keys).associate { it.key to it.value }
    return progressionDefault(options, exerciseId)
}

internal suspend fun GymDao.saveProgressionDefault(plan: ProgressionPlan) {
    val id = plan.exerciseId
    save(Setting("overloadEnabled:$id", plan.enabled.toString()))
    save(Setting("overloadMin:$id", plan.reps?.first?.toString().orEmpty()))
    save(Setting("overloadMax:$id", plan.reps?.last?.toString().orEmpty()))
    save(Setting("stepMg:$id", plan.stepMg?.toString().orEmpty()))
    save(Setting("overloadSets:$id", plan.count?.toString().orEmpty()))
}

internal suspend fun GymDao.saveProgressionPlan(item: WorkoutExercise, plan: ProgressionPlan) {
    val targets = plan.overrides.entries.joinToString(";") { (id, target) ->
        listOf(id, target.reps?.first, target.reps?.last, target.weightMg).joinToString(",") { it?.toString().orEmpty() }
    }
    val value = listOf("1", item.exerciseId, plan.enabled, "${plan.reps?.first ?: ""},${plan.reps?.last ?: ""}",
        plan.stepMg, plan.count, plan.expected, targets, plan.changedAfterCompletion).joinToString("|") { it?.toString().orEmpty() }
    save(Setting(planKey(item), value))
}

// Keep the largest planned shape of the actual session even if rows are removed or converted later.
internal suspend fun GymDao.trackProgressionPlan(workout: Workout, item: WorkoutExercise, rows: List<WorkoutSet>) {
    if (workout.status !in listOf("ACTIVE", "PAUSED") || item.weightMode != "external") return
    val existing = progressionPlan(item)
    val plan = existing ?: progressionDefault(item.exerciseId).let { defaults ->
        if (workout.routineId == null) defaults else defaults.copy(count = null)
    }
    if (!plan.enabled || plan.reps == null && plan.overrides.isEmpty() &&
        (workout.routineId == null || rows.none { (it.plannedReps ?: 0) > 0 })) return
    val expected = maxOf(plan.expected, rows.count(WorkoutSet::isProgressionSet))
    if (existing == null || expected != plan.expected) saveProgressionPlan(item, plan.copy(expected = expected))
}
