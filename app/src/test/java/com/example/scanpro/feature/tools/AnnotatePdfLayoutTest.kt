package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.edit.ANNOTATE_COLOURS
import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.edit.AnnotatePdfEditor
import com.example.scanpro.feature.tools.edit.AnnotatePdfViewModel
import com.example.scanpro.feature.tools.edit.AnnotateTool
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

    private fun show(fontScale: Float, tool: AnnotateTool, select: Boolean): AnnotatePdfViewModel {
        val vm = AnnotatePdfViewModel(context, androidx.lifecycle.SavedStateHandle()).also { made += it }
        vm.open(Uri.fromFile(pdf()))
        vm.setTool(tool)
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                MaterialTheme { AnnotatePdfEditor(vm, onDismiss = {}, onConfirm = { _, _ -> }, images = whitePages) }
            }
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
        assertEquals("options row height $label", 48f, dp(options.height), 0.6f)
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
            results.forEach { assertTrue("tool label cut off $label: ${it.layoutInput.text} lines=${it.lineCount}", it.lineCount <= 2 && !it.isLineEllipsized(it.lineCount - 1) && it.getLineEnd(it.lineCount - 1, visibleEnd = false) == it.layoutInput.text.length) }
        }
        val hint = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
        rule.onNodeWithTag("annotate_hint").fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)!!.action!!(hint)
        assertTrue("hint cut off $label: ${hint[0].lineCount} lines", hint[0].lineCount <= 4 && !hint[0].isLineEllipsized(hint[0].lineCount - 1))
        if (tool == AnnotateTool.SELECT) assertTrue("select hint wraps $label", hint[0].lineCount in 2..4)
        // The stylus switch is a 48 dp target inside the top bar.
        val stylus = rule.onNodeWithTag("annotate_stylus").fetchSemanticsNode().boundsInRoot
        assertEquals("stylus width $label", 48f, dp(stylus.width), 0.6f)
        assertEquals("stylus height $label", 48f, dp(stylus.height), 0.6f)
        assertTrue("stylus inside the width $label: $stylus", stylus.left >= 0f && dp(stylus.right) <= 360.5f && stylus.bottom <= tools.top + 0.5f)
        if (select) {
            // With something selected, Delete is the first thing in the options row, on screen without scrolling.
            val delete = rule.onNodeWithTag("annotate_delete").fetchSemanticsNode().boundsInRoot
            assertTrue("Delete is on screen $label: $delete", delete.left >= 0f && dp(delete.right) <= 360.5f)
            assertEquals("Delete height $label", 48f, dp(delete.height), 0.6f)
        }
        if (tool == AnnotateTool.TEXTBOX) {
            // Text sizes are reachable and 48 dp each.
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
