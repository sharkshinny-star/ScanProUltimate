package com.example.scanpro.feature.tools

import com.example.scanpro.R
import com.example.scanpro.feature.tools.edit.labelRes
import com.example.scanpro.feature.tools.edit.target
import com.example.scanpro.imaging.RoomMode
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.unit.Density
import com.example.scanpro.feature.tools.pages.PageNumbersPdfDialog
import com.example.scanpro.feature.tools.pages.SplitDialog
import com.example.scanpro.feature.tools.redact.RedactDialog
import androidx.compose.ui.test.assert
import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.BatesConfig
import com.example.scanpro.imaging.PageNumbersConfig
import com.example.scanpro.imaging.SplitMode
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
 * E9, E10, N11 on a small phone: the new controls on the Split, Redact and Page numbers pages are rendered with real
 * PDFs, their fields focused, and their sizes checked (one line of field, rows of at least a tap target, the page's
 * button still on screen), then the choice is followed through to what the tool is asked to do.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class AdvancedToolPagesLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun pdf(lines: List<String>, pages: Int = 3, footer: String? = null): Uri {
        val file = File(context.cacheDir, "advanced_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            repeat(pages) {
                val page = PDPage(PDRectangle.A4); doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f)
                    lines.forEach { line -> cs.showText(line); cs.newLineAtOffset(0f, -16f) }
                    cs.endText()
                    if (footer != null) {
                        cs.beginText(); cs.newLineAtOffset(72f, 40f); cs.showText(footer); cs.endText()
                    }
                }
            }
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    private fun waitForText(text: String) {
        rule.waitUntil(15_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitUntilEnabled(node: SemanticsNodeInteraction) {
        rule.waitUntil(15_000) { runCatching { node.assertIsEnabled() }.isSuccess }
    }

    /** The page's button (the title above can carry the same words). */
    private fun button(label: String) = rule.onNode(hasText(label) and hasClickAction())

    private fun heightDp(node: SemanticsNodeInteraction): Float = node.fetchSemanticsNode().boundsInRoot.height / rule.density.density

    private fun assertOnScreen(node: SemanticsNodeInteraction) {
        node.assertIsDisplayed()
        val bottom = node.fetchSemanticsNode().boundsInRoot.bottom / rule.density.density
        assertTrue("bottom at $bottom dp", bottom <= 640.5f)
    }

    /** Robolectric's PDF renderer gives no page count; Split needs to know there are three. */
    @Test @Config(shadows = [ThreePagePdfRenderer::class]) fun splitBySizeTakesAMegabyteLimit() {
        val uri = pdf(listOf("Body text"))
        var asked: Pair<SplitMode, Long>? = null
        rule.setContent { MaterialTheme { SplitDialog(uri, onDismiss = {}, onConfirm = { mode, _, _, bytes, _ -> asked = mode to bytes }) } }
        waitForText("By file size")
        rule.onNodeWithText("By file size").performScrollTo().performClick()
        waitForText("Largest file size (MB)")
        val field = rule.onNode(hasSetTextAction())
        field.performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue("size field ${heightDp(field)} dp", heightDp(field) in 48f..96f)
        // A04: the email advice sits under the field, wrapped inside the screen.
        val email = rule.onNodeWithText("For email, choose about three quarters of the limit", substring = true)
        email.performScrollTo()
        assertOnScreen(email)
        assertOnScreen(button("Split PDF"))
        // A limit far under the file's size: the page then promises several parts and the button runs it.
        field.performTextReplacement("0.0005")
        rule.waitForIdle()
        waitUntilEnabled(button("Split PDF"))
        button("Split PDF").performClick()
        assertEquals(SplitMode.BY_SIZE to 500L, asked)
    }

    @Test fun redactFindsPersonalDetailsAndAddsTheTickedOnes() {
        val uri = pdf(listOf("Call 9876543210 today", "Mail jane@example.com"), pages = 1)
        var terms: List<String>? = null
        rule.setContent { MaterialTheme { RedactDialog(uri, onDismiss = {}, onConfirm = { words, _, _, _ -> terms = words }) } }
        waitForText("Find personal details")
        rule.onNodeWithText("Find personal details").performScrollTo().performClick()
        waitForText("Phone numbers")
        val row = rule.onNodeWithText("9876543210")
        assertTrue("row ${heightDp(row)} dp", heightDp(row) <= 120f)
        rule.onNodeWithText("jane@example.com").assertExists()
        rule.onNodeWithText("Add 2 to the list").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and hasText("9876543210", substring = true)).assertExists()
        // The words are counted like typed ones; once found, Redact runs with both.
        rule.waitUntil(15_000) { runCatching { button("Redact").assertIsEnabled() }.isSuccess }
        assertOnScreen(button("Redact"))
        button("Redact").performClick()
        assertEquals(listOf("jane@example.com", "9876543210").sorted(), terms?.sorted())
    }

    /** B01: whole words by default, with a switch; the pages with matches are listed in a row of fixed height. */
    @Test fun redactCountsWholeWordsAndListsTheMatchedPages() {
        val uri = pdf(listOf("Ann sent the Annual report"), pages = 2)
        var asked: Triple<List<String>, Boolean, Boolean>? = null
        rule.setContent { MaterialTheme { RedactDialog(uri, onDismiss = {}, onConfirm = { words, case, whole, _ -> asked = Triple(words, case, whole) }) } }
        waitForText("Words to black out")
        val field = rule.onNode(hasSetTextAction())
        field.performScrollTo().performTextReplacement("Ann")
        // One whole-word "Ann" on each of the two pages, not the "Ann" of "Annual".
        waitForText("Ann · 2")
        val strip = rule.onNodeWithTag("redact_matched_pages")
        strip.performScrollTo()
        assertEquals(130f, heightDp(strip), 0.5f)
        rule.onNodeWithText("2 pages with matches").assertExists()
        // T55-07: the two "Ann" of "Annual" stay readable, and the page says so before anything is blacked out.
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("redact_left_out").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("2 more matches inside longer words", substring = true).assertExists()
        // T54-14/15: the notice names the switch by its label and TalkBack announces it (a polite live region).
        rule.onNodeWithText("Turn off Whole words only to black them out too.", substring = true).assertExists()
        rule.onNodeWithTag("redact_left_out").assert(
            androidx.compose.ui.test.SemanticsMatcher.expectValue(
                androidx.compose.ui.semantics.SemanticsProperties.LiveRegion, androidx.compose.ui.semantics.LiveRegionMode.Polite
            )
        )
        rule.onNodeWithTag("redact_whole_words").performScrollTo().performClick()
        waitForText("Ann · 4")
        rule.onNodeWithTag("redact_left_out").assertDoesNotExist()
        rule.onNodeWithText("Annual", substring = true).assertExists()
        rule.waitUntil(15_000) { runCatching { button("Redact").assertIsEnabled() }.isSuccess }
        button("Redact").performClick()
        assertEquals(Triple(listOf("Ann"), false, false), asked)
    }

    @Test @Config(shadows = [ThreePagePdfRenderer::class]) fun batesFieldsStayOneLineAndReachTheConfig() {
        val uri = pdf(listOf("Body text"))
        var asked: PageNumbersConfig? = null
        rule.setContent { MaterialTheme { PageNumbersPdfDialog(uri, onDismiss = {}, onConfirm = { asked = it }, reviewFirst = false) } }
        waitForText("Bates number")
        rule.onNodeWithText("Bates number").performScrollTo().performClick()
        rule.waitForIdle()
        val prefix = rule.onNodeWithTag("bates_prefix")
        prefix.performScrollTo().performClick()
        prefix.performTextReplacement("ACME é名")
        rule.waitForIdle()
        assertTrue("prefix field ${heightDp(prefix)} dp", heightDp(prefix) in 48f..80f)
        assertTrue("start field", heightDp(rule.onNodeWithTag("bates_start")) in 48f..80f)
        // What the PDF fonts cannot write is dropped as it is typed; the close-up shows the stamp.
        waitForText("ACME 000001")
        waitUntilEnabled(button("Add page numbers"))
        assertOnScreen(button("Add page numbers"))
        button("Add page numbers").performClick()
        assertEquals(BatesConfig("ACME ", 1, 6), asked?.bates)
    }

    /** A08: with the cover skipped, "Count the cover" chooses whether the second page is 2 or 1. */
    @Test @Config(shadows = [ThreePagePdfRenderer::class]) fun coverCanBeLeftOutOfTheCount() {
        val uri = pdf(listOf("Body text"))
        var asked: PageNumbersConfig? = null
        rule.setContent { MaterialTheme { PageNumbersPdfDialog(uri, onDismiss = {}, onConfirm = { asked = it }, reviewFirst = false) } }
        waitForText("More options")
        rule.onNodeWithText("More options").performScrollTo().performClick()
        waitForText("Skip first page (cover)")
        rule.onNodeWithText("Skip first page (cover)").performScrollTo().performClick()
        waitForText("Count the cover")
        val count = rule.onNodeWithText("Count the cover")
        count.performScrollTo().performClick()
        waitForText("The second page is number 1")
        val hint = rule.onNodeWithText("The second page is number 1")
        hint.performScrollTo()
        assertOnScreen(hint)
        assertTrue("row ${heightDp(count)} dp", heightDp(count) in 16f..80f)
        waitUntilEnabled(button("Add page numbers"))
        assertOnScreen(button("Add page numbers"))
        button("Add page numbers").performClick()
        assertEquals(true, asked?.skipFirstPage)
        assertEquals(false, asked?.countCover)
    }

    /** R346: the set-up page says the pages will be made smaller, and "Overlay" refuses it, this time and the next. */
    @Test @Config(shadows = [ThreePagePdfRenderer::class]) fun pageNumbersSayTheyMakeRoomAndCanBeToldNotTo() {
        // The footer line sits 40 pt above the bottom edge, where the number goes.
        val uri = pdf(listOf("Body text"), footer = "Form 12B, not to be reduced")
        var asked: PageNumbersConfig? = null
        var opening by mutableStateOf(1)
        rule.setContent {
            MaterialTheme { key(opening) { PageNumbersPdfDialog(uri, onDismiss = {}, onConfirm = { asked = it }, reviewFirst = false) } }
        }
        waitForText("smaller to make room")
        val notice = rule.onNodeWithText("smaller to make room", substring = true)
        notice.performScrollTo()
        assertOnScreen(notice)
        assertTrue("notice ${heightDp(notice)} dp", heightDp(notice) in 12f..60f)
        rule.onNodeWithText("More options").performScrollTo().performClick()
        waitForText("Overlay")
        rule.onNode(hasText("Auto") and hasClickAction()).assertIsSelected()
        rule.onNode(hasText("Overlay") and hasClickAction()).performScrollTo().performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithText("smaller to make room", substring = true).fetchSemanticsNodes().isEmpty() }
        waitUntilEnabled(button("Add page numbers"))
        button("Add page numbers").performClick()
        assertEquals(RoomMode.OVERLAY, asked?.roomMode)

        opening = 2
        rule.waitForIdle()
        // Folded, the row still says what is chosen inside.
        waitForText("Overlay")
        rule.onNodeWithText("More options").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNode(hasText("Overlay") and hasClickAction()).performScrollTo().assertIsSelected()
    }

    /** The same row on a narrow phone in Tamil with the largest text: every choice inside the screen, one line each. */
    @Test @Config(shadows = [ThreePagePdfRenderer::class], qualifiers = "ta-w360dp-h640dp-xxhdpi") fun makeRoomChoicesFitInTamilWithLargeText() {
        val uri = pdf(listOf("Body text"))
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                MaterialTheme { PageNumbersPdfDialog(uri, onDismiss = {}, onConfirm = {}, reviewFirst = false) }
            }
        }
        val more = context.getString(R.string.tools_more_options)
        waitForText(more)
        rule.onNodeWithText(more).performScrollTo().performClick()
        rule.waitForIdle()
        // Under a heading of its own: "Space for header and footer" made no sense here (F891).
        rule.onNodeWithText(context.getString(R.string.pn_room_section)).performScrollTo()
        for (mode in RoomMode.entries) {
            val chip = rule.onNode(hasText(context.getString(mode.labelRes)) and hasClickAction())
            chip.performScrollTo()
            assertOnScreen(chip)
            val bounds = chip.fetchSemanticsNode().boundsInRoot
            val left = bounds.left / rule.density.density
            val right = bounds.right / rule.density.density
            assertTrue("$mode chip from $left to $right dp", left >= 0f && right <= 360.5f)
            assertTrue("$mode chip ${heightDp(chip)} dp high", heightDp(chip) in 32f..96f)
        }
    }
}

/** Robolectric's PdfRenderer reports no pages for any file; the test PDFs have three. */
@org.robolectric.annotation.Implements(android.graphics.pdf.PdfRenderer::class)
class ThreePagePdfRenderer {
    @org.robolectric.annotation.Implementation
    fun getPageCount(): Int = 3
}
