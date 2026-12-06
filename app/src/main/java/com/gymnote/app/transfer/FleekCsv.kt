package com.gymnote.app.transfer

import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import java.io.InputStream
import java.math.RoundingMode
import java.security.DigestInputStream
import java.security.MessageDigest
import com.gymnote.app.data.exerciseCsvNameKey
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import java.util.UUID

internal val fleekColumns = listOf("Date", "Exercise", "Weight(kg)", "Reps", "Duration(s)", "Distance(m)",
    "Rpe", "Set type", "Grip type")
private val seoul = ZoneId.of("Asia/Seoul")
private val setNames = mapOf("normal" to "일반", "regular" to "일반", "warmup" to "웜업", "warm-up" to "웜업",
    "warm up" to "웜업", "drop" to "드랍", "drop set" to "드랍", "superset" to "슈퍼",
    "super" to "슈퍼", "compound" to "컴파운드", "tri" to "트라이", "amrap" to "암랩",
    "failure" to "실패", "assisted" to "보조")
private val gripNames = mapOf("normal" to "노멀", "overhand" to "오버핸드", "underhand" to "언더핸드",
    "neutral" to "뉴트럴", "wide" to "와이드", "close" to "클로즈", "alternate" to "얼터네이트")

internal class FleekCsvFile private constructor(
    val hash: String,
    val rows: List<CsvTransfer.Row>,
    val durationCount: Int,
    val distanceCount: Int,
    val unsupportedRpeCount: Int,
    val unknownTypeCount: Int,
    val unknownGripCount: Int,
) {
    val importKey = "csv:fleek:file:$hash"
    val workoutCount = rows.distinctBy { it.workout.id }.size
    val setsWithoutReps = rows.count { !it.set.done }
    val counts = rows.groupingBy { it.item.nameKo }.eachCount()
    val firstDate = rows.minOf { it.workout.date }
    val lastDate = rows.maxOf { it.workout.date }

    companion object {
        fun read(input: InputStream): FleekCsvFile {
            val digest = MessageDigest.getInstance("SHA-256")
            val source = ArrayList<RawSet>()
            var number = 0
            DigestInputStream(input, digest).bufferedReader(Charsets.UTF_8).use { reader ->
                Csv.read(reader) { cells ->
                    number++
                    if (number == 1) {
                        require(cells.map(String::trim) == fleekColumns) { "플릭 CSV 헤더가 일치하지 않습니다." }
                    } else if (cells.size != 1 || cells[0].isNotBlank()) {
                        require(source.size < 50_000 && cells.size == fleekColumns.size) { "CSV ${number}행의 열 또는 세트 수를 확인하세요." }
                        source.add(parseSet(number, cells))
                    }
                }
            }
            require(source.isNotEmpty()) { "가져올 세트가 없습니다." }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            fun id(kind: String, index: Int) = UUID.nameUUIDFromBytes("fleek:$hash:$kind:$index".toByteArray()).toString()
            val rows = source.groupBy { it.date }.values.flatMapIndexed { workoutIndex, group ->
                val first = group.first()
                val time = first.timestamp.atZone(seoul)
                val stamp = first.timestamp.toEpochMilli()
                val date = time.toLocalDate().toString()
                val workout = Workout(id = id("workout", workoutIndex), title = "${date} CSV 운동",
                    status = "FINISHED", date = date, zoneId = seoul.id,
                    startedAt = stamp, createdAt = stamp, updatedAt = stamp)
                var item: WorkoutExercise? = null
                var setPosition = 0
                group.map { raw ->
                    val current = item?.takeIf { it.nameKo == raw.name } ?: WorkoutExercise(
                        id = id("exercise", raw.index), workoutId = workout.id,
                        exerciseId = raw.name, nameKo = raw.name, position = (item?.position ?: -1) + 1,
                    ).also { item = it; setPosition = 0 }
                    CsvTransfer.Row(workout, current, WorkoutSet(
                        id = id("set", raw.index), instanceId = current.id, position = setPosition++,
                        weightMg = raw.weight, originalWeight = raw.weightText, reps = raw.reps,
                        done = (raw.reps ?: 0) > 0, completedAt = stamp.takeIf { (raw.reps ?: 0) > 0 }, rpe = raw.rpe, type = raw.type, grip = raw.grip,
                    ))
                }
            }
            return FleekCsvFile(hash, rows, source.count { it.duration }, source.count { it.distance },
                source.count { it.unsupportedRpe }, source.count { it.unknownType }, source.count { it.unknownGrip })
        }
    }
}

internal fun fleekMappingKey(name: String): String = "csv:fleek:exercise:" + mappingDigest(name)

internal fun fleekNormalizedMappingKey(name: String): String =
    "csv:fleek:exercise:normalized:" + mappingDigest(exerciseCsvNameKey(name))

private fun mappingDigest(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

private data class RawSet(
    val index: Int, val date: String, val timestamp: Instant, val name: String, val weight: Long?,
    val weightText: String?, val reps: Int?, val duration: Boolean, val distance: Boolean, val rpe: Double?,
    val unsupportedRpe: Boolean, val type: String, val grip: String, val unknownType: Boolean, val unknownGrip: Boolean,
)

private fun parseSet(number: Int, cells: List<String>): RawSet {
    fun optional(index: Int) = cells[index].trim()
        .takeUnless { it.isEmpty() || it == "-" || it.equals("null", ignoreCase = true) }
    fun <T> field(index: Int, parse: () -> T): T = try {
        parse()
    } catch (failure: RuntimeException) {
        throw IllegalArgumentException("CSV ${number}행 · ${fleekColumns[index]} · 원본 값 «${cells[index]}»", failure)
    }

    val date = optional(0)
    val timestamp = field(0) { parseFleekTime(requireNotNull(date)) }
    val name = field(1) { requireNotNull(optional(1)) }
    val weightText = optional(2)
    val weight = field(2) {
        weightText?.toBigDecimal()?.also { require(it.signum() >= 0) }
            ?.movePointRight(6)?.setScale(0, RoundingMode.UNNECESSARY)?.longValueExact()
    }
    val reps = field(3) { optional(3)?.toBigDecimal()?.intValueExact()?.also { require(it >= 0) } }
    val rawRpe = field(6) { optional(6)?.toDouble()?.also { require(it.isFinite()) } }
        ?.takeUnless { it == -1.0 }
    val rpe = rawRpe?.takeIf { it in 0.0..10.0 }
    val type = optional(7) ?: "일반"
    val grip = optional(8) ?: "노멀"
    val normalizedType = setNames[type.lowercase(Locale.ROOT)] ?: type
    val normalizedGrip = gripNames[grip.lowercase(Locale.ROOT)] ?: grip
    return RawSet(number, requireNotNull(date), timestamp, name, weight, weightText, reps,
        optional(4) != null, optional(5) != null, rpe, rawRpe != null && rpe == null,
        normalizedType, normalizedGrip, normalizedType !in com.gymnote.app.training.setTypes,
        normalizedGrip !in com.gymnote.app.training.gripTypes)
}

private fun parseFleekTime(value: String): Instant {
    val iso = value.replace(Regex("^(\\d{4}-\\d{2}-\\d{2}) +"), "$1T")
        .replace(Regex(" +(?=(?:UTC|Z|[+-]\\d{2}:?\\d{2})$)"), "")
        .replace(Regex("UTC$"), "Z")
        .replace(Regex("([+-]\\d{2})(\\d{2})$"), "$1:$2")
    val timestamp = runCatching { OffsetDateTime.parse(iso).toInstant() }.getOrElse {
        LocalDateTime.parse(iso).toInstant(ZoneOffset.UTC)
    }
    require(timestamp.atZone(seoul).year in 1900..2100)
    return timestamp
}
