package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * CVs as common programs make them ([DocCvFixtures]), edited and saved: lines, bullets, hanging indents, the rules under
 * the headings and the room between paragraphs stay as the PDF has them, and only what must move moves.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DocCvLayoutTest internal constructor(private val spec: DocCvFixtures.Spec) {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun all() = DocCvFixtures.ALL.map { arrayOf<Any>(it) }
        /** A little narrower than the word it stands for, so no line breaks elsewhere. */
        private const val OLD = "rainfall"
        private const val NEW = "drizzle"
        private const val MORE = "rainfall, frost dates, visiting birds, compost temperatures, borrowed tools, broken panes"
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private lateinit var cv: DocCvFixtures.Cv
    private lateinit var model: DocModel

    private class Glyph(val text: String, val x: Float, val right: Float, val y: Float)

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "cv_$spec").apply { deleteRecursively(); mkdirs() }
        cv = DocCvFixtures.build(dir, spec)
        model = read(cv.file)
    }

    private fun read(f: File) = PDDocument.load(f).use { DocExtractor.extract(it) }

    /** Every letter of page 1 in the order it is drawn, with its place (points, from the top). */
    private fun glyphs(f: File): List<Glyph> {
        val out = ArrayList<Glyph>()
        PDDocument.load(f).use { d ->
            object : PDFTextStripper() {
                override fun processTextPosition(t: TextPosition) { if (t.unicode.isNotBlank()) out += Glyph(t.unicode.trim(), t.xDirAdj, t.xDirAdj + t.widthDirAdj, t.yDirAdj) }
            }.apply { startPage = 1; endPage = 1 }.getText(d)
        }
        return out
    }

    /** The first and last letter of [words] in [g], or null when they are not there in one piece. */
    private fun place(g: List<Glyph>, words: String): Pair<Glyph, Glyph>? {
        val want = words.filterNot { it.isWhitespace() }
        val all = StringBuilder(); val from = ArrayList<Int>()
        g.forEachIndexed { i, c -> repeat(c.text.length) { from += i }; all.append(c.text) }
        val at = all.indexOf(want)
        return if (at < 0) null else g[from[at]] to g[from[at + want.length - 1]]
    }

    private fun rules(f: File) = PDDocument.load(f).use { d -> DocObjects.scan(d, 0).filter { it.thin && it.rect.width > 50f }.map { it.rect } }.sortedBy { it.top }

    /** The bullets drawn: letters, or small filled circles. */
    private fun bullets(f: File): List<Pair<Float, Float>> =
        if (spec.bullet == DocCvFixtures.Bullet.CIRCLE) PDDocument.load(f).use { d ->
            DocObjects.scan(d, 0).filter { it.kind == DocObjects.Kind.PATH && it.rect.width < 9f && it.rect.height < 9f }.map { it.rect.left to it.rect.centreY + spec.size * 0.33f }
        }.sortedBy { it.second }
        else glyphs(f).filter { it.text in setOf("•", "·", "\uF0B7") }.map { it.x to it.y - if (spec.bullet == DocCvFixtures.Bullet.LARGE) 2.2f else 0f }.sortedBy { it.second }

    private fun find(m: DocModel, word: String): Pair<TextBlock, Int> {
        val b = m.pages[0].textBlocks.first { tb -> tb.paragraphs.any { word in it.text } }
        return b to b.paragraphs.indexOfFirst { word in it.text }
    }

    private fun DocParagraph.replaced(old: String, new: String) = copy(runs = runs.map { it.copy(text = it.text.replace(old, new)) })

    private fun change(m: DocModel, word: String, how: (DocParagraph) -> List<DocParagraph>): DocModel {
        val (b, k) = find(m, word)
        return m.withBlock(0, b.edited(b.paragraphs.flatMapIndexed { i, p -> if (i == k) how(p) else listOf(p) }))
    }

    private fun save(input: File, m: DocModel, original: DocModel, name: String): Pair<File, DocSaver.Report> {
        val out = File(dir, name)
        return out to DocSaver.saveTo(input, m, out, DocSaver.Options(), original)
    }

    private fun near(what: String, want: Float, got: Float, by: Float) = assertTrue("$spec $what: $want is now $got", abs(want - got) <= by)

    private val edited get() = cv.lines.first { DocCvFixtures.EDIT_ITEM.startsWith(it.text) }.item
    private fun linesOf(item: Int) = cv.lines.filter { it.item == item }
    private fun mainColumn(l: DocCvFixtures.Line) = !spec.twoColumns || l.left > 200f

    @Test fun everyParagraphIsReadWhereItIs() {
        val paras = model.pages[0].textBlocks.flatMap { it.paragraphs }
        // (The narrow side column is not checked: two short lines there may be read as two paragraphs.)
        for ((item, lines) in cv.lines.filter(::mainColumn).groupBy { it.item }) {
            val p = paras.firstOrNull { it.text.replace(" ", "") == lines.joinToString("") { l -> l.text }.replace(" ", "") }
            assertTrue("$spec: \"${lines[0].text}\" (item $item) is not a paragraph of its own", p != null)
            near("${lines[0].text}: first baseline", lines[0].baseline, p!!.baseline, 0.5f)
            near("${lines[0].text}: last baseline", lines.last().baseline, p.lastBaseline, 0.5f)
            assertEquals("$spec: lines of ${lines[0].text}", lines.size, p.places.size)
            lines.zip(p.places).forEach { (l, at) ->
                near("${l.text}: left", l.left, at.left, 1f); near("${l.text}: right", l.right, at.right, 1f); near("${l.text}: baseline", l.baseline, at.baseline, 0.5f)
            }
            assertFalse("$spec: the rule under ${lines[0].text} is no underline", p.runs.any { it.style.underline })
            if (lines.size > 1) near("${lines[0].text}: line pitch", spec.pitch, DocLayout.step(p, DocLayout.firstSize(p)), spec.pitch * 0.03f)
            if (lines[0].kind == DocCvFixtures.Kind.ITEM && spec.bullet != DocCvFixtures.Bullet.CIRCLE) assertTrue("$spec: ${lines[0].text} is a list item", p.listMarker.isNotEmpty())
        }
    }

    /** What must hold after [out] was saved: every line but those of [changed] is [down] lower below them and where it was above. */
    private fun assertRestIsInPlace(out: File, changed: Int, down: Float) {
        val g = glyphs(out)
        val foot = linesOf(changed).last().baseline
        fun moved(y: Float, main: Boolean) = if (main && y > foot + 0.5f) y + down else y
        for (l in cv.lines.filter { it.item != changed }) {
            val at = place(g, l.text) ?: throw AssertionError("$spec: \"${l.text}\" is gone")
            near("${l.text}: left", l.left, at.first.x, 0.3f); near("${l.text}: right", l.right, at.second.right, 0.6f)
            near("${l.text}: baseline", moved(l.baseline, mainColumn(l)), at.first.y, 0.3f)
        }
        val now = rules(out)
        assertEquals("$spec: rules", cv.rules.size, now.size)
        for (r in cv.rules) {
            val y = moved(r.top, !spec.twoColumns || r.left > 200f)
            val at = now.minByOrNull { abs(it.left - r.left) + abs(it.top - y) }!!
            near("rule at ${r.top}", y, at.top, 0.6f); near("rule at ${r.top}: left", r.left, at.left, 0.6f); near("rule at ${r.top}: right", r.right, at.right, 0.6f)
        }
        val dots = bullets(out)
        assertEquals("$spec: bullets", cv.bullets.size, dots.size)
        cv.bullets.zip(dots).forEach { (was, at) -> near("bullet at ${was.second}: left", was.first, at.first, 1f); near("bullet at ${was.second}: baseline", moved(was.second, true), at.second, 0.5f) }
    }

    private fun render(f: File): Bitmap = PDDocument.load(f).use { PDFRenderer(it).renderImage(0, 2f).copy(Bitmap.Config.ARGB_8888, false) }

    @Test fun aWordChangedMovesNothingElse() {
        val (out, report) = save(cv.file, change(model, OLD) { listOf(it.replaced(OLD, NEW)) }, model, "word.pdf")
        assertEquals("$spec", emptyList<Any>(), report.stops)
        assertRestIsInPlace(out, edited, 0f)
        val g = glyphs(out)
        // The changed item's own lines: as many, as far in, as far apart.
        val rows = linesOf(edited)
        for (l in rows) {
            val at = place(g, l.text.replace(OLD, NEW)) ?: throw AssertionError("$spec: the line \"${l.text}\" breaks elsewhere")
            near("${l.text}: left", l.left, at.first.x, 1f); near("${l.text}: baseline", l.baseline, at.first.y, 0.5f)
        }
        assertTrue("$spec: the old word is still in the file", place(g, "weekly diary of rainfall") == null)
        // Not one pixel is different outside the changed lines.
        val a = render(cv.file); val b = render(out)
        val top = ((rows.first().baseline - spec.size) * 2).toInt(); val foot = ((rows.last().baseline + spec.size * 0.35f) * 2).toInt()
        var different = 0
        for (y in 0 until a.height) if (y !in top..foot) for (x in 0 until a.width) if (a.getPixel(x, y) != b.getPixel(x, y)) different++
        assertEquals("$spec: pixels changed outside the edited item", 0, different)
    }

    private fun longer(m: DocModel) = change(m, OLD) { listOf(it.replaced(OLD, MORE)) }

    @Test fun aLineMoreMovesWhatIsBelowByOneLineRulesAndBulletsToo() {
        val (out, report) = save(cv.file, longer(model), model, "line.pdf")
        assertEquals("$spec: a rule under a heading stops nothing", emptyList<Any>(), report.stops)
        val rows = read(out).pages[0].textBlocks.flatMap { it.paragraphs }.first { "frost dates" in it.text }.places
        val was = linesOf(edited)
        val more = rows.size - was.size
        assertTrue("$spec: ${rows.size} lines, ${was.size} before", more >= 1)
        assertRestIsInPlace(out, edited, more * spec.pitch)
        for ((k, r) in rows.withIndex()) {
            near("line $k: left", was[0].left, r.left, 1f)
            if (spec.justified && k < rows.lastIndex) near("line $k: right", was[0].right, r.right, 1f)
            if (k > 0) near("line $k: pitch", spec.pitch, r.baseline - rows[k - 1].baseline, spec.pitch * 0.03f)
        }
    }

    @Test fun openedAgainItReadsTheSameAndAnotherEditHolds() {
        val (first, _) = save(cv.file, longer(model), model, "again.pdf")
        val again = read(first)
        val before = model.pages[0].textBlocks.flatMap { it.paragraphs }
        val after = again.pages[0].textBlocks.flatMap { it.paragraphs }
        assertEquals("$spec", before.map { it.text.replace(OLD, MORE) }.toSet(), after.map { it.text }.toSet())
        assertEquals("$spec", before.map { it.listMarker.isNotEmpty() to it.headingLevel }.groupBy { it }.mapValues { it.value.size }, after.map { it.listMarker.isNotEmpty() to it.headingLevel }.groupBy { it }.mapValues { it.value.size })
        // Taking the words out again brings everything back where it was.
        val (second, report) = save(first, change(again, "frost dates") { listOf(it.replaced(MORE, NEW)) }, again, "back.pdf")
        assertEquals("$spec", emptyList<Any>(), report.stops)
        assertRestIsInPlace(second, edited, 0f)
        assertTrue("$spec: removed words are still in the file", place(glyphs(second), "visiting birds") == null)
    }

    @Test fun aHeadingChangedKeepsItsRule() {
        val item = cv.lines.first { it.text == "VILLAGE WORK" }.item
        val (out, report) = save(cv.file, change(model, "VILLAGE WORK") { listOf(it.replaced("VILLAGE", "PARISH")) }, model, "heading.pdf")
        assertEquals("$spec", emptyList<Any>(), report.stops)
        assertRestIsInPlace(out, item, 0f)
        near("heading", linesOf(item)[0].baseline, place(glyphs(out), "PARISH WORK")!!.first.y, 0.5f)
    }

    @Test fun anItemDeletedTakesItsBulletAlongAndTheRestClosesUp() {
        val item = cv.lines.first { it.text == DocCvFixtures.SHORT_ITEM }
        val next = cv.lines.first { it.text == DocCvFixtures.SKILLS[2] }
        val (out, report) = save(cv.file, change(model, "sourdough") { emptyList() }, model, "gone.pdf")
        assertEquals("$spec", emptyList<Any>(), report.stops)
        val g = glyphs(out)
        assertTrue("$spec: deleted words are still in the file", place(g, "sourdough") == null)
        near("the next item", item.baseline, place(g, next.text)!!.first.y, 0.5f)
        assertEquals("$spec: bullets", cv.bullets.size - 1, bullets(out).size)
        assertEquals("$spec: rules", cv.rules.size, rules(out).size)
    }

    @Test fun aNewItemIsSpacedLikeTheOthers() {
        val item = cv.lines.first { it.text == DocCvFixtures.SHORT_ITEM }
        val m = change(model, "sourdough") { p -> listOf(p, p.unplaced().withText("Knots: bowline, sheet bend")) }
        val (out, _) = save(cv.file, m, model, "new.pdf")
        val g = glyphs(out)
        val at = place(g, "Knots: bowline, sheet bend")!!
        near("new item: left", item.left, at.first.x, 1f)
        near("new item: baseline", item.baseline + spec.itemGap, at.first.y, 1f)
        val next = cv.lines.first { it.text == DocCvFixtures.SKILLS[2] }
        near("the item after it", next.baseline + spec.itemGap, place(g, next.text)!!.first.y, 1f)
    }
}
