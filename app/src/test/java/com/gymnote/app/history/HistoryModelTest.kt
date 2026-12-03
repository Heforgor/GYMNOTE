package com.gymnote.app.history

import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class HistoryModelTest {
    @Test
    fun monthStartsAccordingToWeekPreference() {
        val month = YearMonth.of(2026, 12)
        assertEquals(LocalDate.of(2026, 12, 1), monthGrid(month, false)[1])
        assertEquals(LocalDate.of(2026, 12, 1), monthGrid(month, true)[2])
        assertEquals(35, monthGrid(month, false).size)
    }

    @Test
    fun fullPeriodSearchUsesExerciseSnapshotAndExcludesTrash() {
        val record = Workout(id = "completed", title = "가슴", status = "FINISHED", date = "2026-01-10")
        val trashed = record.copy(id = "trash", deletedAt = 1)
        val item = WorkoutExercise(workoutId = record.id, exerciseId = "x", nameKo = "벤치 프레스", nameEn = "Bench Press")
        assertEquals(listOf(record), visibleHistory(listOf(record, trashed), listOf(item), "2026-12", null, "bench"))
        assertTrue(visibleHistory(listOf(record), listOf(item), "2026-12", null, null).isEmpty())
        assertFalse(inTrash(0, 30 * dayMs))
        assertTrue(inTrash(1, 30 * dayMs))
    }
}
