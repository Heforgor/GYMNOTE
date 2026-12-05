package com.gymnote.app.metrics

import com.gymnote.app.data.BodyRecord
import com.gymnote.app.data.Workout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkoutEnergyTest {
    private val session = Workout(title = "Workout", date = "2026-12-04", status = "FINISHED", elapsedMs = 3_600_000)

    @Test
    fun estimatesWithTheLatestValidWeightOnOrBeforeTheWorkoutDate() {
        val readings = listOf(
            BodyRecord(date = "2026-12-01", weightKg = 66.0),
            BodyRecord(id = "a", date = "2026-12-02", weightKg = 70.0, createdAt = 20),
            BodyRecord(id = "b", date = "2026-12-02", weightKg = 71.0, createdAt = 20),
            BodyRecord(date = "2026-12-02", weightKg = 72.0, createdAt = 10),
            BodyRecord(date = "2026-12-03", weightKg = 76.0, deletedAt = 1),
            BodyRecord(date = "2026-12-03", fatPercent = 20.0),
            BodyRecord(date = "2026-12-03", weightKg = Double.NaN),
            BodyRecord(date = "2026-12-04", weightKg = 90.0),
            BodyRecord(date = "2026-12-05", weightKg = 100.0),
        )
        val estimator = WorkoutEnergyEstimator(readings)
        assertEquals(330.75, estimator.estimate(session) ?: 0.0, 0.000001)
        assertEquals(165.375, estimator.estimate(session.copy(elapsedMs = 1_800_000)) ?: 0.0, 0.000001)
        assertEquals(257.25, estimator.estimate(session.copy(date = "2026-12-03")) ?: 0.0, 0.000001)
    }

    @Test
    fun leavesMissingAndIneligibleEstimatesBlank() {
        assertNull(WorkoutEnergyEstimator(listOf(BodyRecord(date = "2026-12-05", weightKg = 70.0))).estimate(session))
        assertNull(WorkoutEnergyEstimator(emptyList()).estimate(session))
        val estimator = WorkoutEnergyEstimator(listOf(BodyRecord(date = "2026-12-01", weightKg = 70.0)))
        assertNull(estimator.estimate(session.copy(status = "DRAFT")))
        assertNull(estimator.estimate(session.copy(deletedAt = 1)))
        assertNull(estimator.estimate(session.copy(elapsedMs = 0)))
        assertNull(estimator.estimate(session.copy(date = "invalid")))
    }
}
