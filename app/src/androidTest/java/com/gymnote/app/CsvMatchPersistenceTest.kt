package com.gymnote.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.ExerciseDataset
import com.gymnote.app.data.Setting
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.transfer.CsvMatchKind
import com.gymnote.app.transfer.CsvTransfer
import com.gymnote.app.transfer.changeCsvMatch
import com.gymnote.app.transfer.csvMatches
import com.gymnote.app.transfer.csvSetOriginKey
import com.gymnote.app.transfer.fleekMappingKey
import com.gymnote.app.transfer.gymnoteMappingKey
import java.io.StringWriter
import com.gymnote.app.transfer.saveCsvMatchSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CsvMatchPersistenceTest {
    @Test
    fun gymnoteCsvRoundTripKeepsExactCardioDespiteAnEarlierAutomaticMatch() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        val target = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        try {
            val cardio = Exercise(id = "test-cardio", nameKo = "실내 자전거", category = "유산소")
            val strength = Exercise(id = "test-strength", nameKo = cardio.nameKo, custom = true)
            val workout = Workout(title = "유산소", status = "FINISHED", date = "2025-01-12")
            val item = WorkoutExercise(workoutId = workout.id, exerciseId = cardio.id, nameKo = cardio.nameKo)
            val set = WorkoutSet(instanceId = item.id, reps = 8, done = true)
            val sourceDao = source.dao()
            sourceDao.save(cardio)
            sourceDao.save(workout)
            sourceDao.save(item)
            sourceDao.save(set)
            val output = StringWriter()
            CsvTransfer(source).export("세트", null, null, output)

            val targetDao = target.dao()
            targetDao.save(cardio)
            targetDao.save(strength)
            val key = gymnoteMappingKey(cardio.id)
            targetDao.save(Setting(key, strength.id))
            saveCsvMatchSource(targetDao, key, cardio.nameKo, CsvMatchKind.AUTOMATIC)

            val csv = CsvTransfer(target)
            val rows = csv.parse(output.toString().reader())
            val stalePreview = mapOf(cardio.id to strength.id)
            val imported = csv.importGymnote(rows, stalePreview, manual = emptySet())
            assertEquals(CsvTransfer.GymnoteImportResult(1, 1, 0, 0), imported)
            assertEquals(cardio.id, targetDao.instance(item.id)?.exerciseId)
            assertEquals(set, targetDao.set(set.id))
            assertEquals(cardio.id, targetDao.setting(key))
            assertEquals(CsvTransfer.GymnoteImportResult(0, 0, 0, 1), csv.importGymnote(rows, emptyMap()))
        } finally {
            target.close()
            source.close()
        }
    }

    @Test
    fun catalogueUpdateRelinksOnlyReviewedUnmatchedCsvSets() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        try {
            val dao = db.dao()
            val sourceName = "머신 로우 로우"
            val key = fleekMappingKey(sourceName)
            val placeholder = Exercise(nameKo = sourceName, custom = true)
            val workout = Workout(title = "가져온 기록", status = "FINISHED", date = "2025-01-12", memo = "메모", elapsedMs = 60_000)
            val item = WorkoutExercise(workoutId = workout.id, exerciseId = placeholder.id, nameKo = sourceName)
            val tracked = WorkoutSet(instanceId = item.id, done = true, weightMg = 12_000_000, reps = 8,
                startedAt = 100, completedAt = 200)
            val direct = tracked.copy(id = "direct", position = 1)
            dao.save(placeholder)
            dao.save(workout)
            dao.save(item)
            dao.save(tracked)
            dao.save(direct)
            dao.save(Setting(key, placeholder.id))
            dao.save(Setting(csvSetOriginKey(tracked.id), key))
            saveCsvMatchSource(dao, key, sourceName, CsvMatchKind.UNMATCHED)
            val manualKey = fleekMappingKey("네거티브 풀업")
            dao.save(Setting(manualKey, placeholder.id))
            saveCsvMatchSource(dao, manualKey, "네거티브 풀업", CsvMatchKind.MANUAL)

            repeat(2) { ExerciseDataset.install(context, db) }

            val moved = requireNotNull(dao.set(tracked.id))
            assertEquals(tracked.copy(instanceId = moved.instanceId), moved)
            assertEquals("gymnote-seated-machine-low-row", dao.instance(moved.instanceId)?.exerciseId)
            assertEquals(direct, dao.set(direct.id))
            assertEquals(placeholder.id, dao.instance(item.id)?.exerciseId)
            assertEquals(workout, dao.workout(workout.id))
            assertEquals(placeholder, dao.exercise(placeholder.id))
            assertEquals(placeholder.id, dao.setting(manualKey))
            assertEquals("gymnote-seated-machine-low-row", dao.setting(key))
            assertEquals(2, dao.sets().first().size)
        } finally {
            db.close()
        }
    }

    @Test
    fun remapKeepsRepeatedSetsAndLeavesOtherOriginsAndLaterSetsInPlace() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        try {
            val dao = db.dao()
            val current = Exercise(nameKo = "기존 운동")
            val target = Exercise(nameKo = "새 운동")
            dao.save(current)
            dao.save(target)
            val workout = Workout(title = "CSV", status = "FINISHED", date = "2025-01-12")
            val first = WorkoutExercise(id = "item-one", workoutId = workout.id, exerciseId = "source-one", nameKo = "CSV A")
            val second = first.copy(id = "item-two", exerciseId = "source-two", nameKo = "CSV B", position = 1)
            val a = WorkoutSet(id = "set-a", instanceId = first.id, weightMg = 50_000_000, reps = 10, done = true)
            val b = a.copy(id = "set-b", position = 1)
            val c = a.copy(id = "set-c", instanceId = second.id)
            val rows = listOf(CsvTransfer.Row(workout, first, a), CsvTransfer.Row(workout, first, b), CsvTransfer.Row(workout, second, c))
            val csv = CsvTransfer(db)
            csv.importGymnote(rows, mapOf(first.exerciseId to current.id, second.exerciseId to current.id))
            val added = a.copy(id = "set-later", position = 2)
            dao.save(added)
            val match = csvMatches(dao.csvMatchSettingsFlow().first(), dao.csvSourceCounts().first()).single { it.name == "CSV A" }

            assertEquals(2, match.sets)
            changeCsvMatch(db, match, target.id)
            val moved = requireNotNull(dao.set(a.id))
            assertNotEquals(first.id, moved.instanceId)
            assertEquals(target.id, dao.instance(moved.instanceId)?.exerciseId)
            assertEquals(a.copy(instanceId = moved.instanceId), moved)
            assertEquals(b.copy(instanceId = moved.instanceId), dao.set(b.id))
            assertEquals(c, dao.set(c.id))
            assertEquals(current.id, dao.instance(second.id)?.exerciseId)
            assertEquals(added, dao.set(added.id))
            assertEquals(current.id, dao.instance(first.id)?.exerciseId)
            assertEquals(workout, dao.workout(workout.id))
            assertEquals(1, csv.importGymnote(rows, emptyMap()).duplicates)

            val saved = csvMatches(dao.csvMatchSettingsFlow().first(), dao.csvSourceCounts().first()).single { it.name == "CSV A" }
            assertEquals(CsvMatchKind.MANUAL, saved.kind)
            assertEquals(target.id, saved.target)
            val next = workout.copy(id = "workout-next")
            val nextItem = first.copy(id = "item-next", workoutId = next.id)
            csv.importGymnote(listOf(CsvTransfer.Row(next, nextItem, a.copy(id = "set-next", instanceId = nextItem.id))), emptyMap())
            assertEquals(target.id, dao.instance(nextItem.id)?.exerciseId)
        } finally {
            db.close()
        }
    }
}
