package com.gymnote.app.training

import androidx.room.withTransaction
import com.gymnote.app.data.*
import com.gymnote.app.metrics.FitnessMath

internal data class RecentSetGroup(
    val workoutId: String, val date: String, val completedAt: Long, val sets: List<WorkoutSet>,
    val gymId: String? = null,
)

internal class SmartTraining(private val db: GymDatabase) {
    private val dao = db.dao()

    suspend fun previous(workout: Workout, item: WorkoutExercise, otherPlace: Boolean): PriorExercise? = db.withTransaction {
        val matched = if (otherPlace) dao.previousDifferentPlace(item.exerciseId, workout.gymId, item.weightMode)
            else dao.previousInstance(item.exerciseId, workout.gymId, item.weightMode)
        if (matched == null) return@withTransaction null
        val record = dao.workout(matched.workoutId) ?: return@withTransaction null
        PriorExercise(record, matched, dao.rows(matched.id).filter { it.done })
    }

    suspend fun recentSetGroups(item: WorkoutExercise, includeIncomplete: Boolean = false): List<RecentSetGroup> =
        recentSetGroups(item.exerciseId, item.weightMode, includeIncomplete)

    suspend fun recentSetGroups(exerciseId: String, weightMode: String, includeIncomplete: Boolean): List<RecentSetGroup> = db.withTransaction {
        val groups = dao.completedMovementSets(exerciseId, weightMode, null, false)
            .groupBy { it.parentWorkoutId }
        groups.mapNotNull { (id, rows) ->
            val workout = dao.workout(id) ?: return@mapNotNull null
            val exercises = dao.items(id)
            val sets = if (includeIncomplete) {
                exercises.filter { it.exerciseId == exerciseId && it.weightMode == weightMode }
                    .flatMap { dao.rows(it.id) }
            } else {
                val completed = rows.map { it.set }.groupBy { it.instanceId }
                exercises.flatMap { completed[it.id].orEmpty().sortedBy { set -> set.position } }
            }
            RecentSetGroup(id, workout.date, workout.endedAt ?: workout.createdAt, sets, workout.gymId)
        }.sortedWith(compareByDescending<RecentSetGroup> { it.date }.thenByDescending { it.completedAt }.thenBy { it.workoutId })
    }

    suspend fun replaceWithRecentSets(item: WorkoutExercise, record: RecentSetGroup) = db.withTransaction {
        val current = requireNotNull(dao.instance(item.id))
        val workout = requireNotNull(dao.workout(current.workoutId))
        check(workout.status == "ACTIVE" && current.exerciseId == item.exerciseId && current.weightMode == item.weightMode)
        val source = recentSetGroups(current, includeIncomplete = true).firstOrNull { it.workoutId == record.workoutId }
        check(source?.sets == record.sets && record.sets.isNotEmpty()) { "과거 기록이 변경되었습니다." }
        val oldSets = dao.rows(current.id)
        dao.trackProgressionPlan(workout, current, oldSets)
        if (oldSets.any { it.id == workout.timerSetId }) {
            dao.save(workout.copy(timerSetId = null, timerEndsAt = null, timerMonotonicMs = null,
                timerRemainingMs = null, resumeRest = false))
        }
        oldSets.forEach { dao.deleteSet(it.id) }
        record.sets.forEachIndexed { index, set ->
            dao.save(set.copy(id = newId(), instanceId = current.id, position = index, done = false,
                startedAt = null, completedAt = null, completionIntervalMs = null, actualRestMs = null,
                rpe = null, plannedWeightMg = null, plannedReps = null))
        }
        dao.trackProgressionPlan(workout, current, dao.rows(current.id))
    }

    suspend fun applyValues(item: WorkoutExercise, prior: PriorExercise): List<WorkoutSet> = db.withTransaction {
        val draft = requireNotNull(dao.workout(item.workoutId))
        check(draft.status in listOf("ACTIVE", "DRAFT", "ROUTINE"))
        require(prior.exercise.exerciseId == item.exerciseId && prior.exercise.weightMode == item.weightMode)
        val before = dao.rows(item.id)
        val latest = dao.rows(prior.exercise.id).filter { it.done }
        check(latest == prior.sets && dao.workout(prior.workout.id)?.deletedAt == null) {
            "이전 기록이 변경되었습니다. 비교를 다시 열어 주세요."
        }
        dao.trackProgressionPlan(draft, item, before)
        val open = before.filterNot { it.done }
        latest.forEachIndexed { index, source ->
            val current = open.getOrNull(index)
            dao.save(source.copy(
                id = current?.id ?: newId(), instanceId = item.id,
                position = current?.position ?: (before.maxOfOrNull { it.position } ?: -1) + index - open.size + 1,
                done = false, completedAt = null, completionIntervalMs = null, startedAt = null, actualRestMs = null, rpe = null
            ))
        }
        dao.trackProgressionPlan(draft, item, dao.rows(item.id))
        before
    }

    suspend fun inputSnapshot(itemId: String): List<WorkoutSet> = dao.rows(itemId)

    suspend fun applyInput(rowId: String, unit: String, value: String, weight: Boolean, scope: String) = db.withTransaction {
        val row = requireNotNull(dao.set(rowId))
        val item = requireNotNull(dao.instance(row.instanceId))
        check(dao.workout(item.workoutId)?.status in listOf("DRAFT", "ACTIVE", "ROUTINE"))
        val valid = if (weight) value.isBlank() || weightMg(value, unit) != null
            else value.isBlank() || value.toIntOrNull()?.let { it >= 0 } == true
        if (!valid) return@withTransaction
        val targets = when (scope) {
            "all" -> dao.rows(item.id).filterNot { it.done }
            "next" -> dao.rows(item.id).filter { !it.done && it.position >= row.position }
            else -> {
                if (row.done && (if (weight) value.isBlank() && item.weightMode != "bodyweight"
                    else (value.toIntOrNull() ?: 0) < 1)) return@withTransaction
                listOf(row)
            }
        }
        targets.forEach { target ->
            dao.save(if (weight) target.copy(weightMg = weightMg(value, unit), originalUnit = unit, originalWeight = value.ifBlank { null })
                else target.copy(reps = value.toIntOrNull()))
        }
    }

    suspend fun restoreInputs(itemId: String, snapshot: List<WorkoutSet>, applied: List<WorkoutSet>) = db.withTransaction {
        val item = requireNotNull(dao.instance(itemId))
        check(dao.workout(item.workoutId)?.status in listOf("DRAFT", "ACTIVE", "ROUTINE"))
        val before = snapshot.associateBy { it.id }
        val after = applied.associateBy { it.id }
        dao.rows(itemId).filterNot { it.done }.forEach { row ->
            if (row != after[row.id]) return@forEach
            val previous = before[row.id]
            if (previous == null) dao.deleteSet(row.id) else dao.save(previous)
        }
    }

    suspend fun progressionHistory(workout: Workout, item: WorkoutExercise): List<ProgressionSession> = db.withTransaction {
        readProgressionHistory(workout, item)
    }

    private suspend fun readProgressionHistory(workout: Workout, item: WorkoutExercise): List<ProgressionSession> {
        val instances = dao.items(workout.id)
        val occurrence = instances.filter { it.exerciseId == item.exerciseId && it.weightMode == item.weightMode }
        val position = occurrence.indexOfFirst { it.id == item.id }
        val partners = instances.filter { item.groupId != null && it.groupId == item.groupId && it.id != item.id }
            .map { it.exerciseId to it.weightMode }
        return dao.recentProgressionWorkouts(item.exerciseId, item.weightMode, workout.gymId, workout.date).map { previous ->
            val previousItems = dao.items(previous.id)
            val matches = previousItems.filter { it.exerciseId == item.exerciseId && it.weightMode == item.weightMode }
            val previousItem = matches.getOrNull(position)
            val previousPartners = previousItems.filter {
                previousItem?.groupId != null && it.groupId == previousItem.groupId && it.id != previousItem.id
            }.map { it.exerciseId to it.weightMode }
            val compatible = previousItem != null && occurrence.size == matches.size &&
                partners == previousPartners && previous.routineId == workout.routineId &&
                previous.routineRevision == workout.routineRevision
            ProgressionSession(previousItem?.let { dao.rows(it.id) }.orEmpty(),
                previousItem?.let { dao.progressionPlan(it) }, previous.routineId != null, compatible)
        }
    }

    suspend fun saveTarget(item: WorkoutExercise, plan: ProgressionPlan, asDefault: Boolean, setId: String?) = db.withTransaction {
        val current = requireNotNull(dao.instance(item.id))
        val workout = requireNotNull(dao.workout(current.workoutId))
        check(current.exerciseId == item.exerciseId && workout.status in listOf("ROUTINE", "DRAFT", "ACTIVE"))
        val rows = dao.rows(current.id)
        check(setId == null || rows.any { it.id == setId && !it.done && it.isProgressionSet() })
        val existing = dao.progressionPlan(current)
        if (asDefault) dao.saveProgressionDefault(plan)
        val count = rows.count(WorkoutSet::isProgressionSet)
        val expected = if (workout.status == "ACTIVE") maxOf(existing?.expected ?: 0, existing?.count ?: 0, count) else 0
        val changed = workout.status == "ACTIVE" && rows.any { it.done && it.isProgressionSet() } &&
            (existing?.copy(expected = plan.expected) != plan)
        dao.saveProgressionPlan(current, plan.copy(expected = expected,
            changedAfterCompletion = changed || existing?.changedAfterCompletion == true))
        if (workout.status == "ROUTINE") dao.reviseRoutine(workout.id, System.currentTimeMillis())
    }

    suspend fun applyRecommendation(item: WorkoutExercise, proposal: ProgressionSuggestion, unit: String): List<WorkoutSet> =
        db.withTransaction {
            val current = requireNotNull(dao.instance(item.id))
            val workout = requireNotNull(dao.workout(current.workoutId))
            check(workout.status == "ACTIVE" && current.exerciseId == item.exerciseId &&
                current.weightMode == "external" && dao.setting("enableOverload") != "false")
            val before = dao.rows(current.id)
            val plan = dao.progressionPlan(current) ?: dao.progressionDefault(current.exerciseId).let { defaults ->
                if (workout.routineId == null) defaults else defaults.copy(count = null)
            }
            val gym = workout.gymId?.let { dao.gym(it) }
            val latest = progressionSuggestion(ProgressionSession(before, plan, workout.routineId != null),
                readProgressionHistory(workout, current)) { weight -> progressionCanLoad(current, gym, weight) }
            check(latest == proposal) { "운동 추천이 변경되었습니다. 현재 추천을 다시 확인해 주세요." }
            val row = before.first { it.id == proposal.setId && !it.done && it.isProgressionSet() }
            dao.save(applyProgressionInput(row, proposal, unit))
            before
        }
}

internal data class PriorExercise(val workout: Workout, val exercise: WorkoutExercise, val sets: List<WorkoutSet>)

internal fun progressionCanLoad(item: WorkoutExercise, gym: Gym?, weight: Long): Boolean {
    if (item.equipment != "바벨" || gym == null || gym.plates.isBlank()) return true
    return weight % 1000L == 0L && plateLoad(weight, gym)?.total?.times(1000L) == weight
}

internal fun plateLoad(target: Long, gym: Gym): FitnessMath.Plates? {
    val inventory = FitnessMath.inventory(gym.plates) ?: return null
    if (target !in 0L..1_000_000_000L || gym.barMg !in 1L..1_000_000_000L) return null
    return FitnessMath.plates((target / 1000).toInt(), (gym.barMg / 1000).toInt(), inventory)
}
