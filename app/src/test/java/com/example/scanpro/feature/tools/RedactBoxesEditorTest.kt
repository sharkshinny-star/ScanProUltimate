package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.redact.BoxGrip
import com.example.scanpro.feature.tools.redact.BoxHistory
import com.example.scanpro.feature.tools.redact.MIN_EDIT_SHARE
import com.example.scanpro.feature.tools.redact.dragBox
import com.example.scanpro.feature.tools.redact.dragToBox
import com.example.scanpro.feature.tools.redact.firstChangedPage
import com.example.scanpro.feature.tools.redact.hitBox
import com.example.scanpro.feature.tools.redact.sameOnEveryPage
import com.example.scanpro.imaging.PdfRedactTools
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The drag-to-box mapping of the Redact areas editor (F174), pure maths with no Compose. */
class RedactBoxesEditorTest {
    private val size = Size(800f, 1000f)

    @Test
    fun aDragBecomesANormalisedBox() {
        val box = dragToBox(3, Offset(80f, 100f), Offset(400f, 600f), size)!!
        assertEquals(3, box.page)
        assertEquals(0.1f, box.left, 0.001f)
        assertEquals(0.1f, box.top, 0.001f)
        assertEquals(0.5f, box.right, 0.001f)
        assertEquals(0.6f, box.bottom, 0.001f)
    }

    @Test
    fun anUpwardDragAndAnOverhangStillWork() {
        val box = dragToBox(0, Offset(900f, 1200f), Offset(400f, 500f), size)!!
        assertEquals(0.5f, box.left, 0.001f)
        assertEquals(0.5f, box.top, 0.001f)
        assertEquals(1f, box.right, 0.001f)
        assertEquals(1f, box.bottom, 0.001f)
    }

    @Test
    fun aSlipOfTheFingerIsNoBox() {
        assertNull(dragToBox(0, Offset(100f, 100f), Offset(102f, 500f), size))
        assertNull(dragToBox(0, Offset(100f, 100f), Offset(500f, 103f), size))
        assertNull(dragToBox(0, Offset(100f, 100f), Offset(500f, 500f), Size(0f, 0f)))
    }
}

/** Moving, resizing, picking and undoing drawn boxes (owner's report, 2026-12-18): pure maths with no Compose. */
class RedactBoxEditsTest {
    private fun b(page: Int, l: Float, t: Float, r: Float, bt: Float) = PdfRedactTools.DrawnBox(page, l, t, r, bt)
    private fun assertBox(expected: List<Float>, box: PdfRedactTools.DrawnBox) {
        listOf(box.left, box.top, box.right, box.bottom).zip(expected).forEach { (a, e) -> assertEquals(e, a, 1e-4f) }
    }

    @Test
    fun movingKeepsTheSizeAndStaysOnThePage() {
        val start = b(0, 0.2f, 0.2f, 0.5f, 0.4f)
        assertBox(listOf(0.3f, 0.3f, 0.6f, 0.5f), dragBox(start, BoxGrip.MOVE, 0.1f, 0.1f))
        assertBox(listOf(0f, 0f, 0.3f, 0.2f), dragBox(start, BoxGrip.MOVE, -0.9f, -0.9f))
        assertBox(listOf(0.7f, 0.8f, 1f, 1f), dragBox(start, BoxGrip.MOVE, 3f, 3f))
    }

    @Test
    fun resizingMovesOnlyTheGrippedEdgesAndIsClamped() {
        val start = b(0, 0.2f, 0.2f, 0.5f, 0.4f)
        assertBox(listOf(0.2f, 0.2f, 0.7f, 0.6f), dragBox(start, BoxGrip.BOTTOM_RIGHT, 0.2f, 0.2f))
        assertBox(listOf(0.2f, 0.2f, 1f, 1f), dragBox(start, BoxGrip.BOTTOM_RIGHT, 2f, 2f))
        assertBox(listOf(0f, 0f, 0.5f, 0.4f), dragBox(start, BoxGrip.TOP_LEFT, -1f, -1f))
        assertBox(listOf(0.2f, 0.1f, 0.5f, 0.4f), dragBox(start, BoxGrip.TOP, 0.3f, -0.1f))
        // Pulled past the opposite edge: stops just short of it, never flips or vanishes.
        assertBox(listOf(0.5f - MIN_EDIT_SHARE, 0.2f, 0.5f, 0.4f), dragBox(start, BoxGrip.LEFT, 0.9f, 0f))
        assertBox(listOf(0.2f, 0.2f, 0.5f, 0.2f + MIN_EDIT_SHARE), dragBox(start, BoxGrip.BOTTOM, 0f, -0.9f))
    }

    @Test
    fun aTouchPicksAGripTheBoxOrNothing() {
        val boxes = listOf(b(0, 0.2f, 0.2f, 0.6f, 0.6f), b(1, 0f, 0f, 1f, 1f), b(0, 0.7f, 0.7f, 0.9f, 0.9f))
        val reach = 0.03f
        assertEquals(0 to BoxGrip.BOTTOM_RIGHT, hitBox(boxes, 0, 0, 0.61f, 0.62f, reach, reach))
        assertEquals(0 to BoxGrip.TOP, hitBox(boxes, 0, 0, 0.4f, 0.19f, reach, reach))
        assertEquals(0 to BoxGrip.MOVE, hitBox(boxes, 0, 0, 0.4f, 0.4f, reach, reach))
        // Another box, not picked: inside moves it; its edge is no grip yet.
        assertEquals(2 to BoxGrip.MOVE, hitBox(boxes, 0, 0, 0.8f, 0.8f, reach, reach))
        // Empty page draws; a box on another page is never hit.
        assertNull(hitBox(boxes, 0, null, 0.1f, 0.9f, reach, reach))
        assertNull(hitBox(boxes, 0, 1, 0.1f, 0.9f, reach, reach))
        // A tiny picked box: its middle still moves it.
        val tiny = listOf(b(0, 0.5f, 0.5f, 0.52f, 0.52f))
        assertEquals(0 to BoxGrip.MOVE, hitBox(tiny, 0, 0, 0.51f, 0.51f, reach, reach))
    }

    @Test
    fun sameAreaOnEveryPageSkipsPagesThatHaveIt() {
        val boxes = listOf(b(1, 0.1f, 0.1f, 0.3f, 0.2f), b(2, 0.1f, 0.1f, 0.3f, 0.2f))
        val all = sameOnEveryPage(boxes, 0, 4)
        assertEquals(listOf(1, 2, 0, 3), all.map { it.page })
        assertTrue(all.all { it.left == 0.1f && it.bottom == 0.2f })
    }

    @Test
    fun undoAndRedoWalkTheChanges() {
        val history = BoxHistory()
        val a = b(0, 0.1f, 0.1f, 0.2f, 0.2f)
        val moved = b(0, 0.3f, 0.1f, 0.4f, 0.2f)
        var list = listOf<PdfRedactTools.DrawnBox>()
        assertFalse(history.canUndo)
        history.record(list); list = listOf(a)          // add
        history.record(list); list = listOf(moved)      // move
        history.record(list); list = emptyList()        // delete
        list = history.undo(list)!!
        assertTrue(list.single() === moved)
        list = history.undo(list)!!
        assertTrue(list.single() === a)
        assertTrue(history.canRedo)
        list = history.redo(list)!!
        assertTrue(list.single() === moved)
        assertEquals(0, firstChangedPage(listOf(a), list))
        // A new change clears redo.
        history.record(list); list = list + a
        assertFalse(history.canRedo)
        assertNull(history.redo(list))
    }
}
