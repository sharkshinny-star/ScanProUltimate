package com.example.scanpro.feature.tools.pages

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DropUnchangedUndoStepTest {
    private val before = listOf(ThumbnailPageModel(0), ThumbnailPageModel(1), ThumbnailPageModel(2))

    @Test
    fun dragWithoutMoveLeavesNoUndoStep() {
        val stack = mutableListOf(before)
        assertTrue(dropUnchangedUndoStep(stack, before.toList()))
        assertTrue(stack.isEmpty())
    }

    @Test
    fun realMoveKeepsItsUndoStep() {
        val stack = mutableListOf(before)
        val moved = listOf(before[1], before[0], before[2])
        assertFalse(dropUnchangedUndoStep(stack, moved))
        assertEquals(listOf(before), stack)
    }

    @Test
    fun earlierStepsSurviveAndEmptyStackIsSafe() {
        val older = listOf(ThumbnailPageModel(2), ThumbnailPageModel(1), ThumbnailPageModel(0))
        val stack = mutableListOf(older, before)
        assertTrue(dropUnchangedUndoStep(stack, before))
        assertEquals(listOf(older), stack)
        assertFalse(dropUnchangedUndoStep(mutableListOf<List<ThumbnailPageModel>>(), before))
    }
}
