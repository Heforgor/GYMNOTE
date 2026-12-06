package com.gymnote.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.Catalog
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.GymRepository
import com.gymnote.app.training.TrainingScreen
import com.gymnote.app.ui.GymTheme
import com.gymnote.app.data.Setting
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WorkoutFlowTest {
    private val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName = "workout-flow-${UUID.randomUUID()}.db"
    private val db = Room.databaseBuilder(context, GymDatabase::class.java, databaseName).build()

    @get:Rule val rules = composeRoomRule(compose) {
        db.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun freeWorkoutUsesKeypadAndPersistsCompletedSet() {
        runBlocking {
            db.dao().save(Setting("notificationPermissionAsked", "true"))
            db.dao().seedCatalog(Catalog.entries)
        }
        compose.setContent { GymRoot(db) }
        compose.onNodeWithText("자유운동").performClick()
        clickWhenShown("운동 추가")
        compose.onNodeWithTag("exercise-query").performTextInput("barbell back squat")
        clickWhenShown("바벨 풀 스쿼트")
        compose.onNodeWithText("1 운동 추가").performClick()
        clickWhenShown("시작")
        awaitText("운동을 시작하시겠습니까?")
        assertEquals("DRAFT", runBlocking { db.dao().active()?.status })
        clickWhenShown("확인")
        compose.waitUntil(8_000) {
            compose.onAllNodesWithContentDescription("세트 1 중량 (kg)").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("세트 1 중량 (kg)").performClick()
        compose.onNodeWithContentDescription("6").performClick()
        compose.onNodeWithContentDescription("0").performClick()
        compose.onNodeWithContentDescription("다음 입력 칸").performClick()
        compose.onNodeWithContentDescription("8").performClick()
        compose.onNodeWithContentDescription("확인").performClick()
        compose.onNodeWithContentDescription("세트 1 완료").performClick()
        compose.onNodeWithContentDescription("뒤로").performClick()
        clickWhenShown("운동 완료")
        awaitText("1개 완료 세트를 포함해 운동을 저장하시겠습니까?")
        clickWhenShown("저장")
        awaitText("홈으로")
        compose.onNodeWithText("축하합니다!").performScrollTo().assertIsDisplayed()
        val reopened = Room.databaseBuilder(context, GymDatabase::class.java, databaseName).build()
        try {
            runBlocking {
                val dao = reopened.dao()
                val session = dao.workouts().first().single { it.status == "FINISHED" }
                val movement = dao.items(session.id).single()
                assertEquals("exercises-dataset:0043", movement.exerciseId)
                val done = dao.rows(movement.id).single { it.done }
                assertEquals(60_000_000L, done.weightMg)
                assertEquals(8, done.reps)
            }
        } finally { reopened.close() }
    }

    @Test
    fun activeEntryOffersDemoAndCanReplaceAnExercise() {
        runBlocking { db.dao().save(Setting("notificationPermissionAsked", "true")) }
        compose.setContent { GymRoot(db) }
        clickWhenShown("자유운동")
        clickWhenShown("운동 추가")
        compose.onNodeWithTag("exercise-query").performTextInput("0043")
        clickWhenShown("바벨 풀 스쿼트")
        clickWhenShown("1 운동 추가")
        clickWhenShown("시작")
        awaitText("운동을 시작하시겠습니까?")
        assertEquals("DRAFT", runBlocking { db.dao().active()?.status })
        clickWhenShown("확인")
        val menu = compose.onNodeWithContentDescription("더보기")
        compose.waitUntil(8_000) { menu.isDisplayed() }
        menu.performClick()
        compose.onNodeWithText("운동 시범").assertIsDisplayed()
        clickWhenShown("운동 대체")
        compose.onNodeWithTag("exercise-query").performTextInput("0025")
        clickWhenShown("바벨 플랫 벤치 프레스")
        val dao = db.dao()
        compose.waitUntil(8_000) {
            runBlocking {
                dao.active()?.let { dao.items(it.id).single().exerciseId } == "exercises-dataset:0025"
            }
        }
        clickWhenShown("바벨 플랫 벤치 프레스")
        compose.onNodeWithContentDescription("세트 1 중량 (kg)").assertIsDisplayed()
    }

    @Test
    fun removingExerciseFromActiveOverviewKeepsSessionAndShowsNoUndo() {
        val dao = db.dao()
        val workout = runBlocking {
            dao.seedCatalog(Catalog.entries)
            val repo = GymRepository(db)
            repo.createDraft("삭제 검증").also { id ->
                repo.addExercises(id, listOf("gymnote-back-squat", "gymnote-bench-press"))
                repo.start(id)
            }
        }
        compose.setContent {
            GymTheme(emptyMap()) { TrainingScreen(db, resumeSignal = 1, onFocusChange = {}) }
        }
        val menus = compose.onAllNodesWithContentDescription("더보기")
        compose.waitUntil(8_000) { menus.fetchSemanticsNodes().size == 3 }
        menus[1].performClick()
        clickWhenShown("운동 제거")
        clickWhenShown("제거")
        compose.waitUntil(8_000) { runBlocking { dao.items(workout).size == 1 } }
        assertEquals("gymnote-bench-press", runBlocking { dao.items(workout).single().exerciseId })
        assertEquals("ACTIVE", runBlocking { dao.workout(workout)?.status })
        compose.onNodeWithText("운동을 제거했습니다.").assertDoesNotExist()
        compose.onNodeWithText("실행 취소").assertDoesNotExist()
    }

    private fun awaitText(text: String) {
        compose.waitUntil(8_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun clickWhenShown(text: String) {
        val node = compose.onNodeWithText(text)
        compose.waitUntil(conditionDescription = "Visible workout control: $text", timeoutMillis = 8_000) { node.isDisplayed() }
        node.performClick()
    }
}
