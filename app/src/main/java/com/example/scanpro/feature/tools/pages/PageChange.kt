package com.example.scanpro.feature.tools.pages

import android.content.res.Resources
import com.example.scanpro.R

/** What differs between two states of the organiser's pages, for the "Undo: page 14 is back" and "Redo: ..." messages. */
internal sealed interface PageChange {
    /** Pages put into the result again; [numbers] are their places in it (Extract: the PDF's own page numbers). */
    data class Back(val numbers: List<Int>) : PageChange
    data class Removed(val numbers: List<Int>) : PageChange
    data class Ticked(val numbers: List<Int>) : PageChange
    data class Unticked(val numbers: List<Int>) : PageChange
    data class Turned(val numbers: List<Int>) : PageChange
    data class Moved(val from: Int, val to: Int) : PageChange
    data class Swapped(val first: Int, val second: Int) : PageChange
    data object Order : PageChange
    data object Several : PageChange
}

/** The change that turns [before] into [after], or null when they are the same. */
internal fun pageChange(mode: String, before: List<ThumbnailPageModel>, after: List<ThumbnailPageModel>): PageChange? {
    if (before == after) return null
    val old = before.associateBy { it.index }
    if (old.size != after.size || after.any { it.index !in old }) return PageChange.Several
    val added = after.filter { it.selected && !old.getValue(it.index).selected }.map { it.index }
    val dropped = after.filter { !it.selected && old.getValue(it.index).selected }.map { it.index }
    val turned = after.filter { it.rotation != old.getValue(it.index).rotation }.map { it.index }
    val from = before.map { it.index }
    val to = after.map { it.index }
    if (listOf(added.isNotEmpty(), dropped.isNotEmpty(), turned.isNotEmpty(), from != to).count { it } > 1) return PageChange.Several
    fun places(state: List<ThumbnailPageModel>, indices: List<Int>): List<Int> {
        val order = resultOf(mode, state).map { it.index }
        return indices.map { order.indexOf(it) + 1 }.sorted()
    }
    return when {
        added.isNotEmpty() -> if (mode == "extract") PageChange.Ticked(added.map { it + 1 }.sorted()) else PageChange.Back(places(after, added))
        dropped.isNotEmpty() -> if (mode == "extract") PageChange.Unticked(dropped.map { it + 1 }.sorted()) else PageChange.Removed(places(before, dropped))
        // A removed page can be turned too, but has no place in the result to name.
        turned.isNotEmpty() -> places(after, turned).let { if (0 in it) PageChange.Several else PageChange.Turned(it) }
        else -> orderChange(resultOf(mode, before).map { it.index }, resultOf(mode, after).map { it.index })
    }
}

private fun orderChange(from: List<Int>, to: List<Int>): PageChange {
    val first = from.indices.firstOrNull { from[it] != to[it] } ?: return PageChange.Order
    val last = from.indices.last { from[it] != to[it] }
    // Two neighbours changing places can be read as either page moving, so both are named.
    if (last == first + 1) return PageChange.Swapped(first + 1, last + 1)
    val moved = from.subList(first, last + 1)
    val now = to.subList(first, last + 1)
    return when {
        moved.drop(1) + moved.first() == now -> PageChange.Moved(first + 1, last + 1)
        listOf(moved.last()) + moved.dropLast(1) == now -> PageChange.Moved(last + 1, first + 1)
        else -> PageChange.Order
    }
}

/** The change in words: "Page 14 is back", "3 pages turned". */
internal fun PageChange.text(resources: Resources): String {
    fun count(numbers: List<Int>, one: Int, many: Int) =
        if (numbers.size == 1) resources.getString(one, numbers.single()) else resources.getString(many, numbers.size)
    return when (this) {
        is PageChange.Back -> count(numbers, R.string.orgp_change_back, R.string.orgp_change_back_many)
        is PageChange.Removed -> count(numbers, R.string.orgp_removed_snackbar, R.string.orgp_change_removed_many)
        is PageChange.Ticked -> count(numbers, R.string.orgp_change_ticked, R.string.orgp_change_ticked_many)
        is PageChange.Unticked -> count(numbers, R.string.orgp_change_unticked, R.string.orgp_change_unticked_many)
        is PageChange.Turned -> count(numbers, R.string.orgp_change_turned, R.string.orgp_change_turned_many)
        is PageChange.Moved -> resources.getString(R.string.orgp_change_moved, from, to)
        is PageChange.Swapped -> resources.getString(R.string.orgp_change_swapped, first, second)
        PageChange.Order -> resources.getString(R.string.orgp_change_order)
        PageChange.Several -> resources.getString(R.string.orgp_change_several)
    }
}
