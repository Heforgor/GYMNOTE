package com.gymnote.app.training

import org.junit.Assert.assertEquals
import org.junit.Test

class KeypadViewportTest {
    private val viewport = KeypadVerticalBounds(top = 80f, bottom = 410f)

    @Test
    fun fullyVisibleFieldDoesNotScrollWhenTheKeypadOpens() {
        assertEquals(0f, keypadRevealDistance(KeypadVerticalBounds(100f, 140f), viewport), 0f)
        assertEquals(0f, keypadRevealDistance(KeypadVerticalBounds(370f, 410f), viewport), 0f)
    }

    @Test
    fun partlyCoveredNextFieldScrollsOnlyToTheBottomBoundary() {
        assertEquals(26f, keypadRevealDistance(KeypadVerticalBounds(396f, 436f), viewport), 0f)
    }

    @Test
    fun fieldAboveTheListScrollsOnlyToTheTopBoundary() {
        assertEquals(-12f, keypadRevealDistance(KeypadVerticalBounds(68f, 108f), viewport), 0f)
    }
}
