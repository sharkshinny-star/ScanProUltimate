package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Document mode R2: saving edited blocks (positions, untouched pages, reflow and overflow, mixed styles, links, shaped text). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DocSaverTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    private val blocks = object : PdfTextEditor.Shaper {
        override fun width(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean) = text.length * 0.6f
        override fun outline(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean) =
            text.indices.filter { !text[it].isWhitespace() }.map { i -> floatArrayOf(i * 0.6f, 0f, i * 0.6f + 0.5f, 0f, i * 0.6f + 0.5f, 0.7f, i * 0.6f, 0.7f) }
    }

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docsave").apply { deleteRecursively(); mkdirs() }
    }

    private fun model(file: File) = PDDocument.load(file).use { DocExtractor.extract(it) }

    /** The body block of page [page] holding [word], with the index of the paragraph that holds it. */
    private fun find(m: DocModel, page: Int, word: String): Pair<TextBlock, Int> {
        val b = m.pages[page].textBlocks.first { tb -> tb.paragraphs.any { word in it.text } }
        return b to b.paragraphs.indexOfFirst { word in it.text }
    }

    private fun save(input: File, m: DocModel, name: String, options: DocSaver.Options = DocSaver.Options()): Pair<File, DocSaver.Report> {
        val out = File(dir, name)
        val report = DocSaver.saveTo(input, m, out, options)
        return out to report
    }

    private fun lines(file: File, page: Int) = PDDocument.load(file).use { PdfTextEditor.lines(it, page) }

    private fun text(file: File, page: Int) = PDDocument.load(file).use { d -> PDFTextStripper().apply { startPage = page + 1; endPage = page + 1 }.getText(d) }

    private fun replaceParagraph(m: DocModel, word: String, change: (DocParagraph) -> List<DocParagraph>): DocModel {
        val (b, k) = find(m, 0, word)
        val paras = b.paragraphs.toMutableList()
        val replaced = change(paras[k])
        paras.removeAt(k)
        paras.addAll(k, replaced)
        return m.withBlock(0, b.edited(paras))
    }

    @Test
    fun anEditedParagraphStartsWhereItWasAndKeepsItsLines() {
        val input = DocR2Fixtures.article(dir)
        val before = lines(input, 0)
        val m = model(input)
        val edited = replaceParagraph(m, "Alpha") { p -> listOf(p.copy(runs = p.runs.map { it.copy(text = it.text.replace("short", "brief")) })) }
        val (out, report) = save(input, edited, "golden.pdf")
        assertEquals(1, report.edited)
        val after = lines(out, 0)
        val oldP1 = before.filter { it.baseline >= DocR2Fixtures.ARTICLE_BASELINES[0] - 1f && it.baseline < DocR2Fixtures.ARTICLE_BASELINES[1] - 1f }
        val newP1 = after.filter { it.baseline >= DocR2Fixtures.ARTICLE_BASELINES[0] - 1f && it.baseline < DocR2Fixtures.ARTICLE_BASELINES[1] - 1f }
        assertEquals(oldP1.size, newP1.size)
        for ((o, n) in oldP1.zip(newP1)) {
            assertEquals(o.left, n.left, 0.5f)
            assertEquals(o.baseline, n.baseline, 0.5f)
        }
        assertTrue(newP1.first().text.contains("brief summary"))
        // The paragraphs below did not move, glyph for glyph.
        val rest = { ls: List<PdfTextEditor.TextLine> -> ls.filter { it.baseline >= DocR2Fixtures.ARTICLE_BASELINES[1] - 1f }.map { Triple(it.text, it.left, it.baseline) } }
        assertEquals(rest(before), rest(after))
        assertFalse(text(out, 0).contains("short summary"))
    }

    @Test
    fun anUntouchedPageKeepsItsContentByteForByte() {
        val input = DocR2Fixtures.article(dir)
        val original = PDDocument.load(input).use { it.getPage(1).contents.readBytes() }
        val m = model(input)
        val edited = replaceParagraph(m, "Bravo") { p -> listOf(p.withText("Bravo now says something else entirely")) }
        val (out, _) = save(input, edited, "untouched.pdf")
        val after = PDDocument.load(out).use { it.getPage(1).contents.readBytes() }
        assertTrue(original.contentEquals(after))
    }

    @Test
    fun twoInsertedParagraphsMoveLaterTextPicturesAndLinksByTheirHeight() {
        val input = DocR2Fixtures.article(dir)
        val before = lines(input, 0)
        val linkBefore = PDDocument.load(input).use { it.getPage(0).annotations.single().rectangle }
        val ruleBefore = PDDocument.load(input).use { d -> DocObjects.scan(d, 0).single { it.kind == DocObjects.Kind.PATH }.rect }
        val m = model(input)
        val space = 8f
        val added = { t: String, p: DocParagraph -> DocParagraph(listOf(DocRun(t, p.runs.first().style)), p.region, spaceBefore = space, lineSpacing = 1.2f) }
        val edited = replaceParagraph(m, "Alpha") { p -> listOf(p, added("Inserted one", p), added("Inserted two", p)) }
        val (out, report) = save(input, edited, "inserted.pdf")
        val delta = 2 * (space + DocR2Fixtures.SIZE * 1.2f)
        val after = lines(out, 0)
        val p2 = DocR2Fixtures.ARTICLE_BASELINES[1]
        val oldP2 = before.first { abs(it.baseline - p2) < 1f }
        val newP2 = after.first { it.text == oldP2.text }
        assertEquals(oldP2.baseline + delta, newP2.baseline, 0.5f)
        assertEquals(oldP2.left, newP2.left, 0.5f)
        val p3 = before.first { it.text.startsWith("Charlie") }
        assertEquals(p3.baseline + delta, after.first { it.text.startsWith("Charlie") }.baseline, 0.5f)
        // The new paragraphs are on the page, one line each, where the layout put them.
        val one = after.first { it.text == "Inserted one" }
        val lastP1 = before.filter { it.baseline < p2 - 1f }.maxOf { it.baseline }
        assertEquals(lastP1 + space + DocR2Fixtures.SIZE * 1.2f, one.baseline, 0.5f)
        // The rule between P2 and P3 and the link on P3 moved with them.
        val ruleAfter = PDDocument.load(out).use { d -> DocObjects.scan(d, 0).filter { it.kind == DocObjects.Kind.PATH }.minBy { abs(it.rect.left - ruleBefore.left) + abs(it.rect.width - ruleBefore.width) }.rect }
        assertEquals(ruleBefore.top + delta, ruleAfter.top, 0.5f)
        val linkAfter = PDDocument.load(out).use { it.getPage(0).annotations.single().rectangle }
        assertEquals(linkBefore.lowerLeftY - delta, linkAfter.lowerLeftY, 0.5f)
        assertTrue(report.shifted >= 0)
        assertTrue(report.stops.isEmpty())
        assertEquals(2, PDDocument.load(out).use { it.numberOfPages })
    }

    @Test
    fun aRuleBelowLinesSetWithNextLineInstructionsMovesWithTheText() {
        // T* and s each run other operators inside them; counted twice, the rule's place in the content came out wrong.
        val input = File(dir, "nextline.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle(595f, 842f)); doc.addPage(page)
            page.resources = PDResources().also { it.put(COSName.getPDFName("F1"), PDType1Font.HELVETICA) }
            val content = "BT /F1 12 Tf 14 TL 72 760 Td (Alpha is the first line of a paragraph that is set with the next line) Tj " +
                "T* (instruction, so that its second line follows without a position of its) Tj T* (own on the page.) Tj ET\n" +
                "72 700 m 500 700 l s\n" +
                "BT /F1 12 Tf 14 TL 72 670 Td (Bravo is the paragraph below the rule and is also set over more than one) Tj T* (line of words.) Tj ET\n" +
                "BT /F1 12 Tf 14 TL 72 620 Td (Charlie closes the page.) Tj ET\n"
            page.setContents(PDStream(doc, content.byteInputStream()))
            doc.save(input)
        }
        fun rule(file: File) = PDDocument.load(file).use { d -> DocObjects.scan(d, 0).filter { it.kind == DocObjects.Kind.PATH && it.rect.width > 400f }.single().rect }
        fun line(file: File, word: String) = lines(file, 0).first { it.text.startsWith(word) }.baseline
        val m = model(input)
        val edited = replaceParagraph(m, "Alpha") { p ->
            listOf(p, DocParagraph(listOf(DocRun("Inserted line", p.runs.first().style)), p.region, spaceBefore = 8f, lineSpacing = 1.2f))
        }
        val (out, _) = save(input, edited, "nextline_out.pdf")
        val delta = line(out, "Bravo") - line(input, "Bravo")
        assertTrue("moved $delta", delta > 10f)
        assertEquals(rule(input).top + delta, rule(out).top, 0.5f)
        assertEquals(line(input, "Charlie") + delta, line(out, "Charlie"), 0.5f)
        val words = { file: File -> text(file, 0).split(Regex("\\s+")).filter { it.isNotEmpty() } }
        assertEquals((words(input) + listOf("Inserted", "line")).sorted(), words(out).sorted())
    }

    @Test
    fun textPushedPastTheBottomMarginContinuesOnAnInsertedPage() {
        val input = DocR2Fixtures.full(dir)
        val m = model(input)
        val first = m.pages[0].textBlocks.first { it.kind == BlockKind.BODY }
        val p0 = first.paragraphs.first()
        val added = (1..3).map { DocParagraph(listOf(DocRun("Added paragraph number $it", p0.runs.first().style)), p0.region, spaceBefore = 16f, lineSpacing = 1.2f) }
        val edited = m.withBlock(0, first.edited(listOf(p0) + added + first.paragraphs.drop(1)))
        val (out, report) = save(input, edited, "overflow.pdf")
        assertEquals(listOf(1), report.newPages)
        PDDocument.load(out).use { assertEquals(3, it.numberOfPages) }
        assertFalse(text(out, 0).contains("zebra"))
        assertTrue(text(out, 1).contains("Lastly the final words zebra"))
        assertTrue(text(out, 2).contains(DocR2Fixtures.PAGE2))
        assertTrue(text(out, 0).contains("Added paragraph number 3"))
        // Nothing on the first page reaches into the bottom margin.
        assertTrue(lines(out, 0).maxOf { it.bottom } <= 842f - 24f)
        // The continued text starts at the page's top margin.
        val top = lines(out, 1).minOf { it.top }
        assertTrue("top $top", top >= 60f && top <= 100f)
    }

    @Test
    fun mixedRunsReadBackWithTheirFontSizeAndColour() {
        val input = DocR2Fixtures.article(dir)
        val m = model(input)
        val edited = replaceParagraph(m, "Alpha") { p ->
            val s = p.runs.first().style
            listOf(p.copy(runs = listOf(DocRun("Plain words then ", s), DocRun("Heavy words", s.copy(bold = true)), DocRun(" and red large", s.copy(colour = 0xCC0000, size = 14f)))))
        }
        val (out, _) = save(input, edited, "mixed.pdf")
        val spans = PDDocument.load(out).use { PdfTextEditor.spans(it, 0) }
        val heavy = spans.first { "Heavy" in it.text }
        assertTrue(heavy.bold)
        assertTrue(heavy.fontName, heavy.fontName.contains("Bold"))
        val red = spans.first { "red large" in it.text }
        assertEquals(0xCC0000, red.colour and 0xFFFFFF)
        assertEquals(14f, red.fontSize, 0.01f)
        assertFalse(red.bold)
        val plain = spans.first { "Plain words" in it.text }
        assertEquals(0, plain.colour and 0xFFFFFF)
        assertEquals(DocR2Fixtures.SIZE, plain.fontSize, 0.01f)
    }

    @Test
    fun aDeletedLinkedWordTakesItsLinkAlong() {
        val input = DocR2Fixtures.article(dir)
        val m = model(input)
        val edited = replaceParagraph(m, "Charlie") { p -> listOf(p.withText("Charlie closes with the plans for next year")) }
        val (out, report) = save(input, edited, "nolink.pdf")
        assertEquals(1, report.linksDropped)
        PDDocument.load(out).use { assertTrue(it.getPage(0).annotations.isEmpty()) }
    }

    @Test
    fun aShapedEditIsSearchableAndEditableAgain() {
        val hindi = "नमस्ते दुनिया यह"
        val input = DocR2Fixtures.article(dir)
        val m = model(input)
        val edited = replaceParagraph(m, "Charlie") { p -> listOf(p.withText(hindi)) }
        val options = DocSaver.Options(shaper = blocks)
        val (out, _) = save(input, edited, "shaped.pdf", options)
        assertTrue(text(out, 0).contains("दुनिया"))
        val again = model(out)
        val shaped = again.pages[0].textBlocks.firstOrNull { it.kind == BlockKind.SHAPED }
        assertNotNull("no shaped block in ${again.pages[0].textBlocks.map { it.kind to it.text }}", shaped)
        assertTrue(shaped!!.text.contains("दुनिया"))
        // Edited again as a shaped block: the old words go, the new ones are found.
        val second = again.withBlock(0, shaped.edited(listOf(shaped.paragraphs.first().withText("नया पाठ"))))
        val out2 = File(dir, "shaped2.pdf")
        DocSaver.saveTo(out, second, out2, options)
        val t = text(out2, 0)
        assertTrue(t.contains("पाठ"))
        assertFalse(t.contains("दुनिया"))
        assertTrue(model(out2).pages[0].textBlocks.any { it.kind == BlockKind.SHAPED && "पाठ" in it.text })
    }

    /** F890: the words a recognition once read from a printed line go with the old line, or they could still be found and copied. */
    @Test
    fun hiddenWordsOverAChangedLineGoWithIt() {
        val input = DocFixtures.printReadAgain(dir)
        fun count(text: String, word: String) = word.toRegex().findAll(text).count()
        assertEquals(2, count(text(input, 0), "Kumar"))
        val m = model(input)
        val printed = m.pages[0].textBlocks.first { b -> b.kind == BlockKind.BODY && "Kumar" in b.text }
        val changed = printed.edited(printed.paragraphs.map { if ("Kumar" in it.text) it.withText("Invoice for Anita Rao") else it })
        val (out, report) = save(input, m.withBlock(0, changed), "readagain-out.pdf")
        val now = text(out, 0)
        assertEquals(now, 0, count(now, "Kumar"))
        assertEquals(now, 1, count(now, "Anita Rao"))
        assertEquals("the other line keeps its hidden words", 2, count(now, "May"))
        assertTrue(now, "Stamp of the office" in now)
        assertTrue(report.hiddenWordsLeft.isEmpty())
    }

    private fun running(m: DocModel, page: Int, top: Boolean) = m.pages[page].textBlocks.first { it.kind == BlockKind.HEADER_FOOTER && it.atTop == top }

    @Test
    fun aChangedHeaderAndADeletedFooterAreSavedAndTheTextStays() {
        val input = DocFixtures.report(dir)
        val m = model(input)
        val head = running(m, 0, top = true)
        val foot = running(m, 0, top = false)
        val edited = m.withBlock(0, head.edited(listOf(head.paragraphs.single().withText("ACME Ltd - Yearly report")))).withBlock(0, foot.edited(emptyList()))
        val before = lines(input, 0)
        val (out, report) = save(input, edited, "header.pdf")
        assertEquals(2, report.edited)
        assertTrue(report.newPages.isEmpty())
        val after = lines(out, 0)
        assertEquals("ACME Ltd - Yearly report", after.first().text.trim())
        assertEquals(before.first().left, after.first().left, 0.5f)
        assertEquals(before.first().baseline, after.first().baseline, 0.5f)
        val t = text(out, 0)
        assertFalse(t, "Quarterly" in t || "Page 1 of 3" in t)
        val body = { ls: List<PdfTextEditor.TextLine> -> ls.filter { it.baseline in 60f..800f }.map { Triple(it.text, it.left, it.baseline) } }
        assertEquals(body(before), body(after))
        assertTrue("Quarterly" in text(out, 1))
    }

    @Test
    fun aPageInsertedForLongerTextHasTheChangedHeader() {
        val input = DocFixtures.report(dir)
        val m = model(input)
        val head = running(m, 0, top = true)
        val (b, k) = find(m, 0, "Section")
        val long = b.paragraphs[k].let { p -> p.withText(List(40) { p.text }.joinToString(" ")) }
        val edited = m.withBlock(0, head.edited(listOf(head.paragraphs.single().withText("ACME Ltd - Yearly report")))).withBlock(0, b.edited(b.paragraphs.take(k) + long))
        val (out, report) = save(input, edited, "headerlong.pdf")
        assertTrue(report.newPages.isNotEmpty())
        for (page in report.newPages) {
            val t = text(out, page)
            assertTrue(t.take(80), "Yearly" in t && "Quarterly" !in t && "Page 1 of 3" in t)
        }
    }

    @Test
    fun textAddedJustAboveOtherTextOrInTheBottomMarginStaysOnItsPage() {
        val input = DocR2Fixtures.article(dir)
        val m = model(input)
        fun added(id: Int, top: Float, vararg words: String): TextBlock {
            val region = DocRect(72f, top, 392f, top + 14f)
            return TextBlock(id, region, 0, 99, words.map { DocParagraph(listOf(DocRun(it, RunStyle.PLAIN)), region) }, dirty = true)
        }
        val edited = m.withNewBlock(0, added(900, 20f, "Above one", "Above two", "Above three", "Above four")).withNewBlock(0, added(901, 815f, "In the margin"))
        val (out, report) = save(input, edited, "added.pdf")
        assertEquals(emptyList<Int>(), report.newPages)
        val t = PDDocument.load(out).use { d -> PdfTextEditor.spans(d, 0).joinToString("|") { it.text } }
        for (words in listOf("Above one", "Above two", "Above three", "Above four", "In the margin")) assertTrue("$words in $t", words in t)
    }

    @Test
    fun aStyleOnPartOfALineInAnIndianScriptIsSaved() {
        val input = DocR2Fixtures.article(dir)
        val m = model(input)
        val options = DocSaver.Options(shaper = blocks)
        fun content(name: String, change: (RunStyle) -> RunStyle, all: Boolean = false): String {
            val edited = replaceParagraph(m, "Charlie") { p ->
                val plain = p.runs.first().style
                listOf(p.copy(runs = listOf(DocRun("नमस्ते ", if (all) change(plain) else plain), DocRun("दुनिया", change(plain)), DocRun(" and more", plain))))
            }
            val (out, _) = save(input, edited, name, options)
            val t = text(out, 0)
            assertTrue(t, "नमस्ते" in t && "दुनिया" in t && "more" in t)
            return PDDocument.load(out).use { String(it.getPage(0).contents.readBytes(), Charsets.ISO_8859_1) }
        }
        val red = Regex("""0?\.78\d* 0(\.0)? 0(\.0)? (rg|sc|scn)\s""")
        val fills = Regex("""\sf\s""")
        val plain = content("shapedplain.pdf", { it })
        assertFalse(red.containsMatchIn(plain))
        val coloured = content("shapedred.pdf", { it.copy(colour = 0xC80000) })
        assertTrue(Regex(""".{0,20}(rg|scn?)\s""").findAll(coloured).map { it.value }.distinct().joinToString(), red.containsMatchIn(coloured))
        val under = content("shapedunder.pdf", { it.copy(underline = true) })
        assertTrue(fills.findAll(under).count() > fills.findAll(plain).count())
    }

    private fun abs(v: Float) = kotlin.math.abs(v)
}
