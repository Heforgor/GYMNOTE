package com.gymnote.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.GymRepository
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutDetailRecord
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds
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
    fun observerReceivesTheCompleteEditedRecordWithoutChangingItsRoutineOrOtherWorkout() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, GymDatabase::class.java
        ).build()
        try {
            val dao = db.dao()
            val exercise = Exercise(nameKo = "벤치 프레스")
            dao.save(exercise)
            val routine = Workout(title = "원본 루틴", status = "ROUTINE")
            dao.save(routine)
            val draft = editDraft(null, "kg", "2025-02-01").add(exercise)
            val item = draft.exercises.single()
            val input = item.sets.single().copy(weight = "60", reps = "8")
            val id = saveHistory(db, draft.copy(row = draft.row.copy(routineId = routine.id),
                exercises = listOf(item.copy(sets = listOf(input)))))
            val other = Workout(title = draft.row.title, date = draft.row.date, status = "FINISHED")
            dao.save(other)
            val updates = Channel<WorkoutDetailRecord?>(Channel.UNLIMITED)
            val observation = launch { dao.observeWorkoutDetail(id).collect { updates.send(it) } }
            try {
                val initial = requireNotNull(withTimeout(5.seconds) { updates.receive() })
                assertEquals(60_000_000L, initial.exercises.single().sets.single().weightMg)
                val editing = editDraft(loadLog(db, id), "kg", draft.date)
                val editingItem = editing.exercises.single()
                assertEquals(id, saveHistory(db, editing.copy(
                    row = editing.row.copy(title = "수정한 운동", memo = "수정한 메모"),
                    exercises = listOf(editingItem.copy(sets = listOf(editingItem.sets.single().copy(weight = "70", reps = "9"))))
                )))
                val updated = requireNotNull(withTimeout(5.seconds) { updates.receive() })
                val updatedSet = updated.exercises.single().sets.single()
                assertEquals(id, updated.workout.id)
                assertEquals(routine.id, updated.workout.routineId)
                assertEquals("수정한 운동", updated.workout.title)
                assertEquals("수정한 메모", updated.workout.memo)
                assertEquals(input.row.id, updatedSet.id)
                assertEquals(70_000_000L, updatedSet.weightMg)
                assertEquals(9, updatedSet.reps)
                assertEquals(routine, dao.workout(routine.id))
                assertEquals(other, dao.workout(other.id))
            } finally {
                observation.cancel()
            }
        } finally {
            db.close()
        }
    }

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
