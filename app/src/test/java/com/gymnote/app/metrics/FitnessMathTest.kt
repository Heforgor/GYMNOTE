package com.gymnote.app.metrics

import com.gymnote.app.data.Exercise
import com.gymnote.app.history.editDraft
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class FitnessMathTest {
    @Test fun muscleSetsCountOnlyPrimaryMusclesOncePerGroup() {
        val now = ZonedDateTime.parse("2026-12-08T12:00:00+09:00")
        val current = com.gymnote.app.data.Workout(title = "운동", status = "FINISHED", date = "2026-12-08")
        val earlier = current.copy(id = "earlier", date = "2026-12-03")
        val item = com.gymnote.app.data.WorkoutExercise(workoutId = current.id, exerciseId = "press", nameKo = "운동",
            primaryMuscle = "가슴, 가슴 상부, 등", secondaryMuscle = "가슴, 삼두, 이두")
        val oldItem = item.copy(id = "old-item", workoutId = earlier.id)
        val set = com.gymnote.app.data.WorkoutSet(instanceId = item.id, weightMg = 50_000_000, reps = 10, done = true)
        val rows = lifts(listOf(current, earlier), listOf(item, oldItem), listOf(
            set, set, set.copy(id = "warm-up", type = "웜업"), set.copy(id = "incomplete", done = false),
            set.copy(id = "invalid", reps = null), set.copy(id = "previous-week", instanceId = oldItem.id),
        ), warmup = false, drop = true)
        val records = statsRecords(rows, now, includeSecondary = false)
        val weekly = muscleSetTotals(records, now, monthly = false)
        assertEquals(1, weekly.completed)
        assertEquals(1.0, weekly.byPart[StatsMuscle.Chest.ordinal], 0.0)
        assertEquals(0.0, weekly.byPart[StatsMuscle.Arms.ordinal], 0.0)
        assertEquals(1.0, weekly.byPart[StatsMuscle.Back.ordinal], 0.0)
        assertEquals(0.0, weekly.byPart[StatsMuscle.Legs.ordinal], 0.0)
        val monthly = muscleSetTotals(records, now, monthly = true)
        assertEquals(2, monthly.completed)
        assertEquals(0.0, monthly.byPart[StatsMuscle.Arms.ordinal], 0.0)
        assertEquals(2.0, monthly.byPart[StatsMuscle.Chest.ordinal], 0.0)
    }

    @Test fun weeklyGrowthCarriesVolumeAcrossRestDaysAndStopsAtToday() {
        val now = ZonedDateTime.parse("2026-12-08T12:00:00+09:00")
        fun record(daysAgo: Long, volume: Long): StatsRecord {
            val day = now.toLocalDate().minusDays(daysAgo)
            val workout = com.gymnote.app.data.Workout(title = "운동", date = day.toString())
            val item = com.gymnote.app.data.WorkoutExercise(workoutId = workout.id, exerciseId = "test", nameKo = "운동")
            val set = com.gymnote.app.data.WorkoutSet(instanceId = item.id, weightMg = volume * 1_000_000, reps = 1)
            return StatsRecord(Lift(workout, item, set), day, null, setOf(StatsMuscle.Back))
        }

        val growth = weeklyGrowth(listOf(record(2, 2180), record(9, 1500), record(4, 500)), now, StatsMetric.Volume, null)
        assertEquals(listOf(2180.0, 2180.0, 2180.0), growth.current)
        assertNull(growth.current.getOrNull(3))
        assertEquals(listOf(1500.0, 1500.0, 1500.0, 1500.0, 1500.0, 2000.0, 2000.0), growth.previous)
    }

    @Test fun weeklyMuscleComparisonUsesTheEntirePreviousWeek() {
        val now = ZonedDateTime.parse("2026-12-07T12:00:00+09:00")
        fun record(part: StatsMuscle, daysAgo: Long, kg: Long, hour: Int = 9): StatsRecord {
            val session = now.minusDays(daysAgo).withHour(hour)
            val date = session.toLocalDate()
            val workout = com.gymnote.app.data.Workout(title = "운동", date = date.toString())
            val primary = when (part) {
                StatsMuscle.Back -> "등"
                StatsMuscle.Chest -> "가슴"
                StatsMuscle.Legs -> "대퇴사두"
                else -> error("Unexpected test muscle")
            }
            val item = com.gymnote.app.data.WorkoutExercise(
                workoutId = workout.id, exerciseId = "test", nameKo = "운동", primaryMuscle = primary,
            )
            val set = com.gymnote.app.data.WorkoutSet(instanceId = item.id, weightMg = kg * 1_000_000, reps = 1, done = true)
            return StatsRecord(Lift(workout, item, set), date, session.toInstant(), setOf(part))
        }
        val volumes = comparisonVolumes(listOf(
            record(StatsMuscle.Back, 7, 80), record(StatsMuscle.Back, 0, 50),
            record(StatsMuscle.Chest, 7, 40), record(StatsMuscle.Chest, 7, 90, hour = 15),
            record(StatsMuscle.Legs, 7, 30), record(StatsMuscle.Legs, 0, 60),
        ), now, monthly = false)
        assertEquals(MuscleVolumeComparison(50.0, 80.0), volumes[StatsMuscle.Back.ordinal])
        assertEquals(MuscleVolumeComparison(0.0, 130.0), volumes[StatsMuscle.Chest.ordinal])
        assertEquals(MuscleVolumeComparison(60.0, 30.0), volumes[StatsMuscle.Legs.ordinal])
        assertEquals(listOf(80.0, 130.0, 60.0), listOf(StatsMuscle.Back, StatsMuscle.Chest, StatsMuscle.Legs)
            .map { volumes[it.ordinal].weeklyBarTop })
    }

    @Test fun backdatedManualRecordCountsByWorkoutDateAndOnlyCompletedSets() {
        val now = ZonedDateTime.parse("2026-12-07T12:00:00+09:00")
        val exercise = Exercise(nameKo = "벤치 프레스", primaryMuscle = "가슴")
        val draft = editDraft(null, "kg", "2026-12-05", now).add(exercise)
        val item = draft.exercises.single()
        val input = item.sets.single().copy(weight = "80", reps = "15")
        val unfinished = input.copy(row = input.row.copy(id = "unfinished"), weight = "99")
        val saved = draft.copy(exercises = listOf(item.copy(sets = listOf(
            input.copy(row = input.row.copy(done = true)), unfinished,
        )))).result(now.toInstant().toEpochMilli())
        fun volume(workout: com.gymnote.app.data.Workout, weight: Long): MuscleVolumeComparison {
            val logged = saved.exercises.single()
            val sets = logged.sets.map { if (it.done) it.copy(weightMg = weight) else it }
            val rows = lifts(listOf(workout), listOf(logged.item), sets, warmup = false, drop = true)
            return comparisonVolumes(statsRecords(rows, now, includeSecondary = false), now, monthly = false)[StatsMuscle.Chest.ordinal]
        }
        assertEquals(MuscleVolumeComparison(0.0, 1200.0), volume(saved.row, 80_000_000))
        assertEquals(-900.0, volume(saved.row, 60_000_000).change, 0.0)
        assertEquals(MuscleVolumeComparison(0.0, 0.0), volume(saved.row.copy(deletedAt = saved.row.updatedAt), 80_000_000))
    }

    @Test fun calculatedResultsRoundHalfUpAndTrimTrailingZeros() {
        val grouped = resultNumberFormat(java.util.Locale.US)
        for ((number, expected) in listOf(44.80 to "44.8", 52.333 to "52.33", 60.0 to "60", 1.005 to "1.01")) {
            assertEquals(expected, number.fmt())
            assertEquals(expected, grouped.formatResult(number))
        }
    }

    @Test fun standardOneRmAndUnitRoundTrip() {
        assertEquals(101.333333, FitnessMath.oneRm(80.0, 8) ?: 0.0, 0.000001)
        assertEquals(80.0, FitnessMath.oneRm(80.0, 1, "Brzycki") ?: 0.0, 0.0)
        assertNull(FitnessMath.oneRm(80.0, 37, "Brzycki"))
        assertEquals(80.0, FitnessMath.kg(FitnessMath.display(80.0, "lb"), "lb"), 0.000001)
    }

    @Test fun countsForBothSidesLimitPlateSelection() {
        val inventory = mapOf(20_000 to 2, 10_000 to 2, 2_500 to 2, 5_000 to 1)
        val result = requireNotNull(FitnessMath.plates(85_000, 20_000, inventory))
        assertEquals(85_000, result.total)
        assertEquals(mapOf(20_000 to 1, 10_000 to 1, 2_500 to 1), result.eachSide)
        assertEquals(80_000, FitnessMath.plates(81_000, 20_000, inventory)?.total)
        assertNull(FitnessMath.plates(15_000, 20_000, inventory))
    }

    @Test fun bodyAndMacroCalculationsUseDocumentedFormulas() {
        assertEquals(64.0, FitnessMath.leanMass(80.0, 20.0) ?: 0.0, 0.0)
        assertEquals(1752.4, FitnessMath.katch(80.0, 20.0) ?: 0.0, 0.001)
        assertEquals(378.0, FitnessMath.macros(2800.0, 160.0, 72.0)?.carbs ?: 0.0, 0.0)
        assertNull(FitnessMath.macros(1000.0, 160.0, 72.0))
    }
}
