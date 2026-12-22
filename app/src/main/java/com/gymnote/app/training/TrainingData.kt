package com.gymnote.app.training

import android.os.SystemClock
import androidx.room.withTransaction
import com.gymnote.app.data.*
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

internal fun defaultTitle(now: LocalDateTime = LocalDateTime.now()): String {
    val slot = when (now.hour) { in 0..5 -> "새벽"; in 6..11 -> "아침"; in 12..17 -> "오후"; else -> "저녁" }
    return now.format(DateTimeFormatter.ofPattern("M월 d일")) + " " + slot + " 운동"
}
internal fun displayWeight(mg: Long?, unit: String): String {
    if (mg == null) return ""
    val kg = BigDecimal.valueOf(mg, 6)
    return (if (unit == "lb") kg.divide(BigDecimal("0.45359237"), 4, RoundingMode.HALF_UP) else kg).stripTrailingZeros().toPlainString()
}
internal fun weightMg(text: String, unit: String): Long? = text.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }?.let {
    val kg = if (unit == "lb") it * BigDecimal("0.45359237") else it
    try { kg.movePointRight(6).setScale(0, RoundingMode.HALF_UP).longValueExact() } catch (_: ArithmeticException) { null }
}
internal fun copySetForInsertion(source: WorkoutSet, position: Int, preserveRpe: Boolean = false): WorkoutSet =
    source.copy(id = UUID.randomUUID().toString(), position = position, done = false, completedAt = null,
        completionIntervalMs = null, startedAt = null, actualRestMs = null, rpe = source.rpe.takeIf { preserveRpe })

internal class TrainingEdits(private val db: GymDatabase) {
    private val dao = db.dao()
    suspend fun changeWorkout(id: String, change: (Workout) -> Workout) = db.withTransaction {
        val old = requireNotNull(dao.workout(id))
        val changed = change(old)
        dao.save(changed.copy(updatedAt = System.currentTimeMillis(),
            revision = if (old.status == "ROUTINE") old.revision + 1 else old.revision))
    }
    suspend fun changeSet(id: String, change: (WorkoutSet) -> WorkoutSet) = db.withTransaction {
        val row = requireNotNull(dao.set(id))
        val item = requireNotNull(dao.instance(row.instanceId))
        val workout = requireNotNull(dao.workout(item.workoutId))
        check(workout.status in listOf("DRAFT", "ACTIVE", "ROUTINE")) { "운동 상태를 확인해 주세요." }
        val updated = change(row)
        if (row.type != updated.type) dao.trackProgressionPlan(workout, item, dao.rows(item.id))
        dao.save(updated)
        if (row.type != updated.type) dao.trackProgressionPlan(workout, item, dao.rows(item.id))
        dao.reviseRoutine(item.workoutId, System.currentTimeMillis())
    }
    suspend fun changeExercise(id: String, change: (WorkoutExercise) -> WorkoutExercise) = db.withTransaction {
        val item = requireNotNull(dao.instance(id))
        check(dao.workout(item.workoutId)?.status in listOf("DRAFT", "ACTIVE", "ROUTINE"))
        dao.save(change(item))
        dao.reviseRoutine(item.workoutId, System.currentTimeMillis())
    }
    suspend fun addSet(itemId: String, before: String? = null) = db.withTransaction {
        val rows = dao.rows(itemId).sortedBy { it.position }
        val p = if (before == null) rows.size else rows.indexOfFirst { it.id == before }.takeIf { it >= 0 } ?: rows.size
        val source = rows.getOrNull(p) ?: rows.lastOrNull() ?: WorkoutSet(instanceId = itemId)
        insertSet(rows, source, p)
    }

    suspend fun duplicateSetBelow(itemId: String, sourceId: String) = db.withTransaction {
        val item = requireNotNull(dao.instance(itemId))
        check(dao.workout(item.workoutId)?.status in listOf("DRAFT", "ACTIVE", "ROUTINE"))
        val rows = dao.rows(itemId)
        val index = rows.indexOfFirst { it.id == sourceId }
        if (index >= 0) insertSet(rows, rows[index], index + 1, preserveRpe = true)
    }

    private suspend fun insertSet(rows: List<WorkoutSet>, source: WorkoutSet, position: Int, preserveRpe: Boolean = false) {
        for ((index, row) in rows.withIndex()) if (index >= position) dao.save(row.copy(position = index + 1))
        dao.save(copySetForInsertion(source, position, preserveRpe))
        dao.instance(source.instanceId)?.let { item ->
            val workout = requireNotNull(dao.workout(item.workoutId))
            dao.trackProgressionPlan(workout, item, dao.rows(item.id))
            dao.reviseRoutine(item.workoutId, System.currentTimeMillis())
        }
    }
    suspend fun deleteSet(id: String): WorkoutSet? = db.withTransaction {
        val row = dao.set(id) ?: return@withTransaction null
        val item = requireNotNull(dao.instance(row.instanceId))
        val workout = requireNotNull(dao.workout(item.workoutId))
        check(workout.status in listOf("DRAFT", "ACTIVE", "ROUTINE"))
        dao.trackProgressionPlan(workout, item, dao.rows(item.id))
        dao.deleteSet(id)
        dao.rows(item.id).forEachIndexed { index, set ->
            if (set.position != index) dao.save(set.copy(position = index))
        }
        if (workout.timerSetId == id) dao.save(workout.copy(
            timerSetId = null, timerEndsAt = null, timerRemainingMs = null, timerMonotonicMs = null
        ))
        dao.reviseRoutine(item.workoutId, System.currentTimeMillis())
        row
    }

    suspend fun restoreSet(row: WorkoutSet) = db.withTransaction {
        val item = requireNotNull(dao.instance(row.instanceId)) { "운동이 이미 제거되었습니다." }
        check(dao.workout(item.workoutId)?.status in listOf("DRAFT", "ACTIVE", "ROUTINE"))
        if (dao.set(row.id) != null) return@withTransaction
        val remaining = dao.rows(item.id)
        val index = row.position.coerceIn(0, remaining.size)
        remaining.drop(index).forEach { dao.save(it.copy(position = it.position + 1)) }
        dao.save(row.copy(position = index))
        dao.reviseRoutine(item.workoutId, System.currentTimeMillis())
    }
    suspend fun move(item: WorkoutExercise, offset: Int) = db.withTransaction {
        val rows = dao.items(item.workoutId).sortedBy { it.position }.toMutableList()
        val from = rows.indexOfFirst { it.id == item.id }
        if (from < 0) return@withTransaction
        val to = (from + offset).coerceIn(rows.indices)
        if (from == to) return@withTransaction
        rows.add(to, rows.removeAt(from))
        normalize(rows)
        dao.reviseRoutine(item.workoutId, System.currentTimeMillis())
    }
    private suspend fun normalize(rows: List<WorkoutExercise>) {
        val valid = rows.withIndex().filter { it.value.groupId != null }.groupBy { it.value.groupId }
            .filterValues { pairs -> pairs.size == 2 && pairs[1].index == pairs[0].index + 1 }.keys
        rows.forEachIndexed { index, row -> dao.save(row.copy(position = index, groupId = row.groupId?.takeIf { it in valid })) }
    }
    suspend fun link(item: WorkoutExercise) = db.withTransaction {
        val rows = dao.items(item.workoutId).sortedBy { it.position }
        val index = rows.indexOfFirst { it.id == item.id }
        val current = rows.getOrNull(index) ?: return@withTransaction
        val next = rows.getOrNull(index + 1)
        if (current.groupId != null) rows.filter { it.groupId == current.groupId }.forEach { dao.save(it.copy(groupId = null)) }
        else {
            require(next != null && next.groupId == null) { "연결할 수 있는 다음 운동이 없습니다." }
            val link = UUID.randomUUID().toString()
            dao.save(current.copy(groupId = link)); dao.save(next.copy(groupId = link))
        }
        dao.reviseRoutine(item.workoutId, System.currentTimeMillis())
    }
    suspend fun remove(item: WorkoutExercise): RemovedExercise? = db.withTransaction {
        val workout = requireNotNull(dao.workout(item.workoutId))
        check(workout.status in listOf("DRAFT", "ACTIVE", "ROUTINE"))
        val ordered = dao.items(item.workoutId)
        val index = ordered.indexOfFirst { it.id == item.id }
        val removed = ordered.getOrNull(index) ?: return@withTransaction null
        val sets = dao.rows(removed.id)
        val partner = removed.groupId?.let { group -> ordered.firstOrNull { it.groupId == group && it.id != removed.id } }
        val timerWasFromItem = sets.any { it.id == workout.timerSetId }
        dao.deleteInstance(item.id)
        val remaining = dao.items(item.workoutId).sortedBy { it.position }
        normalize(remaining)
        if (timerWasFromItem || workout.activeInstanceId == item.id) dao.save(workout.copy(
            activeInstanceId = if (workout.activeInstanceId == item.id) remaining.firstOrNull()?.id else workout.activeInstanceId,
            timerEndsAt = workout.timerEndsAt.takeUnless { timerWasFromItem },
            timerMonotonicMs = workout.timerMonotonicMs.takeUnless { timerWasFromItem },
            timerRemainingMs = workout.timerRemainingMs.takeUnless { timerWasFromItem },
            timerSetId = workout.timerSetId.takeUnless { timerWasFromItem }
        ))
        dao.reviseRoutine(item.workoutId, System.currentTimeMillis())
        RemovedExercise(removed, sets, ordered.getOrNull(index - 1)?.id, ordered.getOrNull(index + 1)?.id, partner?.id)
    }

    suspend fun restoreExercise(snapshot: RemovedExercise) = db.withTransaction {
        val item = snapshot.item
        check(dao.workout(item.workoutId)?.status in listOf("DRAFT", "ACTIVE", "ROUTINE")) {
            "이 운동은 이미 종료되어 종목을 복원할 수 없습니다."
        }
        if (dao.instance(item.id) != null) return@withTransaction
        val remaining = dao.items(item.workoutId).toMutableList()
        val before = remaining.indexOfFirst { it.id == snapshot.beforeId }
        val after = remaining.indexOfFirst { it.id == snapshot.afterId }
        val index = when {
            before >= 0 -> before + 1
            after >= 0 -> after
            else -> item.position.coerceIn(0, remaining.size)
        }
        val neighbor = listOfNotNull(remaining.getOrNull(index - 1), remaining.getOrNull(index))
            .firstOrNull { it.id == snapshot.partnerId && it.groupId == null }
        val group = item.groupId.takeIf { neighbor != null }
        if (neighbor != null && group != null) {
            val partnerIndex = remaining.indexOfFirst { it.id == neighbor.id }
            remaining[partnerIndex] = neighbor.copy(groupId = group)
        }
        remaining.add(index, item.copy(groupId = group))
        normalize(remaining)
        snapshot.sets.forEach { dao.save(it) }
        dao.reviseRoutine(item.workoutId, System.currentTimeMillis())
    }
    suspend fun replace(item: WorkoutExercise, id: String) = db.withTransaction {
        val source = requireNotNull(dao.exercise(id)?.takeIf { it.deletedAt == null })
        require(!source.isCardio) { "유산소 종목은 근력 세트에 추가할 수 없습니다." }
        val current = requireNotNull(dao.instance(item.id))
        val workout = requireNotNull(dao.workout(current.workoutId))
        check(workout.status in listOf("DRAFT", "ACTIVE", "ROUTINE"))
        if (current.exerciseId == id) return@withTransaction
        val removed = dao.rows(item.id)
        for (row in removed) dao.deleteSet(row.id)
        val replacement = current.copy(exerciseId = id, nameKo = source.nameKo, nameEn = source.nameEn,
            equipment = source.equipment, primaryMuscle = source.primaryMuscle, secondaryMuscle = source.secondaryMuscle,
            restSeconds = null, weightMode = source.weightMode)
        dao.deleteProgressionPlan(planKey(current))
        val loadRecent = workout.routineId == null && workout.status in listOf("DRAFT", "ACTIVE")
        val sets = dao.seedExercise(workout, replacement, loadRecent)
        dao.trackProgressionPlan(workout, replacement, sets)
        if (removed.any { it.id == workout.timerSetId }) dao.save(workout.copy(
            timerEndsAt = null, timerMonotonicMs = null, timerRemainingMs = null, timerSetId = null, resumeRest = false
        ))
        dao.reviseRoutine(item.workoutId, System.currentTimeMillis())
    }
    private suspend fun saveExerciseRest(item: WorkoutExercise, seconds: Int?) {
        changeExercise(item.id) { it.copy(restSeconds = seconds) }
        dao.save(Setting(exerciseRestKey(item.exerciseId), seconds?.toString() ?: "default"))
    }

    suspend fun adjustExerciseRest(itemId: String, delta: Int, boot: Int?, fallbackMs: Long) = db.withTransaction {
        val item = requireNotNull(dao.instance(itemId))
        timer(item.workoutId, "adjustRest", delta * 1_000L, boot, fallbackMs, item)
    }

    suspend fun setExerciseRest(itemId: String, seconds: Int?, defaultSeconds: Int, currentBoot: Int?) = db.withTransaction {
        val item = requireNotNull(dao.instance(itemId))
        saveExerciseRest(item, seconds)
        val workout = requireNotNull(dao.workout(item.workoutId))
        if (workout.status == "ACTIVE") {
            val timerOwner = workout.timerSetId?.let { dao.set(it)?.instanceId }
            if (timerOwner == null || timerOwner == itemId) {
                val duration = seconds ?: defaultSeconds
                timer(workout.id, if (duration == 0) "stop" else "set", duration * 1_000L, currentBoot)
            }
        }
    }

    suspend fun timer(
        id: String, operation: String, value: Long = 0, currentBoot: Int? = null, fallbackMs: Long = 0,
        adjustedItem: WorkoutExercise? = null,
    ) = db.withTransaction {
        val w = requireNotNull(dao.workout(id))
        val now = System.currentTimeMillis()
        val mono = SystemClock.elapsedRealtime()
        val left = w.restRemaining(now, mono, currentBoot) ?: 0L
        val changed = when (operation) {
            "stop" -> {
                dao.save(Setting(REST_NOTICE_MARKER, ""))
                dao.save(Setting(REST_BUDGET, ""))
                w.copy(timerEndsAt = null, timerRemainingMs = null, timerMonotonicMs = null, timerSetId = null, resumeRest = false)
            }
            "pause" -> w.copy(timerEndsAt = null, timerRemainingMs = left.coerceAtLeast(0), timerMonotonicMs = null)
            "adjustRest" -> {
                val idleDuration = restBudget(w, dao.setting(REST_BUDGET)) ?: fallbackMs
                val duration = adjustedRestDuration(w.restRemaining(now, mono, currentBoot), idleDuration, value)
                if (adjustedItem != null) saveExerciseRest(adjustedItem, restDurationSeconds(duration))
                if (w.timerEndsAt == null) {
                    if (w.timerRemainingMs == null) {
                        dao.save(Setting(REST_BUDGET, "$id:$duration"))
                        dao.save(Setting(REST_NOTICE_MARKER, ""))
                        w
                    } else w.copy(timerRemainingMs = duration)
                } else w.copy(timerEndsAt = now + duration, timerMonotonicMs = mono + duration)
            }
            "startRest" -> if (w.status == "ACTIVE") {
                val duration = (w.timerRemainingMs ?: value).coerceIn(0L, 600_000L)
                dao.save(Setting(REST_NOTICE_MARKER, ""))
                if (w.timerRemainingMs == null) dao.save(Setting(REST_BUDGET, "$id:$duration"))
                if (duration > 0) w.copy(timerEndsAt = now + duration, timerMonotonicMs = mono + duration,
                    timerRemainingMs = null)
                else w.copy(timerRemainingMs = null, timerEndsAt = null, timerMonotonicMs = null)
            } else w
            "resume" -> if (w.status == "ACTIVE") w.copy(timerEndsAt = now + left.coerceAtLeast(0),
                timerMonotonicMs = mono + left.coerceAtLeast(0), timerRemainingMs = null) else w
            else -> {
                val duration = (if (operation == "set") value else left + value).coerceIn(0L, 600_000L)
                if (operation == "set") dao.save(Setting(REST_BUDGET, "$id:$duration"))
                when {
                    w.timerEndsAt != null ->
                        w.copy(timerEndsAt = now + duration, timerRemainingMs = null, timerMonotonicMs = mono + duration)
                    w.timerRemainingMs != null -> w.copy(timerRemainingMs = duration)
                    else -> {
                        dao.save(Setting(REST_NOTICE_MARKER, ""))
                        w
                    }
                }
            }
        }
        dao.save(changed.copy(updatedAt = now))
    }
}

internal data class RemovedExercise(
    val item: WorkoutExercise,
    val sets: List<WorkoutSet>,
    val beforeId: String?,
    val afterId: String?,
    val partnerId: String?
)
