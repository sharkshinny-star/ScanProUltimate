package com.example.scanpro.imaging.doc

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import kotlin.math.roundToInt

/**
 * A small TrueType font made from letters' outlines, for the screen only (F949): the letters of a PDF's embedded font that
 * Android cannot load as it is, because it has no table of letters, or is Type 1 or bare CFF. The outlines and widths are
 * the PDF font's own, so what is typed looks as the save will write it.
 */
internal object OutlineFont {
    /** One letter: its [contours] (x0, y0, x1, y1…, y upwards) and [advance], all as parts of the letter's size. */
    class Glyph(val contours: List<FloatArray>, val advance: Float)

    private const val EM = 2048

    /**
     * The font file, or null when there is nothing to draw. [ascent] and [descent] (below 0) are parts of the letter's size.
     * [joined]: shapes drawn in place of the letters they are for ("ti"), as the PDF draws them (F881).
     */
    fun build(letters: Map<Int, Glyph>, bold: Boolean, italic: Boolean, ascent: Float, descent: Float, joined: Map<String, Glyph> = emptyMap()): ByteArray? {
        val own = letters.filterKeys { it in 0x20..0xFFFE || it >= 0x10000 }.toSortedMap()
        // A letter the PDF has only inside a joined shape still needs a place, or the phone would not look for the shape.
        for ((group, shape) in joined) for (c in group) own.getOrPut(c.code) { Glyph(emptyList(), shape.advance / group.length) }
        if (own.isEmpty() || own.size > 20_000) return null
        val glyphs = listOf(Glyph(emptyList(), 0.5f)) + own.values + joined.values
        val outlines = glyphs.map(::outline)
        val glyf = Bytes()
        val loca = Bytes()
        for (o in outlines) { loca.int(glyf.size); glyf.raw(o.bytes); while (glyf.size % 4 != 0) glyf.byte(0) }
        loca.int(glyf.size)
        val boxes = outlines.filter { it.points > 0 }
        val xMin = boxes.minOfOrNull { it.xMin } ?: 0; val yMin = boxes.minOfOrNull { it.yMin } ?: 0
        val xMax = boxes.maxOfOrNull { it.xMax } ?: 0; val yMax = boxes.maxOfOrNull { it.yMax } ?: 0
        val advances = glyphs.map { (it.advance * EM).roundToInt().coerceIn(0, 0xFFFF) }
        val up = (ascent * EM).roundToInt().coerceIn(EM / 2, EM * 2)
        val down = (descent * EM).roundToInt().coerceIn(-EM, 0)
        val head = Bytes().apply {
            int(0x00010000); int(0x00010000); int(0); int(0x5F0F3CF5); short(0x000B); short(EM); long(0); long(0)
            short(xMin); short(yMin); short(xMax); short(yMax); short((if (bold) 1 else 0) or (if (italic) 2 else 0)); short(8); short(2); short(1); short(0)
        }
        val hhea = Bytes().apply {
            int(0x00010000); short(up); short(down); short(0); short(advances.max()); short(xMin); short(0); short(xMax); short(1); short(0); short(0)
            repeat(4) { short(0) }; short(0); short(glyphs.size)
        }
        val maxp = Bytes().apply {
            int(0x00010000); short(glyphs.size); short(outlines.maxOf { it.points }); short(outlines.maxOf { it.contours })
            short(0); short(0); short(2); repeat(8) { short(0) }
        }
        val hmtx = Bytes().apply { glyphs.indices.forEach { short(advances[it]); short(outlines[it].xMin) } }
        val os2 = Bytes().apply {
            short(3); short(advances.average().roundToInt()); short(if (bold) 700 else 400); short(5); short(0)
            repeat(10) { short(0) }; short(0); repeat(10) { byte(0) }; repeat(4) { int(0) }; raw("SCAN".toByteArray())
            short((if (bold) 0x20 else 0) or (if (italic) 1 else 0) or (if (!bold && !italic) 0x40 else 0)); short(own.firstKey().coerceAtMost(0xFFFF)); short(own.lastKey().coerceAtMost(0xFFFF))
            short(up); short(down); short(0); short(up); short(-down); int(1); int(0); short(EM / 2); short((EM * 0.7f).toInt()); short(0); short(0x20); short(0)
        }
        val post = Bytes().apply { int(0x00030000); int(0); short(-EM / 10); short(EM / 20); repeat(5) { int(0) } }
        val tables = sortedMapOf(
            "OS/2" to os2, "cmap" to cmap(own.keys.toList()), "glyf" to glyf, "head" to head, "hhea" to hhea, "hmtx" to hmtx,
            "loca" to loca, "maxp" to maxp, "name" to name(), "post" to post
        )
        if (joined.isNotEmpty()) tables["GSUB"] = joins(joined.keys.toList(), own.keys.withIndex().associate { (i, letter) -> letter to i + 1 }, own.size + 1)
        val out = Bytes()
        val power = Integer.highestOneBit(tables.size)
        out.int(0x00010000); out.short(tables.size); out.short(power * 16); out.short(Integer.numberOfTrailingZeros(power)); out.short(tables.size * 16 - power * 16)
        var at = 12 + 16 * tables.size
        for ((tag, table) in tables) { val b = table.done(); out.raw(tag.toByteArray()); out.int(checksum(b)); out.int(at); out.int(b.size); at += (b.size + 3) / 4 * 4 }
        for (table in tables.values) { out.raw(table.done()); while (out.size % 4 != 0) out.byte(0) }
        return out.done()
    }

    private class Outline(val bytes: ByteArray, val points: Int, val contours: Int, val xMin: Int, val yMin: Int, val xMax: Int, val yMax: Int)

    private fun outline(glyph: Glyph): Outline {
        val shapes = glyph.contours.mapNotNull { c ->
            val points = ArrayList<Pair<Int, Int>>(c.size / 2)
            for (i in 0 until c.size / 2) {
                val p = (c[i * 2] * EM).roundToInt().coerceIn(-16000, 16000) to (c[i * 2 + 1] * EM).roundToInt().coerceIn(-16000, 16000)
                if (points.lastOrNull() != p) points += p
            }
            while (points.size > 1 && points.first() == points.last()) points.removeAt(points.lastIndex)
            points.takeIf { it.size >= 3 }
        }
        val all = shapes.flatten()
        if (all.isEmpty() || all.size > 0x7FFF) return Outline(ByteArray(0), 0, 0, 0, 0, 0, 0)
        val xMin = all.minOf { it.first }; val yMin = all.minOf { it.second }; val xMax = all.maxOf { it.first }; val yMax = all.maxOf { it.second }
        val b = Bytes()
        b.short(shapes.size); b.short(xMin); b.short(yMin); b.short(xMax); b.short(yMax)
        var end = -1
        for (s in shapes) { end += s.size; b.short(end) }
        b.short(0)
        repeat(all.size) { b.byte(1) }
        var last = 0
        for ((x, _) in all) { b.short(x - last); last = x }
        last = 0
        for ((_, y) in all) { b.short(y - last); last = y }
        return Outline(b.done(), all.size, shapes.size, xMin, yMin, xMax, yMax)
    }

    /**
     * The table of letters: format 4, one segment for each stretch of neighbouring letters; glyph 1 is the first letter. It ends with the
     * first 65,535 letters of Unicode: with others (mathematical letters, shapes without a name, F982) format 12 holds all of them as well.
     */
    private fun cmap(letters: List<Int>): Bytes {
        val stretches = ArrayList<IntArray>()
        letters.forEachIndexed { i, l ->
            val last = stretches.lastOrNull()
            if (last != null && last[1] == l - 1) last[1] = l else stretches += intArrayOf(l, l, i + 1)
        }
        val segments = stretches.filter { it[1] < 0xFFFF } + intArrayOf(0xFFFF, 0xFFFF, 0)
        val n = segments.size
        val power = Integer.highestOneBit(n)
        val table = Bytes().apply {
            short(4); short(16 + 8 * n); short(0); short(n * 2); short(power * 2); short(Integer.numberOfTrailingZeros(power)); short(n * 2 - power * 2)
            segments.forEach { short(it[1]) }; short(0); segments.forEach { short(it[0]) }
            segments.forEach { short(if (it[2] == 0) 1 else it[2] - it[0]) }; segments.forEach { _ -> short(0) }
        }
        if (segments.size > stretches.size) return Bytes().apply { short(0); short(2); short(0); short(3); int(20); short(3); short(1); int(20); raw(table.done()) }
        val all = Bytes().apply { short(12); short(0); int(16 + 12 * stretches.size); int(0); int(stretches.size); stretches.forEach { int(it[0]); int(it[1]); int(it[2]) } }
        return Bytes().apply { short(0); short(3); short(0); short(3); int(28); short(3); short(1); int(28); short(3); short(10); int(28 + table.size); raw(table.done()); raw(all.done()) }
    }

    /** The table of joined shapes: which glyphs in a row ([place] of each letter) are drawn as the glyphs from [first] on, one for each of [groups]. */
    private fun joins(groups: List<String>, place: Map<Int, Int>, first: Int): Bytes {
        // By the first letter, in the order of its glyph; of one letter's groups the longest is tried first.
        val sets = groups.withIndex().groupBy({ place.getValue(it.value[0].code) }, { it.value to first + it.index }).toSortedMap()
        val coverage = Bytes().apply { short(1); short(sets.size); sets.keys.forEach { short(it) } }.done()
        val bodies = sets.values.map { of ->
            val shapes = of.sortedByDescending { it.first.length }.map { (group, glyph) -> Bytes().apply { short(glyph); short(group.length); group.drop(1).forEach { short(place.getValue(it.code)) } }.done() }
            Bytes().apply {
                short(shapes.size)
                var at = 2 + 2 * shapes.size
                shapes.forEach { short(at); at += it.size }
                shapes.forEach { raw(it) }
            }.done()
        }
        val lookup = Bytes().apply {
            short(1); short(6 + 2 * sets.size); short(sets.size)
            var at = 6 + 2 * sets.size + coverage.size
            bodies.forEach { short(at); at += it.size }
            raw(coverage); bodies.forEach { raw(it) }
        }.done()
        return Bytes().apply {
            int(0x00010000); short(10); short(36); short(50)
            // Two scripts, any and Latin, with the same one feature; "liga" is on unless a text turns it off.
            short(2); raw("DFLT".toByteArray()); short(14); raw("latn".toByteArray()); short(14)
            short(4); short(0); short(0); short(0xFFFF); short(1); short(0)
            short(1); raw("liga".toByteArray()); short(8); short(0); short(1); short(0)
            short(1); short(4); short(4); short(0); short(1); short(8); raw(lookup)
        }
    }

    private fun name(): Bytes {
        val texts = listOf(1 to "Page letters", 2 to "Regular", 4 to "Page letters", 6 to "PageLetters")
        val store = Bytes()
        val b = Bytes()
        b.short(0); b.short(texts.size); b.short(6 + 12 * texts.size)
        for ((id, text) in texts) {
            val bytes = text.toByteArray(Charsets.UTF_16BE)
            b.short(3); b.short(1); b.short(0x409); b.short(id); b.short(bytes.size); b.short(store.size)
            store.raw(bytes)
        }
        b.raw(store.done())
        return b
    }

    private fun checksum(b: ByteArray): Int {
        var sum = 0
        for (i in b.indices) sum += (b[i].toInt() and 0xFF) shl (24 - 8 * (i % 4))
        return sum
    }

    private class Bytes {
        private val buffer = ByteArrayOutputStream()
        private val out = DataOutputStream(buffer)
        val size: Int get() = buffer.size()
        fun byte(v: Int) = out.writeByte(v)
        fun short(v: Int) = out.writeShort(v)
        fun int(v: Int) = out.writeInt(v)
        fun long(v: Long) = out.writeLong(v)
        fun raw(b: ByteArray) = out.write(b)
        fun done(): ByteArray = buffer.toByteArray()
    }
}
