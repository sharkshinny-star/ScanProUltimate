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
        val start: Int, val end: Int, val last: Boolean,
        /** Which of the paragraph's lines on the page ([DocParagraph.places]) it starts as; -1 for none of them. */
        val place: Int = -1,
        /** True when it is that line, word for word: it stays as it is drawn there, moved at most (F958). */
        val stays: Boolean = false,
        /** The hyphen it ends with, where the page splits a word and the paragraph's text has it whole. */
        val hyphen: Piece? = null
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

    /** How far above the baseline of a line [lineSize] large letters in [style] stand ("15th", "m2"); below it when negative. */
    fun rise(style: RunStyle, lineSize: Float): Float = if (style.rise != 0f) style.rise else when (style.script) {
        PdfTextEditor.Script.SUPER -> lineSize * 0.33f
        PdfTextEditor.Script.SUB -> -lineSize * 0.14f
        PdfTextEditor.Script.NONE -> 0f
    }

    /** The size of [p]'s first letters (11 for an empty paragraph). */
    fun firstSize(p: DocParagraph): Float = p.runs.firstOrNull { it.text.isNotBlank() }?.style?.size ?: p.runs.firstOrNull()?.style?.size ?: 11f

    /**
     * [p] laid out in a column from [left] to [right] (infinite: one line per paragraph), its first baseline at
     * [firstBaseline]. Indents and the marker as [DocParagraph] says. [extraWordSpacing] is added at every space (a line
     * already justified elsewhere); [justifyLast] stretches the last line too. With [onPage], the paragraph as the page has it,
     * its lines are broken as they are there as far as the changed words allow ([PageLines]); one of them may then be a little
     * longer than the column where there is nothing beside it for [spareLeft] and [spareRight] points.
     */
    fun paragraph(
        p: DocParagraph, left: Float, right: Float, firstBaseline: Float, measure: TextShaper, extraWordSpacing: Float = 0f, justifyLast: Boolean = false,
        onPage: DocParagraph? = null, spareLeft: Float = 0f, spareRight: Float = 0f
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
            // (Moved in or out with the item's indent, F1052.)
            p.places.isNotEmpty() && right.isFinite() -> maxOf(inner, p.places.first().left + if (onPage == null) 0f else p.indentLeft - onPage.indentLeft)
            else -> maxOf(inner, marker?.let { it.right + measure.width(" ", fallback) } ?: inner)
        }
        // A line as long as the paragraph has on the page fits, also when it reaches past the column's other lines.
        val own = if (p.align == DocAlign.LEFT || p.align == DocAlign.JUSTIFY) p.places.maxOfOrNull { it.right } ?: Float.NEGATIVE_INFINITY else Float.NEGATIVE_INFINITY
        val lineRight = maxOf(right - p.indentRight, own)
        letters.fitTabs(p.tabs) { 0 to firstLeft }
        val wrap = right.isFinite()
        fun roomOf(n: Int) = (lineRight + 0.01f - if (n == 0) firstLeft else inner).coerceAtLeast(MIN_WIDTH)
        val page = if (wrap && onPage != null) PageLines.of(onPage, p, letters, measure, lineRight, spareLeft, spareRight) else null
        val ranges = breakRanges(text, { n -> if (wrap) roomOf(n) else null }, { a, b -> width(a, b) }) { start, n -> page?.lineFrom(start, roomOf(n)) }
        val lines = ArrayList<Line>(ranges.size)
        var baseline = firstBaseline
        ranges.forEachIndexed { n, range ->
            val a = range.first
            val b = range.last + 1
            val last = n == ranges.lastIndex
            val place = page?.placeOf(a) ?: -1
            // As far below the line above as it is on the page, when that is the line above there too.
            val pitch = if (n > 0 && place > 0 && lines[n - 1].place == place - 1) page!!.pitch(place) * (p.lineSpacing / onPage!!.lineSpacing) else null
            val same = if (place >= 0) page!!.unchanged(place, a, b) else null
            if (same != null) {
                if (n > 0) baseline += pitch ?: step(p, same.size)
                lines += same.copy(baseline = baseline, last = last)
                return@forEachIndexed
            }
            val hyphen = page?.hyphenAfter(a, b)?.let { Piece("-", it, 0f, measure.width("-", it), b) }
            val x0 = if (place < 0 || p.align == DocAlign.CENTRE || p.align == DocAlign.RIGHT) (if (n == 0) firstLeft else inner) else page!!.at(place).left
            val natural = width(a, b) + (hyphen?.width ?: 0f)
            val spaces = (a until b).count { text[it] == ' ' }
            // (The last line of a paragraph that goes on on the next page is as wide as the others.)
            val toEnd = !last || justifyLast || page?.lastIsFull(lineRight) == true && natural > 0.85f * (lineRight - x0)
            val room = (if (place >= 0 && p.align == DocAlign.JUSTIFY && toEnd) maxOf(page!!.at(place).right, lineRight - 1.5f) else lineRight) - x0
            // A line that was as full on the page may have its words a little closer.
            val stretch = wrap && p.align == DocAlign.JUSTIFY && toEnd && spaces > 0 && (natural < room || place >= 0)
            val ws = if (stretch) ((room - natural) / spaces).coerceAtLeast(-CLOSER * styleAt(a).size) else if (place >= 0) page!!.evenness(place) else extraWordSpacing
            val shift = if (!wrap) 0f else when (p.align) {
                DocAlign.LEFT, DocAlign.JUSTIFY -> 0f
                DocAlign.CENTRE -> (room - natural - ws * spaces) / 2f
                DocAlign.RIGHT -> room - natural - ws * spaces
            }
            val size = (a until b).map { styleAt(it) }.filter { it.script == PdfTextEditor.Script.NONE }.maxOfOrNull { it.size }
                // A line of raised letters alone stands as far below the others as they do from each other (F1076).
                ?: p.runs.filter { it.style.script == PdfTextEditor.Script.NONE && it.text.isNotBlank() }.maxOfOrNull { it.style.size }
                ?: (if (b > a) styleAt(a).size else styleAt(minOf(a, text.length - 1).coerceAtLeast(0)).size)
            if (n > 0) baseline += pitch ?: step(p, size)
            val pieces = segments(a, b).map { r ->
                val s = r.first
                val e = r.last + 1
                val before = (a until s).count { text[it] == ' ' }
                val inside = (s until e).count { text[it] == ' ' }
                Piece(text.substring(s, e), styleAt(s), x0 + shift + width(a, s) + before * ws, width(s, e) + inside * ws, s, letters.linkAt(s))
            }
            val end = x0 + shift + natural + ws * spaces
            lines += Line(pieces, baseline, x0 + shift, end, ws, size, a, b, last, place, hyphen = hyphen?.copy(x = end - hyphen.width))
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

        /** Gives each tab the room to the place its words had on the page ([stops], one per tab); [lineOf] says where the line a tab is on starts, as an offset and a place. */
        fun fitTabs(stops: List<Float>, lineOf: (Int) -> Pair<Int, Float>) {
            val at = text.indices.filter { text[it] == '\t' }
            if (at.isEmpty()) return
            at.forEachIndexed { k, i ->
                val least = styleAt(i).size * 0.5f
                val (start, left) = lineOf(i)
                tabs[i] = if (stops.size == at.size) maxOf(stops[k] - left - width(start, i), least) else least
            }
            widths.clear()
        }

        /**
         * Words after a tab that end at the column's right edge are set to it (the page numbers of a contents list, a date): the
         * last tab before [end] of the line from [start] is as wide as lets them end [long] points from the line's start.
         */
        fun endTab(start: Int, end: Int, long: Float) {
            val i = (end - 1 downTo start).firstOrNull { text[it] == '\t' } ?: return
            tabs[i] = maxOf(long - width(start, i) - width(i + 1, end), styleAt(i).size * 0.5f)
            widths.clear()
        }

        /** The same for a paragraph with its lines where the page has them ([places]). */
        fun fitTabs(p: DocParagraph) = fitTabs(p.tabs) { i -> p.places.last { it.start <= i }.let { it.start to it.left } }

        val text = p.text
        private val styles = ArrayList<RunStyle>(text.length)
        private val links = ArrayList<String?>(text.length)
        val fallback = p.runs.firstOrNull()?.style ?: RunStyle.PLAIN
        private val widths = HashMap<Long, Float>()

        init { for (run in p.runs) repeat(run.text.length) { styles += run.style; links += run.link } }

        fun styleAt(i: Int) = styles.getOrNull(i) ?: fallback
        fun linkAt(i: Int): String? = links.getOrNull(i)

        /** True when its letter [i] is letter [j] of [other], drawn alike. */
        fun alike(i: Int, other: Letters, j: Int): Boolean =
            text[i] == other.text[j] && links[i] == other.links[j] && (styles[i] === other.styles[j] || styles[i] == other.styles[j])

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

        /** How wide [other] is, drawn as letter [i] is. */
        fun width(other: String, i: Int): Float = measure.width(other, styleAt(i))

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
        if (!placesKnown(p)) return null
        val letters = Letters(p, measure)
        letters.fitTabs(p)
        return p.places.indices.map { lineAt(p, letters, it).let { l -> l.copy(baseline = l.baseline + dy) } }
    }

    private fun placesKnown(p: DocParagraph) =
        p.places.isNotEmpty() && p.places.last().start <= p.text.length && p.places.zipWithNext().none { (a, b) -> b.start < a.start }

    /** Where the letters of line [n] of [p] on the page end, the space after them left out. */
    private fun endOf(p: DocParagraph, text: String, n: Int): Int {
        val a = p.places[n].start
        var b = p.places.getOrNull(n + 1)?.start ?: return text.length
        while (b > a && text[b - 1] == ' ') b--
        return b
    }

    /** True when a word of [text] that is split at [i] has a hyphen there on the page: not in a script without spaces between words. */
    private fun splitsAt(text: String, i: Int): Boolean {
        fun hyphenated(c: Char) = c.isLetter() && Character.UnicodeScript.of(c.code) in HYPHENATED
        return i in 1 until text.length && hyphenated(text[i - 1]) && hyphenated(text[i])
    }

    /** Line [n] of [p] as it is on the page. */
    private fun lineAt(p: DocParagraph, letters: Letters, n: Int): Line {
        val at = p.places[n]
        val text = letters.text
        val a = at.start
        val b = endOf(p, text, n)
        val hyphen = if (b > a && n < p.places.lastIndex && splitsAt(text, b)) Piece("-", letters.styleAt(b - 1), 0f, letters.width("-", b - 1), b) else null
        val natural = letters.width(a, b) + (hyphen?.width ?: 0f)
        val spaces = (a until b).count { text[it] == ' ' }
        val room = at.right - at.left
        val last = n == p.places.lastIndex
        val ws = if (p.align == DocAlign.JUSTIFY && !last && spaces > 0) (room - natural) / spaces else 0f
        val factor = if (ws != 0f || natural <= 0f) 1f else room / natural
        fun x(i: Int) = at.left + letters.width(a, i) * factor + (a until i).count { text[it] == ' ' } * ws
        val pieces = letters.segments(a, b).map { r -> Piece(text.substring(r.first, r.last + 1), letters.styleAt(r.first), x(r.first), x(r.last + 1) - x(r.first), r.first, letters.linkAt(r.first)) }
        val size = (a until b).maxOfOrNull { letters.styleAt(it).size } ?: firstSize(p)
        return Line(pieces, at.baseline, at.left, at.right, ws, size, a, b, last, n, stays = true, hyphen = hyphen?.copy(x = at.right - hyphen.width))
    }

    /**
     * The lines a changed paragraph has on the page, and where in its new text they start (F958). A page's lines are not where this
     * layout would break them: the program that made the PDF measured with other widths, split words and evened lines out over the
     * whole paragraph. Broken anew, one letter put right changed lines nobody had touched, and the text below moved up or down. So a
     * line whose words did not change stays, and the changed one ends where it did as long as its words fit it.
     */
    private class PageLines private constructor(
        private val was: DocParagraph, private val old: Letters, private val p: DocParagraph, private val new: Letters, private val spareLeft: Float, private val spareRight: Float
    ) {
        private val places = was.places
        /** Where each line of the page starts in the new text; -1 where that is not known. */
        private val starts = IntArray(places.size) { -1 }
        private val byStart = HashMap<Int, Int>()

        fun placeOf(start: Int): Int = byStart[start] ?: -1
        fun at(place: Int): LinePlace = places[place]
        fun pitch(place: Int): Float = places[place].baseline - places[place - 1].baseline

        /**
         * How much wider each space of line [place] is on the page than in its font, or narrower: Word sets letters a little closer
         * than the font does, and a line set anew without that came out longer than its room (F973). None in a justified line, whose
         * spaces are worked out, or one with tabs.
         */
        fun evenness(place: Int): Float {
            val from = places[place].start
            val to = endOf(was, old.text, place)
            val spaces = (from until to).count { old.text[it] == ' ' }
            if (spaces == 0 || p.align == DocAlign.JUSTIFY || (from until to).any { old.text[it] == '\t' }) return 0f
            val hyphen = if (place < places.lastIndex && splitsAt(old.text, to)) old.width("-", to - 1) else 0f
            val most = CLOSER * old.styleAt(from).size
            return ((places[place].right - places[place].left - old.width(from, to) - hyphen) / spaces).coerceIn(-most, most)
        }

        /** Letters [a] until [b] of [l], with the spaces of line [place]. */
        private fun long(l: Letters, a: Int, b: Int, place: Int): Float = l.width(a, b) + evenness(place).let { e -> if (e == 0f) 0f else e * (a until b).count { l.text[it] == ' ' } }
        fun lastIsFull(right: Float): Boolean = was.align == DocAlign.JUSTIFY && places.size > 1 && right - places.last().right <= 1.5f

        /** Line [place] as the page has it, when letters [a] until [b] of the new text are its letters; else null. */
        fun unchanged(place: Int, a: Int, b: Int): Line? {
            if (!same(place, a, b)) return null
            val from = places[place].start
            val line = lineAt(was, old, place)
            return line.copy(pieces = line.pieces.map { it.copy(start = it.start - from + a) }, start = a, end = b, hyphen = line.hyphen?.copy(start = b))
        }

        private fun same(place: Int, a: Int, b: Int): Boolean {
            val from = places[place].start
            // The line of a list's item has its number, often in one piece with the words.
            if (place == 0 && (p.list != was.list || p.listMarker != was.listMarker)) return false
            return endOf(was, old.text, place) - from == b - a && (0 until b - a).all { old.alike(from + it, new, a + it) }
        }

        /** True when the page breaks before line [place] inside a word: at a hyphen, or in a script that has no spaces. */
        private fun insideWord(place: Int) = places[place].start.let { it > 0 && old.text[it - 1] != ' ' }

        /** Where the line from [start] of the new text ends and where the next one starts, as on the page; null when it is to be broken anew for [room]. */
        fun lineFrom(start: Int, room: Float): Pair<Int, Int>? {
            val place = byStart[start] ?: return null
            val text = new.text
            if (place == places.lastIndex) {
                val fits = same(place, start, text.length) || long(new, start, text.length, place) <= maxOf(room + give(start, text.length, true), long(old, places[place].start, old.text.length, place))
                return if (fits) text.length to text.length + 1 else null
            }
            val next = starts[place + 1]
            if (next <= start || next >= text.length) return null
            val inside = insideWord(place + 1)
            if ((text[next - 1] != ' ') != inside || inside && text[next] == ' ') return null
            var end = next
            while (end > start && text[end - 1] == ' ') end--
            if (same(place, start, end)) return end to next
            val from = places[place].start
            val to = endOf(was, old.text, place)
            val hyphen = if (hyphenAfter(start, end) != null) new.width("-", end - 1) else 0f
            if (long(new, start, end, place) + hyphen > maxOf(room + give(start, end, false), long(old, from, to, place) + hyphen)) return null
            // Shorter now, so that the next word fits, as it did not before.
            fun withNext(l: Letters, a: Int, at: Int): Float = long(l, a, if (inside) DocClusters.ceiling(l.text, at + 1) else l.text.indexOf(' ', at).let { if (it < 0) l.text.length else it }, place)
            return if (withNext(new, start, next) <= room && withNext(old, from, places[place + 1].start) > room) null else end to next
        }

        /**
         * How much longer than its room the line of letters [a] until [b] may be (F973): as much as its words can stand closer in a
         * justified one, else a letter or so where nothing is beside it, less in a line with others below it.
         */
        private fun give(a: Int, b: Int, last: Boolean): Float {
            val size = new.styleAt(a).size
            if (p.align == DocAlign.JUSTIFY && !last) return CLOSER * size * (a until b).count { new.text[it] == ' ' }
            val spare = when (p.align) {
                DocAlign.CENTRE -> 2f * minOf(spareLeft, spareRight)
                DocAlign.RIGHT -> spareLeft
                else -> spareRight
            }
            return minOf(spare, if (last) size else 0.5f * size)
        }

        /** What the hyphen after a line of letters [a] until [b] is drawn in, when the page splits a word there; else null. */
        fun hyphenAfter(a: Int, b: Int): RunStyle? {
            val place = byStart[a] ?: return null
            return if (b > a && starts.getOrNull(place + 1) == b && insideWord(place + 1) && splitsAt(new.text, b)) new.styleAt(b - 1) else null
        }

        private fun find() {
            val a = old.text
            val b = new.text
            val most = minOf(a.length, b.length)
            var head = 0
            while (head < most && old.alike(head, new, head)) head++
            var tail = 0
            while (tail < most - head && old.alike(a.length - 1 - tail, new, b.length - 1 - tail)) tail++
            val words = lazy(LazyThreadSafetyMode.NONE) { SameWords(old, new) }
            var before = -1
            for ((k, place) in places.withIndex()) {
                val s = place.start
                val at = if (k == 0) 0 else if (s <= head) s else if (s >= a.length - tail) s + b.length - a.length else words.value.of(s)
                if (at <= before || at > b.length) continue
                starts[k] = at
                byStart[at] = k
                before = at
            }
        }

        companion object {
            /** Null when the lines of [was] are not known, or [p] is not set as it was: then all of it is laid out anew. Lines only further apart break as they did. [right] is where its lines end. */
            fun of(was: DocParagraph, p: DocParagraph, new: Letters, measure: TextShaper, right: Float, spareLeft: Float, spareRight: Float): PageLines? {
                if (!placesKnown(was) || p.align != was.align || !p.setIn(was)) return null
                val old = Letters(was, measure)
                old.fitTabs(was)
                return PageLines(was, old, p, new, spareLeft, spareRight).apply {
                    find()
                    new.fitTabs(p.tabs) { i -> places.indices.last { k -> starts[k] in 0..i }.let { k -> starts[k] to places[k].left } }
                    if (p.tabs.isNotEmpty()) for ((k, place) in places.withIndex()) if (starts[k] >= 0 && place.right >= right - 1.5f) {
                        val end = if (k == places.lastIndex) new.text.length else starts[k + 1].let { e -> if (e < 0) e else e - (if (new.text[e - 1] == ' ') 1 else 0) }
                        if (end > starts[k]) new.endTab(starts[k], end, place.right - place.left)
                    }
                }
            }
        }
    }

    /** Which words of [new] the words of [old] are: the most of them in one order, so that several changes in one paragraph are told apart. */
    private class SameWords(private val old: Letters, private val new: Letters) {
        private val was = words(old.text)
        private val now = words(new.text)
        private val match = IntArray(was.size) { -1 }

        private fun words(text: String): List<IntRange> {
            val out = ArrayList<IntRange>()
            var a = 0
            for (i in 0..text.length) if (i == text.length || text[i] == ' ') { if (i > a) out += a until i; a = i + 1 }
            return out
        }

        private fun same(i: Int, j: Int): Boolean {
            val a = was[i]
            val b = now[j]
            return a.last - a.first == b.last - b.first && (0..a.last - a.first).all { old.alike(a.first + it, new, b.first + it) }
        }

        init {
            var head = 0
            while (head < minOf(was.size, now.size) && same(head, head)) { match[head] = head; head++ }
            var tail = 0
            while (tail < minOf(was.size, now.size) - head && same(was.lastIndex - tail, now.lastIndex - tail)) { match[was.lastIndex - tail] = now.lastIndex - tail; tail++ }
            val n = was.size - head - tail
            val m = now.size - head - tail
            if (n > 0 && m > 0 && n.toLong() * m <= MOST_PAIRS) {
                val longest = Array(n + 1) { IntArray(m + 1) }
                for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) longest[i][j] = if (same(head + i, head + j)) longest[i + 1][j + 1] + 1 else maxOf(longest[i + 1][j], longest[i][j + 1])
                var i = 0
                var j = 0
                while (i < n && j < m) when {
                    same(head + i, head + j) -> { match[head + i] = head + j; i++; j++ }
                    longest[i + 1][j] >= longest[i][j + 1] -> i++
                    else -> j++
                }
            }
        }

        /** Where the word, or part of a word, that starts at [offset] of the old text is in the new one; -1 when that is not known. */
        fun of(offset: Int): Int {
            val i = was.indexOfFirst { offset in it }
            if (i < 0) return -1
            if (match[i] >= 0) return now[match[i]].first + offset - was[i].first
            // The word itself is another one: it is where the word before it ends.
            if (offset != was[i].first || i == 0 || match[i - 1] < 0) return -1
            val end = now[match[i - 1]].last + 1
            return if (end < new.text.length) end + 1 else -1
        }
    }

    /** The least room a running head or foot that got longer leaves to the page's edge. */
    private const val EDGE = 14f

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
        /** How much more room the line spacing chosen here asks for above the first line of [p], as in a word processor: one line by itself moves too (F1052). */
        fun lead(p: DocParagraph): Float {
            val was = if (running) null else extracted.firstOrNull { p.samePlace(it) }
            return if (was == null || was.lineSpacing == p.lineSpacing) 0f else step(p, firstSize(p)) - step(was, firstSize(p))
        }
        block.paragraphs.forEachIndexed { k, p ->
            val first = when {
                k == 0 -> (block.baseline.takeIf { it.isFinite() } ?: p.baseline.takeIf { it.isFinite() } ?: (block.region.top + firstSize(p) * 0.8f)) + dy + lead(p).coerceAtLeast(0f)
                // Closer together, but never closer than its own lines are.
                p.gapBefore.isFinite() -> previousLast + gapOf(paras.lastOrNull()?.paragraph, p).let { gap -> lead(p).let { if (it < 0f) maxOf(gap + it, minOf(gap, step(p, firstSize(p)))) else gap + it } }
                else -> previousLast + p.spaceBefore + (paras.lastOrNull()?.paragraph?.spaceAfter ?: 0f) + step(p, firstSize(p))
            }.let { at -> p.grid?.let { g -> (if (k == 0) at - 0.8f * firstSize(p) else previousLast + NewGrid.ABOVE * firstSize(p)) + g.height(firstSize(p)) + NewGrid.UNDER * firstSize(p) } ?: at }
            // Left as it is on the page: its lines are known, there is nothing to lay out.
            val kept = keep(p) && p.baseline.isFinite() && p.lastBaseline.isFinite()
            val placed = if (kept) asPlaced(p, measure, first - p.baseline) else null
            if (placed != null) {
                paras += Para(p, placed, null, kept = true, shift = first - p.baseline)
                previousLast = paras.last().lastBaseline
                return@forEachIndexed
            }
            val laid = if (running) {
                // One that grew past the page's side goes on to another line (F1070): upwards at the foot, where the room is.
                val side = minOf(p.region.left, band.width - p.region.right, 50f).coerceAtLeast(20f)
                fun wrapped(y: Float) = paragraph(p.copy(indentLeft = 0f, indentRight = 0f, firstIndent = 0f), side, band.width - side, y, measure)
                val one = paragraph(p.copy(indentLeft = 0f, indentRight = 0f, firstIndent = 0f), p.region.left, Float.POSITIVE_INFINITY, first, measure)
                val line = one.lines.first()
                val move = when (p.align) {
                    DocAlign.RIGHT -> p.region.right - line.right
                    DocAlign.CENTRE -> p.region.centreX - (line.left + line.right) / 2f
                    else -> 0f
                }
                if (band.width > 2f * side && line.right - line.left > band.width - 2f * side + 1f && line.right - line.left > p.region.width + 1f) {
                    val down = wrapped(first)
                    val more = down.lastBaseline - first
                    if (more > 0f && first + more > band.bottom - EDGE && first - more - firstSize(p) > EDGE) {
                        // The lines of the foot over it make way: the new one was printed on the last of them (F1084).
                        paras.replaceAll { q -> q.copy(lines = q.lines.map { it.copy(baseline = it.baseline - more) }, shift = q.shift - more) }
                        wrapped(first - more)
                    } else down
                } else if (move == 0f) one else one.copy(lines = one.lines.map { l -> l.copy(left = l.left + move, right = l.right + move, pieces = l.pieces.map { it.copy(x = it.x + move) }) })
            } else {
                fun at(y: Float) = paragraph(
                    p, band.left, if (p.align == DocAlign.LEFT && block.roomRight > band.right) block.roomRight else band.right, y, measure,
                    justifyLast = p.goesOn, onPage = extracted.firstOrNull { p.samePlace(it) }, spareLeft = original?.spareLeft ?: 0f, spareRight = original?.spareRight ?: 0f
                )
                val there = at(first)
                // Letters made larger need more room above them, or they run into the line before (F1001); smaller ones close up, but not at the block's top.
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
     * a until b shaped as one run. [asOnPage] may say where the line n that starts at an offset ends and where the next one
     * starts (past the text's end for none), or null to break it here ([PageLines]).
     */
    fun breakRanges(text: String, wrapWidth: (Int) -> Float?, width: (Int, Int) -> Float, asOnPage: (start: Int, n: Int) -> Pair<Int, Int>? = { _, _ -> null }): List<IntRange> {
        val lines = ArrayList<IntRange>()
        var start = 0
        while (start <= text.length) {
            val (end, next) = asOnPage(start, lines.size) ?: lineOf(text, start, wrapWidth(lines.size), width)
            lines += start until end
            start = next
        }
        return lines
    }

    /** The end of the line of [text] from [start] that fills [room], and where the next one starts: past the text's end when this is the last. */
    private fun lineOf(text: String, start: Int, room: Float?, width: (Int, Int) -> Float): Pair<Int, Int> {
        var end = start
        var at = start
        while (at <= text.length) {
            var wordEnd = at
            while (wordEnd < text.length && text[wordEnd] != ' ') wordEnd++
            if (room != null && width(start, wordEnd) > room) {
                if (at > start) return end to at
                // One word wider than the line. The most letters that fit, by halves: a word without spaces can be a whole paragraph (Chinese, F896).
                var cut = DocClusters.ceiling(text, start + 1)
                if (cut < wordEnd) {
                    var most = DocClusters.floor(text, wordEnd - 1)
                    while (cut < most) {
                        val middle = (cut + most + 1) / 2
                        val mid = DocClusters.floor(text, middle).takeIf { it > cut } ?: DocClusters.ceiling(text, middle)
                        if (width(start, mid) <= room) cut = mid else most = DocClusters.floor(text, mid - 1)
                    }
                    if (cut < wordEnd) return cut to cut
                }
            }
            end = wordEnd
            at = wordEnd + 1
        }
        return end to text.length + 1
    }

    /** Scripts whose words are split with a hyphen. */
    private val HYPHENATED = setOf(Character.UnicodeScript.LATIN, Character.UnicodeScript.GREEK, Character.UnicodeScript.CYRILLIC, Character.UnicodeScript.ARMENIAN, Character.UnicodeScript.GEORGIAN)

    /** The most pairs of words compared to find which words of a changed paragraph are the old ones. */
    private const val MOST_PAIRS = 250_000L

    private const val MIN_WIDTH = 12f

    /** How much closer the words of a line may stand to fit it, in font sizes for each space. */
    private const val CLOSER = 0.06f
}
