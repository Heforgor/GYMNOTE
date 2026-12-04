package com.gymnote.app.metrics

import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class MuscleRecoveryTest {
    private val now = Instant.parse("2026-12-04T12:00:00Z")
    private val today = LocalDate.of(2026, 12, 4)

    @Test
    fun latestUseRespectsCompletedSetsAndMusclePreferences() {
        val earlier = ended("Earlier", "2026-12-02", "2026-12-02T10:00:00Z")
        val latest = ended("Latest", "2026-12-03", "2026-12-03T12:00:00Z")
        val future = ended("Future", "2026-12-05", "2026-12-05T00:00:00Z")
        val draft = ended("Draft", "2026-12-04", "2026-12-04T08:00:00Z").copy(status = "DRAFT")
        val warmup = ended("Warmup", "2026-12-04", "2026-12-04T09:00:00Z")
        val deleted = ended("Deleted", "2026-12-04", "2026-12-04T10:00:00Z").copy(deletedAt = 1L)
        val workouts = listOf(earlier, latest, future, draft, warmup, deleted)
        val exercises = workouts.map { workout ->
            WorkoutExercise(
                workoutId = workout.id, exerciseId = "bench", nameKo = "벤치 프레스",
                primaryMuscle = "가슴", secondaryMuscle = "삼두"
            )
        }
        val sets = exercises.map { movement ->
            WorkoutSet(instanceId = movement.id, reps = 10, done = true,
                type = if (movement.workoutId == warmup.id) "웜업" else "일반")
        }
        val completed = lifts(workouts, exercises, sets, warmup = false, drop = true)

        val main = latestMuscleUses(completed, includeSecondary = false, now, today).single()
        assertEquals("가슴", main.muscle)
        assertEquals(RecoveryTiming(1_440, 1_440), main.timing(now, referenceHours = 48))
        assertEquals(RecoveryTiming(2_880, 0), main.timing(now.plusSeconds(86_400), referenceHours = 48))
        assertEquals(setOf("가슴", "삼두"), latestMuscleUses(completed, includeSecondary = true, now, today).map { it.muscle }.toSet())
    }

    @Test
    fun dateOnlyRecordsDoNotInventAnElapsedTime() {
        val timed = ended("Timed", "2026-12-04", "2026-12-04T10:00:00Z")
        val dateOnly = Workout(title = "Date only", date = today.toString(), status = "FINISHED")
        val rows = listOf(timed, dateOnly).map { workout ->
            val movement = WorkoutExercise(workoutId = workout.id, exerciseId = "row", nameKo = "로우", primaryMuscle = "등")
            Lift(workout, movement, WorkoutSet(instanceId = movement.id, reps = 10, done = true))
        }
        val use = latestMuscleUses(rows, includeSecondary = false, now, today).single()

        assertEquals(today, use.date)
        assertNull(use.timing(now, referenceHours = 48))
        assertEquals(48, recoveryReferenceHours(null))
        assertEquals(48, recoveryReferenceHours("200"))
        assertEquals(24, recoveryReferenceHours("24"))
    }

    private fun ended(title: String, date: String, end: String): Workout =
        Workout(title = title, date = date, status = "FINISHED", endedAt = Instant.parse(end).toEpochMilli())
}
