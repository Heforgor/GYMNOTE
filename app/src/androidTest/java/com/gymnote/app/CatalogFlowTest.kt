package com.gymnote.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.Catalog
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.ExerciseDataset
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.GymRepository
import com.gymnote.app.data.Note
import com.gymnote.app.data.isCardio
import com.gymnote.app.training.ExercisePicker
import com.gymnote.app.ui.GymTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogFlowTest {
    private val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()

    @get:Rule val rules = composeRoomRule(compose, db::close)

    @Test
    fun standaloneCatalogOpensNotesForTheSelectedExercise() {
        runBlocking {
            ExerciseDataset.install(context, db)
            db.dao().save(Note(exerciseId = "exercises-dataset:0043", text = "기존 스쿼트 메모"))
        }
        compose.setContent { GymTheme(emptyMap()) { ExercisePicker(db, onBack = {}) } }
        compose.onNodeWithTag("exercise-query").performTextInput("0043")
        val exercise = compose.onNodeWithText("바벨 풀 스쿼트")
        compose.waitUntil(8_000) { exercise.isDisplayed() }
        exercise.performClick()
        compose.onNodeWithText("메모 보기").performClick()
        val note = compose.onNodeWithText("기존 스쿼트 메모")
        compose.waitUntil(8_000) { note.isDisplayed() }
    }

    @Test
    fun searchAndSelectionSurviveFilterChange() {
        var result: List<String>? = null
        compose.setContent {
            GymTheme(emptyMap()) {
                ExercisePicker(db, onBack = {}, onAdd = { result = it })
            }
        }
        val field = compose.onNodeWithTag("exercise-query")
        field.performTextInput("barbell back squat")
        val movement = compose.onNodeWithText("바벨 풀 스쿼트")
        compose.waitUntil(8_000) { movement.isDisplayed() }
        compose.onAllNodesWithText("전체").assertCountEquals(3)
        compose.onNodeWithTag("catalog-favorite:exercises-dataset:0043").performClick()
        compose.onNodeWithText("좋아하는").performClick()
        compose.waitUntil(8_000) { movement.isDisplayed() }
        movement.performClick()
        compose.onNodeWithText("커스텀").performClick()
        compose.onNodeWithText("표시할 운동이 없습니다").assertIsDisplayed()
        compose.onNodeWithText("좋아하는").performClick()
        movement.assertIsDisplayed()
        compose.onNodeWithText("1 운동 추가").performClick()
        assertEquals(listOf("exercises-dataset:0043"), result)
    }

    @Test
    fun englishCatalogUsesStoredNamesAndKeepsSelectionIds() {
        val custom = Exercise(nameKo = "내 운동", custom = true)
        runBlocking { db.dao().save(custom) }
        var selected: List<String> = emptyList()
        compose.setContent {
            GymTheme(mapOf("language" to "en")) {
                ExercisePicker(db, onBack = {}, onAdd = { selected = it })
            }
        }

        val query = compose.onNodeWithTag("exercise-query")
        query.performTextInput("바벨 스쿼트")
        val movement = compose.onNodeWithText("barbell full squat")
        compose.waitUntil(conditionDescription = "English exercise name", timeoutMillis = 8_000) { movement.isDisplayed() }
        movement.assert(hasText("Glutes · Barbell"))
        movement.performClick()

        query.performTextClearance()
        query.performTextInput(custom.nameKo)
        val fallback = compose.onNode(hasText(custom.nameKo) and hasClickAction() and !hasTestTag("exercise-query"))
        compose.waitUntil(conditionDescription = "Custom exercise name", timeoutMillis = 8_000) { fallback.isDisplayed() }
        fallback.performClick()
        compose.onNodeWithText("Add 2 exercises").performClick()
        assertEquals(listOf("exercises-dataset:0043", custom.id), selected)
        assertEquals("바벨 스쿼트", runBlocking { db.dao().exercise("gymnote-back-squat")?.nameKo })
    }

    @Test
    fun expandedCatalogPreservesLegacyIdsFavoritesAndCustomArchives() = runBlocking {
        val dao = db.dao()
        dao.seedCatalog(Catalog.entries)
        val standardId = "exercises-dataset:0150"
        dao.seedCatalog(listOf(Exercise(id = standardId, sourceId = standardId,
            nameKo = "케이블 바 랫 풀다운", nameEn = "cable bar lateral pulldown", favorite = true)))
        val repository = GymRepository(db)
        val workout = repository.createDraft("기존 운동")
        repository.addExercises(workout, listOf("gymnote-back-squat"))
        dao.toggleFavorite("gymnote-back-squat", 10)
        val custom = Exercise(nameKo = "내 운동", custom = true)
        dao.save(custom)
        dao.archiveCustomExercise(custom.id, 12)
        val catalog = ExerciseDataset.install(context, db)
        assertEquals(ExerciseDataset.SIZE + 14, catalog.size)
        assertEquals(12, dao.catalogCount("gymnote-reviewed:%"))
        assertEquals(1_324, dao.catalogCount("exercises-dataset:%"))
        assertEquals(80, dao.catalogCount("gymnote:%"))
        assertEquals(29, catalog.values.count { it.exercise.isCardio })
        val squat = catalog.getValue("exercises-dataset:0043")
        assertEquals("0043", squat.sourceId)
        assertEquals("barbell full squat", squat.exercise.nameEn)
        assertEquals("upper legs", squat.category)
        assertEquals("glutes", squat.target)
        assertTrue(squat.secondaryMuscles.isNotEmpty())
        assertTrue(squat.instructionsKo.isNotBlank())
        assertTrue(squat.instructionsEn.isNotBlank())
        assertEquals(true, dao.exercise(squat.exercise.id)?.favorite)
        dao.toggleFavorite(squat.exercise.id, 13)
        ExerciseDataset.install(context, db)
        assertEquals(squat.exercise.id, dao.items(workout).single().exerciseId)
        assertNotNull(dao.exercise("gymnote-back-squat")?.deletedAt)
        assertEquals(false, dao.exercise(squat.exercise.id)?.favorite)
        val standard = requireNotNull(dao.exercise(standardId))
        assertEquals("랫 풀다운", standard.nameKo)
        assertTrue(standard.favorite)
        assertTrue(Catalog.matches(standard, "Lat Pulldown"))
        assertEquals(12L, dao.exercise(custom.id)?.deletedAt)
    }

    @Test
    fun cardioCanBeViewedButCannotBeAddedAsStrength() {
        var selection: List<String>? = null
        compose.setContent {
            GymTheme(emptyMap()) {
                ExercisePicker(db, onBack = {}, onAdd = { selection = it })
            }
        }
        compose.onNodeWithTag("exercise-query").performTextInput("0685")
        val running = compose.onNodeWithText("달리기")
        compose.waitUntil(8_000) { running.isDisplayed() }
        running.performClick()
        val instructions = hasText("운동 방법")
        compose.waitUntil(8_000) { compose.onAllNodes(instructions).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(instructions).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("상세 운동 정보").performScrollTo().performClick()
        compose.onNodeWithText("원본 ID 0685").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("이 운동 1개 더 선택").assertDoesNotExist()
        assertNull(selection)
        runBlocking {
            val repository = GymRepository(db)
            val workout = repository.createDraft("유산소 확인")
            val failed = runCatching {
                repository.addExercises(workout, listOf("exercises-dataset:0043", "exercises-dataset:0685"))
            }
            assertTrue(failed.exceptionOrNull() is IllegalArgumentException)
            assertTrue(db.dao().items(workout).isEmpty())
        }
    }
}
