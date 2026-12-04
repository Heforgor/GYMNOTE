package com.gymnote.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
        compose.waitUntil(5_000) { exists("운동 목표  1/3회") }
        compose.onNodeWithText("최고기록").assertDoesNotExist()
        compose.onNodeWithText("신체 요약").assertDoesNotExist()
        compose.onNodeWithText("근육별 회복 참고").assertDoesNotExist()
        runBlocking {
            dao.save(Setting("homeOrder", "recovery,weekly,body,pr,routines,recent"))
            dao.save(Setting("home:body", "true"))
            dao.save(Setting("home:pr", "true"))
            dao.save(Setting("home:recovery", "true"))
        }
        compose.waitUntil(5_000) { exists("71 kg") && exists("102 kg") && exists("기준 48시간") }
        compose.onNodeWithText("71 kg").assertIsDisplayed()
        compose.onNodeWithText("102 kg").assertIsDisplayed()
        compose.onNodeWithText("기준 48시간").assertIsDisplayed()
        compose.onNodeWithText("95 kg").assertDoesNotExist()
        compose.onNodeWithTag("tab-4").performClick()
        compose.onNodeWithText("설정").performClick()
        compose.onNodeWithText("홈 화면").performClick()
        compose.onNodeWithText("기본 구성 복원").performScrollTo().performClick()
        compose.waitUntil(5_000) {
            runBlocking {
                listOf("body", "pr", "recovery").all { dao.setting("home:$it") == "false" }
            }
        }
        repeat(2) { compose.onNodeWithText("‹ 뒤로").performClick() }
        compose.onNodeWithTag("tab-0").performClick()
        compose.onNodeWithText("최고기록").assertDoesNotExist()
        compose.onNodeWithText("신체 요약").assertDoesNotExist()
        compose.onNodeWithText("근육별 회복 참고").assertDoesNotExist()
    }

    private fun exists(text: String): Boolean = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
}
