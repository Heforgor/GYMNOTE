package com.gymnote.app

import com.gymnote.app.metrics.reminderDue
import com.gymnote.app.metrics.reminderInterval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BodyReminderTest {
    @Test
    fun usesLatestMeasurementAndNoticeToAvoidEarlyOrRepeatedReminders() {
        val today = LocalDate.of(2026, 12, 4)
        val enabled = today.minusDays(30)
        assertTrue(reminderDue(today, enabled, null, today.minusDays(7), 7))
        assertFalse(reminderDue(today, enabled, null, today.minusDays(6), 7))
        assertFalse(reminderDue(today, enabled, today.minusDays(1), today.minusDays(15), 7))
        assertFalse(reminderDue(today, today, null, today.minusDays(15), 7))
        assertEquals(7, reminderInterval(null))
        assertEquals(7, reminderInterval("0"))
        assertEquals(14, reminderInterval("14"))
    }
}
