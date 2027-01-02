package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfOwnLetters
import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDFontFactory
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F1064 to F1081: what went wrong when every kind of text of 105 real PDFs was changed and saved, each made again here with
 * made-up words.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DocRealPdfTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private val reg get() = PDType1Font.HELVETICA
    private val bold get() = PDType1Font.HELVETICA_BOLD

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docreal").apply { deleteRecursively(); mkdirs() }
    }

    /** Draws with distances from the top of the page, as the app counts them. */
    private inner class Pen(val doc: PDDocument, val page: PDPage, val cs: PDPageContentStream) {
        val h = page.mediaBox.height
        fun text(x: Float, base: Float, s: String, font: PDFont = reg, size: Float = 11f) {
            cs.beginText(); cs.setFont(font, size); cs.newLineAtOffset(x, h - base); cs.showText(s); cs.endText()
        }
        fun centred(middle: Float, base: Float, s: String, font: PDFont = reg, size: Float = 11f) = text(middle - font.getStringWidth(s) / 2000f * size, base, s, font, size)
        /** [text] in lines of [width], the first at [base]; the baseline after the last one. */
        fun lines(x: Float, base: Float, text: String, width: Float, size: Float = 11f, lead: Float = 14f): Float {
            var y = base
            for (l in DocR2Fixtures.wrap(text, width, reg, size)) { text(x, y, l, reg, size); y += lead }
            return y
        }
        fun fill(r: DocRect, red: Float, green: Float, blue: Float) {
            cs.setNonStrokingColor(red, green, blue); cs.addRect(r.left, h - r.bottom, r.width, r.height); cs.fill(); cs.setNonStrokingColor(0f, 0f, 0f)
        }
        fun line(x0: Float, y0: Float, x1: Float, y1: Float) { cs.setLineWidth(0.8f); cs.moveTo(x0, h - y0); cs.lineTo(x1, h - y1); cs.stroke() }
        fun picture(r: DocRect) = cs.drawImage(PDImageXObject(doc, ByteArrayInputStream(DocFixtures.jpeg()!!), COSName.DCT_DECODE, 40, 20, 8, PDDeviceRGB.INSTANCE), r.left, h - r.bottom, r.width, r.height)
    }

    private fun pdf(name: String, height: Float = 842f, draw: Pen.() -> Unit): File = File(dir, "$name.pdf").also { file ->
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle(595f, height)); doc.addPage(page)
            PDPageContentStream(doc, page).use { Pen(doc, page, it).draw() }
            doc.save(file)
        }
    }

    private class Saved(val report: DocSaver.Report, val before: DocModel, val now: DocModel, val lines: List<List<PdfTextEditor.TextLine>>, val drawn: List<List<DocObjects.PageObject>>) {
        fun line(word: String, page: Int = 0) = lines[page].firstOrNull { word in it.text } ?: error("$word is not in ${lines[page].map { it.text }}")
        fun run(word: String, page: Int = 0) = lines[page].flatMap { it.runs }.firstOrNull { word in it.text } ?: error("$word is not in ${lines[page].map { it.text }}")
        fun words() = lines.flatten().joinToString(" ") { it.text }
        fun onePage() = assertEquals("pages put in", emptyList<Int>(), report.newPages)
    }

    private fun linesOf(file: File) = PDDocument.load(file).use { d -> List(d.numberOfPages) { PdfTextEditor.lines(d, it) } }
    private fun read(file: File) = PDDocument.load(file).use { DocExtractor.extract(it) }
    private fun block(m: DocModel, word: String) = m.pages[0].textBlocks.firstOrNull { b -> b.paragraphs.any { word in it.text } } ?: error("$word is in no text of ${m.pages[0].textBlocks.map { it.text }}")

    /** Saves [file] with the paragraph that has [word] in it changed by [change]. */
    private fun saved(file: File, word: String, change: (String) -> String): Saved = saved(file, word to change)

    /** Saves [file] with each paragraph that has one of those words in it changed. */
    private fun saved(file: File, vararg changes: Pair<String, (String) -> String>): Saved {
        val before = read(file)
        val edited = changes.fold(before) { m, (word, change) ->
            val b = block(m, word)
            m.withBlock(0, b.edited(b.paragraphs.map { if (word in it.text) it.withText(change(it.text)) else it }))
        }
        val out = File(dir, "${file.nameWithoutExtension}_out.pdf")
        val report = DocSaver.saveTo(file, edited, out, original = before)
        return Saved(report, before, read(out), linesOf(out), PDDocument.load(out).use { d -> List(d.numberOfPages) { DocObjects.scan(d, it) } })
    }

    private val grow = "and this line has grown by a good many more words than there ever was room for on it "
    private val para = "The committee met on the first floor to go over the plans for the new building, and agreed that the work should start as soon as the rains are over and the road is dry."

    @Test fun lettersThePdfGivesNoRoomAreWrittenWithAnotherFont() {
        // Word lists a font for the spaces and hyphens of a line; its letters have no width of their own (F1064).
        val file = pdf("noroom") {
            val narrow = PDFontFactory.createFont(COSDictionary().apply {
                setItem(COSName.TYPE, COSName.FONT); setItem(COSName.SUBTYPE, COSName.TRUE_TYPE); setName(COSName.BASE_FONT, "ArialMT")
                setInt(COSName.FIRST_CHAR, 32); setInt(COSName.LAST_CHAR, 45); setItem(COSName.ENCODING, COSName.WIN_ANSI_ENCODING)
                setItem(COSName.WIDTHS, COSArray().apply { for (c in 32..45) add(COSInteger.get(if (c == 32) 278 else if (c == 45) 333 else 0)) })
                setItem(COSName.FONT_DESC, COSDictionary().apply {
                    setItem(COSName.TYPE, COSName.FONT_DESC); setName(COSName.FONT_NAME, "ArialMT"); setInt(COSName.FLAGS, 32); setInt(COSName.ITALIC_ANGLE, 0)
                    setInt(COSName.ASCENT, 905); setInt(COSName.DESCENT, -210); setInt(COSName.CAP_HEIGHT, 728); setInt(COSName.STEM_V, 80)
                    setItem(COSName.FONT_BBOX, COSArray().apply { listOf(-665, -210, 2000, 728).forEach { add(COSInteger.get(it.toLong())) } })
                })
            })
            text(72f, 100f, "- - -", narrow, 12f); lines(72f, 140f, para, 440f)
        }
        val s = saved(file, "- - -") { "- - - minutes" }
        val run = s.line("minutes")
        assertTrue("the word is ${run.right - run.left} wide", run.right - run.left > 50f)
    }

    @Test fun blankRoomFurtherDownTakesUpWhatATitleGrewBy() {
        val file = pdf("blankroom", 420f) {
            text(72f, 70f, "Certificate of attendance", bold, 16f)
            lines(72f, 110f, para, 440f)
            text(72f, 260f, "Signed by the head teacher"); text(72f, 360f, "Date and place")
        }
        val s = saved(file, "Certificate") { "$it $grow$grow$grow" }
        s.onePage()
        val lines = s.lines[0]
        assertTrue("the last line is at ${lines.maxOf { it.bottom }}", lines.maxOf { it.bottom } < 400f)
        lines.sortedBy { it.baseline }.zipWithNext { a, b -> assertTrue("'${a.text}' and '${b.text}' are ${b.baseline - a.baseline} apart", b.baseline - a.baseline > 10f) }
    }

    @Test fun aCroppedPictureOnANewPageKeepsItsCrop() {
        val file = pdf("crop") {
            var y = 80f
            for (i in 1..9) y = lines(72f, y, "Part $i. $para", 440f) + 8f
            cs.saveGraphicsState(); cs.addRect(72f, h - 780f, 60f, 90f); cs.clip(); picture(DocRect(40f, 660f, 280f, 790f)); cs.restoreGraphicsState()
        }
        val s = saved(file, "Part 2.") { "$it $grow$grow$grow$grow$grow" }
        assertEquals(1, s.report.newPages.size)
        val seen = s.drawn.flatten().single { it.kind == DocObjects.Kind.IMAGE }.seen
        assertEquals("still cut to 60 wide", 60f, seen.width, 1f); assertEquals(90f, seen.height, 1f)
    }

    @Test fun aFormFieldGoesWithTheTextRoundIt() {
        val file = pdf("field") {
            lines(72f, 100f, para, 440f)
            text(72f, 180f, "Name of applicant:"); text(72f, 220f, "Address:")
        }
        fun fields(f: File) = PDDocument.load(f).use { d -> d.documentCatalog.acroForm.fields.associate { it.partialName to it.widgets.single().rectangle.let { r -> 842f - r.upperRightY } } }
        val form = File(dir, "form.pdf")
        PDDocument.load(file).use { d ->
            val acro = PDAcroForm(d).also { d.documentCatalog.acroForm = it }
            acro.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), reg) }; acro.defaultAppearance = "/Helv 0 Tf 0 g"
            for ((name, y) in listOf("name" to 168f, "address" to 208f)) PDTextField(acro).apply {
                partialName = name; defaultAppearance = "/Helv 10 Tf 0 g"; acro.fields.add(this)
                widgets[0].apply { rectangle = PDRectangle(200f, 842f - y - 16f, 200f, 16f); page = d.getPage(0); d.getPage(0).annotations.add(this) }
            }
            d.save(form)
        }
        val s = saved(form, "The committee") { "$it $grow$grow" }
        val by = s.line("Name of applicant").baseline - 180f
        assertTrue("the text went down by $by", by > 20f)
        val was = fields(form); val now = fields(File(dir, "form_out.pdf"))
        for ((name, top) in was) assertEquals("$name goes with its words", top + by, now.getValue(name), 1f)
    }

    @Test fun textStaysInsideTheFrameOfThePage() {
        val file = pdf("sheet") {
            fill(DocRect(30f, 30f, 565f, 812f), 0.9f, 0.95f, 1f)
            var y = 80f
            for (i in 1..4) y = lines(72f, y, "Part $i. $para", 440f) + 8f
        }
        val s = saved(file, "Part 1.") { "$it $grow$grow" }
        s.onePage()
        val sheet = s.drawn[0].filter { it.kind == DocObjects.Kind.PATH }.maxByOrNull { it.seen.height }!!.seen
        assertEquals("the coloured sheet stays where it is", 30f, sheet.top, 0.5f); assertEquals(812f, sheet.bottom, 0.5f)
    }

    @Test fun theBoxRoundAChangedTextGrowsWithIt() {
        val file = pdf("box") {
            fill(DocRect(60f, 80f, 535f, 125f), 1f, 0.95f, 0.8f)
            lines(72f, 98f, "Note. $para".take(150), 440f)
            lines(72f, 160f, para, 440f)
        }
        val s = saved(file, "Note.") { "$it $grow$grow$grow" }
        val box = s.drawn[0].filter { it.kind == DocObjects.Kind.PATH && it.seen.width > 400f }.minByOrNull { it.seen.top }!!.seen
        val last = s.lines[0].filter { "grown" in it.text || "room" in it.text }.maxOf { it.bottom }
        assertEquals("its top stays", 80f, box.top, 1f)
        assertTrue("the box ends at ${box.bottom}, its text at $last", box.bottom >= last)
        val under = s.lines[0].last { "The committee" in it.text }
        assertTrue("what is under it makes room: ${under.top}", under.top > box.bottom)
    }

    @Test fun aRunningFootKeepsItsWordsAtBothEnds() {
        val file = pdf("foot") {
            lines(72f, 100f, para, 440f)
            text(72f, 815f, "District office", reg, 9f); text(500f, 815f, "Page 4", reg, 9f)
        }
        val s = saved(file, "District office") { it.replace("District office", "State office") }
        assertEquals(72f, s.run("State").left, 1f); assertEquals("the page number stays at its end", 500f, s.run("Page").left, 2f)
    }

    @Test fun aShortLineThatEndsAParagraphStaysInItsColumn() {
        // Two columns with a short last line on the left: the right column's line is not its second half (F1072).
        val file = pdf("columns") {
            lines(60f, 100f, "$para $para It is so.", 220f); lines(320f, 100f, "$para $para $para", 220f)
        }
        val s = saved(file, "It is so.") { it.replace("It is so.", "It is done.") }
        val right = s.before.pages[0].textBlocks.filter { it.region.left > 300f }
        assertTrue("the right column is text of its own", right.isNotEmpty())
        assertTrue(s.run("done").left < 280f)
        for (l in s.lines[0].flatMap { it.runs }.filter { it.left > 300f }) assertTrue(l.text, l.right < 560f)
    }

    @Test fun textBesideAPictureAndTheCaptionUnderItAreTwoTexts() {
        val file = pdf("caption") {
            picture(DocRect(60f, 100f, 260f, 240f))
            lines(290f, 110f, para, 240f)
            text(60f, 254f, "Picture 1. The road in May", reg, 10f)
        }
        val m = read(file)
        assertTrue("the caption is a text of its own", block(m, "Picture 1").id != block(m, "The committee").id)
        val s = saved(file, "Picture 1") { "$it and in June" }
        assertEquals(60f, s.run("Picture").left, 1f)
        assertEquals("the words beside it stay", 290f, s.run("committee").left.coerceAtLeast(290f), 30f)
    }

    @Test fun aTitleOverTwoColumnsPushesBothDown() {
        val file = pdf("overtwo") {
            text(60f, 80f, "Village news from the north bank and the south bank", bold, 18f)
            lines(60f, 112f, "$para $para", 220f); lines(320f, 112f, "$para $para $para", 220f)
        }
        val s = saved(file, "Village news") { "$it $grow$grow" }
        val title = s.lines[0].filter { it.size > 15f }.maxOf { it.bottom }
        val columns = s.lines[0].flatMap { it.runs }.filter { it.span.fontSize < 15f }
        assertTrue("the columns start at ${columns.minOf { it.top }}, the title ends at $title", columns.minOf { it.top } > title - 2f)
        assertEquals("both by as much", columns.filter { it.left < 300f }.minOf { it.baseline }, columns.filter { it.left > 300f }.minOf { it.baseline }, 0.5f)
        s.onePage()
    }

    @Test fun aChartAndItsCaptionGoDownTogether() {
        val file = pdf("chart") {
            lines(72f, 90f, para, 440f)
            val chart = PDFormXObject(doc).apply { bBox = PDRectangle(300f, 120f); resources = PDResources().apply { put(COSName.getPDFName("F1"), reg) } }
            chart.stream.createOutputStream().use { it.write("0.2 0.5 0.8 rg 40 20 60 80 re f 160 20 60 50 re f 0 g BT /F1 9 Tf 50 6 Td (North) Tj 120 0 Td (South) Tj ET".toByteArray()) }
            cs.saveGraphicsState(); cs.transform(com.tom_roush.pdfbox.util.Matrix.getTranslateInstance(72f, h - 280f)); cs.drawForm(chart); cs.restoreGraphicsState()
            text(72f, 296f, "Chart 1. Rain in the north and the south", reg, 10f)
            lines(72f, 330f, para.replace("committee", "council"), 440f)
        }
        val s = saved(file, "The committee") { "$it $grow$grow" }
        val by = s.line("Chart 1").baseline - 296f
        assertTrue("the caption went down by $by", by > 20f)
        val chart = s.drawn[0].single { it.kind == DocObjects.Kind.FORM }.seen
        assertEquals("the chart with it", 280f + by, chart.bottom, 1.5f)
        assertEquals("its own words in it", 274f + by, s.run("North").baseline, 1.5f)
        assertEquals("and the text under it", 330f + by, s.line("The council").baseline, 1.5f)
    }

    @Test fun aFontDrawnOnAnotherGridIsMeasuredByThePdfsWidths() {
        val file = pdf("boxes") { text(72f, 100f, "ABAB", OwnFontPdfs.boxes(doc), 20f); lines(72f, 140f, para, 440f) }
        PDDocument.load(file).use { d ->
            val font = d.getPage(0).resources.let { r -> r.fontNames.map { r.getFont(it) }.first { "Box" in it.name } }
            assertEquals("four letters of 600", 2400f, PdfOwnLetters.stringWidth(font, "ABAB"), 1f)
        }
    }

    @Test fun aTextIsNoWiderThanThePaper() {
        // Rows of dots that go on past the paper's edge, where nobody sees them (F1078).
        val file = pdf("dots") {
            text(72f, 80f, "Form to be filled in", bold, 14f)
            for ((i, s) in listOf("Name", "Father's name", "Village", "District").withIndex()) text(72f, 110f + 20f * i, s + " " + ".".repeat(190))
        }
        val s = saved(file, "Form to be") { "$it $grow$grow" }
        for (l in s.lines[0].filter { it.size > 13f }) assertTrue("'${l.text}' ends at ${l.right}", l.right < 590f)
    }

    @Test fun centredLinesOffTheMiddleKeepTheirOwnMiddle() {
        val file = pdf("poster") {
            lines(40f, 90f, para, 515f)
            centred(420f, 200f, "Saturday at seven", bold, 18f); centred(420f, 224f, "in the town hall", bold, 18f); centred(420f, 248f, "doors open at six", bold, 18f)
            lines(40f, 360f, para.replace("committee", "council"), 515f)
        }
        val s = saved(file, "Saturday") { it.replace("Saturday", "Sunday") }
        val l = s.line("Sunday")
        assertEquals("its middle stays", 420f, (l.left + l.right) / 2f, 3f)
    }

    /** A table as Windows' own "Print to PDF" draws it: every line four lines round a thin box, filled. */
    private fun printed(name: String, rows: Int, top: Float, above: Pen.() -> Unit) = pdf(name) {
        above()
        val xs = listOf(72f, 200f, 340f, 520f)
        fun thin(x0: Float, y0: Float, x1: Float, y1: Float) { cs.moveTo(x0, h - y1); cs.lineTo(x1, h - y1); cs.lineTo(x1, h - y0); cs.lineTo(x0, h - y0); cs.closePath(); cs.fill() }
        for (r in 0 until rows) {
            val y = top + r * 24f
            if (r == 0) thin(72f, y, 520f, y + 0.7f)
            thin(72f, y + 24f, 520f, y + 24.7f)
            for (x in xs) thin(x, y, x + 0.7f, y + 24f)
            for (c in 0 until 3) text(xs[c] + 6f, y + 16f, if (r == 0) "Head $c" else "r${r}c$c")
        }
    }

    @Test fun aTablePrintedFromWindowsIsATable() {
        val m = read(printed("printed", 5, 120f) { text(72f, 90f, "Examination dates", bold, 14f) })
        val t = m.pages[0].tables.single()
        assertTrue("with lines", t.ruled); assertEquals(5, t.rows); assertEquals(3, t.cols)
        assertEquals("r3c1", t.grid()[3][1])
    }

    @Test fun aLongTableGoesOnToTheNextPageRowByRow() {
        // 28 rows of 24 fill the page; the title above grows by several lines (F1081).
        val file = printed("rows", 28, 120f) { text(72f, 90f, "Examination dates", bold, 14f) }
        val s = saved(file, "Examination") { "$it $grow$grow$grow$grow" }
        assertEquals("one page more", 1, s.report.newPages.size)
        val first = s.lines[0].count { "c0" in it.text }; val next = s.lines[1].count { "c0" in it.text }
        assertEquals("every row is there once", 27, first + next)
        assertTrue("most of it stays: $first", first >= 22)
        // Each row's words are between the lines they were between.
        for (page in 0..1) {
            val level = s.drawn[page].filter { it.seen.height < 1.5f && it.seen.width > 400f }.map { it.seen.centreY }.sorted()
            for (l in s.lines[page].filter { "c0" in it.text }) {
                val over = level.lastOrNull { it < l.baseline }; val under = level.firstOrNull { it > l.baseline }
                assertTrue("'${l.text}' on page $page is between $over and $under", over != null && under != null && abs(l.baseline - over - 16f) < 1.5f && abs(under - over - 24f) < 1.5f)
            }
        }
    }

    @Test fun rowsThatShareACellGoTogether() {
        fun cell(r: Int, c: Int, span: Int = 1) = DocCell(r, c, rowSpan = span, colSpan = 1, text = "")
        val t = DocTable(1, DocRect(0f, 0f, 200f, 80f), 0, 0, 4, 2, listOf(cell(0, 0), cell(0, 1), cell(1, 0, 2), cell(1, 1), cell(2, 1), cell(3, 0), cell(3, 1)), true, listOf(0f, 100f, 200f), listOf(0f, 20f, 40f, 60f, 80f))
        assertEquals(listOf(0f to 20f, 20f to 60f, 60f to 80f), DocSaver.rowParts(t, emptyList()))
        // A line drawn down all of the table in one go can't be taken apart.
        assertEquals(listOf(0f to 80f), DocSaver.rowParts(t, listOf(DocRect(0f, 0f, 1f, 80f))))
        assertEquals("the line under a row closes it", 0, DocSaver.partOf(listOf(0f to 20f, 20f to 60f), DocRect(0f, 19.6f, 200f, 20.4f)))
    }

    @Test fun shadingWiderThanItsTextGoesWithItButNotAShapeThatRunsOffThePage() {
        val file = pdf("shade") {
            cs.setNonStrokingColor(0.8f, 0f, 0f); cs.moveTo(-20f, h - 40f); cs.lineTo(620f, h - 700f); cs.lineTo(620f, h - 704f); cs.lineTo(-20f, h - 44f); cs.closePath(); cs.fill(); cs.setNonStrokingColor(0f, 0f, 0f)
            lines(72f, 100f, para, 440f)
            fill(DocRect(50f, 200f, 545f, 222f), 0.85f, 0.85f, 0.85f)
            text(72f, 215f, "Next meeting", bold, 12f)
            lines(72f, 250f, para.replace("committee", "council"), 440f)
        }
        val s = saved(file, "The committee") { "$it $grow$grow" }
        val by = s.line("Next meeting").baseline - 215f
        assertTrue("went down by $by", by > 20f)
        val paths = s.drawn[0].filter { it.kind == DocObjects.Kind.PATH }.map { it.seen }
        assertEquals("the grey bar with its words", 200f + by, paths.filter { it.width in 480f..500f }.minOf { it.top }, 1f)
        assertTrue("the slanted line stays: $paths", paths.any { it.height > 600f && it.top < 45f })
    }

    /** A chart as office programs write one: a drawing with a content of its own, its words too. Its foot is at [bottom]. */
    private fun Pen.chart(bottom: Float) {
        val chart = PDFormXObject(doc).apply { bBox = PDRectangle(300f, 120f); resources = PDResources().apply { put(COSName.getPDFName("F1"), reg) } }
        chart.stream.createOutputStream().use { it.write("0.2 0.5 0.8 rg 40 20 60 80 re f 160 20 60 50 re f 0 g BT /F1 9 Tf 50 6 Td (North) Tj 120 0 Td (South) Tj ET".toByteArray()) }
        cs.saveGraphicsState(); cs.transform(com.tom_roush.pdfbox.util.Matrix.getTranslateInstance(72f, h - bottom)); cs.drawForm(chart); cs.restoreGraphicsState()
    }

    private fun chartPage(name: String, bottom: Float) = pdf(name) {
        lines(72f, bottom - 190f, para, 440f)
        chart(bottom)
        text(72f, bottom + 16f, "Chart 1. Rain in the north and the south", reg, 10f)
        if (bottom < 600f) lines(72f, bottom + 50f, para.replace("committee", "council"), 440f)
    }

    @Test fun aChartWithNoRoomLeftGoesToTheNewPageWithItsWords() {
        val s = saved(chartPage("chartnext", 730f), "The committee") { "$it ${grow.repeat(12)}" }
        assertEquals("one page more", listOf(1), s.report.newPages)
        val chart = s.drawn.map { page -> page.filter { it.kind == DocObjects.Kind.FORM } }
        assertEquals("the chart is on the new page, once", listOf(0, 1), chart.map { it.size })
        val foot = chart[1].single().seen.bottom
        assertEquals("with its words in it", foot - 6f, s.run("North", 1).baseline, 1f)
        for (word in listOf("North", "South")) assertEquals("$word is there once", 1, Regex(word).findAll(s.words()).count())
        assertEquals("and its caption under it", foot + 16f, s.line("Chart 1", 1).baseline, 1.5f)
    }

    @Test fun aWordChangedInAChartThatGoesToTheNewPageIsThereOnce() {
        val s = saved(chartPage("chartnextword", 730f), "The committee" to { "$it ${grow.repeat(12)}" }, "North" to { it.replace("North", "Hills") })
        assertFalse("the old word is gone: ${s.words()}", "North" in s.words())
        val left = PDDocument.load(File(dir, "chartnextword_out.pdf")).use { d -> d.document.objects.mapNotNull { it.`object` as? COSStream }.filter { it.getCOSName(COSName.TYPE) != COSName.XREF && "(North)" in it.createInputStream().use { s -> String(s.readBytes(), Charsets.ISO_8859_1) } } }
        assertEquals("and nowhere in the file", 0, left.size)
        for (word in listOf("Hills", "South")) assertEquals("$word is there once: ${s.words()}", 1, Regex(word).findAll(s.words()).count())
        val at = s.lines.indexOfFirst { page -> page.any { "Hills" in it.text } }
        fun bar(o: DocObjects.PageObject) = o.kind != DocObjects.Kind.CLIP && o.seen.height in 40f..130f
        val bars = s.drawn[at].filter(::bar)
        assertTrue("the bars are on the page of its words: ${s.drawn}", bars.isNotEmpty() && s.drawn[1 - at].none(::bar))
        assertEquals("and over them", bars.maxOf { it.seen.bottom } + if (bars.any { it.kind == DocObjects.Kind.FORM }) -6f else 14f, s.run("Hills", at).baseline, 1.5f)
    }

    @Test fun aChartWithAChangedWordStaysInOnePiece() {
        val s = saved(chartPage("chartword", 400f), "The committee" to { "$it $grow$grow" }, "North" to { it.replace("North", "Hills") })
        val by = s.line("Chart 1").baseline - 416f
        assertTrue("the caption went down by $by", by > 20f)
        for (word in listOf("Hills", "South")) assertEquals("$word with the caption", 394f + by, s.run(word).baseline, 1.5f)
        val bars = s.drawn[0].filter { it.kind == DocObjects.Kind.PATH && it.seen.height in 40f..90f }.map { it.seen }
        assertEquals("two bars: $bars", 2, bars.size)
        for (b in bars) assertEquals("the bars with them", 380f + by, b.bottom, 1.5f)
        assertFalse("North" in s.words())
    }

    @Test fun ofTwoDrawingsPlacedAlikeTheRightOneMoves() {
        // Some programs place every drawing with one matrix, and say where it is in its own box (F1083).
        val file = pdf("alike") {
            fun drawn(box: PDRectangle, what: String) = cs.drawForm(PDFormXObject(doc).apply {
                bBox = box; resources = PDResources().apply { put(COSName.getPDFName("F1"), reg) }; stream.createOutputStream().use { it.write(what.toByteArray()) }
            })
            drawn(PDRectangle(480f, h - 60f, 50f, 30f), "0.8 0.1 0.1 rg 480 ${h - 60f} 50 30 re f")
            lines(72f, 110f, para, 440f)
            val y = h - 300f
            drawn(PDRectangle(72f, y, 300f, 120f), "0.2 0.5 0.8 rg 112 ${y + 20f} 60 80 re f 0 g BT /F1 9 Tf 122 ${y + 6f} Td (North) Tj ET")
            text(72f, 316f, "Chart 1. Rain in the north", reg, 10f)
        }
        val s = saved(file, "The committee") { "$it $grow$grow" }
        val by = s.line("Chart 1").baseline - 316f
        assertTrue("the caption went down by $by", by > 20f)
        val forms = s.drawn[0].filter { it.kind == DocObjects.Kind.FORM }.map { it.seen }.sortedBy { it.top }
        assertEquals("the badge stays", 60f, forms[0].bottom, 0.5f)
        assertEquals("the chart goes with its caption", 300f + by, forms[1].bottom, 1.5f)
    }

    /** No line of [page] is printed over another one. */
    private fun Saved.apart(page: Int) {
        val runs = lines[page].flatMap { it.runs }
        for ((k, a) in runs.withIndex()) for (b in runs.drop(k + 1))
            assertFalse("'${a.text}' and '${b.text}' lie over each other on page $page", a.left < b.right - 2f && b.left < a.right - 2f && abs(a.baseline - b.baseline) < 0.6f * minOf(a.span.fontSize, b.span.fontSize))
    }

    private fun twoColumns(name: String, left: Float, right: Float, under: Pen.() -> Unit) = pdf(name) {
        text(60f, 80f, "Village news from the north bank and the south bank", bold, 18f)
        fun column(x: Float, foot: Float, word: String) { var y = 112f; var n = 0; while (y < foot) { text(x, y, "$word line ${n++} of the long report"); y += 14f } }
        column(60f, left, "West"); column(320f, right, "East")
        under()
    }

    @Test fun columnsThatGoOnToANewPageDoNotLieOverEachOther() {
        val file = twoColumns("overnext", 643f, 699f) { lines(60f, 727f, "$para $para", 480f) }
        val s = saved(file, "Village news") { "$it $grow$grow$grow" }
        assertEquals("one page more", listOf(1), s.report.newPages)
        s.apart(0); s.apart(1)
        for (n in 0..37) assertEquals("West line $n", 1, s.lines.flatten().sumOf { l -> Regex("West line $n of").findAll(l.text).count() })
        val words = s.words()
        assertEquals("the text under both is whole", 2, Regex("as soon as").findAll(words).count())
    }

    @Test fun aPictureUnderTwoColumnsIsDrawnOnce() {
        pictureOnce(saved(twoColumns("pictureunder", 587f, 629f) { picture(DocRect(60f, 645f, 540f, 755f)) }, "Village news") { "$it $grow$grow$grow$grow$grow" })
        // With hardly any room over it, and on the same page.
        val near = saved(twoColumns("picturenear", 437f, 479f) { picture(DocRect(60f, 484f, 540f, 594f)) }, "Village news") { "$it $grow$grow" }
        pictureOnce(near)
        near.onePage()
        assertEquals("no text was stopped by it", emptyList<Any>(), near.report.stops)
    }

    @Test fun aTitleWithNoRoomUnderItFillsTheNextPageNotFour() {
        // What is right under it can't go down: a page is put in, and its text is not stopped there by what is under it here.
        val file = pdf("noroomunder") {
            text(60f, 80f, "Village news from the north bank and the south bank", bold, 18f)
            cs.setNonStrokingColor(0.9f, 0.9f, 0.6f); cs.moveTo(0f, h - 98f); cs.lineTo(595f, h - 104f); cs.lineTo(595f, h - 500f); cs.lineTo(0f, h - 500f); cs.closePath(); cs.fill(); cs.setNonStrokingColor(0f, 0f, 0f)
            lines(60f, 130f, "$para $para", 220f); lines(320f, 130f, "$para $para $para", 220f)
        }
        val s = saved(file, "Village news") { "$it $grow$grow$grow" }
        assertEquals("one page put in", listOf(1), s.report.newPages)
        for (page in s.lines.indices) s.apart(page)
    }

    private fun pictureOnce(s: Saved) {
        val pictures = s.drawn.map { page -> page.filter { it.kind == DocObjects.Kind.IMAGE }.map { it.seen } }
        assertEquals("$pictures", 1, pictures.sumOf { it.size })
        for (page in s.lines.indices) {
            s.apart(page)
            for (r in pictures[page]) assertTrue("nothing is written over it", s.lines[page].none { it.baseline - 3f > r.top && it.baseline - 3f < r.bottom })
        }
    }

    @Test fun aChangedCellStaysInItsTableAtThePagesFoot() {
        val file = printed("cellfoot", 5, 605f) { lines(72f, 90f, para, 440f); var y = 741f; for (w in listOf("First", "Second", "Third")) { text(72f, y, "$w note under the table"); y += 14f } }
        val before = read(file)
        val t = before.pages[0].tables.single()
        val cell = t.grid().let { t.cells.first { it.row == 4 && it.col == 0 } }
        val b = t.cellBlocks.first { it.id == cell.blockId }
        val out = File(dir, "cellfoot_out.pdf")
        DocSaver.saveTo(file, before.withBlock(0, b.edited(b.paragraphs.map { it.withText("the words of this one cell are now a good deal longer than they were before, six lines of them") })), out, original = before)
        val lines = linesOf(out)
        val drawn = PDDocument.load(out).use { DocObjects.scan(it, 0) }
        val foot = drawn.filter { it.seen.height < 1.5f && it.seen.width > 400f }.maxOf { it.seen.bottom }
        val last = lines[0].filter { l -> "of them" in l.text || "six" in l.text }
        assertTrue("the whole cell is on the first page: ${lines.map { p -> p.map { it.text } }}", last.isNotEmpty() && lines.drop(1).flatten().none { "of them" in it.text || "six" in it.text })
        assertTrue("and inside its table: ${last.maxOf { it.baseline }} of $foot", last.maxOf { it.baseline } < foot)
        for (w in listOf("First", "Second", "Third")) assertEquals(1, lines.flatten().count { "$w note" in it.text })
    }

    @Test fun aGrownTitleIsNotPrintedOverThePictureUnderIt() {
        val file = pdf("headpicture") {
            text(60f, 60f, "Village news from the north bank and the south bank", bold, 18f)
            picture(DocRect(60f, 122f, 280f, 190f))
            lines(60f, 212f, "$para $para", 220f); lines(320f, 132f, "$para $para $para", 220f)
        }
        val s = saved(file, "Village news") { "$it $grow$grow" }
        val title = s.lines[0].filter { it.size > 15f }.maxOf { it.bottom }
        val picture = s.drawn[0].single { it.kind == DocObjects.Kind.IMAGE }.seen
        assertTrue("the title ends at $title, the picture starts at ${picture.top}", title < picture.top + 2f)
        val left = s.lines[0].flatMap { it.runs }.filter { it.left < 300f && it.span.fontSize < 15f }.minOf { it.baseline }
        assertEquals("its text stays under it", 22f, left - picture.bottom, 1f)
    }

    @Test fun aLargePhotoBetweenTwoTextsIsNoBackground() {
        val file = pdf("bigphoto") {
            text(90f, 70f, "The bridge in spring", bold, 16f)
            picture(DocRect(72f, 90f, 522f, 690f))
            text(90f, 712f, "Seen from the north bank")
        }
        val s = saved(file, "The bridge") { "$it $grow" }
        val photo = s.drawn[0].single { it.kind == DocObjects.Kind.IMAGE }.seen
        val title = s.lines[0].filter { it.size > 14f }.maxOf { it.baseline }
        assertTrue("the title ends at $title, the photo starts at ${photo.top}", title < photo.top)
        assertEquals("the caption stays under it", 22f, s.line("Seen from").baseline - photo.bottom, 1.5f)
    }

    @Test fun aLongerLastLineOfAFootPushesTheOthersUp() {
        val file = pdf("threefoot") {
            lines(72f, 100f, para, 440f)
            text(72f, 800f, "District office, first floor", reg, 9f); text(72f, 811f, "Open on weekdays from nine", reg, 9f); text(72f, 822f, "Letters are answered within a week", reg, 9f)
        }
        val s = saved(file, "Letters are") { "$it $grow$grow" }
        s.apart(0)
        val foot = s.lines[0].filter { it.baseline > 700f }
        assertTrue("$foot", foot.size >= 4)
        assertTrue("on the paper", foot.maxOf { it.baseline } < 826f)
    }

    @Test fun theLinesOfAPrintedTableKeepTheirThickness() {
        val file = printed("thick", 4, 120f) { text(72f, 90f, "Examination dates", bold, 14f) }
        val before = read(file)
        val t = before.pages[0].tables.single()
        val b = t.cells.first { it.row == 2 && it.col == 1 }.let { c -> t.cellBlocks.first { it.id == c.blockId } }
        val out = File(dir, "thick_out.pdf")
        DocSaver.saveTo(file, before.withBlock(0, b.edited(b.paragraphs.map { it.withText("the words of this one cell are now a good deal longer than they were") })), out, original = before)
        val level = PDDocument.load(out).use { DocObjects.scan(it, 0) }.filter { it.seen.width > 400f }.map { it.seen }
        assertEquals("$level", 5, level.size)
        assertTrue("the table grew: $level", level.maxOf { it.bottom } > 240f)
        for (r in level) assertEquals("$level", 0.7f, r.height, 0.08f)
    }
}
