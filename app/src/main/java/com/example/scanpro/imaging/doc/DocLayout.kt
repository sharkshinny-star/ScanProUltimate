package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.PdfTextEditor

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
        val text = p.text
        val styles = ArrayList<RunStyle>(text.length)
        val links = ArrayList<String?>(text.length)
        val runStarts = HashSet<Int>()
        for (run in p.runs) {
            runStarts += styles.size
            repeat(run.text.length) { styles += run.style; links += run.link }
        }
        val fallback = p.runs.firstOrNull()?.style ?: RunStyle.PLAIN
        fun styleAt(i: Int) = styles.getOrNull(i) ?: fallback
        // Characters a until b cut where the style or link changes.
        fun segments(a: Int, b: Int): List<IntRange> {
            val out = ArrayList<IntRange>()
            var s = a
            for (i in a + 1..b) {
                if (i == b || styles[i] != styles[i - 1] || links[i] != links[i - 1] || i in runStarts && styles[i] != styles[i - 1]) {
                    if (i > s) out += s until i
                    s = i
                }
            }
            return out
        }
        val widths = HashMap<Long, Float>()
        fun width(a: Int, b: Int): Float = if (b <= a) 0f else widths.getOrPut(a.toLong() shl 32 or b.toLong()) {
            segments(a, b).sumOf { r -> measure.width(text.substring(r.first, r.last + 1), styleAt(r.first)).toDouble() }.toFloat()
        }
        val list = p.list != PdfTextEditor.ListStyle.NONE || p.listMarker.isNotBlank()
        val inner = left + p.indentLeft
        val firstLeft = if (list) inner else inner + p.firstIndent
        val lineRight = right - p.indentRight
        val wrap = right.isFinite()
        val ranges = breakRanges(text, { n ->
            if (!wrap) null else ((lineRight - if (n == 0) firstLeft else inner)).coerceAtLeast(MIN_WIDTH)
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
                Piece(text.substring(s, e), styleAt(s), x0 + shift + width(a, s) + before * ws, width(s, e) + inside * ws, s, links.getOrNull(s))
            }
            lines += Line(pieces, baseline, x0 + shift, x0 + shift + natural + ws * spaces, ws, size, a, b, last)
        }
        val marker = if (!list) null else {
            val markerText = p.listMarker.ifBlank { if (p.list == PdfTextEditor.ListStyle.BULLET) "•" else "" }
            val style = fallback
            if (markerText.isEmpty()) null else Piece(markerText, style, inner + p.firstIndent, measure.width(markerText, style), -1)
        }
        return Para(p, lines, marker)
    }

    /**
     * [block] laid out where it is (moved down by [dy]): its first paragraph on the block's first baseline, each next
     * one as far below the one before as it was ([DocParagraph.gapBefore]; a new one a line and its space before), so a
     * paragraph that grows or shrinks moves the rest and a deleted one closes up. A running head or foot keeps its
     * left end, centre or right end as it was.
     */
    fun block(block: TextBlock, measure: TextShaper, dy: Float = 0f, keep: (DocParagraph) -> Boolean = { false }): Laid {
        val band = block.band ?: block.region
        val running = block.kind == BlockKind.HEADER_FOOTER
        val paras = ArrayList<Para>()
        var previousLast = Float.NaN
        block.paragraphs.forEachIndexed { k, p ->
            val first = when {
                k == 0 -> (block.baseline.takeIf { it.isFinite() } ?: p.baseline.takeIf { it.isFinite() } ?: (block.region.top + firstSize(p) * 0.8f)) + dy
                p.gapBefore.isFinite() -> previousLast + p.gapBefore
                else -> previousLast + p.spaceBefore + (paras.lastOrNull()?.paragraph?.spaceAfter ?: 0f) + step(p, firstSize(p))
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
            } else paragraph(p, band.left, band.right, first, measure)
            val kept = keep(p) && p.baseline.isFinite() && p.lastBaseline.isFinite()
            val one = if (kept) laid.copy(kept = true, shift = first - p.baseline) else laid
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
