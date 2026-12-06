package com.gymnote.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.GymRepository
import com.gymnote.app.training.TrainingEdits
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkoutPersistenceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private suspend fun <T> withDatabase(file: String, block: suspend (GymDatabase) -> T): T {
        val db = Room.databaseBuilder(context, GymDatabase::class.java, file)
            .addMigrations(GymDatabase.migration1To2, GymDatabase.migration2To3, GymDatabase.migration3To4).build()
        try {
            return block(db)
        } finally {
            db.close()
        }
    }

    @Test
    fun delayedAndRepeatedCompletionUsesTheOriginalEventDeadline() = runBlocking {
        val file = "gym-check-${UUID.randomUUID()}.db"
        try {
            withDatabase(file) { db ->
                var wall = 30_000L
                var mono = 5_000L
                val repo = GymRepository(db, { wall }, { mono }, { 3 })
                val exercise = Exercise(nameKo = "스쿼트", weightMode = "bodyweight")
                db.dao().save(exercise)
                val id = repo.createDraft("운동")
                repo.addExercises(id, listOf(exercise.id, exercise.id))
                val row = db.dao().rows(db.dao().items(id).first().id).single()
                TrainingEdits(db).changeSet(row.id) { it.copy(reps = 8, restSeconds = 90) }
                repo.start(id)

                val tappedWall = wall + 1_000L
                val tappedMono = mono + 1_000L
                wall += 4_000L
                mono += 4_000L
                val completed = repo.toggleSet(row.id, restStartedAt = tappedWall,
                    restStartedMonotonic = tappedMono, requestedDone = true)
                assertEquals(tappedWall + 90_000L, completed.timerEndsAt)
                assertEquals(tappedMono + 90_000L, completed.timerMonotonicMs)
                assertEquals(tappedWall, db.dao().set(row.id)?.completedAt)

                wall += 1_000L
                mono += 1_000L
                assertEquals(completed, repo.toggleSet(row.id, requestedDone = true))
                assertTrue(requireNotNull(db.dao().set(row.id)).done)
                assertEquals(completed, db.dao().active())
            }
        } finally {
            context.deleteDatabase(file)
        }
    }

    @Test
    fun activeAndCompletedWorkoutSurviveReopeningWithoutMutatingRoutine() = runBlocking {
        val file = "gym-session-${UUID.randomUUID()}.db"
        try {
            var clock = 1_800_000_000_000L
            var mono = 100_000L
            val (id, routineId) = withDatabase(file) { db ->
                val repo = GymRepository(db, { clock }, { mono })
                val exercise = Exercise(nameKo = "바벨 스쿼트")
                db.dao().save(exercise)
                val routineId = repo.createRoutine("하체", listOf(exercise.id, exercise.id))
                val id = repo.createDraft("오늘 하체", routineId)
                repo.start(id)
                val item = db.dao().items(id).first()
                val row = db.dao().rows(item.id).single()
                TrainingEdits(db).changeSet(row.id) { it.copy(weightMg = 80_000_000, reps = 8) }
                clock += 30_000
                mono += 30_000
                repo.toggleSet(row.id)
                assertEquals(clock + 60_000, db.dao().active()?.timerEndsAt)
                id to routineId
            }
            withDatabase(file) { db ->
                val repo = GymRepository(db, { clock }, { mono })
                assertEquals(id, db.dao().active()?.id)
                repo.pause(id)
                clock += 80_000
                mono += 80_000
                repo.resume(id)
                assertEquals(clock + 60_000, db.dao().active()?.timerEndsAt)
                clock += 15_000
                mono += 15_000
                val next = db.dao().items(id)[1]
                repo.markNextSetStarted(id, next.id)
                assertEquals(95_000L, db.dao().rows(next.id).single().actualRestMs)
                assertNull(db.dao().active()?.timerEndsAt)
                assertTrue(repo.finish(id))
                assertFalse(repo.finish(id))
            }
            withDatabase(file) { db ->
                assertNull(db.dao().active())
                assertEquals(45_000L, db.dao().workout(id)?.elapsedMs)
                val sets = db.dao().items(id).flatMap { db.dao().rows(it.id) }
                assertEquals(1, sets.count { it.done })
                assertEquals(8, sets.first().reps)
                val original = db.dao().items(routineId).flatMap { db.dao().rows(it.id) }
                assertTrue(original.all { !it.done && it.reps == null })
            }
        } finally {
            context.deleteDatabase(file)
        }
    }
}
