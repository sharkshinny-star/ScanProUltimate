package com.example.scanpro.intelligence

import com.example.scanpro.model.OcrWord
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A line of recognised words, left to right, with the box around them (fractions of the page). */
data class OcrLine(val words: List<OcrWord>) {
    val left: Float get() = words.minOf { it.left }
    val top: Float get() = words.minOf { it.top }
    val right: Float get() = words.maxOf { it.right }
    val bottom: Float get() = words.maxOf { it.bottom }
    val text: String get() = words.joinToString(" ") { it.text }
}

/**
 * A table found on a page (W8-C): the same [rows] the Excel export writes (a row per line, a column per aligned span),
 * how many [columns] there are, and how many rows really have two or more cells ([tabularRows]); the rest are lines of
 * text above, between or under the grid, which sit in the first column.
 */
data class DetectedTable(val rows: List<List<String>>, val columns: Int, val tabularRows: Int) {
    /** Cells with something in them. */
    val filledCells: Int get() = rows.sumOf { row -> row.count { it.isNotEmpty() } }
}

/** Rebuilds lines and tables from where OCR found each word on the page. */
object OcrLayout {
    /** Fewest lines, of which [MIN_TABULAR_ROWS] with two or more cells, that make a table rather than a stray gap. */
    private const val MIN_TABULAR_ROWS = 3

    /** More aligned spans than this is prose with uneven gaps, not a grid. */
    private const val MAX_COLUMNS = 16

    /** Groups words into lines: a word joins a line when the two overlap for most of the shorter one's height. */
    fun lines(words: List<OcrWord>): List<OcrLine> {
        val groups = mutableListOf<MutableList<OcrWord>>()
        words.filter { it.text.isNotBlank() && it.bottom > it.top }
            .sortedBy { (it.top + it.bottom) / 2f }
            .forEach { word ->
                val line = groups.lastOrNull { group ->
                    val top = group.minOf { it.top }
                    val bottom = group.maxOf { it.bottom }
                    val overlap = min(bottom, word.bottom) - max(top, word.top)
                    overlap >= 0.5f * min(bottom - top, word.bottom - word.top)
                }
                if (line != null) line += word else groups += mutableListOf(word)
            }
        return groups.map { group -> OcrLine(group.sortedBy { it.left }) }.sortedBy { it.top }
    }

    /**
     * Rebuilds a table: each line is cut into cells where the gap between words is much wider than a space, and
     * the cells are lined up into columns from where cells sit across the whole page. Text that isn't a table
     * comes out as one column, a row per line.
     */
    fun table(words: List<OcrWord>): List<List<String>> {
        val lines = lines(words)
        if (lines.isEmpty()) return emptyList()
        // Words the user added have no width (R186) and say nothing about the size of the print.
        val charWidth = (words.filter { it.text.isNotEmpty() && it.right > it.left }
            .map { (it.right - it.left) / it.text.length }
            .sorted()
            .let { it.getOrNull(it.size / 2) } ?: 0f)
            .coerceAtLeast(0.002f)
        val gap = charWidth * 2.2f
        val rows = lines.map { line ->
            val cells = mutableListOf(mutableListOf(line.words.first()))
            line.words.zipWithNext { a, b -> if (b.left - a.right > gap) cells += mutableListOf(b) else cells.last() += b }
            cells.map { OcrLine(it) }
        }

        // Columns: the spans covered by cells of rows that have more than one cell, overlapping spans merged.
        val spans = rows.filter { it.size > 1 }.flatten().map { it.left to it.right }.sortedBy { it.first }
        if (spans.isEmpty()) return lines.map { listOf(it.text) }
        val columns = mutableListOf<Pair<Float, Float>>()
        spans.forEach { (left, right) ->
            val last = columns.lastOrNull()
            if (last != null && left <= last.second + charWidth * 0.5f) columns[columns.lastIndex] = last.first to max(last.second, right)
            else columns += left to right
        }

        return rows.map { cells ->
            val row = MutableList(columns.size) { "" }
            cells.forEach { cell ->
                val column = columns.indices.maxByOrNull { index ->
                    val (left, right) = columns[index]
                    val overlap = min(right, cell.right) - max(left, cell.left)
                    // No overlap anywhere: the nearest column wins.
                    if (overlap > 0f) overlap else -abs((left + right) / 2f - (cell.left + cell.right) / 2f) - 1f
                } ?: 0
                row[column] = if (row[column].isEmpty()) cell.text else row[column] + " " + cell.text
            }
            row
        }
    }

    /**
     * Whether the page holds a table, from where its words sit (the recogniser gives boxes, not ruled lines, so a grid
     * drawn with lines but no aligned text is not seen): at least three lines with two or more cells, making up at least
     * two fifths of the lines, in no more than 16 columns, of which at least two are filled in half of those lines.
     * Prose, a letter with one wide gap, or cells scattered with no common columns come back as null, and the export
     * stays as it was (one column, a row per line).
     */
    fun detectTable(words: List<OcrWord>): DetectedTable? {
        val rows = table(words)
        if (rows.size < MIN_TABULAR_ROWS) return null
        val columns = rows.maxOf { it.size }
        if (columns < 2 || columns > MAX_COLUMNS) return null
        val tabular = rows.filter { row -> row.count { it.isNotEmpty() } >= 2 }
        if (tabular.size < MIN_TABULAR_ROWS || tabular.size * 5 < rows.size * 2) return null
        val anchors = (0 until columns).count { column -> tabular.count { it[column].isNotEmpty() } * 2 >= tabular.size }
        if (anchors < 2) return null
        return DetectedTable(rows, columns, tabular.size)
    }
}
