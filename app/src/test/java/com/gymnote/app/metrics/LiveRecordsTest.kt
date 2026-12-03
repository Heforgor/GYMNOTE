package com.gymnote.app.metrics

import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.training.recordValues
import org.junit.Assert.*
import org.junit.Test

class LiveRecordsTest {
    @Test
    fun liveRecordsUseCompletedSetsAndRespectWarmupAndDropPreferences() {
        val warmup = WorkoutSet(instanceId = "bench", weightMg = 100_000_000, reps = 5, done = true, type = "웜업")
        val working = WorkoutSet(instanceId = "bench", weightMg = 80_000_000, reps = 8, done = true)
        val plan = working.copy(weightMg = 130_000_000, done = false)
        val drop = working.copy(weightMg = 60_000_000, reps = 12, type = "드랍")
        val values = recordValues(listOf(warmup, working, plan, drop), warmup = false, drop = true, formula = "Epley")
        assertEquals(80.0, values["weight"])
        assertEquals(1360.0, values["volume"])
        assertEquals(8.0, values["reps:80000000"])
        assertEquals(101.333333, values["1rm"] ?: 0.0, 0.000001)
        assertNull(values["reps:100000000"])
        assertEquals(640.0, recordValues(listOf(working, drop), warmup = false, drop = false, formula = "Epley")["volume"])
    }
}
