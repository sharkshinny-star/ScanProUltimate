package com.example.scanpro.imaging

import com.example.scanpro.imaging.BlankAreaFinder.Area
import kotlin.math.max
import kotlin.math.min

/**
 * Where a signature or date stamp should and should not go on a page (E23): how much of a stamp covers the page's
 * words or ink, the nearest place where it covers nothing, and "Suggest places" from signature lines and labels such
 * as "Signature", "Sign here" and "Date". Everything is in shares of the page as it is shown (0..1, y down). Pure
 * arithmetic, so it is tested on made-up pages without a screen.
 */
internal object SignSpots {
    /** A stamp covering more than this share of its own box with words or ink counts as being over the content. */
    const val COVER_LIMIT = 0.04f

    enum class Kind { SIGNATURE, DATE }

    /**
     * A suggested place: the stamp's middle across at [centreX], its bottom on [baseY] (the line to sign on), and at
     * most [maxWidth] wide (a share of the page's width). [label] is the words that suggested it, or null for a line.
     */
    data class Spot(val kind: Kind, val centreX: Float, val baseY: Float, val maxWidth: Float, val label: String?)

    /** A word or line of text on the page, with its box. */
    data class Word(val text: String, val area: Area)

    private val signLabel = Regex(
        "(sign here|signature|signed|sign\\s*:|authori[sz]ed signatory|हस्ताक्षर|दस्तख़त|கையொப்பம்|సంతకం|ಸಹಿ|ഒപ്പ്)",
        RegexOption.IGNORE_CASE
    )
    private val dateLabel = Regex("(\\bdate\\b|दिनांक|तारीख|தேதி|తేదీ|ದಿನಾಂಕ|തീയതി)", RegexOption.IGNORE_CASE)

    /** The share (0..1) of [stamp] covered by [words] and by inked grid cells ([ink], [BlankAreaFinder.inkCells] grid). */
    fun coverage(stamp: Area, words: List<Area>, ink: BooleanArray?, cols: Int = BlankAreaFinder.GRID, rows: Int = BlankAreaFinder.GRID): Float {
        val size = stamp.width * stamp.height
        if (size <= 0f) return 0f
        var covered = 0f
        for (w in words) covered += intersection(stamp, w)
        if (ink != null && ink.size >= cols * rows) {
            val c0 = (stamp.left * cols).toInt().coerceIn(0, cols - 1)
            val c1 = (stamp.right * cols).toInt().coerceIn(0, cols - 1)
            val r0 = (stamp.top * rows).toInt().coerceIn(0, rows - 1)
            val r1 = (stamp.bottom * rows).toInt().coerceIn(0, rows - 1)
            for (r in r0..r1) for (c in c0..c1) {
                if (!ink[r * cols + c]) continue
                covered += intersection(stamp, Area(c.toFloat() / cols, r.toFloat() / rows, (c + 1f) / cols, (r + 1f) / rows))
            }
        }
        return (covered / size).coerceIn(0f, 1f)
    }

    fun overlaps(stamp: Area, words: List<Area>, ink: BooleanArray?): Boolean = coverage(stamp, words, ink) > COVER_LIMIT

    /**
     * The stamp moved the shortest way (on a page [pageAspect] = height / width) to where it covers nothing, or null
     * when it already covers nothing. Falls back to the largest blank area ([BlankAreaFinder]) and then to where it was.
     */
    fun nudge(stamp: Area, words: List<Area>, ink: BooleanArray?, pageAspect: Float, steps: Int = BlankAreaFinder.GRID): Area? {
        if (!overlaps(stamp, words, ink)) return null
        val w = stamp.width
        val h = stamp.height
        val cx = (stamp.left + stamp.right) / 2f
        val cy = (stamp.top + stamp.bottom) / 2f
        var best: Area? = null
        var bestDistance = Float.MAX_VALUE
        for (i in -steps..steps) for (j in -steps..steps) {
            val x = cx + i.toFloat() / steps
            val y = cy + j.toFloat() / steps
            if (x - w / 2f < 0f || x + w / 2f > 1f || y - h / 2f < 0f || y + h / 2f > 1f) continue
            val dx = x - cx
            val dy = (y - cy) * pageAspect
            val distance = dx * dx + dy * dy
            if (distance >= bestDistance) continue
            val moved = Area(x - w / 2f, y - h / 2f, x + w / 2f, y + h / 2f)
            if (!overlaps(moved, words, ink)) { best = moved; bestDistance = distance }
        }
        if (best != null) return best
        val free = BlankAreaFinder.find(words, ink, w, h, padCells = 0) ?: return stamp
        val fx = (free.left + free.right) / 2f
        val fy = (free.top + free.bottom) / 2f
        return Area(fx - w / 2f, fy - h / 2f, fx + w / 2f, fy + h / 2f)
    }

    /** Where a new stamp goes when nothing on the page says so: low and to the right, where documents are signed. */
    const val USUAL_X = 0.72f
    const val USUAL_Y = 0.8f

    /**
     * The place a new stamp of [width] by [height] (shares of the page) takes by itself, before anyone has tapped: on the
     * first of [spots] of its [kind] that the page's own words ask for and no stamp in [taken] covers, otherwise the blank
     * place nearest the usual one ([USUAL_X], [USUAL_Y]) clear of the words, the ink and the other stamps.
     */
    fun firstPlace(
        kind: Kind, width: Float, height: Float, spots: List<Spot>, words: List<Area>, ink: BooleanArray?, taken: List<Area>, pageAspect: Float
    ): Area {
        for (spot in spots) {
            if (spot.kind != kind || spot.label == null) continue
            val scale = min(1f, spot.maxWidth * 0.95f / width)
            val w = width * scale
            val h = height * scale
            val bottom = max(spot.baseY - 0.004f, h)
            val area = Area(spot.centreX - w / 2f, bottom - h, spot.centreX + w / 2f, bottom)
            if (taken.none { intersection(it, area) > 0f }) return area
        }
        val x = USUAL_X.coerceIn(min(width / 2f, 0.5f), max(1f - width / 2f, 0.5f))
        val y = USUAL_Y.coerceIn(min(height / 2f, 0.5f), max(1f - height / 2f, 0.5f))
        val usual = Area(x - width / 2f, y - height / 2f, x + width / 2f, y + height / 2f)
        return nudge(usual, words + taken, ink, pageAspect) ?: usual
    }

    /**
     * Places to suggest on a page: next to (or on the line beside) each label that asks for a signature or a date, then
     * long lines with no label in the lower half of the page (where documents are signed). At most [limit], top first.
     */
    fun suggest(words: List<Word>, lines: List<Area>, limit: Int = 4): List<Spot> {
        val spots = ArrayList<Spot>()
        val usedLines = HashSet<Area>()
        for (word in words.sortedWith(compareBy({ it.area.top }, { it.area.left }))) {
            val kind = when {
                signLabel.containsMatchIn(word.text) -> Kind.SIGNATURE
                dateLabel.containsMatchIn(word.text) -> Kind.DATE
                else -> continue
            }
            val label = word.area
            val lineHeight = max(label.height, 0.01f)
            // A line beside the label (same row, to its right) or just under it.
            val line = lines.filter { it !in usedLines }
                .filter { l -> l.right > label.right - 0.01f && l.bottom >= label.top - lineHeight && l.bottom <= label.bottom + 2.5f * lineHeight }
                .minByOrNull { l -> max(0f, l.left - label.right) + kotlin.math.abs(l.bottom - label.bottom) }
            val spot = if (line != null) {
                usedLines += line
                val left = max(line.left, label.right)
                Spot(kind, (left + line.right) / 2f, line.bottom, line.right - left, word.text.trim())
            } else {
                val room = 0.98f - label.right - 0.02f
                if (room < 0.08f) continue
                val width = min(room, if (kind == Kind.DATE) 0.25f else 0.35f)
                Spot(kind, label.right + 0.02f + width / 2f, label.bottom, width, word.text.trim())
            }
            if (spots.none { near(it, spot) }) spots += spot
        }
        for (line in lines.sortedByDescending { it.bottom }) {
            if (line in usedLines || line.bottom < 0.5f || line.width < 0.2f) continue
            val spot = Spot(Kind.SIGNATURE, (line.left + line.right) / 2f, line.bottom, line.width, null)
            if (spots.none { near(it, spot) }) spots += spot
        }
        return spots.take(limit)
    }

    private fun near(a: Spot, b: Spot) = kotlin.math.abs(a.centreX - b.centreX) < 0.05f && kotlin.math.abs(a.baseY - b.baseY) < 0.03f

    private fun intersection(a: Area, b: Area): Float {
        val w = min(a.right, b.right) - max(a.left, b.left)
        val h = min(a.bottom, b.bottom) - max(a.top, b.top)
        return if (w > 0f && h > 0f) w * h else 0f
    }
}
