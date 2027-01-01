package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import androidx.compose.ui.text.TextRange
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.edit.doc.DocEditViewModel
import com.example.scanpro.feature.tools.edit.doc.FormatOp
import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F1052: line spacing and indent chosen in the editor are in the saved PDF, read back from the file itself. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DocSpacingTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docspacing").apply { deleteRecursively(); mkdirs() }
    }

    private class Line(val text: String, val left: Float, val right: Float, val baseline: Float)

    /** The printed lines of the first page; a bullet and its words are one. */
    private fun lines(file: File): List<Line> = PDDocument.load(file).use { doc ->
        PdfTextEditor.lines(doc, 0).filter { it.text.isNotBlank() }.groupBy { Math.round(it.baseline) }.map { (_, same) ->
            val runs = same.flatMap { it.runs }.sortedBy { it.left }
            Line(runs.joinToString(" ") { it.text.trim() }, runs.first().left, runs.maxOf { it.right }, same.first().baseline)
        }
    }.sortedBy { it.baseline }

    /** [input] with [ops] done to the paragraph holding [word], as the bar does them, and saved. */
    private fun edited(input: File, word: String, vararg ops: FormatOp): File {
        val m = PDDocument.load(input).use { DocExtractor.extract(it) }
        val vm = DocEditViewModel().also { it.begin("file:///a.pdf"); it.loaded(m) }
        val block = m.pages[0].editBlocks.first { word in it.text }
        vm.focusBlock(0, block.id, selection = TextRange(block.text.indexOf(word)))
        for (op in ops) vm.format(op)
        val out = File(dir, "out.pdf")
        DocSaver.saveTo(input, vm.model!!, out, original = m)
        return out
    }

    private fun pitches(l: List<Line>) = l.zipWithNext { a, b -> b.baseline - a.baseline }

    /** A list whose bullets are [drawn] as shapes, or typed; then a line of text. */
    private fun list(drawn: Boolean): File = PDDocument().let { doc ->
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            fun text(x: Float, top: Float, s: String) { cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 11f); cs.newLineAtOffset(x, 842f - top); cs.showText(s); cs.endText() }
            text(72f, 100f, "Things to bring to the meeting on Friday, each of them in the blue folder by the door:")
            for ((i, item) in listOf("The signed contract with both copies", "A passport or a driving licence", "Two photographs of the house").withIndex()) {
                val y = 120f + 15f * i
                if (drawn) { cs.addRect(75f, 842f - y + 2f, 4f, 4f); cs.fill() } else text(72f, y, "\u2022")
                text(90f, y, item)
            }
            text(72f, 190f, "Please be there at nine, and ring the bell at the side of the building when you come.")
        }
        File(dir, if (drawn) "drawn.pdf" else "typed.pdf").also { doc.save(it); doc.close() }
    }

    @Test fun linesTwiceAsFarApartKeepTheirWordsAndMoveTheRestDown() {
        val input = DocR2Fixtures.article(dir)
        val before = lines(input)
        val own = PDDocument.load(input).use { DocExtractor.extract(it) }.pages[0].textBlocks.flatMap { it.paragraphs }.first { "Bravo" in it.text }
        val after = lines(edited(input, "Bravo", FormatOp.Spacing(2f)))
        assertEquals("every line breaks where it did", before.map { it.text }, after.map { it.text })
        val first = before.indexOfFirst { abs(it.baseline - own.baseline) < 0.1f }
        val last = first + own.lineCount - 1
        for (i in 0 until first) assertEquals(before[i].baseline, after[i].baseline, 0.1f)
        val step = 2.4f * 11f
        for (i in first + 1..last) assertEquals("line $i", step, after[i].baseline - after[i - 1].baseline, 0.3f)
        // What is below goes down by as much as the paragraph grew.
        val down = after[last].baseline - before[last].baseline
        for (i in last + 1..before.lastIndex) assertEquals("line $i goes down", down, after[i].baseline - before[i].baseline, 0.3f)
        for (i in before.indices) assertEquals("line $i stays as far in", before[i].left, after[i].left, 0.3f)
    }

    @Test fun theSpacingThePageHadGivesThePageBack() {
        val input = DocR2Fixtures.article(dir)
        val before = lines(input)
        val after = lines(edited(input, "Bravo", FormatOp.Spacing(2f), FormatOp.Spacing(1.15f), FormatOp.Spacing(1.5f), FormatOp.Spacing(1f), FormatOp.Spacing(1.15f)))
        val most = before.zip(after).maxOf { (a, b) -> abs(a.baseline - b.baseline) }
        // The paragraph's own pitch is one of the two; the other is at most a few points off.
        assertTrue("$most", most < 12f && before.map { it.text } == after.map { it.text })
    }

    @Test fun aLineByItselfMovesAwayFromTheOneAbove() {
        val input = list(drawn = false)
        val before = lines(input)
        val after = lines(edited(input, "passport", FormatOp.Spacing(2f)))
        assertEquals(before.map { it.text }, after.map { it.text })
        val i = before.indexOfFirst { "passport" in it.text }
        assertTrue("${pitches(after)}", after[i].baseline - after[i - 1].baseline > before[i].baseline - before[i - 1].baseline + 8f)
        assertEquals("the next is as far below it as it was", pitches(before)[i], pitches(after)[i], 0.3f)
    }

    @Test fun anIndentSetsEveryLineInAndBackOutAgain() {
        val input = DocR2Fixtures.article(dir)
        val before = lines(input)
        val out = edited(input, "Bravo", FormatOp.Indent(true), FormatOp.Indent(true))
        val p = PDDocument.load(out).use { DocExtractor.extract(it) }.pages[0].textBlocks.flatMap { it.paragraphs }.first { "Bravo" in it.text }
        val column = before.minOf { it.left }
        for (place in p.places) assertEquals("36 points in", column + 36f, place.left, 0.5f)
        assertTrue("inside the column", p.places.maxOf { it.right } <= before.maxOf { it.right } + 2f)
        val words = { l: List<Line> -> l.joinToString(" ") { it.text }.split(Regex("\\s+")) }
        assertEquals("no word lost", words(before), words(lines(out)))
        val back = lines(edited(input, "Bravo", FormatOp.Indent(true), FormatOp.Indent(false)))
        for ((a, b) in before.zip(back)) { assertEquals(a.text, b.text); assertEquals(a.left, b.left, 0.1f); assertEquals(a.baseline, b.baseline, 0.1f) }
    }

    @Test fun aListItemGoesInWithItsTypedBullet() {
        val input = list(drawn = false)
        val before = lines(input)
        val after = lines(edited(input, "passport", FormatOp.Indent(true)))
        for ((a, b) in before.zip(after)) assertEquals(a.text, a.left + if ("passport" in a.text) 18f else 0f, b.left, 0.6f)
        for ((a, b) in before.zip(after)) assertEquals(a.text, a.right + if ("passport" in a.text) 18f else 0f, b.right, 0.8f)
    }

    @Test fun aListItemGoesInWithItsDrawnBullet() {
        val input = list(drawn = true)
        val dots = { f: File -> PDDocument.load(f).use { d -> DocObjects.scan(d, 0) }.filter { it.rect.width in 3f..6f && it.rect.height in 3f..6f }.sortedBy { it.rect.top }.map { it.rect } }
        val before = dots(input)
        val out = edited(input, "passport", FormatOp.Indent(true))
        val after = dots(out)
        assertEquals(3, before.size); assertEquals(3, after.size)
        assertEquals(before[1].left + 18f, after[1].left, 0.1f)
        assertEquals(before[1].top, after[1].top, 0.1f)
        for (i in listOf(0, 2)) assertEquals(before[i].left, after[i].left, 0.1f)
        assertEquals(108f, lines(out).first { "passport" in it.text }.left, 0.6f)
    }

    @Test fun anIndentStopsAtTheColumnsEdgeAndHalfWayIn() {
        val input = DocR2Fixtures.article(dir)
        val m = PDDocument.load(input).use { DocExtractor.extract(it) }
        val vm = DocEditViewModel().also { it.begin("file:///a.pdf"); it.loaded(m) }
        val block = m.pages[0].textBlocks.first { "Bravo" in it.text }
        vm.focusBlock(0, block.id, selection = TextRange(block.text.indexOf("Bravo")))
        fun state() = vm.formatState(vm.focus!!, vm.model!!.textBlock(0, block.id)!!, emptyList())
        assertTrue(!state().indentLess && state().indentMore && state().spaced)
        var steps = 0
        while (state().indentMore && steps < 50) { vm.format(FormatOp.Indent(true)); steps++ }
        assertTrue("$steps", steps in 5..20)
        val last = vm.model
        vm.format(FormatOp.Indent(true))
        assertTrue("no Undo step when nothing changes", last === vm.model)
        repeat(steps) { vm.format(FormatOp.Indent(false)) }
        assertTrue(!state().indentLess)
        repeat(steps * 2) { vm.undo() }
        assertEquals(m, vm.model)
    }

    @Test fun aListSwitchedOffAgainIsAsThePageHadIt() {
        val input = DocR2Fixtures.article(dir)
        val m = PDDocument.load(input).use { DocExtractor.extract(it) }
        val block = m.pages[0].textBlocks.first { "Bravo" in it.text }
        // As if the page had it set in, its first line further.
        val set = m.withBlock(0, block.copy(paragraphs = block.paragraphs.map { it.copy(indentLeft = 9f, firstIndent = 12f) }))
        val vm = DocEditViewModel().also { it.begin("file:///a.pdf"); it.loaded(set) }
        vm.focusBlock(0, block.id, selection = TextRange(0, block.text.length))
        vm.format(FormatOp.ListOf(PdfTextEditor.ListStyle.BULLET))
        vm.format(FormatOp.ListOf(PdfTextEditor.ListStyle.BULLET))
        for ((a, b) in set.textBlock(0, block.id)!!.paragraphs.zip(vm.model!!.textBlock(0, block.id)!!.paragraphs)) assertTrue("$b", b.unchangedFrom(a))
    }
}
