package com.gymnote.app.data

import com.gymnote.app.transfer.CsvExerciseMatcher
import com.gymnote.app.transfer.CsvMatch
import com.gymnote.app.transfer.CsvMatchKind
import com.gymnote.app.transfer.fleekMappingKey
import com.gymnote.app.transfer.fleekNormalizedMappingKey
import com.gymnote.app.transfer.gymnoteMappingKey
import org.junit.Assert.*
import org.junit.Test

class CatalogTest {
    @Test
    fun normalizedSearchHandlesInitialsAbbreviationsAndTypos() {
        val row = Exercise(nameKo = "랫 풀다운", nameEn = "Lat Pulldown", aliases = "Lat Pull Down")
        val index = ExerciseSearchIndex(listOf(row))
        assertNotNull(index.ranking("ㄹㅍㄷ")(row))
        assertNotNull(index.ranking("LP")(row))
        assertNotNull(index.ranking("lat puldown")(row))
        assertTrue(requireNotNull(index.ranking("Lat-pull down")(row)) < requireNotNull(index.ranking("lat puldown")(row)))
        assertEquals(exerciseCsvNameKey("랫 풀 다운"), exerciseCsvNameKey("LAT PULLDOWN"))
    }

    @Test
    fun csvRequiresUniqueCompatibleIdentityAndSuggestsTypos() {
        val standard = Exercise(id = "exercises-dataset:0150", nameKo = "랫 풀다운", nameEn = "cable bar lateral pulldown",
            equipment = "케이블", aliases = "Lat Pulldown")
        val variant = Exercise(nameKo = "바벨 프레스", nameEn = "Barbell Press", equipment = "바벨",
            aliases = "덤벨 프레스")
        val index = ExerciseSearchIndex(listOf(standard, variant))
        for (name in listOf("랫 풀 다운", "랫 풀다운", "랫풀다운", "Lat Pulldown")) assertEquals(standard, index.automatic(name))
        assertNull(index.automatic("lat puldown"))
        assertEquals(standard, index.suggestions("lat puldown").first())
        assertNull(index.automatic("덤벨 프레스"))
        val collision = standard.copy(id = "custom", custom = true)
        assertNull(ExerciseSearchIndex(listOf(standard, collision)).automatic("Lat Pulldown"))
    }

    @Test
    fun csvAcceptsAnExactTitleWithoutExtraContextAndDoesNotGuessBetweenExactMatches() {
        val legPress = Catalog.entries.single { it.id == "gymnote-leg-press" }
        val inclined = Exercise(nameKo = "45° 레그 프레스", nameEn = "Sled 45 Degrees Leg Press", aliases = "레그 프레스")
        val index = ExerciseSearchIndex(listOf(legPress, inclined))
        assertEquals(legPress, index.automatic("레그-프레스"))
        assertEquals(legPress, index.automatic("LEG / press"))
        assertEquals(inclined, ExerciseSearchIndex(listOf(inclined)).automatic("레그 프레스"))
        assertNull(ExerciseSearchIndex(listOf(legPress, legPress.copy(id = "another"))).automatic("레그프레스"))

        val sparse = Exercise(nameKo = "체스트 프레스", aliases = "웨이트 프레스;머신 체스트 프레스")
        assertEquals(sparse, ExerciseSearchIndex(listOf(sparse)).automatic("머신 체스트-프레스"))
        val conflict = sparse.copy(equipment = "덤벨")
        assertNull(ExerciseSearchIndex(listOf(conflict)).automatic("머신 체스트 프레스"))
    }

    @Test
    fun smithSquatKeepsItsOldNamesAfterReviewedDuplicateIsRetired() {
        val legacy = Catalog.entries.single { it.id == "gymnote-smith-squat" }
        val canonical = legacy.copy(id = "exercises-dataset:0770", nameEn = "smith squat")
        assertEquals(canonical.id, canonicalExerciseId(legacy.id))
        val index = ExerciseSearchIndex(listOf(canonical))
        assertEquals(canonical, index.automatic("Smith Machine Squat"))
        assertEquals(canonical, index.automatic("스미스-머신 스쿼트"))
        assertEquals(canonical, CsvExerciseMatcher(listOf(legacy, canonical), emptyMap()).fleek(legacy.nameKo))
    }

    @Test
    fun csvRetriesAnUnmatchedPlaceholderAndHonorsConfirmedLinks() {
        val builtIn = Exercise(nameKo = "스미스 머신 스쿼트", equipment = "스미스 머신")
        val placeholder = builtIn.copy(id = "placeholder", equipment = "", custom = true)
        val source = fleekMappingKey(builtIn.nameKo)
        val metadata = "csv:match:source:$source"
        val gymnoteSource = gymnoteMappingKey("external")
        val item = WorkoutExercise(workoutId = "record", exerciseId = "external", nameKo = builtIn.nameKo)
        val settings = mapOf(source to placeholder.id, metadata to "UNMATCHED\n${builtIn.nameKo}",
            fleekNormalizedMappingKey(builtIn.nameKo) to placeholder.id, gymnoteSource to placeholder.id,
            "csv:match:source:$gymnoteSource" to "UNMATCHED\n${builtIn.nameKo}")
        val catalog = listOf(builtIn, placeholder)
        val matcher = CsvExerciseMatcher(catalog, settings)
        assertEquals(builtIn, matcher.fleek(builtIn.nameKo))
        assertEquals(builtIn, matcher.fleek("스미스머신-스쿼트"))
        assertEquals(builtIn, matcher.gymnote(item))
        val unmatched = CsvMatch(source, builtIn.nameKo, placeholder.id, CsvMatchKind.UNMATCHED, 2)
        assertEquals(builtIn, matcher.recommendation(unmatched))
        assertEquals(placeholder, matcher.placeholder(source))

        val another = builtIn.copy(id = "different-uncertain")
        assertNull(CsvExerciseMatcher(catalog + another, settings).fleek(builtIn.nameKo))
        val manual = CsvExerciseMatcher(catalog, settings + (metadata to "MANUAL\n${builtIn.nameKo}"))
        assertEquals(placeholder, manual.fleek(builtIn.nameKo))
        assertNull(manual.recommendation(unmatched.copy(kind = CsvMatchKind.MANUAL)))
        val automatic = CsvExerciseMatcher(catalog, settings + (metadata to "AUTOMATIC\n${builtIn.nameKo}"))
        assertEquals(placeholder, automatic.fleek(builtIn.nameKo))
    }

    @Test
    fun revisedMachineTitlesKeepPreviousKoreanAndOriginalEnglishSearchTerms() {
        val row = Exercise(id = "exercises-dataset:0606", nameKo = "머신 티바 로우",
            nameEn = "lever t bar row", aliases = "레버 머신 티바 로우; lever t bar row")
        for (query in listOf("머신 티바 로우", "레버 머신 티바 로우", "LEVER T-BAR ROW")) {
            assertTrue(Catalog.matches(row, query))
        }
        assertEquals("exercises-dataset:0603", canonicalExerciseId("gymnote-machine-shoulder-press"))
    }

    @Test
    fun originalCatalogHasStableDistinctIdsAndBilingualSearch() {
        assertEquals(80, Catalog.entries.size)
        assertEquals(Catalog.entries.size, Catalog.entries.map { it.sourceId }.distinct().size)
        assertTrue(Catalog.entries.all { it.nameKo.isNotBlank() && it.nameEn.isNotBlank() && it.primaryMuscle.isNotBlank() })
        val squat = Catalog.entries.single { it.id == "gymnote-back-squat" }
        assertTrue(Catalog.matches(squat, "바벨스쿼트"))
        assertTrue(Catalog.matches(squat, "BARBELL BACK squat"))
        assertTrue(Catalog.matches(squat, "백 스쿼트"))
        assertFalse(Catalog.matches(squat, "벤치"))
    }

    @Test
    fun standardPulldownMatchesCommonSpellingsAndRanksBeforeVariations() {
        val standard = Exercise(id = "exercises-dataset:0150", sourceId = "exercises-dataset:0150",
            nameKo = "랫 풀다운", nameEn = "cable bar lateral pulldown", aliases = "Lat Pulldown; 케이블 바 랫 풀다운")
        val variation = Exercise(id = "exercises-dataset:0673", sourceId = "exercises-dataset:0673",
            nameKo = "리버스 그립 머신 랫 풀다운", nameEn = "reverse grip machine lat pulldown")
        for (query in listOf("랫 풀다운", "랫풀다운", "렛풀다운", "Lat Pulldown", " LAT-pull down ")) {
            val rank = Catalog.ranking(query)
            assertEquals(0, rank(standard))
            assertNotNull(rank(variation))
            assertTrue(requireNotNull(rank(variation)) > requireNotNull(rank(standard)))
        }
        assertTrue(Catalog.isStandard(standard))
        assertFalse(Catalog.isStandard(variation))
        assertTrue(Catalog.matches(standard, "0150"))
        assertFalse(Catalog.matches(standard, "0673"))
    }
}
