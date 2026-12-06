package com.gymnote.app.transfer

import androidx.room.withTransaction
import com.gymnote.app.data.CsvSourceCount
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.ExerciseSearchIndex
import com.gymnote.app.data.GymDao
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.canonicalExerciseId
import com.gymnote.app.data.isCardio
import com.gymnote.app.data.exerciseCsvNameKey
import com.gymnote.app.data.reviewedCsvTargets

private const val sourcePrefix = "csv:match:source:"
private const val provisionalPrefix = "csv:match:provisional:"
internal fun csvSetOriginKey(setId: String) = "csv:match:set:$setId"

internal enum class CsvMatchKind { AUTOMATIC, MANUAL, UNMATCHED }

internal fun importMatchKind(key: String, manual: Set<String>, created: Set<String>) = when (key) {
    in manual -> CsvMatchKind.MANUAL
    in created -> CsvMatchKind.UNMATCHED
    else -> CsvMatchKind.AUTOMATIC
}

internal data class CsvMatch(
    val source: String, val name: String, val target: String?, val kind: CsvMatchKind, val sets: Int,
) {
    val isFleek get() = source.startsWith("csv:fleek:exercise:")
}

internal fun gymnoteMappingKey(exerciseId: String) = "csv:gymnote:exercise:$exerciseId"

internal fun Exercise.isExactCsvCardio(sourceId: String) = isCardio && id == canonicalExerciseId(sourceId)

private fun csvMatchKind(value: String?) = CsvMatchKind.entries.find { it.name == value?.substringBefore('\n') }

// Explicit CSV connections are separate from searchable catalogue aliases.
private val reviewedCsvIds = reviewedCsvTargets.mapKeys { (name, _) -> exerciseCsvNameKey(name) }
private val defaultCsvExerciseIds = (mapOf(
    "덤벨 바이셉 컬" to "exercises-dataset:0294",
    "덤벨 트라이셉 킥 백" to "exercises-dataset:0333",
    "덤벨 트라이셉스 익스텐션" to "exercises-dataset:0351",
    "덤벨 플랫 벤치 프레스" to "exercises-dataset:0289",
    "머신 라잉 티 바 로우" to "exercises-dataset:0606",
    "머신 인클라인 벤치 프레스" to "exercises-dataset:0757",
    "머신 플라이" to "gymnote-pec-deck",
    "머신 핵 스쿼트" to "gymnote-hack-squat",
    "바벨 바이셉 컬" to "exercises-dataset:0031",
    "바벨 플랫 벤치 프레스" to "exercises-dataset:0025",
    "숄더 프레스" to "gymnote-dumbbell-shoulder-press",
    "스미스 머신 런지" to "exercises-dataset:0769",
    "스티프 레그 덤벨 데드리프트" to "exercises-dataset:0432",
    "시티드 덤벨 숄더 프레스" to "exercises-dataset:0405",
    "중량 케이블 크런치" to "gymnote-cable-crunch",
    "케이블 오버헤드 트라이셉 익스텐션" to "exercises-dataset:0194",
    "케이블 트라이셉 푸시 다운" to "exercises-dataset:0201",
    "케이블 페이스 풀" to "gymnote-face-pull",
    "케이블 해머 컬" to "exercises-dataset:0165",
    "프리처 컬" to "gymnote-preacher-curl",
) + reviewedCsvTargets).mapKeys { (name, _) -> exerciseCsvNameKey(name) }

internal class CsvExerciseMatcher(exercises: List<Exercise>, private val settings: Map<String, String>) {
    private val byId = exercises.associateBy { it.id }
    private val active = byId.filterValues { it.deletedAt == null }
    private val provisionalIds = buildSet {
        for ((key, value) in settings) {
            if (key.startsWith(provisionalPrefix)) add(key.removePrefix(provisionalPrefix))
            if (key.startsWith(sourcePrefix) && csvMatchKind(value) == CsvMatchKind.UNMATCHED) {
                settings[key.removePrefix(sourcePrefix)]?.let { add(canonicalExerciseId(it)) }
            }
        }
    }
    private val candidates = active.values.filter { row ->
        (canonicalExerciseId(row.id) == row.id || canonicalExerciseId(row.id) !in active) &&
            !(row.custom && row.id in provisionalIds)
    }
    private val fleekIndex by lazy { ExerciseSearchIndex(candidates) }
    private val strengthIndexes by lazy {
        candidates.filterNot { it.isCardio }.groupBy { it.weightMode }.mapValues { ExerciseSearchIndex(it.value) }
    }
    private val strengthIndex by lazy { ExerciseSearchIndex(candidates.filterNot { it.isCardio }) }

    private fun exercise(id: String?) = id?.let(::canonicalExerciseId)?.let(active::get)
    private fun defaultMatch(name: String) = exercise(defaultCsvExerciseIds[exerciseCsvNameKey(name)])
    private fun confirmed(key: String) = exercise(settings[key])?.takeUnless {
        it.custom && csvMatchKind(settings[sourcePrefix + key]) == CsvMatchKind.UNMATCHED
    }

    fun fleek(name: String): Exercise? =
        confirmed(fleekMappingKey(name))
            ?: exercise(settings[fleekNormalizedMappingKey(name)])?.takeUnless { it.custom && it.id in provisionalIds }
            ?: defaultMatch(name)
            ?: fleekIndex.automatic(name)

    fun exactGymnoteCardio(sourceId: String): Exercise? =
        byId[canonicalExerciseId(sourceId)]?.takeIf { it.isExactCsvCardio(sourceId) }

    fun gymnote(item: WorkoutExercise): Exercise? =
        exactGymnoteCardio(item.exerciseId)
            ?: confirmed(gymnoteMappingKey(item.exerciseId))?.takeUnless { it.isCardio }
            ?: exercise(item.exerciseId)?.takeUnless { it.isCardio }
            ?: defaultMatch(item.nameKo)?.takeIf { !it.isCardio && it.weightMode == item.weightMode }
            ?: strengthIndexes[item.weightMode]?.automatic(item.nameKo)

    fun placeholder(key: String): Exercise? =
        exercise(settings[key])?.takeIf { it.custom && csvMatchKind(settings[sourcePrefix + key]) == CsvMatchKind.UNMATCHED }

    fun suggestions(name: String, weightMode: String? = null): List<Exercise> =
        (if (weightMode == null) fleekIndex else strengthIndexes[weightMode])?.suggestions(name).orEmpty()

    fun recommendation(match: CsvMatch): Exercise? =
        if (match.kind != CsvMatchKind.UNMATCHED) null
        else if (match.isFleek) fleek(match.name)
        else defaultMatch(match.name)?.takeUnless { it.isCardio } ?: strengthIndex.automatic(match.name)
}

internal fun csvMatches(settings: List<Setting>, counts: List<CsvSourceCount>): List<CsvMatch> {
    val options = settings.associate { it.key to it.value }
    val totals = counts.associate { it.source to it.sets }
    return settings.mapNotNull { setting ->
        if (!setting.key.startsWith(sourcePrefix)) return@mapNotNull null
        val source = setting.key.removePrefix(sourcePrefix)
        val kind = csvMatchKind(setting.value) ?: return@mapNotNull null
        val target = options[source]?.takeIf(String::isNotEmpty)?.let(::canonicalExerciseId)
        CsvMatch(source, setting.value.substringAfter('\n'), target, kind, totals[source] ?: 0)
    }.sortedBy { it.name }
}

// Settings are included in existing ZIP backups and require no Room schema change.
internal suspend fun rememberCsvPlaceholder(dao: GymDao, source: String) {
    if (csvMatchKind(dao.setting(sourcePrefix + source)) != CsvMatchKind.UNMATCHED) return
    val previous = dao.setting(source)?.let { dao.exercise(it) }
    if (previous?.custom == true) dao.save(Setting(provisionalPrefix + previous.id, "1"))
}

internal suspend fun saveCsvMatchSource(dao: GymDao, source: String, name: String, kind: CsvMatchKind) {
    val key = sourcePrefix + source
    val previous = dao.setting(key)?.substringBefore('\n')
    val status = if (kind != CsvMatchKind.MANUAL && previous in setOf(CsvMatchKind.MANUAL.name, CsvMatchKind.UNMATCHED.name)) {
        previous
    } else kind.name
    dao.save(Setting(key, "$status\n$name"))
}

internal suspend fun saveCsvSetOrigins(dao: GymDao, rows: List<CsvTransfer.Row>, source: (WorkoutExercise) -> String) {
    dao.saveCsvOrigins(rows.map { Setting(csvSetOriginKey(it.set.id), source(it.item)) })
}

internal suspend fun relinkReviewedCsvExercises(db: GymDatabase) = db.withTransaction {
    val dao = db.dao()
    for (match in csvMatches(dao.csvMatchSettings(), emptyList())) {
        if (match.kind != CsvMatchKind.UNMATCHED) continue
        val placeholder = match.target?.let { dao.exercise(it) }?.takeIf { it.custom } ?: continue
        val target = reviewedCsvIds[exerciseCsvNameKey(match.name)]?.let(::canonicalExerciseId) ?: continue
        if (dao.exercise(target)?.takeIf { it.deletedAt == null } == null) continue
        val recorded = dao.csvSourceSets(match.source)
        if (recorded.none { dao.instance(it.instanceId)?.exerciseId == placeholder.id }) continue
        changeCsvMatch(db, match.copy(sets = recorded.size), target, automaticFrom = placeholder.id)
    }
}

internal suspend fun changeCsvMatch(
    db: GymDatabase, match: CsvMatch, targetId: String, automaticFrom: String? = null,
) = db.withTransaction {
    val dao = db.dao()
    check(dao.setting(sourcePrefix + match.source) != null) { "CSV 원본 종목을 찾을 수 없습니다." }
    check(dao.setting(match.source)?.let(::canonicalExerciseId) == match.target) { "연결 정보가 바뀌었습니다. 다시 선택해 주세요." }
    val target = requireNotNull(dao.exercise(canonicalExerciseId(targetId))
        ?.takeIf { it.deletedAt == null && (match.isFleek || !it.isCardio) }) { "변경할 운동을 찾을 수 없습니다." }
    val sets = dao.csvSourceSets(match.source)
    check(sets.size == match.sets) { "변경 대상 기록 수가 바뀌었습니다. 다시 선택해 주세요." }
    for ((instanceId, importedSets) in sets.groupBy { it.instanceId }) {
        val instance = requireNotNull(dao.instance(instanceId))
        if (instance.exerciseId == target.id || (automaticFrom != null && instance.exerciseId != automaticFrom)) continue
        val updated = instance.copy(exerciseId = target.id, nameKo = target.nameKo, nameEn = target.nameEn,
            primaryMuscle = target.primaryMuscle, secondaryMuscle = target.secondaryMuscle, equipment = target.equipment)
        // A later edit can add sets to an imported exercise. Keep those sets on the original exercise.
        if (dao.rows(instanceId).size == importedSets.size) {
            dao.save(updated)
        } else {
            val separate = updated.copy(id = com.gymnote.app.data.newId())
            dao.save(separate)
            importedSets.forEach { dao.save(it.copy(instanceId = separate.id)) }
        }
    }
    if (match.target != target.id) rememberCsvPlaceholder(dao, match.source)
    dao.save(Setting(match.source, target.id))
    if (automaticFrom == null) saveCsvMatchSource(dao, match.source, match.name, CsvMatchKind.MANUAL)
    else dao.save(Setting(sourcePrefix + match.source, "${CsvMatchKind.AUTOMATIC.name}\n${match.name}"))
    if (match.isFleek) {
        val normalized = fleekNormalizedMappingKey(match.name)
        val remembered = dao.setting(normalized)
        val others = csvMatches(dao.csvMatchSettings(), emptyList()).filter {
            it.isFleek && it.source != match.source && fleekNormalizedMappingKey(it.name) == normalized
        }
        val safe = others.all { it.target == target.id } &&
            (remembered == null || remembered == match.target || remembered == target.id)
        dao.save(Setting(normalized, if (safe) target.id else ""))
    }
}
