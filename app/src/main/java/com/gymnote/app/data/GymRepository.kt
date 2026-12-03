package com.gymnote.app.data

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.room.withTransaction
import java.time.Instant
import java.time.ZoneId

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
            gymId = gymId ?: source?.gymId ?: dao.defaultGym()?.id
        )
        dao.save(draft)
        if (source != null) copyItems(source.id, draft.id)
        draft.id
    }

    suspend fun createRoutine(title: String, exerciseIds: List<String>): String = db.withTransaction {
        require(exerciseIds.isNotEmpty()) { "운동을 한 개 이상 선택해 주세요." }
        val routine = Workout(title = validTitle(title), status = "ROUTINE")
        dao.save(routine)
        addExercises(routine.id, exerciseIds)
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

    private suspend fun copyItems(sourceId: String, targetId: String) {
        val groups = mutableMapOf<String, String>()
        for (item in dao.items(sourceId)) {
            val copy = item.copy(id = newId(), workoutId = targetId,
                groupId = item.groupId?.let { groups.getOrPut(it) { newId() } })
            dao.save(copy)
            for (row in dao.rows(item.id)) {
                dao.save(row.copy(
                    id = newId(), instanceId = copy.id, done = false, completedAt = null,
                    completionIntervalMs = null, rpe = null,
                    plannedWeightMg = row.weightMg, plannedReps = row.reps
                ))
            }
        }
    }

    suspend fun addExercises(workoutId: String, exerciseIds: List<String>) = db.withTransaction {
        val workout = requireNotNull(dao.workout(workoutId))
        check(workout.deletedAt == null && workout.status in listOf("DRAFT", "ACTIVE", "ROUTINE"))
        val start = (dao.items(workoutId).maxOfOrNull { it.position } ?: -1) + 1
        exerciseIds.forEachIndexed { index, id ->
            val exercise = requireNotNull(dao.exercise(id)?.takeIf { it.deletedAt == null }) {
                "삭제된 운동이 있습니다. 운동을 다시 선택해 주세요."
            }
            val item = WorkoutExercise(
                workoutId = workoutId, exerciseId = id, nameKo = exercise.nameKo,
                nameEn = exercise.nameEn, primaryMuscle = exercise.primaryMuscle,
                secondaryMuscle = exercise.secondaryMuscle, equipment = exercise.equipment,
                weightMode = exercise.weightMode, position = start + index
            )
            dao.save(item)
            dao.save(WorkoutSet(instanceId = item.id))
        }
    }

    suspend fun start(id: String) = db.withTransaction {
        val workout = requireNotNull(dao.workout(id))
        if (workout.status != "DRAFT") return@withTransaction
        val first = requireNotNull(dao.items(id).firstOrNull()) { "운동을 한 개 이상 추가해 주세요." }
        val timestamp = now()
        val zone = ZoneId.systemDefault()
        dao.save(workout.copy(
            status = "ACTIVE", startedAt = timestamp, activeSince = timestamp, updatedAt = timestamp,
            activeMonotonicMs = monotonic(), bootCount = boot(), activeInstanceId = first.id, date = Instant.ofEpochMilli(timestamp)
                .atZone(zone).toLocalDate().toString(), zoneId = zone.id
        ))
    }

    suspend fun pause(id: String) = db.withTransaction {
        val workout = requireNotNull(dao.workout(id))
        if (workout.status != "ACTIVE") return@withTransaction
        val timestamp = now()
        val remaining = workout.restRemaining(timestamp, monotonic(), boot())?.takeIf { it > 0 && workout.timerEndsAt != null }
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
        dao.save(workout.copy(
            status = "FINISHED", endedAt = timestamp, updatedAt = timestamp,
            elapsedMs = workout.elapsed(timestamp, monotonic(), boot()), activeSince = null, activeMonotonicMs = null,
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

    suspend fun toggleSet(setId: String, restSeconds: Int = 60) = db.withTransaction {
        val row = requireNotNull(dao.set(setId))
        val item = requireNotNull(dao.instance(row.instanceId))
        val workout = runningWorkout(item.workoutId)
        val timestamp = now()
        if (row.done) {
            dao.save(row.copy(done = false, completedAt = null, completionIntervalMs = null))
            if (workout.timerSetId == row.id) dao.save(workout.copy(
                timerSetId = null, timerEndsAt = null, timerMonotonicMs = null, timerRemainingMs = null, updatedAt = timestamp
            ))
        } else {
            complete(workout, item, listOf(row), timestamp, restSeconds)
        }
    }

    suspend fun completeExercise(itemId: String, restSeconds: Int = 60) = db.withTransaction {
        val item = requireNotNull(dao.instance(itemId))
        val workout = runningWorkout(item.workoutId)
        val rows = dao.rows(itemId).filterNot { it.done }
        if (rows.isNotEmpty()) complete(workout, item, rows, now(), restSeconds)
    }

    private suspend fun complete(
        workout: Workout, item: WorkoutExercise, rows: List<WorkoutSet>, timestamp: Long, restSeconds: Int
    ) {
        require(rows.all { row -> (row.reps ?: 0) > 0 && (row.weightMg != null || item.weightMode == "bodyweight") }) {
            "중량과 1 이상의 횟수를 입력해 주세요."
        }
        val previous = dao.latestCompletion(workout.id)
        rows.forEachIndexed { index, row ->
            dao.save(row.copy(done = true, completedAt = timestamp,
                completionIntervalMs = previous?.let { (timestamp - it).coerceAtLeast(0) }.takeIf { index == 0 }))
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
        val timer = (rows.last().restSeconds ?: item.restSeconds ?: restSeconds).coerceIn(0, 600)
            .takeIf { it > 0 && !inRound && dao.remainingSets(workout.id) > 0 }
        dao.save(workout.copy(
            timerEndsAt = timer?.let { timestamp + it * 1000L },
            timerMonotonicMs = timer?.let { monotonic() + it * 1000L }, timerRemainingMs = null,
            activeInstanceId = if (inRound) partner?.id else nextRound?.id ?: item.id,
            timerSetId = rows.last().id.takeIf { timer != null }, updatedAt = timestamp
        ))
    }

    private suspend fun runningWorkout(id: String): Workout = requireNotNull(dao.workout(id)?.takeIf { it.status == "ACTIVE" }) {
        "운동을 재개한 뒤 세트를 완료해 주세요."
    }

    private fun validTitle(title: String) = title.trim().also { require(it.isNotBlank()) }
}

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
