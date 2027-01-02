package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.doc.DocExtractor
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocSaver
import com.example.scanpro.imaging.doc.OwnFontPdfs
import com.example.scanpro.imaging.doc.TextBlock
import com.example.scanpro.imaging.doc.edited
import com.example.scanpro.imaging.doc.withBlock
import com.example.scanpro.imaging.doc.withText
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import kotlinx.coroutines.runBlocking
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
 * Text pushed past the foot of a page is on the next page in the editor too (F1002), and a font whose file has no letter widths is
 * drawn, selected and made larger as the save has it (F1001). Made-up words.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h1700dp-xxhdpi")
class DocMorePagesScreenTest {
    @get:Rule val rule = createComposeRule()
    private val context: Application = ApplicationProvider.getApplicationContext()
    private lateinit var file: File
    private lateinit var model: DocModel
    private lateinit var vm: DocEditViewModel
    private val scale = 360f * 3f / 595f

    private val words = listOf(
        "Notes for the village fair", "The tents go up on Friday before noon", "Bring ropes, pegs and two long ladders", "Tea is served beside the old well",
        "Chairs are stacked behind the hall", "The band plays from four until six", "Lost children wait at the red gate", "Dogs are welcome on a short lead",
        "The cake table closes at five", "Everybody helps to sweep the green", "Keys go back to the baker at night", "Thank you for lending a hand"
    )

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        val dir = File(context.cacheDir, "morepages").apply { deleteRecursively(); mkdirs() }
        // One line every 54 points: the last is near the foot of the page.
        file = OwnFontPdfs.page(File(dir, "fair.pdf"), words.mapIndexed { i, s -> 100f + 54f * i to s }, size = 14f, font = { OwnFontPdfs.widthless(context, it) })
        model = PDDocument.load(file).use { DocExtractor.extract(it) }
        vm = DocEditViewModel().also { it.begin("file:///a.pdf"); it.loaded(model) }
    }

    private fun show(fontScale: Float = 1f, recut: Boolean = true) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f, fontScale)) {
                ScanProTheme { DocEditScreen(uri = Uri.parse("file:///a.pdf"), vm = vm, host = DocEditTestKit.host, onMoveLine = {}, source = DocRenderedPages(context, file, recut = recut)) }
            }
        }
        settle()
    }
    private fun settle() { repeat(8) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(300); Thread.sleep(60) }; rule.waitForIdle() }
    private fun block(word: String): TextBlock = vm.model!!.pages[0].textBlocks.first { word in it.text }

    /** Presses Enter [times] before [word]. */
    private fun push(word: String, times: Int) {
        val b = block(word)
        val at = b.text.indexOf(word)
        rule.runOnIdle { vm.focusBlock(0, b.id, at) }
        settle()
        repeat(times) { i -> rule.runOnIdle { vm.focus!!.field.edit { replace(at + i, at + i, "\n"); selection = TextRange(at + i + 1) } }; rule.waitForIdle() }
        settle()
    }

    private val letters by lazy {
        DocScreenFonts(PDDocument.load(file), DocSaver.Options(), File(context.cacheDir, "livefonts").apply { mkdirs() }).let { f -> runBlocking { f.ready(model.pages[0])!! } }
    }
    private fun live() = DocPageLayout(vm.model!!.pages[0], model.pages[0], DocPicture(null), letters)
    private fun height() = rule.onNodeWithTag(DOC_PAGE_TAG + 0, useUnmergedTree = true).fetchSemanticsNode().size.height
    private fun picture(): Bitmap = rule.onNodeWithTag(DOC_PAGE_TAG + 0).captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
    private fun saved(): Pair<File, DocSaver.Report> = File(context.cacheDir, "fair_saved.pdf").let { it to DocSaver.saveTo(file, vm.model!!, it, DocSaver.Options(), model) }

    private fun ink(m: Bitmap, x: Int, y: Int) = m.getPixel(x, y).let { maxOf(255 - Color.red(it), 255 - Color.green(it), 255 - Color.blue(it)) > 110 }
    /** How much of the ink of [a] has none of [b]'s near it. */
    private fun stray(a: Bitmap, b: Bitmap): Float {
        var ink = 0; var stray = 0
        for (y in 4 until minOf(a.height, b.height) - 4) for (x in 4 until minOf(a.width, b.width) - 4) if (ink(a, x, y)) {
            ink++
            if ((-4..4).none { dy -> (-4..4).any { dx -> ink(b, x + dx, y + dy) } }) stray++
        }
        return stray / ink.coerceAtLeast(1).toFloat()
    }

    private fun assertSecondPageShown(fontScale: Float, recut: Boolean) {
        show(fontScale, recut)
        val one = height()
        assertTrue(rule.onAllNodes(hasText(" / 1", substring = true)).fetchSemanticsNodes().isNotEmpty())
        push("Tea is served", 12)
        rule.runOnIdle { vm.blur() }
        settle()
        val (out, report) = saved()
        assertEquals(listOf(1), report.newPages)
        val step = (842f + SHEET_GAP) * scale
        assertEquals("the second page is under the first", one + step, height().toFloat(), 3f)
        assertTrue("the counter says 2 pages", rule.onAllNodes(hasText(" / 2", substring = true)).fetchSemanticsNodes().isNotEmpty())
        // Each page on the screen is the page in the file.
        val seen = picture()
        for (sheet in 0..1) {
            val top = Math.round(sheet * step)
            val a = Bitmap.createBitmap(seen, 0, top, seen.width, minOf(one, seen.height - top))
            val b = DocRenderedPages.render(out, sheet, seen.width)
            assertTrue("page ${sheet + 1}: ${stray(a, b)} of the ink on the screen is not saved", stray(a, b) < 0.02f)
            assertTrue("page ${sheet + 1}: ${stray(b, a)} of the ink saved is not on the screen", stray(b, a) < 0.02f)
        }
        // The steps taken back: one page again.
        rule.runOnIdle { while (vm.canUndo) vm.undo() }
        settle()
        assertEquals(one, height())
        assertTrue(rule.onAllNodes(hasText(" / 1", substring = true)).fetchSemanticsNodes().isNotEmpty())
    }

    /** The blank room between the lines under it takes up what was put in: one page, and the screen has it as the file does (F1066). */
    @Test fun blankRoomUnderTheWordsIsUsedBeforeANewPage() {
        show(recut = false)
        val one = height()
        push("Tea is served", 9)
        rule.runOnIdle { vm.blur() }
        settle()
        val (out, report) = saved()
        assertEquals(emptyList<Int>(), report.newPages)
        assertEquals(one, height())
        val seen = picture(); val file = DocRenderedPages.render(out, 0, seen.width)
        assertTrue("${stray(seen, file)} on the screen only", stray(seen, file) < 0.02f)
        assertTrue("${stray(file, seen)} in the file only", stray(file, seen) < 0.02f)
    }

    @Test fun textPushedOffThePageIsOnTheNextOne() = assertSecondPageShown(1f, recut = true)
    @Test fun textPushedOffThePageIsOnTheNextOneBeforeThePictureComes() = assertSecondPageShown(1f, recut = false)
    @Test fun textPushedOffThePageIsOnTheNextOneAtTextSize2() = assertSecondPageShown(2f, recut = true)
    @Test @Config(qualifiers = "ta-w360dp-h1700dp-xxhdpi") fun textPushedOffThePageIsOnTheNextOneInTamil() = assertSecondPageShown(1f, recut = true)

    private fun layout(): TextLayoutResult {
        val out = ArrayList<TextLayoutResult>()
        rule.runOnIdle { rule.onNodeWithTag(DOC_FIELD_TAG).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(out) }
        return out.single()
    }
    private fun corner(): Offset = rule.onNodeWithTag(DOC_FIELD_TAG).fetchSemanticsNode().positionInRoot - rule.onNodeWithTag(DOC_PAGE_TAG + 0).fetchSemanticsNode().positionInRoot

    /** Where the field has each line of the text in hand: what the highlight, the cursor and the handles go by. */
    private fun assertFieldLiesOnTheWords() {
        val b = vm.model!!.pages[0].textBlocks.first { it.id == vm.focus!!.blockId }
        val l = layout()
        val at = corner()
        val lines = live().laid(b.id)!!.paragraphs
        var from = 0
        for (p in lines) for (line in p.lines) {
            val text = line.pieces.joinToString("") { it.text }.trim().ifEmpty { continue }
            val start = l.layoutInput.text.text.indexOf(text, from).also { assertTrue("\"$text\" is in the field", it >= 0) }
            from = start + text.length
            val n = l.getLineForOffset(start)
            val y = line.baseline * scale - at.y
            assertTrue("\"$text\" at $y is on ${l.getLineTop(n)}..${l.getLineBottom(n)}", y > l.getLineTop(n) && y < l.getLineBottom(n) + 1f)
            assertEquals("\"$text\": left", line.pieces.first().x * scale, at.x + l.getHorizontalPosition(start, true), 4f)
            assertEquals("\"$text\": right", line.pieces.last().let { it.x + it.width } * scale, at.x + l.getBoundingBox(from - 1).right, 8f)
        }
    }

    @Test fun theSelectionLiesOnTheWords() {
        show()
        val b = block("Tea is served")
        rule.runOnIdle { vm.focusBlock(0, b.id, b.text.indexOf("Tea")) }
        settle()
        assertFieldLiesOnTheWords()
    }

    @Test fun theSelectionLiesOnTheWordsOfTheNextPageToo() {
        show()
        push("Tea is served", 12)
        assertEquals(2, live().sheets)
        assertFieldLiesOnTheWords()
    }

    @Test fun lettersMadeLargerAreWhatIsSavedAndClearOfTheLineAbove() {
        show(recut = false)
        val b = block("Tea is served")
        val at = b.text.indexOf("Tea")
        rule.runOnIdle { vm.focusBlock(0, b.id, selection = TextRange(at, at + "Tea is served beside the old well".length)); vm.format(FormatOp.SizeTo(48f)) }
        settle()
        val lines = live().laid(block("Tea is served").id)!!.lines
        for ((a, c) in lines.zipWithNext()) assertTrue("${c.top} is over ${a.baseline}", c.top > a.baseline)
        rule.runOnIdle { vm.blur() }
        settle()
        val (out, _) = saved()
        val seen = picture().let { Bitmap.createBitmap(it, 0, 0, it.width, (842f * scale).toInt()) }
        val file = DocRenderedPages.render(out, 0, seen.width)
        assertTrue("${stray(seen, file)} on the screen only", stray(seen, file) < 0.02f)
        assertTrue("${stray(file, seen)} in the file only", stray(file, seen) < 0.02f)
    }

    /** On a phone's screen: the counter follows the pages made while typing, and going to one scrolls there. */
    @Test @Config(qualifiers = "w360dp-h640dp-xxhdpi") fun theCounterFollowsTheNewPage() {
        show()
        push("Tea is served", 12)
        rule.runOnIdle { vm.blur() }
        settle()
        rule.onNodeWithTag(DOC_LIST_TAG).performTouchInput { repeat(4) { swipeDown() } }
        settle()
        rule.onNodeWithText("1 / 2").assertExists()
        rule.onNodeWithTag(DOC_LIST_TAG).performTouchInput { repeat(4) { swipeUp() } }
        settle()
        rule.onNodeWithText("2 / 2").assertExists()
    }

    @Test fun columnsPushedOnToANewPageByTheTitleAreShownThere() {
        // Only the title over them is changed: the editor drew the first page alone, and the columns' last lines were not to be seen (F1084).
        val two = File(context.cacheDir, "morepages/two.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle(595f, 842f)).also { doc.addPage(it) }
            PDPageContentStream(doc, page).use { cs ->
                fun text(x: Float, base: Float, s: String, font: PDType1Font = PDType1Font.HELVETICA, size: Float = 11f) { cs.beginText(); cs.setFont(font, size); cs.newLineAtOffset(x, 842f - base); cs.showText(s); cs.endText() }
                text(60f, 80f, "Village news from the north bank and the south bank", PDType1Font.HELVETICA_BOLD, 18f)
                for ((x, word) in listOf(60f to "West", 320f to "East")) for (n in 0 until 47) text(x, 112f + 14f * n, "$word line $n of the long report")
            }
            doc.save(two)
        }
        val before = PDDocument.load(two).use { DocExtractor.extract(it) }
        val title = before.pages[0].textBlocks.first { "Village" in it.text }
        val now = before.withBlock(0, title.edited(title.paragraphs.map { it.withText(it.text + " and all that was said at the meeting on the first floor of the town hall".repeat(4)) }))
        val report = DocSaver.saveTo(two, now, File(context.cacheDir, "morepages/two_out.pdf"), original = before)
        assertEquals("the save puts a page in", listOf(1), report.newPages)
        val fonts = DocScreenFonts(PDDocument.load(two), DocSaver.Options(), File(context.cacheDir, "twofonts").apply { mkdirs() }).let { f -> runBlocking { f.ready(before.pages[0])!! } }
        val picture = DocPicture(null, now.pages[0].textBlocks.filter { it.dirty }.associateBy { it.id }, report.moved[0].orEmpty(), jumps = report.jumps[0].orEmpty())
        val live = DocPageLayout(now.pages[0], before.pages[0], picture, fonts)
        assertEquals("sheets on the screen", 2, live.sheets)
        for (word in listOf("West", "East")) {
            val last = now.pages[0].textBlocks.filter { word in it.text }.maxBy { it.region.bottom }
            val lines = live.laid(last.id)!!.lines
            assertTrue("$word's last line is at ${lines.last().baseline}, on the second sheet", lines.last().baseline > live.sheetStep && lines.last().baseline < live.height)
        }
    }
}
