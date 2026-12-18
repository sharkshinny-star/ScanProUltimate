package com.example.scanpro.feature.tools.redact

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.example.scanpro.imaging.PdfRedactTools.DrawnBox
import kotlin.math.abs

/**
 * Editing drawn redaction boxes (owner's report, 2026-12-18): a picked box can be moved by dragging inside it and
 * resized by its eight grips. Pure maths on boxes normalised to the page (0..1 both ways), so it is tested without
 * Compose.
 */
internal enum class BoxGrip(val left: Boolean, val top: Boolean, val right: Boolean, val bottom: Boolean) {
    MOVE(true, true, true, true),
    TOP_LEFT(true, true, false, false),
    TOP(false, true, false, false),
    TOP_RIGHT(false, true, true, false),
    RIGHT(false, false, true, false),
    BOTTOM_RIGHT(false, false, true, true),
    BOTTOM(false, false, false, true),
    BOTTOM_LEFT(true, false, false, true),
    LEFT(true, false, false, false);

    companion object {
        val HANDLES = entries.filter { it != MOVE }
    }
}

/** A resized box is never smaller than this share of the page either way. */
internal const val MIN_EDIT_SHARE = 0.01f

/** Where [grip] sits on [box], normalised (x, y). */
internal fun gripPoint(box: DrawnBox, grip: BoxGrip): Pair<Float, Float> {
    val x = when {
        grip.left && !grip.right -> box.left
        grip.right && !grip.left -> box.right
        else -> (box.left + box.right) / 2f
    }
    val y = when {
        grip.top && !grip.bottom -> box.top
        grip.bottom && !grip.top -> box.bottom
        else -> (box.top + box.bottom) / 2f
    }
    return x to y
}

/**
 * What a touch at ([x], [y]) on [page] takes hold of: the index of a box and the grip, or null for empty page (a drag
 * there draws a new box). The picked box's grips come first, within [reachX]/[reachY] (half a 48 dp target, as page
 * shares); its middle third always moves it, so a small box can still be dragged. Then any box under the finger, the
 * one drawn last first, which is moved.
 */
internal fun hitBox(
    boxes: List<DrawnBox>, page: Int, selected: Int?, x: Float, y: Float, reachX: Float, reachY: Float
): Pair<Int, BoxGrip>? {
    val picked = selected?.takeIf { it in boxes.indices && boxes[it].page == page }
    if (picked != null) {
        val box = boxes[picked]
        val w = box.right - box.left
        val h = box.bottom - box.top
        val inMiddle = x in (box.left + w / 3f)..(box.right - w / 3f) && y in (box.top + h / 3f)..(box.bottom - h / 3f)
        if (inMiddle) return picked to BoxGrip.MOVE
        val nearest = BoxGrip.HANDLES.map { grip ->
            val (gx, gy) = gripPoint(box, grip)
            val dx = (x - gx) / reachX
            val dy = (y - gy) / reachY
            grip to (dx * dx + dy * dy)
        }.minByOrNull { it.second }
        if (nearest != null && nearest.second <= 1f) return picked to nearest.first
        if (x in box.left..box.right && y in box.top..box.bottom) return picked to BoxGrip.MOVE
    }
    val under = boxes.indices.lastOrNull { i ->
        val b = boxes[i]
        b.page == page && x in b.left..b.right && y in b.top..b.bottom
    } ?: return null
    return under to BoxGrip.MOVE
}

/**
 * [start] (the box as it was when the finger went down) dragged by ([dx], [dy]) page shares with [grip]: moved whole
 * and kept on the page, or its gripped edges moved, kept on the page and never closer than [MIN_EDIT_SHARE] to the
 * opposite edge.
 */
internal fun dragBox(start: DrawnBox, grip: BoxGrip, dx: Float, dy: Float): DrawnBox {
    if (grip == BoxGrip.MOVE) {
        val w = start.right - start.left
        val h = start.bottom - start.top
        val left = (start.left + dx).coerceIn(0f, (1f - w).coerceAtLeast(0f))
        val top = (start.top + dy).coerceIn(0f, (1f - h).coerceAtLeast(0f))
        return DrawnBox(start.page, left, top, left + w, top + h)
    }
    var left = start.left
    var top = start.top
    var right = start.right
    var bottom = start.bottom
    if (grip.left) left = (start.left + dx).coerceIn(0f, (start.right - MIN_EDIT_SHARE).coerceAtLeast(0f))
    if (grip.right) right = (start.right + dx).coerceIn((start.left + MIN_EDIT_SHARE).coerceAtMost(1f), 1f)
    if (grip.top) top = (start.top + dy).coerceIn(0f, (start.bottom - MIN_EDIT_SHARE).coerceAtLeast(0f))
    if (grip.bottom) bottom = (start.bottom + dy).coerceIn((start.top + MIN_EDIT_SHARE).coerceAtMost(1f), 1f)
    return DrawnBox(start.page, left, top, right, bottom)
}

/** [boxes] with a copy of box [index] on every other page of [pageCount] that has no box in the same place yet. */
internal fun sameOnEveryPage(boxes: List<DrawnBox>, index: Int, pageCount: Int): List<DrawnBox> {
    val box = boxes.getOrNull(index) ?: return boxes
    fun same(a: DrawnBox, b: DrawnBox) =
        abs(a.left - b.left) < 1e-4f && abs(a.top - b.top) < 1e-4f && abs(a.right - b.right) < 1e-4f && abs(a.bottom - b.bottom) < 1e-4f
    val added = (0 until pageCount)
        .filter { p -> p != box.page && boxes.none { it.page == p && same(it, box) } }
        .map { p -> DrawnBox(p, box.left, box.top, box.right, box.bottom) }
    return boxes + added
}

/** The page of the first box that differs between [a] and [b] (by identity), or null when they hold the same boxes. */
internal fun firstChangedPage(a: List<DrawnBox>, b: List<DrawnBox>): Int? {
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrNull(i)
        val y = b.getOrNull(i)
        if (x !== y) return (y ?: x)?.page
    }
    return null
}

/**
 * Undo and redo for the box list: each step keeps the whole list as it was (boxes are small and immutable). Add, move,
 * resize, delete and "same on every page" each record one step. The counts are snapshot state, so the buttons follow.
 */
internal class BoxHistory(private val limit: Int = 200) {
    private val undo = ArrayDeque<List<DrawnBox>>()
    private val redo = ArrayDeque<List<DrawnBox>>()
    private var undoCount by mutableIntStateOf(0)
    private var redoCount by mutableIntStateOf(0)

    val canUndo: Boolean get() = undoCount > 0
    val canRedo: Boolean get() = redoCount > 0

    /** Call with the list as it was before a change. */
    fun record(before: List<DrawnBox>) {
        undo.addLast(before.toList())
        if (undo.size > limit) undo.removeFirst()
        redo.clear()
        sync()
    }

    /** The list to show after undoing, given the [current] one; null when there is nothing to undo. */
    fun undo(current: List<DrawnBox>): List<DrawnBox>? {
        val previous = undo.removeLastOrNull() ?: return null
        redo.addLast(current.toList())
        sync()
        return previous
    }

    fun redo(current: List<DrawnBox>): List<DrawnBox>? {
        val next = redo.removeLastOrNull() ?: return null
        undo.addLast(current.toList())
        sync()
        return next
    }

    private fun sync() {
        undoCount = undo.size
        redoCount = redo.size
    }
}
