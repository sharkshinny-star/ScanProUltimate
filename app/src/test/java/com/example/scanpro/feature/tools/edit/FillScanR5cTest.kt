package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfFillScanTools
import com.example.scanpro.imaging.PdfFillScanTools.FieldKind
import com.example.scanpro.imaging.PdfFillScanTools.FillEntry
import com.example.scanpro.imaging.PdfFillScanTools.FormField
import com.example.scanpro.imaging.PdfFillScanTools.Mark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R5-c (E15): pinch-resize maths, auto-size to a field box, and Redo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FillScanR5cTest {
    private val pw = 595f
    private val ph = 842f
    private fun w(a: List<Float>) = (a[2] - a[0]) * pw
    private fun h(a: List<Float>) = (a[3] - a[1]) * ph

    @Test fun pinchStepsComposeAndStayWithinTheLimits() {
        val e0 = FillEntry(0, 0.4f, 0.4f, 0.4f + 30f / pw, 0.4f + 30f / ph, mark = Mark.CROSS)
        var e = e0
        repeat(10) { e = PdfFillScanTools.resizedBy(e, 1.05f, pw, ph) }
        assertEquals(30f * Math.pow(1.05, 10.0).toFloat(), (e.right - e.left) * pw, 0.1f)
        // Centre kept while it grows.
        assertEquals((e0.left + e0.right) / 2f, (e.left + e.right) / 2f, 0.0005f)
        repeat(60) { e = PdfFillScanTools.resizedBy(e, 1.2f, pw, ph) }
        assertEquals(PdfFillScanTools.STAMP_MAX_PT, minOf((e.right - e.left) * pw, (e.bottom - e.top) * ph), 0.1f)
        repeat(120) { e = PdfFillScanTools.resizedBy(e, 0.8f, pw, ph) }
        assertEquals(PdfFillScanTools.STAMP_MIN_PT, minOf((e.right - e.left) * pw, (e.bottom - e.top) * ph), 0.1f)
    }

    @Test fun stampFitsTheFieldBoxItIsDroppedOn() {
        val box = FormField(FieldKind.BOX, 0.2f, 0.3f, 0.2f + 80f / pw, 0.3f + 40f / ph)
        val date = PdfFillScanTools.textStampArea(0.5f, 0.5f, "18/12/2026", pw, ph)
        val fit = PdfFillScanTools.fitToField(date, box, pw, ph)
        assertTrue("inside the box width ${w(fit)}", w(fit) <= 80.5f && h(fit) <= 40.5f)
        assertTrue("fills it: ${w(fit)} x ${h(fit)}", w(fit) > 70f || h(fit) > 36f)
        assertEquals((box.left + box.right) / 2f, (fit[0] + fit[2]) / 2f, 0.001f)
        assertEquals((date[2] - date[0]) / (date[3] - date[1]), (fit[2] - fit[0]) / (fit[3] - fit[1]), 0.02f)
    }

    @Test fun stampOnALineShrinksToItsWidthAndSitsOnIt() {
        val line = FormField(FieldKind.LINE, 0.2f, 0.5f, 0.2f + 60f / pw, 0.52f)
        val date = PdfFillScanTools.textStampArea(0.5f, 0.5f, "18/12/2026", pw, ph)
        val fit = PdfFillScanTools.fitToField(date, line, pw, ph)
        assertTrue(w(fit) <= 60.5f)
        assertEquals(line.bottom, fit[3], 0.02f)
        // A short stamp is not stretched along a long line.
        val dot = PdfFillScanTools.shapeStampArea(0.5f, 0.5f, pw, ph)
        val wide = FormField(FieldKind.LINE, 0.1f, 0.5f, 0.9f, 0.52f)
        assertEquals(w(dot), w(PdfFillScanTools.fitToField(dot, wide, pw, ph)), 0.5f)
    }

    @Test fun redoRestoresWhatUndoTookAndANewChangeClearsIt() {
        val model = FillScanViewModel(ApplicationProvider.getApplicationContext(), SavedStateHandle())
        model.open(Uri.parse("file:///none.pdf"))
        model.add(FillEntry(0, 0.1f, 0.1f, 0.2f, 0.2f, "a"))
        model.add(FillEntry(0, 0.3f, 0.3f, 0.4f, 0.4f, "b"))
        model.undo()
        assertEquals(1, model.state.value.entries.size)
        model.redo()
        assertEquals(listOf("a", "b"), model.state.value.entries.map { it.text })
        model.undo()
        model.add(FillEntry(0, 0.5f, 0.5f, 0.6f, 0.6f, "c"))
        assertTrue(model.state.value.redo.isEmpty())
        model.close()
    }
}
