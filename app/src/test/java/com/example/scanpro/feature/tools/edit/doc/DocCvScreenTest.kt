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
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.doc.DocCvFixtures
import com.example.scanpro.imaging.doc.DocExtractor
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocSaver
import com.example.scanpro.imaging.doc.TextBlock
import com.example.scanpro.imaging.doc.textBlock
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The editor over the made-up CVs of [DocCvFixtures]: putting the cursor in the text changes nothing on the page, the field's
 * letters lie on the page's, and what typing shows is what the save puts there.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class DocCvScreenTest internal constructor(private val spec: DocCvFixtures.Spec) {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun all() = DocCvFixtures.ALL.map { arrayOf<Any>(it) }
    }

    @get:Rule val rule = createComposeRule()
    private val context: Application = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private lateinit var cv: DocCvFixtures.Cv
    private lateinit var model: DocModel
    private lateinit var vm: DocEditViewModel
    private val scale = 360f * 3f / DocCvFixtures.W

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "cvscreen_$spec").apply { deleteRecursively(); mkdirs() }
        cv = DocCvFixtures.build(dir, spec)
        model = PDDocument.load(cv.file).use { DocExtractor.extract(it) }
        vm = DocEditViewModel().also { it.begin("file:///a.pdf"); it.loaded(model) }
    }

    private fun show(fontScale: Float = 1f, recut: Boolean = false) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f, fontScale)) {
                ScanProTheme { DocEditScreen(uri = Uri.parse("file:///a.pdf"), vm = vm, host = DocEditTestKit.host, onMoveLine = {}, source = DocRenderedPages(context, cv.file, recut = recut)) }
            }
        }
        settle()
    }

    /** The page's picture, its fonts and the re-cut page come from other threads. */
    private fun settle() { repeat(6) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(300); Thread.sleep(60) }; rule.waitForIdle() }

    private fun page(): Bitmap = rule.onNodeWithTag(DOC_PAGE_TAG + 0).captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
    private fun block(word: String): TextBlock = vm.model!!.pages[0].textBlocks.first { b -> b.paragraphs.any { word in it.text } }
    private fun layout(): TextLayoutResult {
        val out = ArrayList<TextLayoutResult>()
        rule.runOnIdle { rule.onNodeWithTag(DOC_FIELD_TAG).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(out) }
        return out.single()
    }
    /** The field's left top corner on the page, in pixels. */
    private fun corner(): Offset = rule.onNodeWithTag(DOC_FIELD_TAG).fetchSemanticsNode().positionInRoot - rule.onNodeWithTag(DOC_PAGE_TAG + 0).fetchSemanticsNode().positionInRoot

    /** How different two colours are, 0 to 255. */
    private fun distance(a: Int, b: Int) = maxOf(abs(Color.red(a) - Color.red(b)), abs(Color.green(a) - Color.green(b)), abs(Color.blue(a) - Color.blue(b)))

    private fun assertFocusingChangesNothing(fontScale: Float) {
        show(fontScale)
        val before = page()
        val b = block("kitchen garden")
        // The cursor goes to the very end of the text.
        rule.runOnIdle { vm.focusBlock(0, b.id, b.text.length) }
        settle()
        val after = page()
        assertEquals(before.width to before.height, after.width to after.height)
        val last = cv.lines.last { it.kind == DocCvFixtures.Kind.BODY && it.text.startsWith("Glad") }
        val cursor = (last.right * scale).toInt() to (last.baseline * scale).toInt()
        var different = 0
        // Inside the outline, away from the cursor: the page is as it was, to the pixel.
        for (y in (b.region.top * scale).toInt()..(b.region.bottom * scale).toInt()) for (x in (b.region.left * scale).toInt()..(b.region.right * scale).toInt()) {
            if (abs(x - cursor.first) < 30 && abs(y - cursor.second) < 60) continue
            if (x !in 0 until before.width || y !in 0 until before.height) continue
            if (distance(before.getPixel(x, y), after.getPixel(x, y)) > 2) different++
        }
        assertEquals("$spec: pixels changed by putting the cursor in the text", 0, different)
    }

    @Test fun puttingTheCursorInTheTextChangesNothingOnThePage() = assertFocusingChangesNothing(1f)
    @Test fun puttingTheCursorInTheTextChangesNothingAtTextSize2() = assertFocusingChangesNothing(2f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun puttingTheCursorInTheTextChangesNothingInTamil() = assertFocusingChangesNothing(1f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun puttingTheCursorInTheTextChangesNothingInTamilAtTextSize2() = assertFocusingChangesNothing(2f)

    /** Every line of the block in hand is on the page's line: starts and ends there, one line of the field for each. */
    @Test fun theFieldsLettersLieOnThePages() {
        show()
        val b = block("kitchen garden")
        rule.runOnIdle { vm.focusBlock(0, b.id, 0) }
        settle()
        val l = layout()
        val at = corner()
        val shown = l.layoutInput.text.text
        var from = 0
        for (p in b.paragraphs) for ((k, place) in p.places.withIndex()) {
            val words = p.text.substring(place.start, p.places.getOrNull(k + 1)?.start ?: p.text.length).trimEnd().replace('\t', ' ')
            val start = shown.indexOf(words, from)
            assertTrue("$spec: \"$words\" is not in the field", start >= 0)
            val end = start + words.length
            from = end
            val line = l.getLineForOffset(start)
            assertEquals("$spec: \"$words\" is on one line", line, l.getLineForOffset(end - 1))
            assertEquals("$spec: \"$words\": left", place.left * scale, at.x + l.getHorizontalPosition(start, true), 4f)
            assertEquals("$spec: \"$words\": right", place.right * scale, at.x + l.getBoundingBox(end - 1).right, 8f)
            val y = place.baseline * scale - at.y
            assertTrue("$spec: \"$words\" at $y is on ${l.getLineTop(line)}..${l.getLineBottom(line)} of ${(0 until l.lineCount).joinToString { "${l.getLineTop(it)}-${l.getLineBottom(it)}" }}", y > l.getLineTop(line) && y < l.getLineBottom(line) + 1f)
            // The block's last line is where the page has it: the lines before it did not push it down (F956).
            if (p === b.paragraphs.last() && k == p.places.lastIndex) assertEquals("$spec: \"$words\": foot", place.baseline * scale + 0.28f * p.runs.first().style.size * scale, at.y + l.getLineBottom(line), 2f)
        }
    }

    private fun typeMore(more: String) {
        val b = block("kitchen garden")
        val at = b.text.indexOf("rainfall")
        rule.runOnIdle { vm.focusBlock(0, b.id, at) }
        settle()
        // Letter by letter, as from a keyboard.
        for ((i, c) in more.withIndex()) { rule.runOnIdle { vm.focus!!.field.edit { replace(at + i, at + i, c.toString()); selection = TextRange(at + i + 1) } }; rule.waitForIdle() }
        settle()
    }

    /** How much of the page [a] and [b] draw differently, letters a pixel or two off left out: the ink of one with none of the other's near it. */
    private fun stray(a: Bitmap, b: Bitmap): Pair<Int, Int> {
        fun ink(m: Bitmap, x: Int, y: Int) = distance(m.getPixel(x, y), Color.WHITE) > 110
        var ink = 0; var stray = 0
        for (y in 3 until minOf(a.height, b.height) - 3) for (x in 3 until minOf(a.width, b.width) - 3) if (ink(a, x, y)) {
            ink++
            if ((-3..3).none { dy -> (-3..3).any { dx -> ink(b, x + dx, y + dy) } }) stray++
        }
        return ink to stray
    }

    private fun assertShowsWhatIsSaved(recut: Boolean) {
        show(recut = recut)
        typeMore("frost dates, visiting birds, borrowed tools, broken panes and ")
        rule.runOnIdle { vm.blur() }
        settle()
        val seen = page()
        val out = File(dir, "saved.pdf")
        val report = DocSaver.saveTo(cv.file, vm.model!!, out, DocSaver.Options(), model)
        assertEquals("$spec", emptyList<Any>(), report.stops)
        val saved = DocRenderedPages.render(out, 0, seen.width)
        for ((what, a, b) in listOf(Triple("on the screen but not saved", seen, saved), Triple("saved but not on the screen", saved, seen))) {
            val (ink, stray) = stray(a, b)
            assertTrue("$spec: $stray of $ink dots are $what", stray < ink * 0.01f)
        }
    }

    /**
     * The words that were there stay as they were around what is typed: same letters, as large, in the same places. One space
     * was typed in a CV and its line came back in other letters, narrower labels and wider words (F957).
     */
    @Test fun aSpaceTypedInALineChangesNothingBeforeIt() {
        show()
        val before = page()
        val line = cv.lines.first { "sourdough" in it.text }
        val b = block("sourdough")
        val at = b.text.indexOf("oat biscuits")
        rule.runOnIdle { vm.focusBlock(0, b.id, at) }
        settle()
        rule.runOnIdle { vm.focus!!.field.edit { replace(at, at, " "); selection = TextRange(at + 1) } }
        settle()
        rule.runOnIdle { vm.blur() }
        settle()
        val out = File(dir, "space.pdf")
        DocSaver.saveTo(cv.file, vm.model!!, out, DocSaver.Options(), model)
        // Up to the word before the space, a line's height round the baseline.
        val font = cv.spec.size
        val left = (line.left * scale).toInt()
        val wide = ((line.right - line.left) * scale * 0.62f).toInt()
        fun cut(m: Bitmap) = Bitmap.createBitmap(m, left, ((line.baseline - font) * scale).toInt(), wide, (1.35f * font * scale).toInt())
        val was = cut(before)
        for ((what, now) in listOf("on the screen" to page(), "in the file" to DocRenderedPages.render(out, 0, before.width))) {
            val (ink, gone) = stray(was, cut(now)); val (_, more) = stray(cut(now), was)
            assertTrue("$spec, $what: $gone of $ink dots gone, $more new", gone < ink * 0.02f && more < ink * 0.02f)
        }
    }

    @Test fun whatTypingShowsIsWhatIsSaved() = assertShowsWhatIsSaved(recut = false)
    @Test fun theRecutPageIsWhatIsSaved() = assertShowsWhatIsSaved(recut = true)

    @Test fun typingKeepsTheCursorInTheFieldAndTheTextInTheModel() {
        show(recut = true)
        typeMore("snow, ")
        val b = block("kitchen garden")
        assertTrue("weekly diary of snow, rainfall" in b.text)
        assertEquals(b.text, vm.focus!!.field.text.toString())
        assertEquals(b.text.indexOf("rainfall"), vm.focus!!.field.selection.start)
        rule.runOnIdle { while (vm.canUndo) vm.undo() }
        settle()
        assertEquals(model.textBlock(0, b.id)!!.text, block("kitchen garden").text)
    }

    @Test fun aTapGoesToTheLetterTouchedOnAWrappedLine() {
        show()
        val line = cv.lines.filter { DocCvFixtures.EDIT_ITEM.contains(it.text) }[1]
        rule.onNodeWithTag(DOC_PAGE_TAG + 0).performTouchInput { click(Offset(line.left * scale + 1f, (line.baseline - 3f) * scale)) }
        rule.waitForIdle()
        val b = block("kitchen garden")
        assertEquals("$spec", b.text.indexOf(line.text.take(20)), vm.focus!!.field.selection.start)
    }
}
