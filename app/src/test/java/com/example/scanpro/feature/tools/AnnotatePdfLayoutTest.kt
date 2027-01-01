package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.ui.UNDO_ACTION_TAG
import com.example.scanpro.feature.tools.edit.ANNOTATE_COLOURS
import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.edit.AnnotatePdfEditor
import com.example.scanpro.feature.tools.edit.AnnotatePdfViewModel
import com.example.scanpro.feature.tools.edit.AnnotateTool
import com.example.scanpro.feature.tools.edit.EDIT_PAGE_COUNTER_TAG
import com.example.scanpro.feature.tools.edit.EDIT_SAVE_TAG
import com.example.scanpro.feature.tools.edit.EDIT_TITLE_TAG
import com.example.scanpro.feature.tools.edit.EditHost
import com.example.scanpro.feature.tools.edit.EditMode
import com.example.scanpro.feature.tools.edit.EditModeBar
import com.example.scanpro.imaging.PdfAnnotateTools
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Edit PDF round 2, W2-B: the Annotate editor's tool row (now twelve tools), options row and stylus switch keep bounded
 * sizes on a 360 dp phone at 100 % and 200 % text and in Tamil, with and without an annotation selected. The real
 * editor is rendered, so every composable put into the bars is measured where it ends up. With SCANPRO_SHOTS set the
 * screen is also saved as a picture.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class AnnotatePdfLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val made = mutableListOf<AnnotatePdfViewModel>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)
    @After fun tearDown() = made.forEach { it.close() }

    private val existingBox = PageAnnotation(0, Kind.RECTANGLE, ANNOTATE_COLOURS[4], 2.5f, listOf(0.15f, 0.35f, 0.6f, 0.5f))
    private val existingInk = PageAnnotation(0, Kind.INK, ANNOTATE_COLOURS[2], 2.5f, listOf(0.1f, 0.7f, 0.3f, 0.62f, 0.5f, 0.72f, 0.8f, 0.64f))

    private fun pdf(): File {
        val file = File(context.cacheDir, "annotate_layout_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4); doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 14f); cs.newLineAtOffset(72f, 700f); cs.showText("Hello brave new world"); cs.endText()
            }
            PdfAnnotateTools.writeAnnotations(doc, listOf(existingBox, existingInk), "Tester", Calendar.getInstance())
            doc.save(file)
        }
        return file
    }

    private val whitePages = AnnotatePageImages { _, width ->
        Bitmap.createBitmap(width, (width * 842f / 595f).toInt(), Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
    }

    private fun dp(px: Float) = px / rule.density.density

    private fun show(fontScale: Float, tool: AnnotateTool, select: Boolean, host: EditHost? = null): AnnotatePdfViewModel {
        val vm = AnnotatePdfViewModel(context, androidx.lifecycle.SavedStateHandle()).also { made += it }
        vm.open(Uri.fromFile(pdf()))
        vm.setTool(tool)
        // The device's own setting: a LocalDensity given here would not reach the editor's dialog window.
        RuntimeEnvironment.setFontScale(fontScale)
        rule.setContent {
            MaterialTheme { AnnotatePdfEditor(vm, onDismiss = {}, onConfirm = { _, _ -> }, images = whitePages, host = host) }
        }
        rule.waitUntil(60_000) { vm.state.value.pageSizes.isNotEmpty() && vm.state.value.existing.size == 2 }
        rule.waitForIdle()
        if (select) {
            vm.add(PageAnnotation(0, Kind.TEXTBOX, ANNOTATE_COLOURS[5], 0f, listOf(0.15f, 0.1f, 0.7f, 0.2f), "Pay by Friday", fontSize = 14f))
            vm.setTool(AnnotateTool.SELECT)
            assertEquals(AnnotatePdfViewModel.EXISTING, vm.tap(0.15f, 0.42f))
            rule.waitForIdle()
        }
        return vm
    }

    private fun check(fontScale: Float, tool: AnnotateTool, select: Boolean, name: String) {
        val vm = show(fontScale, tool, select)
        val label = "$name at x$fontScale"
        val tools = rule.onNodeWithTag("annotate_tools").fetchSemanticsNode().boundsInRoot
        val options = rule.onNodeWithTag("annotate_options").fetchSemanticsNode().boundsInRoot
        val page = rule.onNodeWithTag("annotate_page").fetchSemanticsNode().boundsInRoot
        assertTrue("tool row height ${dp(tools.height)} $label", dp(tools.height) in 60f..120f)
        // Colours, widths and the hint share one line: 48 dp, or as tall as a long hint in large text needs.
        assertTrue("options row height ${dp(options.height)} $label", dp(options.height) in 47.4f..(if (fontScale > 1f || tool == AnnotateTool.SELECT) 104f else 66f))
        val hintBox = rule.onNodeWithTag("annotate_hint").fetchSemanticsNode().boundsInRoot
        assertTrue("the hint $hintBox is in the options row $options $label", hintBox.top >= options.top - 0.5f && hintBox.bottom <= options.bottom + 0.5f)
        assertTrue("tool row inside the width $label: $tools", tools.left >= 0f && dp(tools.right) <= 360.5f)
        assertTrue("options row inside the width $label: $options", options.left >= 0f && dp(options.right) <= 360.5f)
        assertTrue("rows are stacked $label", tools.bottom <= options.top + 0.5f && options.bottom <= page.top + 0.5f)
        // The page keeps most of the screen however big the text is.
        assertTrue("page is ${dp(page.height)} dp tall $label", dp(page.height) >= 300f)
        assertTrue("page inside the screen $label", page.left >= 0f && dp(page.right) <= 360.5f && dp(page.bottom) <= 800.5f)
        // Every tool is one fixed-size button, whatever the language or text size (twelve of them, scrolling sideways).
        val tabs = rule.onAllNodes(SemanticsMatcher("is a tool") { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }).fetchSemanticsNodes()
        assertEquals("tools $label", AnnotateTool.entries.size, tabs.size)
        for (tab in tabs) {
            // The laid-out size, not the visible part: tools beyond the edge are clipped by the sideways scroll.
            assertTrue("tool height ${dp(tab.size.height.toFloat())} $label", dp(tab.size.height.toFloat()) in 60f..120f)
            assertTrue("tool width ${dp(tab.size.width.toFloat())} $label", dp(tab.size.width.toFloat()) in 67.4f..112.6f)
        }
        // E12: no tool label is cut off (two lines at most) and the hint wraps rather than being cut after one line.
        for (tab in tabs) {
            val results = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
            val nodes = listOf(tab) + tab.children
            for (node in nodes) {
                val get = node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action ?: continue
                get(results)
                break
            }
            assertTrue("tool label measured $label", results.isNotEmpty())
            results.forEach { r -> for (l in 0 until r.lineCount - 1) assertTrue("a word of ${r.layoutInput.text} is broken $label", r.layoutInput.text[r.getLineEnd(l) - 1].isWhitespace()) }
            results.forEach { assertTrue("tool label cut off $label: ${it.layoutInput.text} lines=${it.lineCount}", it.lineCount <= 2 && !it.isLineEllipsized(it.lineCount - 1) && it.getLineEnd(it.lineCount - 1, visibleEnd = false) == it.layoutInput.text.length) }
        }
        val hint = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
        rule.onNodeWithTag("annotate_hint").fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)!!.action!!(hint)
        assertTrue("hint cut off $label: ${hint[0].lineCount} lines", hint[0].lineCount <= 4 && !hint[0].isLineEllipsized(hint[0].lineCount - 1))
        if (tool == AnnotateTool.SELECT) assertTrue("select hint wraps $label", hint[0].lineCount in 2..4)
        assertEquals("no stylus button for a finger $label", 0, rule.onAllNodesWithTag("annotate_stylus").fetchSemanticsNodes().size)
        // The colours open in a menu: all six and the palette whole on the screen, 48 dp each.
        rule.onNodeWithTag("annotate_colour_button").performClick()
        rule.waitForIdle()
        val dots = rule.onAllNodes(SemanticsMatcher("is a choice") { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton }).fetchSemanticsNodes()
        assertEquals("colours $label", ANNOTATE_COLOURS.size, dots.size)
        for (d in dots) assertTrue("colour ${d.boundsInRoot} $label", d.boundsInRoot.left >= 0f && dp(d.boundsInRoot.right) <= 360.5f && dp(d.boundsInRoot.width) > 47.4f && dp(d.boundsInRoot.height) > 47.4f)
        rule.onNodeWithTag("annotate_any_colour").assertExists()
        rule.onAllNodes(SemanticsMatcher("is a choice") { n -> n.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton })[0].performClick()
        rule.waitForIdle()
        // Offered in words, on a line of its own and whole, once a stylus has touched the screen.
        vm.stylusTouched()
        rule.waitForIdle()
        val stylus = rule.onNodeWithTag("annotate_stylus").fetchSemanticsNode().boundsInRoot
        assertTrue("stylus switch $stylus $label", stylus.left >= 0f && dp(stylus.right) <= 360.5f && dp(stylus.height) >= 47.4f && stylus.top >= options.bottom - 0.5f)
        if (select) {
            // With something selected, its own small bar is over the page, whole, with Delete in it.
            val bar = rule.onNodeWithTag("annotate_mark_bar").fetchSemanticsNode().boundsInRoot
            assertTrue("mark bar $bar inside the page $page $label", bar.left >= page.left - 0.5f && bar.right <= page.right + 0.5f && bar.top >= page.top - 0.5f && bar.bottom <= page.bottom + 0.5f)
            val delete = rule.onNodeWithTag("annotate_delete").fetchSemanticsNode().boundsInRoot
            assertTrue("Delete is on screen $label: $delete", delete.left >= 0f && dp(delete.right) <= 360.5f)
            assertEquals("Delete height $label", 48f, dp(delete.height), 0.6f)
        }
        if (tool == AnnotateTool.TEXTBOX) {
            // Text sizes are reachable and 48 dp each.
            rule.onNodeWithTag("annotate_size_button").performClick()
            rule.waitForIdle()
            for (size in listOf(R.string.ep2_annot_text_small, R.string.ep2_annot_text_medium, R.string.ep2_annot_text_large).map { context.getString(it) }) {
                val node = rule.onNodeWithContentDescription(size).performScrollTo().fetchSemanticsNode().boundsInRoot
                assertEquals("$size width $label", 48f, dp(node.width), 0.6f)
                assertEquals("$size height $label", 48f, dp(node.height), 0.6f)
            }
        }
        shoot(name + "_x${fontScale.toInt()}")
        assertTrue(vm.state.value.existing.isNotEmpty())
    }

    /** The top bar, both rows and the page stacked into one picture (a dialog's own window is not captured as a whole). */
    private fun shoot(name: String) {
        val dir = System.getenv("SCANPRO_SHOTS") ?: return
        val parts = listOf("annotate_top_bar", "annotate_tools", "annotate_options", "annotate_page")
            .map { rule.onNodeWithTag(it).captureToImage().asAndroidBitmap() }
        val sheet = Bitmap.createBitmap(parts.maxOf { it.width }, parts.sumOf { it.height }, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(sheet)
        canvas.drawColor(Color.WHITE)
        var y = 0f
        for (part in parts) { canvas.drawBitmap(part, 0f, y, null); y += part.height }
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // ---- Mark up inside the Edit PDF screen

    private fun box(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.let { Rect(dp(it.left), dp(it.top), dp(it.right), dp(it.bottom)) }

    /** Back, the title with the how-to button right beside it, Undo, Redo, the page and Save in one row, nothing over anything. */
    private fun checkHosted(fontScale: Float) {
        val host = EditHost(
            bar = { undo -> EditModeBar(EditMode.MARK_UP, {}, undo.canUndo, undo.canRedo, undo.undo, undo.redo, canSave = true, onSave = {}, lead = undo.lead) },
            onClose = {}
        )
        val vm = show(fontScale, AnnotateTool.PEN, select = false, host = host)
        val label = "x$fontScale ${context.resources.configuration.locales[0]}"
        rule.onNodeWithText("1 / 1", useUnmergedTree = true).assertExists()
        val help = rule.onNodeWithContentDescription(context.getString(R.string.tool_demo_how_it_works)).fetchSemanticsNode().boundsInRoot
        val undo = box(UNDO_ACTION_TAG); val page = box(EDIT_PAGE_COUNTER_TAG); val save = box(EDIT_SAVE_TAG)
        assertTrue("how-to button $help before Undo $undo $label", dp(help.right) <= undo.left + 0.5f)
        if (rule.onAllNodesWithTag(EDIT_TITLE_TAG).fetchSemanticsNodes().isNotEmpty()) {
            val title = box(EDIT_TITLE_TAG)
            assertTrue("how-to button at ${dp(help.left)} right beside the title $title $label", dp(help.left) - title.right in -0.5f..14f)
        } else {
            // Room for neither size of it: the chosen mode right below names it instead. Never in English at the usual size.
            assertTrue("title left out $label", fontScale > 1f || context.resources.configuration.locales[0].language != "en")
            rule.onNodeWithTag("edit_mode_word_MARK_UP", useUnmergedTree = true).assertExists()
        }
        assertTrue("page $page between Redo and Save $save $label", page.left >= undo.right + 47f && page.right <= save.left + 0.5f && save.right <= 360.5f)
        assertEquals("no stylus button $label", 0, rule.onAllNodesWithTag("annotate_stylus").fetchSemanticsNodes().size)
        val area = box("annotate_page")
        println("MARK_UP_PAGE_DP $label ${area.height}")
        assertTrue("page area ${area.height} dp $label", area.height >= if (fontScale > 1f) 180f else 240f)
        assertTrue(vm.state.value.annotations.isEmpty())
    }
    @Config(qualifiers = "w360dp-h640dp-xxhdpi") @Test fun inEditPdf() = checkHosted(1f)
    @Config(qualifiers = "w360dp-h640dp-xxhdpi") @Test fun inEditPdfAtDoubleText() = checkHosted(2f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun inEditPdfInTamil() = checkHosted(1f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun inEditPdfInTamilAtDoubleText() = checkHosted(2f)

    /** Draws a short line on the page with a pointer of [toolType], through the editor's window. */
    private fun draw(toolType: Int) {
        val node = rule.onNodeWithTag("annotate_page").fetchSemanticsNode()
        val view = (node.root as ViewRootForTest).view
        val at = node.boundsInRoot
        val start = SystemClock.uptimeMillis()
        fun send(action: Int, step: Int) = rule.runOnUiThread {
            val finger = MotionEvent.PointerProperties().apply { id = 0; this.toolType = toolType }
            val where = MotionEvent.PointerCoords().apply { x = at.left + at.width * (0.3f + 0.04f * step); y = at.top + at.height * 0.5f; pressure = 1f; size = 1f }
            val source = if (toolType == MotionEvent.TOOL_TYPE_STYLUS) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN
            val event = MotionEvent.obtain(start, start + step * 16L, action, 1, arrayOf(finger), arrayOf(where), 0, 0, 1f, 1f, 1, 0, source, 0)
            view.dispatchTouchEvent(event); event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, 0)
        for (i in 1..8) send(MotionEvent.ACTION_MOVE, i)
        send(MotionEvent.ACTION_UP, 8)
        rule.waitForIdle()
    }

    @Test fun drawingWithTheStylusOnlyIsOfferedOnceAStylusHasDrawn() {
        val vm = show(1f, AnnotateTool.PEN, select = false)
        draw(MotionEvent.TOOL_TYPE_FINGER)
        assertEquals("a finger draws", 1, vm.state.value.annotations.size)
        assertEquals(0, rule.onAllNodesWithTag("annotate_stylus").fetchSemanticsNodes().size)
        draw(MotionEvent.TOOL_TYPE_STYLUS)
        assertEquals(2, vm.state.value.annotations.size)
        rule.onNodeWithTag("annotate_stylus").performClick()
        rule.waitForIdle()
        assertTrue(vm.state.value.stylusOnly)
        draw(MotionEvent.TOOL_TYPE_FINGER)
        assertEquals("a finger no longer draws", 2, vm.state.value.annotations.size)
        draw(MotionEvent.TOOL_TYPE_STYLUS)
        assertEquals(3, vm.state.value.annotations.size)
    }

    @Test fun penToolAt360dp() = check(1f, AnnotateTool.PEN, select = false, name = "annot_pen")
    @Test fun penToolAt360dpAtDoubleText() = check(2f, AnnotateTool.PEN, select = false, name = "annot_pen")
    @Test fun textBoxToolAt360dp() = check(1f, AnnotateTool.TEXTBOX, select = false, name = "annot_textbox")
    @Test fun textBoxToolAt360dpAtDoubleText() = check(2f, AnnotateTool.TEXTBOX, select = false, name = "annot_textbox")
    @Test fun aSelectedFileAnnotationAt360dp() = check(1f, AnnotateTool.SELECT, select = true, name = "annot_selected")
    @Test fun aSelectedFileAnnotationAt360dpAtDoubleText() = check(2f, AnnotateTool.SELECT, select = true, name = "annot_selected")
    @Config(qualifiers = "ta-w360dp-h800dp-xxhdpi") @Test fun penToolAt360dpInTamil() = check(1f, AnnotateTool.PEN, select = false, name = "annot_pen_ta")
    @Config(qualifiers = "ta-w360dp-h800dp-xxhdpi") @Test fun penToolAt360dpInTamilAtDoubleText() = check(2f, AnnotateTool.PEN, select = false, name = "annot_pen_ta")
    @Config(qualifiers = "ta-w360dp-h800dp-xxhdpi") @Test fun textBoxToolAt360dpInTamilAtDoubleText() = check(2f, AnnotateTool.TEXTBOX, select = false, name = "annot_textbox_ta")
    @Config(qualifiers = "ta-w360dp-h800dp-xxhdpi") @Test fun aSelectedFileAnnotationAt360dpInTamil() = check(1f, AnnotateTool.SELECT, select = true, name = "annot_selected_ta")
    @Config(qualifiers = "ta-w360dp-h800dp-xxhdpi") @Test fun aSelectedFileAnnotationAt360dpInTamilAtDoubleText() = check(2f, AnnotateTool.SELECT, select = true, name = "annot_selected_ta")
}
