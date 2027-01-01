package com.example.scanpro.imaging

import com.example.scanpro.intelligence.PageRows
import com.example.scanpro.model.OcrWord
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A scanned page as Word text that looks like the page (F1015): each printed line is a line in Word, at the same height, in the same
 * size, with every part at its own place along it. Plain paragraphs and tab stops, so it stays easy to edit. It used to be the
 * recogniser's text one piece under another, which put a form's labels and values far apart.
 */
internal object ScanDocx {
    /** One scanned page: its [words] in 0..1 of it, its shape ([aspect], width over height), and its [text] when no words are known. */
    class Page(val words: List<OcrWord>, val aspect: Float, val text: String = "")

    private const val LONG = 842f
    private const val SHORT = 595f
    /** Word takes no page longer than 22 inches. */
    private const val LONGEST = 1584f
    private const val FONT = "Arial"

    /** [w:sectPr] of a page of plain text. */
    private const val PLAIN = """<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134" w:header="567" w:footer="567" w:gutter="0"/></w:sectPr>"""

    /** The body of the document: every page its own section, as large as the scan's shape asks. */
    fun body(pages: List<Page>, noText: (Int) -> String): String = buildString {
        pages.forEachIndexed { index, page ->
            val last = index == pages.lastIndex
            val rows = PageRows.of(page.words)
            val section = if (rows.isEmpty()) {
                val lines = page.text.trim().lines()
                (if (lines.all { it.isBlank() }) listOf(noText(index + 1)) else lines).forEach { append("<w:p>").append(run(it.trimEnd(), 22)).append("</w:p>") }
                PLAIN
            } else layOut(rows, page.aspect)
            if (last) append(section) else append("<w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"0\" w:line=\"20\" w:lineRule=\"exact\"/>").append(section).append("</w:pPr></w:p>")
        }
    }

    /** The paper for a scan of this shape, in points: A4 when it is near enough, else its own shape. */
    internal fun paper(aspect: Float): Pair<Float, Float> = when {
        abs(aspect / (SHORT / LONG) - 1f) < 0.12f -> SHORT to LONG
        abs(aspect / (LONG / SHORT) - 1f) < 0.12f -> LONG to SHORT
        aspect >= 1f -> LONG to LONG / aspect
        SHORT / aspect <= LONGEST -> SHORT to SHORT / aspect
        else -> LONGEST * aspect to LONGEST
    }

    private fun StringBuilder.layOut(rows: List<PageRows.Row>, aspect: Float): String {
        val (width, height) = paper(aspect)
        val left = rows.minOf { it.cells.first().left }
        val right = rows.maxOf { it.cells.last().right }
        val sizes = sizes(rows, width)
        // Where the line above ended, in points from the page's top.
        val top = (rows.first().middle * height - sizes[0] * 0.6f).coerceAtLeast(8f)
        var y = top
        rows.forEachIndexed { i, row ->
            val size = sizes[i]
            val next = rows.getOrNull(i + 1)?.let { it.middle * height - sizes[i + 1] * 0.6f }
            val start = (row.middle * height - size * 0.6f).coerceAtLeast(y)
            val line = (size * 1.2f).coerceAtMost(next?.let { (it - start).coerceAtLeast(size * 0.9f) } ?: Float.MAX_VALUE)
            val only = row.cells.singleOrNull()
            val centred = only != null && only.left - left > 0.08f && abs((only.left + only.right) - (left + right)) < 0.04f
            append("<w:p><w:pPr>")
            if (!centred) append("<w:tabs>").append(stops(row, left, width)).append("</w:tabs>")
            append("""<w:spacing w:before="${twips(start - y)}" w:after="0" w:line="${twips(line)}" w:lineRule="exact"/>""")
            if (centred) append("""<w:jc w:val="center"/>""")
            append("</w:pPr>")
            row.cells.forEachIndexed { c, cell ->
                if (!centred && (c > 0 || cell.left - left > 0.004f || cell.isNumber)) append("<w:r><w:tab/></w:r>")
                append(run(cell.text, (size * 2).roundToInt()))
            }
            append("</w:p>")
            y = start + line
        }
        // A little room past the widest line, so a font a touch wider than the print does not wrap it.
        val rightMargin = ((1f - right) * width - 12f).coerceAtLeast(6f)
        return """<w:sectPr><w:pgSz w:w="${twips(width)}" w:h="${twips(height)}"${if (width > height) " w:orient=\"landscape\"" else ""}/>""" +
            """<w:pgMar w:top="${twips(top)}" w:right="${twips(rightMargin)}" w:bottom="120" w:left="${twips(left * width)}" w:header="0" w:footer="0" w:gutter="0"/></w:sectPr>"""
    }

    private fun stops(row: PageRows.Row, left: Float, width: Float) = row.cells.withIndex().joinToString("") { (c, cell) ->
        when {
            cell.isNumber -> """<w:tab w:val="right" w:pos="${twips((cell.right - left) * width)}"/>"""
            c == 0 && cell.left - left <= 0.004f -> ""
            else -> """<w:tab w:val="left" w:pos="${twips((cell.left - left) * width)}"/>"""
        }
    }

    /** Each row's size in points, from how wide its words are; rows near the page's usual size all get that one. */
    private fun sizes(rows: List<PageRows.Row>, width: Float): List<Float> {
        fun middle(of: List<Float>) = of.sorted().let { it[it.size / 2] }
        val own = rows.map { row ->
            row.cells.flatMap { it.words }.filter { it.text.length >= 3 && it.right > it.left }.map { (it.right - it.left) * width / ems(it.text) }.takeIf { it.isNotEmpty() }?.let(::middle)
        }
        val usual = own.filterNotNull().takeIf { it.isNotEmpty() }?.let(::middle) ?: 10f
        return own.map { size ->
            val s = size ?: usual
            (if (s / usual in 0.8f..1.2f) usual else s).coerceIn(5f, 72f).let { (it * 2).toInt() / 2f }
        }
    }

    /** About how many times its size [text] is wide in Arial. Indian letters stack, so their marks take no width. */
    private fun ems(text: String): Float = text.sumOf { c ->
        when {
            c in "iljI.,:;'|!" -> 0.25
            c in "ftr()-[]/ " -> 0.32
            c in "mwMW@%" -> 0.86
            c.isUpperCase() -> 0.68
            Character.getType(c) == Character.NON_SPACING_MARK.toInt() -> 0.0
            c.code in 0x3000..0x9FFF || c.code in 0xAC00..0xD7AF -> 1.0
            c.code in 0x0900..0x0DFF -> 0.62
            else -> 0.54
        }
    }.toFloat().coerceAtLeast(0.2f)

    private fun run(text: String, halfPoints: Int): String {
        if (text.isEmpty()) return ""
        val language = DocxExporter.complexScriptLanguage(text)?.let { """<w:lang w:bidi="$it"/>""" }.orEmpty()
        return """<w:r><w:rPr><w:rFonts w:ascii="$FONT" w:hAnsi="$FONT"/><w:sz w:val="$halfPoints"/><w:szCs w:val="$halfPoints"/>$language</w:rPr><w:t xml:space="preserve">${DocxExporter.escape(text)}</w:t></w:r>"""
    }

    private fun twips(points: Float) = (points * 20f).roundToInt().coerceAtLeast(0)
}
