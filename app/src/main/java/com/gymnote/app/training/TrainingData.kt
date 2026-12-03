package com.gymnote.app.training

import androidx.room.withTransaction
import com.gymnote.app.data.*
import kotlinx.coroutines.flow.first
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
internal class TrainingEdits(private val db: GymDatabase) {
    private val dao = db.dao()
    suspend fun changeWorkout(id: String, change: (Workout) -> Workout) = db.withTransaction {
        val old = requireNotNull(dao.workout(id))
        dao.save(change(old).copy(updatedAt = System.currentTimeMillis()))
    }
    suspend fun changeSet(id: String, change: (WorkoutSet) -> WorkoutSet) = db.withTransaction {
        val row = requireNotNull(dao.set(id))
        val item = requireNotNull(dao.instance(row.instanceId))
        check(dao.workout(item.workoutId)?.status in listOf("DRAFT", "ACTIVE", "ROUTINE")) { "운동 상태를 확인해 주세요." }
        dao.save(change(row))
    }
    suspend fun addSet(itemId: String, before: String? = null) = db.withTransaction {
        val rows = dao.rows(itemId).sortedBy { it.position }
        val p = if (before == null) rows.size else rows.indexOfFirst { it.id == before }.takeIf { it >= 0 } ?: rows.size
        val source = rows.getOrNull(p) ?: rows.lastOrNull() ?: WorkoutSet(instanceId = itemId)
        for ((index, row) in rows.withIndex()) if (index >= p) dao.save(row.copy(position = index + 1))
        dao.save(source.copy(id = UUID.randomUUID().toString(), position = p, done = false, completedAt = null, rpe = null))
    }
    suspend fun move(item: WorkoutExercise, offset: Int) = db.withTransaction {
        val rows = dao.items(item.workoutId).sortedBy { it.position }.toMutableList()
        val from = rows.indexOfFirst { it.id == item.id }; val to = from + offset
        if (from < 0 || to !in rows.indices) return@withTransaction
        rows.add(to, rows.removeAt(from))
        normalize(rows)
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
    }
    suspend fun remove(item: WorkoutExercise) = db.withTransaction {
        dao.deleteInstance(item.id)
        normalize(dao.items(item.workoutId).sortedBy { it.position })
    }
    suspend fun replace(item: WorkoutExercise, id: String) = db.withTransaction {
        val source = dao.exercises().first().first { it.id == id && it.deletedAt == null }
        for (row in dao.rows(item.id)) dao.deleteSet(row.id)
        dao.save(item.copy(exerciseId = id, nameKo = source.nameKo, nameEn = source.nameEn, equipment = source.equipment,
            primaryMuscle = source.primaryMuscle, secondaryMuscle = source.secondaryMuscle, restSeconds = null))
        dao.save(WorkoutSet(instanceId = item.id))
    }
    suspend fun timer(id: String, operation: String, value: Long = 0) = changeWorkout(id) { w ->
        val now = System.currentTimeMillis()
        val left = w.timerEndsAt?.minus(now) ?: w.timerRemainingMs ?: 0L
        when (operation) {
            "stop" -> w.copy(timerEndsAt = null, timerRemainingMs = null)
            "pause" -> w.copy(timerEndsAt = null, timerRemainingMs = left.coerceAtLeast(0))
            "resume" -> if (w.status == "ACTIVE") w.copy(timerEndsAt = now + left.coerceAtLeast(0), timerRemainingMs = null) else w
            else -> {
                val duration = (if (operation == "set") value else left + value).coerceIn(0L, 600_000L)
                if (w.timerEndsAt != null || w.status == "ACTIVE" && w.timerRemainingMs == null) w.copy(timerEndsAt = now + duration, timerRemainingMs = null)
                else w.copy(timerEndsAt = null, timerRemainingMs = duration)
            }
        }
    }
}
