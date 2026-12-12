package com.gymnote.app.metrics

import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class MuscleVolumeComparisonTest {
    @Test fun preparedRecordsRespectWorkoutEndSetTimeAndLocalDate() {
        val now = ZonedDateTime.parse("2026-12-15T00:00:00+09:00")
        val previousDay = now.minusSeconds(1)
        val workout = Workout(title = "Bench", date = previousDay.toLocalDate().toString(), status = "FINISHED",
            startedAt = previousDay.toInstant().toEpochMilli(), endedAt = now.toInstant().toEpochMilli())
        val movement = WorkoutExercise(workoutId = workout.id, exerciseId = "bench", nameKo = "벤치 프레스",
            primaryMuscle = "가슴", secondaryMuscle = "삼두")
        val row = Lift(workout, movement, WorkoutSet(instanceId = movement.id, weightMg = 60_000_000,
            reps = 10, done = true, completedAt = workout.endedAt))
        val nextDay = row.copy(workout = workout.copy(date = now.plusDays(1).toLocalDate().toString(),
            startedAt = null, endedAt = null), set = row.set.copy(completedAt = null))
        val prepared = prepareStatsRecords(listOf(row, nextDay), now.zone, includeSecondary = true)
        assertEquals(previousDay.toLocalDate(), prepared.first().date)
        assertEquals(previousDay.toInstant(), prepared.first().time)
        assertEquals(now.toInstant(), prepared.first().availableAt)
        assertEquals(listOf(StatsMuscle.Chest), prepared.first().primaryMuscles)
        assertTrue(StatsMuscle.Arms in prepared.first().muscles)
        assertTrue(statsRecords(listOf(row, nextDay), previousDay, includeSecondary = true).isEmpty())
        assertEquals(listOf(prepared.first()), statsRecords(listOf(row, nextDay), now, includeSecondary = true))
        assertEquals(prepared, statsRecords(listOf(row, nextDay), now.plusDays(1), includeSecondary = true))
        val utc = prepareStatsRecords(listOf(row), ZoneId.of("UTC"), includeSecondary = true).single()
        assertEquals(now.toInstant(), utc.time)
    }

    @Test fun graphTotalsAndDeltasMatchTheRequestedSixMuscleGroups() {
        val now = ZonedDateTime.parse("2026-12-15T12:00:00+09:00")
        val expected = listOf(
            Triple("등", 3200, 0), Triple("어깨", 1050, 150), Triple("이두", 360, 40),
            Triple("가슴", 4400, -400), Triple("대퇴사두", 3900, 300), Triple("복근", 0, 0),
        )
        fun session(daysAgo: Long, prior: Boolean): List<Lift> {
            val workout = Workout(title = "Fixture", date = now.minusDays(daysAgo).toLocalDate().toString(), status = "FINISHED")
            return expected.mapNotNull { (primary, current, delta) ->
                val kg = if (prior) current - delta else current
                if (kg == 0) return@mapNotNull null
                val movement = WorkoutExercise(workoutId = workout.id, exerciseId = primary, nameKo = primary,
                    primaryMuscle = primary, secondaryMuscle = "등,어깨,삼두,가슴,대퇴사두,복근")
                Lift(workout, movement, WorkoutSet(instanceId = movement.id, done = true,
                    weightMg = kg * 100_000L, reps = 10))
            }
        }
        val rows = session(1, prior = false) + session(7, prior = true)
        val expectedVolumes = expected.map { (_, current, delta) -> MuscleVolumeComparison(current.toDouble(), (current - delta).toDouble()) }
        val primaryInput = statsRecords(rows, now, includeSecondary = false, includeTimedHolds = true)
        val combinedInput = statsRecords(rows, now, includeSecondary = true)
        assertEquals(expectedVolumes, comparisonVolumes(primaryInput, now, monthly = false))
        assertEquals(expectedVolumes, comparisonVolumes(combinedInput, now, monthly = false))
        assertEquals(expected.map { it.third.toDouble() }, comparisonVolumes(primaryInput, now, monthly = false).map { it.change })
    }

    @Test fun volumeGraphInputFromTheSetCardPreservesTheDropPreference() {
        val now = ZonedDateTime.parse("2026-12-15T12:00:00+09:00")
        val workout = Workout(title = "Bench", date = now.toLocalDate().toString(), status = "FINISHED")
        val movement = WorkoutExercise(workoutId = workout.id, exerciseId = "bench", nameKo = "Bench", primaryMuscle = "가슴")
        val set = WorkoutSet(instanceId = movement.id, weightMg = 60_000_000, reps = 10, done = true)
        val rows = listOf(Lift(workout, movement, set), Lift(workout, movement, set.copy(type = "드랍")))
        val input = statsRecords(rows, now, includeSecondary = false, includeTimedHolds = true)
        for (monthly in listOf(false, true)) {
            assertEquals(600.0, comparisonVolumes(input, now, monthly, includeDrop = false)[StatsMuscle.Chest.ordinal].current, 0.0)
            assertEquals(1200.0, comparisonVolumes(input, now, monthly, includeDrop = true)[StatsMuscle.Chest.ordinal].current, 0.0)
        }
    }

    @Test fun weeklyAndMonthlyVolumeUseOnlyCompletedNonWarmupPrimaryMuscleWork() {
        val now = ZonedDateTime.parse("2026-12-15T12:00:00+09:00")
        fun bench(daysAgo: Long): List<Lift> {
            val workout = Workout(title = "Bench", date = now.minusDays(daysAgo).toLocalDate().toString(), status = "FINISHED")
            val bench = WorkoutExercise(workoutId = workout.id, exerciseId = "bench", nameKo = "벤치 프레스",
                primaryMuscle = "가슴", secondaryMuscle = "삼두,어깨")
            val working = WorkoutSet(instanceId = bench.id, weightMg = 60_000_000, reps = 10, done = true)
            return List(3) { Lift(workout, bench, working.copy(id = "${workout.id}-$it")) } +
                Lift(workout, bench, working.copy(type = "웜업")) + Lift(workout, bench, working.copy(done = false))
        }
        val rows = bench(1) + bench(7) + bench(35)
        val primary = statsRecords(rows, now, includeSecondary = false)
        val combined = statsRecords(rows, now, includeSecondary = true)
        assertTrue(StatsMuscle.Arms in combined.first().muscles)
        assertTrue(StatsMuscle.Shoulder in combined.first().muscles)
        for (monthly in listOf(false, true)) {
            val volumes = comparisonVolumes(combined, now, monthly)
            assertEquals(comparisonVolumes(primary, now, monthly), volumes)
            assertEquals(MuscleVolumeComparison(if (monthly) 3600.0 else 1800.0, 1800.0), volumes[StatsMuscle.Chest.ordinal])
            assertEquals(MuscleVolumeComparison(0.0, 0.0), volumes[StatsMuscle.Arms.ordinal])
            assertEquals(MuscleVolumeComparison(0.0, 0.0), volumes[StatsMuscle.Shoulder.ordinal])
        }
    }
}
