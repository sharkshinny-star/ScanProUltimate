package com.example.scanpro.intelligence

import com.example.scanpro.model.OcrWord
import org.junit.Assert.assertEquals
import org.junit.Test

class OcrLayoutTest {
    /** A word at [left] on the line whose top is [top]; 0.01 of the page per character, lines 0.02 tall. */
    private fun w(text: String, left: Float, top: Float) = OcrWord(text, left, top, left + text.length * 0.01f, top + 0.02f)

    @Test
    fun `words are grouped into lines left to right even when OCR lists them out of order`() {
        val lines = OcrLayout.lines(listOf(w("world", 0.2f, 0.1f), w("Second", 0.1f, 0.2f), w("Hello", 0.1f, 0.101f)))
        assertEquals(listOf("Hello world", "Second"), lines.map { it.text })
    }

    @Test
    fun `a receipt becomes a table with item and price columns`() {
        val words = listOf(
            w("Blue", 0.1f, 0.05f), w("Bottle", 0.15f, 0.05f), w("Coffee", 0.22f, 0.05f),
            w("Latte", 0.1f, 0.1f), w("4.50", 0.7f, 0.1f),
            w("Iced", 0.1f, 0.13f), w("tea", 0.15f, 0.13f), w("3.25", 0.7f, 0.13f),
            w("Total", 0.1f, 0.16f), w("$8.37", 0.69f, 0.16f)
        )
        assertEquals(
            listOf(
                listOf("Blue Bottle Coffee", ""),
                listOf("Latte", "4.50"),
                listOf("Iced tea", "3.25"),
                listOf("Total", "$8.37")
            ),
            OcrLayout.table(words)
        )
    }

    @Test
    fun `three columns line up even when one row leaves a cell empty`() {
        val words = listOf(
            w("Name", 0.1f, 0.1f), w("Qty", 0.5f, 0.1f), w("Price", 0.8f, 0.1f),
            w("Pens", 0.1f, 0.13f), w("2", 0.51f, 0.13f), w("10", 0.81f, 0.13f),
            w("Paper", 0.1f, 0.16f), w("5", 0.81f, 0.16f)
        )
        assertEquals(
            listOf(listOf("Name", "Qty", "Price"), listOf("Pens", "2", "10"), listOf("Paper", "", "5")),
            OcrLayout.table(words)
        )
    }

    @Test
    fun `plain prose stays one column, a row per line`() {
        val words = listOf(w("Dear", 0.1f, 0.1f), w("Sir,", 0.15f, 0.1f), w("Thanks", 0.1f, 0.13f), w("again", 0.17f, 0.13f))
        assertEquals(listOf(listOf("Dear Sir,"), listOf("Thanks again")), OcrLayout.table(words))
    }

    // W8-C: table detection from word boxes.

    @Test
    fun `a ruled three by three grid is found with nine cells`() {
        val words = listOf(
            w("Item", 0.1f, 0.1f), w("Qty", 0.45f, 0.1f), w("Price", 0.75f, 0.1f),
            w("Pens", 0.1f, 0.14f), w("2", 0.46f, 0.14f), w("1.20", 0.75f, 0.14f),
            w("Ink", 0.1f, 0.18f), w("1", 0.46f, 0.18f), w("7.80", 0.75f, 0.18f)
        )
        val table = OcrLayout.detectTable(words)!!
        assertEquals(3, table.columns)
        assertEquals(3, table.rows.size)
        assertEquals(3, table.tabularRows)
        assertEquals(9, table.filledCells)
        assertEquals(listOf("Ink", "1", "7.80"), table.rows.last())
    }

    @Test
    fun `a bank statement with a title line keeps the title in the first column`() {
        val words = listOf(
            w("Statement", 0.05f, 0.05f), w("December", 0.15f, 0.05f),
            w("Date", 0.05f, 0.1f), w("Details", 0.2f, 0.1f), w("Debit", 0.6f, 0.1f), w("Credit", 0.8f, 0.1f),
            w("01/12", 0.05f, 0.14f), w("Rent", 0.2f, 0.14f), w("900.00", 0.6f, 0.14f),
            w("03/12", 0.05f, 0.18f), w("Salary", 0.2f, 0.18f), w("2400.00", 0.8f, 0.18f),
            w("09/12", 0.05f, 0.22f), w("Phone", 0.2f, 0.22f), w("35.00", 0.6f, 0.22f)
        )
        val table = OcrLayout.detectTable(words)!!
        assertEquals(4, table.columns)
        assertEquals(5, table.rows.size)
        assertEquals(4, table.tabularRows)
        assertEquals(listOf("Statement December", "", "", ""), table.rows.first())
        assertEquals(listOf("03/12", "Salary", "", "2400.00"), table.rows[3])
    }

    @Test
    fun `the receipt is found as a two column table`() {
        val words = listOf(
            w("Latte", 0.1f, 0.1f), w("4.50", 0.7f, 0.1f),
            w("Iced", 0.1f, 0.13f), w("tea", 0.15f, 0.13f), w("3.25", 0.7f, 0.13f),
            w("Total", 0.1f, 0.16f), w("$8.37", 0.69f, 0.16f)
        )
        val table = OcrLayout.detectTable(words)!!
        assertEquals(2, table.columns)
        assertEquals(6, table.filledCells)
    }

    @Test
    fun `prose is not a table`() {
        val words = listOf(
            w("Dear", 0.1f, 0.1f), w("Sir,", 0.15f, 0.1f), w("Thanks", 0.1f, 0.13f), w("again", 0.17f, 0.13f),
            w("Yours", 0.1f, 0.16f), w("truly", 0.17f, 0.16f)
        )
        assertEquals(null, OcrLayout.detectTable(words))
    }

    @Test
    fun `one line with a wide gap in a letter is not a table`() {
        val words = listOf(
            w("Dear", 0.1f, 0.1f), w("Sir", 0.15f, 0.1f),
            w("Date", 0.1f, 0.14f), w("12/12", 0.7f, 0.14f),
            w("Thanks", 0.1f, 0.18f), w("again", 0.17f, 0.18f),
            w("Yours", 0.1f, 0.22f), w("truly", 0.17f, 0.22f)
        )
        assertEquals(null, OcrLayout.detectTable(words))
    }

    @Test
    fun `two rows are too few for a table`() {
        val words = listOf(w("A", 0.1f, 0.1f), w("B", 0.6f, 0.1f), w("C", 0.1f, 0.14f), w("D", 0.6f, 0.14f))
        assertEquals(null, OcrLayout.detectTable(words))
    }

    @Test
    fun `cells with no common columns are not a table`() {
        // Every line has two cells, but at different places each time: nothing lines up.
        val words = (0 until 5).flatMap { i ->
            listOf(w("ab", 0.05f + i * 0.04f, 0.1f + i * 0.04f), w("cd", 0.55f + i * 0.07f, 0.1f + i * 0.04f))
        }
        assertEquals(null, OcrLayout.detectTable(words))
    }

    @Test
    fun `no words, no table`() {
        assertEquals(null, OcrLayout.detectTable(emptyList()))
    }

    @Test
    fun wordsAddedByHandStayInTheirCellAndDoNotChangeTheColumns() {
        val grid = (0 until 4).flatMap { r -> listOf(w("Big", 0.1f, 0.1f + r * 0.05f), w("Item$r", 0.14f, 0.1f + r * 0.05f), w("Price$r", 0.5f, 0.1f + r * 0.05f)) }
        // Four added words of no width (R186) after each item: more of them than there are printed words in the table.
        val edited = grid.flatMap { p ->
            listOf(p) + if (p.text.startsWith("Item")) List(4) { OcrWord("n$it", p.right, p.top, p.right, p.bottom) } else emptyList()
        }
        assertEquals((0 until 4).map { listOf("Big Item$it n0 n1 n2 n3", "Price$it") }, OcrLayout.table(edited))
        assertEquals(listOf(listOf("n")), OcrLayout.table(listOf(OcrWord("n", 0.1f, 0.1f, 0.1f, 0.2f))))
    }
}
