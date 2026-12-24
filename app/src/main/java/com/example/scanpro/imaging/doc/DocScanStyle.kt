package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.doc.DocScanPatch.Box
import com.example.scanpro.imaging.doc.DocScanPatch.Raster
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The look of the print on a scanned line, read from its pixels, so words retyped on a scan ([DocScanPatch]) are set
 * in the closest of the fonts the app carries: sans or serif, regular or bold, upright or italic.
 *
 * How it decides ([measure], then [judge]):
 * - **x-height**: the band of rows most letters fill (for a line in capitals, the capital height × [CAPS_TO_X]);
 * - **weight**: the width of the upright stems (i, l, n, h…) halfway up that band, against the x-height. Regular print
 *   measures 0.13 to 0.22, bold 0.25 to 0.36 across the fonts tried, so [BOLD] sits between; a serif face is heavier at
 *   the same weight, so the cut moves with the family;
 * - **serifs**: a serif is a foot across the bottom of a stem. A stem that reaches the baseline and is wider on *both*
 *   sides there has one (a stem joined to a bowl, as in u, d and b, is wider on one side only). Print with feet on
 *   [SERIF_SHARE] of such stems is serif (the sans faces tried never passed 0.16; the serif ones are mostly over
 *   0.5); with almost none, and strokes of about one thickness, it is sans;
 * - **italic**: the shear that best lines the strokes up in columns; over [ITALIC] (about 6°) it is italic. An italic
 *   has no feet to count, so a serif italic is known only by its thin cross strokes (bold ones, in practice).
 *
 * It answers only when sure. Blurred print (the edges of a stem taking too much of its width, [MAX_EDGE]: a blur wider
 * than about a third of the stem cannot be taken back out of the measure), print too small ([MIN_BAND] rows,
 * [MIN_SERIF_BAND] for serifs), a line that is mostly digits or mixed capitals, and letters that are not Latin all give
 * no answer, and the caller keeps what it did before. Plain Kotlin on samples, so it is tested on the JVM.
 */
internal object DocScanStyle {
    /** A line's letters: mostly small ones (the band is the x-height) or all capitals (it is the capital height). */
    enum class Letters { LOWER, CAPS }

    /** What the line's family is, when the pixels say. */
    enum class Face { SANS, SERIF }

    /** The answer: each part null when the pixels do not say. */
    data class Look(val face: Face?, val bold: Boolean?, val italic: Boolean?)

    /**
     * A line as measured, in pixels: [band] rows of letters standing for an [xHeight]; upright stems [stem] wide
     * ([raw] before the correction for blur), [sharp] when their edges are crisp enough to trust; [slant] the shear of
     * the strokes (x per y); [feet] of the [footed] stems that end on the baseline have a serif; [thin] the usual
     * thickness of the strokes that run across.
     */
    data class Measure(
        val band: Float, val xHeight: Float, val stem: Float, val raw: Float, val sharp: Boolean, val slant: Float,
        val feet: Int, val footed: Int, val thin: Float, val stems: Int
    ) {
        val ratio: Float get() = stem / xHeight
    }

    /** x-height over capital height: 0.68 (Times) to 0.74 (Roboto). */
    const val CAPS_TO_X = 0.72f
    /** Stem over x-height from which print is bold, when the family is not known, is sans, is serif. */
    const val BOLD = 0.242f
    const val BOLD_SANS = 0.228f
    const val BOLD_SERIF = 0.27f
    /** Stems with a foot, of those that end on the baseline: serif from this share (from [SLANTED_SERIF_SHARE] when the print leans), sans up to [SANS_SHARE]. */
    const val SERIF_SHARE = 0.3f
    const val SLANTED_SERIF_SHARE = 0.6f
    const val SANS_SHARE = 0.2f
    /** Thin cross strokes over stems: a sans face's are at least this (0.58 to 1.0 measured; a serif's 0.3 to 0.6). */
    private const val SANS_CONTRAST = 0.65f
    const val ITALIC = 0.1f
    const val UPRIGHT = 0.05f
    const val MIN_BAND = 9f
    const val MIN_SERIF_BAND = 13f
    /** An italic's thin strokes over its stems at or under this: a serif italic (it has no feet to count). */
    private const val ITALIC_SERIF_CONTRAST = 0.55f
    /** A stem's edges (25 % to 75 % of its darkness) over its width at half darkness: above this it is too blurred. */
    const val MAX_EDGE = 0.335f
    /** Edge share to the factor that takes the blur out of the width (a bar blurred by a Gaussian). */
    private val CORRECTION = arrayOf(0.224f to 1f, 0.264f to 0.994f, 0.312f to 0.972f, 0.335f to 0.946f, 0.354f to 0.9f)
    private const val FOOT_LEVEL = 0.3f
    private const val MIN_STEMS = 4
    private const val MIN_FOOTED = 5

    /** Whether [text] (a line's old words) is small letters or capitals; null when it is neither clearly, or not Latin. */
    fun letters(text: String): Letters? {
        var lower = 0; var upper = 0; var other = 0
        for (ch in text) when {
            ch.isDigit() -> other++
            !ch.isLetter() -> Unit
            Character.UnicodeScript.of(ch.code) != Character.UnicodeScript.LATIN -> return null
            ch.isLowerCase() -> lower++
            else -> upper++
        }
        val n = lower + upper + other
        return when {
            n < 4 -> null
            lower * 10 >= n * 6 -> Letters.LOWER
            lower == 0 && upper * 10 >= n * 6 -> Letters.CAPS
            else -> null
        }
    }

    /** The look of the lines measured ([measures]: one per line of the words being replaced); null without any. */
    fun judge(measures: List<Measure>): Look? = pool(measures)?.let(::judge)

    fun judge(m: Measure): Look {
        // Not sharp or too small: no answer at all. (A blurred line of a page scanned askew leans as an italic does.)
        if (!m.sharp || m.band < MIN_BAND) return Look(null, null, null)
        val italic = if (m.slant >= ITALIC) true else if (m.slant <= UPRIGHT) false else null
        val share = if (m.footed >= MIN_FOOTED) m.feet.toFloat() / m.footed else null
        val contrast = if (m.raw > 0f) m.thin / m.raw else 1f
        val face = when {
            m.band < MIN_SERIF_BAND -> null
            share != null && share >= (if (italic == false) SERIF_SHARE else SLANTED_SERIF_SHARE) -> Face.SERIF
            italic == true -> if (contrast <= ITALIC_SERIF_CONTRAST) Face.SERIF else null
            italic == false && share != null && share <= SANS_SHARE && contrast >= SANS_CONTRAST -> Face.SANS
            else -> null
        }
        val cut = when (face) { Face.SANS -> BOLD_SANS; Face.SERIF -> BOLD_SERIF; null -> BOLD }
        return Look(face, m.ratio >= cut, italic)
    }

    /** Several lines as one: the middle value of each measure over the sharp lines (all of them when none is), feet added up. */
    fun pool(measures: List<Measure>): Measure? {
        if (measures.isEmpty()) return null
        if (measures.size == 1) return measures[0]
        val use = measures.filter { it.sharp }.ifEmpty { measures }
        fun mid(of: (Measure) -> Float) = use.map(of).sorted()[use.size / 2]
        val ratio = mid { it.ratio }
        val x = mid { it.xHeight }
        return Measure(
            mid { it.band }, x, ratio * x, mid { it.raw }, use[0].sharp, mid { it.slant }, use.sumOf { it.feet }, use.sumOf { it.footed },
            mid { if (it.raw > 0f) it.thin / it.raw else 1f } * mid { it.raw }, use.sumOf { it.stems }
        )
    }

    /**
     * Measures the line in [box] of [r], whose paper is [paper] and ink about [ink] (samples as [r] holds them; [ink]
     * only says which way the ink differs: its full darkness is read from the darkest of the line, where strokes
     * meet) and whose words are [letters]. Null when there is too little to measure: no contrast, no band of letters,
     * under [MIN_STEMS] upright stems.
     */
    fun measure(r: Raster, box: Box, paper: IntArray, ink: IntArray, letters: Letters): Measure? {
        val b = box.clamp(r)
        val w = b.right - b.left
        val h = b.bottom - b.top
        if (w < 24 || h < 8 || w.toLong() * h > 6_000_000L) return null
        var c = 0
        for (i in paper.indices) if (abs(paper[i] - ink[i]) > abs(paper[c] - ink[c])) c = i
        if (paper[c] == ink[c]) return null
        val sign = if (paper[c] > ink[c]) 1 else -1
        // Darkness: 0 paper, 1 full ink (the level only the darkest two hundredth of the line passes: a blurred stem's
        // own middle is lighter than the ink).
        val shades = IntArray(w * h)
        val levels = IntArray(256)
        for (y in 0 until h) for (x in 0 until w) {
            val v = ((paper[c] - r.get(b.left + x, b.top + y, c)) * sign).coerceIn(0, 255)
            shades[y * w + x] = v
            levels[v]++
        }
        val darkest = max(1, (w * h * 0.005f).roundToInt())
        var full = 255
        var seen = levels[full]
        while (full > 0 && seen < darkest) { full--; seen += levels[full] }
        if (full < (if (r.bpc == 1) 1 else 40)) return null
        var d = FloatArray(w * h) { min(1f, shades[it] / full.toFloat()) }
        val slant = slant(d, w, h)
        if (slant != 0f) d = sheared(d, w, h, slant)
        fun dark(x: Int, y: Int) = d[y * w + x]
        fun on(x: Int, y: Int) = d[y * w + x] >= 0.5f

        // The band of the letters: the rows around those with the most strokes that hold half their ink or more.
        val counts = IntArray(h) { y -> (0 until w).count { on(it, y) } }
        val runs = IntArray(h) { y -> var n = 0; var was = false; for (x in 0 until w) { val now = on(x, y); if (now && !was) n++; was = now }; n }
        val most = runs.max()
        if (most < 3) return null
        val core = (0 until h).filter { runs[it] >= 0.75f * most }
        val limit = 0.5f * core.map { counts[it] }.sorted()[core.size / 2]
        val middle = core[core.size / 2]
        var top = middle
        while (top > 0 && counts[top - 1] >= limit) top--
        var bottom = middle
        while (bottom + 1 < h && counts[bottom + 1] >= limit) bottom++
        val rows = bottom - top + 1
        if (rows < 6) return null
        // Its edges to a part of a row: where the ink count crosses the limit.
        val above = if (top > 0 && counts[top] > counts[top - 1]) (counts[top] - limit) / (counts[top] - counts[top - 1]) else 0.5f
        val below = if (bottom + 1 < h && counts[bottom] > counts[bottom + 1]) (counts[bottom] - limit) / (counts[bottom] - counts[bottom + 1]) else 0.5f
        val band = rows - 1 + above + below

        // Upright stems: columns inked through the middle of the band.
        val y0 = top + (rows * 0.3f).roundToInt()
        val y1 = top + (rows * 0.7f).roundToInt()
        val n = y1 - y0 + 1
        val need = max(n - 1, ceil(0.85f * n).toInt())
        val column = IntArray(w) { x -> (y0..y1).count { on(x, it) } }
        val widths = ArrayList<Float>()
        val edges = ArrayList<Float>()
        var feet = 0
        var footed = 0
        var x = 0
        while (x < w) {
            if (column[x] < need) { x++; continue }
            val s = x
            while (x < w && column[x] >= need) x++
            val e = x - 1
            if (e - s + 1 > 0.6f * rows) continue
            // The stem's darkness across it, averaged over the middle rows; its width at half its own darkness.
            val reach = (e - s + 1) + 4
            val a = max(0, s - reach)
            val z = min(w - 1, e + reach)
            val p = FloatArray(z - a + 1) { i -> var sum = 0f; for (y in y0..y1) sum += dark(a + i, y); sum / n }
            var peak = s - a
            for (i in s - a..e - a) if (p[i] > p[peak]) peak = i
            val l50 = cross(p, peak, -1, 0.5f * p[peak])
            val r50 = cross(p, peak, 1, 0.5f * p[peak])
            if (l50 == null || r50 == null) continue
            val width = r50 - l50
            if (width <= 0f) continue
            val ramps = ArrayList<Float>(2)
            val l25 = cross(p, peak, -1, 0.25f * p[peak]); val l75 = cross(p, peak, -1, 0.75f * p[peak])
            if (l25 != null && l75 != null) ramps += l75 - l25
            val r25 = cross(p, peak, 1, 0.25f * p[peak]); val r75 = cross(p, peak, 1, 0.75f * p[peak])
            if (r25 != null && r75 != null) ramps += r25 - r75
            if (ramps.isEmpty()) continue
            widths += width
            edges += ramps.average().toFloat() / width

            // Its foot: followed down to where it ends; on the baseline, is it wider on both sides than higher up?
            val cx = (s + e) / 2
            var end = y1
            while (end + 1 < h && on(cx, end + 1)) end++
            if (end - bottom > 0.2f * rows || bottom - end > max(1f, 0.08f * rows)) continue
            fun left(y: Int): Int { var i = cx; while (i > 0 && dark(i - 1, y) >= FOOT_LEVEL) i--; return i }
            fun right(y: Int): Int { var i = cx; while (i + 1 < w && dark(i + 1, y) >= FOOT_LEVEL) i++; return i }
            val stemLeft = (y0..y1).map { left(it) }.sorted()[n / 2]
            val stemRight = (y0..y1).map { right(it) }.sorted()[n / 2]
            val zone = max(2, (0.12f * rows).roundToInt())
            var outLeft = 0
            var outRight = 0
            for (y in end - zone + 1..min(h - 1, end + 1)) {
                if (dark(cx, y) < FOOT_LEVEL) continue
                outLeft = max(outLeft, stemLeft - left(y))
                outRight = max(outRight, right(y) - stemRight)
            }
            footed++
            val wide = max(1, (0.07f * rows).roundToInt())
            if (outLeft >= wide && outRight >= wide) feet++
        }
        if (widths.size < MIN_STEMS) return null
        val raw = widths.sorted()[widths.size / 2]
        val edge = edges.sorted()[edges.size / 2]
        val factor = correction(edge)

        // The strokes that run across (the bar of e, the tops of n and o): the usual length of the short runs down the columns.
        val thin = ArrayList<Int>()
        val from = max(0, top - rows)
        val to = min(h - 1, bottom + rows)
        for (col in 0 until w) {
            var y = from
            while (y <= to) {
                if (!on(col, y)) { y++; continue }
                val start = y
                while (y <= to && on(col, y)) y++
                if (y - start < 0.45f * rows) thin += y - start
            }
        }
        val across = if (thin.isEmpty()) raw else thin.sorted()[thin.size / 2].toFloat()
        val xHeight = if (letters == Letters.CAPS) band * CAPS_TO_X else band
        return Measure(band, xHeight, raw * (factor ?: 1f), raw, factor != null, slant, feet, footed, across, widths.size)
    }

    /** The factor for a stem whose edges take [edge] of its width; null when it is too blurred to say. */
    private fun correction(edge: Float): Float? {
        if (edge > MAX_EDGE) return null
        if (edge <= CORRECTION[0].first) return 1f
        for (i in 0 until CORRECTION.size - 1) {
            val (e0, f0) = CORRECTION[i]
            val (e1, f1) = CORRECTION[i + 1]
            if (edge <= e1) return f0 + (edge - e0) / (e1 - e0) * (f1 - f0)
        }
        return CORRECTION.last().second
    }

    /** From [from], stepping by [step], where [p] first falls under [level] (between samples); null if it rises again first. */
    private fun cross(p: FloatArray, from: Int, step: Int, level: Float): Float? {
        var i = from
        while (i + step in p.indices) {
            val a = p[i]
            val b = p[i + step]
            if (b < level) return if (a > b) i + step * (a - level) / (a - b) else i.toFloat()
            if (b > a + 0.02f && a < 0.9f * p[from]) return null
            i += step
        }
        return null
    }

    /** The shear (x per row up, −0.1 to 0.4) that gathers the ink of [d] into the fewest columns. */
    private fun slant(d: FloatArray, w: Int, h: Int): Float {
        var best = 0f
        var bestScore = -1L
        val cols = IntArray(w + 2 * h)
        for (k in -4..16) {
            val t = k * 0.025f
            cols.fill(0)
            for (y in 0 until h) {
                val shift = ((h - 1 - y) * t).roundToInt()
                val row = y * w
                for (x in 0 until w) if (d[row + x] >= 0.5f) { val i = x - shift + h; if (i in cols.indices) cols[i]++ }
            }
            var score = 0L
            for (v in cols) score += v.toLong() * v
            if (score > bestScore) { bestScore = score; best = t }
        }
        return best
    }

    /** [d] with each row moved so strokes leaning by [t] stand upright. */
    private fun sheared(d: FloatArray, w: Int, h: Int, t: Float): FloatArray {
        val out = FloatArray(w * h)
        for (y in 0 until h) {
            val shift = ((h - 1 - y) * t).roundToInt()
            for (x in 0 until w) { val from = x + shift; if (from in 0 until w) out[y * w + x] = d[y * w + from] }
        }
        return out
    }
}
