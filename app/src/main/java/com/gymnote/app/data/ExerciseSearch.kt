package com.gymnote.app.data

import java.text.Normalizer
import java.util.Locale

private val wordsPattern = Regex("[\\p{L}\\p{N}]+")
private val aliasSeparator = Regex("[,;|\\n]")
private val initialRange = 'ᄀ'..'ᄒ'

private fun words(value: String): List<String> =
    wordsPattern.findAll(Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(Locale.ROOT))
        .map { it.value }.toList()

internal fun exerciseSearchKey(value: String): String = words(value).joinToString("")
    .replace("렛풀다운", "랫풀다운")

// A generic pulldown name refers to the standard lat pulldown, with no grip or equipment variant implied.
private val latPulldownNames = setOf("랫풀다운", "latpulldown", "랫풀")

internal fun exerciseCsvNameKey(value: String): String = exerciseSearchKey(value).let { if (it in latPulldownNames) "latpulldown" else it }
private const val standardLatPulldown = "exercises-dataset:0150"

private class ExerciseSearchText(value: String) {
    private val pieces = words(value)
    val key = pieces.joinToString("").replace("렛풀다운", "랫풀다운")
    val initials = key.map { letter ->
        if (letter in '가'..'힣') ('ᄀ'.code + (letter.code - '가'.code) / 588).toChar() else letter
    }.joinToString("")
    val acronym = if (pieces.size >= 2 && pieces.all { it.first() in 'a'..'z' })
        pieces.joinToString("") { it.first().toString() } else ""
}

private data class MovementTerm(val category: String, val token: String, val alternatives: List<String>)

private fun term(category: String, token: String, vararg names: String) =
    MovementTerm(category, token, names.map(::exerciseSearchKey))

private val movementTerms = listOf(
    term("equipment", "barbell", "barbell", "바벨"),
    term("equipment", "dumbbell", "dumbbell", "덤벨"),
    term("equipment", "cable", "cable", "케이블"),
    term("equipment", "smith", "smith", "스미스"),
    term("equipment", "kettlebell", "kettlebell", "케틀벨"),
    term("equipment", "band", "resistance band", "band", "밴드"),
    term("equipment", "machine", "machine", "lever", "머신"),
    term("equipment", "bodyweight", "bodyweight", "맨몸"),
    term("angle", "incline", "incline", "인클라인"),
    term("angle", "decline", "decline", "디클라인"),
    term("angle", "flat", "flat", "플랫"),
    term("pose", "seated", "seated", "sitting", "시티드", "앉아서"),
    term("pose", "standing", "standing", "스탠딩", "서서"),
    term("pose", "lying", "lying", "라잉", "누워서"),
    term("pose", "kneeling", "kneeling", "닐링", "무릎"),
    term("grip", "wide", "wide grip", "wide", "와이드"),
    term("grip", "close", "close grip", "narrow", "클로즈", "좁은"),
    term("grip", "neutral", "neutral grip", "뉴트럴"),
    term("grip", "reverse", "reverse grip", "underhand", "리버스그립", "언더핸드"),
    term("side", "single", "one arm", "single arm", "one leg", "single leg", "원암", "싱글레그"),
    term("movement", "pulldown", "pulldown", "풀다운"),
    term("movement", "pullup", "pullup", "풀업"),
    term("movement", "chinup", "chinup", "친업"),
    term("movement", "pushup", "pushup", "푸시업"),
    term("movement", "press", "press", "프레스"),
    term("movement", "row", "row", "로우"),
    term("movement", "fly", "fly", "플라이"),
    term("movement", "raise", "raise", "레이즈"),
    term("movement", "curl", "curl", "컬"),
    term("movement", "extension", "extension", "익스텐션"),
    term("movement", "squat", "squat", "스쿼트"),
    term("movement", "deadlift", "deadlift", "데드리프트"),
)

private val englishRow = Regex("(?<!nar)row")

private fun movementProfile(vararg keys: String): Map<String, Set<String>> =
    movementTerms.filter { term -> keys.any { key ->
        term.alternatives.any { label ->
            if (label == "row") englishRow.containsMatchIn(key) else key.contains(label)
        }
    } }
        .groupBy({ it.category }, { it.token }).mapValues { it.value.toSet() }

private fun compatible(source: Map<String, Set<String>>, target: Map<String, Set<String>>): Boolean =
    source.all { (category, requested) ->
        val actual = target[category].orEmpty()
        actual.isEmpty() || actual.containsAll(requested) ||
            (category == "equipment" && requested == setOf("machine") && "smith" in actual)
    }

private val legacyCatalogLabels by lazy {
    Catalog.entries.filter { it.id in catalogDuplicateSources }.groupBy(::catalogTargetId)
        .mapValues { (_, sources) -> sources.flatMap { listOf(it.nameKo, it.nameEn) + it.aliases.split(aliasSeparator) } }
}

private fun catalogTargetId(row: Exercise) = canonicalExerciseId(row.id)

internal enum class CsvExactStatus { MATCHED, NO_EXACT_LABEL, CONDITION_CONFLICT, AMBIGUOUS }

internal data class CsvExactMatch(val status: CsvExactStatus, val exercise: Exercise? = null)

internal class ExerciseSearchIndex(rows: List<Exercise>) {
    private class Entry(val exercise: Exercise) {
        val titles = listOf(exercise.nameKo, exercise.nameEn).map(::ExerciseSearchText)
        val sourceKey = exercise.sourceId?.substringAfter(':')?.let(::exerciseSearchKey)
        val aliases = (exercise.aliases.split(aliasSeparator) + legacyCatalogLabels[exercise.id].orEmpty())
            .filter(String::isNotBlank).map(::ExerciseSearchText)
        val labels = (titles + aliases).filter { it.key.isNotEmpty() }.distinctBy { it.key to it.acronym }
        val terms by lazy { movementProfile(exerciseSearchKey(exercise.equipment), *titles.map { it.key }.toTypedArray()) }
    }

    private val entries = rows.distinctBy { it.id }.map(::Entry)
    private val byId = entries.associateBy { it.exercise.id }

    fun ranking(query: String): (Exercise) -> Int? {
        val needle = ExerciseSearchText(query)
        if (needle.key.isEmpty()) return { 0 }
        return { row -> rank(byId[row.id] ?: Entry(row), needle) }
    }

    fun automatic(name: String): Exercise? = explainAutomatic(name).exercise

    fun explainAutomatic(name: String): CsvExactMatch {
        val key = exerciseSearchKey(name)
        if (key.isEmpty()) return CsvExactMatch(CsvExactStatus.NO_EXACT_LABEL)
        val context = movementProfile(key)
        val labelled = entries.filter { entry ->
            entry.labels.any { it.key == key } || (key in latPulldownNames && entry.exercise.id == standardLatPulldown)
        }
        if (labelled.isEmpty()) return CsvExactMatch(CsvExactStatus.NO_EXACT_LABEL)
        val exact = labelled.filter { compatible(context, it.terms) }
        if (exact.isEmpty()) return CsvExactMatch(CsvExactStatus.CONDITION_CONFLICT)
        val exactTitles = exact.filter { entry -> entry.titles.any { it.key == key } }
        // A variant's alternative name should not outrank the catalogue's exact title.
        val winner = exactTitles.ifEmpty { exact }.singleOrNull()
        return if (winner == null) CsvExactMatch(CsvExactStatus.AMBIGUOUS)
        else CsvExactMatch(CsvExactStatus.MATCHED, winner.exercise)
    }

    fun suggestions(name: String): List<Exercise> {
        val q = ExerciseSearchText(name)
        if (q.key.isEmpty()) return emptyList()
        val context = movementProfile(q.key)
        return entries.asSequence().filter { compatible(context, it.terms) }.mapNotNull { entry ->
            rank(entry, q)?.let { score ->
                val overlap = context.count { (category, requested) -> entry.terms[category].orEmpty().any { it in requested } }
                entry.exercise to (score * 10 - overlap)
            }
        }.sortedWith(compareBy<Pair<Exercise, Int>> { it.second }.thenBy { !Catalog.isStandard(it.first) })
            .take(3).map { it.first }.toList()
    }

    private fun rank(entry: Entry, query: ExerciseSearchText): Int? {
        val key = query.key
        val labels = entry.labels
        if (entry.titles.any { it.key == key } || key == entry.sourceKey) return 0
        if (entry.exercise.id == standardLatPulldown && key in latPulldownNames) return 0
        if (labels.any { it.key == key }) return 1
        if (labels.any { it.key.startsWith(key) }) return 2
        if (labels.any { it.key.contains(key) }) return 3
        if (key.all { it in initialRange }) return when {
            labels.any { it.initials.startsWith(key) } -> 2
            labels.any { it.initials.contains(key) } -> 3
            else -> null
        }
        if (labels.any { it.acronym == key }) return 4
        val allowed = when (key.length) { in 0..3 -> 0; in 4..7 -> 1; else -> 2 }
        if (allowed == 0) return null
        val distance = labels.minOfOrNull { editDistance(key, it.key, allowed) } ?: return null
        return if (distance <= allowed) 5 + distance else null
    }
}

private fun editDistance(left: String, right: String, max: Int): Int {
    if (kotlin.math.abs(left.length - right.length) > max) return max + 1
    var twoBack = IntArray(right.length + 1)
    var previous = IntArray(right.length + 1) { it }
    var current = IntArray(right.length + 1)
    for (i in left.indices) {
        current[0] = i + 1
        var minimum = current[0]
        for (j in right.indices) {
            val cost = if (left[i] == right[j]) 0 else 1
            var best = minOf(previous[j + 1] + 1, current[j] + 1, previous[j] + cost)
            if (i > 0 && j > 0 && left[i] == right[j - 1] && left[i - 1] == right[j]) {
                best = minOf(best, twoBack[j - 1] + 1)
            }
            current[j + 1] = best
            minimum = minOf(minimum, best)
        }
        if (minimum > max) return max + 1
        val buffer = twoBack
        twoBack = previous
        previous = current
        current = buffer
    }
    return previous[right.length]
}
