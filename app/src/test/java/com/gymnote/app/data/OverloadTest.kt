package com.gymnote.app.data

import com.gymnote.app.training.*
import org.junit.Assert.*
import org.junit.Test

class OverloadTest {
    private val base = ProgressionPlan("bench", reps = 8..12, stepMg = 2_500_000L, expected = 3)

    @Test fun requiresTargetsAndValidHistoryButExertionIsOptional() {
        val latest = session(12, 10, 9)
        assertNull(suggest(current(base.copy(reps = null)), latest))
        assertNull(suggest(current(base.copy(enabled = false)), latest))
        assertNull(suggest(current()))
        assertEquals(ProgressionKind.Maintain, suggest(current(), latest)?.kind)
        val next = current().let { it.copy(rows = it.rows.mapIndexed { i, row ->
            if (i == 0) row.copy(done = true, reps = 12) else row
        }) }
        assertEquals(ProgressionKind.AddRep, suggest(next, latest)?.kind)
        assertEquals(11, suggest(next, latest)?.reps)
        assertEquals(60_000_000L, suggest(next, latest)?.weightMg)
    }

    @Test fun requiresTwoConsecutiveCompleteSessionsAtTheCeiling() {
        val hit = session(12, 12, 12)
        val partial = session(12, 12, 11)
        assertEquals(ProgressionKind.Confirm, suggest(current(), hit)?.kind)
        assertEquals(ProgressionKind.Confirm, suggest(current(), hit, partial)?.kind)
        val increase = suggest(current(), hit, hit)!!
        assertEquals(ProgressionKind.AddWeight, increase.kind)
        assertEquals(62_500_000L, increase.weightMg)
        assertEquals(8, increase.reps)
        assertEquals(3, increase.achieved)
        assertEquals(100.0 * 2.5 / 60, increase.stepPercent!!, 0.00001)
        assertEquals(ProgressionKind.Confirm, suggest(current(), hit.copy(plan = null), hit)?.kind)
        assertEquals(ProgressionKind.Confirm, suggest(current(), hit, hit.copy(plan = null))?.kind)
    }

    @Test fun specialInvalidAndMissingSetsCannotFillThePlan() {
        val hit = session(12, 12, 12)
        val latest = hit.copy(rows = hit.rows.take(2) + hit.rows.last().copy(done = false) +
            listOf("웜업", "드랍", "보조", "실패").mapIndexed { i, type ->
                hit.rows.last().copy(id = type, type = type, position = 3 + i, reps = 30)
            })
        val incomplete = suggest(current(), latest, hit)!!
        assertEquals(ProgressionKind.Incomplete, incomplete.kind)
        assertEquals(2, incomplete.completed)
        assertEquals(3, incomplete.expected)
        assertEquals(ProgressionKind.Changed, suggest(current(), hit.copy(rows = hit.rows.take(2)), hit)?.kind)
        val warmup = hit.rows.first().copy(id = "warmup", type = "웜업")
        val withWarmupFirst = hit.copy(rows = listOf(warmup) + hit.rows.map { it.copy(position = it.position + 1) })
        assertEquals(ProgressionKind.AddWeight, suggest(current(), withWarmupFirst, hit)?.kind)
        val invalid = hit.copy(rows = hit.rows.dropLast(1) + hit.rows.last().copy(weightMg = 0))
        assertEquals(ProgressionKind.Incomplete, suggest(current(), invalid, hit)?.kind)
    }

    @Test fun countChangesReportVolumeSeparatelyAndBreakTheStreak() {
        val three = session(10, 10, 10)
        val four = session(10, 10, 10, 10)
        val result = suggest(current(), four, three)!!
        assertEquals(ProgressionKind.Changed, result.kind)
        assertEquals(100.0 / 3, result.volumeChange!!, 0.0001)
        assertEquals(3, result.previousSetCount)
        assertEquals(4, result.completed)
        val two = current().copy(rows = current().rows.take(2))
        assertEquals(ProgressionKind.Changed, suggest(two, session(12, 12, 12), session(12, 12, 12))?.kind)
        val five = session(12, 12, 12, 12, 12)
        val next = five.copy(rows = five.rows.map { it.copy(done = false) })
        assertEquals(ProgressionKind.AddWeight, suggest(next, five, five)?.kind)
    }

    @Test fun planOrLayoutChangeAndOtherLimitsStillBlockAnIncrease() {
        val hit = session(12, 12, 12)
        assertEquals(ProgressionKind.Changed, suggest(current(base.copy(reps = 7..12)), hit, hit)?.kind)
        assertEquals(ProgressionKind.Changed, suggest(current(), hit.copy(plan = base.copy(changedAfterCompletion = true)), hit)?.kind)
        assertEquals(ProgressionKind.Changed, suggest(current(), hit.copy(compatible = false), hit)?.kind)
        val reversed = hit.copy(rows = hit.rows.mapIndexed { i, row -> row.copy(grip = if (i == 0) "와이드" else row.grip) })
        assertEquals(ProgressionKind.Changed, suggest(current(), reversed, hit)?.kind)
        assertEquals(ProgressionKind.LargeStep, suggest(current(base.copy(stepMg = 7_500_000)), hit, hit)?.kind)
        assertEquals(ProgressionKind.UnavailableWeight, progressionSuggestion(current(), listOf(hit, hit)) { false }?.kind)
        val maximal = hit.copy(rows = hit.rows.map { it.copy(rpe = 10.0) })
        assertEquals(ProgressionKind.Maintain, suggest(current(), maximal, hit)?.kind)
    }

    @Test fun largeIncrementShowsAnApplicableCandidateOnlyWhenOtherChecksPass() {
        val plan = base.copy(stepMg = 5_000_000)
        val hit = session(12, 12, 12).copy(plan = plan).let {
            it.copy(rows = it.rows.map { row -> row.copy(weightMg = 20_000_000) })
        }
        val upcoming = hit.copy(rows = hit.rows.map { it.copy(done = false, reps = null) })
        assertEquals(ProgressionKind.Confirm, suggest(upcoming, hit)?.kind)
        val proposal = requireNotNull(suggest(upcoming, hit, hit))
        assertEquals(ProgressionKind.LargeStep, proposal.kind)
        assertEquals(25_000_000L, proposal.weightMg)
        assertEquals(8, proposal.reps)
        assertEquals(25.0, requireNotNull(proposal.stepPercent), 0.0)
        assertEquals(25_000_000L, applyProgressionInput(upcoming.rows.first(), proposal, "kg").weightMg)
        assertEquals(ProgressionKind.UnavailableWeight, progressionSuggestion(upcoming, listOf(hit, hit)) { false }?.kind)
        val maximal = hit.copy(rows = hit.rows.mapIndexed { index, row -> if (index == 1) row.copy(rpe = 10.0) else row })
        assertEquals(ProgressionKind.Maintain, suggest(upcoming, maximal, hit)?.kind)
        val smaller = upcoming.copy(plan = plan.copy(stepMg = 2_000_000))
        assertEquals(ProgressionKind.AddWeight, suggest(smaller, hit, hit)?.kind)
    }

    @Test fun pyramidUsesEachSetsLoadAndTargetAndAdjustsForCurrentPerformance() {
        val plan = base.copy(overrides = mapOf(
            "s0" to SetProgressionTarget(12..12, 60_000_000),
            "s1" to SetProgressionTarget(10..10, 70_000_000),
            "s2" to SetProgressionTarget(8..8, 80_000_000),
        ))
        val hit = weighted(session(12, 10, 8).copy(plan = plan))
        val miss = weighted(session(12, 10, 6).copy(plan = plan))
        val next = weighted(current(plan)).let { it.copy(rows = listOf(
            it.rows[0].copy(done = true, reps = 12), it.rows[1], it.rows[2]
        )) }
        assertEquals(ProgressionKind.Maintain, suggest(next, miss, miss)?.kind)
        val increased = suggest(next, hit, hit)!!
        assertEquals("s1", increased.setId)
        assertEquals(72_500_000L, increased.weightMg)
        assertEquals(10, increased.reps)
        val fatigue = next.copy(rows = listOf(next.rows[0].copy(reps = 10), next.rows[1], next.rows[2]))
        assertEquals(ProgressionKind.Maintain, suggest(fatigue, hit, hit)?.kind)
        val applied = next.copy(rows = listOf(next.rows[0].copy(weightMg = 62_500_000L), next.rows[1], next.rows[2]))
        assertEquals(72_500_000L, suggest(applied, hit, hit)?.weightMg)
    }

    @Test fun reductionNeedsRepeatedMissesInTheSameSet() {
        val miss = session(6, 10, 10)
        val good = session(10, 10, 10)
        assertEquals(ProgressionKind.Maintain, suggest(current(), miss, good)?.kind)
        val reduction = suggest(current(), miss, miss)!!
        assertEquals(ProgressionKind.ReviewReduction, reduction.kind)
        assertNull(reduction.weightMg)
        val last = current().let { it.copy(rows = it.rows.mapIndexed { index, row ->
            row.copy(done = index < 2, reps = 10)
        }) }
        val lastMiss = session(10, 10, 6)
        assertEquals(ProgressionKind.Maintain, suggest(last, lastMiss, good)?.kind)
        assertEquals(ProgressionKind.ReviewReduction, suggest(last, lastMiss, lastMiss)?.kind)
    }

    @Test fun readsExistingDefaultsAndOlderPlanValuesAndHonorsOverrides() {
        val legacy = progressionDefault(mapOf("overloadMin:bench" to "8", "overloadMax:bench" to "8",
            "stepMg:bench" to "2500000"), "bench")
        assertEquals(8..8, legacy.reps)
        assertEquals(2_500_000L, legacy.stepMg)
        val plan = storedProgressionPlan("1|bench|true|8,12|2500000||3|s0,9,11,60000000", "bench")!!
        val scheduled = session(8, 8, 8).rows[0].copy(plannedReps = 7, plannedWeightMg = 55_000_000)
        assertEquals(SetProgressionTarget(9..11, 60_000_000), plan.target(scheduled, routine = true))
        assertEquals(SetProgressionTarget(7..7, 55_000_000), plan.target(scheduled.copy(id = "other"), routine = true))
        assertEquals(8..12, plan.target(scheduled.copy(id = "other"), routine = false).reps)
        assertFalse(plan.changedAfterCompletion)
        assertNull(storedProgressionPlan("1|other|true|8,12|2500000||3||false", "bench"))
    }

    @Test fun applyChangesOnlyTheNamedUnfinishedWorkingSetInputs() {
        val hit = session(12, 12, 12)
        val current = current()
        val suggestion = suggest(current, hit, hit)!!
        val row = current.rows.first()
        val applied = applyProgressionInput(row, suggestion, "kg")
        assertEquals(row.copy(weightMg = 62_500_000, reps = 8, originalWeight = "62.5"), applied)
        assertThrows(IllegalStateException::class.java) { applyProgressionInput(row.copy(done = true), suggestion, "kg") }
        assertThrows(IllegalStateException::class.java) { applyProgressionInput(row.copy(type = "웜업"), suggestion, "kg") }
        assertThrows(IllegalStateException::class.java) { applyProgressionInput(current.rows[1], suggestion, "kg") }
    }

    private fun suggest(current: ProgressionSession, vararg history: ProgressionSession) =
        progressionSuggestion(current, history.toList())

    private fun current(plan: ProgressionPlan = base) =
        session(0, 0, 0).let { it.copy(plan = plan, rows = it.rows.map { row -> row.copy(done = false, reps = null) }) }

    private fun session(vararg reps: Int) = ProgressionSession(reps.mapIndexed { i, count ->
        WorkoutSet(id = "s$i", instanceId = "bench", position = i, weightMg = 60_000_000L, reps = count, done = true)
    }, base)

    private fun weighted(session: ProgressionSession) = session.copy(rows = session.rows.mapIndexed { i, row ->
        row.copy(weightMg = 60_000_000L + i * 10_000_000L)
    })
}
