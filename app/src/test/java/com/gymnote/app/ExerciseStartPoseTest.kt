package com.gymnote.app

import com.gymnote.app.training.exerciseStartPose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExerciseStartPoseTest {
    @Test
    fun prefersOpeningPoseOverLargerLaterPose() {
        assertEquals(0, exerciseStartPose(listOf(mask(12..41), mask(0..62), mask(25..68))))
    }

    @Test
    fun skipsCompositeThatContainsBothStartAndEndSilhouettes() {
        val start = mask(12..47)
        val end = mask(26..62)
        val combined = mask(12..62)
        assertEquals(2, exerciseStartPose(listOf(combined, combined, start, end)))
    }

    @Test
    fun blankOpeningUsesFirstVisiblePoseAndBlankSourcesHaveNoPose() {
        assertEquals(1, exerciseStartPose(listOf(mask(IntRange.EMPTY), mask(8..24))))
        assertNull(exerciseStartPose(listOf(mask(IntRange.EMPTY))))
    }

    private fun mask(region: IntRange) = BooleanArray(90) { it in region }
}
