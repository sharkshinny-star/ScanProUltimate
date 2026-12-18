package com.example.scanpro.imaging

import com.tom_roush.pdfbox.pdmodel.PDDocument

/**
 * Searchable text for edits that were drawn as shapes (W1-B). Words in Tamil, Hindi, Arabic and the other scripts that
 * [PdfTextEditor.needsShaping] names are drawn as outlines, so by themselves they are pictures: they cannot be found,
 * copied or read aloud, and Find and replace cannot see them later. After [PdfTextEditor.apply] this puts the same
 * Unicode words back over the drawn shapes as invisible text (render mode 3, through [InvisiblePdfTextLayer], the code
 * that writes the OCR text layer), one box per word inside the box the engine reported for the edit. Nothing visible is
 * added, and the engine is not touched: this runs on [PdfTextEditor.Outcome.placed] alone.
 *
 * The word boxes are estimates: rows come from the typed line breaks (and, for wrapped text, a greedy wrap at the
 * box's width), and a word's place in its row follows the shaper's widths, scaled so the widest row fills the box.
 * They are good enough for search, copy and highlight; they are not the exact glyph boxes.
 */
internal object ShapedTextLayer {
    /**
     * Where the invisible words' baseline sits in a row, as a share of the row's height from its top: the box handed to
     * the text layer is the word's text height (its bottom is the baseline), so the descenders stay inside the row.
     */
    private const val BASELINE = 0.82f

    /** True when [edit]'s words were drawn by a shaper rather than written as text. */
    fun isShaped(edit: PdfTextEditor.Edit): Boolean = edit.text.isNotBlank() && PdfTextEditor.needsShaping(edit.text)

    /**
     * Writes the invisible text of every shaped edit in [placed] into [doc]. Returns how many words were written; the
     * edits of other scripts are left alone.
     */
    fun append(doc: PDDocument, placed: List<PdfTextEditor.Placed>, shaper: PdfTextEditor.Shaper): Int {
        var written = 0
        for ((pageIndex, onPage) in placed.filter { isShaped(it.edit) }.groupBy { it.edit.page }.toSortedMap()) {
            if (pageIndex !in 0 until doc.numberOfPages) continue
            val page = doc.getPage(pageIndex)
            val rotation = PdfTextLayerMath.normalized(page.rotation)
            val box = page.cropBox
            val (width, height) = PdfTextLayerMath.shownSize(box.width, box.height, rotation)
            if (!(width > 1f && height > 1f)) continue
            val tokens = onPage.flatMap { tokensOf(it, shaper, width, height) }
            if (tokens.isEmpty()) continue
            val whole = PdfImagePlacement(0f, 0f, width, height, width, height)
            written += InvisiblePdfTextLayer.append(doc, page, whole, PdfPageText(tokens))
        }
        return written
    }

    /** One token per word of [placed]'s edit, each with its box as fractions of the shown page. */
    internal fun tokensOf(placed: PdfTextEditor.Placed, shaper: PdfTextEditor.Shaper, pageWidth: Float, pageHeight: Float): List<PdfOcrToken> {
        val edit = placed.edit
        val boxWidth = placed.right - placed.left
        val boxHeight = placed.bottom - placed.top
        if (!(boxWidth > 0.5f && boxHeight > 0.5f)) return emptyList()
        val family = if (edit.family == PdfTextEditor.Family.ORIGINAL || edit.family.carried) PdfTextEditor.Family.SANS else edit.family
        val size = edit.size.coerceIn(1f, 400f)
        fun natural(text: String): Float =
            runCatching { shaper.width(text, family, edit.bold, edit.italic) }.getOrDefault(0f).takeIf { it.isFinite() && it > 0f }?.times(size)
                ?: (text.codePointCount(0, text.length) * size * 0.5f)

        val rows = rowsOf(edit, boxWidth, ::natural)
        if (rows.isEmpty()) return emptyList()
        val widest = rows.maxOf { natural(it) }
        // The widest row is the one that sets the box's width: fit every row to it (the family may not be the drawn one).
        val fit = if (widest > 0f) boxWidth / widest else 1f
        val rowHeight = boxHeight / rows.size
        val out = ArrayList<PdfOcrToken>()
        for ((rowIndex, row) in rows.withIndex()) {
            val rowWidth = (natural(row) * fit).coerceAtMost(boxWidth)
            val start = placed.left + when (edit.align) {
                PdfTextEditor.Align.CENTRE -> (boxWidth - rowWidth) / 2f
                PdfTextEditor.Align.RIGHT -> boxWidth - rowWidth
                else -> 0f
            }
            val rtl = isRightToLeft(row)
            val top = placed.top + rowIndex * rowHeight
            var from = 0
            while (from < row.length) {
                while (from < row.length && row[from].isWhitespace()) from++
                if (from >= row.length) break
                var to = from
                while (to < row.length && !row[to].isWhitespace()) to++
                val word = PdfPageText.sanitise(row.substring(from, to))
                if (word.isNotEmpty()) {
                    val before = natural(row.substring(0, from)) * fit
                    val own = (natural(row.substring(0, to)) * fit - before).coerceAtLeast(0.5f)
                    // A right-to-left row starts at its right end: the first word is the rightmost.
                    val left = if (rtl) start + rowWidth - before - own else start + before
                    val box = PdfOcrBox.of(
                        (left / pageWidth).coerceAtMost(1f), top / pageHeight, ((left + own) / pageWidth), (top + rowHeight * BASELINE) / pageHeight
                    )
                    if (box != null) out += PdfOcrToken(word, box)
                }
                from = to
            }
        }
        return out
    }

    /** The rows [edit] takes: typed line breaks always start a row, and a wrapped edit breaks at spaces to fit [width]. */
    private fun rowsOf(edit: PdfTextEditor.Edit, width: Float, natural: (String) -> Float): List<String> {
        val out = ArrayList<String>()
        for (paragraph in edit.text.split('\n')) {
            val line = paragraph.trim()
            if (line.isEmpty()) continue
            if (!edit.wrap || natural(line) <= width * 1.02f) { out += line; continue }
            var current = ""
            for (word in line.split(Regex("\\s+")).filter(String::isNotEmpty)) {
                val joined = if (current.isEmpty()) word else "$current $word"
                if (current.isNotEmpty() && natural(joined) > width * 1.02f) { out += current; current = word } else current = joined
            }
            if (current.isNotEmpty()) out += current
        }
        return out
    }

    private fun isRightToLeft(text: String): Boolean {
        for (ch in text) {
            when (Character.getDirectionality(ch)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
                else -> Unit
            }
        }
        return false
    }
}
