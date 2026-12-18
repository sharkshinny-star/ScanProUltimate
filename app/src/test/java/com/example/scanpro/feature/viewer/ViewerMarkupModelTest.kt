package com.example.scanpro.feature.viewer

import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerMarkupModelTest {
    private val line = listOf(0.1f, 0.5f, 0.5f, 0.5f, 0.9f, 0.5f)

    private fun ViewerMarkup.draw(page: Int, points: List<Float> = line) = add(newStroke(page, points))

    @Test
    fun undoAndRedoWalkBackAndForwardAcrossPages() {
        val m = ViewerMarkup()
        m.draw(0); m.draw(2); m.draw(1)
        assertEquals(listOf(0, 2, 1), m.strokes.map { it.page })
        m.undo()
        assertEquals(listOf(0, 2), m.strokes.map { it.page })
        m.undo()
        m.undo()
        assertTrue(m.strokes.isEmpty())
        assertFalse(m.canUndo)
        assertTrue(m.canRedo)
        m.redo(); m.redo()
        assertEquals(listOf(0, 2), m.strokes.map { it.page })
        m.draw(3)
        assertFalse("a new stroke ends the redo history", m.canRedo)
    }

    @Test
    fun oneEraserDragIsOneUndoStep() {
        val m = ViewerMarkup()
        m.draw(0, listOf(0.1f, 0.2f, 0.9f, 0.2f)); m.draw(0, listOf(0.1f, 0.6f, 0.9f, 0.6f)); m.draw(1)
        m.beginErase()
        assertTrue(m.eraseAlong(0, listOf(0.5f, 0.0f, 0.5f, 0.3f)))
        assertTrue(m.eraseAlong(0, listOf(0.5f, 0.3f, 0.5f, 0.7f)))
        m.endErase()
        assertEquals("only page 1 is left", listOf(1), m.strokes.map { it.page })
        m.undo()
        assertEquals(3, m.strokes.size)
        m.redo()
        assertEquals(1, m.strokes.size)
    }

    @Test
    fun eraserOnlyTouchesItsOwnPage() {
        val m = ViewerMarkup()
        m.draw(0); m.draw(1)
        m.beginErase()
        m.eraseAlong(1, listOf(0.5f, 0.4f, 0.5f, 0.6f))
        m.endErase()
        assertEquals(listOf(0), m.strokes.map { it.page })
    }

    @Test
    fun clearPageIsUndoable() {
        val m = ViewerMarkup()
        m.draw(0); m.draw(1); m.draw(1)
        m.clearPage(1)
        assertEquals(listOf(0), m.strokes.map { it.page })
        m.undo()
        assertEquals(3, m.strokes.size)
    }

    @Test
    fun highlighterBecomesHighlightRectanglesAndPenBecomesInk() {
        val m = ViewerMarkup()
        m.tool = MarkupTool.PEN
        m.draw(0)
        m.tool = MarkupTool.HIGHLIGHTER
        m.draw(1)
        val annotations = m.toAnnotations { 600f to 800f }
        assertEquals(listOf(Kind.INK, Kind.HIGHLIGHT), annotations.map { it.kind })
        assertEquals(listOf(0, 1), annotations.map { it.page })
        val rects = annotations[1].points
        assertTrue(rects.size >= 4 && rects.size % 4 == 0)
        // The rectangle is as tall as the highlighter is wide and covers the stroke.
        assertTrue(rects[3] - rects[1] > 0.005f)
        assertTrue(rects[0] <= 0.1f && rects[rects.size - 2] >= 0.9f)
    }

    @Test
    fun hidingTheMarkupDoesNotLoseIt() {
        val m = ViewerMarkup()
        m.draw(0)
        m.visible = false
        assertTrue(m.hasChanges)
        m.draw(0)
        assertTrue("drawing shows the markup again", m.visible)
    }
}
