package com.example.scanpro.feature.tools.edit.doc

import com.example.scanpro.imaging.doc.DocPage
import com.example.scanpro.imaging.doc.DocRect
import kotlin.math.abs

/**
 * Where something is put in: under [y] on [page], in the column from [left] that is [width] wide (display points), and in which
 * block at which letter when the cursor was in one.
 */
internal data class InsertPlace(val page: Int, val left: Float, val y: Float, val width: Float, val block: Int? = null, val offset: Int = 0) {
    /** For the saved state: the app can be ended while the phone's pictures are open. */
    fun encode(): String = listOf(page, left, y, width, block ?: -1, offset).joinToString(":")

    companion object {
        fun decode(text: String?): InsertPlace? = runCatching {
            val p = text!!.split(':')
            InsertPlace(p[0].toInt(), p[1].toFloat(), p[2].toFloat(), p[3].toFloat(), p[4].toInt().takeIf { it >= 0 }, p[5].toInt())
        }.getOrNull()
    }
}

/** Finds room on a page: plain arithmetic, tested by itself. */
internal object DocInsert {
    private const val GAP = 6f

    /**
     * A box [wide] by [high] near [at] that covers no text and no picture; smaller (down to a third) when the page is too
     * full, and right under [at] at that size when there is no room at all: it is in hand then and can be moved.
     */
    fun free(page: DocPage, at: InsertPlace, wide: Float, high: Float): DocRect {
        val taken = (page.editBlocks.filter { it.text.isNotBlank() }.map { it.region } + page.tables.map { it.region } + page.images.filter { !it.deleted }.map { it.rect })
            // A picture or frame as large as the page is its paper, not something in the way.
            .filter { it.width * it.height < page.width * page.height * 0.6f }
        val edge = minOf(page.width, page.height) * 0.04f
        for (part in listOf(1f, 0.75f, 0.5f, 0.34f)) {
            val w = wide * part; val h = high * part
            var best: DocRect? = null
            val lefts = listOf(at.left, at.left + at.width - w, at.left + (at.width - w) / 2f).map { it.coerceIn(edge, maxOf(edge, page.width - edge - w)) }.distinct()
            var y = edge
            while (y + h <= page.height - edge) {
                for (x in lefts) {
                    val box = DocRect(x, y, x + w, y + h)
                    if (taken.any { it.left < box.right + GAP && it.right > box.left - GAP && it.top < box.bottom + GAP && it.bottom > box.top - GAP }) continue
                    if (best == null || abs(box.top - at.y) < abs(best.top - at.y)) best = box
                }
                y += 4f
            }
            if (best != null) return best
        }
        val w = wide * 0.5f; val h = high * 0.5f
        val x = at.left.coerceIn(0f, maxOf(0f, page.width - w))
        val y = (at.y + GAP).coerceIn(0f, maxOf(0f, page.height - h))
        return DocRect(x, y, x + w, y + h)
    }
}
