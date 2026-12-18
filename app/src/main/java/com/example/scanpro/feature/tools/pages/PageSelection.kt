package com.example.scanpro.feature.tools.pages

import com.example.scanpro.imaging.PageRanges

/**
 * The pure model behind [PageRangePicker] (A5): which pages of a document are chosen. Pages are 0-based indices here;
 * everything shown to the person (typed ranges, the summary line) is 1-based, as printed on the page.
 */
internal object PageSelection {
    fun all(pageCount: Int): Set<Int> = (0 until pageCount.coerceAtLeast(0)).toSet()

    /** Pages 1, 3, 5, ... (the odd page numbers, so the indices 0, 2, 4, ...). */
    fun odd(pageCount: Int): Set<Int> = all(pageCount).filter { it % 2 == 0 }.toSet()

    /** Pages 2, 4, 6, ... */
    fun even(pageCount: Int): Set<Int> = all(pageCount).filter { it % 2 == 1 }.toSet()

    fun only(page: Int, pageCount: Int): Set<Int> = if (page in 0 until pageCount) setOf(page) else emptySet()

    /** Every page that is not in [selected]. */
    fun invert(pageCount: Int, selected: Set<Int>): Set<Int> = all(pageCount) - selected

    /** The pages from [anchor] to [target], whichever comes first, both included and clipped to the document. */
    fun between(anchor: Int, target: Int, pageCount: Int): Set<Int> {
        val from = minOf(anchor, target).coerceAtLeast(0)
        val to = maxOf(anchor, target).coerceAtMost(pageCount - 1)
        return if (from > to) emptySet() else (from..to).toSet()
    }

    /** "To here": [selected] plus every page from [anchor] to [target]. */
    fun toHere(selected: Set<Int>, anchor: Int, target: Int, pageCount: Int): Set<Int> =
        selected + between(anchor, target, pageCount)

    fun toggle(selected: Set<Int>, page: Int): Set<Int> = if (page in selected) selected - page else selected + page

    /** Typed "1-3, 7" (1-based) as a set of indices; a failure carries the readable reason from [PageRanges]. */
    fun parse(text: String, pageCount: Int): Result<Set<Int>> =
        PageRanges.parse(text, pageCount).map { ranges -> ranges.flatMap { r -> r.map { it - 1 } }.toSet() }

    /** The 1-based runs of [selected], in order: {0,1,2,6} gives [1..3, 7..7]. */
    fun runs(selected: Set<Int>): List<IntRange> {
        val sorted = selected.sorted()
        if (sorted.isEmpty()) return emptyList()
        val out = mutableListOf<IntRange>()
        var start = sorted[0]
        var prev = start
        for (i in 1 until sorted.size) {
            if (sorted[i] != prev + 1) { out += (start + 1)..(prev + 1); start = sorted[i] }
            prev = sorted[i]
        }
        out += (start + 1)..(prev + 1)
        return out
    }

    /** "1-3, 7": the runs as a person would type them (also what the Custom field shows for the current choice). */
    fun label(selected: Set<Int>): String =
        runs(selected).joinToString(", ") { if (it.first == it.last) "${it.first}" else "${it.first}-${it.last}" }
}
