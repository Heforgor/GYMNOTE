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
}
