package com.gymnote.app

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @get:Rule
    val migrations = MigrationTestHelper(instrumentation, GymDatabase::class.java)

    @Test
    fun versionOneMigrationPreservesSettingAndSet() = runBlocking {
        val name = "gym-migration-${UUID.randomUUID()}.db"
        try {
            migrations.createDatabase(name, 1).use { old ->
                old.execSQL("INSERT INTO Setting VALUES ('theme', 'light')")
                old.execSQL("""
                    INSERT INTO Exercise(id,nameKo,nameEn,primaryMuscle,secondaryMuscle,equipment,category,aliases,custom,favorite,weightMode,createdAt,updatedAt)
                    VALUES ('exercise','스쿼트','Squat','허벅지','','바벨','','',0,0,'external',1,1)
                """.trimIndent())
                old.execSQL("""
                    INSERT INTO Workout(id,title,status,date,zoneId,revision,elapsedMs,memo,createdAt,updatedAt,resumeRest)
                    VALUES ('workout','하체','FINISHED','2026-12-03','Asia/Seoul',1,60000,'',1,1,0)
                """.trimIndent())
                old.execSQL("""
                    INSERT INTO WorkoutExercise(id,workoutId,exerciseId,nameKo,nameEn,primaryMuscle,secondaryMuscle,equipment,weightMode,position)
                    VALUES ('instance','workout','exercise','스쿼트','Squat','허벅지','','바벨','external',0)
                """.trimIndent())
                old.execSQL("""
                    INSERT INTO WorkoutSet(id,instanceId,position,weightMg,reps,done,type,grip,originalUnit)
                    VALUES ('set','instance',0,80000000,8,1,'일반','노멀','kg')
                """.trimIndent())
            }
            migrations.runMigrationsAndValidate(name, 2, true, GymDatabase.migration1To2).close()
            migrations.runMigrationsAndValidate(name, 3, true, GymDatabase.migration2To3).close()
            migrations.runMigrationsAndValidate(name, 4, true, GymDatabase.migration3To4).close()
            migrations.runMigrationsAndValidate(name, 5, true, GymDatabase.migration4To5).close()
            val db = Room.databaseBuilder(context, GymDatabase::class.java, name)
                .addMigrations(GymDatabase.migration1To2, GymDatabase.migration2To3,
                    GymDatabase.migration3To4, GymDatabase.migration4To5).build()
            try {
                assertEquals("light", db.dao().setting("theme"))
                assertEquals("2026-12-03", db.dao().workout("workout")?.date)
                assertNull(db.dao().workout("workout")?.timerMonotonicMs)
                assertNull(db.dao().workout("workout")?.estimatedKcal)
                assertEquals("스쿼트", db.dao().items("workout").single().nameKo)
                val set = db.dao().rows("instance").single()
                assertEquals(80_000_000L, set.weightMg)
                assertEquals(8, set.reps)
                assertTrue(set.done)
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun schemaKeepsSnapshotAndGuardsActiveSession() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        try {
            val dao = db.dao()
            val exercise = Exercise(nameKo = "스쿼트")
            val workout = Workout(title = "첫 운동")
            val instance = WorkoutExercise(workoutId = workout.id, exerciseId = exercise.id, nameKo = exercise.nameKo)
            val set = WorkoutSet(instanceId = instance.id, reps = 8)
            dao.save(Setting("theme", "dark"))
            dao.save(exercise)
            dao.save(workout)
            dao.save(instance)
            dao.save(set)
            dao.save(exercise.copy(nameKo = "바벨 스쿼트", deletedAt = 10))
            assertEquals("스쿼트", dao.items(workout.id).single().nameKo)
            assertNull(dao.set(set.id)?.weightMg)
            assertEquals("dark", dao.setting("theme"))
            val second = runCatching { dao.save(Workout(title = "중복 운동")) }.exceptionOrNull()
            assertTrue("Expected SQLite unique constraint, got ${second?.javaClass}", second is SQLiteConstraintException)
            assertEquals(workout.id, dao.active()?.id)
        } finally {
            db.close()
        }
    }
}
