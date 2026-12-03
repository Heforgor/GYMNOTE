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
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogFlowTest {
    @get:Rule val compose = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext,
        GymDatabase::class.java
    ).build()

    @After fun closeDatabase() = db.close()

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
