package com.gymnote.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.BodyRecord
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.Goal
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class HomeWidgetsTest {
    private val compose = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, GymDatabase::class.java
    ).build()

    @get:Rule val rules = composeRoomRule(compose, db::close)

    @Test
    fun optionalWidgetsRespectPreferencesAndIgnoreDeletedRecords() {
        val today = LocalDate.now()
        val dao = db.dao()
        runBlocking {
            val workout = Workout(title = "홈 테스트", status = "FINISHED", date = today.toString(),
                endedAt = System.currentTimeMillis() - 3_600_000)
            val exercise = Exercise(nameKo = "홈 테스트 종목")
            val movement = WorkoutExercise(workoutId = workout.id, exerciseId = exercise.id, nameKo = exercise.nameKo,
                primaryMuscle = "가슴")
            dao.save(exercise)
            dao.save(workout)
            dao.save(movement)
            dao.save(WorkoutSet(instanceId = movement.id, weightMg = 102_000_000L, reps = 5, done = true))
            dao.save(BodyRecord(date = today.minusDays(1).toString(), weightKg = 71.0))
            dao.save(BodyRecord(date = today.toString(), weightKg = 95.0, deletedAt = 1L))
            dao.save(Goal(metric = "주간 운동 횟수", target = 3.0, startDate = today.toString(),
                endDate = today.plusDays(6).toString()))
        }
        compose.setContent { GymRoot(db) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("내 루틴").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("이번 주").assertDoesNotExist()
        compose.onNodeWithText("빈도").performClick()
        compose.onNodeWithText("최근").performClick()
        compose.waitUntil(5_000) {
            runBlocking { dao.setting("homeRoutineSort") } == "recent" &&
                compose.onAllNodesWithText("루틴 정렬").fetchSemanticsNodes().isEmpty()
        }
        compose.onNode(hasText("최근") and hasClickAction()).assertIsDisplayed()
        compose.onNodeWithText("빈도").assertDoesNotExist()
        compose.onNodeWithText("요약").performClick()
        compose.onNodeWithText("간략").performClick()
        compose.onNodeWithText("간략").assertIsDisplayed()
        compose.onNodeWithText("최고기록").assertDoesNotExist()
        compose.onNodeWithText("신체 요약").assertDoesNotExist()
        compose.onNodeWithText("근육별 회복 참고").assertDoesNotExist()
        runBlocking {
            dao.save(Setting("homeOrder", "recovery,weekly,body,pr,routines,recent"))
            dao.save(Setting("home:weekly", "true"))
            dao.save(Setting("home:body", "true"))
            dao.save(Setting("home:pr", "true"))
            dao.save(Setting("home:recovery", "true"))
        }
        compose.onNodeWithContentDescription("운동 검색").performTouchInput { longClick() }
        compose.onNodeWithText("홈 위젯").performClick()
        for (label in listOf("기준 48시간", "71 kg", "102 kg")) {
            compose.onNode(hasScrollAction()).performScrollToNode(hasText(label))
            compose.onNodeWithText(label).assertIsDisplayed()
        }
        compose.onNodeWithText("이번 주").assertDoesNotExist()
        compose.onNodeWithText("95 kg").assertDoesNotExist()
        compose.onNodeWithTag("tab-3").performClick()
        compose.onNodeWithContentDescription("설정").performClick()
        compose.onNodeWithText("홈 화면").assertDoesNotExist()
        compose.onNodeWithText("기본 구성 복원").assertDoesNotExist()
        val savedWidgets = runBlocking {
            listOf("body", "pr", "recovery").map { dao.setting("home:$it") }
        }
        org.junit.Assert.assertEquals(listOf("true", "true", "true"), savedWidgets)
        org.junit.Assert.assertEquals("recovery,weekly,body,pr,routines,recent", runBlocking { dao.setting("homeOrder") })
    }

}
