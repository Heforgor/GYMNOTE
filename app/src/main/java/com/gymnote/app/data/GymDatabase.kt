package com.gymnote.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Exercise::class, Workout::class, WorkoutExercise::class, WorkoutSet::class,
        BodyRecord::class, Note::class, Gym::class, Setting::class, Goal::class, CalcResult::class],
    version = 3,
    exportSchema = true
)
abstract class GymDatabase : RoomDatabase() {
    abstract fun dao(): GymDao

    companion object {
        @Volatile private var instance: GymDatabase? = null

        val migration1To2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_Workout_gymId_status_deletedAt_date " +
                        "ON Workout (gymId, status, deletedAt, date)"
                )
            }
        }

        val migration2To3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Workout ADD COLUMN timerMonotonicMs INTEGER")
            }
        }

        fun open(context: Context): GymDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, GymDatabase::class.java, "gymnote.db")
                .addMigrations(migration1To2, migration2To3)
                .build().also { instance = it }
        }
    }
}
