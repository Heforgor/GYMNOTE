package com.gymnote.app.training

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RestTimerDisplayTest {
    @Test
    fun runningCountdownStartsOneSecondBelowTheIdleDisplay() {
        val idle = restTimerDisplay(false, null, 60_000, 60_000, ready = false)
        val firstFrame = restTimerDisplay(true, 60_000, 60_000, 60_000, ready = false)
        assertEquals(60, idle.seconds)
        assertEquals(59, firstFrame.seconds)
        assertTrue(firstFrame.running)
        assertEquals(60_000L, firstFrame.remainingMs)
        assertEquals(60_000L, firstFrame.budgetMs)
        assertEquals(59, restTimerDisplay(true, 59_999, 60_000, 60_000, ready = false).seconds)
        assertEquals(58, restTimerDisplay(true, 59_000, 60_000, 60_000, ready = false).seconds)
    }

    @Test
    fun zeroDisplayDoesNotEndAnActiveTimer() {
        val lastSecond = restTimerDisplay(true, 1_000, 60_000, 60_000, ready = false)
        assertEquals(0, lastSecond.seconds)
        assertEquals(1_000L, lastSecond.remainingMs)
        assertTrue(lastSecond.running)
    }

    @Test
    fun explicitNoRestAndPausedTimersStayStopped() {
        val noRest = restTimerDisplay(false, null, 0, 90_000, ready = false)
        val paused = restTimerDisplay(false, 51_000, 90_000, 90_000, ready = false)
        assertEquals(0, noRest.seconds)
        assertFalse(noRest.running)
        assertEquals(51, paused.seconds)
        assertFalse(paused.running)
    }

    @Test
    fun elapsedDeadlineShowsZeroUntilTheRoomTimerIsCleared() {
        val expired = restTimerDisplay(true, -12, 90_000, 90_000, ready = false)
        assertEquals(0, expired.seconds)
        assertEquals(1L, expired.budgetMs)
        assertFalse(expired.running)
    }
}
