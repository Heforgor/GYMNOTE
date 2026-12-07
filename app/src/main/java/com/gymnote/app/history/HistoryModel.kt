package com.gymnote.app.history

import androidx.room.withTransaction
import com.gymnote.app.data.*
import com.gymnote.app.metrics.SHOW_WORKOUT_ENERGY
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.*
import java.time.format.DateTimeFormatter
import com.gymnote.app.metrics.workoutEnergyKcal
import com.gymnote.app.training.copySetForInsertion

internal val timeDisplay: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(java.time.format.ResolverStyle.STRICT)
internal const val trashDays = 30L
internal const val dayMs = 86_400_000L

internal data class HistoryOptions(
    val unit: String = "kg",
    val sundayFirst: Boolean = false,
    val warmup: Boolean = false,
    val drop: Boolean = true,
    val brzycki: Boolean = false,
    val clock24: Boolean = true,
    val showWorkoutEnergy: Boolean = true,
) {
    fun includes(set: WorkoutSet): Boolean = set.done &&
        (warmup || set.type != "웜업") && (drop || set.type != "드랍")
}

internal fun List<Setting>.historyOptions(): HistoryOptions {
    val values = associate { it.key to it.value }
    return HistoryOptions(if (values["unit"] == "lb") "lb" else "kg", values["weekStart"] == "Sunday",
        values["includeWarmup"] == "true", values["includeDrop"] != "false",
        values["formula"] == "Brzycki", values["clock24"] != "false",
        showWorkoutEnergy = values[SHOW_WORKOUT_ENERGY] != "false")
}

internal fun weightText(mg: Long?, unit: String): String {
    if (mg == null) return ""
    return BigDecimal.valueOf(mg, 6)
        .divide(if (unit == "lb") BigDecimal("0.45359237") else BigDecimal.ONE, 6, RoundingMode.HALF_UP)
        .stripTrailingZeros().toPlainString()
}

internal fun parseWeight(text: String, unit: String): Long? {
    if (text.isBlank()) return null
    require(text.matches(Regex("[0-9]{1,8}(?:[.][0-9]{1,6})?"))) { "중량은 0 이상의 숫자로 입력하세요." }
    val kg = text.toBigDecimal().multiply(if (unit == "lb") BigDecimal("0.45359237") else BigDecimal.ONE)
    return kg.movePointRight(6).setScale(0, RoundingMode.HALF_UP).longValueExact()
}

internal fun inTrash(deletedAt: Long?, now: Long): Boolean =
    deletedAt != null && deletedAt > now - trashDays * dayMs

internal fun monthGrid(month: YearMonth, sundayFirst: Boolean): List<LocalDate?> {
    val first = month.atDay(1)
    val offset = (first.dayOfWeek.value - if (sundayFirst) 0 else 1) % 7
    val size = (offset + month.lengthOfMonth() + 6) / 7 * 7
    return List(size) { index ->
        (index - offset + 1).takeIf { it in 1..month.lengthOfMonth() }?.let(month::atDay)
    }
}

internal fun visibleHistory(
    workouts: List<Workout>, instances: List<WorkoutExercise>, month: String,
    day: String?, query: String?,
): List<Workout> {
    val needle = query?.trim().orEmpty()
    val hits = if (needle.isEmpty()) emptySet() else instances.asSequence().filter {
        it.nameKo.contains(needle, true) || it.nameEn.contains(needle, true)
    }.map { it.workoutId }.toSet()
    return workouts.asSequence().filter { it.status == "FINISHED" && it.deletedAt == null }
        .filter { w ->
            if (query == null) w.date.startsWith(month) && (day == null || w.date == day)
            else needle.isEmpty() || w.title.contains(needle, true) || w.id in hits
        }.sortedWith(compareByDescending<Workout> { it.date }.thenByDescending { it.startedAt ?: it.createdAt })
        .toList()
}

internal data class LoggedExercise(val item: WorkoutExercise, val sets: List<WorkoutSet>)
internal data class LoggedWorkout(val row: Workout, val exercises: List<LoggedExercise>)

private suspend fun readLog(dao: GymDao, id: String): LoggedWorkout {
    val row = requireNotNull(dao.workout(id)) { "기록을 찾을 수 없습니다." }
    require(row.status == "FINISHED" && row.deletedAt == null) { "이 기록은 편집할 수 없습니다." }
    val exercises = dao.items(id).sortedBy { it.position }.map {
        LoggedExercise(it, dao.rows(it.id).sortedBy { set -> set.position })
    }
    return LoggedWorkout(row, exercises)
}

internal suspend fun loadLog(db: GymDatabase, id: String): LoggedWorkout =
    db.withTransaction { readLog(db.dao(), id) }

internal data class SetInput(
    val row: WorkoutSet, val weight: String, val reps: String, val unit: String
) {
    fun materialize(position: Int, timedHold: Boolean = false): WorkoutSet {
        val unchanged = weight == weightText(row.weightMg, unit)
        val mg = if (unchanged) row.weightMg else parseWeight(weight, unit)
        val count = if (reps.isBlank()) null else reps.toIntOrNull()?.takeIf { it >= 0 }
            ?: throw IllegalArgumentException("횟수는 0 이상의 정수로 입력하세요.")
        val recordedHold = timedHold && row.holdMillis()?.let { it > 0 } == true
        require(!row.done || recordedHold || count != null && count > 0) { "완료 세트의 횟수를 입력하세요." }
        return row.copy(position = position, weightMg = mg, reps = count,
            originalUnit = if (unchanged) row.originalUnit else unit,
            originalWeight = if (unchanged) row.originalWeight else weight.ifBlank { null },
            completedAt = if (row.done) row.completedAt else null)
    }
}

internal data class ExerciseInput(val row: WorkoutExercise, val sets: List<SetInput>)

internal data class HistoryDraft(
    val base: LoggedWorkout?,
    val row: Workout,
    val date: String,
    val time: String,
    val minutes: String,
    val exercises: List<ExerciseInput>,
    val unit: String,
) {
    fun add(ex: Exercise, replaceId: String? = null, recentSets: List<WorkoutSet> = emptyList()): HistoryDraft {
        require(!ex.isCardio) { "유산소 종목은 근력 세트에 추가할 수 없습니다." }
        val instance = WorkoutExercise(workoutId = row.id, exerciseId = ex.id, nameKo = ex.nameKo,
            nameEn = ex.nameEn, primaryMuscle = ex.primaryMuscle, secondaryMuscle = ex.secondaryMuscle,
            equipment = ex.equipment, weightMode = ex.weightMode)
        val sets = recentSets.map { previous ->
            val row = WorkoutSet(instanceId = instance.id, weightMg = previous.weightMg, reps = previous.reps)
            SetInput(row, weightText(row.weightMg, unit), row.reps?.toString().orEmpty(), unit)
        }.ifEmpty { listOf(newSet(instance.id, unit)) }
        val addition = ExerciseInput(instance, sets)
        return copy(exercises = if (replaceId == null) exercises + addition else exercises.map {
            if (it.row.id == replaceId) addition else it
        })
    }

    fun withValidSetsCompleted(): HistoryDraft = copy(exercises = exercises.map { item ->
        if (item.row.isTimedHold) item else item.copy(sets = item.sets.map { set ->
            val valid = runCatching {
                val input = set.copy(row = set.row.copy(done = false)).materialize(0)
                requireSetCompletion(item.row, listOf(input), 0L)
            }.isSuccess
            set.copy(row = set.row.copy(done = valid))
        })
    })

    fun result(now: Long): LoggedWorkout {
        require(row.title.isNotBlank()) { "운동 이름을 입력하세요." }
        val local = runCatching { LocalDate.parse(date) }.getOrNull()
        require(local != null && local.year in 1900..2100) { "날짜를 확인하세요 (YYYY-MM-DD)." }
        val clock = runCatching { LocalTime.parse(time, timeDisplay) }.getOrNull()
        require(clock != null || time.isBlank() && base != null && base.row.startedAt == null) {
            "시작 시간을 확인하세요 (HH:mm)."
        }
        val durationMinutes = minutes.toLongOrNull()
        require(durationMinutes != null && durationMinutes in 0..60L * 24 * 365) { "운동 시간(분)을 확인하세요." }
        val source = base?.row
        val zone = ZoneId.of(row.zoneId)
        val existingStart = source?.startedAt?.let { Instant.ofEpochMilli(it).atZone(zone) }
        val resolved = clock?.let { LocalDateTime.of(local, it) }
        val changedTime = resolved != null && (existingStart == null || source.date != date ||
            existingStart.format(timeDisplay) != time)
        require(!changedTime || zone.rules.getValidOffsets(requireNotNull(resolved)).isNotEmpty()) {
            "해당 날짜에 존재하지 않는 현지 시각입니다."
        }
        val start = if (changedTime) requireNotNull(resolved).atZone(zone).toInstant().toEpochMilli() else source?.startedAt
        require(start == null || start <= now || start == source?.startedAt) { "미래 운동은 기록할 수 없습니다." }
        val durationChanged = source == null || source.elapsedMs / 60_000 != durationMinutes
        val elapsed = if (durationChanged) durationMinutes * 60_000 else requireNotNull(source).elapsedMs
        val end = when {
            start == null -> source?.endedAt
            source == null || durationChanged -> start + elapsed
            !changedTime -> source.endedAt
            source.endedAt == null || source.startedAt == null -> start + elapsed
            else -> start + (source.endedAt - source.startedAt)
        }
        val groups = exercises.withIndex().filter { it.value.row.groupId != null }.groupBy { it.value.row.groupId }
        val items = exercises.mapIndexed { i, e ->
            val group = e.row.groupId?.takeIf {
                val pair = groups[it].orEmpty()
                pair.size == 2 && pair[1].index - pair[0].index == 1
            }
            LoggedExercise(e.row.copy(position = i, groupId = group),
                e.sets.mapIndexed { n, set -> set.materialize(n, timedHold = e.row.isTimedHold) })
        }
        require(items.isNotEmpty()) { "운동을 하나 이상 추가하세요." }
        val changed = row.copy(title = row.title.trim(), date = date, startedAt = start, endedAt = end,
            elapsedMs = elapsed, estimatedKcal = row.estimatedKcal.takeUnless { durationChanged || source?.date != date },
            status = "FINISHED", activeSlot = null, updatedAt = now)
        return LoggedWorkout(changed, items)
    }
}

internal fun newSet(instanceId: String, unit: String, previous: SetInput? = null, position: Int = 0): SetInput {
    val seed = WorkoutSet(instanceId = instanceId, weightMg = previous?.row?.weightMg,
        reps = previous?.row?.reps, originalUnit = previous?.row?.originalUnit ?: unit,
        originalWeight = previous?.row?.originalWeight)
    return SetInput(copySetForInsertion(seed, position), previous?.weight.orEmpty(),
        previous?.reps.orEmpty(), previous?.unit ?: unit)
}

internal fun editDraft(source: LoggedWorkout?, unit: String, defaultDate: String,
    now: ZonedDateTime = ZonedDateTime.now()): HistoryDraft {
    val row = source?.row ?: Workout(title = "오전 운동", status = "FINISHED", activeSlot = null,
        date = defaultDate, zoneId = now.zone.id).let {
        it.copy(title = "${it.date} ${if (now.hour < 12) "오전" else "오후"} 운동")
    }
    val start = row.startedAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.of(row.zoneId)) } ?: now.takeIf { source == null }
    val exercises = source?.exercises.orEmpty().map { e ->
        ExerciseInput(e.item, e.sets.map { SetInput(it, weightText(it.weightMg, unit), it.reps?.toString().orEmpty(), unit) })
    }
    return HistoryDraft(source, row, row.date, start?.format(timeDisplay).orEmpty(), (row.elapsedMs / 60_000).toString(), exercises, unit)
}

internal suspend fun saveHistory(db: GymDatabase, draft: HistoryDraft): String {
    val saved = draft.result(System.currentTimeMillis())
    val dao = db.dao()
    db.withTransaction {
        val old = draft.base
        if (old == null) {
            check(dao.workout(saved.row.id) == null) { "이미 저장된 기록입니다." }
        } else {
            check(readLog(dao, old.row.id) == old) { "기록이 변경되었습니다. 편집을 닫고 다시 열어 주세요." }
        }
        val row = saved.row
        val energyChanged = old == null || old.row.date != row.date || old.row.elapsedMs != row.elapsedMs
        val estimate = if (energyChanged) workoutEnergyKcal(dao.latestWorkoutWeight(row.date), row.elapsedMs)
            else row.estimatedKcal
        dao.save(row.copy(estimatedKcal = estimate))
        val keepItems = saved.exercises.map { it.item.id }.toSet()
        val keepSets = saved.exercises.flatMap { e -> e.sets.map { it.id } }.toSet()
        old?.exercises.orEmpty().forEach { e ->
            if (e.item.id !in keepItems) dao.deleteInstance(e.item.id)
            else e.sets.filter { it.id !in keepSets }.forEach { dao.deleteSet(it.id) }
        }
        saved.exercises.forEach { e ->
            dao.save(e.item)
            e.sets.forEach { dao.save(it) }
        }
    }
    return saved.row.id
}
