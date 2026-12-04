package com.gymnote.app

import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.BodyRecord
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.data.Workout
import com.gymnote.app.history.HistoryDetail
import com.gymnote.app.history.HistoryOptions
import com.gymnote.app.metrics.SHOW_WORKOUT_ENERGY
import com.gymnote.app.metrics.StatsScreen
import com.gymnote.app.ui.GymTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class WorkoutEnergyScreenTest {
    private val compose = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, GymDatabase::class.java
    ).build()

    @get:Rule val rules = composeRoomRule(compose, db::close)

    @Test
    fun periodSummaryShowsCoverageAndRespectsTheDisplaySetting() {
        val workout = finishedWorkout()
        runBlocking {
            db.dao().save(workout)
            db.dao().save(finishedWorkout(elapsedMs = 0))
            db.dao().save(BodyRecord(date = LocalDate.now().minusDays(1).toString(), weightKg = 70.0))
        }
        compose.setContent { GymTheme(emptyMap()) { StatsScreen(db) } }
        awaitDisplayed("257 kcal")
        awaitDisplayed("2회 중 1회의 추정값을 합산했습니다.")

        runBlocking { db.dao().save(Setting(SHOW_WORKOUT_ENERGY, "false")) }
        compose.waitUntil(conditionDescription = "Hidden calorie estimate", timeoutMillis = 8_000) {
            compose.onAllNodesWithText("예상 소비 열량").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun workoutDetailUpdatesWhenAnEarlierWeightIsRecorded() {
        val workout = finishedWorkout()
        runBlocking { db.dao().save(workout) }
        compose.setContent {
            GymTheme(emptyMap()) { HistoryDetail(db, workout.id, HistoryOptions(), onBack = {}) }
        }
        awaitDisplayed("예상 열량")
        compose.onNodeWithText("257 kcal").assertDoesNotExist()

        runBlocking { db.dao().save(BodyRecord(date = LocalDate.now().minusDays(1).toString(), weightKg = 70.0)) }
        awaitDisplayed("257 kcal")
    }

    private fun finishedWorkout(elapsedMs: Long = 3_600_000) =
        Workout(title = "운동", date = LocalDate.now().toString(), status = "FINISHED", elapsedMs = elapsedMs)

    private fun awaitDisplayed(label: String) {
        compose.waitUntil(conditionDescription = "Visible workout energy label: $label", timeoutMillis = 8_000) {
            compose.onNodeWithText(label).isDisplayed()
        }
    }
}
