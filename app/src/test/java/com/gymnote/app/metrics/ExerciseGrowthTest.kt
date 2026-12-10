package com.gymnote.app.metrics

import com.gymnote.app.data.Exercise
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ExerciseGrowthTest {
    private val today = LocalDate.parse("2026-12-10")

    @Test fun periodPreferenceRestoresSupportedWeeksAndFallsBackToFour() {
        assertEquals(4, growthWeeksPreference(null))
        assertEquals(4, growthWeeksPreference("invalid"))
        assertEquals(4, growthWeeksPreference("16"))
        GrowthRules.weeks.forEach { weeks -> assertEquals(weeks, growthWeeksPreference(weeks.toString())) }
    }

    @Test fun repeatedLoadOrSameLoadRepsImproveWithoutRpe() {
        val added = analyze(listOf(record(0, 60, 8), record(5, 60, 8), record(12, 65, 8), record(20, 65, 8)))
        assertEquals(GrowthStatus.Growing, added.status)
        assertEquals(1, added.trends[GrowthMetric.Load])
        assertEquals(1, added.trends[GrowthMetric.Estimate])
        val repeats = analyze(listOf(record(0, 60, 8), record(5, 60, 8), record(12, 60, 10), record(20, 60, 10)))
        assertEquals(GrowthStatus.Growing, repeats.status)
        assertEquals(1, repeats.trends[GrowthMetric.Reps])
        assertEquals(listOf(8.0, 8.0, 10.0, 10.0), repeats.values(GrowthMetric.Reps).map { it.second })
    }

    @Test fun oneBestOrOnePoorSessionIsNotASustainedTrend() {
        val base = listOf(record(0), record(5), record(12))
        assertEquals(GrowthStatus.Stable, analyze(base + record(20, 80)).status)
        assertEquals(GrowthStatus.Stable, analyze(base + record(20, 40)).status)
        assertEquals(GrowthStatus.Declining,
            analyze(listOf(record(0), record(5), record(12, 50), record(20, 50))).status)
    }

    @Test fun plateauRequiresSixComparableSessionsAcrossFourWeeksAndLowVariation() {
        val six = listOf(0, 5, 10, 16, 22, 28).map { record(it) }
        assertEquals(GrowthStatus.Plateau, analyze(six).status)
        assertEquals(GrowthStatus.Stable, analyze(six.dropLast(1)).status)
        assertEquals(GrowthStatus.Stable, analyze(six.dropLast(1) + record(27)).status)
        assertEquals(GrowthStatus.Stable, analyze(six.mapIndexed { i, row -> if (i == 2) record(10, 75) else row }).status)
        assertEquals(GrowthStatus.Insufficient, analyze(six.take(3)).status)
    }

    @Test fun setCountAndSavedTargetsBreakComparabilityAndVolumeCannotCauseGrowth() {
        val base = listOf(record(0), record(5), record(12), record(20))
        val moreSets = record(24, count = 4)
        val extra = analyze(base + moreSets)
        assertEquals(GrowthStatus.Insufficient, extra.status)
        assertTrue(extra.conditionsChanged)
        assertEquals(1, extra.comparable.size)
        assertEquals(60.0 * 8 * 4, extra.latest.volume!!, .0001)
        val snapshots = base.associate { row ->
            val range = if (row === base.last()) "9,12" else "8,12"
            "overloadPlan:${row.item.id}" to "1|bench|true|$range|2500000||3||false"
        }
        val changed = analyze(base, snapshots = snapshots)
        assertEquals(GrowthStatus.Insufficient, changed.status)
        assertEquals(1, changed.comparable.size)
    }

    @Test fun sameDaySetsAndSpecialRowsDoNotInflateFrequency() {
        val base = listOf(record(0), record(5), record(12), record(20))
        val last = base.last()
        val secondInstance = last.item.copy(id = "second", position = 1)
        val report = reports(base, extraItems = listOf(secondInstance),
            extraSets = listOf(last.sets.first().copy(id = "second-s", instanceId = secondInstance.id),
                last.sets.first().copy(id = "warm", type = "웜업", weightMg = 900_000_000),
                last.sets.first().copy(id = "drop", type = "드랍", weightMg = 900_000_000))).single()
        assertEquals(4, report.sessionCount)
        assertEquals(4, report.latest.sets.size)
        assertEquals(60.0, report.latest.load, .00001)
        val incomplete = analyze(base.dropLast(1) + last.copy(sets = last.sets.mapIndexed { i, set ->
            if (i == 0) set.copy(done = false) else set
        }))
        assertEquals(GrowthStatus.Insufficient, incomplete.status)
        assertTrue(incomplete.comparable.isEmpty())
    }

    @Test fun weightModesAndLocationScopeStaySeparate() {
        val base = listOf(record(0), record(5), record(12), record(20, gym = "B"))
        assertEquals(1, analyze(base).sessionCount)
        assertEquals(4, reports(base, byGym = false).single().sessionCount)
        assertEquals(3, reports(base, place = "A").single().sessionCount)
        val assist = analyze(listOf(record(0, 30, mode = "assisted"), record(5, 30, mode = "assisted"),
            record(12, 25, mode = "assisted"), record(20, 25, mode = "assisted")))
        assertEquals(GrowthStatus.Growing, assist.status)
        assertNull(assist.latest.estimate)
        val bodyweight = analyze(listOf(record(0, 0, mode = "bodyweight"), record(5, 0, mode = "bodyweight"),
            record(12, 0, 10, mode = "bodyweight"), record(20, 0, 10, mode = "bodyweight")))
        assertEquals(GrowthStatus.Growing, bodyweight.status)
        assertNull(bodyweight.latest.volume)
        assertEquals(1, analyze(base.dropLast(1) + record(22, 0, mode = "bodyweight")).sessionCount)
    }

    @Test fun estimateRespectsTheStoredFormulaAndDiscardsHighRepOrLoggedEasySets() {
        val singles = analyze(listOf(record(0, 50, 1), record(5, 50, 1), record(12, 55, 1), record(20, 55, 1)))
        assertEquals(55.0, singles.latest.estimate!!, .00001)
        val ten = reports(listOf(record(0, 60, 10)), formula = "Brzycki").single()
        assertEquals(FitnessMath.oneRm(60.0, 10, "Brzycki"), ten.latest.estimate)
        assertNull(analyze(listOf(record(0, 60, 11))).latest.estimate)
        assertNull(analyze(listOf(record(0, 60, 8, rpe = 6.0))).latest.estimate)
    }

    @Test fun lowerEffortIsSupportingEvidenceAndConflictingPerformanceDefersClassification() {
        val lowerEffort = analyze(listOf(record(0, rpe = 9.0), record(5, rpe = 9.0), record(12, rpe = 8.0), record(20, rpe = 8.0)))
        assertEquals(1, lowerEffort.trends[GrowthMetric.Effort])
        assertEquals(GrowthStatus.Stable, lowerEffort.status)
        val intermittent = analyze(listOf(record(0, rpe = 9.0), record(5), record(12, rpe = 8.0), record(20)))
        assertEquals(listOf(9.0, 8.0), intermittent.values(GrowthMetric.Effort).map { it.second })
        assertFalse(GrowthMetric.Effort in intermittent.trends)
        fun mixed(day: Int, heavy: Int, repsAt60: Int): Entry = record(day, heavy).let { row ->
            row.copy(sets = row.sets.mapIndexed { i, set ->
                if (i == 0) set.copy(weightMg = 60_000_000, reps = repsAt60) else set
            })
        }
        val conflict = analyze(listOf(mixed(0, 70, 12), mixed(5, 70, 12), mixed(12, 75, 9), mixed(20, 75, 9)))
        assertEquals(1, conflict.trends[GrowthMetric.Load])
        assertEquals(-1, conflict.trends[GrowthMetric.Reps])
        assertEquals(GrowthStatus.Insufficient, conflict.status)
    }

    @Test fun editsDeletesAndImportedRowsRecomputeAndExcludedExercisesStayHidden() {
        val base = listOf(record(0), record(5), record(12), record(20))
        assertEquals(GrowthStatus.Stable, analyze(base).status)
        val edited = base.take(2) + listOf(record(12, 65), record(20, 65))
        assertEquals(GrowthStatus.Growing, analyze(edited).status)
        assertEquals(GrowthStatus.Insufficient,
            analyze(edited.dropLast(1) + edited.last().copy(workout = edited.last().workout.copy(deletedAt = 1))).status)
        assertEquals(GrowthStatus.Growing, analyze(base.take(2) + edited.takeLast(2)).status)
        assertTrue(reports(base, catalog = listOf(Exercise(id = "bench", nameKo = "스트레칭", category = "스트레칭"))).isEmpty())
        assertTrue(reports(base, catalog = listOf(Exercise(id = "bench", nameKo = "달리기", category = "유산소"))).isEmpty())
        assertTrue(reports(listOf(record(29))).isEmpty())
    }

    private data class Entry(val workout: Workout, val item: WorkoutExercise, val sets: List<WorkoutSet>)

    private fun record(
        day: Int, kg: Int = 60, reps: Int = 8, count: Int = 3,
        gym: String = "A", mode: String = "external", rpe: Double? = null,
    ): Entry {
        val workout = Workout(id = "w$day", date = today.minusWeeks(4).plusDays(day.toLong()).toString(),
            title = "test", status = "FINISHED", gymId = gym)
        val item = WorkoutExercise(id = "m$day", workoutId = workout.id, exerciseId = "bench",
            nameKo = "bench", weightMode = mode)
        return Entry(workout, item, List(count) { position ->
            WorkoutSet(id = "s$day-$position", instanceId = item.id, position = position,
                weightMg = kg * 1_000_000L, reps = reps, done = true, rpe = rpe)
        })
    }

    private fun analyze(data: List<Entry>, snapshots: Map<String, String> = emptyMap()) = reports(data, snapshots = snapshots).single()

    private fun reports(
        data: List<Entry>, byGym: Boolean = true, place: String = "", formula: String = "Epley",
        snapshots: Map<String, String> = emptyMap(), catalog: List<Exercise> = emptyList(),
        extraItems: List<WorkoutExercise> = emptyList(), extraSets: List<WorkoutSet> = emptyList(),
    ) = growthReports(data.map { it.workout }, data.map { it.item } + extraItems, data.flatMap { it.sets } + extraSets,
        catalog, today.minusWeeks(4), today, place, byGym, formula, snapshots)
}
