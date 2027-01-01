package com.example.scanpro.intelligence

import com.example.scanpro.model.OcrWord
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The rows of a scanned page as the eye reads them (F1015): words that stand on one printed line, however far apart, cut into
 * [Cell]s at the wide gaps. A page photographed a little turned or curved has lines that climb or fall; their slope is measured
 * in each part of the page and taken out, or a label on the left and its value on the right came out on different rows.
 */
object PageRows {
    /** Words with only ordinary spaces between them. */
    data class Cell(val words: List<OcrWord>, val left: Float = words.minOf { it.left }, val right: Float = words.maxOf { it.right }) {
        val text get() = words.joinToString(" ") { it.text }
        /** An amount, a count or a date: such columns line up on the right. */
        val isNumber get() = text.any(Char::isDigit) && text.count { it.isLetter() } == 0
    }

    /** [middle] is the row's height on the page with the slope taken out, in 0..1. */
    data class Row(val cells: List<Cell>, val middle: Float) {
        val height get() = cells.flatMap { it.words }.map { it.bottom - it.top }.sorted().let { it[it.size / 2] }
    }

    private const val GAP = 2.2f

    fun of(words: List<OcrWord>): List<Row> {
        val seen = words.filter { it.text.isNotBlank() && it.bottom > it.top }
        if (seen.isEmpty()) return emptyList()
        val letter = letterWidth(seen)
        val slope = slopes(seen, letter)
        fun flat(w: OcrWord) = w.middle - slope(w.middle) * ((w.left + w.right) / 2f - 0.5f)
        class Line(first: OcrWord) {
            val mine = mutableListOf(first)
            var level = flat(first)
            fun add(word: OcrWord) { mine += word; level = mine.map { flat(it) }.sorted().let { it[it.size / 2] } }
        }
        val lines = ArrayList<Line>()
        // From left to right, so each word is compared with a row's nearest word as well as with the row's middle.
        for (word in seen.sortedBy { it.left }) {
            val height = word.bottom - word.top
            val at = flat(word)
            fun off(line: Line) = min(abs(line.level - at), abs(flat(line.mine.last()) - at))
            val best = lines.filter { line ->
                val last = line.mine.last()
                off(line) < 0.5f * min(height, last.bottom - last.top).coerceAtLeast(0.004f) && word.left > last.right - max(letter, (last.right - last.left) * 0.3f)
            }.minByOrNull(::off)
            if (best != null) best.add(word) else lines += Line(word)
        }
        return straight(letter, lines.sortedBy { it.level }.map { line ->
            val cells = mutableListOf(mutableListOf(line.mine.first()))
            line.mine.zipWithNext { a, b -> if (b.left - a.right > max(letter, 0.8f * min(a.letter, b.letter)) * GAP) cells += mutableListOf(b) else cells.last() += b }
            Row(cells.map(::Cell), line.level)
        })
    }

    private val OcrWord.letter get() = (right - left) / text.length
    internal val OcrWord.middle get() = (top + bottom) / 2f

    /** Cells that start (numbers: end) within a letter or so of each other stand under one another: they get the same edge. */
    private fun straight(letter: Float, rows: List<Row>): List<Row> {
        val all = rows.flatMap { it.cells }
        fun edges(of: List<Float>): (Float) -> Float {
            val groups = ArrayList<MutableList<Float>>()
            for (at in of.sorted()) if (groups.isNotEmpty() && at - groups.last()[0] < letter * 1.6f) groups.last() += at else groups += mutableListOf(at)
            return { at -> groups.firstOrNull { at >= it.first() && at <= it.last() }?.let { it[it.size / 2] } ?: at }
        }
        val left = edges(all.filterNot { it.isNumber }.map { it.left })
        val right = edges(all.filter { it.isNumber }.map { it.right })
        return rows.map { row -> row.copy(cells = row.cells.map { if (it.isNumber) it.copy(right = right(it.right)) else it.copy(left = left(it.left)) }) }
    }

    /** The usual width of a letter. Words the user added have no width (R186) and say nothing about it. */
    private fun letterWidth(words: List<OcrWord>): Float =
        (words.filter { it.right > it.left }.map { (it.right - it.left) / it.text.length }.sorted().let { it.getOrNull(it.size / 2) } ?: 0f).coerceAtLeast(0.002f)

    /** How much a line falls across the page's width, at each height of the page. */
    private fun slopes(words: List<OcrWord>, letter: Float): (Float) -> Float {
        val found = ArrayList<Pair<Float, Float>>()
        for (a in words) {
            // The next word of the same line, up to a sixth of the page away: far enough that a pixel's error is small.
            for (b in words) {
                val run = (b.left + b.right - a.left - a.right) / 2f
                if (b.left < a.right || b.left - a.right > letter * 4 || run < 0.04f) continue
                if (abs(b.middle - a.middle) < 0.5f * min(a.bottom - a.top, b.bottom - b.top)) found += a.middle to (b.middle - a.middle) / run
            }
        }
        if (found.size < 6) return { 0f }
        fun middle(of: List<Float>) = of.sorted().let { it[it.size / 2] }
        val whole = middle(found.map { it.second })
        val bands = (0..10).map { i -> found.filter { abs(it.first - i / 10f) < 0.12f }.let { near -> if (near.size < 6) whole else middle(near.map { it.second }) } }
        return { y -> val at = y.coerceIn(0f, 1f) * 10f; val i = at.toInt().coerceAtMost(9); bands[i] + (bands[i + 1] - bands[i]) * (at - i) }
    }

    /** The page's words as text, and the same words in the same order (corrections are matched to them one by one). */
    data class Reading(val text: String, val words: List<OcrWord>)

    /** Between two cells of a row: wide enough to see, and to cut the row at again ([CELL_BREAK]). */
    const val CELL_GAP = "   "
    val CELL_BREAK = Regex(" {2,}|\t")

    /**
     * A bill, a form or a list read row by row, so a label stays with its value and a thing with its price (F1020). Null when the
     * page has no such rows, or is text in columns (a newspaper, two book pages): the recogniser's own blocks read those right.
     */
    fun reading(words: List<OcrWord>): Reading? {
        if (words.any { it.text.isBlank() || it.bottom <= it.top }) return null
        val rows = of(words)
        val split = rows.filter { it.cells.size > 1 }
        if (split.size < 3 || split.size * 4 < rows.size) return null
        // Two long pieces of writing side by side are columns of text, not a label and its value.
        val columns = split.count { row -> row.cells.count { it.words.size >= 4 && it.text.count(Char::isLetter) >= 16 } >= 2 }
        if (columns * 3 > split.size) return null
        val steps = rows.zipWithNext { a, b -> b.middle - a.middle }.sorted()
        val step = steps[steps.size / 2]
        val text = StringBuilder()
        rows.forEachIndexed { i, row ->
            if (i > 0) text.append(if (row.middle - rows[i - 1].middle > step * 2.2f) "\n\n" else "\n")
            text.append(row.cells.joinToString(CELL_GAP) { it.text })
        }
        return Reading(text.toString(), rows.flatMap { row -> row.cells.flatMap { it.words } })
    }

    /** A sheet: the cells of every row in common columns, and how wide each column is, in letters. */
    data class Grid(val rows: List<List<String>>, val widths: List<Float>)

    /**
     * [rows] in columns, where they stand on the page. Narrow cells set the columns; a long one that lies over several (a heading,
     * an address) goes into the one it starts in and is not split. An empty row is left where the page has a clear gap.
     */
    fun grid(rows: List<Row>): Grid {
        if (rows.isEmpty()) return Grid(emptyList(), emptyList())
        val letter = letterWidth(rows.flatMap { row -> row.cells.flatMap { it.words } })
        val columns = ArrayList<FloatArray>()
        fun over(c: FloatArray, cell: Cell) = min(c[1], cell.right) - max(c[0], cell.left)
        // A lone ":" belongs to the value after it.
        val joined = rows.map { row ->
            val cells = ArrayList<Cell>()
            var before = emptyList<OcrWord>()
            for (cell in row.cells) if (cell.text.none(Char::isLetterOrDigit) && cell !== row.cells.last()) before = before + cell.words
            else { cells += if (before.isEmpty()) cell else Cell(before + cell.words, cell.left, cell.right); before = emptyList() }
            row.copy(cells = cells)
        }
        val several = joined.filter { it.cells.size > 1 }.flatMap { it.cells }
        for (cell in several.sortedBy { it.right - it.left }) {
            val touched = columns.filter { over(it, cell) > 0f }
            if (touched.isEmpty()) columns += floatArrayOf(cell.left, cell.right)
            else if (touched.size == 1) {
                val c = touched[0]
                val others = columns.filter { it !== c }
                c[0] = max(min(c[0], cell.left), others.filter { it[1] <= c[0] }.maxOfOrNull { it[1] + letter / 2 } ?: 0f).coerceAtMost(c[0])
                c[1] = min(max(c[1], cell.right), others.filter { it[0] >= c[1] }.minOfOrNull { it[0] - letter / 2 } ?: 1f).coerceAtLeast(c[1])
            }
        }
        if (columns.isEmpty()) columns += floatArrayOf(rows.minOf { it.cells[0].left }, rows.maxOf { it.cells.last().right })
        columns.sortBy { it[0] }
        val steps = rows.zipWithNext { a, b -> b.middle - a.middle }.sorted()
        val step = if (steps.isEmpty()) 1f else steps[steps.size / 2]
        val out = ArrayList<List<String>>()
        joined.forEachIndexed { i, row ->
            if (i > 0 && row.middle - rows[i - 1].middle > step * 2.2f) out += List(columns.size) { "" }
            val line = MutableList(columns.size) { "" }
            var from = 0
            for (cell in row.cells) {
                // A number belongs where it ends, words where they start.
                val edge = if (cell.isNumber) cell.right else cell.left
                // A cell about as wide as a column is in the column it covers most of.
                val cover = (from until columns.size).filter { over(columns[it], cell) > 0f }.maxByOrNull { over(columns[it], cell) }
                    ?.takeIf { cell.right - cell.left < 1.5f * (columns[it][1] - columns[it][0]) }
                val at = cover ?: (from until columns.size).minByOrNull { c ->
                    val (l, r) = columns[c]; if (edge < l) l - edge else if (edge > r) edge - r else 0f
                } ?: columns.lastIndex
                line[at] = if (line[at].isEmpty()) cell.text else line[at] + " " + cell.text
                from = at
            }
            out += line
        }
        // Two columns side by side that no row fills both of are one column.
        var c = 0
        while (c < columns.size - 1) {
            if (columns[c + 1][0] - columns[c][1] < letter * 4 && out.none { it[c].isNotEmpty() && it[c + 1].isNotEmpty() }) {
                for (i in out.indices) out[i] = out[i].toMutableList().also { row -> row[c] = row[c] + row[c + 1]; row.removeAt(c + 1) }
                columns[c][1] = max(columns[c][1], columns[c + 1][1]); columns.removeAt(c + 1)
            } else c++
        }
        val starts = columns.map { it[0] }
        val widths = columns.indices.map { c -> ((starts.getOrNull(c + 1) ?: (columns[c][1] + letter)) - starts[c]) / letter }
        return Grid(out, widths)
    }
}
