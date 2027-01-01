package com.example.scanpro.feature.tools.edit.doc

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.PlatformParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Density
import com.example.scanpro.imaging.doc.DocAlign
import com.example.scanpro.imaging.doc.DocClusters
import com.example.scanpro.imaging.doc.DocLayout
import com.example.scanpro.imaging.doc.DocRect
import com.example.scanpro.imaging.doc.TextBlock
import java.text.BreakIterator
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * One line of a block on the screen: characters [start] until [end] of the block's text in the box [top] to [bottom], its
 * words from [left] to [right] (points). [pieces] are the layout's, [base] the offset of their paragraph in the block's text.
 */
internal data class FieldLine(
    val start: Int, val end: Int, val base: Int, val top: Float, val bottom: Float, val left: Float, val right: Float,
    val pieces: List<DocLayout.Piece>, val wordSpacing: Float, val align: DocAlign, val lastOfParagraph: Boolean
)

/**
 * The lines of [laid] as boxes one under the other: a line's own height, reaching down to the next one inside a paragraph.
 * [sheetStep]: from one page's top to that of the one inserted after it ([DocPageLayout.sheetStep]); a paragraph that goes on there leaves room.
 */
internal fun docFieldLines(laid: DocLayout.Laid, sheetStep: Float = Float.POSITIVE_INFINITY): List<FieldLine> {
    val out = ArrayList<FieldLine>()
    var base = 0
    for (para in laid.paragraphs) {
        para.lines.forEachIndexed { n, l ->
            var top = l.baseline - 0.92f * l.size
            val previous = out.lastOrNull()
            if (previous != null) {
                val gap = top - previous.bottom
                if (gap < 0f) {
                    // Set closer than a line is high: the boxes meet half way.
                    top = maxOf(previous.top + 1f, previous.bottom + gap / 2f)
                    out[out.lastIndex] = previous.copy(bottom = top)
                } else if (n > 0 && base + l.start > previous.end && (l.baseline / sheetStep).toInt() != (para.lines[n - 1].baseline / sheetStep).toInt()) Unit
                else if (n > 0 || gap < 0.4f * l.size) top = previous.bottom
            }
            out += FieldLine(
                base + l.start, base + l.end, base, top, maxOf(top + 1f, l.baseline + 0.28f * l.size), l.left, l.right,
                l.pieces, l.wordSpacing, para.paragraph.align, n == para.lines.lastIndex
            )
        }
        base += para.paragraph.text.length + 1
    }
    return out
}

/** How far right of its start the place before character [offset] (of the block's text) is on [line], in points from the page's left. */
internal fun docPlaceOn(line: FieldLine, offset: Int, measure: DocLayout.TextShaper): Float {
    val at = offset - line.base
    val piece = line.pieces.lastOrNull { it.start < at } ?: return line.pieces.firstOrNull()?.x ?: line.left
    val part = piece.text.substring(0, (at - piece.start).coerceIn(0, piece.text.length))
    if (part.length == piece.text.length) return piece.right
    val all = measure.width(piece.text, piece.style)
    val room = piece.width - piece.text.count { it == ' ' } * line.wordSpacing
    return piece.x + (if (all > 0f) measure.width(part, piece.style) * room / all else 0f) + part.count { it == ' ' } * line.wordSpacing
}

/** The place in the block's text for a touch at [x],[y] points: on the nearest line, between the letters nearest to it. */
internal fun docOffsetAt(lines: List<FieldLine>, x: Float, y: Float, measure: DocLayout.TextShaper): Int {
    val line = lines.minByOrNull { if (y < it.top) it.top - y else if (y > it.bottom) y - it.bottom else 0f } ?: return 0
    val text = line.pieces.joinToString("") { it.text }
    if (text.isEmpty()) return line.start
    return DocClusters.boundaries(text).map { it + line.start }.minByOrNull { abs(docPlaceOn(line, it, measure) - x) } ?: line.start
}

/** The word of [text] around [offset], for a long press. */
internal fun docWordAt(text: String, offset: Int): TextRange {
    if (text.isEmpty()) return TextRange(0)
    val at = offset.coerceIn(0, text.length - 1)
    val words = BreakIterator.getWordInstance().apply { setText(text) }
    val end = words.following(at).let { if (it == BreakIterator.DONE) text.length else it }
    val start = words.previous().let { if (it == BreakIterator.DONE) 0 else it }
    return TextRange(start, end)
}

/**
 * How the text field over a block is laid out so that every letter in it is where the page has it: one line of the field
 * for each line of the page, as high, as far in and as wide, in the same typeface. Its letters are clear: the words seen
 * are the page's own picture, or [DocPagePaint]'s, so putting the cursor in a block changes nothing on the page. The
 * field only adds the cursor, the selection and the keyboard.
 */
internal class DocFieldShape(val text: String, val lines: List<FieldLine>, region: DocRect, private val scale: Float, density: Density, screen: DocScreenText) {
    /** The screen's pixels without the text size setting: a page's letters are as large as the page is shown. */
    private val plain = Density(density.density, 1f)
    /** One stretch of letters: from [start] until [end] of the block's text, its font and how much wider it is set. */
    private class Letters(val start: Int, val end: Int, val style: SpanStyle)

    private val fieldLeft = minOf(region.left, lines.minOfOrNull { it.left } ?: region.left)
    private val fieldRight = maxOf(region.right, lines.maxOfOrNull { it.right } ?: region.right)
    val left: Int = (fieldLeft * scale).toInt()
    val top: Int = ((lines.firstOrNull()?.top ?: region.top) * scale).roundToInt()
    val width: Int = ceil((fieldRight - fieldLeft) * scale).toInt() + if (lines.any { it.align == DocAlign.RIGHT }) 0 else SLACK
    private val edges = lines.map { (it.top * scale).roundToInt() to (it.bottom * scale).roundToInt() }
    /** The height of the first line, for the field's own style (an empty field has only that). */
    val firstLine: Int = edges.firstOrNull()?.let { (it.second - it.first).coerceAtLeast(1) } ?: (region.height * scale).roundToInt().coerceAtLeast(1)
    val height: Int = (edges.lastOrNull()?.second ?: (top + firstLine)) - top

    /** The room between the end of paragraph line [i] and the next line, shown as a line of its own: 0 for none. */
    private fun roomAfter(i: Int): Int = if (i >= lines.lastIndex) 0 else (edges[i + 1].first - edges[i].second).coerceAtLeast(0)

    private val letters: List<Letters> = lines.flatMapIndexed { i, line ->
        val high = edges[i].second - edges[i].first
        line.pieces.filter { it.text.isNotEmpty() }.flatMap { piece ->
            val from = line.base + piece.start
            // The letters are clear, so a line too low for them has them smaller and set wider.
            val size = screen.fieldSize(piece.text, piece.style, pixels(piece.style.size), high)
            if (piece.text == "\t") {
                // Shown as a space as wide as the tab.
                val (family, wide) = screen.fieldFace(" ", piece.style, size)
                val style = plain.run {
                    SpanStyle(
                        color = Color.Transparent, fontSize = size.toSp(), fontFamily = family,
                        letterSpacing = (piece.width * scale - wide).coerceAtLeast(0f).toSp()
                    )
                }
                return@flatMap listOf(Letters(from, from + 1, style))
            }
            val (family, wide) = screen.fieldFace(piece.text, piece.style, size, (piece.width - piece.text.count { it == ' ' } * line.wordSpacing) * scale)
            val spaces = piece.text.indices.filter { piece.text[it] == ' ' && line.wordSpacing != 0f }
            val room = piece.width - spaces.size * line.wordSpacing
            // A hair narrower than the page, so rounding never pushes a line's last word onto another line.
            val factor = if (wide > 0f && room > 0f) room * scale / wide * 0.999f else 1f
            listOf(
                Letters(
                    from, from + piece.text.length,
                    SpanStyle(
                        color = Color.Transparent, fontSize = plain.run { size.toSp() }, fontFamily = family,
                        fontWeight = FontWeight.Normal, fontStyle = FontStyle.Normal, textGeometricTransform = TextGeometricTransform(factor, 0f)
                    )
                )
            ) + spaces.map { Letters(from + it, from + it + 1, SpanStyle(letterSpacing = plain.run { (line.wordSpacing * scale).toSp() })) }
        }
    }

    /** The new lines of the text that are shown as a break ([DOC_BREAK]), with whether room follows: all but the text's last letter. */
    private val breaks: List<Pair<Int, Boolean>> = lines.mapIndexedNotNull { i, l -> if ((l.lastOfParagraph || roomAfter(i) > 0) && i < lines.lastIndex && l.end < text.length - 1) l.end to (roomAfter(i) > 0) else null }

    /** Where offset [o] of the block's text is in the text as shown. */
    fun shown(o: Int): Int = o + breaks.count { (at, room) -> room && at < o }

    /** The end of the line a touch at [y] pixels of the field is on, when the cursor went to the start of the next line instead ([offset]); else null. */
    fun endOfTouchedLine(offset: Int, y: Float): Int? {
        val i = lines.indexOfFirst { it.start == offset }
        if (i < 1 || y + top >= edges[i].first) return null
        return lines[i - 1].end
    }

    /** Each line starts where the page has it; one that ends at the field's right edge, or is in its middle, is set so. */
    private fun paragraphStyle(line: FieldLine, high: Int): ParagraphStyle {
        val right = line.align == DocAlign.RIGHT && abs(line.right - fieldRight) < 0.5f
        val centre = line.align == DocAlign.CENTRE && abs((line.left + line.right) - (fieldLeft + fieldRight)) < 1.5f
        return ParagraphStyle(
            textAlign = if (right) TextAlign.End else if (centre) TextAlign.Center else TextAlign.Start,
            textIndent = TextIndent(firstLine = plain.run { (if (right || centre) 0f else ((line.left - fieldLeft) * scale).coerceAtLeast(0f)).toSp() }),
            lineHeight = lineHeight(high), lineHeightStyle = EXACT, platformStyle = PLATFORM, textMotion = TextMotion.Animated
        )
    }

    /** The letters' size in the field, in whole pixels as Android sets it ([Letters.style] makes them as wide as the page's again). */
    private fun pixels(size: Float): Float = (size * scale).roundToInt().coerceAtLeast(1).toFloat()

    /** A line exactly [high] pixels high (a hair less, as the height is rounded up). */
    fun lineHeight(high: Int) = plain.run { (high.coerceAtLeast(1) - 0.02f).toSp() }

    /**
     * Lays the field's text out so. While the text typed is one frame ahead of [text], the lines after the change move
     * along with it.
     */
    fun transformation(): OutputTransformation = OutputTransformation { layOut() }

    private fun TextFieldBuffer.layOut() {
        val now = asCharSequence().toString()
        val grown = now.length - text.length
        val same = if (now == text) text.length else now.commonPrefixWith(text).length
        fun moved(o: Int) = if (o <= same) o.coerceAtMost(now.length) else (o + grown).coerceIn(minOf(same, now.length), now.length)
        val cuts = breaks.map { (at, room) -> moved(at) to room }.filter { (at, room) -> at < now.length - 1 && (now[at] == '\n' || room && now[at] == ' ') }.distinctBy { it.first }
        for (at in now.indices) if (now[at] == '\t') replace(at, at + 1, " ")
        for ((at, room) in cuts.asReversed()) replace(at, at + 1, if (room) "$DOC_BREAK$DOC_BREAK" else DOC_BREAK.toString())
        fun place(o: Int) = moved(o).let { m -> m + cuts.count { (at, room) -> room && at < m } }
        val end = length
        for ((i, line) in lines.withIndex()) {
            val from = place(line.start)
            val high = edges[i].second - edges[i].first
            val next = if (i == lines.lastIndex) end else place(lines[i + 1].start)
            val room = if (cuts.any { it.second && it.first == moved(line.end) }) roomAfter(i) else 0
            val to = if (room > 0) next - 1 else next
            if (to > from) {
                addStyle(paragraphStyle(line, high), from, to)
                // The break and the space at a line's end are as large as its letters, not as the block's first ones: they would push it down.
                line.pieces.firstOrNull()?.let { addStyle(SpanStyle(fontSize = plain.run { minOf(pixels(it.style.size), (high - 1) / 1.4f).toSp() }), from, to) }
            }
            if (room > 0 && next - 1 >= from) {
                addStyle(ParagraphStyle(lineHeight = lineHeight(room), lineHeightStyle = EXACT, platformStyle = PLATFORM), next - 1, next)
                addStyle(SpanStyle(fontSize = lineHeight(1)), next - 1, next)
            }
        }
        for (l in letters) {
            val a = place(l.start)
            val z = minOf(place(l.end), end)
            if (z > a) addStyle(l.style, a, z)
        }
    }

    companion object {
        /** Pixels the field is wider than its longest line, so rounding never wraps it. */
        private const val SLACK = 2
        private val EXACT = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
        @Suppress("DEPRECATION")
        private val PLATFORM = PlatformParagraphStyle(includeFontPadding = false)

        /** [block] laid out as [laid], for a field over it; null when there is nothing to lay out. */
        fun of(block: TextBlock, laid: DocLayout.Laid, region: DocRect, scale: Float, density: Density, screen: DocScreenText, sheetStep: Float = Float.POSITIVE_INFINITY): DocFieldShape? =
            docFieldLines(laid, sheetStep).takeIf { it.isNotEmpty() }?.let { DocFieldShape(block.text, it, region, scale, density, screen) }
    }
}
