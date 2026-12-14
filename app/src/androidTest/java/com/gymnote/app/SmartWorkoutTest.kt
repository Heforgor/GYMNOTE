package com.gymnote.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.Gym
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.GymRepository
import com.gymnote.app.data.Setting
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.training.ProgressionPlan
import com.gymnote.app.training.planKey
import com.gymnote.app.training.saveProgressionPlan
import com.gymnote.app.training.SmartTraining
import com.gymnote.app.training.TrainingEdits
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SmartWorkoutTest {
    @Test
    fun newRoutineUsesTheDefaultGymHistoryWithoutChangingSavedRoutines() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, GymDatabase::class.java
        ).build()
        try {
            val repo = GymRepository(db)
            val dao = repo.dao
            val gym = Gym(name = "기본 장소", isDefault = true)
            val squat = Exercise(nameKo = "스쿼트")
            val bench = Exercise(nameKo = "벤치 프레스")
            dao.save(gym)
            dao.save(squat)
            dao.save(bench)
            val saved = repo.createRoutine("기존 루틴", listOf(squat.id))
            val savedItem = dao.items(saved).single()
            val savedSet = dao.rows(savedItem.id).single()
            val history = Workout(title = "최근 운동", status = "FINISHED", gymId = gym.id)
            dao.save(history)
            val past = WorkoutExercise(workoutId = history.id, exerciseId = squat.id, nameKo = squat.nameKo, restSeconds = 90)
            dao.save(past)
            val set = WorkoutSet(instanceId = past.id, weightMg = 20_000_000L, reps = 12, type = "웜업",
                grip = "와이드", restSeconds = 60, done = true, rpe = 8.0, completedAt = 1L, startedAt = 0L)
            dao.save(set)
            dao.save(set.copy(id = "second", position = 1, weightMg = 25_000_000L, type = "일반"))
            dao.save(set.copy(id = "pending", position = 2, done = false))

            val routine = repo.createRoutine("새 루틴", listOf(squat.id, bench.id))
            val items = dao.items(routine)
            val copied = dao.rows(items.first().id)
            assertEquals(90, items.first().restSeconds)
            assertEquals(listOf(20_000_000L, 25_000_000L), copied.map { it.weightMg })
            assertEquals(listOf(12, 12), copied.map { it.reps })
            assertEquals(listOf("웜업", "일반"), copied.map { it.type })
            assertTrue(copied.all { it.grip == "와이드" && it.restSeconds == 60 && !it.done &&
                it.rpe == null && it.completedAt == null && it.startedAt == null })
            assertNull(dao.rows(items.last().id).single().weightMg)
            assertEquals(savedSet, dao.rows(savedItem.id).single())
            assertEquals(set, dao.set(set.id))
            assertNull(dao.workout(routine)?.gymId)

            dao.save(Setting("autoLoad", "false"))
            val disabled = repo.createRoutine("자동 입력 끔", listOf(squat.id))
            assertNull(dao.rows(dao.items(disabled).single().id).single().weightMg)
        } finally {
            db.close()
        }
    }

    @Test
    fun freeWorkoutReplacementLoadsTheNewExercisesRecentSets() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        try {
            val repo = GymRepository(db, { 100_000 }, { 20_000 })
            val dao = repo.dao
            val edits = TrainingEdits(db)
            val bench = Exercise(nameKo = "벤치 프레스")
            val squat = Exercise(nameKo = "스쿼트")
            dao.save(bench)
            dao.save(squat)
            val history = Workout(title = "이전 운동", status = "FINISHED")
            dao.save(history)
            val past = WorkoutExercise(workoutId = history.id, exerciseId = squat.id, nameKo = squat.nameKo,
                restSeconds = 95)
            dao.save(past)
            val first = WorkoutSet(instanceId = past.id, weightMg = 60_000_000L, reps = 10, done = true,
                type = "웜업", grip = "와이드", restSeconds = 70, rpe = 8.5, completedAt = 50_000L,
                completionIntervalMs = 12_000L, startedAt = 43_000L, actualRestMs = 7_000L)
            val second = first.copy(id = "past-second", position = 1, weightMg = 80_000_000L, reps = 8, type = "일반")
            dao.save(first)
            dao.save(second)
            dao.save(second.copy(id = "past-incomplete", position = 2, done = false))

            val id = repo.createDraft("자유운동")
            repo.addExercises(id, listOf(bench.id))
            repo.start(id)
            val before = dao.items(id).single()
            dao.save(Setting("overloadMin:${bench.id}", "8"))
            dao.saveProgressionPlan(before, ProgressionPlan(bench.id, enabled = true, reps = 8..12, expected = 3))
            val input = dao.rows(before.id).single()
            edits.changeSet(input.id) { it.copy(weightMg = 30_000_000L, reps = 5) }
            edits.replace(before, bench.id)
            assertEquals(input.id, dao.rows(before.id).single().id)
            assertEquals(5, dao.rows(before.id).single().reps)
            assertNotNull(dao.setting(planKey(before)))

            edits.replace(before, squat.id)
            val replacement = dao.items(id).single()
            val rows = dao.rows(replacement.id)
            assertEquals(before.id, replacement.id)
            assertEquals(squat.id, replacement.exerciseId)
            assertEquals(95, replacement.restSeconds)
            assertEquals(listOf(60_000_000L, 80_000_000L), rows.map { it.weightMg })
            assertEquals(listOf(10, 8), rows.map { it.reps })
            assertEquals(listOf("웜업", "일반"), rows.map { it.type })
            assertTrue(rows.all { it.id !in listOf(first.id, second.id) && !it.done && it.grip == "와이드" &&
                it.restSeconds == 70 && it.rpe == null && it.completedAt == null &&
                it.completionIntervalMs == null && it.startedAt == null && it.actualRestMs == null })
            assertEquals(first, dao.set(first.id))
            assertNull(dao.setting(planKey(before)))
            assertEquals("8", dao.setting("overloadMin:${bench.id}"))

            edits.replace(replacement, bench.id)
            assertNull(dao.rows(before.id).single().weightMg)
            dao.save(Setting("autoLoad", "false"))
            edits.replace(dao.items(id).single(), squat.id)
            assertNull(dao.rows(before.id).single().weightMg)
            assertNull(dao.items(id).single().restSeconds)
        } finally {
            db.close()
        }
    }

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
