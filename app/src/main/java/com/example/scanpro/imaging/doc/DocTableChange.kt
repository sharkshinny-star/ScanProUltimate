package com.example.scanpro.imaging.doc

import kotlin.math.abs

/**
 * Where the columns of [t] are once one is added after column [TableChange.at], or that one is taken out: the table keeps its
 * width, so the others get narrower or wider by the same share. Plain arithmetic in display points, for [DocSaver].
 */
internal class TableColumns(private val t: DocTable, private val change: TableChange) {
    private val old = t.colEdges
    private val starts = FloatArray(t.cols)
    private val ends = FloatArray(t.cols)
    /** The new column, from its left to its right. */
    val added: ClosedFloatingPointRange<Float>?

    init {
        val whole = old.last() - old.first()
        val widths = FloatArray(t.cols) { old[it + 1] - old[it] }
        val room = if (change.op == TableOp.ADD_COLUMN) minOf(widths.sorted()[t.cols / 2], whole / (t.cols + 1)) else 0f
        val share = if (change.op == TableOp.ADD_COLUMN) (whole - room) / whole else whole / (whole - widths[change.at]).coerceAtLeast(1f)
        var x = old.first()
        var made: ClosedFloatingPointRange<Float>? = null
        for (c in 0 until t.cols) {
            starts[c] = x
            if (change.op != TableOp.DELETE_COLUMN || c != change.at) x += widths[c] * share
            ends[c] = x
            if (change.op == TableOp.ADD_COLUMN && c == change.at) { made = x..x + room; x += room }
        }
        added = made
    }

    /** The narrowest column there then is. */
    val narrowest: Float get() = (0 until t.cols).filter { change.op != TableOp.DELETE_COLUMN || it != change.at }.minOf { ends[it] - starts[it] }.let { w -> added?.let { minOf(w, it.endInclusive - it.start) } ?: w }

    /** Where [at], a place on a drawn piece of the table whose box is [box], goes: a box round a cell goes with both its sides. */
    fun x(at: Float, box: DocRect): Float {
        val edge = old.indices.minBy { abs(old[it] - at) }
        val off = at - old[edge]
        if (abs(off) <= NEAR) {
            val leftSide = box.width > NEAR && abs(at - box.left) < 0.01f
            return off + if (edge == 0 || leftSide && edge < t.cols) starts[edge] else ends[edge - 1]
        }
        if (at < old.first() || at > old.last()) return at
        val c = (0 until t.cols).first { at < old[it + 1] }
        return starts[c] + (at - old[c]) * (ends[c] - starts[c]) / (old[c + 1] - old[c]).coerceAtLeast(0.01f)
    }

    /** [b], the words of [cell], set in the cell's new width; its paragraphs are laid out anew. */
    fun inPlace(b: TextBlock, cell: DocCell): TextBlock {
        val from = starts[cell.col]
        val to = ends[cell.col + cell.colSpan - 1]
        val band = b.band ?: b.region
        val padLeft = (band.left - old[cell.col]).coerceIn(1f, maxOf(1f, (to - from) * 0.25f))
        val padRight = (old[cell.col + cell.colSpan] - band.right).coerceIn(1f, maxOf(1f, (to - from) * 0.25f))
        val room = DocRect(from + padLeft, band.top, to - padRight, band.bottom)
        return b.edited(b.paragraphs.map { it.copy(baseline = Float.NaN, lastBaseline = Float.NaN, places = emptyList()) })
            .copy(band = room, region = b.region.copy(left = room.left, right = room.right), spareLeft = 0f, spareRight = 0f, roomRight = Float.NaN)
    }

    private companion object { const val NEAR = 2.5f }
}

/** True when a merged cell of [this] lies across the row or column that [change] takes out. */
internal fun DocTable.mergedAcross(change: TableChange): Boolean = cells.any { c ->
    when (change.op) {
        TableOp.DELETE_ROW -> c.rowSpan > 1 && change.at in c.row until c.row + c.rowSpan
        TableOp.DELETE_COLUMN -> c.colSpan > 1 && change.at in c.col until c.col + c.colSpan
        else -> false
    }
}

/** Whether [change] can be asked for: the table has drawn lines, and enough is left of it. What else may be in the way the save finds out. */
internal fun DocTable.allows(op: TableOp): Boolean = op == TableOp.DELETE_TABLE || ruled && when (op) {
    TableOp.ADD_ROW -> rows < 60
    TableOp.ADD_COLUMN -> cols < 12
    TableOp.DELETE_ROW -> rows > 2
    TableOp.DELETE_COLUMN -> cols > 2
    TableOp.DELETE_TABLE -> true
}
