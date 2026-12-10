package com.gymnote.app.metrics

import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class BigThreeTest {
    private val today = LocalDate.parse("2026-12-08")
    private val ids = BigThreeSlot.entries.map { it.defaultId }

    @Test fun defaultsAreTheExactCatalogLiftsAndReplacementsStayExplicit() {
        assertEquals(listOf("exercises-dataset:0025", "exercises-dataset:0043", "exercises-dataset:0032"), ids)
        val rows = listOf(lift(ids[0], "2026-10-01", 60), lift(ids[1], "2026-10-02", 90),
            lift(ids[2], "2026-10-03", 120), lift("smith", "2026-10-03", 200))
        assertEquals(270.0, calculate(rows).totalKg)
        assertEquals(410.0, calculate(rows, listOf("smith", ids[1], ids[2])).totalKg)
        assertNull(calculate(rows, listOf(ids[0], ids[0], ids[2])).totalKg)
    }

    @Test fun completeTotalsUseIndependentCumulativeBestRecordsAndCarryAcrossRanges() {
        val totals = calculate(listOf(
            lift(ids[0], "2026-10-01", 80), lift(ids[1], "2026-10-02", 100),
            lift(ids[2], "2026-10-03", 140), lift(ids[0], "2026-11-17", 85),
            lift(ids[2], "2026-11-17", 145), lift(ids[1], "2026-11-18", 95),
        ))
        assertEquals(listOf(85.0, 100.0, 145.0), totals.bestKg)
        assertEquals(listOf("2026-10-03" to 320.0, "2026-11-17" to 330.0), totals.historyKg.map { it.first.toString() to it.second })
        assertEquals(listOf("2026-11-08" to 320.0, "2026-11-17" to 330.0, "2026-12-08" to 330.0),
            totals.historySince(today.minusMonths(1), today).map { it.first.toString() to it.second })
        assertEquals(listOf("2026-12-01" to 330.0, "2026-12-08" to 330.0),
            totals.historySince(today.withDayOfMonth(1), today).map { it.first.toString() to it.second })
    }

    @Test fun missingInvalidWarmupIncompleteAndDeletedRowsDoNotCreateTotals() {
        val bench = lift(ids[0], "2026-10-01", 80)
        val squat = lift(ids[1], "2026-10-02", 100)
        val deadlift = lift(ids[2], "2026-10-03", 140)
        val rows = listOf(bench, squat,
            deadlift.copy(set = deadlift.set.copy(done = false)),
            deadlift.copy(set = deadlift.set.copy(type = "웜업")),
            deadlift.copy(set = deadlift.set.copy(reps = 0)),
            deadlift.copy(movement = deadlift.movement.copy(weightMode = "assisted")),
            deadlift.copy(workout = deadlift.workout.copy(deletedAt = 1)),
            deadlift.copy(workout = deadlift.workout.copy(date = "2026-12-09")))
        val missing = calculate(rows)
        assertEquals(listOf(80.0, 100.0, null), missing.bestKg)
        assertNull(missing.totalKg)
        assertTrue(missing.historyKg.isEmpty())
        assertEquals(320.0, calculate(rows + deadlift).totalKg)
        assertEquals(315.0, calculate(rows + deadlift.copy(set = deadlift.set.copy(weightMg = 135_000_000L))).totalKg)
    }

    @Test fun estimatesUseTheExistingFormulaAndActualSingles() {
        val rows = listOf(lift(ids[0], "2026-10-01", 60, 10), lift(ids[0], "2026-10-02", 70),
            lift(ids[1], "2026-10-03", 80, 5), lift(ids[2], "2026-10-04", 100))
        assertEquals(250.0, calculate(rows).totalKg)
        val epley = bigThreeTotals(rows, ids, today, BigThreeMetric.EstimatedOneRm, "Epley")
        val brzycki = bigThreeTotals(rows, ids, today, BigThreeMetric.EstimatedOneRm, "Brzycki")
        assertEquals(80.0, epley.bestKg[0]!!, .00001)
        assertEquals(100.0, epley.bestKg[2]!!, .00001)
        assertEquals(80.0 + 80 * (1 + 5.0 / 30) + 100, epley.totalKg!!, .00001)
        assertEquals(80.0 + 36.0 * 80 / (37 - 5) + 100, brzycki.totalKg!!, .00001)
    }

    private fun calculate(rows: List<Lift>, selection: List<String> = ids) =
        bigThreeTotals(rows, selection, today, BigThreeMetric.Maximum, "Epley")

    private fun lift(id: String, date: String, kg: Int, reps: Int = 1): Lift {
        val workout = Workout(title = "Test", status = "FINISHED", date = date)
        val movement = WorkoutExercise(workoutId = workout.id, exerciseId = id, nameKo = id)
        return Lift(workout, movement, WorkoutSet(instanceId = movement.id, done = true, weightMg = kg * 1_000_000L, reps = reps))
    }
}
