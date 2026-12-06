package com.gymnote.app

import com.gymnote.app.training.mergeBranch
import com.gymnote.app.training.mergeRoot
import org.junit.Assert.assertEquals
import org.junit.Test

class ExerciseMergeGraphTest {
    @Test
    fun eachSourceCanBeSplitIndependentlyFromAChain() {
        val parents = mapOf("a" to "b", "b" to "target", "c" to "target")
        assertEquals("target", mergeRoot("a", parents))
        assertEquals(setOf("a"), mergeBranch("a", parents))
        assertEquals(setOf("a", "b"), mergeBranch("b", parents))
        assertEquals("b", mergeRoot("a", parents - "b"))
        assertEquals(setOf("target", "b", "c"), mergeBranch("target", parents - "a"))
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsCircularOwnership() {
        mergeRoot("a", mapOf("a" to "b", "b" to "a"))
    }
}
