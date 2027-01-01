package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.PdfTextEditor.LineRun
import com.example.scanpro.imaging.PdfTextEditor.TextLine
import kotlin.math.abs

/**
 * Forms and other pages of labels and values beside each other, for Translate PDF (F1027). Edit PDF leaves such a page's doubtful
 * columns alone, so a translation skipped them or ran neighbours together. Here every phrase is a cell of its own, in the
 * room it has on the page: to the next phrase on its right and the next thing under it.
 */
internal object DocForms {
    /** [lines] of one cell, top first, and the [room] its words may take. */
    class Cell(val lines: List<TextLine>, val room: DocRect, val centred: Boolean)

    /** The cells of a page made of them, or null for one of ordinary paragraphs. Lines in no cell are running text. */
    fun cells(lines: List<TextLine>, rules: List<FixedItem.Rule>, taken: List<DocRect>, pageWidth: Float): List<Cell>? {
        val visible = lines.filter { !it.invisible && !it.shaped }
        if (rowsOfMany(visible) < 2) return null
        // Columns of running text first, whose lines do stand beside each other.
        val prose = stacks(visible, rowsApart = false).filter(::isProse)
        val running = prose.flatten().toSet()
        val rest = split(visible.filter { it !in running })
        val cells = stacks(rest, rowsApart = true, wrapOf(rest))
        if (rowsOfMany(cells.flatten()) < 2) return null
        val rects = cells.map { rectOf(it) }
        val others = prose.map { rectOf(it) } + taken
        val textLeft = visible.minOf { it.left }
        val textRight = visible.maxOf { it.right }
        val margin = maxOf(textRight, pageWidth - maxOf(textLeft, 18f))
        val middle = (textLeft + textRight) / 2f
        val centred = cells.mapIndexed { i, cell ->
            val at = rects[i]
            val alone = (rects.filterIndexed { j, _ -> j != i } + others).none { it.bottom > at.top + 1f && it.top < at.bottom - 1f }
            alone && at.left > textLeft + 2f * cell.first().size && cell.all { abs((it.left + it.right) / 2f - middle) < maxOf(3f, 0.02f * pageWidth) }
        }
        // How wide each may grow, then how far down: to whatever may come to stand there once the others have grown too.
        val wide = cells.mapIndexed { i, cell ->
            val at = rects[i]
            var right = margin
            for (o in rects.filterIndexed { j, _ -> j != i } + others) if (o.left >= at.right - 1f && o.bottom > at.top + 1f && o.top < at.bottom - 1f) right = minOf(right, o.left - 0.35f * cell.first().size)
            for (r in rules) if (!r.horizontal && r.rect.left >= at.right - 1f && r.rect.bottom > at.top && r.rect.top < at.bottom) right = minOf(right, r.rect.left - 2f)
            right = maxOf(right, at.right)
            // A heading in the middle grows to both sides.
            DocRect(if (centred[i]) maxOf(textLeft, 2f * middle - right) else at.left, at.top, right, at.bottom)
        }
        return cells.mapIndexed { i, cell ->
            val at = wide[i]
            val size = cell.first().size
            var bottom = at.bottom + 3f * size
            for (o in wide.filterIndexed { j, _ -> j != i } + others) if (o.top >= at.bottom - 0.35f * size && o.left < at.right && o.right > at.left) bottom = minOf(bottom, o.top)
            for (r in rules) if (r.horizontal && r.rect.top >= at.bottom - 1f && r.rect.left < at.right && r.rect.right > at.left) bottom = minOf(bottom, r.rect.top - 1f)
            Cell(cell, at.copy(bottom = maxOf(bottom, at.bottom)), centred[i])
        }
    }

    private fun rectOf(lines: List<TextLine>) = DocRect(lines.minOf { it.left }, lines.minOf { it.top }, lines.maxOf { it.right }, lines.maxOf { it.bottom })

    private fun sameRow(a: TextLine, b: TextLine) = abs(a.baseline - b.baseline) <= 0.3f * maxOf(a.size, b.size)

    private fun rowsOfMany(lines: List<TextLine>): Int {
        var rows = 0
        var last: TextLine? = null
        var many = false
        for (line in lines.sortedBy { it.baseline }) {
            if (last != null && sameRow(last, line)) { if (!many) { many = true; rows++ } } else { last = line; many = false }
        }
        return rows
    }

    /** A value and the next label almost touching are read as one line: cut where the look changes at a place where other phrases start too. */
    private fun split(lines: List<TextLine>): List<TextLine> {
        val starts = lines.flatMap { l -> l.runs.map { it.left to l } }
        fun lookOf(r: LineRun) = r.span.bold to r.span.fontName
        return lines.flatMap { line ->
            val parts = ArrayList<MutableList<LineRun>>()
            for (run in line.runs) {
                val before = parts.lastOrNull()?.last()
                val cut = before != null && lookOf(before) != lookOf(run) && starts.any { (x, l) -> l !== line && abs(x - run.left) <= 1f }
                if (before == null || cut) parts += mutableListOf(if (before == null) run else run.copy(spaceBefore = false)) else parts.last() += run
            }
            if (parts.size == 1) listOf(line) else parts.map { line.copy(runs = it) }
        }
    }

    /**
     * How far apart the lines of one cell are, in sizes, where the page shows it: two lines beside one of their neighbour. Null when
     * there are none, or when its rows stand just as close.
     */
    private fun wrapOf(lines: List<TextLine>): Float? {
        val neighbours = lines.filter { l -> lines.any { it !== l && sameRow(it, l) } }.toSet()
        fun steps(of: List<TextLine>) = stacks(of, rowsApart = false).flatMap { s -> s.zipWithNext { a, b -> (b.baseline - a.baseline) / b.size } }
        val wrap = steps(lines.filter { it !in neighbours }).minOrNull() ?: return null
        val rows = steps(neighbours.toList()).sorted()
        return wrap.takeIf { rows.isEmpty() || wrap * 1.05f < rows[rows.size / 2] }
    }

    /** Lines one under the other in the same look and close together are one cell's; two that each have a neighbour on their own line are two rows ([rowsApart]), unless the page shows how close a cell's lines are ([wrap]). */
    private fun stacks(lines: List<TextLine>, rowsApart: Boolean, wrap: Float? = null): List<List<TextLine>> {
        fun bold(l: TextLine) = l.runs.count { it.span.bold } * 2 > l.runs.size
        val neighbour = lines.associateWith { l -> lines.any { it !== l && sameRow(it, l) } }
        val out = ArrayList<MutableList<TextLine>>()
        for (line in lines.sortedBy { it.baseline }) {
            val above = out.lastOrNull { s ->
                val last = s.last()
                val step = line.baseline - last.baseline
                step > 0.5f * line.size && step <= (if (wrap != null) 1.05f * wrap else 1.45f) * line.size && abs(last.left - line.left) <= 1.5f && abs(last.size - line.size) <= 0.5f &&
                    bold(last) == bold(line) && !(rowsApart && wrap == null && neighbour.getValue(last) && neighbour.getValue(line))
            }
            if (above != null) above += line else out += mutableListOf(line)
        }
        return out
    }

    /** Four lines or more that mostly fill their width with a good many words: running text, which flows. */
    private fun isProse(stack: List<TextLine>): Boolean {
        if (stack.size < 4) return false
        val width = stack.maxOf { it.right } - stack.minOf { it.left }
        return stack.map { it.text.length }.sorted()[stack.size / 2] >= 20 && stack.count { it.right - it.left >= 0.85f * width } * 10 >= stack.size * 6
    }
}
