package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.image.StraightenPagesEditor
import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.SyntheticPages
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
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
 * Straighten pages (N9): the screen rendered on a real three-page PDF at phone size. Page 1 has vector text, page 2
 * is a scan tilted 3°, page 3 one tilted 0.1°. The text page cannot be chosen, the 3° page is chosen by the 0.3° rule
 * and the 0.1° page is not; the rows, the rule switch and the list keep bounded sizes. Page pictures come from a
 * stand-in (PdfRenderer does not run under Robolectric); which pages have text is read with PDFBox.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class StraightenPagesEditorTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun pdf(): File {
        val file = File(context.cacheDir, "straighten_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            repeat(3) { doc.addPage(PDPage(PDRectangle.A4)) }
            PDPageContentStream(doc, doc.getPage(0)).use { cs ->
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f)
                cs.showText("A page typed on a computer, with real text that is already straight."); cs.endText()
            }
            doc.save(file)
        }
        return file
    }

    private val straight by lazy { SyntheticPages.textPage() }
    private val pictures = AnnotatePageImages { page, _ ->
        when (page) {
            1 -> straight.rotated(3.0).bitmap()
            2 -> straight.rotated(0.1).bitmap()
            else -> SyntheticPages.Page(1000, 1414).bitmap()
        }
    }

    private fun save(name: String) {
        // Only when a folder is given (SCANPRO_SHOTS): never into the source tree.
        val dir = System.getenv("SCANPRO_SHOTS") ?: return
        val bmp = rule.onNode(isDialog()).captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun boundsDp(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.let {
        val d = rule.density.density
        androidx.compose.ui.geometry.Rect(it.left / d, it.top / d, it.right / d, it.bottom / d)
    }

    @Test fun pagesAreMeasuredListedAndChosenByTheRule() {
        var saved: Map<Int, Float>? = null
        val uri = Uri.fromFile(pdf())
        rule.setContent { MaterialTheme { StraightenPagesEditor(uri, onDismiss = {}, onConfirm = { saved = it }, images = pictures) } }
        rule.waitUntil(60_000) { runCatching { rule.onNodeWithTag("straighten_row_2").fetchSemanticsNode() }.isSuccess }
        rule.waitForIdle()
        save("straighten_pages")

        rule.onNodeWithText("Skipped: it has real text", substring = true).assertExists()
        rule.onNodeWithText("Tilted 3.0°").assertExists()
        assertEquals(1, rule.onAllNodesWithText("Tilted 0.", substring = true).fetchSemanticsNodes().size + rule.onAllNodesWithText("Straight").fetchSemanticsNodes().size)

        // Sizes: the rule switch row, each page row and the list stay bounded and on screen.
        val auto = boundsDp("straighten_auto")
        assertEquals(56f, auto.height, 0.5f)
        for (i in 0..2) assertEquals(80f, boundsDp("straighten_row_$i").height, 0.5f)
        val list = boundsDp("straighten_list")
        val button = boundsDp("straighten_save")
        assertTrue("list $list below the switch", list.top >= auto.bottom - 0.5f)
        assertTrue("list $list above the button $button", list.bottom <= button.top + 0.5f)
        assertTrue("button on screen: $button", button.bottom <= 891f && button.height in 40f..60f)

        // The rule chooses only the 3° page; Save hands back its angle.
        rule.onNodeWithText("Straighten 1 page").performClick()
        assertEquals(setOf(1), saved!!.keys)
        assertEquals(3f, saved!![1]!!, 0.3f)

        // Choosing the 0.1° page by hand adds it; the text page cannot be chosen.
        rule.onAllNodes(isToggleable().and(hasAnyAncestor(hasTestTag("straighten_row_2"))))[0].performClick()
        rule.onNodeWithText("Straighten 2 pages").performClick()
        assertEquals(setOf(1, 2), saved!!.keys)

        // Turning the rule off clears the choices.
        rule.onNodeWithTag("straighten_auto").performClick()
        rule.onNodeWithTag("straighten_save").assertTextContains("Straighten pages")
    }

    /** E07: Close after changing the choices asks first; with the defaults untouched it just closes. */
    @Test fun closeAfterChangingChoicesAsks() {
        var dismissed = 0
        val uri = Uri.fromFile(pdf())
        rule.setContent { MaterialTheme { StraightenPagesEditor(uri, onDismiss = { dismissed++ }, onConfirm = {}, images = pictures) } }
        rule.waitUntil(60_000) { runCatching { rule.onNodeWithTag("straighten_row_2").fetchSemanticsNode() }.isSuccess }
        rule.waitForIdle()
        rule.onAllNodes(isToggleable().and(hasAnyAncestor(hasTestTag("straighten_row_2"))))[0].performClick()
        rule.onNodeWithContentDescription("Close").performClick()
        rule.onNodeWithText("Save your changes?").assertExists()
        assertEquals(0, dismissed)
        rule.onNodeWithText("Leave without saving").performClick()
        assertEquals(1, dismissed)
    }
}

