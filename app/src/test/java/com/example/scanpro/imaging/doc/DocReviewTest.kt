package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.edit.doc.DocRange
import com.example.scanpro.feature.tools.edit.doc.DocSnapshot
import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.pdmodel.PDResources
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The review of Edit PDF's pages, tables and text that flows on (F1054-F1059): each what went wrong, on a PDF made for it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DocReviewTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private val h = 842f
    private val xs = listOf(50f, 200f, 350f, 500f)
    private val ys = listOf(120f, 140f, 160f, 180f, 200f)
    private val grid = listOf(listOf("Name", "Plan", "Status"), listOf("Asha", "Beta", "Open"), listOf("Ravi", "Gamma", "Closed"), listOf("Mira", "Delta", "New"))
    private val editor = DocExtractor.Options(emptyTables = true)
    private val hindi = "हिन्दी"

    /** Words of Indian scripts as shapes, as the app writes them. */
    private val options = DocSaver.Options(shaper = object : PdfTextEditor.Shaper {
        override fun width(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean) = text.length * 0.6f
        override fun outline(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean) =
            text.indices.filter { !text[it].isWhitespace() }.map { i -> floatArrayOf(i * 0.6f, 0f, i * 0.6f + 0.5f, 0f, i * 0.6f + 0.5f, 0.7f, i * 0.6f, 0.7f) }
    })

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docreview").apply { deleteRecursively(); mkdirs() }
    }

    private fun PDPageContentStream.words(x: Float, y: Float, s: String, size: Float = 10f) { beginText(); setFont(PDType1Font.HELVETICA, size); newLineAtOffset(x, h - y); showText(s); endText() }

    /** A line, a ruled table of four rows, and a line under it; [more] adds to the page. */
    private fun table(name: String, more: (PDDocument, PDPage) -> Unit = { _, _ -> }): File {
        val doc = PDDocument()
        val page = PDPage(PDRectangle(595f, h)).also(doc::addPage)
        PDPageContentStream(doc, page).use { cs ->
            cs.words(50f, 80f, "Our customers")
            cs.setLineWidth(0.8f)
            ys.forEach { y -> cs.moveTo(xs.first(), h - y); cs.lineTo(xs.last(), h - y); cs.stroke() }
            xs.forEach { x -> cs.moveTo(x, h - ys.first()); cs.lineTo(x, h - ys.last()); cs.stroke() }
            grid.forEachIndexed { r, row -> row.forEachIndexed { c, s -> cs.words(xs[c] + 4f, ys[r] + 14f, s) } }
            cs.words(50f, 230f, "Read the terms")
        }
        more(doc, page)
        return File(dir, "$name.pdf").also { f -> doc.use { it.save(f) } }
    }

    private fun read(f: File, how: DocReading? = null) = PDDocument.load(f).use { DocExtractor.extract(it, editor, how) }
    private var n = 0
    private fun save(f: File, m: DocModel, before: DocModel): Pair<DocSaver.Report, File> {
        val out = File(dir, "out${n++}.pdf")
        return DocSaver.saveTo(f, m, out, options, original = before) to out
    }
    private fun change(f: File, op: TableOp, at: Int): Pair<DocSaver.Report, File> {
        val m = read(f)
        return save(f, m.withBlock(0, m.pages[0].tables.single().copy(change = TableChange(op, at))), m)
    }
    private fun lines(f: File) = PDDocument.load(f).use { PdfTextEditor.lines(it, 0) }
    private fun baseline(f: File, word: String): Float? = lines(f).flatMap { l -> l.runs.map { it.text to it.baseline } }.firstOrNull { word in it.first }?.second

    /** [table] with the cell "Beta" typed over in Hindi, as the app saves it. */
    private fun withHindi(): File {
        val f = table("hindi")
        val m = read(f)
        val b = m.pages[0].tables.single().cellBlocks.single { it.text == "Beta" }
        return save(f, m.withBlock(0, b.edited(b.paragraphs.map { it.copy(runs = listOf(DocRun(hindi, it.runs.first().style))) })), m).second
    }

    @Test fun shapedWordsStayInTheirRowWhenAnotherIsAdded() {
        val f = withHindi()
        val was = baseline(f, hindi)!!
        assertEquals(baseline(f, "Asha")!!, was, 1f)
        val (report, under) = change(f, TableOp.ADD_ROW, 1)
        assertNull("${report.refused}", report.refused)
        assertEquals("under its row: it stays", was, baseline(under, hindi)!!, 0.6f)
        assertTrue("the row below goes down", baseline(under, "Ravi")!! > baseline(f, "Ravi")!! + 10f)
        val (_, over) = change(f, TableOp.ADD_ROW, 0)
        assertEquals("over its row: it goes down with it", baseline(over, "Asha")!!, baseline(over, hindi)!!, 1f)
    }

    @Test fun shapedWordsGoWithTheirRowOrTable() {
        val f = withHindi()
        val (report, without) = change(f, TableOp.DELETE_ROW, 1)
        assertNull("${report.refused}", report.refused)
        assertNull("gone with its row", baseline(without, hindi))
        val (_, above) = change(f, TableOp.DELETE_ROW, 2)
        assertEquals("the row below it: it stays", baseline(f, hindi)!!, baseline(above, hindi)!!, 0.6f)
        val (_, gone) = change(f, TableOp.DELETE_TABLE, 0)
        assertEquals(listOf("Our customers", "Read the terms"), lines(gone).map { it.text })
        assertEquals("the text closes up as it does without Hindi", baseline(change(table("plain"), TableOp.DELETE_TABLE, 0).second, "Read the terms")!!, baseline(gone, "Read the terms")!!, 1f)
    }

    @Test fun shapedWordsUnderATextThatGrowsGoDownWithTheRest() {
        val doc = PDDocument()
        val page = PDPage(PDRectangle(595f, h)).also(doc::addPage)
        PDPageContentStream(doc, page).use { cs ->
            cs.words(72f, 100f, "The first paragraph is short.", 11f); cs.words(72f, 150f, "The second one is short too.", 11f); cs.words(72f, 200f, "The last one ends the page.", 11f)
        }
        val plain = File(dir, "three.pdf").also { file -> doc.use { it.save(file) } }
        fun retyped(f: File, was: String, now: String): File {
            val m = read(f)
            val b = m.pages[0].textBlocks.single { was in it.text }
            return save(f, m.withBlock(0, b.edited(b.paragraphs.map { p -> if (was in p.text) p.copy(runs = listOf(DocRun(now, p.runs.first().style))) else p })), m).second
        }
        val f = retyped(plain, "second", "$hindi $hindi")
        val out = retyped(f, "first", (1..40).joinToString(" ") { "longer$it" })
        val down = baseline(out, "last")!! - baseline(f, "last")!!
        assertTrue("$down", down > 20f)
        assertEquals(down, baseline(out, hindi)!! - baseline(f, hindi)!!, 1f)
    }

    private fun marks(f: File) = PDDocument.load(f).use { d -> d.getPage(0).annotations.map { it.subtype to (h - it.rectangle.upperRightY) } }

    @Test fun linksAndMarksGoWithTheRowOrTableTheyAreIn() {
        val f = table("marks") { _, page ->
            val box = PDRectangle(xs[0] + 3f, h - ys[1] - 17f, 40f, 13f)
            val other = PDRectangle(xs[0] + 3f, h - ys[2] - 17f, 40f, 13f)
            fun link(r: PDRectangle, to: String) = PDAnnotationLink().apply { rectangle = r; action = PDActionURI().apply { uri = to } }
            val mark = PDAnnotationTextMarkup(PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT).apply { rectangle = box; quadPoints = floatArrayOf(box.lowerLeftX, box.upperRightY, box.upperRightX, box.upperRightY, box.lowerLeftX, box.lowerLeftY, box.upperRightX, box.lowerLeftY) }
            page.annotations = listOf(link(box, "mailto:asha@example.org"), mark, link(other, "mailto:ravi@example.org"))
        }
        val (report, without) = change(f, TableOp.DELETE_ROW, 1)
        assertNull(report.refused)
        assertEquals("only the next row's link, where that row is now", listOf("Link"), marks(without).map { it.first })
        assertEquals(ys[1] + 4f, marks(without).single().second, 1f)
        assertFalse("the address is not in the file", "asha@example.org" in String(without.readBytes(), Charsets.ISO_8859_1))
        assertEquals(emptyList<Any>(), marks(change(f, TableOp.DELETE_TABLE, 0).second))
    }

    @Test fun aTableWithFormFieldsIsLeftAsItIs() {
        val f = table("fields") { doc, page ->
            val form = PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }
            form.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }
            form.defaultAppearance = "/Helv 10 Tf 0 g"
            val field = PDTextField(form).apply { partialName = "status" }
            val w = field.widgets[0]
            w.rectangle = PDRectangle(xs[2] + 50f, h - ys[3] + 3f, 80f, 14f); w.page = page
            page.annotations = listOf(w)
            form.fields = listOf(field)
        }
        for ((op, at) in listOf(TableOp.ADD_ROW to 0, TableOp.DELETE_ROW to 1, TableOp.ADD_COLUMN to 0, TableOp.DELETE_TABLE to 0))
            assertEquals("$op", DocSaver.StopReason.TABLE_SHAPE, change(f, op, at).first.refused)
    }

    /** A cover, and pages with a head and a page number. */
    private fun report(): File {
        val doc = PDDocument()
        for (i in 0..2) {
            val page = PDPage(PDRectangle(595f, h)).also(doc::addPage)
            PDPageContentStream(doc, page).use { cs ->
                if (i == 0) cs.words(72f, 300f, "The year in numbers", 24f) else {
                    cs.words(72f, 40f, "Annual report 2026")
                    DocR2Fixtures.wrap("Page $i tells of the work done in the year and of what it cost, in plain words and with the sums at the end of it.", 440f).forEachIndexed { k, l -> cs.words(72f, 62f + 14f * k, l, 11f) }
                    cs.words(290f, 815f, "${i + 1}")
                }
            }
        }
        return File(dir, "report.pdf").also { f -> doc.use { it.save(f) } }
    }

    @Test fun keptStepsGoBackOnTheWordsTheyWereOn() {
        val f = report()
        val before = read(f)
        val (report, copy) = save(f, before.copy(pages = before.pages.map { if (it.index == 0) it.copy(blanksAfter = 1) else it }), before)
        // As the session reads its working copy: the pages nobody touched are known.
        val was = before.pages.associateBy { it.index }
        val known = report.untouched.mapNotNull { (now, old) -> was[old]?.let { now to it.copy(index = now) } }.toMap()
        val now = PDDocument.load(copy).use { DocExtractor.extractRest(it, known, editor, before.bodySize) }
        assertEquals(4, now.pages.size)
        val body = now.pages[2].textBlocks.single { "tells of" in it.text }
        val edited = now.withBlock(2, body.edited(body.paragraphs.map { p -> p.copy(runs = p.runs.map { it.copy(text = it.text.replace("plain", "simple")) }) }))
        val kept = DocSnapshot(listOf(now, edited), 1, now).encode()
        // The app was ended: the copy is read whole again.
        val again = read(copy, DocSnapshot.reading(kept))
        assertEquals("read as it was", now.pages.map { p -> p.editBlocks.map { it.id to it.text } }, again.pages.map { p -> p.editBlocks.map { it.id to it.text } })
        val back = DocSnapshot.decode(kept, again)!!.current
        assertEquals(edited.pages[2].textBlocks.map { it.text }, back.pages[2].textBlocks.map { it.text })
        // Read otherwise all the same: the change is never put on other words.
        val otherwise = read(copy)
        val put = DocSnapshot.decode(kept, otherwise)!!.current
        val texts = put.pages[2].textBlocks.map { it.text }
        assertTrue("$texts", texts.count { "tells of" in it } == 1 && texts.any { it.trim() == "2" || it.trim() == "3" || "tells" in it })
        assertEquals("no block holds what was another's", otherwise.pages[2].textBlocks.filter { "tells of" !in it.text }.map { it.text }, put.pages[2].textBlocks.filter { "tells of" !in it.text }.map { it.text })
    }

    /** Two pages, the second with [head] by itself at its top; words typed on the first have no more room there. Each page's lines after that. */
    private fun flowed(name: String, head: String, size: Float, words: Int = 60): List<List<String>> {
        fun paragraph(page: Int, k: Int) = (1..55).joinToString(" ") { "p${page}n${k}w$it" } + "."
        val doc = PDDocument()
        for (i in 0..1) {
            val page = PDPage(PDRectangle(595f, h)).also(doc::addPage)
            PDPageContentStream(doc, page).use { cs ->
                if (i == 1) cs.words(72f, 50f, head, size)
                var y = 80f
                for (k in 1..(if (i == 0) 7 else 3)) { for (l in DocR2Fixtures.wrap(paragraph(i, k), 440f)) { cs.words(72f, y, l, 11f); y += 14.3f }; y += 10f }
            }
        }
        val f = File(dir, "$name.pdf").also { file -> doc.use { it.save(file) } }
        val m = read(f)
        val b = m.pages[0].textBlocks.first { "p0n2" in it.text }
        val more = " " + (1..words).joinToString(" ") { "added$it" }
        val edited = m.withBlock(0, b.edited(b.paragraphs.map { p -> if ("p0n2" in p.text) p.copy(runs = p.runs.dropLast(1) + p.runs.last().let { it.copy(text = it.text + more) }) else p }))
        val (_, out) = save(f, edited, m)
        val pages = PDDocument.load(out).use { d -> (0 until d.numberOfPages).map { i -> PdfTextEditor.lines(d, i).sortedBy { it.baseline }.map { it.text } } }
        assertEquals("every word is there", 10 * 55 + words, pages.flatten().flatMap { it.split(' ') }.count { it.startsWith("p0n") || it.startsWith("p1n") || it.startsWith("added") })
        return pages
    }

    @Test fun wordsThatGoOnComeUnderTheNextPagesHead() {
        val pages = flowed("letter", "Mr Smith, 12 May 2026", 11f)
        assertEquals("no page is put in", 2, pages.size)
        assertEquals("the head is still the first line of its page: ${pages[1].take(4)}", "Mr Smith, 12 May 2026", pages[1].first())
        assertTrue(pages[1][1].startsWith("p0n"))
    }

    /** A heading there may begin a part of the text: the words do not go under it, they get a page of their own as before. */
    @Test fun butNotUnderAHeading() {
        val pages = flowed("part", "What it cost", 14f, words = 240)
        assertEquals(3, pages.size)
        assertTrue(pages[1].all { it.startsWith("p0n") })
        assertEquals("What it cost", pages[2].first()); assertTrue(pages[2][1].startsWith("p1n1"))
    }

    @Test fun cellsAreReadRowByRow() {
        val doc = PDDocument()
        val page = PDPage(PDRectangle(595f, h)).also(doc::addPage)
        PDPageContentStream(doc, page).use { cs ->
            cs.setLineWidth(0.8f)
            val tops = listOf(100f, 150f, 200f)
            tops.forEach { y -> cs.moveTo(xs.first(), h - y); cs.lineTo(xs.last(), h - y); cs.stroke() }
            xs.forEach { x -> cs.moveTo(x, h - tops.first()); cs.lineTo(x, h - tops.last()); cs.stroke() }
            for (r in 0..1) {
                cs.words(54f, tops[r] + 29f, "left$r"); cs.words(354f, tops[r] + 44f, "right$r")
                for (k in 0..2) cs.words(204f, tops[r] + 15f + 12f * k, "middle$r$k")
            }
        }
        val f = File(dir, "rows.pdf").also { file -> doc.use { it.save(file) } }
        val m = read(f)
        assertNotNull(m.pages[0].tables.singleOrNull())
        assertEquals(listOf("left0", "middle0", "right0", "left1", "middle1", "right1"), DocRange.order(m.pages[0]).map { it.text.take(if ("middle" in it.text) 7 else 6) })
        val text = DocRange.text(DocRange.parts(m, DocRange.all(m)!!))
        assertTrue(text, Regex("left0\tmiddle00\\s+middle01\\s+middle02\tright0\nleft1\t.*", RegexOption.DOT_MATCHES_ALL).matches(text))
    }
}
