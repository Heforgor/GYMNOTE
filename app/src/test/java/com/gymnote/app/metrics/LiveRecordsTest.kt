package com.gymnote.app.metrics

import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.training.recordValues
import com.gymnote.app.training.dailyRecord
import com.gymnote.app.training.bannerRecordValues
import com.gymnote.app.training.bannerIncrease
import com.gymnote.app.training.selectBannerRecord
import org.junit.Assert.*
import org.junit.Test

class LiveRecordsTest {
    @Test fun newRepRecordIsSelectedEvenWhenOneRmAndVolumeAlsoImprove() {
        val set = WorkoutSet(instanceId = "bench", weightMg = 80_000_000, reps = 8, done = true)
        val history = recordValues(listOf(set), warmup = false, drop = true, formula = "Epley")
        val current = recordValues(listOf(set.copy(reps = 10)), warmup = false, drop = true, formula = "Epley")
        assertTrue(current.getValue("1rm") > history.getValue("1rm"))
        assertTrue(current.getValue("volume") > history.getValue("volume"))
        val notice = requireNotNull(selectBannerRecord(current, history, emptyMap(), emptyMap(), "kg"))
        assertEquals("reps:80000000", notice.kind)
        assertEquals(2.0, notice.increase, 0.0)
    }

    @Test fun maximumWeightHasPriorityAndSessionHighWaterPreventsReplay() {
        val history = mapOf("weight" to 80.0, "reps:90000000" to 5.0)
        val current = linkedMapOf("reps:90000000" to 10.0, "weight" to 90.0)
        val notice = requireNotNull(selectBannerRecord(current, history, emptyMap(), emptyMap(), "kg"))
        assertEquals("weight", notice.kind)
        assertNull(selectBannerRecord(current, history, emptyMap(), current, "kg"))
        val session = mapOf("weight" to 90.0, "reps:90000000" to 8.0)
        assertEquals(2.0, requireNotNull(selectBannerRecord(current, emptyMap(), session, emptyMap(), "kg")).increase, 0.0)
        assertNull(selectBannerRecord(current, emptyMap(), emptyMap(), emptyMap(), "kg"))
        assertNull(selectBannerRecord(mapOf("reps:95000000" to 12.0), history, session, emptyMap(), "kg"))
    }

    @Test fun bannerCandidatesRequireACompletedSetAndAnExistingImprovedRecord() {
        val working = WorkoutSet(instanceId = "bench", weightMg = 80_000_000, reps = 10, done = true)
        val invalid = working.copy(weightMg = 100_000_000, reps = null)
        val incomplete = working.copy(weightMg = 110_000_000, done = false)
        val unweighted = working.copy(weightMg = null, reps = 15)
        val values = bannerRecordValues(listOf(working, invalid, incomplete, unweighted), warmup = false, drop = true)
        assertEquals(listOf("weight", "reps:80000000"), values.keys.toList())
        assertEquals(5.0, bannerIncrease(values.getValue("weight"), 75.0, null))
        assertEquals(2.0, bannerIncrease(values.getValue("reps:80000000"), 8.0, 9.0))
        assertNull(bannerIncrease(80.0, null, null))
        assertNull(bannerIncrease(80.0, 80.0, null))
        assertNull(bannerIncrease(80.0, 75.0, 80.0))
    }

    @Test
    fun dailyRecordIncludesEarlierSessionsAndOnlyReportsNewTotals() {
        assertEquals(850.0, dailyRecord(800.0, 550.0, 300.0, 0.0))
        assertNull(dailyRecord(800.0, 550.0, 300.0, 850.0))
        assertNull(dailyRecord(800.0, 900.0, 0.0, 0.0))
        assertNull(dailyRecord(0.0, 0.0, 300.0, 0.0))
    }

    @Test
    fun liveRecordsUseCompletedSetsAndRespectWarmupAndDropPreferences() {
        val warmup = WorkoutSet(instanceId = "bench", weightMg = 100_000_000, reps = 5, done = true, type = "웜업")
        val working = WorkoutSet(instanceId = "bench", weightMg = 80_000_000, reps = 8, done = true)
        val plan = working.copy(weightMg = 130_000_000, done = false)
        val drop = working.copy(weightMg = 60_000_000, reps = 12, type = "드랍")
        val values = recordValues(listOf(warmup, working, plan, drop), warmup = false, drop = true, formula = "Epley")
        assertEquals(80.0, values["weight"])
        assertEquals(1360.0, values["volume"])
        assertEquals(8.0, values["reps:80000000"])
        assertEquals(101.333333, values["1rm"] ?: 0.0, 0.000001)
        assertNull(values["reps:100000000"])
        assertEquals(640.0, recordValues(listOf(working, drop), warmup = false, drop = false, formula = "Epley")["volume"])
    }

    @Test
    fun repetitionRecordsKeepTheirExactLoadAndHistoricalNames() {
        val workout = Workout(title = "테스트", status = "FINISHED")
        val movement = WorkoutExercise(
            workoutId = workout.id, exerciseId = "bench", nameKo = "벤치 프레스", nameEn = "Bench Press"
        )
        val records = accomplishments(
            listOf(
                Lift(workout, movement, WorkoutSet(instanceId = movement.id, weightMg = 60_000_000, reps = 10, done = true)),
                Lift(workout, movement, WorkoutSet(instanceId = movement.id, weightMg = 60_000_001, reps = 8, done = true))
            ),
            "Epley"
        )

        val byLoad = records.filter { it.kind == RecordKind.Repetitions }.associateBy { it.weightMg }
        assertEquals(setOf(60_000_000L, 60_000_001L), byLoad.keys)
        assertEquals(10.0, byLoad[60_000_000L]?.value)
        assertEquals("Bench Press", byLoad[60_000_001L]?.movement?.nameEn)
        assertNull(records.single { it.kind == RecordKind.DailyVolume }.movement)
    }
}
