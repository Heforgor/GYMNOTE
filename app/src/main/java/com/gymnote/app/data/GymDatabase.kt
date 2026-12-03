package com.gymnote.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [Exercise::class, Workout::class, WorkoutExercise::class, WorkoutSet::class,
        BodyRecord::class, Note::class, Gym::class, Setting::class, Goal::class, CalcResult::class],
    version = 1,
    exportSchema = true
)
abstract class GymDatabase : RoomDatabase() {
    abstract fun dao(): GymDao

    companion object {
        @Volatile private var instance: GymDatabase? = null

        fun open(context: Context): GymDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, GymDatabase::class.java, "gymnote.db")
                .build().also { instance = it }
        }
    }
}
