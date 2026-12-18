package com.example.scanpro.feature.tools.edit

import android.app.Application
import androidx.compose.ui.input.pointer.PointerType
import com.example.scanpro.imaging.PdfAnnotateTools
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** m-b (palm while the pen draws) and m-e (the eraser's cost per move) in the Annotate editor's pointer handling. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AnnotatePointerLogicTest {
    private data class P(val id: Int, val type: PointerType)

    @Test fun withStylusOnlyAPalmDoesNotCountWhileThePenDraws() {
        val pen = P(1, PointerType.Stylus)
        val palm = P(2, PointerType.Touch)
        val counted = annotateCountedPointers(true, PointerType.Stylus, listOf(palm, pen)) { it.type }
        assertEquals("the pen alone: no pinch, and the pen is first", listOf(pen), counted)
        assertEquals(emptyList<P>(), annotateCountedPointers(true, PointerType.Stylus, listOf(palm)) { it.type })
        // The pen's eraser end counts as the pen.
        val eraser = P(3, PointerType.Eraser)
        assertEquals(listOf(eraser), annotateCountedPointers(true, PointerType.Eraser, listOf(palm, eraser)) { it.type })
        // Two fingers still pinch: stylus-only off, or a gesture a finger began.
        val finger = P(4, PointerType.Touch)
        assertEquals(listOf(palm, finger), annotateCountedPointers(false, PointerType.Stylus, listOf(palm, finger)) { it.type })
        assertEquals(listOf(palm, pen), annotateCountedPointers(true, PointerType.Touch, listOf(palm, pen)) { it.type })
    }

    @Test fun theEraserTestsOnlyTheNewPartAndFindsWhatTheWholeTrailFinds() {
        // Ten vertical ink strokes across the page; the eraser runs left to right through all of them.
        val strokes = (0 until 10).map { k -> PageAnnotation(0, Kind.INK, 0, 1f, listOf(0.05f + k * 0.09f, 0.2f, 0.05f + k * 0.09f, 0.8f)) }
        var tested = 0
        val inkTouched: (List<Float>) -> List<PageAnnotation> = { path ->
            tested = maxOf(tested, path.size)
            PdfAnnotateTools.inkTouchedBy(strokes, 0, path).map { strokes[it] }
        }
        val trail = ArrayList<Float>()
        var fading = emptyList<PageAnnotation>()
        for (i in 0 until 500) {
            val from = trail.size
            trail += i / 500f; trail += 0.5f + (i % 3) * 0.001f
            fading = annotateEraseStep(fading, trail, from, inkTouched)
        }
        assertEquals(PdfAnnotateTools.inkTouchedBy(strokes, 0, trail).map { strokes[it] }.toSet(), fading.toSet())
        assertEquals("each stroke once", fading.size, fading.toSet().size)
        assertTrue("each move tested at most its own points and the one before: $tested floats", tested <= 4)
    }
}
