package com.gymnote.app.history

import com.gymnote.app.data.Exercise
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.training.copySetForInsertion
import com.gymnote.app.training.displayedExertion
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class HistoryModelTest {
    @Test fun exertionDisplayUsesTheSelectedScaleWithoutChangingTheRecord() {
        val record = WorkoutSet(instanceId = "exercise", rpe = 9.0)
        val saved = requireNotNull(record.rpe)
        assertEquals(1.0, displayedExertion(saved, rir = true), 0.0)
        assertEquals(9.0, displayedExertion(saved, rir = false), 0.0)
        assertEquals(0.5, displayedExertion(9.5, rir = true), 0.0)
        assertEquals(9.0, requireNotNull(record.rpe), 0.0)
    }

    @Test fun swipeCopyKeepsInputsAndClearsExecutionState() {
        val source = WorkoutSet(instanceId = "exercise", position = 2, type = "드랍", grip = "와이드",
            weightMg = 80_000_000, reps = 8, rpe = 9.5, restSeconds = 60,
            done = true, completedAt = 100, startedAt = 10, completionIntervalMs = 90, actualRestMs = 70)
        val copied = copySetForInsertion(source, position = 3, preserveRpe = true)
        assertNotEquals(source.id, copied.id)
        assertEquals(source.copy(id = copied.id, position = 3, done = false, completedAt = null,
            startedAt = null, completionIntervalMs = null, actualRestMs = null), copied)
        assertNull(copySetForInsertion(source, position = 3).rpe)
    }

    @Test
    fun appendedSetCopiesCurrentInputsAndStartsIncomplete() {
        val previous = SetInput(WorkoutSet(instanceId = "exercise", weightMg = 75_000_000, reps = 10,
            done = true, completedAt = 100, rpe = 8.0), "80", "15", "kg")
        val appended = newSet("exercise", "kg", previous, position = 3)
        assertEquals(80_000_000L, appended.materialize(3).weightMg)
        assertEquals(15, appended.materialize(3).reps)
        assertFalse(appended.row.done)
        assertNull(appended.row.completedAt)
        assertNull(appended.row.rpe)
        assertNotEquals(previous.row.id, appended.row.id)
        assertEquals(3, appended.row.position)
        assertTrue(previous.row.done)
        assertEquals("", newSet("exercise", "kg").weight)
    }

    @Test
    fun recentInputsCopyOnlyWeightAndRepsAndBulkCompletionUsesExerciseRules() {
        val source = WorkoutSet(instanceId = "old", weightMg = 60_000_001, reps = 8,
            done = true, startedAt = 10, completedAt = 20, rpe = 8.0)
        val strength = Exercise(id = "strength", nameKo = "근력")
        val bodyweight = Exercise(id = "body", nameKo = "맨몸", weightMode = "bodyweight")
        val plank = Exercise(id = "gymnote-plank", nameKo = "플랭크")
        val blank = source.copy(weightMg = null, reps = 5)
        val draft = editDraft(null, "lb", "2025-02-01")
            .add(strength, recentSets = listOf(source, blank))
            .add(bodyweight, recentSets = listOf(blank))
            .add(plank, recentSets = listOf(blank))
        val copied = draft.exercises.first().sets.first()
        assertNotEquals(source.id, copied.row.id)
        assertEquals(60_000_001L, copied.materialize(0).weightMg)
        assertEquals("8", copied.reps)
        assertNull(copied.row.completedAt)
        assertNull(copied.row.startedAt)
        assertNull(copied.row.rpe)
        assertTrue(draft.exercises.flatMap { it.sets }.none { it.row.done })

        val confirmed = draft.withValidSetsCompleted()
        assertEquals(listOf(true, false, true, false), confirmed.exercises.flatMap { it.sets }.map { it.row.done })
        assertTrue(draft.exercises.flatMap { it.sets }.none { it.row.done })
    }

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
