package com.gymnote.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.GymRepository
import com.gymnote.app.history.editDraft
import com.gymnote.app.history.loadLog
import com.gymnote.app.history.saveHistory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryPersistenceTest {
    @Test
    fun explicitSaveEditAndTrashMaintainRecordIdentity() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, GymDatabase::class.java
        ).build()
        try {
            val dao = db.dao()
            val exercise = Exercise(nameKo = "스쿼트", nameEn = "Squat")
            dao.save(exercise)
            val draft = editDraft(null, "kg", "2025-02-01").add(exercise)
            val exerciseDraft = draft.exercises.single()
            val set = exerciseDraft.sets.single().copy(weight = "80", reps = "8")
            val id = saveHistory(db, draft.copy(exercises = listOf(exerciseDraft.copy(sets = listOf(set)))))
            val base = loadLog(db, id)
            assertEquals(80_000_000L, base.exercises.single().sets.single().weightMg)
            assertNull(dao.active())
            val editing = editDraft(base, "lb", base.row.date)
            saveHistory(db, editing.copy(row = editing.row.copy(memo = "수정")))
            val updated = loadLog(db, id)
            assertEquals("수정", updated.row.memo)
            assertEquals(base.exercises, updated.exercises)
            assertTrue(runCatching { saveHistory(db, editing) }.isFailure)
            assertEquals("수정", dao.workout(id)?.memo)
            GymRepository(db).setDeleted(id, true)
            val deletedAt = requireNotNull(dao.workout(id)?.deletedAt)
            assertEquals(1, dao.restoreWorkout(id, deletedAt, deletedAt + 100))
            assertEquals(base.exercises, loadLog(db, id).exercises)
        } finally {
            db.close()
        }
    }
}
