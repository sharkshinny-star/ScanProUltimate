package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.rendering.PDFRenderer
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F1038: text that no longer fits on its page goes on at the top of the next one, on plain text pages only. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DocFlowTest {
    private lateinit var dir: File
    private val h = 842f
    private val more = " " + (1..60).joinToString(" ") { "added$it" }

    @Before fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docflow").apply { deleteRecursively(); mkdirs() }
    }

    private class Spec(val text: String, val font: PDFont = PDType1Font.HELVETICA, val size: Float = 11f)

    /** Pages of paragraphs, each of four lines or so, with a page number under them. [full]: how many paragraphs fill a page. */
    private fun fixture(name: String, pages: List<List<Spec>>, extra: (Int, PDPageContentStream) -> Unit = { _, _ -> }): File {
        val doc = PDDocument()
        pages.forEachIndexed { i, paragraphs ->
            val page = PDPage(PDRectangle(595f, h)).also(doc::addPage)
            PDPageContentStream(doc, page).use { cs ->
                fun line(x: Float, y: Float, s: String, f: PDFont, size: Float) { cs.beginText(); cs.setFont(f, size); cs.newLineAtOffset(x, h - y); cs.showText(s); cs.endText() }
                var y = 80f
                for (p in paragraphs) { for (l in DocR2Fixtures.wrap(p.text, 440f, p.font, p.size)) { line(72f, y, l, p.font, p.size); y += p.size * 1.3f }; y += 10f }
                line(290f, 815f, "${i + 1}", PDType1Font.HELVETICA, 9f)
                extra(i, cs)
            }
        }
        return File(dir, "$name.pdf").also { f -> doc.use { it.save(f) } }
    }

    private fun words(page: Int, n: Int) = (1..55).joinToString(" ") { "p${page}n${n}w$it" }.replaceFirstChar { it.uppercase() } + "."
    private fun fullPage(page: Int, count: Int = 7) = (1..count).map { Spec(words(page, it)) }

    private fun read(f: File) = PDDocument.load(f).use { DocExtractor.extract(it) }
    private fun body(p: DocPage) = p.textBlocks.filter { it.kind == BlockKind.BODY }.sortedBy { it.region.top }.flatMap { it.paragraphs }
    private fun all(m: DocModel) = m.pages.flatMap(::body).joinToString(" ") { it.text }.split(Regex("\\s+"))

    /** [text] put at the end of paragraph [n] of page [page]. */
    private fun DocModel.typed(page: Int, n: Int, text: String): DocModel {
        var k = n
        for (b in pages[page].textBlocks.filter { it.kind == BlockKind.BODY }.sortedBy { it.region.top }) {
            if (k < b.paragraphs.size) return withBlock(page, b.edited(b.paragraphs.mapIndexed { i, p -> if (i == k) p.copy(runs = p.runs.dropLast(1) + p.runs.last().let { it.copy(text = it.text + text) }) else p }))
            k -= b.paragraphs.size
        }
        error("no paragraph $n")
    }

    private fun save(file: File, name: String, change: (DocModel) -> DocModel): Pair<DocSaver.Report, DocModel> {
        val before = read(file)
        val out = File(dir, "${name}_out.pdf")
        val report = DocSaver.saveTo(file, change(before), out, original = before)
        System.getenv("SCANPRO_SHOTS")?.let { to ->
            PDDocument.load(out).use { doc -> for (i in 0 until doc.numberOfPages) File(to, "flow_${name}_$i.png").outputStream().use { PDFRenderer(doc).renderImage(i, 1f).compress(Bitmap.CompressFormat.PNG, 90, it) } }
        }
        return report to read(out)
    }

    private fun lowest(p: DocPage) = body(p).maxOf { it.lastBaseline }

    @Test fun whatDoesNotFitGoesToTheTopOfTheNextPageAndOnFromThere() {
        val file = fixture("three", listOf(fullPage(1), fullPage(2), fullPage(3, 3)))
        val was = read(file)
        assertEquals("the pages are full: ${lowest(was.pages[0])}", true, DocFlow.goesOn(was, was, 0))
        val (report, now) = save(file, "three") { it.typed(0, 1, more) }
        assertEquals("no page is put in", emptyList<Int>(), report.newPages)
        assertEquals(3, now.pages.size)
        val expected = all(was).toMutableList().apply { addAll(indexOf("p1n2w55.") + 1, more.trim().split(" ")) }
        assertEquals("every word, in its order", expected, all(now))
        assertTrue("page 2 starts with what page 1 had no room for", body(now.pages[1]).first().text.contains("p1n"))
        assertTrue("page 3 starts with what page 2 had no room for", body(now.pages[2]).first().text.contains("p2n"))
        for (p in now.pages) assertTrue("${p.index}: ${lowest(p)} stays above the foot", lowest(p) <= h - DocSaver.bottomMargin(was))
        assertEquals("from the same place as before", body(was.pages[1]).first().baseline, body(now.pages[1]).first().baseline, 0.6f)
        // The paragraphs are as far apart as they were.
        fun gaps(p: DocPage) = body(p).zipWithNext { a, b -> b.baseline - a.lastBaseline }
        val usual = gaps(was.pages[1]).first()
        gaps(now.pages[1]).forEach { assertEquals(usual, it, 1f) }
    }

    @Test fun aParagraphThatWentOnBeforeIsOneAgain() {
        // The last paragraph of page 1 ends in the middle of a sentence on page 2.
        val lines = DocR2Fixtures.wrap(words(1, 8), 440f)
        val head = lines.take(1).joinToString(" "); val tail = lines.drop(1).joinToString(" ")
        val file = fixture("joined", listOf(fullPage(1) + Spec(head), listOf(Spec(tail)) + fullPage(2, 3)))
        val was = read(file)
        val (report, now) = save(file, "joined") { it.typed(0, 1, more) }
        assertEquals(emptyList<Int>(), report.newPages)
        val first = body(now.pages[1]).first { "p1n8w55." in it.text }
        assertTrue("one paragraph: ${first.text}", first.text.contains("P1n8w1 "))
        assertEquals("with one space where it was broken", -1, first.text.indexOf("  "))
        assertEquals(all(was).size + 60, all(now).size)
    }

    @Test fun aHeadingGoesWithTheWordsUnderIt() {
        val file = fixture("heading", listOf(fullPage(1, 6) + Spec("What comes after", PDType1Font.HELVETICA_BOLD, 14f) + Spec(words(1, 7).split(" ").take(45).joinToString(" ")), fullPage(2, 3)))
        val (report, now) = save(file, "heading") { it.typed(0, 1, more) }
        assertEquals(emptyList<Int>(), report.newPages)
        val last = body(now.pages[0]).last().text
        assertFalse("the heading is not left alone at the foot: $last", "What comes after" in last)
        assertFalse("two paragraphs stay two", body(now.pages[1]).any { "p1n7w45" in it.text && "P2n1w1" in it.text })
        assertTrue("it is at the top of the next page", "What comes after" in body(now.pages[1]).first().text)
        // Page 2 had no bold letters of its own.
        val title = now.pages.flatMap(::body).first { "What comes after" in it.text }.runs.first().style
        assertTrue("$title", title.bold && title.size == 14f && "Helvetica" in title.fontRef)
    }

    @Test fun elsewhereAPageIsPutInAsBefore() {
        fun pagesIn(name: String, file: File): Int {
            // More than the margin and a little closing up take (F1066).
            val long = " " + (1..240).joinToString(" ") { "added$it" }
            val (report, now) = save(file, name) { it.typed(0, 1, long) }
            assertTrue(name, all(now).containsAll(long.trim().split(" ")))
            return report.newPages.size
        }
        assertEquals("after the last page", 1, pagesIn("last", fixture("last", listOf(fullPage(1)))))
        assertEquals("a chapter on its own page", 1, pagesIn("chapter", fixture("chapter", listOf(fullPage(1), listOf(Spec("Chapter two", PDType1Font.HELVETICA_BOLD, 26f)) + fullPage(2, 3)))))
        assertEquals("a shaded box among the words", 1, pagesIn("box", fixture("box", listOf(fullPage(1), fullPage(2, 4))) { i, cs -> if (i == 1) { cs.setNonStrokingColor(220, 230, 250); cs.addRect(72f, h - 400f, 300f, 60f); cs.fill() } }))
        assertEquals("a footnote", 1, pagesIn("note", fixture("note", listOf(fullPage(1) + Spec("1 A note that belongs to this page and to no other one.", size = 8f), fullPage(2, 3)))))
        assertEquals("a page that ended early", 0, save(fixture("early", listOf(fullPage(1, 4), fullPage(2, 3))), "early") { it.typed(0, 1, more) }.first.newPages.size)
        val early = fixture("early2", listOf(fullPage(1, 4), fullPage(2, 3)))
        val (report, now) = save(early, "early2") { it.typed(0, 1, more + more + more + more + more + more) }
        assertEquals("its text was not going on to the next page", 1, report.newPages.size)
        assertEquals(3, now.pages.size)
    }

    @Test fun whatFitsChangesNothingOnTheNextPage() {
        val file = fixture("fits", listOf(fullPage(1), fullPage(2, 3)))
        val (report, now) = save(file, "fits") { m -> val b = m.pages[0].textBlocks.filter { it.kind == BlockKind.BODY }.minBy { it.region.top }; m.withBlock(0, b.edited(b.paragraphs.map { p -> p.copy(runs = p.runs.map { it.copy(text = it.text.replace("p1n1w5 ", "p1n1x5 ")) }) })) }
        assertEquals(mapOf(1 to 1), report.untouched)
        assertEquals(body(read(file).pages[1]).map { it.text }, body(now.pages[1]).map { it.text })
    }
}
