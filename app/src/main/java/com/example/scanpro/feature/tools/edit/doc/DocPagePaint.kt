package com.example.scanpro.feature.tools.edit.doc

import android.os.Build
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.example.scanpro.imaging.doc.BlockKind
import com.example.scanpro.imaging.doc.DocBlock
import com.example.scanpro.imaging.doc.DocImage
import com.example.scanpro.imaging.doc.DocLayout
import com.example.scanpro.imaging.doc.DocPage
import com.example.scanpro.imaging.doc.DocRect
import com.example.scanpro.imaging.doc.DocTable
import com.example.scanpro.imaging.doc.TextBlock
import com.example.scanpro.imaging.doc.placedByHand
import kotlin.math.abs

/** A picture of the page and what it shows: the changed blocks as they were then (none: the PDF as it is), and how far each block had moved. */
internal class DocPicture(
    val bitmap: Bitmap?, val changed: Map<Int, TextBlock> = emptyMap(), val moved: Map<Int, Float> = emptyMap(),
    /** The pictures of the page that are changed in it (moved, replaced, deleted), as they are in it. */
    val images: List<DocImage> = emptyList(),
    /** How far down each picture that went with the text is in it, by picture id. */
    val movedImages: Map<Int, Float> = emptyMap()
)

/** The page's text as it is now over the last [DocPicture] of it: where every block's lines are. */
internal class DocPageLayout(
    val page: DocPage, private val original: DocPage?, val picture: DocPicture, val screen: DocScreenText
) {
    private val blocks = page.editBlocks.associateBy { it.id }
    private val extracted = original?.editBlocks.orEmpty().associateBy { it.id }
    private val laid = HashMap<Int, DocLayout.Laid>()
    private val before = HashMap<Int, DocLayout.Laid>()

    /** Blocks that differ from the picture, top first. */
    val changed: List<Int> = (blocks.keys + picture.changed.keys)
        .filter { id -> now(id) != shown(id) }
        .sortedBy { (blocks[it] ?: picture.changed[it])?.region?.top ?: 0f }

    /** How far each block has moved down: as in the picture, and by what the changed blocks above it in its column grew since. */
    private val moved: Map<Int, Float>

    init {
        val out = HashMap(picture.moved)
        val columns = page.blocks.filter { it !is TextBlock || it.kind != BlockKind.HEADER_FOOTER }.groupBy { bandOf(it) }
        for (column in columns.values) {
            var grown = 0f
            for (b in column.sortedBy { it.region.top }) {
                if (grown != 0f) for (id in idsOf(b)) out[id] = (out[id] ?: 0f) + grown
                if (b is TextBlock && b.id in changed) grown += growth(b, column)
            }
        }
        moved = out
    }

    private fun idsOf(b: DocBlock) = if (b is DocTable) listOf(b.id) + b.cellBlocks.map { it.id } else listOf(b.id)
    private fun bandOf(b: DocBlock): DocRect = when (b) { is TextBlock -> b.band ?: b.region; is DocTable -> b.band ?: b.region }

    private fun now(id: Int): TextBlock? = blocks[id]?.takeIf { it.dirty } ?: extracted[id]
    private fun shown(id: Int): TextBlock? = picture.changed[id] ?: extracted[id]

    /** How much taller [b] is than in the picture. */
    private fun growth(b: TextBlock, column: List<DocBlock>): Float {
        if (b.kind == BlockKind.CELL || !b.baseline.isFinite()) return 0f
        fun high(v: TextBlock): Float =
            if (v.paragraphs.all { it.text.isBlank() } && v.dirty) -((column.map { it.region.top }.filter { it > b.region.top + 0.5f }.minOrNull() ?: b.region.bottom) - b.region.top)
            else layOut(v, 0f).delta
        return high(b) - (shown(b.id)?.let(::high) ?: 0f)
    }

    /** [b] laid out as the save lays it, [dy] lower: paragraphs left alone are where the page has them, line for line. */
    private fun layOut(b: TextBlock, dy: Float): DocLayout.Laid {
        val own = extracted[b.id]
        return DocLayout.block(b, screen.measure, dy, own) { p -> own != null && own.paragraphs.any { p.unchangedFrom(it) } }
    }

    /** Block [id] as it is now, where it is on the screen; null for none. */
    fun laid(id: Int): DocLayout.Laid? = blocks[id]?.let { b -> laid.getOrPut(id) { layOut(b, moved[id] ?: 0f) } }

    /** The box block [b] fills on the screen now. */
    fun region(b: TextBlock): DocRect {
        val dy = moved[b.id] ?: 0f
        if (!b.dirty) return if (dy == 0f) b.region else b.region.copy(top = b.region.top + dy, bottom = b.region.bottom + dy)
        val l = laid(b.id)?.takeIf { it.paragraphs.isNotEmpty() } ?: return b.region
        return DocRect(minOf(b.region.left, l.lines.minOf { it.left }), minOf(b.region.top + dy, l.top), maxOf(b.region.right, l.lines.maxOf { it.right }), maxOf(b.region.top + dy + 1f, l.bottom))
    }

    private val firstImages = original?.images.orEmpty().associateBy { it.id }

    /** The box picture [i] fills on the screen: lower or higher than [DocImage.rect] when it went with the text; one placed by hand is where it was put. */
    fun region(i: DocImage): DocRect {
        val dy = picture.movedImages[i.id] ?: 0f
        return if (dy == 0f || i.placedByHand(firstImages[i.id])) i.rect else i.rect.copy(top = i.rect.top + dy, bottom = i.rect.bottom + dy)
    }

    /** The strip of the page a column may be redrawn in: half way to the text beside it, or to the page's edge. */
    private fun strip(b: TextBlock, column: DocRect): DocRect {
        if (b.kind == BlockKind.CELL) return b.region
        val others = page.blocks.filter { it.id != b.id && bandOf(it) != column }
        val top = b.region.top
        val beside = others.filter { it.region.bottom > top }
        val left = beside.filter { it.region.right <= b.region.left + 1f }.maxOfOrNull { (it.region.right + minOf(column.left, b.region.left)) / 2f } ?: 0f
        val right = beside.filter { it.region.left >= b.region.right - 1f }.minOfOrNull { (it.region.left + b.region.right) / 2f } ?: page.width
        val under = others.filter { it.region.top >= b.region.bottom - 1f && it.region.left < right && it.region.right > left }.minOfOrNull { it.region.top - 2f }
        return DocRect(left, top, maxOf(right, b.region.right), under ?: page.height)
    }

    /**
     * Draws what changed since the picture over it (points, the page's top left corner at the canvas's): the changed
     * paragraph's words are taken off with a patch of the paper's colour and drawn again; everything the picture has
     * besides them (bullets, rules, the paragraphs below) is the picture's own, moved when the lines above grew.
     */
    fun draw(c: Canvas) { for (id in changed) runCatching { draw(c, id) } }

    private fun draw(c: Canvas, id: Int) {
        val nowBlock = blocks[id]?.takeIf { it.dirty } ?: extracted[id]
        val thenBlock = shown(id)
        val now = if (blocks[id] != null) laid(id)?.paragraphs.orEmpty() else emptyList()
        val then = thenBlock?.let { b -> before.getOrPut(id) { layOut(b, picture.moved[id] ?: 0f) } }?.paragraphs.orEmpty()
        val any = nowBlock ?: thenBlock ?: return
        val area = strip(any, any.band ?: any.region)
        // Which paragraph of the picture each paragraph now is.
        val from = IntArray(now.size) { -1 }
        var next = 0
        now.forEachIndexed { k, p ->
            val at = (next until then.size).firstOrNull { then[it].paragraph === p.paragraph || then[it].paragraph == p.paragraph }
                ?: (next until then.size).firstOrNull { p.paragraph.baseline.isFinite() && p.paragraph.baseline == then[it].paragraph.baseline }
            if (at != null) { from[k] = at; next = at + 1 }
        }
        fun same(k: Int) = from[k] >= 0 && then[from[k]].paragraph == now[k].paragraph
        fun shift(k: Int) = now[k].firstBaseline - then[from[k]].firstBaseline
        // How far the changed blocks above moved this one: their own drawing brought the page below them that far already.
        val along = if (now.isEmpty() || thenBlock == null) 0f else (moved[id] ?: 0f) - (picture.moved[id] ?: 0f)
        fun rests(k: Int) = from[k] == k && abs(shift(k) - along) < 0.01f
        val paper = paper(then, area)
        fun wordsTop(p: DocLayout.Para) = p.lines.first().let { it.baseline - 0.95f * it.size }
        fun wordsFoot(p: DocLayout.Para) = p.lastBaseline + 0.28f * p.lines.last().size
        fun top(j: Int): Float = if (j >= then.size) area.bottom else {
            val own = wordsTop(then[j])
            if (j == 0) own else maxOf(own, minOf(wordsFoot(then[j - 1]), then[j].firstBaseline - 0.7f * then[j].lines.first().size))
        }
        val still = now.size == then.size && now.indices.all { rests(it) && (same(it) || abs(now[it].lastBaseline - then[it].lastBaseline - along) < 0.01f) }
        if (still) {
            // Only words changed: nothing else is touched.
            for (k in now.indices) if (!same(k)) {
                // The lines that are the page's own in both stay the picture's (F958).
                val own = now[k].lines.filter { l -> l.stays && then[k].lines.any { it.stays && it.place == l.place && abs(l.baseline - it.baseline - along) < 0.01f } }.map { it.place }.toSet()
                wipeWords(c, then[k], along, paper, marks(now[k], then[k]), own)
                words(c, now[k], marker = marks(now[k], then[k]), own)
            }
            return
        }
        val first = now.indices.firstOrNull { !(same(it) && rests(it)) } ?: minOf(now.size, then.size)
        val start = minOf(if (first < then.size) top(first) + along else then.lastOrNull()?.let { wordsFoot(it) + along } ?: Float.MAX_VALUE, if (first < now.size) wordsTop(now[first]) else Float.MAX_VALUE)
        // A new block has nothing under it to take off or move.
        if (then.isEmpty()) { now.forEach { words(c, it) }; return }
        // The change is in the text only while its column has the paper's one colour; the page's own picture follows a moment later.
        // (Text typed past the page's foot shows below it.)
        val end = maxOf(area.bottom, now.lastOrNull()?.let { wordsFoot(it) + 2f } ?: 0f)
        if (start < end) { fill.color = paper; c.drawRect(area.left, start, area.right, end, fill) }
        c.save()
        c.clipRect(area.left, start, area.right, end)
        for (k in first until now.size) {
            val p = now[k]
            if (from[k] < 0) { words(c, p); continue }
            val j = from[k]
            val q = then[j]
            if (same(k)) { copy(c, area.left, top(j), area.right, top(j + 1), shift(k)); continue }
            // Its bullet or number, drawn apart from its words, and what is under it stay the picture's.
            val left = q.lines.first().left - 0.3f
            if (!marks(p, q)) copy(c, area.left, top(j), left, wordsFoot(q).coerceAtMost(q.firstBaseline + 0.28f * q.lines.first().size), shift(k))
            words(c, p, marker = marks(p, q))
            copy(c, area.left, wordsFoot(q), area.right, maxOf(wordsFoot(q), top(j + 1)), p.lastBaseline - q.lastBaseline)
        }
        if (now.isEmpty() || from.last() < then.lastIndex) {
            // The last paragraphs went: what follows the block closes up.
            val foot = wordsFoot(then.last())
            val up = (now.lastOrNull()?.lastBaseline ?: (then.first().firstBaseline - then.first().lines.first().size)) - then.last().lastBaseline
            copy(c, area.left, foot, area.right, area.bottom, up)
        }
        c.restore()
    }

    /** True when the marker of [now] is to be drawn: it is not the one the picture has before the words of [then]. */
    private fun marks(now: DocLayout.Para, then: DocLayout.Para) =
        now.paragraph.list != then.paragraph.list || now.paragraph.listMarker != then.paragraph.listMarker

    /** Takes the words of [p] off the picture, but for the lines of the page in [but]; what those reach into of the lines beside them is left too. */
    private fun wipeWords(c: Canvas, p: DocLayout.Para, dy: Float, paper: Int, marker: Boolean, but: Set<Int> = emptySet()) {
        fill.color = paper
        p.lines.forEachIndexed { n, l ->
            if (l.stays && l.place in but) return@forEachIndexed
            val above = p.lines.getOrNull(n - 1)?.takeIf { it.stays && it.place in but }?.let { it.baseline + 0.22f * it.size } ?: Float.NEGATIVE_INFINITY
            val below = p.lines.getOrNull(n + 1)?.takeIf { it.stays && it.place in but }?.let { it.baseline - 0.75f * it.size } ?: Float.POSITIVE_INFINITY
            c.drawRect(
                if (marker && n == 0) minOf(p.paragraph.region.left - 1f, l.left - l.size) else l.left - 0.3f, maxOf(l.baseline - 0.95f * l.size, above) + dy,
                l.right + 0.8f, minOf(l.baseline + 0.28f * l.size, below) + dy, fill
            )
        }
    }

    private fun words(c: Canvas, p: DocLayout.Para, marker: Boolean = true, but: Set<Int> = emptySet()) {
        if (marker) p.marker?.let { screen.draw(c, it, p.firstBaseline) }
        for (l in p.lines) for (piece in l.pieces + listOfNotNull(l.hyphen)) {
            if (l.stays && l.place in but) continue
            if (piece.text == "\t") continue
            val baseline = l.baseline - DocLayout.rise(piece.style, l.size)
            if (l.wordSpacing == 0f) { screen.draw(c, piece, baseline); continue }
            // A justified line: the room goes between the words, not into the letters.
            var at = 0
            for (word in piece.text.split(' ')) {
                val x = piece.x + screen.measure.width(piece.text.substring(0, at), piece.style) + piece.text.substring(0, at).count { it == ' ' } * l.wordSpacing
                screen.draw(c, piece.copy(text = word, x = x, width = screen.measure.width(word, piece.style)), baseline)
                at += word.length + 1
            }
        }
    }

    private val source = Rect()
    private val target = RectF()

    /** The picture's part from [left], [top] to [right], [bottom] (points) drawn [dy] lower. */
    private fun copy(c: Canvas, left: Float, top: Float, right: Float, bottom: Float, dy: Float) {
        val b = picture.bitmap ?: return
        if (right - left < 0.1f || bottom - top < 0.1f) return
        val s = b.width / page.width
        source.set((left * s).toInt(), Math.round(top * s), Math.round(right * s), Math.round(bottom * s))
        if (source.isEmpty) return
        target.set(source.left / s, source.top / s + dy, source.right / s, source.bottom / s + dy)
        c.drawBitmap(b, source, target, pixels)
    }

    /** The colour of the paper beside the words of [paragraphs]: the most common of a few points left and right of their lines. */
    private fun paper(paragraphs: List<DocLayout.Para>, area: DocRect): Int {
        val b = picture.bitmap ?: return Color.WHITE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && b.config == Bitmap.Config.HARDWARE) return Color.WHITE
        val s = b.width / page.width
        val seen = HashMap<Int, Int>()
        for (p in paragraphs) for (l in p.lines) for (x in floatArrayOf(minOf(l.right + 3f, area.right - 1f), l.right + 6f)) {
            val px = (x * s).toInt(); val py = ((l.baseline - 0.3f * l.size) * s).toInt()
            if (px !in 0 until b.width || py !in 0 until b.height) continue
            val colour = b.getPixel(px, py)
            if (Color.alpha(colour) == 255) seen[colour] = (seen[colour] ?: 0) + 1
        }
        return seen.maxByOrNull { it.value }?.key ?: Color.WHITE
    }

    private companion object {
        val fill = Paint()
        val pixels = Paint(Paint.FILTER_BITMAP_FLAG)
    }
}
