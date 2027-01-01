package com.example.scanpro.imaging

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.scale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Clears the thin strips of table or cloth left along the edges of a cropped page (F1018): a sheet is seldom quite straight, so
 * between four straight crop lines a little of what it lay on stays in the picture, and round a worn corner too. Such a strip is
 * given the colour of the paper beside it. The photo itself is not changed.
 *
 * Only what is clearly not the page is touched: a strip that starts at the picture's edge, is thin, stands out from light paper and
 * ends at a sharp line. A picture, a dark page, a printed bar, writing that runs to the edge and a soft shadow in a book's fold stay.
 */
internal object PageRim {
    private const val WORK_SIDE = 800
    /** The thickest strip, as a share of the page's short side. */
    private const val REACH = 0.035f
    private const val TILES = 8

    /** A plain picture, one ARGB number for each dot. */
    class Dots(val width: Int, val height: Int, val argb: IntArray)

    private class Paper(val luma: Int, val argb: Int) {
        val redGreen = Color.red(argb) - Color.green(argb)
        val blueGreen = Color.blue(argb) - Color.green(argb)
    }

    /** The page with its strips cleared; [page] itself when there are none, else [page] is recycled. */
    fun clean(page: Bitmap): Bitmap {
        val share = min(1f, WORK_SIDE.toFloat() / max(page.width, page.height))
        val small = page.scale((page.width * share).toInt().coerceAtLeast(1), (page.height * share).toInt().coerceAtLeast(1))
        val dots = IntArray(small.width * small.height).also { small.getPixels(it, 0, small.width, 0, 0, small.width, small.height) }
        val fill = find(Dots(small.width, small.height, dots))
        val (w, h) = small.width to small.height
        if (small !== page) small.recycle()
        if (fill == null) return page
        val out = if (page.isMutable) page else (page.copy(Bitmap.Config.ARGB_8888, true) ?: return page).also { page.recycle() }
        val band = (reach(w, h) + 6f) / share
        val row = IntArray(out.width)
        for (y in 0 until out.height) {
            if (y < band || y >= out.height - band) blend(out, row, y, 0, out.width, fill, w, h)
            else {
                val side = min(band.toInt(), out.width / 2)
                blend(out, row, y, 0, side, fill, w, h)
                blend(out, row, y, out.width - side, out.width, fill, w, h)
            }
        }
        return out
    }

    /** Lays [fill] (its alpha says how much) over the dots [from] until [to] of row [y]. */
    private fun blend(out: Bitmap, row: IntArray, y: Int, from: Int, to: Int, fill: IntArray, w: Int, h: Int) {
        val fy = ((y + 0.5f) * h / out.height - 0.5f).coerceIn(0f, h - 1f)
        val y0 = fy.toInt(); val y1 = min(y0 + 1, h - 1); val ty = fy - y0
        var read = false
        for (x in from until to) {
            val fx = ((x + 0.5f) * w / out.width - 0.5f).coerceIn(0f, w - 1f)
            val x0 = fx.toInt(); val x1 = min(x0 + 1, w - 1); val tx = fx - x0
            val a = fill[y0 * w + x0]; val b = fill[y0 * w + x1]; val c = fill[y1 * w + x0]; val d = fill[y1 * w + x1]
            if ((a or b or c or d) ushr 24 == 0) continue
            if (!read) { out.getPixels(row, from, out.width, from, y, to - from, 1); read = true }
            val wa = (1 - tx) * (1 - ty) * (a ushr 24); val wb = tx * (1 - ty) * (b ushr 24)
            val wc = (1 - tx) * ty * (c ushr 24); val wd = tx * ty * (d ushr 24)
            val sum = wa + wb + wc + wd
            if (sum <= 0f) continue
            val keep = 1f - sum / 255f
            fun mix(shift: Int): Int {
                val paper = (wa * (a shr shift and 255) + wb * (b shr shift and 255) + wc * (c shr shift and 255) + wd * (d shr shift and 255)) / sum
                return (keep * (row[x] shr shift and 255) + (1 - keep) * paper + 0.5f).toInt().coerceIn(0, 255)
            }
            row[x] = (255 shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
        }
        if (read) out.setPixels(row, from, out.width, from, y, to - from, 1)
    }

    private fun reach(w: Int, h: Int) = max(4f, REACH * min(w, h))

    private fun luma(c: Int) = (Color.red(c) * 77 + Color.green(c) * 150 + Color.blue(c) * 29) shr 8

    /** The paper's colour for every dot that is not the page, opaque; 0 elsewhere. Null when there is nothing to clear. */
    fun find(page: Dots): IntArray? {
        val w = page.width; val h = page.height; val px = page.argb
        if (min(w, h) < 120) return null
        val reach = reach(w, h).toInt()
        val inset = reach + reach / 4
        val tiles = Array(TILES * TILES) { paperOf(page, inset, it % TILES, it / TILES) }
        if (tiles.all { it == null }) return null
        fun paper(x: Int, y: Int): Paper? {
            val tx = ((x - inset) * TILES / (w - 2 * inset)).coerceIn(0, TILES - 1)
            val ty = ((y - inset) * TILES / (h - 2 * inset)).coerceIn(0, TILES - 1)
            return tiles[ty * TILES + tx]
        }
        fun depth(x: Int, y: Int) = min(min(x, w - 1 - x), min(y, h - 1 - y))
        val other = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            if (depth(x, y) > 2 * reach) continue
            val p = paper(x, y) ?: continue
            val c = px[y * w + x]
            other[y * w + x] = luma(c) < 0.62f * p.luma ||
                max(abs(Color.red(c) - Color.green(c) - p.redGreen), abs(Color.blue(c) - Color.green(c) - p.blueGreen)) > 45
        }
        // Pen strokes and letters that reach the edge are thinner than this; the strip has the whole outside behind it.
        val thick = opened(other, w, h, max(2, max(w, h) / 250))
        val strips = BooleanArray(w * h)
        var any = false
        val corners = ArrayList<List<Int>>()
        // 0 top, 1 right, 2 bottom, 3 left: each side is judged by itself.
        fun side(x: Int, y: Int): Int { val d = depth(x, y); return if (y == d) 0 else if (h - 1 - y == d) 2 else if (w - 1 - x == d) 1 else 3 }
        val seen = BooleanArray(w * h)
        val stack = IntArray(w * h)
        for (start in 0 until w * h) {
            if (seen[start] || !thick[start] || depth(start % w, start / w) != 0) continue
            val edge = side(start % w, start / w)
            val upright = edge % 2 == 1
            val length = if (upright) h else w
            val deepest = IntArray(length) { -1 }
            val part = ArrayList<Int>()
            var top = 0; stack[top++] = start; seen[start] = true
            var beyond = 0
            while (top > 0) {
                val at = stack[--top]; val x = at % w; val y = at / w
                part += at
                val d = depth(x, y)
                if (d > reach) beyond++
                val along = if (upright) y else x
                if (d > deepest[along]) deepest[along] = d
                for (n in 0 until 4) {
                    val nx = x + (if (n == 0) 1 else if (n == 1) -1 else 0); val ny = y + (if (n == 2) 1 else if (n == 3) -1 else 0)
                    if (nx !in 0 until w || ny !in 0 until h) continue
                    val next = ny * w + nx
                    if (!seen[next] && thick[next] && side(nx, ny) == edge) { seen[next] = true; stack[top++] = next }
                }
            }
            val columns = deepest.indices.filter { deepest[it] >= 0 }
            if (beyond > max(4, part.size * 3 / 100) || printed(columns.map { deepest[it] + 1 }, length)) continue
            // A bit in a corner has no side to be judged by; it goes when the strip beside it does.
            if (columns.last() < 3 * reach || columns.first() >= length - 3 * reach) corners += part
            if (columns.size < length * 0.03f) continue
            // Just inside the strip the clean paper begins; a shadow that fades into the page does not end like that.
            val sharp = columns.count { along ->
                val d = deepest[along] + 5
                val x = when (edge) { 1 -> w - 1 - d; 3 -> d; else -> along }
                val y = when (edge) { 0 -> d; 2 -> h - 1 - d; else -> along }
                val p = paper(x, y)
                p != null && luma(px[y.coerceIn(0, h - 1) * w + x.coerceIn(0, w - 1)]) >= 0.82f * p.luma
            }
            if (sharp < columns.size * 0.6f) continue
            part.forEach { strips[it] = true }
            any = true
        }
        if (!any) return null
        val near = widened(strips, w, h, 2)
        for (part in corners) if (part.any { near[it] }) part.forEach { strips[it] = true }
        // Its ends run out to less than a dot: along the very edge a faint trace of it is enough.
        var top = 0
        for (i in strips.indices) if (strips[i] && depth(i % w, i / w) <= 1) stack[top++] = i
        while (top > 0) {
            val at = stack[--top]
            for (ny in at / w - 1..at / w + 1) for (nx in at % w - 1..at % w + 1) {
                if (nx !in 0 until w || ny !in 0 until h || strips[ny * w + nx] || depth(nx, ny) > 1) continue
                val p = paper(nx, ny) ?: continue
                val c = px[ny * w + nx]
                if (luma(c) < 0.9f * p.luma || abs(Color.red(c) - Color.green(c) - p.redGreen) > 10 || abs(Color.blue(c) - Color.green(c) - p.blueGreen) > 10) {
                    strips[ny * w + nx] = true; stack[top++] = ny * w + nx
                }
            }
        }
        // A little wider, for the soft line between the strip and the paper.
        val wide = widened(strips, w, h, 3)
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) if (wide[y * w + x]) paper(x, y)?.let { out[y * w + x] = beside(page, wide, x, y, it) }
        return out
    }

    /** A bar of the same thickness along the whole side is printed on the page. */
    private fun printed(depths: List<Int>, length: Int): Boolean {
        val usual = depths.sorted()[depths.size / 2]
        return usual > 4 && depths.count { abs(it - usual) <= max(1f, usual * 0.12f) } >= length * 0.88f
    }

    /** The colour of the nearest clean paper further in from ([x], [y]), or the usual one there. */
    private fun beside(page: Dots, strips: BooleanArray, x: Int, y: Int, paper: Paper): Int {
        val w = page.width; val h = page.height
        val stepX = if (x < w / 2) 1 else -1; val stepY = if (y < h / 2) 1 else -1
        val inX = min(x, w - 1 - x) <= min(y, h - 1 - y)
        var red = 0; var green = 0; var blue = 0; var n = 0
        for (step in 1..(REACH * 2 * min(w, h)).toInt()) {
            val px = if (inX) x + stepX * step else x; val py = if (inX) y else y + stepY * step
            for (across in -4..4 step 2) {
                val at = (if (inX) py + across else py).coerceIn(0, h - 1) * w + (if (inX) px else px + across).coerceIn(0, w - 1)
                val c = page.argb[at]
                if (strips[at] || luma(c) < 0.85f * paper.luma) continue
                red += Color.red(c); green += Color.green(c); blue += Color.blue(c); n++
            }
            if (n >= 12) break
        }
        return if (n < 5) paper.argb or (255 shl 24) else Color.rgb(red / n, green / n, blue / n)
    }

    /** The paper in one tile of the page; null where most of the tile is not plain light paper. */
    private fun paperOf(page: Dots, inset: Int, tx: Int, ty: Int): Paper? {
        val across = page.width - 2 * inset; val down = page.height - 2 * inset
        val lefts = inset + across * tx / TILES until inset + across * (tx + 1) / TILES
        val tops = inset + down * ty / TILES until inset + down * (ty + 1) / TILES
        val counts = IntArray(256)
        var all = 0
        for (y in tops) for (x in lefts) { counts[luma(page.argb[y * page.width + x])]++; all++ }
        if (all == 0) return null
        var left = all / 5
        var light = 255
        while (light > 0 && left >= counts[light]) left -= counts[light--]
        if (light < 80) return null
        var red = 0L; var green = 0L; var blue = 0L; var n = 0
        for (y in tops) for (x in lefts) {
            val c = page.argb[y * page.width + x]
            if (abs(luma(c) - light) <= light * 0.08f) { red += Color.red(c); green += Color.green(c); blue += Color.blue(c); n++ }
        }
        val paper = Paper(light, Color.rgb((red / n).toInt(), (green / n).toInt(), (blue / n).toInt()))
        var plain = 0
        for (y in tops) for (x in lefts) {
            val c = page.argb[y * page.width + x]
            if (luma(c) >= 0.8f * light && abs(Color.red(c) - Color.green(c) - paper.redGreen) < 30 && abs(Color.blue(c) - Color.green(c) - paper.blueGreen) < 30) plain++
        }
        return paper.takeIf { plain >= all * 0.55f }
    }

    /** [mask] without the parts thinner than a square of [r] dots each way; outside the picture counts as part of it. */
    private fun opened(mask: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        val pad = r + 1
        val pw = w + 2 * pad; val ph = h + 2 * pad
        val gaps = BooleanArray(pw * ph)
        for (y in 0 until h) for (x in 0 until w) gaps[(y + pad) * pw + x + pad] = !mask[y * w + x]
        val worn = widened(gaps, pw, ph, r)
        for (i in worn.indices) worn[i] = !worn[i]
        val back = widened(worn, pw, ph, r)
        return BooleanArray(w * h) { mask[it] && back[(it / w + pad) * pw + it % w + pad] }
    }

    /** [mask] grown by [r] dots each way. */
    private fun widened(mask: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        val rows = BooleanArray(w * h)
        for (y in 0 until h) {
            var last = -r - 1
            for (x in 0 until w) { if (mask[y * w + x]) last = x; rows[y * w + x] = x - last <= r }
            last = w + r
            for (x in w - 1 downTo 0) { if (mask[y * w + x]) last = x; if (last - x <= r) rows[y * w + x] = true }
        }
        val out = BooleanArray(w * h)
        for (x in 0 until w) {
            var last = -r - 1
            for (y in 0 until h) { if (rows[y * w + x]) last = y; out[y * w + x] = y - last <= r }
            last = h + r
            for (y in h - 1 downTo 0) { if (rows[y * w + x]) last = y; if (last - y <= r) out[y * w + x] = true }
        }
        return out
    }
}
