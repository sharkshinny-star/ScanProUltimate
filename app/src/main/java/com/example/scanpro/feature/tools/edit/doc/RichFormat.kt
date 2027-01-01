package com.example.scanpro.feature.tools.edit.doc

import androidx.compose.ui.text.TextRange
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.PdfTextEditor.ListStyle
import com.example.scanpro.imaging.doc.BlockKind
import com.example.scanpro.imaging.doc.DocAlign
import com.example.scanpro.imaging.doc.DocParagraph
import com.example.scanpro.imaging.doc.DocRun
import com.example.scanpro.imaging.doc.RunStyle
import com.example.scanpro.imaging.doc.TextBlock
import kotlin.math.abs

/** What the formatting bar can do (R4). Character formats go to the selection (or the typing style at the cursor); align, lists, spacing and indent to paragraphs. */
internal sealed interface FormatOp {
    data object Bold : FormatOp
    data object Italic : FormatOp
    data object Underline : FormatOp
    data class SizeBy(val delta: Float) : FormatOp
    data class SizeTo(val size: Float) : FormatOp
    data class Colour(val rgb: Int) : FormatOp
    /** The letters' font. [Family.ORIGINAL][PdfTextEditor.Family.ORIGINAL] is the PDF's own again, looked up in [own] by weight and slant. */
    data class Font(val family: PdfTextEditor.Family, val own: List<RunStyle> = emptyList()) : FormatOp
    data class Align(val align: DocAlign) : FormatOp
    data class ListOf(val style: ListStyle) : FormatOp
    /** The lines [times] single spacing apart (F1052). */
    data class Spacing(val times: Float) : FormatOp
    /** One step further in from the left, or back out. */
    data class Indent(val more: Boolean) : FormatOp

    /** True for what is done to whole paragraphs, not to letters. */
    val ofParagraphs: Boolean get() = this is Align || this is ListOf || this is Spacing || this is Indent
}

/** The bar's buttons as they should look: which toggles are on, the size and colour at the cursor, the paragraph's align and list. */
internal data class FormatState(
    val bold: Boolean, val italic: Boolean, val underline: Boolean, val size: Float, val colour: Int,
    val align: DocAlign, val list: ListStyle,
    /** The font at the cursor: the PDF's own ([PdfTextEditor.Family.ORIGINAL]) or the family chosen here. */
    val family: PdfTextEditor.Family = PdfTextEditor.Family.ORIGINAL,
    /** Which of [RichFormat.SPACINGS] the paragraphs have; null for another one, or several. */
    val spacing: Float? = null,
    /** Whether the paragraphs can go a step further in, and back out. */
    val indentMore: Boolean = false, val indentLess: Boolean = false,
    /** False for text whose spacing and indent are the page's own: a running head, words on a scan. */
    val spaced: Boolean = false
)

/**
 * R4's formatting on a block's paragraphs, pure Kotlin (tested without a screen). Positions are offsets into the block's
 * text, paragraphs joined by "\\n" as the field holds it.
 */
internal object RichFormat {
    const val MIN_SIZE = 6f
    const val MAX_SIZE = 72f
    private const val LIST_INDENT = 18f
    private const val MARKER_HANG = -14f

    /** The line spacings offered, as in a word processor: times single spacing. */
    val SPACINGS = listOf(1f, 1.15f, 1.5f, 2f)
    /** [DocParagraph.lineSpacing] of single spacing. */
    private const val SINGLE = 1.2f
    /** How far one step in or out goes (points): as far as a list is set in. */
    private const val INDENT_STEP = 18f

    private fun bounds(paragraphs: List<DocParagraph>): List<IntRange> {
        var at = 0
        return paragraphs.map { p -> (at until at + p.text.length).also { at += p.text.length + 1 } }
    }

    private fun start(r: IntRange) = r.first
    private fun end(r: IntRange) = r.last + 1

    /** The style of the letter before [cursor] (else the one after, else the first run's). */
    fun styleAt(paragraphs: List<DocParagraph>, cursor: Int): RunStyle {
        val b = bounds(paragraphs)
        fun charStyle(offset: Int): RunStyle? {
            val i = b.indexOfFirst { offset >= start(it) && offset < end(it) }
            if (i < 0) return null
            var at = start(b[i])
            for (r in paragraphs[i].runs) { if (offset < at + r.text.length) return r.style; at += r.text.length }
            return null
        }
        return charStyle(cursor - 1) ?: charStyle(cursor)
            ?: paragraphs.firstOrNull { it.runs.isNotEmpty() }?.runs?.let { runs -> runs.firstOrNull { it.text.isNotEmpty() } ?: runs.first() }?.style
            ?: RunStyle.PLAIN
    }

    private fun stylesIn(paragraphs: List<DocParagraph>, from: Int, to: Int): List<RunStyle> {
        val out = ArrayList<RunStyle>()
        var at = 0
        for (p in paragraphs) {
            for (r in p.runs) {
                val a = maxOf(from, at); val z = minOf(to, at + r.text.length)
                if (z > a) repeat(z - a) { out += r.style }
                at += r.text.length
            }
            at += 1
        }
        return out
    }

    /** The paragraphs a selection from [from] to [to] touches (the one holding the cursor when collapsed). */
    private fun touched(paragraphs: List<DocParagraph>, from: Int, to: Int): List<Int> {
        val b = bounds(paragraphs)
        return b.indices.filter { i ->
            val s = start(b[i]); val e = end(b[i])
            if (from == to) s <= from && from <= e else e >= from && s < to
        }
    }

    /** [rooms]: for each paragraph how wide its column is, 0 where its spacing and indent are the page's own. */
    fun stateOf(
        paragraphs: List<DocParagraph>, selection: TextRange, pending: RunStyle?, own: List<RunStyle> = emptyList(), rooms: List<Float> = emptyList()
    ): FormatState {
        val from = selection.min; val to = selection.max
        val styles = if (from < to) stylesIn(paragraphs, from, to).ifEmpty { listOf(styleAt(paragraphs, to)) } else listOf(pending ?: styleAt(paragraphs, from))
        val first = styles.first()
        val touched = touched(paragraphs, from, to)
        val hit = touched.map { paragraphs[it] }
        val set = touched.map { paragraphs[it] to rooms.getOrElse(it) { 0f } }.filter { (_, room) -> room > 0f }
        return FormatState(
            bold = styles.all { it.bold }, italic = styles.all { it.italic }, underline = styles.all { it.underline },
            size = first.size, colour = first.colour,
            align = hit.firstOrNull()?.align ?: DocAlign.LEFT,
            list = hit.map { it.list }.distinct().singleOrNull() ?: ListStyle.NONE,
            family = familyShown(first, own),
            spacing = set.map { (p, _) -> spacingShown(p) }.distinct().singleOrNull(),
            indentMore = set.any { (p, room) -> indented(p, true, room) != p }, indentLess = set.any { (p, room) -> indented(p, false, room) != p },
            spaced = set.isNotEmpty()
        )
    }

    /** The one of [SPACINGS] [p]'s lines are apart, near enough; null for none of them. */
    private fun spacingShown(p: DocParagraph): Float? = SPACINGS.firstOrNull { abs(p.lineSpacing / SINGLE - it) < 0.07f }

    /** [p] a step further in, or back out: never out of its column [room] wide, a list's marker included, nor over half way into it. */
    private fun indented(p: DocParagraph, more: Boolean, room: Float): DocParagraph {
        if (room <= 0f) return p
        val least = maxOf(0f, -p.firstIndent)
        val to = if (more) p.indentLeft + INDENT_STEP else maxOf(p.indentLeft - INDENT_STEP, least)
        return if (more && to > room / 2f || !more && to >= p.indentLeft) p else p.copy(indentLeft = to)
    }

    /**
     * The paragraphs the selection touches with their lines [times] single spacing apart; [rooms] as in [stateOf]. One that had
     * that spacing on the page ([was], for each paragraph as it was there) gets exactly that again.
     */
    fun spacing(paragraphs: List<DocParagraph>, from: Int, to: Int, times: Float, rooms: List<Float>, was: List<DocParagraph?> = emptyList()): List<DocParagraph> {
        val hit = touched(paragraphs, from, to).filter { rooms.getOrElse(it) { 0f } > 0f }.toSet()
        return paragraphs.mapIndexed { i, p ->
            if (i !in hit || spacingShown(p) == times) p
            else p.copy(lineSpacing = was.getOrNull(i)?.takeIf { spacingShown(it) == times }?.lineSpacing ?: (times * SINGLE))
        }
    }

    /** The paragraphs the selection touches one step further in, or back out; [rooms] as in [stateOf]. */
    fun indent(paragraphs: List<DocParagraph>, from: Int, to: Int, more: Boolean, rooms: List<Float>): List<DocParagraph> {
        val hit = touched(paragraphs, from, to).toSet()
        return paragraphs.mapIndexed { i, p -> if (i in hit) indented(p, more, rooms.getOrElse(i) { 0f }) else p }
    }

    /** How wide the column of [block] is for its paragraphs' indent; 0 when spacing and indent are not for this kind of text. */
    fun roomOf(block: TextBlock): Float {
        if (block.kind == BlockKind.HEADER_FOOTER || block.kind == BlockKind.OCR || block.kind == BlockKind.TURNED) return 0f
        val band = block.band ?: block.region
        return maxOf(band.right, block.roomRight.takeIf { it.isFinite() } ?: band.right) - band.left
    }

    /** Which font choice [style] stands for: "Same as PDF" for any of the PDF's own fonts, and for what the block had ([own]). */
    fun familyShown(style: RunStyle, own: List<RunStyle>): PdfTextEditor.Family = when {
        own.any { it.fontRef == style.fontRef && it.family == style.family } -> PdfTextEditor.Family.ORIGINAL
        style.fontRef.isNotEmpty() && !style.family.carried -> PdfTextEditor.Family.ORIGINAL
        else -> style.family
    }

    private fun font(op: FormatOp.Font, style: RunStyle): RunStyle {
        if (op.family != PdfTextEditor.Family.ORIGINAL) return style.copy(fontRef = "", family = op.family)
        val own = op.own.firstOrNull { it.bold == style.bold && it.italic == style.italic } ?: op.own.firstOrNull() ?: return style
        return style.copy(fontRef = own.fontRef, family = own.family)
    }

    /** The letters a font choice changes when none are selected: all of the paragraphs the cursor is in, so the choice is seen at once. */
    fun paragraphRange(paragraphs: List<DocParagraph>, cursor: Int): IntRange? {
        val hit = touched(paragraphs, cursor, cursor).ifEmpty { return null }
        val b = bounds(paragraphs)
        return b[hit.first()].first..b[hit.last()].last
    }

    /** [style] with letters [size] high: raised ones stay as far up for their size (F897). */
    private fun sized(style: RunStyle, size: Float): RunStyle = size.coerceIn(MIN_SIZE, MAX_SIZE).let { style.copy(size = it, rise = style.rise * it / style.size) }

    /** [op]'s character change applied to [style]; [on] is the toggled state to move to. */
    fun apply(op: FormatOp, style: RunStyle, on: Boolean): RunStyle = when (op) {
        FormatOp.Bold -> style.copy(bold = on)
        FormatOp.Italic -> style.copy(italic = on)
        FormatOp.Underline -> style.copy(underline = on)
        is FormatOp.SizeBy -> sized(style, style.size + op.delta)
        is FormatOp.SizeTo -> sized(style, op.size)
        is FormatOp.Colour -> style.copy(colour = op.rgb and 0xFFFFFF)
        is FormatOp.Font -> font(op, style)
        else -> style
    }

    /** What a toggle op moves to: off when every letter of the selection (or the style at the cursor) already has it. */
    fun toggleTarget(op: FormatOp, state: FormatState): Boolean = when (op) {
        FormatOp.Bold -> !state.bold
        FormatOp.Italic -> !state.italic
        FormatOp.Underline -> !state.underline
        else -> true
    }

    /** [paragraphs] with [change] applied to the letters from [from] to [to]; untouched paragraphs are the same objects. */
    fun restyle(paragraphs: List<DocParagraph>, from: Int, to: Int, change: (RunStyle) -> RunStyle): List<DocParagraph> {
        var at = 0
        return paragraphs.map { p ->
            val pStart = at
            at += p.text.length + 1
            if (to <= pStart || from >= pStart + p.text.length && !(p.text.isEmpty() && from <= pStart && to > pStart)) return@map p
            val out = ArrayList<DocRun>()
            var k = pStart
            for (r in p.runs) {
                val rs = k; val re = k + r.text.length
                k = re
                val a = maxOf(from, rs); val z = minOf(to, re)
                if (r.text.isEmpty()) { out += if (from <= rs && to > rs) r.copy(style = change(r.style)) else r; continue }
                if (z <= a) { out += r; continue }
                if (a > rs) out += r.copy(text = r.text.substring(0, a - rs))
                out += r.copy(text = r.text.substring(a - rs, z - rs), style = change(r.style))
                if (z < re) out += r.copy(text = r.text.substring(z - rs))
            }
            val runs = merge(out)
            if (runs == p.runs) p else p.copy(runs = runs)
        }
    }

    /** Neighbouring runs of one style and link made one; an empty paragraph keeps one empty run. */
    fun merge(runs: List<DocRun>): List<DocRun> {
        val out = ArrayList<DocRun>()
        for (r in runs) {
            if (r.text.isEmpty()) continue
            val last = out.lastOrNull()
            if (last != null && last.style == r.style && last.link == r.link) out[out.lastIndex] = last.copy(text = last.text + r.text) else out += r
        }
        if (out.isEmpty()) out += runs.firstOrNull() ?: DocRun("", RunStyle.PLAIN)
        return out
    }

    /** [align] on the paragraphs the selection touches. */
    fun align(paragraphs: List<DocParagraph>, from: Int, to: Int, align: DocAlign): List<DocParagraph> {
        val hit = touched(paragraphs, from, to).toSet()
        return paragraphs.mapIndexed { i, p -> if (i in hit && p.align != align) p.copy(align = align) else p }
    }

    /** A bulleted or numbered list on the paragraphs the selection touches; off again when they all are one already. [was]: each as it was on the page. */
    fun list(paragraphs: List<DocParagraph>, from: Int, to: Int, style: ListStyle, was: List<DocParagraph?> = emptyList()): List<DocParagraph> {
        val hit = touched(paragraphs, from, to).toSet()
        val off = hit.isNotEmpty() && hit.all { paragraphs[it].list == style }
        val out = paragraphs.mapIndexed { i, p ->
            if (i !in hit) p
            else if (off) unlisted(p, was.getOrNull(i))
            else p.copy(
                list = style, listMarker = if (style == ListStyle.BULLET) "•" else "",
                indentLeft = maxOf(p.indentLeft, LIST_INDENT), firstIndent = if (p.list == ListStyle.NONE) MARKER_HANG else p.firstIndent
            )
        }
        return ListNumbers.after(paragraphs, out)
    }

    /**
     * [p] as plain text: no marker, and no indent for one. One that was plain text on the page ([was]) is set in as it was
     * there, and one set in further than a list is stays so.
     */
    private fun unlisted(p: DocParagraph, was: DocParagraph?): DocParagraph {
        val plain = was?.takeIf { it.list == ListStyle.NONE && it.listMarker.isEmpty() }
        val left = if (p.firstIndent == MARKER_HANG && p.indentLeft > LIST_INDENT) p.indentLeft else plain?.indentLeft ?: 0f
        return p.copy(list = ListStyle.NONE, listMarker = "", markerStyle = null, indentLeft = left, firstIndent = plain?.firstIndent ?: 0f)
    }

    /**
     * The empty list item Enter was pressed in, when [text] is [paragraphs]' text with only that new line more: the list
     * ends there, as in a word processor, instead of growing by one empty item after another. Null for any other change.
     * [cursor], where it is now, tells Enter in the empty item from Enter at the end of the line before it.
     */
    fun endedItem(paragraphs: List<DocParagraph>, text: String, cursor: Int = -1): Int? {
        val b = bounds(paragraphs)
        return paragraphs.indices.firstOrNull { i ->
            paragraphs[i].list != ListStyle.NONE && paragraphs[i].text.isEmpty() && (cursor < 0 || cursor == start(b[i]) + 1) && text.length == paragraphs.sumOf { it.text.length } + paragraphs.size &&
                text == paragraphs.joinToString("\n") { it.text }.let { it.substring(0, start(b[i])) + "\n" + it.substring(start(b[i])) }
        }
    }

    /** [paragraphs] with item [i] made plain text, the items after it counted again. */
    fun endList(paragraphs: List<DocParagraph>, i: Int): List<DocParagraph> =
        ListNumbers.after(paragraphs, paragraphs.mapIndexed { k, p -> if (k == i) unlisted(p, null) else p })

    /** Where paragraph [i] starts in the block's text. */
    fun startOf(paragraphs: List<DocParagraph>, i: Int): Int = start(bounds(paragraphs)[i])

    /** The marker shown before [p]'s text on screen, "" for none. */
    fun markerOf(p: DocParagraph): String = when (p.list) {
        ListStyle.NONE -> ""
        ListStyle.BULLET -> p.listMarker.ifBlank { "•" }
        else -> p.listMarker
    }

    /** Which of [paragraphs] the place [offset] in their text is in. */
    fun paragraphAt(paragraphs: List<DocParagraph>, offset: Int): Int = bounds(paragraphs).indexOfFirst { offset <= end(it) }.takeIf { it >= 0 } ?: paragraphs.lastIndex

    /**
     * [paragraphs] cut at [offset] into what stays and what goes on in a new block; null at the very start or end (nothing
     * to split off). The second part starts like the paragraph it came from, without its extracted baseline.
     */
    fun split(paragraphs: List<DocParagraph>, offset: Int): Pair<List<DocParagraph>, List<DocParagraph>>? {
        val total = paragraphs.sumOf { it.text.length } + (paragraphs.size - 1).coerceAtLeast(0)
        if (offset <= 0 || offset >= total) return null
        val b = bounds(paragraphs)
        val i = b.indexOfFirst { offset >= start(it) && offset <= end(it) }.takeIf { it >= 0 } ?: return null
        val p = paragraphs[i]
        val cut = offset - start(b[i])
        val left = ArrayList<DocRun>(); val right = ArrayList<DocRun>()
        var k = 0
        for (r in p.runs) {
            val a = k; val z = k + r.text.length
            k = z
            when {
                z <= cut -> left += r
                a >= cut -> right += r
                else -> { left += r.copy(text = r.text.substring(0, cut - a)); right += r.copy(text = r.text.substring(cut - a)) }
            }
        }
        val style = styleAt(listOf(p), cut)
        val head = p.copy(runs = merge(left.ifEmpty { listOf(DocRun("", style)) }))
        val tail = p.unplaced().copy(runs = merge(right.ifEmpty { listOf(DocRun("", style)) }))
        val rest = paragraphs.drop(i + 1).map { it.unplaced() }
        // Both parts keep counting as the one list they were.
        val all = ListNumbers.after(paragraphs, paragraphs.take(i) + head + tail + rest, (0..i).toList() + (i..paragraphs.lastIndex))
        return all.take(i + 1) to all.drop(i + 1)
    }

    /**
     * [first]'s paragraphs and [second]'s as one block: the last paragraph of the first and the first of the second made
     * one, with a space between when neither side has one. Returns them with the offset of the join.
     */
    fun join(first: List<DocParagraph>, second: List<DocParagraph>, space: Boolean): Pair<List<DocParagraph>, Int> {
        if (first.isEmpty()) return second to 0
        if (second.isEmpty()) return first to first.sumOf { it.text.length } + first.size - 1
        val a = first.last(); val b = second.first()
        val gap = space && a.text.isNotEmpty() && b.text.isNotEmpty() && !a.text.last().isWhitespace() && !b.text.first().isWhitespace()
        val runs = a.runs + (if (gap) listOf(DocRun(" ", a.runs.lastOrNull { it.text.isNotEmpty() }?.style ?: RunStyle.PLAIN)) else emptyList()) + b.runs
        val joined = a.copy(runs = merge(runs))
        val at = first.dropLast(1).sumOf { it.text.length + 1 } + a.text.length
        val rest = second.drop(1).map { it.unplaced() }
        return ListNumbers.after(first + second, first.dropLast(1) + joined + rest, first.indices.toList() + (first.size + 1..first.lastIndex + second.size)) to at
    }
}
