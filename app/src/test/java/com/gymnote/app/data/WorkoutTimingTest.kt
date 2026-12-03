package com.gymnote.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutTimingTest {
    @Test
    fun runningTimeResistsWallClockChanges() {
        val workout = Workout(title = "운동", status = "ACTIVE", elapsedMs = 15_000,
            activeSince = 50_000, activeMonotonicMs = 10_000)
        assertEquals(20_000L, workout.elapsed(900_000, 15_000))
        assertEquals(15_000L, workout.copy(status = "PAUSED", activeSince = null).elapsed(900_000, 30_000))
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
