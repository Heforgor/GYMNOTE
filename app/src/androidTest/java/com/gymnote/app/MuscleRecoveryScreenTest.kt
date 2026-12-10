package com.gymnote.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.metrics.STATS_DASHBOARD_LIST_TAG
import com.gymnote.app.metrics.StatsScreen
import com.gymnote.app.ui.GymTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class MuscleRecoveryScreenTest {
    private val compose = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, GymDatabase::class.java
    ).build()

    @get:Rule val rules = composeRoomRule(compose, db::close)

    @Test
    fun muscleStatsPreviewsWhenTheReferenceTimeWillElapse() {
        runBlocking {
            val dao = db.dao()
            val exercise = Exercise(nameKo = "벤치 프레스", primaryMuscle = "가슴")
            val workout = Workout(title = "오전 운동", date = LocalDate.now().toString(),
                status = "FINISHED", endedAt = System.currentTimeMillis() - 3_600_000)
            val movement = WorkoutExercise(workoutId = workout.id, exerciseId = exercise.id, nameKo = exercise.nameKo,
                primaryMuscle = exercise.primaryMuscle)
            dao.save(exercise)
            dao.save(workout)
            dao.save(movement)
            dao.save(WorkoutSet(instanceId = movement.id, weightMg = 60_000_000L, reps = 10, done = true))
        }
        compose.setContent { GymTheme(emptyMap()) { StatsScreen(db) } }
        val detail = "근육군별 실제 수치"
        compose.onNodeWithTag(STATS_DASHBOARD_LIST_TAG).performScrollToNode(hasText(detail))
        compose.onNodeWithText(detail).performClick()
        compose.onNodeWithText("주동근·보조근 상세").performScrollTo().performClick()
        val slider = compose.onNodeWithContentDescription("회복 기준 미리보기")
        compose.waitUntil(conditionDescription = "Recovery preview slider", timeoutMillis = 8_000) {
            compose.onAllNodesWithText("기준 48시간").fetchSemanticsNodes().isNotEmpty()
        }
        slider.performScrollTo()
        compose.onNodeWithText("기준 시간 경과").assertDoesNotExist()
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(48f) }
        val reached = compose.onNodeWithText("기준 시간 경과")
        reached.performScrollTo()
        compose.waitUntil(conditionDescription = "Preview reaches the recovery reference", timeoutMillis = 8_000) {
            reached.isDisplayed()
        }
    }
}
