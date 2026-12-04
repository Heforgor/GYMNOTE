package com.gymnote.app

import android.os.SystemClock
import android.util.Log
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.metrics.lifts
import com.gymnote.app.transfer.BackupStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class LongHistoryTest {
    @Test
    fun aYearOfWorkoutsRemainsAvailableToStatsAndBackup() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        val file = File.createTempFile("gym-long-history-", ".zip", context.cacheDir)
        try {
            val sessionCount = 365
            val setsPerSession = 15
            val dao = db.dao()
            val exercise = Exercise(nameKo = "회귀 테스트 운동")
            val today = LocalDate.now()
            db.withTransaction {
                dao.save(exercise)
                repeat(sessionCount) { day ->
                    val workout = Workout(status = "FINISHED", title = "테스트 운동", date = today.minusDays(day.toLong()).toString())
                    dao.save(workout)
                    val movement = WorkoutExercise(workoutId = workout.id, exerciseId = exercise.id, nameKo = exercise.nameKo)
                    dao.save(movement)
                    repeat(setsPerSession) { set ->
                        dao.save(WorkoutSet(instanceId = movement.id, position = set, weightMg = 40_000_000L, reps = 10, done = true))
                    }
                }
            }
            val readingAt = SystemClock.elapsedRealtime()
            val stats = lifts(dao.workouts().first(), dao.instances().first(), dao.sets().first(), warmup = false, drop = true)
            val statsMs = SystemClock.elapsedRealtime() - readingAt
            assertEquals(sessionCount * setsPerSession, stats.size)
            assertEquals(stats.size * 400.0, stats.sumOf { it.volume }, 0.0)
            val backupAt = SystemClock.elapsedRealtime()
            val store = BackupStore(context, db)
            store.create(file)
            val snapshot = store.inspect(file)
            try {
                assertEquals(sessionCount, snapshot.manifest.getJSONObject("counts").getInt("Workout"))
                assertEquals(stats.size, snapshot.manifest.getJSONObject("counts").getInt("WorkoutSet"))
                Log.i("GymnotePerf", "sessions=$sessionCount sets=${stats.size} query_ms=$statsMs archive_and_verify_ms=${SystemClock.elapsedRealtime() - backupAt}")
            } finally { snapshot.close() }
        } finally {
            file.delete()
            db.close()
        }
    }
}
