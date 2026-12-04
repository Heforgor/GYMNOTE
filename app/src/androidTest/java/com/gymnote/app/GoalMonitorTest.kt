package com.gymnote.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.Goal
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Workout
import com.gymnote.app.metrics.GoalMonitor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class GoalMonitorTest {
    @Test
    fun recordsAchievementsExactlyOnceWithNoGoalsScreenOpen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        try {
            val dao = db.dao()
            val monitor = GoalMonitor(db, today = { LocalDate.of(2026, 12, 4) }, now = { 7_000L })
            val goal = Goal(metric = "주간 운동 횟수", target = 1.0, startDate = "2026-12-01", endDate = "2026-12-07")
            dao.save(goal)
            assertTrue(monitor.recordAchievements().isEmpty())
            dao.save(Workout(title = "운동 완료", status = "FINISHED", date = "2026-12-03"))
            assertEquals(listOf(goal.id), monitor.recordAchievements().map { it.id })
            assertEquals(7_000L, dao.goals().first().single().achievedAt)
            assertTrue(monitor.recordAchievements().isEmpty())
        } finally {
            db.close()
        }
    }
}
