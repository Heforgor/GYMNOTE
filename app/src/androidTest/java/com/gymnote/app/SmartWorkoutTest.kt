package com.gymnote.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.Gym
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.GymRepository
import com.gymnote.app.training.SmartTraining
import com.gymnote.app.training.TrainingEdits
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SmartWorkoutTest {
    @Test
    fun previousSetsRespectPlaceAndBulkEditPreservesCompletedSets() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        try {
            val repo = GymRepository(db, { 100_000 }, { 20_000 })
            val edits = TrainingEdits(db)
            val smart = SmartTraining(db)
            val gymA = Gym(name = "A")
            val gymB = Gym(name = "B")
            repo.dao.save(gymA)
            repo.dao.save(gymB)
            val exercise = Exercise(nameKo = "테스트 벤치")
            repo.dao.save(exercise)
            val original = repo.createDraft("이전 운동", gymId = gymA.id)
            repo.addExercises(original, listOf(exercise.id))
            val old = repo.dao.items(original).single()
            val first = repo.dao.rows(old.id).single()
            repo.start(original)
            edits.changeSet(first.id) { it.copy(weightMg = 80_000_000, reps = 8, rpe = 8.5) }
            repo.toggleSet(first.id)
            repo.finish(original)

            val new = repo.createDraft("다른 장소", gymId = gymB.id)
            repo.addExercises(new, listOf(exercise.id))
            val item = repo.dao.items(new).single()
            assertNull(repo.dao.rows(item.id).single().weightMg)
            val workout = requireNotNull(repo.dao.workout(new))
            assertNull(smart.previous(workout, item, false))
            val previous = requireNotNull(smart.previous(workout, item, true))
            smart.applyValues(item, previous)
            val fresh = repo.dao.rows(item.id).single()
            assertEquals(80_000_000L, fresh.weightMg)
            assertNull(fresh.rpe)
            assertFalse(fresh.done)
            edits.addSet(item.id)
            repo.start(new)
            repo.toggleSet(fresh.id)
            smart.applyInput(fresh.id, "kg", "75", weight = true, scope = "all")
            val rows = repo.dao.rows(item.id)
            assertEquals(listOf(80_000_000L, 75_000_000L), rows.map { it.weightMg })
            assertEquals(listOf(true, false), rows.map { it.done })
        } finally {
            db.close()
        }
    }
}
