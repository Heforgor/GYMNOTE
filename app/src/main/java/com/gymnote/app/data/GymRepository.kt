package com.gymnote.app.data

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.room.withTransaction
import com.gymnote.app.metrics.workoutEnergyKcal
import com.gymnote.app.training.ProgressionPlan
import com.gymnote.app.training.SetProgressionTarget
import com.gymnote.app.training.progressionPlan
import com.gymnote.app.training.saveProgressionPlan
import com.gymnote.app.training.trackProgressionPlan
import java.time.Instant
import java.time.ZoneId

internal data class RoutineChange(val title: String, val values: List<RoutineValueChange> = emptyList())
internal data class RoutineValueChange(val before: String, val after: String, val label: String? = null)

internal suspend fun GymDao.resetUnfinishedTimedHolds(workoutId: String) {
    for (item in items(workoutId).filter { it.isTimedHold }) {
        for (set in rows(item.id).filter { !it.done && it.startedAt != null }) {
            save(set.copy(startedAt = null, actualRestMs = null))
        }
    }
}

// Use the same templates for newly added and replaced exercises.
internal suspend fun GymDao.seedExercise(
    workout: Workout, item: WorkoutExercise, loadRecent: Boolean, recentGymId: String? = workout.gymId,
): List<WorkoutSet> {
    val previous = if (loadRecent && setting("autoLoad") != "false")
        previousInstance(item.exerciseId, recentGymId, item.weightMode) else null
    save(item.copy(restSeconds = previous?.restSeconds))
    val seeds = previous?.let { rows(it.id).filter(WorkoutSet::done) }.orEmpty()
    val sets = if (seeds.isEmpty()) listOf(WorkoutSet(instanceId = item.id))
    else seeds.mapIndexed { position, row ->
        row.copy(id = newId(), instanceId = item.id, position = position,
            done = false, rpe = null, completedAt = null, completionIntervalMs = null, startedAt = null, actualRestMs = null,
            plannedWeightMg = row.weightMg, plannedReps = row.reps)
    }
    sets.forEach { save(it) }
    return sets
}

class GymRepository(
    val db: GymDatabase,
    private val now: () -> Long = System::currentTimeMillis,
    private val monotonic: () -> Long = SystemClock::elapsedRealtime,
    private val boot: () -> Int? = { null },
) {
    val dao = db.dao()

    suspend fun createDraft(title: String, sourceId: String? = null, gymId: String? = null): String = db.withTransaction {
        check(dao.active() == null) { "진행 중인 운동을 먼저 확인해 주세요." }
        val source = sourceId?.let { id ->
            requireNotNull(dao.workout(id)?.takeIf {
                it.deletedAt == null && it.status in listOf("ROUTINE", "FINISHED")
            }) { "운동을 불러올 수 없습니다." }
        }
        val draft = Workout(
            title = validTitle(title), routineId = source?.takeIf { it.status == "ROUTINE" }?.id,
            routineRevision = source?.takeIf { it.status == "ROUTINE" }?.revision,
            gymId = gymId ?: dao.defaultGym()?.id ?: source?.gymId
        )
        dao.save(draft)
        if (source != null) copyItems(source.id, draft.id)
        draft.id
    }

    suspend fun createRoutine(title: String, exerciseIds: List<String>): String = db.withTransaction {
        require(exerciseIds.isNotEmpty()) { "운동을 한 개 이상 선택해 주세요." }
        val routine = Workout(title = validTitle(title), status = "ROUTINE")
        dao.save(routine)
        addExercises(routine.id, exerciseIds, seedNewRoutine = true)
        routine.id
    }

    suspend fun copyRoutine(sourceId: String, title: String): String = db.withTransaction {
        val source = requireNotNull(dao.workout(sourceId)) { "원본을 찾을 수 없습니다." }
        check(source.status in listOf("ROUTINE", "FINISHED") && source.deletedAt == null)
        val routine = Workout(title = validTitle(title), status = "ROUTINE", gymId = source.gymId,
            memo = source.memo.takeIf { source.status == "ROUTINE" }.orEmpty())
        dao.save(routine)
        copyItems(sourceId, routine.id)
        routine.id
    }

    private suspend fun copyItems(
        sourceId: String, targetId: String, preservedRoutinePlans: Map<String, ProgressionPlan> = emptyMap(),
    ) {
        val groups = mutableMapOf<String, String>()
        val sourceIsRoutine = dao.workout(sourceId)?.status == "ROUTINE"
        for (item in dao.items(sourceId)) {
            val copy = item.copy(id = newId(), workoutId = targetId,
                groupId = item.groupId?.let { groups.getOrPut(it) { newId() } })
            dao.save(copy)
            val sourcePlan = if (sourceIsRoutine) dao.progressionPlan(item) else preservedRoutinePlans[item.id]
            val copiedTargets = mutableMapOf<String, SetProgressionTarget>()
            for (row in dao.rows(item.id)) {
                val setId = newId()
                dao.save(row.copy(
                    id = setId, instanceId = copy.id, done = false, completedAt = null,
                    completionIntervalMs = null, startedAt = null, actualRestMs = null, rpe = null,
                    plannedWeightMg = row.weightMg, plannedReps = row.reps
                ))
                sourcePlan?.overrides?.get(row.id)?.let { copiedTargets[setId] = it }
            }
            if (sourcePlan != null) {
                dao.saveProgressionPlan(copy, sourcePlan.copy(expected = 0, overrides = copiedTargets, changedAfterCompletion = false))
            }
        }
    }

    suspend fun addExercises(workoutId: String, exerciseIds: List<String>, allowCardio: Boolean = false) =
        addExercises(workoutId, exerciseIds, allowCardio, seedNewRoutine = false)

    private suspend fun addExercises(
        workoutId: String, exerciseIds: List<String>, allowCardio: Boolean = false, seedNewRoutine: Boolean,
    ) = db.withTransaction {
        val workout = requireNotNull(dao.workout(workoutId))
        check(workout.deletedAt == null && workout.status in listOf("DRAFT", "ACTIVE", "ROUTINE"))
        val start = (dao.items(workoutId).maxOfOrNull { it.position } ?: -1) + 1
        val recentGymId = if (seedNewRoutine) dao.defaultGym()?.id else workout.gymId
        exerciseIds.forEachIndexed { index, id ->
            val exercise = requireNotNull(dao.exercise(id)?.takeIf { it.deletedAt == null }) {
                "삭제된 운동이 있습니다. 운동을 다시 선택해 주세요."
            }
            require(!exercise.isCardio || allowCardio && workout.routineId == null && workout.status != "ROUTINE") {
                "유산소 종목은 자유운동에서 추가해 주세요."
            }
            val item = WorkoutExercise(
                workoutId = workoutId, exerciseId = id, nameKo = exercise.nameKo,
                nameEn = exercise.nameEn, primaryMuscle = exercise.primaryMuscle,
                secondaryMuscle = exercise.secondaryMuscle, equipment = exercise.equipment,
                weightMode = exercise.weightMode, position = start + index
            )
            val sets = dao.seedExercise(workout, item,
                loadRecent = seedNewRoutine || workout.status != "ROUTINE", recentGymId = recentGymId)
            if (workout.status == "ACTIVE") dao.trackProgressionPlan(workout, item, sets)
        }
        if (workout.status == "ROUTINE") dao.reviseRoutine(workoutId, now())
    }

    internal suspend fun routineChanges(id: String): List<RoutineChange> = db.withTransaction {
        val workout = dao.workout(id) ?: return@withTransaction emptyList()
        val originalId = workout.routineId ?: return@withTransaction emptyList()
        val plan = dao.workout(originalId)?.takeIf { it.status == "ROUTINE" && it.deletedAt == null }
            ?: return@withTransaction listOf(RoutineChange("원본 루틴을 찾을 수 없습니다."))
        val old = dao.items(plan.id)
        val current = dao.items(id)
        if (old.map { it.exerciseId } != current.map { it.exerciseId }) return@withTransaction listOf(
            RoutineChange("종목 또는 순서가 바뀌었습니다.", listOf(RoutineValueChange(
                old.joinToString(" · ") { it.nameKo }, current.joinToString(" · ") { it.nameKo }
            )))
        )
        val differences = mutableListOf<RoutineChange>()
        val oldLinks = old.zipWithNext().map { (a, b) -> a.groupId != null && a.groupId == b.groupId }
        val currentLinks = current.zipWithNext().map { (a, b) -> a.groupId != null && a.groupId == b.groupId }
        if (oldLinks != currentLinks) differences.add(RoutineChange("슈퍼세트 연결이 바뀌었습니다."))
        for ((base, changed) in old.zip(current)) {
            val planned = dao.rows(base.id)
            val latest = dao.rows(changed.id)
            val before = planned.map { listOf(it.weightMg, it.reps, it.type, it.grip, it.restSeconds) }
            val after = latest.map { listOf(it.weightMg, it.reps, it.type, it.grip, it.restSeconds) }
            if (before != after || base.restSeconds != changed.restSeconds) {
                val delta = planned.zip(latest).mapIndexedNotNull { index, (a, b) ->
                    if (a.weightMg == b.weightMg && a.reps == b.reps) null
                    else RoutineValueChange(formatPlanned(a), formatPlanned(b), "${index + 1}세트")
                }
                differences.add(RoutineChange(changed.nameKo,
                    listOf(RoutineValueChange("${planned.size}세트", "${latest.size}세트")) + delta))
            }
        }
        differences
    }

    suspend fun updateRoutineFromWorkout(id: String) = db.withTransaction {
        val workout = requireNotNull(dao.workout(id))
        check(workout.status == "FINISHED" && workout.deletedAt == null)
        val original = requireNotNull(workout.routineId?.let { dao.workout(it) }) { "원본 루틴이 없습니다." }
        check(original.status == "ROUTINE" && original.deletedAt == null && original.revision == workout.routineRevision) {
            "원본 루틴이 변경되었습니다. 새 루틴을 선택해 주세요."
        }
        val originalItems = dao.items(original.id)
        val templateGroups = originalItems.groupBy { it.exerciseId to it.weightMode }
        val performedGroups = dao.items(id).groupBy { it.exerciseId to it.weightMode }
        val preservedRoutinePlans = mutableMapOf<String, ProgressionPlan>()
        for ((key, performedItems) in performedGroups) {
            for ((template, performed) in templateGroups[key].orEmpty().zip(performedItems)) {
                val plan = dao.progressionPlan(template) ?: continue
                val before = dao.rows(template.id).groupBy { listOf(it.type, it.grip, it.weightMg, it.reps) }
                val after = dao.rows(performed.id).groupBy { listOf(it.type, it.grip, it.plannedWeightMg, it.plannedReps) }
                val overrides = after.flatMap { (role, rows) ->
                    before[role].orEmpty().zip(rows).mapNotNull { (old, new) ->
                        plan.overrides[old.id]?.let { new.id to it }
                    }
                }.toMap()
                preservedRoutinePlans[performed.id] = plan.copy(overrides = overrides)
            }
        }
        originalItems.forEach { dao.deleteInstance(it.id) }
        copyItems(id, original.id, preservedRoutinePlans)
        dao.reviseRoutine(original.id, now())
    }

    suspend fun start(id: String) = db.withTransaction {
        val workout = requireNotNull(dao.workout(id))
        if (workout.status != "DRAFT") return@withTransaction
        val first = requireNotNull(dao.items(id).firstOrNull()) { "운동을 한 개 이상 추가해 주세요." }
        val timestamp = now()
        val zone = ZoneId.systemDefault()
        val started = workout.copy(
            status = "ACTIVE", startedAt = timestamp, activeSince = timestamp, updatedAt = timestamp,
            activeMonotonicMs = monotonic(), bootCount = boot(), activeInstanceId = first.id, date = Instant.ofEpochMilli(timestamp)
                .atZone(zone).toLocalDate().toString(), zoneId = zone.id
        )
        dao.save(started)
        for (item in dao.items(id)) dao.trackProgressionPlan(started, item, dao.rows(item.id))
    }

    suspend fun pause(id: String) = db.withTransaction {
        val workout = requireNotNull(dao.workout(id))
        if (workout.status != "ACTIVE") return@withTransaction
        val timestamp = now()
        val remaining = workout.restRemaining(timestamp, monotonic(), boot())?.takeIf { it > 0 && workout.timerEndsAt != null }
        dao.resetUnfinishedTimedHolds(id)
        dao.save(workout.copy(
            status = "PAUSED", elapsedMs = workout.elapsed(timestamp, monotonic(), boot()),
            activeSince = null, activeMonotonicMs = null, updatedAt = timestamp,
            timerRemainingMs = remaining ?: workout.timerRemainingMs,
            timerEndsAt = null, timerMonotonicMs = null, resumeRest = remaining != null
        ))
    }

    suspend fun resume(id: String) = db.withTransaction {
        val workout = requireNotNull(dao.workout(id))
        if (workout.status != "PAUSED") return@withTransaction
        val timestamp = now()
        dao.save(workout.copy(
            status = "ACTIVE", activeSince = timestamp, activeMonotonicMs = monotonic(), bootCount = boot(), updatedAt = timestamp,
            timerEndsAt = if (workout.resumeRest) workout.timerRemainingMs?.plus(timestamp) else null,
            timerMonotonicMs = if (workout.resumeRest) workout.timerRemainingMs?.plus(monotonic()) else null,
            timerRemainingMs = workout.timerRemainingMs.takeUnless { workout.resumeRest }, resumeRest = false
        ))
    }

    suspend fun discard(id: String) = db.withTransaction {
        val workout = requireNotNull(dao.workout(id))
        if (workout.activeSlot != 1) return@withTransaction
        dao.save(workout.copy(
            status = "DISCARDED", updatedAt = now(), activeSince = null, activeMonotonicMs = null,
            timerEndsAt = null, timerMonotonicMs = null, timerRemainingMs = null, timerSetId = null, resumeRest = false
        ))
    }

    suspend fun finish(id: String): Boolean = db.withTransaction {
        val workout = requireNotNull(dao.workout(id))
        if (workout.status !in listOf("ACTIVE", "PAUSED")) return@withTransaction false
        val timestamp = now()
        val elapsed = workout.elapsed(timestamp, monotonic(), boot())
        val kcal = workoutEnergyKcal(dao.latestWorkoutWeight(workout.date), elapsed)
        for (item in dao.items(id)) {
            if (dao.progressionPlan(item) != null) dao.trackProgressionPlan(workout, item, dao.rows(item.id))
        }
        dao.save(workout.copy(
            status = "FINISHED", endedAt = timestamp, updatedAt = timestamp,
            elapsedMs = elapsed, estimatedKcal = kcal, activeSince = null, activeMonotonicMs = null,
            timerEndsAt = null, timerMonotonicMs = null, timerRemainingMs = null, timerSetId = null, resumeRest = false
        ))
        true
    }

    suspend fun setDeleted(id: String, deleted: Boolean) = db.withTransaction {
        val workout = requireNotNull(dao.workout(id))
        check(workout.status in listOf("FINISHED", "ROUTINE"))
        val timestamp = now()
        dao.save(workout.copy(deletedAt = if (deleted) timestamp else null, updatedAt = timestamp))
    }

    suspend fun toggleSet(
        setId: String, restSeconds: Int = 60, restStartedAt: Long = now(),
        restStartedMonotonic: Long = monotonic(), requestedDone: Boolean? = null,
    ) = db.withTransaction {
        val row = requireNotNull(dao.set(setId))
        val item = requireNotNull(dao.instance(row.instanceId))
        val workout = runningWorkout(item.workoutId)
        if (requestedDone == row.done) return@withTransaction workout
        val timestamp = now()
        if (row.done) {
            dao.save(row.copy(done = false, completedAt = null, completionIntervalMs = null,
                startedAt = if (item.isTimedHold) null else row.startedAt))
            if (workout.timerSetId == row.id) {
                val stopped = workout.withSetRest(row.id, null).copy(updatedAt = timestamp)
                dao.save(stopped)
                stopped
            } else workout
        } else {
            complete(workout, item, listOf(row), timestamp, restSeconds, restStartedAt, restStartedMonotonic)
        }
    }

    suspend fun completeExercise(
        itemId: String, restSeconds: Int = 60, restStartedAt: Long = now(),
        restStartedMonotonic: Long = monotonic(),
    ) = db.withTransaction {
        val item = requireNotNull(dao.instance(itemId))
        val workout = runningWorkout(item.workoutId)
        val rows = dao.rows(itemId).filterNot { it.done }
        if (rows.isEmpty()) workout
        else complete(workout, item, rows, now(), restSeconds, restStartedAt, restStartedMonotonic)
    }

    suspend fun markNextSetStarted(workoutId: String, itemId: String, setId: String? = null) = db.withTransaction {
        val workout = runningWorkout(workoutId)
        val item = requireNotNull(dao.instance(itemId))
        require(item.workoutId == workoutId)
        val pending = dao.rows(itemId).filterNot { it.done }
        val row = requireNotNull(pending.firstOrNull { setId == null || it.id == setId }) { "시작할 미완료 세트가 없습니다." }
        if (item.isTimedHold) check(pending.none { it.id != row.id && it.startedAt != null }) {
            "진행 중인 플랭크 세트를 먼저 완료해 주세요."
        }
        if (row.startedAt != null) return@withTransaction
        val timestamp = now()
        val lastCompletion = dao.latestCompletion(workoutId)
        dao.save(row.copy(startedAt = timestamp, actualRestMs = lastCompletion?.let { timestamp - it }?.takeIf { it >= 0 }))
        dao.save(workout.copy(
            timerEndsAt = null, timerRemainingMs = null, timerMonotonicMs = null, timerSetId = null,
            resumeRest = false, updatedAt = timestamp
        ))
    }

    private suspend fun complete(
        workout: Workout, item: WorkoutExercise, rows: List<WorkoutSet>, timestamp: Long, restSeconds: Int,
        restStartedAt: Long, restStartedMonotonic: Long,
    ): Workout {
        requireSetCompletion(item, rows, restStartedAt)
        val previous = dao.latestCompletion(workout.id)
        rows.forEachIndexed { index, row ->
            dao.save(row.copy(done = true, completedAt = restStartedAt,
                reps = if (item.isTimedHold) null else row.reps,
                weightMg = if (item.isTimedHold) null else row.weightMg,
                completionIntervalMs = previous?.let { (restStartedAt - it).coerceAtLeast(0) }.takeIf { index == 0 }))
        }
        val pair = item.groupId?.let { group ->
            dao.items(workout.id).filter { it.groupId == group }.takeIf { it.size == 2 }
        }
        val partner = pair?.firstOrNull { it.id != item.id }
        val round = rows.last().position
        val partnerRows = partner?.let { dao.rows(it.id) }.orEmpty()
        val inRound = partnerRows.any { !it.done && it.position <= round }
        val nextRound = pair?.flatMap { part -> dao.rows(part.id).filterNot { it.done }.map { part to it } }
            ?.minWithOrNull(compareBy({ it.second.position }, { it.first.position }))?.first
        val last = rows.last()
        val configured = item.configuredRestSeconds(dao.setting(exerciseRestKey(item.exerciseId)))
        val seconds = effectiveRestSeconds(last.restSeconds, configured, restSeconds)
        val rest = setRestDeadline(seconds, restStartedAt, restStartedMonotonic,
            hasNextSet = seconds > 0 && !inRound && dao.remainingSets(workout.id) > 0, waitingForPartner = inRound)
        dao.save(Setting(REST_NOTICE_MARKER, ""))
        dao.save(Setting(REST_BUDGET, rest?.let { "${workout.id}:${it.durationMs}" }.orEmpty()))
        val completed = workout.withSetRest(last.id, rest).copy(
            activeInstanceId = if (inRound) partner?.id else nextRound?.id ?: item.id, updatedAt = timestamp
        )
        dao.save(completed)
        return completed
    }

    private suspend fun runningWorkout(id: String): Workout = requireNotNull(dao.workout(id)?.takeIf { it.status == "ACTIVE" }) {
        "운동을 재개한 뒤 세트를 완료해 주세요."
    }

    private fun validTitle(title: String) = title.trim().also { require(it.isNotBlank()) }

    private fun formatPlanned(row: WorkoutSet) =
        (row.weightMg?.let { java.math.BigDecimal.valueOf(it, 6).stripTrailingZeros().toPlainString() } ?: "—") +
            " kg × " + (row.reps?.toString() ?: "—")
}

internal fun effectiveRestSeconds(setSeconds: Int?, exerciseSeconds: Int?, defaultSeconds: Int): Int =
    if (exerciseSeconds == 0) 0 else (setSeconds ?: exerciseSeconds ?: defaultSeconds).coerceIn(0, 600)

fun Workout.elapsed(wallMs: Long, monotonicMs: Long, currentBoot: Int? = null): Long {
    val start = activeSince ?: return elapsedMs
    val wallDelta = (wallMs - start).coerceAtLeast(0)
    val monotonicDelta = activeMonotonicMs?.let { monotonicMs - it }
    val delta = monotonicDelta?.takeIf { it >= 0 && (bootCount == null || bootCount == currentBoot) } ?: wallDelta
    return elapsedMs + delta
}

fun deviceBootCount(context: Context): Int? =
    Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1).takeIf { it >= 0 }

fun Workout.restRemaining(wallMs: Long, monotonicMs: Long, currentBoot: Int?): Long? {
    val deadline = timerEndsAt ?: return timerRemainingMs
    val stable = bootCount != null && bootCount == currentBoot
    return timerMonotonicMs?.takeIf { stable }?.minus(monotonicMs) ?: (deadline - wallMs)
}
