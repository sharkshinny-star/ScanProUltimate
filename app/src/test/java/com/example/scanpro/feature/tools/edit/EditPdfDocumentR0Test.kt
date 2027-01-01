package com.example.scanpro.feature.tools.edit

import androidx.compose.ui.test.performTouchInput
import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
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
 * Edit PDF, round R0: the page shows no per-word boxes (nothing at rest, one outline for the selected paragraph), no pill
 * over the page, and a tap selects the whole paragraph and opens all of its words.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class EditPdfDocumentR0Test {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private val lines = (0 until 12).map { i ->
        PageBox(EditTarget(0, i, 0), 72f, 100f + i * 16f, 400f, 112f + i * 16f, changed = false, text = "word $i")
    }

    private fun show(selected: EditTarget?, outline: PageBox?, pages: Int = 4) {
        rule.setContent {
            ScanProTheme {
                val edit = PdfTextEditor.Edit(0, 0, "word 0", bold = false, italic = false, size = 12f)
                EditPdfWorkspace(
                    EditorState(
                        fileName = "a.pdf", pageIndex = 1, pageCount = pages,
                        page = Bitmap.createBitmap(60, 85, Bitmap.Config.ARGB_8888), pageSize = 595f to 842f,
                        boxes = lines, selected = selected, outline = outline,
                        current = if (selected != null) edit else null
                    ),
                    EditorCalls()
                )
            }
        }
        rule.waitForIdle()
    }

    @Test fun nothingIsOutlinedAtRestAndOneParagraphWhenSelected() {
        show(null, null)
        assertEquals(0, rule.onAllNodesWithTag("edit_outline").fetchSemanticsNodes().size)
        val state = EditorState("a.pdf", boxes = lines)
        assertEquals(0, state.outlineCount)
        val paragraph = PageBox(lines[2].target, 72f, 132f, 400f, 188f, changed = false)
        assertEquals(1, EditorState("a.pdf", boxes = lines, selected = lines[2].target, outline = paragraph).outlineCount)
    }

    @Test fun oneOutlineIsDrawnForTheSelectedParagraph() {
        val paragraph = PageBox(lines[2].target, 72f, 132f, 400f, 188f, changed = false)
        show(lines[2].target, paragraph)
        assertEquals(1, rule.onAllNodesWithTag("edit_outline").fetchSemanticsNodes().size)
    }

    /** F826 (owner, 2026-12-25): a paragraph, or text just typed, could not be dragged; only a line picked with a long press could. */
    @Test fun theSelectedParagraphIsDraggedByItsHandle() {
        var moved: PdfTextEditor.Edit? = null
        val edit = PdfTextEditor.Edit(0, 2, "word 2 word 3", bold = false, italic = false, size = 12f, joined = listOf(3, 4))
        rule.setContent {
            ScanProTheme {
                EditPdfWorkspace(
                    EditorState(
                        fileName = "a.pdf", pageIndex = 0, pageCount = 1, page = Bitmap.createBitmap(60, 85, Bitmap.Config.ARGB_8888), pageSize = 595f to 842f,
                        boxes = lines, selected = lines[2].target, outline = PageBox(lines[2].target, 72f, 132f, 400f, 188f, changed = false), current = edit
                    ),
                    EditorCalls(onChange = { change -> moved = change(edit) })
                )
            }
        }
        rule.waitForIdle()
        val page = rule.onNodeWithTag("edit_page").fetchSemanticsNode().boundsInRoot
        val handle = rule.onNodeWithTag("edit_move_handle").fetchSemanticsNode().boundsInRoot
        assertTrue("the handle $handle is a finger wide", handle.width >= 143f && handle.height >= 143f)
        assertTrue("and on the page $page", handle.left >= page.left - 1f && handle.right <= page.right + 1f)
        rule.onNodeWithTag("edit_move_handle").performTouchInput { down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(0f, 30f)) }; up() }
        rule.waitForIdle()
        val down = moved?.dy ?: 0f
        assertTrue("moved down by $down points", down > 60f)
        assertEquals("and not sideways", 0f, moved?.dx ?: 9f, 0.5f)
    }

    @Test fun noPillLiesInsideThePageAt360dp() {
        show(null, null)
        val page = rule.onNodeWithTag("edit_page").fetchSemanticsNode().boundsInRoot
        for (tag in listOf("edit_page_counter", "edit_page_footer")) {
            val box: Rect = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertTrue("$tag $box overlaps the page $page", !box.overlaps(page))
        }
        // The old "Fit page" pill is gone.
        assertEquals(0, rule.onAllNodesWithText(context.getString(R.string.tools_edit_zoom_reset)).fetchSemanticsNodes().size)
        // The page is as wide as the screen less its margins.
        assertTrue("page width ${page.width}", page.width >= 360f * 3f - 8f * 3f * 2f - 2f)
    }

    private fun pdf(): File {
        val file = File(context.cacheDir, "r0_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4); doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 20f); cs.newLineAtOffset(72f, 780f); cs.showText("Heading"); cs.endText()
                listOf("Alpha line one", "Beta line two", "Gamma line three").forEachIndexed { i, t ->
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f - i * 15f); cs.showText(t); cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    /** A tap on the middle line of a three-line paragraph (real PDF, real line extraction) opens all three lines' words as one block. */
    @Test fun aTapSelectsTheWholeParagraphsText() {
        kotlinx.coroutines.runBlocking {
            com.example.scanpro.imaging.PdfTextEditSession.open(context, Uri.fromFile(pdf())).use { session ->
                val spans = session.spans(0)
                val boxes = spans.map { PageBox(EditTarget(0, it.index, 0), it.left, it.top, it.right, it.bottom, changed = false, text = it.text) }
                // About 152 pt from the top is the middle line (baseline 685 pt up an A4 page); 110 pt across.
                val hit = pickBox(boxes, 110f, 152f, 8f, 48f, 24f)!!
                assertEquals("Beta line two", spans.first { it.index == hit.index }.text)
                val block = tappedBlock(spans, hit, emptyList())!!
                assertEquals("Alpha line one Beta line two Gamma line three", block.text)
                assertEquals(2, block.joined.size)
                // The heading is its own paragraph: a tap on it opens just the line.
                val heading = spans.first { it.text == "Heading" }
                assertEquals(null, tappedBlock(spans, EditTarget(0, heading.index, 0), emptyList()))
                // Added text is never a paragraph block.
                assertEquals(null, tappedBlock(spans, EditTarget(0, PdfTextEditor.NEW, 3), emptyList()))
            }
        }
    }
}
