package com.example.scanpro.feature.tools.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** H3: Undo and Redo round trips for the crop editor's and Add image's state. */
class SnapshotHistoryTest {
    private val start = CropSnapshot(0f, 0f, 1f, 1f, 0, false, 0)

    @Test fun cropUndoRedoRoundTrip() {
        val h = SnapshotHistory(start)
        val framed = start.copy(left = 0.1f, top = 0.2f, right = 0.9f, bottom = 0.8f)
        val turned = framed.copy(rotation = 90, flip = true, ratioIndex = 3)
        h.settle(framed)
        h.settle(turned)
        assertEquals(framed, h.undo(turned))
        assertEquals(start, h.undo(framed))
        assertFalse(h.canUndo)
        assertNull(h.undo(start))
        assertEquals(framed, h.redo(start))
        assertEquals(turned, h.redo(framed))
        assertNull(h.redo(turned))
    }

    @Test fun aNewChangeClearsRedoAndPendingChangeBecomesAStep() {
        val h = SnapshotHistory(start)
        val a = start.copy(rotation = 90)
        h.settle(a)
        assertEquals(start, h.undo(a))
        assertTrue(h.canRedo)
        val b = start.copy(flip = true)
        h.settle(b)
        assertFalse(h.canRedo)
        // A change not yet settled is undone as one step.
        val pending = b.copy(left = 0.3f)
        assertEquals(b, h.undo(pending))
        assertEquals(pending, h.redo(b))
    }

    @Test fun addImagePoseRoundTripAndLimit() {
        val h = SnapshotHistory(MarkPose(0.72f, 0.16f, 0.3f, 0f), limit = 3)
        var cur = MarkPose(0.72f, 0.16f, 0.3f, 0f)
        repeat(5) { i -> cur = cur.copy(centreX = 0.1f * (i + 1), rotation = 90f * (i % 2)); h.settle(cur) }
        var steps = 0
        var at = cur
        while (true) { at = h.undo(at) ?: break; steps++ }
        assertEquals(3, steps)
        assertEquals(MarkPose(0.2f, 0.16f, 0.3f, 90f), at)
        assertEquals(cur.copy(), generateSequence(at) { h.redo(it) }.last())
    }
}
