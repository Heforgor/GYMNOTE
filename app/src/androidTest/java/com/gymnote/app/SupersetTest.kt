package com.gymnote.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.GymRepository
import com.gymnote.app.training.TrainingEdits
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SupersetTest {
    @Test
    fun inRoundCompletionSkipsRestAndUndoPreservesPositionAndValue() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        try {
            val repo = GymRepository(db, { 5_000 }, { 15_000 }, { 1 })
            val edits = TrainingEdits(db)
            val first = Exercise(nameKo = "운동 A", weightMode = "bodyweight")
            val second = Exercise(nameKo = "운동 B", weightMode = "bodyweight")
            repo.dao.save(first)
            repo.dao.save(second)
            val id = repo.createDraft("슈퍼세트")
            repo.addExercises(id, listOf(first.id, second.id))
            val (a, b) = repo.dao.items(id)
            edits.link(a)
            edits.addSet(a.id)
            val (a1, a2) = repo.dao.rows(a.id)
            val b1 = repo.dao.rows(b.id).single()
            for (set in listOf(a1, b1, a2)) edits.changeSet(set.id) { it.copy(reps = 10, rpe = 8.5) }
            repo.start(id)
            repo.toggleSet(a1.id)
            assertNull(repo.dao.active()?.timerEndsAt)
            assertEquals(b.id, repo.dao.active()?.activeInstanceId)
            repo.toggleSet(b1.id)
            assertEquals(a.id, repo.dao.active()?.activeInstanceId)
            assertEquals(65_000L, repo.dao.active()?.timerEndsAt)
            edits.deleteSet(b1.id)?.let { saved -> edits.restoreSet(saved) }
            val restored = repo.dao.rows(b.id).single()
            assertTrue(restored.done)
            assertEquals(0, restored.position)
            assertEquals(8.5, restored.rpe ?: 0.0, 0.0)
        } finally {
            db.close()
        }
    }
}
