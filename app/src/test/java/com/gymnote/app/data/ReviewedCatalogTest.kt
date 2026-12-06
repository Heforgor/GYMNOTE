package com.gymnote.app.data

import com.gymnote.app.training.matchesPickerMuscle
import com.gymnote.app.training.isVisibleInBasicPicker
import com.gymnote.app.transfer.CsvExerciseMatcher
import com.gymnote.app.transfer.fleekMappingKey
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ReviewedCatalogTest {
    @Test
    fun plankUsesSetTimestampsWithoutConvertingTimeToRepetitions() {
        val plank = WorkoutExercise(workoutId = "w", exerciseId = "gymnote-plank", nameKo = "플랭크")
        assertTrue(plank.isTimedHold)
        val held = WorkoutSet(instanceId = plank.id, startedAt = 100, completedAt = 30_100, done = true)
        assertEquals(30_000L, held.holdMillis())
        assertNull(held.reps)
        assertNull(held.copy(completedAt = null).holdMillis())
    }

    @Test
    fun reviewedExercisesAndExcludedAliasesResolveToActiveCatalogIds() {
        val file = listOf(File("src/main/assets/catalog/exercises.json"), File("app/src/main/assets/catalog/exercises.json"))
            .first { it.isFile }
        val actualIds = file.useLines { lines -> lines.filter { it.startsWith("{\"id\":\"") }
            .map { "exercises-dataset:" + it.substringAfter("\"id\":\"").substringBefore('"') }.toSet() }
        val starter = Catalog.entries.associateBy { it.id }
        val pack = File(file.parentFile, "reviewed-exercises.json")
        fun field(line: String, name: String) = line.substringAfter("\"$name\":\"", "").substringBefore('"')
        val checkedRows = pack.useLines { lines -> lines.filter { it.startsWith("{") }.map { line ->
            Exercise(id = field(line, "registeredId"), sourceId = field(line, "sourceId"),
                nameKo = field(line, "nameKo"), nameEn = field(line, "nameEn"), aliases = field(line, "aliases"),
                primaryMuscle = field(line, "targetKo"), equipment = field(line, "equipmentKo"),
                weightMode = field(line, "weightMode"))
        }.toList() }
        val ids = checkedRows.map { it.id }.toSet()
        val index = ExerciseSearchIndex(checkedRows)
        for (review in reviewedExercises) {
            val row = checkedRows.single { it.id == review.id }
            assertEquals(review.name, row.nameKo)
            assertEquals(0, index.ranking(review.name)(row))
            assertTrue(row.isVisibleInBasicPicker(ids, ""))
        }
        val addedIds = checkedRows.filter { it.id !in actualIds && it.id !in starter }.map { it.id }
        assertEquals(20, checkedRows.size)
        assertEquals(12, addedIds.size)
        assertTrue(checkedRows.none { it.custom })
        assertTrue(reviewedExercises.all { it.instructionsKo.lines().size >= 3 && it.instructionsEn.lines().size >= 3 })
        assertTrue(reviewedExistingAliases.values.all { it in actualIds && canonicalExerciseId(it) == it })

        val matcherRows = checkedRows + reviewedExistingAliases.values.map { Exercise(id = it, nameKo = it) }
        val matcher = CsvExerciseMatcher(matcherRows, emptyMap())
        for ((source, id) in reviewedCsvTargets) {
            assertEquals(source, id, matcher.fleek(source)?.id)
        }
        assertEquals(29, reviewedCsvTargets.size)
        assertEquals("gymnote-seated-machine-low-row", matcher.fleek("머신 로우 로우")?.id)
        assertEquals("gymnote-standing-machine-low-row", matcher.fleek("머신 스탠딩 로우 로우")?.id)
        assertEquals("assisted", matcher.fleek("머신 딥스")?.weightMode)
        assertTrue(matcher.fleek("플랭크")!!.matchesPickerMuscle("복근"))
        assertFalse(matcher.fleek("플랭크")!!.matchesPickerMuscle("어깨"))
        assertFalse(matcher.fleek("머신 랫 풀다운")!!.matchesPickerMuscle("이두"))
        val overridden = CsvExerciseMatcher(matcherRows,
            mapOf(fleekMappingKey("머신 로우 로우") to "gymnote-standing-machine-low-row"))
        assertEquals("gymnote-standing-machine-low-row", overridden.fleek("머신 로우 로우")?.id)
    }
}
