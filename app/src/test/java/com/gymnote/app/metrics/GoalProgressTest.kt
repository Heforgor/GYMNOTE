package com.gymnote.app.metrics

import com.gymnote.app.data.BodyRecord
import com.gymnote.app.data.Goal
import com.gymnote.app.data.Workout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class GoalProgressTest {
    private val today = LocalDate.of(2026, 12, 4)

    @Test
    fun countsOnlyCompletedRecordsInTheGoalPeriod() {
        val goal = Goal(metric = "주간 운동 횟수", target = 2.0, startDate = "2026-12-01", endDate = "2026-12-07")
        val workouts = listOf(
            Workout(title = "기간 전", status = "FINISHED", date = "2026-11-30"),
            Workout(title = "시작일", status = "FINISHED", date = "2026-12-01"),
            Workout(title = "삭제", status = "FINISHED", date = "2026-12-02", deletedAt = 1),
            Workout(title = "진행 중", status = "ACTIVE", date = "2026-12-03"),
            Workout(title = "오늘", status = "FINISHED", date = "2026-12-04"),
            Workout(title = "미래", status = "FINISHED", date = "2026-12-05")
        )
        val progress = progressFor(goal, GoalInputs(workouts = workouts), today)
        assertEquals(2.0, progress.amount)
        assertTrue(progress.achieved)
    }

    @Test
    fun bodyTargetsUseLatestNonmissingValueAndCorrectDirection() {
        val goal = Goal(metric = "체중 이하", target = 75.0, startDate = "2026-12-01", endDate = "2026-12-07")
        val input = GoalInputs(bodies = listOf(
            BodyRecord(date = "2026-12-04", fatPercent = 17.0),
            BodyRecord(date = "2026-12-02", weightKg = 76.0),
            BodyRecord(date = "2026-12-03", weightKg = 74.5)
        ))
        assertEquals(74.5, progressFor(goal, input, today).amount)
        assertTrue(progressFor(goal, input, today).achieved)
        assertFalse(progressFor(goal.copy(target = 70.0), input, today).achieved)
    }
}
