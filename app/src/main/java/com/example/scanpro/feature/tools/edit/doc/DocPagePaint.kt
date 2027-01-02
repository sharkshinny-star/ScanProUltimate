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
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocRect
import com.example.scanpro.imaging.doc.DocSaver
import com.example.scanpro.imaging.doc.DocTable
import com.example.scanpro.imaging.doc.FixedItem
import com.example.scanpro.imaging.doc.TextBlock
import com.example.scanpro.imaging.doc.placedByHand
import kotlin.math.abs

/** A picture of the page and what it shows: the changed blocks as they were then (none: the PDF as it is), and how far each block had moved. */
internal class DocPicture(
    val bitmap: Bitmap?, val changed: Map<Int, TextBlock> = emptyMap(), val moved: Map<Int, Float> = emptyMap(),
    /** The pictures of the page that are changed in it (moved, replaced, deleted), as they are in it. */
    val images: List<DocImage> = emptyList(),
    /** How far down each picture that went with the text is in it, by picture id. */
    val movedImages: Map<Int, Float> = emptyMap(),
    /** The pages the save inserts after it for text that no longer fits, in order, and where each block's column goes on to them. */
    val more: List<Bitmap> = emptyList(), val jumps: Map<Int, List<DocSaver.PageJump>> = emptyMap()
) {
    /** The page and the ones inserted after it, top first. */
    val sheets: List<Bitmap> = listOfNotNull(bitmap) + more
}

/** The room between a page and the one inserted after it, in points: both are one tall page to the editor (F1002). */
internal const val SHEET_GAP = 14f

/**
 * The page's text as it is now over the last [DocPicture] of it: where every block's lines are. Text that no longer fits is
 * on further sheets below the page, where the save inserts pages for it: a point there is as far down as it is seen.
 */
internal class DocPageLayout(
    val page: DocPage, private val original: DocPage?, val picture: DocPicture, val screen: DocScreenText,
    /** The room the save keeps at a page's foot ([DocSaver.bottomMargin]). */
    margin: Float = DocSaver.bottomMargin(DocModel(listOf(page)))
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

    /** From one sheet's top to the next one's. */
    val sheetStep: Float = page.height + SHEET_GAP
    private val limits = DocSaver.flowLimits(page, margin)
    /** Where each block's column goes on to the next sheet now. */
    private val jumps: Map<Int, List<DocSaver.PageJump>>
    /** How many sheets there are: the page, and the pages inserted after it. */
    val sheets: Int get() = 1 + (jumps.values.maxOfOrNull { js -> js.maxOf { it.sheet } + 1 } ?: 0)
    /** How far down the last sheet ends. */
    val height: Float get() = sheetStep * sheets - SHEET_GAP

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
        jumps = if (changed.isEmpty() && picture.jumps.isEmpty()) emptyMap() else HashMap<Int, List<DocSaver.PageJump>>().apply {
            for ((band, column) in columns) {
                // (One that only went down with what grew above it goes on where the save found it does.)
                val found = jumpsOf(band, column).ifEmpty { column.firstNotNullOfOrNull { picture.jumps[it.id] }.orEmpty() }.ifEmpty { continue }
                for (b in column) for (id in idsOf(b)) put(id, found)
            }
        }
    }

    /** Where [column]'s text goes on to new pages, as the save will find it. */
    private fun jumpsOf(band: DocRect, column: List<DocBlock>): List<DocSaver.PageJump> {
        val edited = column.filter { b -> idsOf(b).any { blocks[it]?.dirty == true } }.ifEmpty { return emptyList() }
        val apart = column.all { it is TextBlock && original != null && it.id !in extracted }
        val below = if (apart) emptyList() else page.blocks.filter { it !in column && it.region.top >= band.bottom - 1f && it.region.left < band.right && it.region.right > band.left }
        val floor = if (apart) page.height else minOf(limits.first, (below.minOfOrNull { it.region.top } ?: Float.MAX_VALUE) - 2f)
        val floors = if (apart) DocSaver.Floors(floor, floor) else DocSaver.floorsOf(page, band, floor, page.fixed.map { it.rect } + page.images.filter { !it.deleted }.map { it.rect }, below, limits.first)
        val from = edited.minOf { it.region.top }
        val parts = column.filter { it.region.top >= from - 0.5f }.flatMap { b ->
            val dy = moved[b.id] ?: 0f
            when {
                b is TextBlock && b.dirty -> layOut(b, dy).paragraphs.flatMap { p ->
                    val down = p.paragraph.baseline.let { if (it.isFinite()) p.firstBaseline - it else Float.MAX_VALUE }
                    p.lines.map { DocSaver.FlowPart(it.top, it.bottom, true, down) }
                }
                b is TextBlock && b.paragraphs.all { it.places.isNotEmpty() } ->
                    b.paragraphs.flatMap { p -> val size = DocLayout.firstSize(p); p.places.map { DocSaver.FlowPart(it.baseline + dy - 0.9f * size, it.baseline + dy + 0.25f * size, dy > 0f, maxOf(dy, 0f)) } }
                b is DocTable -> DocSaver.rowParts(b, page.fixed.filter { (it is FixedItem.Rule || it is FixedItem.Fill) && b.region.contains(it.rect.centreX, it.rect.centreY) }.map { it.rect })
                    .map { (top, bottom) -> DocSaver.FlowPart(top + dy, bottom + dy, dy > 0f, maxOf(dy, 0f), row = true) }
                else -> listOf(DocSaver.FlowPart(b.region.top + dy, b.region.bottom + dy, dy > 0f, maxOf(dy, 0f)))
            }
        }.sortedBy { it.top }
        // The columns under it go down when it gets longer, as far as the page has room (F1074).
        val room = if (below.isEmpty() || below.any { it is TextBlock && it.kind != BlockKind.BODY }) null else limits.first
        val own = DocSaver.fit(parts, floors, limits.second, room = room).jumps
        // The save moves rules and pictures as well, so its own places are right while nothing much moved since.
        val saved = column.firstNotNullOfOrNull { picture.jumps[it.id] } ?: return own
        return if (saved.size == own.size && saved.zip(own).all { (a, b) -> abs(a.from - b.from) < SAME_JUMP }) saved else own
    }

    /** How much further down than the column alone would have it what is at [y] is, for a column that goes on at [jumps]. */
    private fun past(jumps: List<DocSaver.PageJump>?, y: Float): Float =
        jumps?.lastOrNull { y >= it.from - 1.5f }?.let { it.offset + (it.sheet + 1) * sheetStep } ?: 0f

    /** [laid] with each line on the sheet it is on. */
    private fun onSheets(laid: DocLayout.Laid, jumps: List<DocSaver.PageJump>?): DocLayout.Laid = if (jumps.isNullOrEmpty()) laid else laid.copy(
        paragraphs = laid.paragraphs.map { p ->
            val lines = p.lines.map { l -> past(jumps, l.top).let { if (it == 0f) l else l.copy(baseline = l.baseline + it) } }
            if (lines == p.lines) p else p.copy(lines = lines, kept = false)
        }
    )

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
    fun laid(id: Int): DocLayout.Laid? = blocks[id]?.let { b -> laid.getOrPut(id) { onSheets(layOut(b, moved[id] ?: 0f), jumps[id]) } }

    /** How far down sheet [sheet] the text of the column [band] goes: now, or in the picture ([shown]). */
    private fun reach(band: DocRect, sheet: Int, shown: Boolean): Float = reached.getOrPut(Triple(band, sheet, shown)) {
        page.blocks.filter { bandOf(it) == band && (it !is TextBlock || it.kind != BlockKind.HEADER_FOOTER) }.maxOfOrNull { b ->
            if (b is TextBlock) {
                val l = if (shown) shown(b.id)?.let { v -> onSheets(layOut(v, picture.moved[b.id] ?: 0f), picture.jumps[b.id]) } else laid(b.id)
                l?.lines?.map { it.baseline + 0.28f * it.size - sheet * sheetStep }?.filter { it <= page.height }?.maxOrNull() ?: 0f
            } else {
                val foot = b.region.bottom + ((if (shown) picture.moved else moved)[b.id] ?: 0f)
                (foot + past((if (shown) picture.jumps else jumps)[b.id], foot - 1f) - sheet * sheetStep).takeIf { it <= page.height } ?: 0f
            }
        } ?: 0f
    }
    private val reached = HashMap<Triple<DocRect, Int, Boolean>, Float>()

    /** The box block [b] fills on the screen now. */
    fun region(b: TextBlock): DocRect {
        val dy = moved[b.id] ?: 0f
        if (!b.dirty) {
            val top = b.region.top + dy
            val foot = b.region.bottom + dy
            return if (dy == 0f && jumps[b.id] == null) b.region
            else b.region.copy(top = top + past(jumps[b.id], top), bottom = foot + past(jumps[b.id], foot - b.paragraphs.lastOrNull().let { if (it == null) 11f else DocLayout.firstSize(it) }))
        }
        val l = laid(b.id)?.takeIf { it.paragraphs.isNotEmpty() } ?: return b.region
        return DocRect(minOf(b.region.left, l.lines.minOf { it.left }), minOf((b.region.top + dy).let { it + past(jumps[b.id], it) }, l.top), maxOf(b.region.right, l.lines.maxOf { it.right }), maxOf(b.region.top + dy + 1f, l.bottom))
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
        return DocRect(left, top, maxOf(right, b.region.right), if (sheets > 1 || picture.more.isNotEmpty()) maxOf(height, picture.sheets.size * sheetStep - SHEET_GAP) else under ?: page.height)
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
        val then = thenBlock?.let { b -> before.getOrPut(id) { onSheets(layOut(b, picture.moved[id] ?: 0f), picture.jumps[id]) } }?.paragraphs.orEmpty()
        val any = nowBlock ?: thenBlock ?: return
        val band = any.band ?: any.region
        val area = strip(any, band)
        // Which paragraph of the picture each paragraph now is.
        val from = IntArray(now.size) { -1 }
        var next = 0
        now.forEachIndexed { k, p ->
            val at = (next until then.size).firstOrNull { then[it].paragraph === p.paragraph || then[it].paragraph == p.paragraph }
                ?: (next until then.size).firstOrNull { p.paragraph.baseline.isFinite() && p.paragraph.baseline == then[it].paragraph.baseline }
            if (at != null) { from[k] = at; next = at + 1 }
        }
        // The same words on the same lines: one that a page's end now cuts, or no longer does, is drawn again.
        fun same(k: Int) = from[k] >= 0 && then[from[k]].let { q ->
            q.paragraph == now[k].paragraph && (q.lines.size != now[k].lines.size || q.lines.indices.all { abs(q.lines[it].baseline - q.firstBaseline - now[k].lines[it].baseline + now[k].firstBaseline) < 1f })
        }
        val paged = jumps[id] != null || picture.jumps[id] != null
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
        /** Where the part of the picture that goes with paragraph [j] ends: at the next one, or at the foot of its own sheet. */
        fun foot(j: Int): Float {
            val end = top(j + 1)
            if (!paged) return end
            val sheet = (wordsFoot(then[j]) / sheetStep).toInt()
            return if ((end / sheetStep).toInt() == sheet && j < then.lastIndex) end else minOf(end, sheet * sheetStep + maxOf(limits.first, reach(band, sheet, shown = true)) + 2f).coerceAtLeast(wordsFoot(then[j]))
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
            if (same(k)) { copy(c, area.left, top(j), area.right, foot(j), shift(k)); continue }
            // Its bullet or number, drawn apart from its words, and what is under it stay the picture's.
            val left = q.lines.first().left - 0.3f
            if (!marks(p, q)) copy(c, area.left, top(j), left, wordsFoot(q).coerceAtMost(q.firstBaseline + 0.28f * q.lines.first().size), shift(k))
            words(c, p, marker = marks(p, q))
            copy(c, area.left, wordsFoot(q), area.right, maxOf(wordsFoot(q), foot(j)), p.lastBaseline - q.lastBaseline)
        }
        if (now.isEmpty() || from.last() < then.lastIndex) {
            // The last paragraphs went: what follows the block closes up.
            val foot = wordsFoot(then.last())
            val up = (now.lastOrNull()?.lastBaseline ?: (then.first().firstBaseline - then.first().lines.first().size)) - then.last().lastBaseline
            copy(c, area.left, foot, area.right, if (paged) foot(then.lastIndex) else area.bottom, up)
        }
        // The running heads and feet, and what stays under the column, are not the text's: as the picture has them.
        if (paged) for (sheet in picture.sheets.indices) {
            val at = sheet * sheetStep
            if (sheet > 0) copy(c, area.left, at, area.right, at + limits.second - 4f, 0f)
            // (Text may reach into the margin above them, F1066: the picture's margin was drawn over its last line.)
            copy(c, area.left, at + maxOf(limits.first, reach(band, sheet, shown = false), reach(band, sheet, shown = true)) + 2f, area.right, at + page.height, 0f)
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
        if (right - left < 0.1f) return
        for ((n, b) in picture.sheets.withIndex()) {
            val at = n * sheetStep
            val from = maxOf(top, at) - at
            val to = minOf(bottom - at, page.height)
            if (to - from < 0.1f) continue
            val s = b.width / page.width
            source.set((left * s).toInt(), Math.round(from * s), Math.round(right * s), Math.round(to * s))
            if (source.isEmpty) continue
            target.set(source.left / s, source.top / s + at + dy, source.right / s, source.bottom / s + at + dy)
            c.drawBitmap(b, source, target, pixels)
        }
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
        /** How far, in points, a page's end may have moved in the text since the picture for the picture's to be still used. */
        const val SAME_JUMP = 24f
        val fill = Paint()
        val pixels = Paint(Paint.FILTER_BITMAP_FLAG)
    }
}
