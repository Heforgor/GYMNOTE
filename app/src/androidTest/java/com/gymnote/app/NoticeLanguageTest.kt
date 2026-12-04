package com.gymnote.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.transfer.BackupStatus
import com.gymnote.app.ui.gymResources
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NoticeLanguageTest {
    @Test
    fun backgroundResourcesFollowLanguageAndKeepExistingBackupValues() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val korean = gymResources(context, null)
        val english = gymResources(context, "en")

        assertEquals("휴식 종료", korean.getString(R.string.notice_rest_complete))
        assertEquals("Rest complete", english.getString(R.string.notice_rest_complete))
        assertEquals("You reached 2 goals.", english.getString(R.string.notice_goals_count, 2))

        for (status in BackupStatus.entries) {
            assertEquals(status.savedValue, korean.getString(status.message))
        }
        assertEquals("Automatic Drive backup complete", english.getString(BackupStatus.DriveSuccess.message))
    }
}
