package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.PdfTextEditor.ListStyle
import com.example.scanpro.imaging.doc.ColumnBand
import com.example.scanpro.imaging.doc.DocAlign
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocPage
import com.example.scanpro.imaging.doc.DocRect
import com.example.scanpro.imaging.doc.PageKind
import com.example.scanpro.imaging.doc.TextBlock
import com.example.scanpro.imaging.doc.textBlock
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * Review fixes on the field of the Word-like screen: a touch in a list item counts the marker out and lands on the letter
 * touched; a block whose paragraphs are aligned differently shows each in its own alignment, with no empty lines added;
 * typing never cuts an emoji in two; the kept steps are read off the main thread and are gone for good once cleared.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class DocFieldDisplayTest {
    @get:Rule val rule = createComposeRule()

    /** The app does this as it starts; without it the PDF fonts fail to load for every later test of the same process. */
    @org.junit.Before fun pdfFonts() = com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val scale = 360f * 3f / 595f
    private val density = Density(3f, 1f)

    private fun block(paragraphs: List<Pair<String, (com.example.scanpro.imaging.doc.DocParagraph) -> com.example.scanpro.imaging.doc.DocParagraph>>): TextBlock {
        val region = DocRect(72f, 100f, 372f, 100f + 14.4f * paragraphs.size)
        return TextBlock(
            1, region, 0, 1,
            paragraphs.mapIndexed { i, (text, change) -> change(DocEditTestKit.paragraph(text, DocRect(72f, 100f + 14.4f * i, 372f, 114.4f + 14.4f * i), 111f + 14.4f * i)) },
            band = DocRect(72f, 72f, 523f, 770f), sourceSpans = listOf(1), baseline = 111f, lastBaseline = 111f + 14.4f * (paragraphs.size - 1)
        )
    }

    private fun vmOf(block: TextBlock) = DocEditViewModel().also {
        it.begin("file:///a.pdf")
        it.loaded(DocModel(listOf(DocPage(0, 595f, 842f, 0, PageKind.VECTOR, blocks = listOf(block), fixed = emptyList(), columns = listOf(ColumnBand(72f, 523f, 72f, 770f))))))
    }

    private fun show(vm: DocEditViewModel) {
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides density) {
                ScanProTheme { DocEditScreen(uri = Uri.parse("file:///a.pdf"), vm = vm, host = DocEditTestKit.host, onMoveLine = {}, source = DocEditTestKit.FakePages()) }
            }
        }
        rule.waitForIdle()
    }

    private fun measure(block: TextBlock): TextLayoutResult {
        val width = (block.region.width * scale).toInt()
        return TextMeasurer(createFontFamilyResolver(context), density, LayoutDirection.Ltr)
            .measure(docDisplay(block, scale, density).first, docTextStyle(block, scale, density), constraints = Constraints(minWidth = width, maxWidth = width))
    }

    private fun tap(block: TextBlock, x: Float, y: Float) =
        rule.onNodeWithTag(DOC_PAGE_TAG + 0).performTouchInput { click(Offset(block.region.left * scale + x, block.region.top * scale + y)) }

    private val list = block(listOf(
        "First item" to { p -> p.copy(list = ListStyle.BULLET, listMarker = "•") },
        "Second item" to { p -> p.copy(list = ListStyle.NUMBER, listMarker = "12.") }
    ))

    @Test fun anOffsetInTheShownTextCountsTheMarkersOut() {
        val markers = docMarkers(list)
        assertEquals(listOf(0 to "• ", 11 to "12. "), markers)
        assertEquals("• First item\n12. Second item", docDisplayText(list.text, markers))
        val n = list.text.length
        // On or just after a marker: the start of its item. Past it: the letter itself.
        assertEquals(0, docModelOffset(markers, 0, n)); assertEquals(0, docModelOffset(markers, 1, n)); assertEquals(0, docModelOffset(markers, 2, n))
        assertEquals(1, docModelOffset(markers, 3, n)); assertEquals(10, docModelOffset(markers, 12, n))
        assertEquals(11, docModelOffset(markers, 13, n)); assertEquals(11, docModelOffset(markers, 15, n)); assertEquals(11, docModelOffset(markers, 17, n))
        assertEquals(12, docModelOffset(markers, 18, n)); assertEquals(n, docModelOffset(markers, 28, n)); assertEquals(n, docModelOffset(markers, 99, n))
        assertEquals(5, docModelOffset(emptyList(), 5, n))
    }

    @Test fun aTapInAListItemLandsOnTheLetterTouched() {
        val vm = vmOf(list)
        show(vm)
        val layout = measure(list)
        // Just right of the gap before the "t" of "item" on the first line (shown offset 9, the block's offset 7).
        tap(list, layout.getHorizontalPosition(9, true) + 1f, layout.getLineTop(0) + 6f)
        assertEquals(7, vm.focus!!.field.selection.start)
        // The same on the second item, whose marker is longer: before the "c" of "Second" (shown 13 + 4 + 2, the block's 13).
        tap(list, layout.getHorizontalPosition(19, true) + 1f, layout.getLineTop(1) + 6f)
        assertEquals(13, vm.focus!!.field.selection.start)
        // On the marker itself: the start of the item.
        tap(list, 1f, layout.getLineTop(1) + 6f)
        assertEquals(11, vm.focus!!.field.selection.start)
    }

    @Test fun aFirstTapAtTheFarEndOfAParagraphInItsOwnAlignmentIsTheEndOfThatParagraph() {
        val vm = vmOf(mixed)
        show(vm)
        val layout = measure(mixed)
        tap(mixed, mixed.region.width * scale - 2f, layout.getLineTop(0) + 6f)
        assertEquals(8, vm.focus!!.field.selection.start)
    }

    private val mixed = block(listOf("Left one" to { p -> p }, "Right" to { p -> p.copy(align = DocAlign.RIGHT) }, "Middle" to { p -> p.copy(align = DocAlign.CENTRE) }))

    @Test fun paragraphRangesHoldTheirNewLineAndOnlyTheLastLetterStaysAReaLNewLine() {
        val aligns = listOf(DocAlign.LEFT, DocAlign.RIGHT)
        assertEquals(emptyList<Any>(), docAlignRanges("ab\ncd", listOf(DocAlign.LEFT, DocAlign.LEFT)))
        assertEquals(listOf(Triple(0, 3, DocAlign.LEFT), Triple(3, 5, DocAlign.RIGHT)), docAlignRanges("ab\ncd", aligns))
        assertEquals(listOf(2), docBreaks("ab\ncd", docAlignRanges("ab\ncd", aligns)))
        // A new line just typed at the end: its empty line must stay, so it is not shown as a break.
        assertEquals(listOf(Triple(0, 3, DocAlign.LEFT), Triple(3, 6, DocAlign.RIGHT)), docAlignRanges("ab\ncd\n", aligns))
        assertEquals(listOf(2), docBreaks("ab\ncd\n", docAlignRanges("ab\ncd\n", aligns)))
        assertEquals(listOf(Triple(0, 3, DocAlign.LEFT)), docAlignRanges("ab\n", aligns))
        assertEquals(emptyList<Int>(), docBreaks("ab\n", docAlignRanges("ab\n", aligns)))
    }

    @Test fun eachParagraphIsShownInItsOwnAlignmentWithNoEmptyLinesAdded() {
        val vm = vmOf(mixed)
        show(vm)
        vm.focusBlock(0, 1, 0)
        rule.waitForIdle()
        val results = ArrayList<TextLayoutResult>()
        rule.runOnIdle { rule.onNodeWithTag(DOC_FIELD_TAG).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results) }
        val field = results.single()
        val width = mixed.region.width * scale
        assertEquals(3, field.lineCount)
        assertTrue("left ${field.getLineLeft(0)}", field.getLineLeft(0) < 2f)
        assertTrue("right ${field.getLineRight(1)} of $width", field.getLineRight(1) > width - 3f && field.getLineLeft(1) > width / 2f)
        val gap = field.getLineLeft(2) - (width - field.getLineRight(2))
        assertTrue("centred, gap $gap", field.getLineLeft(2) > width / 4f && kotlin.math.abs(gap) < 3f)
        // The touch is placed with the same layout: just left of the right-aligned word is the start of its paragraph.
        val layout = measure(mixed)
        assertEquals(3, layout.lineCount)
        tap(mixed, layout.getLineLeft(1) - 12f, layout.getLineTop(1) + 6f)
        assertEquals(9, vm.focus!!.field.selection.start)
        // The block is in hand now, so the field itself takes the touch: the far end of a line is the end of its
        // paragraph, not the start of the next one.
        rule.mainClock.advanceTimeBy(1_000)
        tap(mixed, width - 2f, layout.getLineTop(1) + 6f)
        rule.waitForIdle()
        assertEquals(14, vm.focus!!.field.selection.start)
        // Typing still goes into the block's text as it is, new lines and all.
        assertEquals("Left one\nRight\nMiddle", vm.model!!.textBlock(0, 1)!!.text)
    }

    @Test fun typingAStyledLetterOverAnEmojiNeverCutsItInTwo() {
        val p = DocEditTestKit.paragraph("a\uD83D\uDE00b", DocRect(0f, 0f, 100f, 14f), 11f)
        val out = RichText.edit(listOf(p), "a\uD83D\uDE01b", DocEditTestKit.body.copy(bold = true)).single()
        assertEquals("a\uD83D\uDE01b", out.text)
        assertTrue(out.runs.none { it.text.first().isLowSurrogate() || it.text.last().isHighSurrogate() })
        assertEquals(listOf("a", "\uD83D\uDE01", "b"), out.runs.map { it.text })
    }

    @Test fun theKeptStepsAreReadOffTheMainThreadAndClearedForGood() {
        val file = File.createTempFile("docstate", ".json")
        val first = DocEditViewModel().also { it.begin("file:///a.pdf", file); it.loaded(DocEditTestKit.model()) }
        first.typed(0, 1, "One")
        fun waitFor(what: String, done: () -> Boolean) {
            val until = System.currentTimeMillis() + 10_000
            while (!done()) { check(System.currentTimeMillis() < until) { what }; ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        }
        waitFor("state file not written") { runCatching { org.json.JSONObject(file.readText()).getString("source") }.getOrNull() == "file:///a.pdf" }
        assertFalse(File(file.path + ".part").exists())
        val second = DocEditViewModel().also { it.begin("file:///a.pdf", file) }
        runBlocking { second.load(DocEditTestKit.model()) }
        assertEquals("One", second.model!!.textBlock(0, 1)!!.text)
        assertTrue(second.canUndo)
        // Clearing right after more typing: the write still on its way must not bring the file back.
        repeat(20) { second.typed(0, 1, "One $it") }
        second.clear()
        waitFor("state file not deleted") { !file.exists() }
        Thread.sleep(300); ShadowLooper.idleMainLooper()
        assertFalse(file.exists())
        assertFalse(File(file.path + ".part").exists())
    }
}
