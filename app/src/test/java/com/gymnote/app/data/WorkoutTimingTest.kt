package com.gymnote.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutTimingTest {
    @Test
    fun timerAdjustmentProvidesThePersistedExerciseDefault() {
        val item = WorkoutExercise(workoutId = "w", exerciseId = "e", nameKo = "운동", restSeconds = 60)
        assertEquals(90, restDurationSeconds(adjustedRestDuration(null, 60_000, 30_000)))
        assertEquals(80, restDurationSeconds(adjustedRestDuration(49_500, 60_000, 30_000)))
        assertEquals(0, restDurationSeconds(adjustedRestDuration(10_000, 60_000, -30_000)))
        assertEquals(600, restDurationSeconds(adjustedRestDuration(null, 590_000, 30_000)))
        assertEquals(90, item.configuredRestSeconds("90"))
        assertEquals(0, item.configuredRestSeconds("0"))
        assertEquals(null, item.configuredRestSeconds("default"))
        assertEquals(60, item.configuredRestSeconds(null))
    }

    @Test
    fun runningTimeResistsWallClockChanges() {
        val workout = Workout(title = "운동", status = "ACTIVE", elapsedMs = 15_000,
            activeSince = 50_000, activeMonotonicMs = 10_000)
        assertEquals(20_000L, workout.elapsed(900_000, 15_000))
        assertEquals(15_000L, workout.copy(status = "PAUSED", activeSince = null).elapsed(900_000, 30_000))
    }

    @Test
    fun exerciseRestDistinguishesDefaultOverrideAndDisabled() {
        assertEquals(60, effectiveRestSeconds(null, null, 60))
        assertEquals(90, effectiveRestSeconds(null, 90, 60))
        assertEquals(30, effectiveRestSeconds(30, 90, 60))
        assertEquals(0, effectiveRestSeconds(30, 0, 60))
        assertEquals(0, effectiveRestSeconds(0, null, 60))
    }

    @Test
    fun restDeadlineSurvivesSavingDelayAndKeepsTheFirstSecond() {
        val rest = requireNotNull(setRestDeadline(90, 10_000, 2_000, hasNextSet = true, waitingForPartner = false))
        val workout = Workout(title = "운동", status = "ACTIVE", bootCount = 3).withSetRest("set", rest)
        assertEquals(100_000L, workout.timerEndsAt)
        assertEquals(92_000L, workout.timerMonotonicMs)
        assertEquals(89_400L, workout.restRemaining(10_600, 2_600, 3))
        assertEquals(87_000L, workout.restRemaining(13_000, 5_000, 3))
        assertEquals(90, ((89_400L + 999) / 1_000).toInt())
    }

    @Test
    fun noAutomaticRestForDisabledRestLastSetOrUnfinishedSupersetRound() {
        assertEquals(null, setRestDeadline(0, 1_000, 500, hasNextSet = true, waitingForPartner = false))
        assertEquals(null, setRestDeadline(90, 1_000, 500, hasNextSet = false, waitingForPartner = false))
        assertEquals(null, setRestDeadline(90, 1_000, 500, hasNextSet = true, waitingForPartner = true))
    }

    @Test
    fun completionValidationUsesTheLatestInputAndEventTime() {
        val item = WorkoutExercise(workoutId = "workout", exerciseId = "exercise", nameKo = "스쿼트")
        val row = WorkoutSet(instanceId = item.id, weightMg = 60_000_000)
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            requireSetCompletion(item, listOf(row), 10_000)
        }
        requireSetCompletion(item, listOf(row.copy(reps = 8)), 10_000)
    }

    @Test
    fun restUsesMonotonicTimeWithinBootAndWallDeadlineAfterReboot() {
        val workout = Workout(title = "운동", status = "ACTIVE", bootCount = 3,
            timerEndsAt = 260_000, timerMonotonicMs = 140_000)
        assertEquals(30_000L, workout.restRemaining(500_000, 110_000, 3))
        assertEquals(10_000L, workout.restRemaining(250_000, 10_000, 4))
        assertEquals(-5_000L, workout.restRemaining(265_000, 20_000, 4))
    }
}
