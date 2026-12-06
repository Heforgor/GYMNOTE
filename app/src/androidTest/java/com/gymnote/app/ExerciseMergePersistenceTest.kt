package com.gymnote.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.Goal
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Note
import com.gymnote.app.data.Setting
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.training.ExerciseMerges
import com.gymnote.app.training.mergedExerciseMediaKeys
import com.gymnote.app.transfer.BackupStore
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExerciseMergePersistenceTest {
    @Test
    fun splitRestoresOnlyOwnedRecordsIncludingThoseInAChain() = runBlocking {
        withDatabase { db ->
            val dao = db.dao()
            val source = Exercise(nameKo = "원본", primaryMuscle = "등", favorite = true, custom = true)
            val middle = Exercise(nameKo = "중간", custom = true)
            val target = Exercise(nameKo = "대상")
            for (exercise in listOf(source, middle, target)) dao.save(exercise)

            val workout = Workout(title = "과거", status = "FINISHED", date = "2026-02-01")
            val routine = Workout(title = "루틴", status = "ROUTINE")
            dao.save(workout)
            dao.save(routine)
            val original = WorkoutExercise(workoutId = workout.id, exerciseId = source.id, nameKo = "당시 이름",
                primaryMuscle = "광배근", weightMode = "bodyweight")
            val planned = original.copy(id = "planned", workoutId = routine.id)
            val middleItem = original.copy(id = "middle", exerciseId = middle.id, position = 1)
            for (item in listOf(original, planned, middleItem)) dao.save(item)
            val set = WorkoutSet(instanceId = original.id, weightMg = 50_000_000L, reps = 10, done = true, type = "드롭")
            val repeated = set.copy(id = "repeated", position = 1)
            dao.save(set)
            dao.save(repeated)
            val note = Note(exerciseId = source.id, text = "기존 메모", pinned = true)
            val goal = Goal(metric = "종목 중량", scope = source.id, target = 50.0,
                startDate = "2026-01-01", endDate = "2026-12-31")
            dao.save(note)
            dao.save(goal)
            val mappingKey = "csv:fleek:exercise:test"
            dao.save(Setting(mappingKey, source.id))

            val merge = ExerciseMerges(db)
            assertTrue(runCatching { merge.merge(source.id, source.id) }.isFailure)
            assertEquals(1, merge.merge(source.id, middle.id))
            assertEquals(1, merge.merge(middle.id, target.id))
            assertEquals(target.id, dao.instance(original.id)?.exerciseId)
            assertEquals(target.id, dao.setting(mappingKey))
            assertEquals(0, dao.restoreExercise(source.id, dao.exercise(source.id)!!.deletedAt!!, 1))
            assertTrue(runCatching { merge.merge(source.id, target.id) }.isFailure)
            assertTrue(dao.exercise(target.id)!!.favorite)

            val newItem = original.copy(id = "target-new", exerciseId = target.id, position = 2)
            dao.save(newItem)
            merge.split(source.id, target.id)
            assertEquals(original, dao.instance(original.id))
            assertEquals(planned, dao.instance(planned.id))
            assertEquals(listOf(set, repeated), dao.rows(original.id))
            assertEquals(source.id, dao.setting(mappingKey))
            assertEquals(note, dao.exerciseNotes(source.id).first().single())
            assertEquals(goal, dao.goals().first().single())
            assertNull(dao.exercise(source.id)?.deletedAt)
            assertTrue(dao.exercise(source.id)!!.favorite)
            assertEquals(target.id, dao.instance(middleItem.id)?.exerciseId)
            assertTrue(runCatching { merge.split(source.id, target.id) }.isFailure)
            merge.split(middle.id, target.id)
            assertEquals(middleItem, dao.instance(middleItem.id))
            assertEquals(newItem, dao.instance(newItem.id))
            assertEquals(workout, dao.workout(workout.id))
            assertTrue(dao.mergeSettingsSnapshot().isEmpty())
        }
    }

    @Test
    fun ordinaryBackupCarriesMergeOwnershipAndMediaAttachment() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = Exercise(nameKo = "커스텀", custom = true)
        val target = Exercise(nameKo = "기존")
        val archive = File.createTempFile("gym-merge-backup-", ".zip", context.cacheDir)
        val attachment = File(File(context.filesDir, "attachments").apply { mkdirs() },
            "merge-media-${UUID.randomUUID()}.gif")
        try {
            // BackupStore treats attachments as immutable bytes. Media decoding is exercised by the existing store.
            attachment.writeBytes(byteArrayOf(1, 2, 3))
            val workout = Workout(title = "기록", status = "FINISHED")
            val item = WorkoutExercise(workoutId = workout.id, exerciseId = source.id, nameKo = source.nameKo)
            val media = Setting(mergedExerciseMediaKeys(source.id).last(), attachment.name)
            withDatabase { db ->
                db.dao().save(source)
                db.dao().save(target)
                db.dao().save(workout)
                db.dao().save(item)
                ExerciseMerges(db).merge(source.id, target.id, listOf(media))
                BackupStore(context, db).create(archive)
            }
            assertTrue(attachment.delete())
            withDatabase { db ->
                val store = BackupStore(context, db)
                val snapshot = store.inspect(archive)
                try {
                    store.restore(snapshot, merge = false).delete()
                } finally {
                    snapshot.close()
                }
                assertEquals(media.value, db.dao().setting(media.key))
                assertArrayEquals(byteArrayOf(1, 2, 3), attachment.readBytes())
                ExerciseMerges(db).split(source.id, target.id)
                assertEquals(item, db.dao().instance(item.id))
                assertNull(db.dao().setting(media.key))
            }
        } finally {
            attachment.delete()
            archive.delete()
        }
    }
    private suspend fun withDatabase(block: suspend (GymDatabase) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        try {
            block(db)
        } finally {
            db.close()
        }
    }
}
