package com.gymnote.app.metrics

import androidx.room.withTransaction
import com.gymnote.app.data.BodyRecord
import com.gymnote.app.data.Goal
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import java.time.LocalDate

internal class GoalMonitor(
    private val db: GymDatabase,
    private val today: () -> LocalDate = LocalDate::now,
    private val now: () -> Long = System::currentTimeMillis
) {
    suspend fun observe(reached: suspend (List<Goal>) -> Unit) {
        db.invalidationTracker.createFlow("Goal", "Workout", "BodyRecord", "Setting")
            .conflate().collect {
                val changed = recordAchievements()
                if (changed.isNotEmpty()) reached(changed)
            }
    }

    suspend fun recordAchievements(): List<Goal> = db.withTransaction {
        val dao = db.dao()
        val day = today()
        val active = dao.goals().first().filter {
            it.achievedAt == null && !day.isBefore(dateOrNull(it.startDate) ?: LocalDate.MAX)
        }
        if (active.isEmpty()) return@withTransaction emptyList()
        val training = active.any { it.metric in trainingGoalTypes }
        val specificExercise = active.any { it.metric == "종목 중량" }
        val values = GoalInputs(
            workouts = if (training) dao.workouts().first() else emptyList(),
            exercises = if (specificExercise) dao.instances().first() else emptyList(),
            sets = if (specificExercise) dao.sets().first() else emptyList(),
            bodies = if (active.any { it.metric in bodyGoalTypes }) dao.bodies().first() else emptyList(),
            includeWarmup = specificExercise && dao.setting("includeWarmup") == "true",
            includeDrop = !specificExercise || dao.setting("includeDrop") != "false"
        )
        val timestamp = now()
        active.filter { goal ->
            progressFor(goal, values, day).achieved && dao.markGoalAchieved(goal.id, timestamp) == 1
        }.map { it.copy(achievedAt = timestamp) }
    }
}

private val trainingGoalTypes = setOf("주간 운동 횟수", "운동 시간 (분)", "종목 중량")
private val bodyGoalTypes = setOf("체중 이하", "체지방률 이하", "골격근량 이상")

internal data class GoalInputs(
    val workouts: List<Workout> = emptyList(),
    val exercises: List<WorkoutExercise> = emptyList(),
    val sets: List<WorkoutSet> = emptyList(),
    val bodies: List<BodyRecord> = emptyList(),
    val includeWarmup: Boolean = false,
    val includeDrop: Boolean = true
)

internal data class GoalProgress(val amount: Double? = null, val achieved: Boolean = false)

internal fun progressFor(goal: Goal, source: GoalInputs, today: LocalDate = LocalDate.now()): GoalProgress {
    val first = dateOrNull(goal.startDate) ?: return GoalProgress()
    val last = dateOrNull(goal.endDate) ?: return GoalProgress()
    if (today < first || first > last || !goal.target.isFinite() || goal.target <= 0) return GoalProgress()
    val period = first.toString()..minOf(last, today).toString()
    val sessions = if (goal.metric in trainingGoalTypes)
        source.workouts.filter { it.status == "FINISHED" && it.deletedAt == null && it.date in period }
    else emptyList()
    fun latestMeasurement(get: (BodyRecord) -> Double?): Double? =
        source.bodies.asSequence().filter { it.deletedAt == null && it.date in period && get(it) != null }
            .maxWithOrNull(compareBy<BodyRecord> { it.date }.thenBy { it.createdAt })?.let(get)
    val result = when (goal.metric) {
        "주간 운동 횟수" -> sessions.size.toDouble()
        "운동 시간 (분)" -> sessions.sumOf { it.elapsedMs } / 60_000.0
        "종목 중량" -> {
            val sessionIds = sessions.mapTo(hashSetOf()) { it.id }
            val items = source.exercises.asSequence().filter { it.workoutId in sessionIds && it.exerciseId == goal.scope }
                .map { it.id }.toSet()
            source.sets.asSequence().filter {
                it.done && it.instanceId in items && (source.includeWarmup || it.type != "웜업") &&
                    (source.includeDrop || it.type != "드랍")
            }.mapNotNull { it.weightMg?.div(1_000_000.0) }.maxOrNull()
        }
        "체중 이하" -> latestMeasurement(BodyRecord::weightKg)
        "체지방률 이하" -> latestMeasurement(BodyRecord::fatPercent)
        "골격근량 이상" -> latestMeasurement(BodyRecord::muscleKg)
        "사용자 지정" -> goal.scope.substringAfterLast('|', "").number().takeIf { today <= last || goal.achievedAt != null }
        else -> null
    }
    return GoalProgress(result, result != null && if (goal.isUpperLimit()) result <= goal.target else result >= goal.target)
}

internal fun Goal.isUpperLimit() = metric in setOf("체중 이하", "체지방률 이하")
internal fun Goal.displayName() = if (metric == "사용자 지정") scope.substringBeforeLast('|') else metric
