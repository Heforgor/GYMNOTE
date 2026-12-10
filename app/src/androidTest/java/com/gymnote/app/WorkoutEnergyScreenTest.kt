package com.gymnote.app

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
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
import com.gymnote.app.metrics.STATS_DASHBOARD_LIST_TAG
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
        val detail = "상세 통계"
        compose.onNodeWithTag(STATS_DASHBOARD_LIST_TAG).performScrollToNode(hasText(detail))
        compose.onNodeWithText(detail).performClick()
        awaitDisplayed("257.25\u2009kcal")
        val coverage = "2회 중 1회의 추정값을 합산했습니다."
        compose.onNodeWithText(coverage).performScrollTo()
        awaitDisplayed(coverage)

        runBlocking { db.dao().save(Setting(SHOW_WORKOUT_ENERGY, "false")) }
        compose.waitUntil(conditionDescription = "Hidden calorie estimate", timeoutMillis = 8_000) {
            listOf("예상 소비 열량", "257.25\u2009kcal", coverage).all { text ->
                compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
            }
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
        val estimate = "257.25\u2009KCAL"
        compose.onNodeWithText(estimate).assertDoesNotExist()

        runBlocking { db.dao().save(BodyRecord(date = LocalDate.now().minusDays(1).toString(), weightKg = 70.0)) }
        awaitDisplayed(estimate)
    }

    private fun finishedWorkout(elapsedMs: Long = 3_600_000) =
        Workout(title = "운동", date = LocalDate.now().toString(), status = "FINISHED", elapsedMs = elapsedMs)

    private fun awaitDisplayed(label: String) {
        compose.waitUntil(conditionDescription = "Visible workout energy label: $label", timeoutMillis = 8_000) {
            compose.onNodeWithText(label).isDisplayed()
        }
    }
}
