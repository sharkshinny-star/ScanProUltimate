package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.edit.ANNOTATE_COLOURS
import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.edit.AnnotatePdfEditor
import com.example.scanpro.feature.tools.edit.AnnotatePdfViewModel
import com.example.scanpro.feature.tools.edit.AnnotateTool
import com.example.scanpro.feature.tools.edit.dragToAnnotation
import com.example.scanpro.feature.tools.edit.flat
import com.example.scanpro.feature.tools.edit.kind
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Annotate PDF (F297): the editor rendered on a real PDF at phone size. The tool row, the options row and the page
 * keep bounded sizes on screen; choosing a tool and drawing adds an annotation; the session survives the system
 * closing the app. Page pictures come from a stand-in (PdfRenderer does not run under Robolectric); the page sizes,
 * words and snapping are the real ones read with PDFBox.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class AnnotatePdfEditorTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    /** Every view model made here; closed after each test so no background load runs on into the next one. */
    private val made = mutableListOf<AnnotatePdfViewModel>()

    private fun viewModel(handle: SavedStateHandle = SavedStateHandle()) = AnnotatePdfViewModel(context, handle).also { made += it }

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    @After fun tearDown() = made.forEach { it.close() }

    private fun pdf(): File {
        val file = File(context.cacheDir, "annotate_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            repeat(2) {
                val page = PDPage(PDRectangle.A4); doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 14f); cs.newLineAtOffset(72f, 700f); cs.showText("Hello brave new world"); cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    private val whitePages = AnnotatePageImages { _, width ->
        Bitmap.createBitmap(width, (width * 842f / 595f).toInt(), Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
    }

    private fun openEditor(vm: AnnotatePdfViewModel) {
        rule.setContent { MaterialTheme { AnnotatePdfEditor(vm, onDismiss = { vm.close() }, onConfirm = { _, _ -> }, images = whitePages) } }
        try {
            rule.waitUntil(60_000) { vm.state.value.pageSizes.isNotEmpty() && vm.state.value.words[0] != null }
        } catch (timeout: Throwable) {
            val st = vm.state.value
            val stacks = Thread.getAllStackTraces().filterKeys { it.name.contains("Dispatcher") || it.name.contains("scanpro") }
                .entries.joinToString("\n") { (th, st2) -> th.name + " " + th.state + ": " + st2.take(12).joinToString(" <- ") }
            // Says where loading stopped: this wait once timed out in full-suite runs only, never alone.
            throw AssertionError("Editor did not load: failed=${st.failed} sizes=${st.pageSizes.size} words=${st.words.keys}\n$stacks", timeout)
        }
        rule.waitForIdle()
    }

    @Test fun toolbarAndPageAreOnScreenWithBoundedSizesAndDrawingAddsAnnotations() {
        val vm = viewModel()
        vm.open(Uri.fromFile(pdf()))
        openEditor(vm)
        val density = context.resources.displayMetrics.density
        val tools = rule.onNodeWithTag("annotate_tools").fetchSemanticsNode().boundsInRoot
        val options = rule.onNodeWithTag("annotate_options").fetchSemanticsNode().boundsInRoot
        val page = rule.onNodeWithTag("annotate_page").fetchSemanticsNode().boundsInRoot
        assertEquals(64f, tools.height / density, 0.5f)
        assertEquals(48f, options.height / density, 0.5f)
        assertTrue("tools at $tools", tools.top >= 0f && tools.bottom <= options.top + 0.5f)
        assertTrue("page at $page below the options", page.top >= options.bottom - 0.5f)
        val pageDp = page.height / density
        assertTrue("page area $pageDp dp tall", pageDp > 400f && pageDp < 891f)
        assertTrue("page inside the screen", page.bottom / density <= 891f && page.width / density <= 411f)

        // Pen: a stroke becomes one ink annotation, thinned and on page 1.
        rule.onNodeWithContentDescription("Pen").performClick()
        assertEquals(AnnotateTool.PEN, vm.state.value.tool)
        rule.onNodeWithTag("annotate_page").performTouchInput {
            down(Offset(width * 0.3f, height * 0.5f))
            for (i in 1..20) moveTo(Offset(width * (0.3f + i * 0.02f), height * (0.5f + (i % 4) * 0.01f)))
            up()
        }
        rule.waitForIdle()
        val ink = vm.state.value.annotations.single()
        assertEquals(Kind.INK, ink.kind)
        assertEquals(0, ink.page)
        // Smoothed through every sample and thinned to 0.3 pt (W1-C): a few dozen points, never more than the cap.
        assertTrue("${ink.points.size} numbers", ink.points.size in 4..(2 * com.example.scanpro.imaging.InkSmoothing.MAX_POINTS))

        // Highlight: a drag along the line of text snaps to its words.
        rule.onNodeWithContentDescription("Highlight").performClick()
        val words = vm.state.value.words[0]!!
        val brave = words.first { it.text == "brave" }
        val world = words.first { it.text == "world" }
        rule.onNodeWithTag("annotate_page").performTouchInput {
            val fitW = minOf(width.toFloat(), height * 595f / 842f)
            val fitH = fitW * 842f / 595f
            val ox = (width - fitW) / 2f
            val oy = (height - fitH) / 2f
            fun at(x: Float, y: Float) = Offset(ox + x * fitW, oy + y * fitH)
            down(at(brave.left + 0.003f, (brave.top + brave.bottom) / 2f))
            for (i in 1..10) moveTo(at(brave.left + (world.right - brave.left) * i / 10f - 0.003f, (brave.top + brave.bottom) / 2f))
            up()
        }
        rule.waitForIdle()
        val highlight = vm.state.value.annotations.last()
        assertEquals(Kind.HIGHLIGHT, highlight.kind)
        assertEquals("brave new world", highlight.text)

        // Undo takes the highlight away again; redo brings it back.
        rule.onNodeWithContentDescription("Undo").performClick()
        assertEquals(1, vm.state.value.annotations.size)
        rule.onNodeWithContentDescription("Redo").performClick()
        assertEquals(2, vm.state.value.annotations.size)

        // Close with unsaved annotations asks first.
        rule.onNodeWithContentDescription("Close").performClick()
        rule.onNodeWithText("Discard your annotations?").assertExists()
        rule.onNodeWithText("Keep editing").performClick()
        assertEquals(2, vm.state.value.annotations.size)
    }

    @Test fun tappingAnAnnotationSelectsItForColourAndDelete() {
        val vm = viewModel()
        vm.open(Uri.fromFile(pdf()))
        vm.add(PageAnnotation(0, Kind.RECTANGLE, ANNOTATE_COLOURS[0], 2f, listOf(0.2f, 0.4f, 0.6f, 0.6f)))
        vm.setTool(AnnotateTool.SELECT)
        openEditor(vm)
        assertEquals(0, vm.tap(0.2f, 0.5f))
        rule.onNodeWithContentDescription("Red").performClick()
        assertEquals(ANNOTATE_COLOURS[4], vm.state.value.annotations.single().colour)
        rule.onNodeWithContentDescription("Delete").performClick()
        assertTrue(vm.state.value.annotations.isEmpty())
    }

    @Test fun theSessionComesBackAfterTheSystemClosedTheApp() {
        val handle = SavedStateHandle()
        val uri = Uri.fromFile(pdf())
        val first = viewModel(handle)
        first.open(uri)
        first.setTool(AnnotateTool.ARROW)
        first.setColour(ANNOTATE_COLOURS[2])
        first.add(PageAnnotation(1, Kind.NOTE, ANNOTATE_COLOURS[0], 1f, listOf(0.5f, 0.25f), "Remember; this, too"))
        first.add(PageAnnotation(0, Kind.INK, ANNOTATE_COLOURS[2], 2.5f, listOf(0.1f, 0.1f, 0.2f, 0.25f)))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val restored = viewModel(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        val st = restored.state.value
        assertEquals(uri, st.uri)
        assertEquals(AnnotateTool.ARROW, st.tool)
        assertEquals(ANNOTATE_COLOURS[2], st.colour)
        assertEquals(first.state.value.annotations, st.annotations)
        assertEquals("Remember; this, too", st.annotations.first().text)
        first.close()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(null, handle.get<Uri>("annotate_uri"))
    }

    @Test fun dragsBecomeTheRightShapes() {
        val path = listOf(0.1f, 0.1f, 0.3f, 0.4f)
        assertEquals(Kind.RECTANGLE, dragToAnnotation(AnnotateTool.RECTANGLE, 0, 0, 1f, path, emptyList())!!.kind)
        assertEquals(listOf(0.1f, 0.1f, 0.3f, 0.4f), dragToAnnotation(AnnotateTool.ARROW, 0, 0, 1f, path, emptyList())!!.points)
        // On a page without text a highlight marks the dragged area, at least a line tall.
        val flat = dragToAnnotation(AnnotateTool.HIGHLIGHT, 0, 0, 1f, listOf(0.1f, 0.5f, 0.6f, 0.5f), emptyList())!!
        assertTrue(flat.points[3] - flat.points[1] >= 0.017f)
        assertEquals(null, dragToAnnotation(AnnotateTool.RECTANGLE, 0, 0, 1f, listOf(0.1f, 0.1f, 0.105f, 0.4f), emptyList()))
        assertEquals(null, dragToAnnotation(AnnotateTool.SELECT, 0, 0, 1f, path, emptyList()))
    }
}
