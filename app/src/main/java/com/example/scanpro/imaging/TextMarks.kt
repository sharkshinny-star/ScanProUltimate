package com.example.scanpro.imaging

import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.example.scanpro.imaging.PdfAnnotateTools.WordBox

/**
 * Highlights, underlines and strike-throughs as marks over words: which words one covers, its two ends dragged word by
 * word, and marks over the same words joined into one, so a second pass with the same colour never makes it darker.
 * All shares of the page as shown, no Android types.
 */
internal object TextMarks {
    /** From this many words a page is text: a mark there always sits on words, never on empty space. */
    private const val TEXT_PAGE_WORDS = 12
    /** Points looked at along a drag that began or ended away from the words. */
    private const val STEPS = 24
    /** Two free marks (a scan has no words) whose heights share this much are on the same line. */
    private const val SAME_LINE = 0.6f

    fun isTextMark(kind: Kind): Boolean = kind == Kind.HIGHLIGHT || kind == Kind.UNDERLINE || kind == Kind.STRIKEOUT

    fun isTextPage(words: List<WordBox>): Boolean = words.size >= TEXT_PAGE_WORDS

    /** The positions in [words] of those [mark] covers: a word counts when its middle is under the mark. */
    fun covered(mark: PageAnnotation, words: List<WordBox>): Set<Int> {
        if (!isTextMark(mark.kind)) return emptySet()
        val p = mark.points
        return words.indices.filterTo(LinkedHashSet()) { i ->
            val x = (words[i].left + words[i].right) / 2f
            val y = (words[i].top + words[i].bottom) / 2f
            (0 until p.size / 4).any { x in p[it * 4]..p[it * 4 + 2] && y in p[it * 4 + 1]..p[it * 4 + 3] }
        }
    }

    /**
     * The words a drag from ([sx], [sy]) to ([ex], [ey]) marks, as [PdfAnnotateTools.snapToWords] gives them. On a page of
     * text a drag that began or ended in the margin marks the words it crossed; null when it crossed none.
     */
    fun along(words: List<WordBox>, sx: Float, sy: Float, ex: Float, ey: Float): Pair<List<Float>, String>? {
        PdfAnnotateTools.snapToWords(words, sx, sy, ex, ey)?.let { return it }
        if (!isTextPage(words)) return null
        fun near(i: Int): Pair<Float, Float>? {
            val x = sx + (ex - sx) * i / STEPS
            val y = sy + (ey - sy) * i / STEPS
            return (x to y).takeIf { PdfAnnotateTools.snapToWords(words, x, y, x, y) != null }
        }
        val first = (0..STEPS).firstNotNullOfOrNull(::near) ?: return null
        val last = (STEPS downTo 0).firstNotNullOfOrNull(::near) ?: return null
        return PdfAnnotateTools.snapToWords(words, first.first, first.second, last.first, last.second)
    }

    /** [mark] over the words [chosen] instead. A comment typed on it is kept; text that only repeated the words follows them. */
    private fun over(mark: PageAnnotation, chosen: Collection<Int>, words: List<WordBox>): PageAnnotation {
        val order = chosen.sorted()
        val rects = ArrayList<Float>()
        val runs = ArrayList<IntRange>()
        for (i in order) if (runs.isNotEmpty() && runs.last().last == i - 1) runs[runs.lastIndex] = runs.last().first..i else runs += i..i
        for (run in runs) rects += PdfAnnotateTools.markWords(words.subList(run.first, run.last + 1)).first
        val before = covered(mark, words).sorted().joinToString(" ") { words[it].text }
        val follows = mark.text.isBlank() || mark.source < 0 || squeezed(mark.text) == squeezed(before)
        return mark.copy(points = rects, text = if (follows) order.joinToString(" ") { words[it].text } else mark.text)
    }

    private fun squeezed(text: String) = text.filterNot(Char::isWhitespace)

    /**
     * [marks] with [added] put in. Over words another mark of the same kind already covers: the same colour becomes one
     * mark over all of them, another colour takes the shared words over. [at] is where [added] stood in [marks] when it is
     * a changed one, or -1. Returns the new list and the place of the joined mark in it. Other pages and kinds stay as they are.
     */
    fun join(marks: List<PageAnnotation>, added: PageAnnotation, words: List<WordBox>, at: Int = -1): Pair<List<PageAnnotation>, Int> {
        val out = marks.toMutableList()
        fun plain(): Pair<List<PageAnnotation>, Int> = if (at >= 0) { out[at] = added; out to at } else { out += added; out to out.lastIndex }
        if (!isTextMark(added.kind)) return plain()
        fun other(i: Int) = i != at && out[i].page == added.page && out[i].kind == added.kind && !out[i].removed
        val mine = covered(added, words)
        val gone = HashSet<Int>()
        val extra = ArrayList<PageAnnotation>()
        // Takes a mark out: one made here goes, one the file had is marked as removed, so saving takes it out of the file.
        fun drop(i: Int) { if (out[i].source >= 0) out[i] = out[i].copy(removed = true) else gone += i }
        var joined = added
        if (mine.isEmpty()) {
            for (i in marks.indices) if (other(i) && out[i].colour == added.colour && covered(out[i], words).isEmpty()) {
                val one = union(joined, out[i]) ?: continue
                joined = keepOrigin(one, joined, out[i], words)
                if (joined.source >= 0 && joined.source == out[i].source) gone += i else drop(i)
            }
        } else {
            val all = LinkedHashSet(mine)
            for (i in marks.indices) if (other(i)) {
                val theirs = covered(out[i], words)
                if (theirs.none { it in mine }) continue
                if (out[i].colour == added.colour) {
                    all += theirs
                    joined = keepOrigin(joined, joined, out[i], words)
                    if (joined.source >= 0 && joined.source == out[i].source) gone += i else drop(i)
                } else {
                    val left = theirs - mine
                    if (left.isEmpty()) {
                        joined = keepOrigin(joined, joined, out[i], words)
                        if (joined.source >= 0 && joined.source == out[i].source) gone += i else drop(i)
                        continue
                    }
                    val run = left.sorted()
                    val cut = run.zipWithNext().firstOrNull { (a, b) -> b != a + 1 && (a + 1 until b).any { it in mine } }
                    if (cut == null) out[i] = over(out[i], left, words)
                    else {
                        val whole = out[i]
                        out[i] = over(whole, run.filter { it <= cut.first }, words)
                        extra += over(whole.copy(source = -1, text = ""), run.filter { it >= cut.second }, words)
                    }
                }
            }
            joined = over(joined, all, words)
        }
        // The changed or new mark goes on top, where a tap finds it first.
        val rest = out.filterIndexed { i, _ -> i !in gone && i != at }
        return (rest + extra + joined) to rest.size + extra.size
    }

    /** [mark] standing for the file's own annotation of [other], when it has none of its own yet: its author and comment stay. */
    private fun keepOrigin(mark: PageAnnotation, mine: PageAnnotation, other: PageAnnotation, words: List<WordBox>): PageAnnotation {
        if (mine.source >= 0 || other.source < 0) return mark
        val itsWords = covered(other, words).sorted().joinToString("") { words[it].text }
        // Text that only repeated its words is written again for the joined mark.
        return mark.copy(source = other.source, text = if (squeezed(other.text) == squeezed(itsWords)) "" else other.text)
    }

    /** Two free marks on one line that touch, as one; null when they do not. */
    private fun union(a: PageAnnotation, b: PageAnnotation): PageAnnotation? {
        if (a.points.size != 4 || b.points.size != 4) return null
        val (al, at, ar, ab) = a.points
        val (bl, bt, br, bb) = b.points
        val shared = minOf(ab, bb) - maxOf(at, bt)
        if (minOf(ar, br) < maxOf(al, bl) || shared < SAME_LINE * minOf(ab - at, bb - bt)) return null
        return a.copy(points = listOf(minOf(al, bl), minOf(at, bt), maxOf(ar, br), maxOf(ab, bb)))
    }

    // ------------------------------------------------------------------ the selected mark

    /** Whether [mark] sits on words: it is then stretched word by word and not moved off them. */
    fun onWords(mark: PageAnnotation, words: List<WordBox>): Boolean = isTextMark(mark.kind) && covered(mark, words).isNotEmpty()

    /** The handles of [mark] as x, y pairs: its two ends when it sits on words, else those of any other annotation. */
    fun handles(mark: PageAnnotation, words: List<WordBox>): List<Float> {
        if (!isTextMark(mark.kind)) return PdfAnnotateTools.handles(mark)
        val p = mark.points
        if (onWords(mark, words)) return listOf(p[0], p[3], p[p.size - 2], p[p.size - 1])
        return if (p.size == 4) PdfAnnotateTools.corners(mark) else emptyList()
    }

    /** [mark] with handle [index] (see [handles]) dragged to ([x], [y]). */
    fun drag(mark: PageAnnotation, index: Int, x: Float, y: Float, words: List<WordBox>): PageAnnotation {
        if (!isTextMark(mark.kind)) return PdfAnnotateTools.dragHandle(mark, index, x, y)
        val chosen = covered(mark, words)
        if (chosen.isEmpty()) return PdfAnnotateTools.dragCorner(mark, index, x, y)
        // The end that stays, and the word nearest the finger: further from the text it follows the line beside it.
        val fixed = if (index == 0) chosen.max() else chosen.min()
        val to = words.indices.minBy { i ->
            val w = words[i]
            val dx = maxOf(w.left - x, 0f, x - w.right)
            val dy = maxOf(w.top - y, 0f, y - w.bottom)
            dx * dx + dy * dy * 9f
        }
        return over(mark, (minOf(fixed, to)..maxOf(fixed, to)).toList(), words)
    }

    /** Whether the body of [mark] can be dragged about the page. */
    fun canMove(mark: PageAnnotation, words: List<WordBox>): Boolean = !onWords(mark, words)

    /** Whether two fingers on [mark] make it larger or smaller. */
    fun canScale(mark: PageAnnotation, words: List<WordBox>): Boolean =
        if (isTextMark(mark.kind)) mark.points.size == 4 && !onWords(mark, words) else PdfAnnotateTools.canResize(mark.kind)

    /** [mark] made [scale] times as large about its middle and moved by ([dx], [dy]), kept on the page and never too small to hold. */
    fun scale(mark: PageAnnotation, scale: Float, dx: Float, dy: Float): PageAnnotation {
        val (l, t, r, b) = PdfAnnotateTools.bounds(mark).toList()
        val w = r - l
        val h = b - t
        val least = listOf(w, h).filter { it > 1e-4f }.maxOfOrNull { (PdfAnnotateTools.MIN_BOX_SHARE / it).coerceAtMost(1f) } ?: return mark
        val most = listOf(w, h).filter { it > 1e-4f }.minOf { 1f / it }.coerceAtLeast(least)
        val s = scale.coerceIn(least, most)
        val hw = w * s / 2f
        val hh = h * s / 2f
        val cx = ((l + r) / 2f + dx).coerceIn(minOf(hw, 0.5f), maxOf(1f - hw, 0.5f))
        val cy = ((t + b) / 2f + dy).coerceIn(minOf(hh, 0.5f), maxOf(1f - hh, 0.5f))
        return PdfAnnotateTools.withBounds(mark, cx - hw, cy - hh, cx + hw, cy + hh)
    }
}
