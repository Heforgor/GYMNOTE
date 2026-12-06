package com.gymnote.app.metrics

import org.junit.Assert.*
import org.junit.Test

class FitnessMathTest {
    @Test fun calculatedResultsRoundHalfUpAndTrimTrailingZeros() {
        val grouped = resultNumberFormat(java.util.Locale.US)
        for ((number, expected) in listOf(44.80 to "44.8", 52.333 to "52.33", 60.0 to "60", 1.005 to "1.01")) {
            assertEquals(expected, number.fmt())
            assertEquals(expected, grouped.formatResult(number))
        }
    }

    @Test fun standardOneRmAndUnitRoundTrip() {
        assertEquals(101.333333, FitnessMath.oneRm(80.0, 8) ?: 0.0, 0.000001)
        assertEquals(80.0, FitnessMath.oneRm(80.0, 1, "Brzycki") ?: 0.0, 0.0)
        assertNull(FitnessMath.oneRm(80.0, 37, "Brzycki"))
        assertEquals(80.0, FitnessMath.kg(FitnessMath.display(80.0, "lb"), "lb"), 0.000001)
    }

    @Test fun countsForBothSidesLimitPlateSelection() {
        val inventory = mapOf(20_000 to 2, 10_000 to 2, 2_500 to 2, 5_000 to 1)
        val result = requireNotNull(FitnessMath.plates(85_000, 20_000, inventory))
        assertEquals(85_000, result.total)
        assertEquals(mapOf(20_000 to 1, 10_000 to 1, 2_500 to 1), result.eachSide)
        assertEquals(80_000, FitnessMath.plates(81_000, 20_000, inventory)?.total)
        assertNull(FitnessMath.plates(15_000, 20_000, inventory))
    }

    @Test fun bodyAndMacroCalculationsUseDocumentedFormulas() {
        assertEquals(64.0, FitnessMath.leanMass(80.0, 20.0) ?: 0.0, 0.0)
        assertEquals(1752.4, FitnessMath.katch(80.0, 20.0) ?: 0.0, 0.001)
        assertEquals(378.0, FitnessMath.macros(2800.0, 160.0, 72.0)?.carbs ?: 0.0, 0.0)
        assertNull(FitnessMath.macros(1000.0, 160.0, 72.0))
    }
}
