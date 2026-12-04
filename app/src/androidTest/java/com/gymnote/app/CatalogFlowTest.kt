package com.gymnote.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.Catalog
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.GymDatabase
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
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext,
        GymDatabase::class.java
    ).build()

    @get:Rule val rules = composeRoomRule(compose, db::close)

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
        compose.waitUntil(8_000) {
            compose.onAllNodesWithText("바벨 스쿼트").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("바벨 스쿼트").performClick()
        compose.onNodeWithText("커스텀").performClick()
        compose.onNodeWithText("표시할 운동이 없습니다").assertIsDisplayed()
        compose.onNodeWithText("＋ 1 운동 추가").performClick()
        assertEquals(listOf("gymnote-back-squat"), result)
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
        val movement = compose.onNodeWithText("Barbell Back Squat")
        compose.waitUntil(conditionDescription = "English exercise name", timeoutMillis = 8_000) { movement.isDisplayed() }
        compose.onNodeWithText("Quadriceps, Glutes · Barbell").assertIsDisplayed()
        movement.performClick()

        query.performTextClearance()
        query.performTextInput(custom.nameKo)
        val fallback = compose.onNode(hasText(custom.nameKo) and hasClickAction() and !hasTestTag("exercise-query"))
        compose.waitUntil(conditionDescription = "Custom exercise name", timeoutMillis = 8_000) { fallback.isDisplayed() }
        fallback.performClick()
        compose.onNodeWithText("＋ Add 2 exercises").performClick()
        assertEquals(listOf("gymnote-back-squat", custom.id), selected)
        assertEquals("바벨 스쿼트", runBlocking { db.dao().exercise("gymnote-back-squat")?.nameKo })
    }

    @Test
    fun reseedPreservesFavoritesAndCustomArchives() = runBlocking {
        val dao = db.dao()
        dao.seedCatalog(Catalog.entries)
        dao.toggleFavorite("gymnote-back-squat", 10)
        val custom = Exercise(nameKo = "내 운동", custom = true)
        dao.save(custom)
        dao.archiveCustomExercise(custom.id, 12)
        dao.seedCatalog(Catalog.entries)
        assertEquals(true, dao.exercise("gymnote-back-squat")?.favorite)
        assertEquals(12L, dao.exercise(custom.id)?.deletedAt)
    }
}
