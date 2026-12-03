package com.gymnote.app.data

import com.gymnote.app.training.Overload
import com.gymnote.app.training.overload
import org.junit.Assert.*
import org.junit.Test

class OverloadTest {
    @Test fun waitsForTargetsAndExertionThenCalculatesSuggestion() {
        val previous = WorkoutSet(instanceId = "bench", done = true, weightMg = 80_000_000, reps = 10, rpe = 8.0)
        assertNull(overload(listOf(previous), null, 10, 2_500_000))
        assertNull(overload(listOf(previous.copy(rpe = null)), 8, 10, 2_500_000))
        assertEquals(Overload("증가", 82_500_000), overload(listOf(previous), 8, 10, 2_500_000))
        assertEquals(Overload("감소", 77_500_000), overload(listOf(previous.copy(reps = 5, rpe = 9.5)), 8, 10, 2_500_000))
    }
}
