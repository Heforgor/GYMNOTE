package com.gymnote.app.transfer

import androidx.room.withTransaction
import com.gymnote.app.data.*
import kotlinx.coroutines.flow.first
import java.io.Reader
import java.io.Writer
import java.time.LocalDate
import java.time.ZoneId

internal val csvTypes = listOf("운동", "세트", "신체", "루틴", "메모")
private val setColumns = listOf("workout_id", "title", "date", "timezone", "elapsed_ms", "instance_id", "exercise_id", "exercise_name",
    "exercise_position", "set_id", "set_position", "weight_mg", "reps", "completed", "type", "grip", "rpe", "body_weight_mode")

internal class CsvTransfer(private val db: GymDatabase) {
    suspend fun export(kind: String, from: LocalDate?, to: LocalDate?, output: Writer) = db.withTransaction {
        val dao = db.dao()
        fun allowed(date: String) = (from == null || date >= from.toString()) && (to == null || date <= to.toString())
        fun line(values: List<Any?>) {
            output.appendLine(values.joinToString(",") { Csv.field(it?.toString().orEmpty()) })
        }
        val workouts = dao.workouts().first()
        val finished = workouts.filter { it.status == "FINISHED" && it.deletedAt == null && allowed(it.date) }
        when (kind) {
            "운동" -> {
                line(listOf("id", "date", "timezone", "title", "elapsed_ms", "rating", "memo"))
                finished.forEach { line(listOf(it.id, it.date, it.zoneId, it.title, it.elapsedMs, it.rating, it.memo)) }
            }
            "세트" -> {
                line(setColumns)
                finished.forEach { w ->
                    dao.items(w.id).forEach { item ->
                        dao.rows(item.id).forEach { row ->
                            line(listOf(w.id, w.title, w.date, w.zoneId, w.elapsedMs, item.id, item.exerciseId,
                                item.nameKo, item.position, row.id, row.position, row.weightMg, row.reps,
                                row.done, row.type, row.grip, row.rpe, item.weightMode))
                        }
                    }
                }
            }
            "신체" -> {
                line(listOf("id", "date", "weight_kg", "fat_percent", "muscle_kg", "height_cm", "bmr_kcal"))
                dao.bodies().first().filter { it.deletedAt == null && allowed(it.date) }.forEach {
                    line(listOf(it.id, it.date, it.weightKg, it.fatPercent, it.muscleKg, it.heightCm, it.bmr))
                }
            }
            "루틴" -> {
                line(listOf("id", "date", "title", "memo", "exercise_id", "exercise_name", "position", "planned_weight_mg", "reps"))
                workouts.filter { it.status == "ROUTINE" && it.deletedAt == null && allowed(it.date) }.forEach { w ->
                    dao.items(w.id).forEach { item ->
                        dao.rows(item.id).forEach { line(listOf(w.id, w.date, w.title, w.memo, item.exerciseId,
                            item.nameKo, item.position, it.weightMg, it.reps)) }
                    }
                }
            }
            "메모" -> {
                line(listOf("id", "exercise_id", "created_utc_ms", "pinned", "note"))
                dao.notes().first().filter { it.deletedAt == null && allowed(
                    java.time.Instant.ofEpochMilli(it.createdAt).atZone(ZoneId.systemDefault()).toLocalDate().toString()
                ) }.forEach { line(listOf(it.id, it.exerciseId, it.createdAt, it.pinned, it.text)) }
            }
            else -> error("지원하지 않는 CSV 종류입니다.")
        }
        output.flush()
    }

    fun parse(input: Reader): List<Row> {
        val output = ArrayList<Row>()
        val usedIds = hashSetOf<String>()
        var number = 0
        Csv.read(input) { cells ->
            number++
            try {
                require(cells.size == setColumns.size)
                if (number == 1) {
                    require(cells.mapIndexed { index, c -> if (index == 0) c.removePrefix("\uFEFF") else c } == setColumns)
                } else {
                    require(output.size < 50_000 && usedIds.add(cells[9]))
                    val workout = Workout(id = csvId(cells[0]), title = cells[1].takeIf(String::isNotBlank) ?: error("운동 제목 누락"),
                        status = "FINISHED", date = LocalDate.parse(cells[2]).also { require(it.year in 1900..2100) }.toString(),
                        zoneId = ZoneId.of(cells[3]).id, elapsedMs = cells[4].toLong().also { require(it in 0..31_536_000_000) })
                    val item = WorkoutExercise(id = csvId(cells[5]), workoutId = workout.id, exerciseId = csvId(cells[6]),
                        nameKo = cells[7], position = nonnegative(cells[8]), weightMode = cells[17].ifBlank { "external" })
                    val set = WorkoutSet(id = csvId(cells[9]), instanceId = item.id, position = nonnegative(cells[10]),
                        weightMg = cells[11].takeIf(String::isNotBlank)?.toLong()?.also { require(it >= 0) },
                        reps = cells[12].takeIf(String::isNotBlank)?.let(::nonnegative),
                        done = cells[13].toBooleanStrict(), type = cells[14], grip = cells[15],
                        rpe = cells[16].takeIf(String::isNotBlank)?.toDouble()?.also { require(it in 0.0..10.0) })
                    output.add(Row(workout, item, set))
                }
            } catch (_: Exception) {
                throw IllegalArgumentException("CSV ${number}행의 형식을 확인해 주세요.")
            }
        }
        require(output.isNotEmpty()) { "가져올 세트가 없습니다." }
        return output
    }

    suspend fun import(rows: List<Row>, mappings: Map<String, String>): Pair<Int, Int> = db.withTransaction {
        val dao = db.dao()
        var inserted = 0
        var skipped = 0
        for (group in rows.groupBy { it.workout.id }.values) {
            val first = group.first().workout
            require(group.all { it.workout.copy(createdAt = first.createdAt, updatedAt = first.updatedAt) == first }) { "한 운동의 날짜나 제목이 여러 값입니다." }
            val previous = dao.workout(first.id)
            if (previous != null) {
                val sameRecord = previous.status == "FINISHED" && previous.deletedAt == null &&
                    previous.title == first.title && previous.date == first.date && previous.elapsedMs == first.elapsedMs &&
                    previous.zoneId == first.zoneId
                val sameRows = group.all { input ->
                    val set = dao.set(input.set.id)
                    val item = dao.instance(input.item.id)
                    item?.workoutId == first.id && item.nameKo == input.item.nameKo && item.position == input.item.position &&
                        set?.instanceId == input.item.id && set.position == input.set.position &&
                        set.weightMg == input.set.weightMg && set.reps == input.set.reps && set.done == input.set.done &&
                        set.type == input.set.type && set.grip == input.set.grip && set.rpe == input.set.rpe
                }
                require(sameRecord && sameRows) { "동일 ID의 다른 기록이 있습니다. 전체 가져오기를 취소했습니다." }
                skipped++
                continue
            }
            dao.save(first)
            for (sets in group.groupBy { it.item.id }.values) {
                val item = sets.first().item
                require(sets.all { it.item == item } && dao.instance(item.id) == null) { "종목 ID가 중복되었습니다." }
                val mapped = requireNotNull(dao.exercise(mappings[item.exerciseId] ?: item.exerciseId)
                    ?.takeIf { !it.isCardio }) { "근력 운동 종목을 연결하세요." }
                dao.save(item.copy(exerciseId = mapped.id, nameKo = item.nameKo.ifBlank { mapped.nameKo },
                    nameEn = mapped.nameEn, primaryMuscle = mapped.primaryMuscle,
                    secondaryMuscle = mapped.secondaryMuscle, equipment = mapped.equipment))
                for (row in sets) {
                    require(dao.set(row.set.id) == null) { "세트 ID가 중복되었습니다." }
                    dao.save(row.set)
                }
            }
            inserted++
        }
        inserted to skipped
    }

    data class Row(val workout: Workout, val item: WorkoutExercise, val set: WorkoutSet)
    private fun nonnegative(value: String) = value.toInt().also { require(it >= 0) }
    private fun csvId(value: String) = value.also { require(it.matches(Regex("[a-zA-Z0-9_-]{1,128}"))) }
}
