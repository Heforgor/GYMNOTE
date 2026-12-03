package com.gymnote.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SessionSlotTest {
    @Test
    fun onlyUnfinishedSessionsOwnTheActiveSlot() {
        listOf("DRAFT", "ACTIVE", "PAUSED").forEach { assertEquals(1, sessionSlot(it)) }
        listOf("ROUTINE", "FINISHED", "DISCARDED").forEach { assertNull(sessionSlot(it)) }
        assertThrows(IllegalStateException::class.java) { sessionSlot("UNKNOWN") }
    }
}
