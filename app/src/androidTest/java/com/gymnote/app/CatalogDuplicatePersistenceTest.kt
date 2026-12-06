package com.gymnote.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.ExerciseDataset
import com.gymnote.app.data.ExerciseSearchIndex
import com.gymnote.app.data.Catalog
import com.gymnote.app.data.reviewedExercises
import com.gymnote.app.training.isVisibleInBasicPicker
import com.gymnote.app.data.Goal
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Note
import com.gymnote.app.data.Setting
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.data.reconcileCatalogDuplicates
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogDuplicatePersistenceTest {
    @Test
    fun reviewedCatalogRegistersAndShowsAllRowsOnFreshInstallAndVersionFiveUpdate() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (updating in listOf(false, true)) {
            val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
            try {
                val dao = db.dao()
                val oldPress = Catalog.entries.single { it.id == "gymnote-overhead-press" }
                if (updating) {
                    dao.save(oldPress.copy(favorite = true))
                    dao.save(Setting("catalogLabelRevision", "5"))
                }
                ExerciseDataset.refreshOnLaunch(context, db)
                val dataset = ExerciseDataset.install(context, db)
                val active = dao.exercises().first().filter { it.deletedAt == null && !it.custom }
                val index = ExerciseSearchIndex(active)
                assertEquals(1374, active.size)
                for (review in reviewedExercises) {
                    val row = active.single { it.id == review.id }
                    assertEquals(review.name, row.nameKo)
                    assertTrue(row.isVisibleInBasicPicker(dataset.keys, ""))
                    assertEquals(0, index.ranking(review.name)(row))
                    assertTrue(dataset.getValue(row.id).instructionsKo.isNotBlank())
                }
                if (updating) assertTrue(dao.exercise(oldPress.id)!!.favorite)
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun smithSquatIsUniqueOnFreshInstallAndWhenUpgradingLegacyData() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val legacy = Catalog.entries.single { it.id == "gymnote-smith-squat" }
        for (updating in listOf(false, true)) {
            val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
            try {
                val dao = db.dao()
                val workout = Workout(title = "기존 기록", status = "FINISHED")
                val instance = WorkoutExercise(workoutId = workout.id, exerciseId = legacy.id, nameKo = legacy.nameKo)
                if (updating) {
                    dao.save(legacy.copy(favorite = true))
                    dao.save(workout)
                    dao.save(instance)
                    dao.save(Setting("csv:gymnote:exercise:smith", legacy.id))
                }
                repeat(2) {
                    ExerciseDataset.install(context, db)
                    val active = dao.exercises().first().filter { it.deletedAt == null }
                    val smith = active.single { it.nameKo == legacy.nameKo }
                    assertEquals("exercises-dataset:0770", smith.id)
                    assertEquals(smith, ExerciseSearchIndex(active).automatic(legacy.nameEn))
                    if (updating) {
                        assertTrue(smith.favorite)
                        assertEquals(instance.copy(exerciseId = smith.id), dao.instance(instance.id))
                        assertEquals(smith.id, dao.setting("csv:gymnote:exercise:smith"))
                    }
                }
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun recordsAndReferencesMoveOnceWithoutChangingSnapshotsOrSets() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        try {
            val dao = db.dao()
            val old = Exercise(id = "exercises-dataset:0577", nameKo = "체스트 프레스",
                sourceId = "exercises-dataset:0577", favorite = true)
            val canonical = old.copy(id = "exercises-dataset:0576", sourceId = "exercises-dataset:0576", favorite = false)
            dao.save(old)
            dao.save(canonical)
            val workout = Workout(title = "가슴", status = "FINISHED")
            val routine = Workout(title = "가슴 루틴", status = "ROUTINE")
            dao.save(workout)
            dao.save(routine)
            val item = WorkoutExercise(workoutId = workout.id, exerciseId = old.id, nameKo = "기록 당시 이름")
            val template = WorkoutExercise(workoutId = routine.id, exerciseId = old.id, nameKo = old.nameKo)
            dao.save(item)
            dao.save(template)
            val set = WorkoutSet(instanceId = item.id, weightMg = 25_000_000, reps = 12, done = true)
            dao.save(set)
            dao.save(Note(exerciseId = old.id, text = "메모"))
            dao.save(Goal(metric = "종목 중량", scope = old.id, target = 30.0,
                startDate = "2026-01-01", endDate = "2026-12-31"))
            val keys = listOf("csv:gymnote:exercise:external", "csv:fleek:exercise:normalized:name",
                "exercise-merge:parent:custom", "statsLastExercise")
            for (key in keys) dao.save(Setting(key, old.id))

            db.reconcileCatalogDuplicates()
            assertEquals(item.copy(exerciseId = canonical.id), dao.instance(item.id))
            assertEquals(template.copy(exerciseId = canonical.id), dao.instance(template.id))
            assertEquals(set, dao.set(set.id))
            assertEquals("메모", dao.exerciseNotes(canonical.id).first().single().text)
            assertEquals(canonical.id, dao.goals().first().single().scope)
            for (key in keys) assertEquals(canonical.id, dao.setting(key))
            assertTrue(dao.exercise(canonical.id)!!.favorite)
            assertNotNull(dao.exercise(old.id)?.deletedAt)
            dao.toggleFavorite(canonical.id, 1)
            db.reconcileCatalogDuplicates()
            assertFalse(dao.exercise(canonical.id)!!.favorite)
            assertEquals(listOf(set), dao.rows(item.id))
        } finally {
            db.close()
        }
    }
}
