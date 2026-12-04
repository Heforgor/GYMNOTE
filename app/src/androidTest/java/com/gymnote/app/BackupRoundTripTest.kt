package com.gymnote.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.BodyRecord
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.transfer.ArchiveFiles
import com.gymnote.app.transfer.BackupStore
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupRoundTripTest {
    @Test
    fun missingAttachmentLeavesPreviousVerifiedArchiveInPlace() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        val output = File.createTempFile("gym-existing-backup-", ".zip", context.cacheDir)
        try {
            val store = BackupStore(context, db)
            db.dao().save(Setting("theme", "dark"))
            store.create(output)
            val validSize = output.length()
            val validHash = ArchiveFiles.hash(output)
            db.dao().save(BodyRecord(date = "2026-12-03", photo = "missing-${UUID.randomUUID()}.png"))
            assertTrue(runCatching { store.create(output) }.isFailure)
            assertEquals(validSize, output.length())
            assertEquals(validHash, ArchiveFiles.hash(output))
            store.inspect(output).close()
        } finally {
            output.delete()
            db.close()
        }
    }

    @Test
    fun verifiedBackupRestoresSettingsAndAttachmentsWithoutDeviceConfiguration() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        val assets = File(context.filesDir, "attachments").apply { mkdirs() }
        val path = File(assets, "body-${UUID.randomUUID()}.png")
        val file = File.createTempFile("gym-test-backup-", ".zip", context.cacheDir)
        val bad = File.createTempFile("gym-test-bad-", ".zip", context.cacheDir)
        try {
            path.writeText("test-attachment")
            val dao = db.dao()
            val body = BodyRecord(date = "2026-12-02", fatPercent = 20.0, photo = path.name)
            dao.save(body)
            dao.save(Setting("theme", "light"))
            dao.save(Setting("_device:backupFolder", "test-device-only"))
            val store = BackupStore(context, db)
            store.create(file)
            val preview = store.inspect(file)
            try {
                assertTrue(preview.description.contains("신체 1"))
                assertTrue(preview.entries.containsKey("attachments/${path.name}"))
                assertFalse(preview.entries.getValue("data/Setting.jsonl").readText().contains("test-device-only"))
                dao.save(Setting("theme", "dark"))
                assertTrue(runCatching { store.restore(preview, merge = true) }.isFailure)
                assertEquals("dark", dao.setting("theme"))
                val preserved = store.restore(preview, merge = false)
                try {
                    assertEquals("light", dao.setting("theme"))
                    assertEquals("test-device-only", dao.setting("_device:backupFolder"))
                    assertEquals("test-attachment", path.readText())
                } finally { preserved.delete() }
                bad.writeBytes(byteArrayOf(1, 2, 3))
                assertTrue(runCatching { store.inspect(bad) }.isFailure)
                assertEquals("light", dao.setting("theme"))
            } finally { preview.close() }
        } finally {
            db.close()
            file.delete()
            bad.delete()
            path.delete()
        }
    }
}
