package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.PdfTextEditor
import kotlin.math.abs

/**
 * Text that no longer fits on its page goes on at the top of the next one (F1038), as in a word processor, where both are
 * plain text pages: one column of words, and nothing among them that has to stay where it is. What the next page then has no
 * room for goes on in the same way. Everywhere else, and after the last page, the save puts a page in as before.
 *
 * Nothing is taken back up when words are deleted.
 */
internal object DocFlow {
    /** How many pages on a change may reach; what is still too long there gets a page of its own. */
    private const val MOST_PAGES = 40
    /** A page that ended this many lines above its foot was full: its text went on to the next page. */
    private const val FULL_LINES = 3.5f
    /** Letters this much smaller than the page's, at its foot: a footnote, which belongs to its page. */
    private const val NOTE_SIZE = 0.9f
    /** A line by itself this near the top of a page (part of its height), and this many letter heights clear of the next, is the page's own head. */
    private const val HEAD_BAND = 0.08f
    private const val HEAD_CLEAR = 2f

    /** [model] with the words moved, and for each page that got some the page whose fonts they are written in. */
    class Result(val model: DocModel, val fontsFrom: Map<Int, Int>)

    private class Cut(val page: DocPage, val moved: List<DocParagraph>, val endsPage: Boolean)

    private fun body(p: DocPage) = p.blocks.filter { it !is TextBlock || it.kind != BlockKind.HEADER_FOOTER }.sortedBy { it.region.top }
    private fun bandOf(b: DocBlock) = (b as? TextBlock)?.band ?: b.region

    /** One column of words the save can lay out, with nothing among them that stays or is a footnote. */
    private fun plain(p: DocPage, was: DocPage, margin: Float): Boolean {
        if (p.kind != PageKind.VECTOR) return false
        val blocks = body(p)
        val band = blocks.firstOrNull()?.let(::bandOf) ?: return false
        if (blocks.any { b ->
                b !is TextBlock || b.kind != BlockKind.BODY || b.inPlace || bandOf(b) != band || was.editBlock(b.id) == null || !b.baseline.isFinite() || b.paragraphs.any { it.grid != null }
            }) return false
        val top = body(was).minOf { it.region.top }
        val floor = floorOf(was, margin)
        // Words read as the page's foot beside or above the last of the text: it is not clear what is which.
        if (was.textBlocks.any { it.kind == BlockKind.HEADER_FOOTER && !it.atTop && it.region.top < body(was).maxOf(::footOf) }) return false
        fun among(r: DocRect) = r.top >= top - 3f && r.top < floor && r.left < band.right && r.right > band.left
        if (was.fixed.any { (it is FixedItem.Image || it is FixedItem.Fill || it is FixedItem.Widget) && among(it.rect) } || p.images.any { !it.deleted && among(it.rect) }) return false
        val sizes = body(was).flatMap { (it as TextBlock).paragraphs }.filter { it.text.isNotBlank() }
        val usual = sizes.groupBy { DocLayout.firstSize(it) }.maxByOrNull { (_, ps) -> ps.sumOf { it.text.length } }?.key ?: return false
        return DocLayout.firstSize(sizes.last()) >= usual * NOTE_SIZE
    }

    /** As far down as the save lets the column of [was] reach. */
    private fun floorOf(was: DocPage, margin: Float): Float = maxOf(DocSaver.flowLimits(was, margin).first, body(was).maxOf { footOf(it) })

    private fun footOf(b: DocBlock): Float {
        val t = b as? TextBlock
        val last = t?.lastBaseline?.takeIf { it.isFinite() } ?: return b.region.bottom
        return maxOf(b.region.bottom, last + 0.25f * (t.paragraphs.lastOrNull()?.let(DocLayout::firstSize) ?: 0f))
    }

    private fun full(was: DocPage, margin: Float): Boolean {
        val last = body(was).last() as? TextBlock ?: return false
        val p = last.paragraphs.lastOrNull() ?: return false
        return floorOf(was, margin) - footOf(last) < DocLayout.step(p, DocLayout.firstSize(p)) * FULL_LINES
    }

    /** True when what does not fit on page [index] any more may go on at the top of the page after it. */
    fun goesOn(model: DocModel, original: DocModel, index: Int, margin: Float = DocSaver.bottomMargin(model)): Boolean {
        val p = model.pages.firstOrNull { it.index == index } ?: return false
        val next = model.pages.firstOrNull { it.index == index + 1 } ?: return false
        val was = original.pages.firstOrNull { it.index == index } ?: return false
        val nextWas = original.pages.firstOrNull { it.index == index + 1 } ?: return false
        if (p.blanksAfter > 0 || abs(p.width - next.width) > 1f || abs(p.height - next.height) > 1f || p.rotation != next.rotation) return false
        if (body(p).isEmpty() || body(was).isEmpty() || body(next).isEmpty() || body(nextWas).isEmpty()) return false
        if (!plain(p, was, margin) || !plain(next, nextWas, margin) || !full(was, margin)) return false
        // The next page's text lies where this one's does, and is not a chapter that begins on a page of its own.
        val a = bandOf(body(p).first()); val b = bandOf(body(next).first())
        if (abs(a.left - b.left) > a.width * 0.1f || b.width < a.width * 0.6f) return false
        val (top, head) = start(next) ?: return false
        return top.paragraphs.drop(head).firstOrNull { it.text.isNotBlank() }?.headingLevel != 1
    }

    /**
     * Where the text of [p] starts: the block, and how many of its paragraphs are above it. A head that only some pages have ("Mr
     * Smith, 12 May 2026", the left and the right ones of a book) is not known for one by the others: it is a line by itself at the
     * page's very top, well clear of what is below it. Words that go on from the page before come under it (F1057). Null when that
     * line is set as a heading: it may be the page's head or begin a part of the text, where they would come over it.
     */
    private fun start(p: DocPage): Pair<TextBlock, Int>? {
        val blocks = body(p).map { it as TextBlock }
        val lines = blocks.flatMap { b -> b.paragraphs.mapIndexed { i, q -> Triple(b, i, q) } }.filter { it.third.text.isNotBlank() }
        val first = lines.firstOrNull() ?: return null
        val second = lines.getOrNull(1) ?: return first.first to 0
        val (_, _, head) = first
        val size = DocLayout.firstSize(head)
        val alone = head.baseline.isFinite() && head.places.size <= 1 && head.baseline + 0.25f * size <= p.height * HEAD_BAND &&
            second.third.baseline.let { it.isFinite() && it - head.baseline >= HEAD_CLEAR * maxOf(size, DocLayout.firstSize(second.third)) }
        return if (!alone) first.first to 0 else if (head.headingLevel > 0) null else second.first to second.second
    }

    /** [measure] gives the widths of a page's words, in the fonts of that page and, for the second number, of that one. */
    fun flow(model: DocModel, original: DocModel, margin: Float, measure: (page: DocPage, fontsFrom: Map<Int, Int>) -> DocLayout.TextShaper): Result {
        var now = model
        val from = HashMap<Int, Int>()
        for (start in model.pages.filter { p -> p.textBlocks.any { it.dirty } }.map { it.index }.sorted()) {
            var i = start
            while (i - start < MOST_PAGES && goesOn(now, original, i, margin)) {
                val page = now.pages.first { it.index == i }
                val was = original.pages.first { it.index == i }
                val cut = cut(page, was, margin, measure(page, from)) ?: break
                val next = now.pages.first { it.index == i + 1 }
                val got = put(cut, was, next)
                from[i + 1] = i
                now = now.copy(pages = now.pages.map { if (it.index == i) cut.page else if (it.index == i + 1) got else it })
                i++
            }
        }
        return Result(now, from)
    }

    private class Placed(val block: TextBlock, val para: Int, val laid: DocLayout.Para?, val line: Int, val start: Int, val top: Float, val bottom: Float, val baseline: Float, val moves: Boolean, val hyphen: Boolean)

    /** What of [page] is past its foot, taken off it; null when all fits or what does not cannot go. */
    private fun cut(page: DocPage, was: DocPage, margin: Float, measure: DocLayout.TextShaper): Cut? {
        val floor = floorOf(was, margin)
        val blocks = body(page).map { it as TextBlock }
        val lines = ArrayList<Placed>()
        var d = 0f
        for ((k, b) in blocks.withIndex()) {
            val own = was.editBlock(b.id)
            if (b.dirty) {
                val laid = DocLayout.block(b, measure, d, own, DocSaver.keeps(b, was))
                laid.paragraphs.forEachIndexed { n, p -> p.lines.forEachIndexed { l, line -> lines += Placed(b, n, p, l, line.start, line.top, line.bottom, line.baseline, !p.kept || p.shift > 0f, line.hyphen != null) } }
                d += if (b.paragraphs.all { it.text.isBlank() }) -((blocks.getOrNull(k + 1)?.region?.top ?: b.region.bottom) - b.region.top) else laid.delta
            } else b.paragraphs.forEachIndexed { n, p ->
                val size = DocLayout.firstSize(p)
                p.places.forEachIndexed { l, at -> lines += Placed(b, n, null, l, at.start, at.baseline + d - 0.9f * size, at.baseline + d + 0.3f * size, at.baseline + d, d > 0f, false) }
                if (p.places.isEmpty() && p.text.isNotBlank()) return null
            }
        }
        var at = lines.indexOfFirst { it.moves && it.bottom > floor + 0.5f }
        if (at < 0) return null
        // Not in the middle of a word, and a heading goes with the words under it.
        while (at > 0 && lines[at].line > 0 && (lines[at - 1].hyphen || lines[at].start.let { s -> s > 0 && !lines[at].block.paragraphs[lines[at].para].text[s - 1].isWhitespace() })) at--
        while (at > 0 && lines[at].line == 0 && lines[at - 1].let { it.block.paragraphs[it.para] }.headingLevel > 0) at--
        if (at <= 0) return null
        val first = lines[at]
        val k = blocks.indexOf(first.block)
        // Links, notes and lines drawn among the words that go would be left behind.
        val gone = first.block.paragraphs.drop(first.para) + blocks.drop(k + 1).flatMap { it.paragraphs }
        if (gone.any { p -> p.runs.any { it.link != null } }) return null
        val top = gone.mapNotNull { p -> p.baseline.takeIf { it.isFinite() }?.let { it - DocLayout.firstSize(p) } }.minOrNull()
        if (top != null) {
            val band = bandOf(first.block)
            val drawn = gone.any { p -> p.runs.any { it.style.underline || it.style.strike } }
            if (was.fixed.any { f -> f.rect.bottom > top && f.rect.top < floor && f.rect.left < band.right && f.rect.right > band.left && !(f is FixedItem.Rule && drawn) }) return null
        }
        // Each paragraph that goes, as far below the one before it as it is now.
        val moved = ArrayList<DocParagraph>()
        val heads = HashMap<Int, List<DocParagraph>>()
        for ((n, b) in blocks.withIndex().drop(k)) {
            val from = if (n == k) first.para else 0
            val stay = ArrayList(b.paragraphs.take(from))
            b.paragraphs.drop(from).forEachIndexed { m, p ->
                val cutAt = if (n == k && m == 0) first.start else 0
                val (head, tail) = split(p, cutAt)
                head?.let { stay += it }
                val firstLine = lines.firstOrNull { it.block === b && it.para == from + m && it.start >= cutAt }
                val before = firstLine?.let { f -> lines.getOrNull(lines.indexOf(f) - 1) }
                moved += tail.unplaced().copy(gapBefore = if (moved.isEmpty() || firstLine == null || before == null) Float.NaN else firstLine.baseline - before.baseline)
            }
            heads[b.id] = stay
        }
        while (moved.isNotEmpty() && moved.last().text.isBlank()) moved.removeAt(moved.lastIndex)
        if (moved.isEmpty()) return null
        // The page's last paragraph, as it was: then the next page may go on with it.
        val end = blocks.last().paragraphs.lastOrNull()
        val endWas = (body(was).last() as TextBlock).paragraphs.last()
        return Cut(
            page.copy(blocks = page.blocks.map { b -> heads[b.id]?.let { (b as TextBlock).edited(it) } ?: b }),
            moved, end != null && end.samePlace(endWas)
        )
    }

    private fun split(p: DocParagraph, at: Int): Pair<DocParagraph?, DocParagraph> {
        if (at <= 0) return null to p
        val left = ArrayList<DocRun>(); val right = ArrayList<DocRun>()
        var k = 0
        for (r in p.runs) {
            val n = (at - k).coerceIn(0, r.text.length)
            if (n > 0) left += r.copy(text = r.text.substring(0, n))
            if (n < r.text.length) right += r.copy(text = r.text.substring(n))
            k += r.text.length
        }
        while (left.size > 1 && left.last().text.isBlank()) left.removeAt(left.lastIndex)
        left[left.lastIndex] = left.last().let { it.copy(text = it.text.trimEnd()) }
        return p.copy(runs = left, goesOn = true) to
            p.copy(runs = right, firstIndent = 0f, list = PdfTextEditor.ListStyle.NONE, listMarker = "", markerStyle = null, tabs = emptyList(), spaceBefore = 0f)
    }

    /** [next] with what was cut off the page before at its top. */
    private fun put(cut: Cut, was: DocPage, next: DocPage): DocPage {
        val (b, above) = start(next) ?: (body(next).first() as TextBlock to 0)
        val old = b.paragraphs.drop(above)
        val moved = ArrayList(cut.moved)
        // As far under the page's own head as the text was.
        moved[0] = moved[0].copy(firstSize = old.firstOrNull()?.firstSize ?: Float.NaN, gapBefore = if (above > 0) old.first().gapBefore else Float.NaN)
        val head = old.firstOrNull()
        if (head == null) return next.copy(blocks = next.blocks.map { if (it.id == b.id) b.edited(moved) else it })
        val last = (body(was).last() as TextBlock).paragraphs.last()
        val gap = moved.last().gapBefore
        val joined = if (cut.endsPage && oneParagraph(last, head)) {
            val tail = moved.removeAt(moved.lastIndex)
            val space = if (tail.text.lastOrNull()?.isWhitespace() != false || head.text.firstOrNull()?.isWhitespace() != false) "" else " "
            val runs = tail.runs.dropLast(1) + tail.runs.last().let { it.copy(text = it.text + space) } + head.runs
            head.copy(
                runs = runs, gapBefore = gap, firstIndent = tail.firstIndent, list = tail.list, listMarker = tail.listMarker, markerStyle = tail.markerStyle,
                indentLeft = tail.indentLeft, firstSize = head.firstSize
            )
        } else head.copy(gapBefore = usualGap(was, moved.last(), head))
        return next.copy(blocks = next.blocks.map { if (it.id == b.id) b.edited(b.paragraphs.take(above) + moved + joined + old.drop(1)) else it })
    }

    /** How far apart two such paragraphs are on [page]; NaN when it has none. */
    private fun usualGap(page: DocPage, a: DocParagraph, b: DocParagraph): Float {
        if (a.headingLevel != b.headingLevel) return Float.NaN
        val size = DocLayout.firstSize(b)
        return body(page).flatMap { (it as TextBlock).paragraphs }.zipWithNext().filter { (x, y) ->
            x.headingLevel == a.headingLevel && y.headingLevel == b.headingLevel && abs(DocLayout.firstSize(y) - size) < 0.3f && (x.list == PdfTextEditor.ListStyle.NONE) == (a.list == PdfTextEditor.ListStyle.NONE)
        }.map { (x, y) -> y.baseline - x.lastBaseline }.filter { it.isFinite() && it > 0f }.sorted().let { if (it.isEmpty()) Float.NaN else it[it.size / 2] }
    }

    /** True when [b], at the top of a page, goes on with [a], the last of the page before. */
    private fun oneParagraph(a: DocParagraph, b: DocParagraph): Boolean {
        if (a.headingLevel > 0 || b.headingLevel > 0 || b.list != PdfTextEditor.ListStyle.NONE || b.listMarker.isNotEmpty() || b.firstIndent > 1f) return false
        if (abs(DocLayout.firstSize(a) - DocLayout.firstSize(b)) > 0.3f) return false
        val end = a.text.trimEnd().lastOrNull() ?: return false
        val begin = b.text.trimStart().firstOrNull() ?: return false
        // A capital may begin the next paragraph as well: then the two stay apart, which at worst leaves a short line.
        return begin.isLowerCase() && end != ':'
    }
}
