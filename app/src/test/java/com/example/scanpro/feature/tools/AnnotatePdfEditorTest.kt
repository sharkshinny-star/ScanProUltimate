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
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfAnnotateTools
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.feature.tools.edit.annotateEffectiveTool
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.test.performScrollTo
import kotlinx.coroutines.runBlocking
import java.util.Calendar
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

    /** Opens the choices behind the options line's [button] and picks the one called [name]. */
    private fun choose(button: String, name: String) {
        rule.onNodeWithTag(button).performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription(name).performClick()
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
        choose("annotate_colour_button", "Red")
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

    // ------------------------------------------------------------------ Edit PDF round 2 (W2-B)

    /** A PDF whose page already carries [existing] as real annotations, written the way saving writes them. */
    private fun pdfWith(vararg existing: PageAnnotation): File {
        val file = File(context.cacheDir, "annotate_existing_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4); doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 14f); cs.newLineAtOffset(72f, 700f); cs.showText("Hello brave new world"); cs.endText()
            }
            PdfAnnotateTools.writeAnnotations(doc, existing.toList(), "Tester", Calendar.getInstance())
            doc.save(file)
        }
        return file
    }

    private val box = PageAnnotation(0, Kind.RECTANGLE, ANNOTATE_COLOURS[5], 2f, listOf(0.2f, 0.4f, 0.6f, 0.6f))
    private val stroke = PageAnnotation(0, Kind.INK, ANNOTATE_COLOURS[5], 2.5f, listOf(0.1f, 0.8f, 0.5f, 0.8f, 0.9f, 0.8f))

    private fun openOn(file: File, tool: AnnotateTool = AnnotateTool.SELECT): AnnotatePdfViewModel {
        val vm = viewModel()
        vm.open(Uri.fromFile(file))
        vm.setTool(tool)
        openEditor(vm)
        rule.waitUntil(60_000) { vm.state.value.existing.isNotEmpty() }
        return vm
    }

    /** Where the page's normalised point ([x], [y]) is inside the page node, as the editor lays it out at zoom 1. */
    private fun androidx.compose.ui.test.TouchInjectionScope.at(x: Float, y: Float): Offset {
        val fitW = minOf(width.toFloat(), height * 595f / 842f)
        val fitH = fitW * 842f / 595f
        return Offset((width - fitW) / 2f + x * fitW, (height - fitH) / 2f + y * fitH)
    }

    private fun assertNear(expected: List<Float>, actual: List<Float>, tolerance: Float = 0.004f) {
        assertEquals(expected.size, actual.size)
        expected.zip(actual).forEach { (e, a) -> assertTrue("expected $expected, was $actual", kotlin.math.abs(e - a) <= tolerance) }
    }

    @Test fun anAnnotationAlreadyInTheFileCanBeSelectedRecolouredAndUndone() {
        val vm = openOn(pdfWith(box))
        assertEquals(AnnotatePdfViewModel.EXISTING, vm.tap(0.2f, 0.5f))
        assertEquals(box.copy(source = 0).points, vm.state.value.selectedAnnotation!!.points)
        // Selecting it changes nothing yet: nothing to save, nothing to undo.
        assertTrue(vm.state.value.annotations.isEmpty())
        assertTrue(vm.state.value.undo.isEmpty())
        choose("annotate_colour_button", "Red")
        val changed = vm.state.value.annotations.single()
        assertEquals(ANNOTATE_COLOURS[4], changed.colour)
        assertEquals(0, changed.source)
        rule.onNodeWithContentDescription("Undo").performClick()
        assertTrue(vm.state.value.annotations.isEmpty())
        // Saved, a recoloured file annotation replaces the original: still one annotation, now red.
        rule.onNodeWithContentDescription("Redo").performClick()
        val out = File(context.cacheDir, "annotate_out_${System.nanoTime()}.pdf")
        val uri = vm.state.value.uri!!
        runBlocking { PdfAnnotateTools.annotatePdf(context, uri, vm.state.value.annotations, out, "Tester") }
        val back = PdfAnnotateTools.readAnnotations(out)
        assertEquals(listOf(Kind.RECTANGLE), back.map { it.annotation.kind })
        assertEquals(ANNOTATE_COLOURS[4], back.single().annotation.colour)
        assertEquals(1, PDDocument.load(out).use { it.getPage(0).annotations.size })
    }

    @Test fun draggingTheBodyOfASelectedFileAnnotationMovesItAndADragOnACornerResizesIt() {
        val vm = openOn(pdfWith(box))
        vm.tap(0.2f, 0.5f)
        rule.waitForIdle()
        rule.onNodeWithTag("annotate_page").performTouchInput {
            down(at(0.4f, 0.5f))
            for (i in 1..8) moveTo(at(0.4f + 0.1f * i / 8f, 0.5f + 0.1f * i / 8f))
            up()
        }
        rule.waitForIdle()
        val moved = vm.state.value.annotations.single()
        assertNear(listOf(0.3f, 0.5f, 0.7f, 0.7f), moved.points)
        assertEquals(0, moved.source)
        // Now its bottom right corner is dragged out: the box is stretched, the top left corner stays.
        rule.onNodeWithTag("annotate_page").performTouchInput {
            down(at(0.7f, 0.7f))
            for (i in 1..8) moveTo(at(0.7f + 0.2f * i / 8f, 0.7f + 0.1f * i / 8f))
            up()
        }
        rule.waitForIdle()
        assertNear(listOf(0.3f, 0.5f, 0.9f, 0.8f), vm.state.value.annotations.single().points)
        // One Undo step for each drag.
        assertEquals(2, vm.state.value.undo.size)
    }

    /** The owner's report: a selected box could only be moved after choosing Select. */
    @Test fun aSelectedMarkMovesAndResizesWithAnyToolAndTwoFingersScaleIt() {
        val vm = openOn(pdfWith(box))
        vm.setTool(AnnotateTool.PEN)
        vm.tap(0.2f, 0.5f)
        rule.waitForIdle()
        rule.onNodeWithTag("annotate_page").performTouchInput {
            down(at(0.4f, 0.5f))
            for (i in 1..8) moveTo(at(0.4f + 0.1f * i / 8f, 0.5f + 0.1f * i / 8f))
            up()
        }
        rule.waitForIdle()
        assertNear(listOf(0.3f, 0.5f, 0.7f, 0.7f), vm.state.value.annotations.single().points)
        assertEquals(Kind.RECTANGLE, vm.state.value.annotations.single().kind)
        // Two fingers on it, spread to one and a half times the distance.
        rule.onNodeWithTag("annotate_page").performTouchInput {
            down(0, at(0.4f, 0.6f)); down(1, at(0.6f, 0.6f))
            for (i in 1..10) { updatePointerTo(0, at(0.4f - 0.05f * i / 10f, 0.6f)); updatePointerTo(1, at(0.6f + 0.05f * i / 10f, 0.6f)); move() }
            up(0); up(1)
        }
        rule.waitForIdle()
        val b = PdfAnnotateTools.bounds(vm.state.value.annotations.single())
        assertEquals(0.6f, b[2] - b[0], 0.03f)
        assertEquals(0.5f, (b[0] + b[2]) / 2f, 0.02f)
        // Its bar: a copy, selected; then a tap beside it only lets it go.
        rule.onNodeWithTag("annotate_duplicate").performClick()
        assertEquals(2, vm.state.value.annotations.size)
        assertEquals(1, vm.state.value.selected)
        assertEquals(-1, vm.state.value.annotations[1].source)
        rule.onNodeWithTag("annotate_page").performTouchInput { down(at(0.5f, 0.05f)); up() }
        rule.waitForIdle()
        assertEquals(null, vm.state.value.selectedAnnotation)
        rule.onNodeWithTag("annotate_mark_bar").assertDoesNotExist()
    }

    @Test fun aFileAnnotationCanBeDeletedAndTheDeletionUndone() {
        val vm = openOn(pdfWith(box))
        vm.tap(0.2f, 0.5f)
        rule.onNodeWithTag("annotate_delete").performClick()
        val gone = vm.state.value.annotations.single()
        assertTrue(gone.removed)
        assertEquals(0, gone.source)
        // Nothing is selectable there now.
        assertEquals(-1, vm.tap(0.2f, 0.5f))
        val out = File(context.cacheDir, "annotate_out_${System.nanoTime()}.pdf")
        runBlocking { PdfAnnotateTools.annotatePdf(context, vm.state.value.uri!!, vm.state.value.annotations, out, "Tester") }
        assertEquals(0, PDDocument.load(out).use { it.getPage(0).annotations.size })
        rule.onNodeWithContentDescription("Undo").performClick()
        assertTrue(vm.state.value.annotations.isEmpty())
        assertEquals(AnnotatePdfViewModel.EXISTING, vm.tap(0.2f, 0.5f))
    }

    @Test fun theEraserTakesAWholeStrokeAndUndoBringsItBack() {
        val vm = openOn(pdfWith(stroke), AnnotateTool.ERASER)
        vm.add(stroke.copy(points = listOf(0.1f, 0.3f, 0.5f, 0.3f, 0.9f, 0.3f)))
        rule.waitForIdle()
        // A drag down across the stroke made this session, and a tap on the one the file had.
        rule.onNodeWithTag("annotate_page").performTouchInput {
            down(at(0.5f, 0.2f))
            for (i in 1..6) moveTo(at(0.5f, 0.2f + 0.2f * i / 6f))
            up()
        }
        rule.waitForIdle()
        assertTrue("the new stroke is gone", vm.state.value.annotations.isEmpty())
        rule.onNodeWithTag("annotate_page").performTouchInput { down(at(0.7f, 0.8f)); up() }
        rule.waitForIdle()
        val tombstone = vm.state.value.annotations.single()
        assertTrue(tombstone.removed)
        assertEquals(0, tombstone.source)
        rule.onNodeWithContentDescription("Undo").performClick()
        assertTrue(vm.state.value.annotations.isEmpty())
        rule.onNodeWithContentDescription("Undo").performClick()
        assertEquals(1, vm.state.value.annotations.size)
        assertEquals(Kind.INK, vm.state.value.annotations.single().kind)
    }

    @Test fun theEraserLeavesBoxesAndHighlightsAlone() {
        val vm = openOn(pdfWith(box), AnnotateTool.ERASER)
        assertEquals(0, vm.eraseInk(listOf(0.2f, 0.5f)))
        assertTrue(vm.state.value.annotations.isEmpty())
        assertTrue(vm.state.value.undo.isEmpty())
    }

    @Test fun ellipseLineAndArrowToolsDrawTheirShapes() {
        val vm = viewModel()
        vm.open(Uri.fromFile(pdf()))
        openEditor(vm)
        for ((tool, kind) in listOf(AnnotateTool.ELLIPSE to Kind.ELLIPSE, AnnotateTool.LINE to Kind.LINE, AnnotateTool.ARROW to Kind.ARROW)) {
            vm.setTool(tool)
            rule.onNodeWithTag("annotate_page").performTouchInput {
                down(at(0.2f, 0.2f))
                for (i in 1..6) moveTo(at(0.2f + 0.4f * i / 6f, 0.2f + 0.3f * i / 6f))
                up()
            }
            rule.waitForIdle()
            assertEquals(kind, vm.state.value.annotations.last().kind)
        }
        assertEquals(3, vm.state.value.annotations.size)
    }

    /*
     * The text box's typing dialog is not exercised here: under Robolectric any dialog holding a text field never lets
     * Compose go idle (a plain AlertDialog with an OutlinedTextField does the same), so the steps that need it (the dialog
     * opening after a drag, typing, Done) are a phone check. Everything on either side of it is tested.
     */
    @Test fun theTextBoxToolStartsBlackOffersTextSizesAndADragMakesItsBox() {
        val vm = viewModel()
        vm.open(Uri.fromFile(pdf()))
        openEditor(vm)
        // The tool row scrolls sideways on a phone: bring the tool into view first.
        rule.onNodeWithContentDescription("Text box").performScrollTo().performClick()
        // Yellow cannot be read on white: the tool starts with black.
        assertEquals(ANNOTATE_COLOURS.last(), vm.state.value.colour)
        choose("annotate_size_button", "Large text")
        assertEquals(20f, vm.state.value.fontSize, 0.01f)
        choose("annotate_colour_button", "Red")
        assertEquals(ANNOTATE_COLOURS[4], vm.state.value.colour)
        val dragged = dragToAnnotation(AnnotateTool.TEXTBOX, 0, ANNOTATE_COLOURS[4], 2.5f, listOf(0.2f, 0.3f, 0.7f, 0.38f), emptyList(), 595f to 842f, 20f)!!
        assertEquals(Kind.TEXTBOX, dragged.kind)
        assertEquals(20f, dragged.fontSize, 0.01f)
        assertEquals(listOf(0.2f, 0.3f, 0.7f, 0.38f), dragged.points)
        assertEquals(null, dragToAnnotation(AnnotateTool.TEXTBOX, 0, 0, 1f, listOf(0.2f, 0.3f, 0.205f, 0.31f), emptyList()))
    }

    @Test fun aTextBoxGrowsToHoldItsTextIsEditedAndResizedAsOneAnnotation() {
        val vm = viewModel()
        vm.open(Uri.fromFile(pdf()))
        openEditor(vm)
        val long = "Pay the invoice by Friday, then send the receipt to the accounts team and keep a copy for the file"
        vm.add(PageAnnotation(0, Kind.TEXTBOX, ANNOTATE_COLOURS[4], 0f, listOf(0.2f, 0.3f, 0.5f, 0.32f), long, fontSize = 14f))
        val made = vm.state.value.annotations.single()
        assertTrue("the box grew to ${made.points}", made.points[3] - made.points[1] > 0.06f)
        // Select it: its options show Edit text and the text sizes, then change the size and the text.
        assertEquals(0, vm.tap(0.3f, 0.33f))
        rule.onNodeWithTag("annotate_edit_text").assertExists()
        choose("annotate_size_button", "Small text")
        assertEquals(10f, vm.state.value.annotations.single().fontSize, 0.01f)
        vm.setSelectedText("Short")
        assertEquals("Short", vm.state.value.annotations.single().text)
        // A box dragged narrower wraps the text onto more lines, and so grows taller again.
        vm.setSelectedText(long)
        val before = vm.state.value.annotations.single().points
        val narrower = PdfAnnotateTools.dragHandle(vm.state.value.annotations.single(), 1, before[0] + 0.12f, before[1])
        vm.replaceSelected(narrower)
        assertTrue(vm.state.value.annotations.single().points[3] > before[3])
    }

    @Test fun onlyTheStylusDrawsWhenTheSwitchIsOnAndAFingerPansInstead() {
        val vm = viewModel()
        vm.open(Uri.fromFile(pdf()))
        vm.setTool(AnnotateTool.PEN)
        openEditor(vm)
        // A finger has done everything so far: the switch is not offered, and cannot be on.
        assertEquals(0, rule.onAllNodesWithTag("annotate_stylus").fetchSemanticsNodes().size)
        vm.setStylusOnly(true)
        assertEquals(false, vm.state.value.stylusOnly)
        // A stylus touches the screen: now it is, in words.
        vm.stylusTouched()
        rule.waitForIdle()
        rule.onNodeWithText("Draw with stylus only").assertExists()
        rule.onNodeWithTag("annotate_stylus").performClick()
        assertTrue(vm.state.value.stylusOnly)
        rule.onNodeWithText(context.getString(com.example.scanpro.R.string.ep2_annot_hint_stylus)).assertExists()
        rule.onNodeWithTag("annotate_page").performTouchInput {
            down(at(0.2f, 0.5f)); for (i in 1..10) moveTo(at(0.2f + 0.05f * i, 0.5f)); up()
        }
        rule.waitForIdle()
        assertTrue("a finger does not draw", vm.state.value.annotations.isEmpty())
        rule.onNodeWithTag("annotate_stylus").performClick()
        rule.onNodeWithTag("annotate_page").performTouchInput {
            down(at(0.2f, 0.5f)); for (i in 1..10) moveTo(at(0.2f + 0.05f * i, 0.5f)); up()
        }
        rule.waitForIdle()
        assertEquals(1, vm.state.value.annotations.size)
    }

    @Test fun theStylusAndItsEraserEndAreToldFromAFinger() {
        val pen = AnnotateTool.PEN
        assertEquals(pen, annotateEffectiveTool(pen, PointerType.Touch, stylusOnly = false))
        assertEquals(AnnotateTool.SELECT, annotateEffectiveTool(pen, PointerType.Touch, stylusOnly = true))
        assertEquals(pen, annotateEffectiveTool(pen, PointerType.Stylus, stylusOnly = true))
        assertEquals(pen, annotateEffectiveTool(pen, PointerType.Mouse, stylusOnly = true))
        assertEquals(AnnotateTool.ERASER, annotateEffectiveTool(pen, PointerType.Eraser, stylusOnly = false))
        assertEquals(AnnotateTool.ERASER, annotateEffectiveTool(AnnotateTool.SELECT, PointerType.Eraser, stylusOnly = true))
        // A note is a tap, not a stroke: a finger may still place one.
        assertEquals(AnnotateTool.NOTE, annotateEffectiveTool(AnnotateTool.NOTE, PointerType.Touch, stylusOnly = true))
        assertEquals(AnnotateTool.SELECT, annotateEffectiveTool(AnnotateTool.SELECT, PointerType.Touch, stylusOnly = true))
    }

    @Test fun editsToFileAnnotationsAndTheStylusSwitchSurviveTheSystemClosingTheApp() {
        val handle = SavedStateHandle()
        val file = pdfWith(box)
        val first = viewModel(handle)
        first.open(Uri.fromFile(file))
        first.stylusTouched()
        first.setStylusOnly(true)
        first.setFontSize(20f)
        first.add(PageAnnotation(0, Kind.TEXTBOX, ANNOTATE_COLOURS[5], 0f, listOf(0.1f, 0.1f, 0.5f, 0.2f), "Boxed; text", fontSize = 20f))
        first.add(box.copy(source = 0, removed = true))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val restored = viewModel(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        assertEquals(first.state.value.annotations, restored.state.value.annotations)
        assertTrue(restored.state.value.annotations.last().removed)
        assertEquals(0, restored.state.value.annotations.last().source)
        assertEquals(20f, restored.state.value.annotations.first().fontSize, 0.01f)
        assertTrue(restored.state.value.stylusOnly && restored.state.value.stylusSeen)
        assertEquals(20f, restored.state.value.fontSize, 0.01f)
        // Older saves, without the new fields, still read.
        val old = AnnotatePdfViewModel.decode("RECTANGLE;1;-1;2.0;0.1,0.1,0.2,0.2", "")!!
        assertEquals(-1, old.source)
        assertEquals(false, old.removed)
        assertEquals(0f, old.fontSize, 0f)
    }

    @Test fun aMovedOrDeletedFileAnnotationIsPaintedOutOfThePagePictureOnlyWhereItWas() {
        val vm = openOn(pdfWith(box))
        assertEquals(setOf<Int>(), vm.state.value.hiddenSources(0))
        vm.tap(0.2f, 0.5f)
        // Selected, it is hidden from the picture so it can be moved; so is it once changed.
        assertEquals(setOf(0), vm.state.value.hiddenSources(0))
        assertEquals(setOf<Int>(), vm.state.value.hiddenSources(1))
        val base = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        val patched = runBlocking { vm.withoutAnnotations(0, base, setOf(0)) }
        assertTrue("the page was drawn again without the annotation", patched != null)
        // The patch is cut from the clean page (white) inside the box's rectangle; outside it the picture is as it was.
        assertTrue("inside the box", patched!!.getPixel((0.4f * 595).toInt(), (0.5f * 842).toInt()) != Color.BLACK)
        assertEquals("far from it", Color.BLACK, patched.getPixel((0.9f * 595).toInt(), (0.9f * 842).toInt()))
        assertEquals("the cached picture is not changed", Color.BLACK, base.getPixel((0.4f * 595).toInt(), (0.5f * 842).toInt()))
    }

    @Test fun thePatchCopiesOnlyTheGivenAreasOfTheCleanPicture() {
        val base = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        val clean = Bitmap.createBitmap(200, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val out = com.example.scanpro.feature.tools.edit.AnnotateBackdrop.patch(base, clean, listOf(floatArrayOf(0.2f, 0.2f, 0.5f, 0.5f)))
        assertEquals(Color.WHITE, out.getPixel(30, 60))
        assertEquals(Color.BLACK, out.getPixel(80, 160))
        assertEquals(Color.BLACK, out.getPixel(5, 5))
        assertEquals(Color.BLACK, base.getPixel(30, 60))
    }
}
