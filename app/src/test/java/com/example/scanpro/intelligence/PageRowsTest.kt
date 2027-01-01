package com.example.scanpro.intelligence

import com.example.scanpro.imaging.ScanDocx
import com.example.scanpro.model.OcrWord
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** F1015: Word and Excel keep a scan's text where it stands on the page. All words here are made up. */
class PageRowsTest {
    /** [text]'s words from [x] on the line at [y], letters 0.01 wide; [tilt] is how far the line falls across the page. */
    private fun at(x: Float, y: Float, text: String, tilt: Float = 0f): List<OcrWord> {
        var left = x
        return text.split(" ").map { word ->
            val right = left + word.length * 0.01f
            val down = tilt * ((left + right) / 2f - 0.5f)
            OcrWord(word, left, y - 0.007f + down, right, y + 0.007f + down).also { left = right + 0.01f }
        }
    }

    private fun bill(tilt: Float) = listOf(
        at(0.35f, 0.10f, "Corner Shop Bill", tilt),
        at(0.05f, 0.20f, "Bill No", tilt), at(0.30f, 0.20f, ":", tilt), at(0.34f, 0.20f, "B-204", tilt),
        at(0.05f, 0.23f, "Name", tilt), at(0.30f, 0.23f, ":", tilt), at(0.34f, 0.23f, "Asha Rao", tilt),
        at(0.05f, 0.30f, "Item", tilt), at(0.50f, 0.30f, "Qty", tilt), at(0.83f, 0.30f, "Amount", tilt),
        at(0.05f, 0.33f, "Blue pens", tilt), at(0.52f, 0.33f, "3", tilt), at(0.84f, 0.33f, "45.00", tilt),
        at(0.05f, 0.36f, "Large paper", tilt), at(0.52f, 0.36f, "1", tilt), at(0.82f, 0.36f, "1250.00", tilt)
    ).flatten()

    @Test fun aLabelAndItsValueAreOneRowEvenOnATiltedPage() {
        for (tilt in listOf(0f, 0.05f, -0.05f)) {
            // The reader gives blocks, not rows: first the left side of the page, then the right.
            val rows = PageRows.of(bill(tilt).sortedBy { it.left > 0.45f })
            assertEquals(
                "tilt $tilt",
                listOf("Corner Shop Bill", "Bill No|:|B-204", "Name|:|Asha Rao", "Item|Qty|Amount", "Blue pens|3|45.00", "Large paper|1|1250.00"),
                rows.map { row -> row.cells.joinToString("|") { it.text } }
            )
        }
    }

    @Test fun excelGetsTheSameThingUnderEachOther() {
        val rows = PageRows.grid(PageRows.of(bill(0.03f))).rows.filter { row -> row.any { it.isNotEmpty() } }
        fun column(text: String) = rows.first { text in it }.indexOf(text)
        assertEquals(column("Qty"), column("3"))
        assertEquals(column("3"), column("1"))
        assertEquals(column("Amount"), column("45.00"))
        assertEquals(column("45.00"), column("1250.00"))
        assertEquals(column(": B-204"), column(": Asha Rao"))
        assertEquals(0, column("Bill No"))
    }

    @Test fun noWordIsLost() {
        val words = bill(0.04f)
        val cells = PageRows.grid(PageRows.of(words)).rows.flatten().flatMap { it.split(" ") }.filter { it.isNotEmpty() }
        assertEquals(words.map { it.text }.sorted(), cells.sorted())
    }

    @Test fun wordHasOneLineForEachRowAndReadsAsXml() {
        val ns = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
        val pages = listOf(ScanDocx.Page(bill(0.02f), 0.707f, ""), ScanDocx.Page(emptyList(), 1.41f, "My <own> words"), ScanDocx.Page(emptyList(), 0.707f, ""))
        val xml = "<w:body xmlns:w=\"$ns\">" + ScanDocx.body(pages) { "nothing on $it" } + "</w:body>"
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray()))
        val lines = doc.getElementsByTagNameNS(ns, "p").let { l -> (0 until l.length).map { l.item(it).textContent } }.filter { it.isNotBlank() }
        assertEquals(8, lines.size)
        assertTrue(lines[1].replace("\t", "").startsWith("Bill No"))
        assertEquals(listOf("My <own> words", "nothing on 3"), lines.takeLast(2))
        assertEquals("every page is its own section", 3, doc.getElementsByTagNameNS(ns, "sectPr").length)
    }

    @Test fun thePaperFollowsTheScan() {
        assertTrue(ScanDocx.paper(0.7f).let { it.first < it.second })
        assertTrue(ScanDocx.paper(1.45f).let { it.first > it.second })
        assertTrue("a long receipt", ScanDocx.paper(0.2f).let { it.second > 1000f })
    }

    @Test fun theTextOfABillIsReadRowByRow() {
        val words = bill(0.04f)
        val read = PageRows.reading(words.sortedBy { it.left > 0.45f })!!
        assertEquals(
            listOf("Corner Shop Bill", "Bill No   :   B-204", "Name   :   Asha Rao", "Item   Qty   Amount", "Blue pens   3   45.00", "Large paper   1   1250.00"),
            read.text.lines().filter { it.isNotBlank() }
        )
        // Corrections are matched to the words one by one.
        assertEquals(read.text.split(Regex("\\s+")), read.words.map { it.text })
        assertEquals(words.size, read.words.size)
    }

    @Test fun twoColumnsOfWritingAreLeftAsTheReaderGaveThem() {
        val lines = (0..7).flatMap { i -> at(0.03f, 0.1f + i * 0.03f, "the river ran slowly past the mill") + at(0.53f, 0.1f + i * 0.03f, "and nobody spoke until the bell rang") }
        assertEquals(null, PageRows.reading(lines))
    }

    @Test fun anOrdinaryLetterIsLeftAsTheReaderGaveIt() {
        assertEquals(null, PageRows.reading((0..7).flatMap { i -> at(0.05f, 0.1f + i * 0.03f, "we write to say that the roof is mended now") }))
    }
}
