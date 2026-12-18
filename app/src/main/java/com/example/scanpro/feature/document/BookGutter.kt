package com.example.scanpro.feature.document

import kotlin.math.abs

/**
 * S14: where the fold of a two-page spread is, as a fraction of the width (0.1 to 0.9), found without OpenCV so it runs
 * in JVM tests. The ink of each column (pixels clearly darker than the page) is smoothed, and the widest empty band
 * near the middle is the gap between the two text blocks; the line goes to its centre. Null when the picture shows no
 * such gap (a blank or evenly filled page): the caller keeps the middle.
 *
 * [luma] holds [width] x [height] brightness values, 0 to 255, row by row.
 */
object BookGutter {
    private const val SEARCH_FROM = 0.3f
    private const val SEARCH_TO = 0.7f

    fun find(luma: IntArray, width: Int, height: Int): Float? {
        if (width < 20 || height < 8 || luma.size < width * height) return null
        var sum = 0L
        for (i in 0 until width * height) sum += luma[i]
        val mean = sum.toFloat() / (width * height)
        val limit = mean * 0.7f
        val ink = FloatArray(width)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) if (luma[row + x] < limit) ink[x] += 1f
        }
        for (x in 0 until width) ink[x] /= height
        // Smoothed over about 1.5 % of the width, so one stray speck does not break a gap.
        val radius = (width * 0.0075f).toInt().coerceAtLeast(1)
        val smooth = FloatArray(width) { x ->
            var total = 0f
            var count = 0
            for (k in (x - radius).coerceAtLeast(0)..(x + radius).coerceAtMost(width - 1)) { total += ink[k]; count++ }
            total / count
        }
        val from = (width * SEARCH_FROM).toInt()
        val to = (width * SEARCH_TO).toInt()
        val inside = smooth.slice(from until to)
        val lowest = inside.min()
        // A flat profile has no gap to find.
        if (inside.max() - lowest < 0.02f) return null
        val empty = BooleanArray(to - from) { inside[it] <= lowest + 0.015f }
        var bestStart = -1
        var bestLength = 0
        var bestCentreDistance = Float.MAX_VALUE
        var x = 0
        while (x < empty.size) {
            if (!empty[x]) { x++; continue }
            val start = x
            while (x < empty.size && empty[x]) x++
            val length = x - start
            val centre = (from + (start + x) / 2f) / width
            val distance = abs(centre - 0.5f)
            if (length > bestLength || (length == bestLength && distance < bestCentreDistance)) {
                bestStart = start; bestLength = length; bestCentreDistance = distance
            }
        }
        if (bestStart < 0) return null
        return ((from + bestStart + bestLength / 2f) / width).coerceIn(0.1f, 0.9f)
    }
}
