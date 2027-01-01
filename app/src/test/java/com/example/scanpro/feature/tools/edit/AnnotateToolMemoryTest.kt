package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfAnnotateTools
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import java.util.Calendar
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** E11 (colour, width and text size remembered per tool, with the stated defaults) and E25 (the existing-annotations chip). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class AnnotateToolMemoryTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val made = mutableListOf<AnnotatePdfViewModel>()

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        context.getSharedPreferences(AnnotateToolPrefs.PREFS, 0).edit().clear().commit()
    }
    @After fun tearDown() = made.forEach { it.close() }

    private fun vm() = AnnotatePdfViewModel(context, SavedStateHandle()).also { made += it }

    @Test fun defaultsPerTool() {
        val v = vm()
        val expect = mapOf(
            AnnotateTool.PEN to ANNOTATE_COLOURS[2], AnnotateTool.HIGHLIGHT to ANNOTATE_COLOURS[0],
            AnnotateTool.RECTANGLE to ANNOTATE_COLOURS[4], AnnotateTool.ELLIPSE to ANNOTATE_COLOURS[4],
            AnnotateTool.LINE to ANNOTATE_COLOURS[4], AnnotateTool.NOTE to ANNOTATE_COLOURS[4], AnnotateTool.TEXTBOX to ANNOTATE_COLOURS[5]
        )
        expect.forEach { (tool, colour) -> v.setTool(tool); assertEquals(tool.name, colour, v.state.value.colour) }
    }

    @Test fun eachToolKeepsItsOwnStyleAcrossSessions() {
        val first = vm()
        first.setTool(AnnotateTool.PEN); first.setColour(ANNOTATE_COLOURS[3]); first.setWidth(5f)
        first.setTool(AnnotateTool.TEXTBOX); first.setFontSize(20f)
        first.setTool(AnnotateTool.HIGHLIGHT)
        assertEquals(ANNOTATE_COLOURS[0], first.state.value.colour)
        val second = vm()   // a new session
        second.setTool(AnnotateTool.PEN)
        assertEquals(ANNOTATE_COLOURS[3], second.state.value.colour)
        assertEquals(5f, second.state.value.width, 0f)
        second.setTool(AnnotateTool.TEXTBOX)
        assertEquals(20f, second.state.value.fontSize, 0f)
        assertEquals(ANNOTATE_COLOURS[5], second.state.value.colour)
        second.setTool(AnnotateTool.RECTANGLE)
        assertEquals(ANNOTATE_COLOURS[4], second.state.value.colour)
    }

    private fun pdf(): File {
        val file = File(context.cacheDir, "annotate_chip_${System.nanoTime()}.pdf")
        val a = PageAnnotation(0, Kind.RECTANGLE, ANNOTATE_COLOURS[4], 2.5f, listOf(0.15f, 0.35f, 0.6f, 0.5f))
        val b = PageAnnotation(0, Kind.TEXTBOX, ANNOTATE_COLOURS[5], 0f, listOf(0.1f, 0.1f, 0.7f, 0.2f), "Pay by Friday", fontSize = 14f)
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            PdfAnnotateTools.writeAnnotations(doc, listOf(a, b), "Tester", Calendar.getInstance())
            doc.save(file)
        }
        return file
    }

    @Test fun chipListsExistingAnnotationsAndSelectsOne() {
        val v = vm()
        v.open(Uri.fromFile(pdf()))
        val white = AnnotatePageImages { _, w -> Bitmap.createBitmap(w, (w * 842f / 595f).toInt(), Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) } }
        rule.setContent { MaterialTheme { AnnotatePdfEditor(v, onDismiss = {}, onConfirm = { _, _ -> }, images = white) } }
        rule.waitUntil(60_000) { v.state.value.existing.size == 2 }
        rule.onNodeWithTag("annotate_existing_chip").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("annotate_existing_list").assertExists()
        val index = v.state.value.existing.indexOfFirst { it.annotation.kind == Kind.TEXTBOX }
        assertTrue(index >= 0)
        rule.onNodeWithTag("annotate_existing_$index").performClick()
        rule.waitForIdle()
        assertEquals(index, v.state.value.selectedExisting)
        assertEquals("Pay by Friday", v.state.value.selectedAnnotation?.text)
    }
}
