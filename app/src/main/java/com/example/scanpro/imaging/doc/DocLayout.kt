package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.PdfTextEditor
import kotlin.math.abs

/**
 * Document mode's one layout (plan §4.1, R2): the screen and the saved PDF break and place a block's lines with the
 * same code, so what is typed is what is saved. Greedy line breaking ([breakRanges], never inside a grapheme cluster) with each run
 * measured in its own font by a [TextShaper] (on the phone a Paint, in the PDF the real fonts: `PDFont.getStringWidth`,
 * the shaper's advances for Indian scripts); justified lines get extra room at each space (Tw in the PDF); list
 * paragraphs hang their marker. Display points from the page's top-left corner, baselines going down.
 */
internal object DocLayout {
    /**
     * The width of [text] drawn in [style] at its size, in points, shaped as one run (R5): conjuncts, vowel signs and
     * ligatures measure as drawn. On the phone the screen and the save use the same one ([DocTextShapers]), so their
     * line breaks are equal; tests use a fake.
     */
    fun interface TextShaper {
        fun width(text: String, style: RunStyle): Float
    }

    /** Text in one style on one line, from [x] for [width] points; [start] is its offset in the paragraph's text. */
    data class Piece(val text: String, val style: RunStyle, val x: Float, val width: Float, val start: Int, val link: String? = null) {
        val right: Float get() = x + width
    }

    /**
     * One line: its [pieces], [baseline], [wordSpacing] (extra points at each space, for a justified line) and [size] (the
     * largest letters on it). [start] until [end] are its characters in the paragraph's text.
     */
    data class Line(
        val pieces: List<Piece>, val baseline: Float, val left: Float, val right: Float, val wordSpacing: Float, val size: Float,
        val start: Int, val end: Int, val last: Boolean
    ) {
        val text: String get() = pieces.joinToString("") { it.text }
        val top: Float get() = baseline - size * 0.9f
        val bottom: Float get() = baseline + size * 0.25f
    }

    /**
     * A paragraph laid out. [kept]: left as it is on the page, only moved by [shift] (its [lines] are laid out all the
     * same, for a screen; its last baseline is where its last line was, moved).
     */
    data class Para(val paragraph: DocParagraph, val lines: List<Line>, val marker: Piece?, val kept: Boolean = false, val shift: Float = 0f) {
        val firstBaseline: Float get() = lines.first().baseline
        val lastBaseline: Float get() = if (kept && paragraph.lastBaseline.isFinite()) paragraph.lastBaseline + shift else lines.last().baseline
    }

    /** A block laid out: its paragraphs, and how far its last baseline moved from where it was ([delta], 0 for a new block). */
    data class Laid(val block: TextBlock, val paragraphs: List<Para>, val delta: Float) {
        val lines: List<Line> get() = paragraphs.flatMap { it.lines }
        val top: Float get() = paragraphs.minOfOrNull { p -> minOf(p.lines.first().top, p.marker?.let { p.firstBaseline - it.style.size * 0.9f } ?: Float.MAX_VALUE) } ?: block.region.top
        val bottom: Float get() = lines.maxOfOrNull { it.bottom } ?: block.region.top
    }

    /** The baseline step of a line [size] high in [p]. */
    fun step(p: DocParagraph, size: Float): Float = size.coerceAtLeast(1f) * p.lineSpacing.coerceIn(0.8f, 4f)

    /** The size of [p]'s first letters (11 for an empty paragraph). */
    fun firstSize(p: DocParagraph): Float = p.runs.firstOrNull { it.text.isNotBlank() }?.style?.size ?: p.runs.firstOrNull()?.style?.size ?: 11f

    /**
     * [p] laid out in a column from [left] to [right] (infinite: one line per paragraph), its first baseline at
     * [firstBaseline]. Indents and the marker as [DocParagraph] says. [extraWordSpacing] is added at every space (a line
     * already justified elsewhere); [justifyLast] stretches the last line too.
     */
    fun paragraph(
        p: DocParagraph, left: Float, right: Float, firstBaseline: Float, measure: TextShaper, extraWordSpacing: Float = 0f, justifyLast: Boolean = false
    ): Para {
        val letters = Letters(p, measure)
        val text = letters.text
        val fallback = letters.fallback
        fun styleAt(i: Int) = letters.styleAt(i)
        fun segments(a: Int, b: Int) = letters.segments(a, b)
        fun width(a: Int, b: Int) = letters.width(a, b)
        val list = p.list != PdfTextEditor.ListStyle.NONE || p.listMarker.isNotBlank()
        val inner = left + p.indentLeft
        val marker = if (!list) null else {
            val markerText = markerText(p)
            val style = p.markerStyle ?: fallback
            if (markerText.isEmpty()) null else Piece(markerText, style, inner + p.firstIndent, measure.width(markerText, style), -1)
        }
        // The words start where they are on the page; in a new item, past the marker when it is wider than the indent.
        val firstLeft = when {
            !list -> inner + p.firstIndent
            p.places.isNotEmpty() && right.isFinite() -> maxOf(inner, p.places.first().left)
            else -> maxOf(inner, marker?.let { it.right + measure.width(" ", fallback) } ?: inner)
        }
        // A line as long as the paragraph has on the page fits, also when it reaches past the column's other lines.
        val own = if (p.align == DocAlign.LEFT || p.align == DocAlign.JUSTIFY) p.places.maxOfOrNull { it.right } ?: Float.NEGATIVE_INFINITY else Float.NEGATIVE_INFINITY
        val lineRight = maxOf(right - p.indentRight, own)
        letters.fitTabs(firstLeft, p.tabs)
        val wrap = right.isFinite()
        val ranges = breakRanges(text, { n ->
            if (!wrap) null else (lineRight + 0.01f - if (n == 0) firstLeft else inner).coerceAtLeast(MIN_WIDTH)
        }) { a, b -> width(a, b) }
        val lines = ArrayList<Line>(ranges.size)
        var baseline = firstBaseline
        ranges.forEachIndexed { n, range ->
            val a = range.first
            val b = range.last + 1
            val x0 = if (n == 0) firstLeft else inner
            val natural = width(a, b)
            val spaces = (a until b).count { text[it] == ' ' }
            val room = lineRight - x0
            val last = n == ranges.lastIndex
            val stretch = wrap && p.align == DocAlign.JUSTIFY && (!last || justifyLast) && spaces > 0 && natural < room
            val ws = if (stretch) (room - natural) / spaces else extraWordSpacing
            val shift = if (!wrap) 0f else when (p.align) {
                DocAlign.LEFT, DocAlign.JUSTIFY -> 0f
                DocAlign.CENTRE -> (room - natural - ws * spaces) / 2f
                DocAlign.RIGHT -> room - natural - ws * spaces
            }
            val size = (a until b).map { styleAt(it) }.filter { it.script == PdfTextEditor.Script.NONE }.maxOfOrNull { it.size }
                ?: (if (b > a) styleAt(a).size else styleAt(minOf(a, text.length - 1).coerceAtLeast(0)).size)
            if (n > 0) baseline += step(p, size)
            val pieces = segments(a, b).map { r ->
                val s = r.first
                val e = r.last + 1
                val before = (a until s).count { text[it] == ' ' }
                val inside = (s until e).count { text[it] == ' ' }
                Piece(text.substring(s, e), styleAt(s), x0 + shift + width(a, s) + before * ws, width(s, e) + inside * ws, s, letters.linkAt(s))
            }
            lines += Line(pieces, baseline, x0 + shift, x0 + shift + natural + ws * spaces, ws, size, a, b, last)
        }
        return Para(p, lines, marker)
    }

    /** The marker drawn before [p]: a symbol font's own code for a bullet as the bullet it looks like. */
    fun markerText(p: DocParagraph): String {
        val m = p.listMarker.ifBlank { if (p.list == PdfTextEditor.ListStyle.BULLET) "•" else "" }
        return when (m.singleOrNull()) { '\uF0A7' -> "▪"; '\uF0FC' -> "✓"; in '\uE000'..'\uF8FF' -> "•"; else -> m }
    }

    /** The letters of a paragraph with their styles, cut into runs of one style and measured. */
    private class Letters(p: DocParagraph, private val measure: TextShaper) {
        /** How wide each tab is, by its offset ([fitTabs]). */
        private val tabs = HashMap<Int, Float>()

        /** Gives each tab the room to the place its words had on the page ([stops], one per tab), for a line from [left]. */
        fun fitTabs(left: Float, stops: List<Float>) {
            val at = text.indices.filter { text[it] == '\t' }
            at.forEachIndexed { k, i ->
                val least = styleAt(i).size * 0.5f
                tabs[i] = if (stops.size == at.size) maxOf(stops[k] - left - width(0, i), least) else least
            }
            widths.clear()
        }

        val text = p.text
        private val styles = ArrayList<RunStyle>(text.length)
        private val links = ArrayList<String?>(text.length)
        val fallback = p.runs.firstOrNull()?.style ?: RunStyle.PLAIN
        private val widths = HashMap<Long, Float>()

        init { for (run in p.runs) repeat(run.text.length) { styles += run.style; links += run.link } }

        fun styleAt(i: Int) = styles.getOrNull(i) ?: fallback
        fun linkAt(i: Int): String? = links.getOrNull(i)

        /** Characters [a] until [b] cut where the style or link changes. */
        fun segments(a: Int, b: Int): List<IntRange> {
            val out = ArrayList<IntRange>()
            var s = a
            for (i in a + 1..b) {
                if (i == b || styles[i] != styles[i - 1] || links[i] != links[i - 1] || text[i] == '\t' || text[i - 1] == '\t') {
                    if (i > s) out += s until i
                    s = i
                }
            }
            return out
        }

        fun width(a: Int, b: Int): Float = if (b <= a) 0f else widths.getOrPut(a.toLong() shl 32 or b.toLong()) {
            segments(a, b).sumOf { r -> (if (text[r.first] == '\t') tabs[r.first] ?: 0f else measure.width(text.substring(r.first, r.last + 1), styleAt(r.first))).toDouble() }.toFloat()
        }
    }

    /** A one-line paragraph set to the right or the middle, where its box on the page is (its lines are not known one by one). */
    private fun within(laid: Para, p: DocParagraph): Para {
        val line = laid.lines.singleOrNull()?.takeIf { p.region.width > 0f } ?: return laid
        val move = when (p.align) {
            DocAlign.RIGHT -> p.region.right - line.right
            DocAlign.CENTRE -> p.region.centreX - (line.left + line.right) / 2f
            else -> return laid
        }
        return laid.copy(lines = listOf(line.copy(left = line.left + move, right = line.right + move, pieces = line.pieces.map { it.copy(x = it.x + move) })))
    }

    /**
     * The lines of [p] as they are on the page ([DocParagraph.places]), [dy] lower: each breaks and ends where it does
     * there, with the letters shared out by how wide they measure. Null when the places are not known.
     */
    private fun asPlaced(p: DocParagraph, measure: TextShaper, dy: Float): List<Line>? {
        val places = p.places
        val letters = Letters(p, measure)
        val text = letters.text
        if (places.isEmpty() || places.last().start > text.length || places.zipWithNext().any { (a, b) -> b.start < a.start }) return null
        letters.fitTabs(places.first().left, p.tabs)
        return places.mapIndexed { n, at ->
            val a = at.start
            var b = places.getOrNull(n + 1)?.start ?: text.length
            while (b > a && n < places.lastIndex && text[b - 1] == ' ') b--
            val natural = letters.width(a, b)
            val spaces = (a until b).count { text[it] == ' ' }
            val room = at.right - at.left
            val last = n == places.lastIndex
            val ws = if (p.align == DocAlign.JUSTIFY && !last && spaces > 0) (room - natural) / spaces else 0f
            val factor = if (ws != 0f || natural <= 0f) 1f else room / natural
            fun x(i: Int) = at.left + letters.width(a, i) * factor + (a until i).count { text[it] == ' ' } * ws
            val pieces = letters.segments(a, b).map { r -> Piece(text.substring(r.first, r.last + 1), letters.styleAt(r.first), x(r.first), x(r.last + 1) - x(r.first), r.first, letters.linkAt(r.first)) }
            val size = (a until b).maxOfOrNull { letters.styleAt(it).size } ?: firstSize(p)
            Line(pieces, at.baseline + dy, at.left, at.right, ws, size, a, b, last)
        }
    }

    /**
     * [block] laid out where it is (moved down by [dy]): its first paragraph on the block's first baseline, each next
     * one as far below the one before as it was ([DocParagraph.gapBefore]; a new one a line and its space before), so a
     * paragraph that grows or shrinks moves the rest and a deleted one closes up. A running head or foot keeps its
     * left end, centre or right end as it was. [original] is the block as extracted: with paragraphs deleted, the next
     * one comes as far below the one before as the first deleted one was, so a heading keeps the room its rule needs.
     */
    fun block(block: TextBlock, measure: TextShaper, dy: Float = 0f, original: TextBlock? = null, keep: (DocParagraph) -> Boolean = { false }): Laid {
        val band = block.band ?: block.region
        val running = block.kind == BlockKind.HEADER_FOOTER
        val paras = ArrayList<Para>()
        var previousLast = Float.NaN
        val extracted = original?.paragraphs.orEmpty()
        fun indexOf(p: DocParagraph) = extracted.indexOfFirst { p.samePlace(it) }
        /** How far [p], the next after [before], is below it. */
        fun gapOf(before: DocParagraph?, p: DocParagraph): Float {
            val a = before?.let(::indexOf) ?: -1
            val b = indexOf(p)
            return if (a >= 0 && b > a + 1) extracted[a + 1].gapBefore.takeIf { it.isFinite() } ?: p.gapBefore else p.gapBefore
        }
        block.paragraphs.forEachIndexed { k, p ->
            val first = when {
                k == 0 -> (block.baseline.takeIf { it.isFinite() } ?: p.baseline.takeIf { it.isFinite() } ?: (block.region.top + firstSize(p) * 0.8f)) + dy
                p.gapBefore.isFinite() -> previousLast + gapOf(paras.lastOrNull()?.paragraph, p)
                else -> previousLast + p.spaceBefore + (paras.lastOrNull()?.paragraph?.spaceAfter ?: 0f) + step(p, firstSize(p))
            }
            // Left as it is on the page: its lines are known, there is nothing to lay out.
            val kept = keep(p) && p.baseline.isFinite() && p.lastBaseline.isFinite()
            val placed = if (kept) asPlaced(p, measure, first - p.baseline) else null
            if (placed != null) {
                paras += Para(p, placed, null, kept = true, shift = first - p.baseline)
                previousLast = paras.last().lastBaseline
                return@forEachIndexed
            }
            val laid = if (running) {
                val one = paragraph(p.copy(indentLeft = 0f, indentRight = 0f, firstIndent = 0f), p.region.left, Float.POSITIVE_INFINITY, first, measure)
                val line = one.lines.first()
                val move = when (p.align) {
                    DocAlign.RIGHT -> p.region.right - line.right
                    DocAlign.CENTRE -> p.region.centreX - (line.left + line.right) / 2f
                    else -> 0f
                }
                if (move == 0f) one else one.copy(lines = one.lines.map { l -> l.copy(left = l.left + move, right = l.right + move, pieces = l.pieces.map { it.copy(x = it.x + move) }) })
            } else {
                fun at(y: Float) = paragraph(p, band.left, if (p.align == DocAlign.LEFT && block.roomRight > band.right) block.roomRight else band.right, y, measure)
                val there = at(first)
                // Letters made larger need more room above them, or they run into the line before (F958); smaller ones close up, but not at the block's top.
                val grown = if (kept || !p.firstSize.isFinite()) 0f else (there.lines.first().size - p.firstSize).let { if (abs(it) < 0.3f || k == 0 && it < 0f) 0f else it * p.lineSpacing.coerceIn(0.9f, 1.3f) }
                if (grown == 0f) there else at(first + grown)
            }
            val one = if (!kept) laid else (if (running) laid else within(laid, p)).copy(kept = true, shift = first - p.baseline)
            paras += one
            previousLast = one.lastBaseline
        }
        val delta = when {
            paras.isEmpty() -> 0f
            block.lastBaseline.isFinite() -> paras.last().lastBaseline - (block.lastBaseline + dy) + 0f
            else -> 0f
        }
        return Laid(block, paras, delta)
    }

    /**
     * Greedy line breaking of [text] (R5): lines break at spaces (a line's range leaves the space out), as
     * [PdfTextEditor.layoutRanges] does for the save engine's other paths; a word wider than a whole line is cut where it
     * fills one, but only between grapheme clusters ([DocClusters]), never inside a conjunct, before a vowel sign or
     * between the halves of an emoji. [wrapWidth] gives line n's room (null: no wrapping); [width] measures characters
     * a until b shaped as one run.
     */
    fun breakRanges(text: String, wrapWidth: (Int) -> Float?, width: (Int, Int) -> Float): List<IntRange> {
        val lines = ArrayList<IntRange>()
        var lineStart = 0
        var lineEnd = 0
        var empty = true
        var at = 0
        val to = text.length
        while (at <= to) {
            var wordEnd = at
            while (wordEnd < to && text[wordEnd] != ' ') wordEnd++
            val limit = wrapWidth(lines.size)
            if (empty || limit == null || width(lineStart, wordEnd) <= limit) {
                lineEnd = wordEnd
                empty = false
            } else {
                lines += lineStart until lineEnd
                lineStart = at
                lineEnd = wordEnd
            }
            while (true) {
                val room = wrapWidth(lines.size) ?: break
                if (width(lineStart, lineEnd) <= room) break
                val firstCluster = DocClusters.ceiling(text, lineStart + 1)
                if (firstCluster >= lineEnd) break
                var cut = DocClusters.floor(text, lineEnd - 1)
                while (cut > firstCluster && width(lineStart, cut) > room) cut = DocClusters.floor(text, cut - 1)
                if (cut <= lineStart) cut = firstCluster
                if (cut >= lineEnd) break
                lines += lineStart until cut
                lineStart = cut
            }
            at = wordEnd + 1
        }
        lines += lineStart until lineEnd
        return lines
    }

    private const val MIN_WIDTH = 12f
}
