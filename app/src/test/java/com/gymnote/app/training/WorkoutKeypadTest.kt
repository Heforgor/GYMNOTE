package com.gymnote.app.training

import org.junit.Assert.*
import org.junit.Test

class WorkoutKeypadTest {
    @Test
    fun prefersSeparateWeightAndRepStepsWithLegacyFallback() {
        val options = mapOf("keySmall" to "2", "keyLarge" to "10", "keySmallWeight" to "1.25", "keyLargeReps" to "6")
        assertEquals(KeyAmounts(1.25, 10.0), keyAmounts(options, weight = true))
        assertEquals(KeyAmounts(2.0, 6.0), keyAmounts(options, weight = false))
        assertEquals(KeyAmounts(2.5, 10.0), keyAmounts(options, weight = true, exerciseStep = 2.5))
        assertEquals(KeyAmounts(2.0, 6.0), keyAmounts(options, weight = false, exerciseStep = 2.5))
        assertEquals(KeyAmounts(1.0, 5.0), keyAmounts(mapOf("keySmallReps" to "1.5", "keyLargeReps" to "NaN"), weight = false))
    }

    @Test
    fun directInputAllowsWeightDecimalsAndWholeReps() {
        assertTrue(validSetNumber("50.125", weight = true, final = true))
        assertTrue(validSetNumber("12", weight = false, final = true))
        assertTrue(validSetNumber(".", weight = true))
        assertFalse(validSetNumber(".", weight = true, final = true))
        assertFalse(validSetNumber("1.5", weight = false, final = true))
        assertFalse(validSetNumber("-1", weight = true, final = true))
    }
}
