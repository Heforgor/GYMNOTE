package com.gymnote.app.data

import com.gymnote.app.transfer.CsvExerciseMatcher
import com.gymnote.app.transfer.fleekMappingKey
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class CsvDefaultMatchTest {
    private val catalogue by lazy {
        val file = listOf(File("src/main/assets/catalog/exercises.json"), File("app/src/main/assets/catalog/exercises.json"))
            .first { it.isFile }
        fun field(line: String, name: String) = line.substringAfter("\"$name\":\"", "").substringBefore('"')
        val imported = file.useLines { lines -> lines.filter { it.startsWith("{") }.map { line ->
            val id = "exercises-dataset:" + field(line, "id")
            Exercise(id = id, sourceId = id, nameKo = field(line, "nameKo"), nameEn = field(line, "nameEn"),
                aliases = field(line, "aliases"), equipment = field(line, "equipmentKo"), category = field(line, "categoryKo"))
        }.toList() }
        (Catalog.entries + imported).filter { canonicalExerciseId(it.id) == it.id }
    }

    @Test
    fun confirmedNamesResolveToAllTwentyRequestedIds() {
        val index = ExerciseSearchIndex(catalogue)
        val matcher = CsvExerciseMatcher(catalogue, emptyMap())
        val expected = mapOf(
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
        )
        assertEquals(20, expected.size)
        for ((name, target) in expected) {
            println("$name: ${index.explainAutomatic(name).status} -> $target")
            assertEquals(name, target, matcher.fleek(name)?.id)
        }
        assertEquals("gymnote-hack-squat", matcher.fleek("머신-핵스쿼트")?.id)
        val override = CsvExerciseMatcher(catalogue, mapOf(fleekMappingKey("머신 핵 스쿼트") to "exercises-dataset:0755"))
        assertEquals("exercises-dataset:0755", override.fleek("머신 핵 스쿼트")?.id)
    }

    @Test
    fun realFleekSpellingIsSuggestedButNeedsAnExactLabelOrConfirmedDefault() {
        val index = ExerciseSearchIndex(catalogue)
        assertEquals(CsvExactStatus.NO_EXACT_LABEL, index.explainAutomatic("덤벨 바이셉 컬").status)
        assertTrue(index.suggestions("덤벨 바이셉 컬").any { it.id == "exercises-dataset:0294" })
        val curl = catalogue.single { it.id == "exercises-dataset:0294" }
        assertEquals(curl, ExerciseSearchIndex(listOf(curl, curl.copy())).automatic("덤벨 바이셉스 컬"))
        assertEquals(CsvExactStatus.AMBIGUOUS,
            ExerciseSearchIndex(listOf(curl, curl.copy(id = "other"))).explainAutomatic("덤벨 바이셉스 컬").status)
    }

    @Test
    fun narrowDoesNotAddAnUnrelatedRowMotionAndRealEquipmentConflictIsRejected() {
        val press = Exercise(nameKo = "덤벨 클로즈 그립 체스트 프레스", nameEn = "close grip chest press", equipment = "덤벨", aliases = "narrow grip chest press; barbell chest press")
        val index = ExerciseSearchIndex(listOf(press))
        assertEquals(press, index.automatic("narrow grip chest press"))
        assertEquals(CsvExactStatus.CONDITION_CONFLICT, index.explainAutomatic("barbell chest press").status)
    }
}
