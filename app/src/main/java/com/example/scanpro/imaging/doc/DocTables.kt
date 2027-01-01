package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.PdfTextEditor.LineRun
import com.example.scanpro.imaging.PdfTextEditor.TextLine
import kotlin.math.abs

/**
 * Tables on a page (pulled forward from the plan's R7 for PDF to Word and Excel):
 * - ruled: horizontal and vertical rules that touch form a grid; a missing rule between two grid cells merges them;
 * - ruleless: three or more rows of phrases that line up in the same columns, short enough not to be text columns.
 *
 * A ruleless table found this way is what PDF to Word and Excel write as a table. Its cells can be edited (one block
 * each, as a ruled table's: [DocTable.cellBlocks]) only when it also passes the stricter test of [Strict]: at least
 * three rows and two columns, every phrase inside its column, columns whose cells line up on one edge, clear gutters,
 * and nothing that reads as a list, a form of labels and values or columns of prose. When unsure it stays as it was.
 */
internal object DocTables {
    data class Found(val table: DocTable, val lines: Set<TextLine>)

    /** Makes paragraphs of the lines of a cell, set to the side [align] in [room], the space they may take. */
    fun interface InCell {
        fun paragraphs(lines: List<TextLine>, room: DocRect, align: DocAlign): List<DocParagraph>
    }

    /** [style] gives a run's style (with underline and link already worked out), [inCell] a cell's paragraphs. */
    fun detect(lines: List<TextLine>, rules: List<FixedItem.Rule>, style: (LineRun) -> RunStyle, link: (LineRun) -> String?, inCell: InCell, emptyStyle: RunStyle? = null): List<Found> {
        val found = ArrayList<Found>()
        val used = HashSet<TextLine>()
        for (grid in ruledGrids(rules)) {
            val inside = lines.filter { it !in used && grid.region.contains((it.left + it.right) / 2f, (it.top + it.bottom) / 2f, 1f) }
            val table = grid.fill(inside, style, link, inCell, emptyStyle) ?: continue
            found += Found(table, inside.toSet())
            used += inside
        }
        found += ruleless(lines.filter { it !in used }, style, link, inCell)
        return found
    }

    // ---- Ruled tables ----

    private class Grid(val xs: List<Float>, val ys: List<Float>, val rights: Array<BooleanArray>, val belows: Array<BooleanArray>) {
        val region = DocRect(xs.first(), ys.first(), xs.last(), ys.last())

        /**
         * The grid cells [cells], which no rule parts but which are no rectangle together, as few rectangles (row, column, rows,
         * columns): what is open from side to side in each row, and rows alike under each other as one. Each grid cell by itself cut a
         * form's line of words into as many pieces as the rows above it have columns (F989).
         */
        private fun rectangles(cells: List<Int>, cols: Int): List<IntArray> {
            val out = ArrayList<IntArray>()
            for ((r, own) in cells.groupBy { it / cols }.toSortedMap()) {
                val sorted = own.map { it % cols }.sorted()
                var from = sorted.first()
                for ((i, c) in sorted.withIndex()) {
                    if (i < sorted.lastIndex && sorted[i + 1] == c + 1 && !rights[r][c]) continue
                    val above = out.lastOrNull { it[1] == from && it[3] == c - from + 1 && it[0] + it[2] == r }
                    if (above != null && (from..c).all { !belows[r - 1][it] }) above[2]++ else out += intArrayOf(r, from, 1, c - from + 1)
                    if (i < sorted.lastIndex) from = sorted[i + 1]
                }
            }
            return out
        }

        /**
         * Every cell drawn whole, none of them merged, and no row as tall as a picture's frame: a table also while it is still
         * empty, as one the person has just put in is. (Boxes round whole columns of text are no such thing.)
         */
        private fun even(): Boolean {
            val rows = ys.size - 1; val cols = xs.size - 1
            return (0 until rows).all { r -> ys[r + 1] - ys[r] in 8f..90f && rights[r].all { it } && belows[r].all { it } } &&
                (0 until cols).all { c -> xs[c + 1] - xs[c] >= 12f }
        }

        /**
         * The table with [inside]'s runs in its cells, or null when fewer than two cells hold text: unless [emptyStyle] is given,
         * what is typed in an empty table, and its cells are [even].
         */
        fun fill(inside: List<TextLine>, style: (LineRun) -> RunStyle, link: (LineRun) -> String?, inCell: InCell, emptyStyle: RunStyle? = null): DocTable? {
            val rows = ys.size - 1
            val cols = xs.size - 1
            // Merged cells: union of grid cells across missing rules, kept only where the union is a rectangle.
            val parent = IntArray(rows * cols) { it }
            fun find(i: Int): Int { var x = i; while (parent[x] != x) x = parent[x]; return x }
            fun join(a: Int, b: Int) { parent[find(a)] = find(b) }
            for (r in 0 until rows) for (c in 0 until cols) {
                if (c < cols - 1 && !rights[r][c]) join(r * cols + c, r * cols + c + 1)
                if (r < rows - 1 && !belows[r][c]) join(r * cols + c, (r + 1) * cols + c)
            }
            val groups = (0 until rows * cols).groupBy { find(it) }.values
            val spans = ArrayList<IntArray>() // row, col, rowSpan, colSpan
            for (g in groups) {
                val rs = g.map { it / cols }; val cs = g.map { it % cols }
                val r0 = rs.min(); val r1 = rs.max(); val c0 = cs.min(); val c1 = cs.max()
                if ((r1 - r0 + 1) * (c1 - c0 + 1) == g.size) spans += intArrayOf(r0, c0, r1 - r0 + 1, c1 - c0 + 1)
                else spans += rectangles(g, cols)
            }
            val texts = HashMap<Int, MutableList<Pair<TextLine, LineRun>>>()
            // Words the page draws in one piece are cut out in one piece, so they are all one cell's (F989): with a line of a form
            // shared out among its cells, a change in one of them took the others' words away.
            val lefts = FloatArray(spans.size) { xs[spans[it][1]] }; val rightsOf = FloatArray(spans.size) { xs[spans[it][1] + spans[it][3]] }
            val tops = FloatArray(spans.size) { ys[spans[it][0]] }; val bottoms = FloatArray(spans.size) { ys[spans[it][0] + spans[it][2]] }
            for (line in inside) for (pieces in line.runs.groupBy { it.part }.values) {
                val cx = (pieces.minOf { it.left } + pieces.maxOf { it.right }) / 2f
                val cy = (pieces.minOf { it.top } + pieces.maxOf { it.bottom }) / 2f
                // (Words that stand a little outside every cell are the nearest one's, by its box: a year as large as the cell under
                // it was read into one at the other end of the table, whose middle was nearer, F972.)
                var k = -1; var least = Float.MAX_VALUE
                for (i in lefts.indices) {
                    val far = away(cx, lefts[i], rightsOf[i]) + away(cy, tops[i], bottoms[i])
                    if (far < least) { least = far; k = i; if (far == 0f) break }
                }
                if (k < 0) continue
                pieces.forEach { texts.getOrPut(k) { ArrayList() } += line to it }
            }
            if (texts.count { (_, v) -> v.any { it.second.text.isNotBlank() } } < 2 && (emptyStyle == null || !even())) return null
            /** Words that run up or down the cell (a narrow column's heading): the editor cannot lay those out, so it leaves the cell alone (F976). */
            fun turned(k: Int) = texts[k].orEmpty().any { it.second.span.turn != 0 }
            val edges = spans.indices.map { edgesOf(texts[it].orEmpty()) }
            val sameColumn = spans.indices.groupBy { spans[it][1] to spans[it][3] }.mapValues { (_, ks) -> Column(ks.associateWith { edges[it] }) }
            class Made(val cell: DocCell, val rect: DocRect, val runs: List<Pair<TextLine, LineRun>>, val edges: List<Pair<Float, Float>>, val turned: Boolean)
            val made = spans.mapIndexed { k, s ->
                val rect = DocRect(xs[s[1]], ys[s[0]], xs[s[1] + s[3]], ys[s[0] + s[2]])
                Made(cellOf(s[0], s[1], s[2], s[3], texts[k].orEmpty(), alignOf(edges[k], rect, sameColumn.getValue(s[1] to s[3]), k), style, link), rect, texts[k].orEmpty(), edges[k], turned(k))
            }.sortedWith(compareBy({ it.cell.row }, { it.cell.col }))
            // One editable block per cell (R7); ids are 0, 1, 2 … here and the extractor gives them the page's numbers.
            val filled = made.filter { it.edges.isNotEmpty() && !it.turned }
            if (filled.isEmpty() && (emptyStyle == null || made.any { it.turned })) return DocTable(0, region, 0, 0, rows, cols, made.map { it.cell }, ruled = true, colEdges = xs, rowEdges = ys)
            val cells = ArrayList<DocCell>()
            val blocks = ArrayList<TextBlock>()
            val filledOf = filled.groupBy { it.cell.col to it.cell.colSpan }
            val baselineOf = filled.groupBy { it.cell.row }.mapValues { (_, row) -> row.minOf { o -> o.runs.minOf { it.first.baseline } } }
            made.forEachIndexed { k, m ->
                if (m.turned) { cells += m.cell; return@forEachIndexed }
                // What is typed into an empty cell is set as the nearest cell of its column is, the heading last of all.
                val like = if (m.edges.isNotEmpty()) m else filledOf[m.cell.col to m.cell.colSpan].orEmpty()
                    .minByOrNull { abs(it.cell.row - m.cell.row) + if (it.cell.row == 0) rows else 0 }
                val style = (like ?: filled.firstOrNull())?.cell?.style ?: emptyStyle ?: RunStyle.PLAIN
                val side = like?.cell?.align ?: DocAlign.LEFT
                val room = if (like == null) DocRect(m.rect.left + CELL_PAD, m.rect.top, maxOf(m.rect.left + CELL_PAD + 4f, m.rect.right - CELL_PAD), m.rect.bottom)
                else roomOf(m.rect, like.edges.minOf { it.first }, like.edges.maxOf { it.second }, side)
                val beside = baselineOf[m.cell.row]
                cells += m.cell.copy(blockId = k, align = side)
                // (The layout puts an empty block's first line 0.8 of its size under its top.)
                blocks += cellBlock(k, room, m.rect, m.runs, side, style, inCell, if (beside == null) m.rect.top + CELL_PAD else beside - style.size * 0.8f)
            }
            return DocTable(0, region, 0, 0, rows, cols, cells, ruled = true, colEdges = xs, rowEdges = ys, cellBlocks = blocks)
        }
    }

    /** How far [at] is outside [from] to [to]. */
    private fun away(at: Float, from: Float, to: Float): Float = maxOf(from - at, at - to, 0f)

    private fun ruledGrids(rules: List<FixedItem.Rule>): List<Grid> {
        val hs = rules.filter { it.horizontal && it.rect.width >= 10f }
        val vs = rules.filter { !it.horizontal && it.rect.height >= 6f }
        val all = hs + vs
        if (hs.size < 2 || vs.size < 2) return emptyList()
        val parent = IntArray(all.size) { it }
        fun find(i: Int): Int { var x = i; while (parent[x] != x) x = parent[x]; return x }
        for (i in all.indices) for (j in i + 1 until all.size) {
            val a = all[i].rect; val b = all[j].rect
            val grown = DocRect(a.left - 2f, a.top - 2f, a.right + 2f, a.bottom + 2f)
            if (grown.intersects(b)) parent[find(i)] = find(j)
        }
        val out = ArrayList<Grid>()
        for (component in all.indices.groupBy { find(it) }.values) {
            val h = component.map { all[it] }.filter { it.horizontal }
            val v = component.map { all[it] }.filter { !it.horizontal }
            if (h.size < 2 || v.size < 2) continue
            val xs = clusters(v.map { it.rect.centreX } + listOf(h.minOf { it.rect.left }, h.maxOf { it.rect.right }))
            val ys = clusters(h.map { it.rect.centreY } + listOf(v.minOf { it.rect.top }, v.maxOf { it.rect.bottom }))
            if (xs.size < 3 || ys.size < 3) continue
            val rows = ys.size - 1
            val cols = xs.size - 1
            fun covered(lines: List<FixedItem.Rule>, at: Float, from: Float, to: Float, vertical: Boolean): Boolean {
                val need = (to - from) * 0.5f
                val total = lines.filter { abs((if (vertical) it.rect.centreX else it.rect.centreY) - at) <= 2.5f }.sumOf { r ->
                    val a = if (vertical) r.rect.top else r.rect.left
                    val b = if (vertical) r.rect.bottom else r.rect.right
                    maxOf(0f, minOf(b, to) - maxOf(a, from)).toDouble()
                }
                return total >= need
            }
            val rights = Array(rows) { r -> BooleanArray(cols) { c -> c == cols - 1 || covered(v, xs[c + 1], ys[r], ys[r + 1], true) } }
            val belows = Array(rows) { r -> BooleanArray(cols) { c -> r == rows - 1 || covered(h, ys[r + 1], xs[c], xs[c + 1], false) } }
            out += Grid(xs, ys, rights, belows)
        }
        return out
    }

    /** Sorted values with those within 2.5 points of each other made one. */
    private fun clusters(values: List<Float>): List<Float> {
        val sorted = values.sorted()
        val out = ArrayList<MutableList<Float>>()
        for (v in sorted) if (out.isNotEmpty() && v - out.last().last() <= 2.5f) out.last() += v else out += mutableListOf(v)
        return out.map { it.average().toFloat() }
    }

    // ---- Ruleless tables ----

    private class Row(val lines: List<TextLine>) {
        val top = lines.minOf { it.top }
        val bottom = lines.maxOf { it.bottom }
        val baseline = lines.map { it.baseline }.average().toFloat()
        val size = lines.maxOf { it.size }
    }

    private fun ruleless(lines: List<TextLine>, style: (LineRun) -> RunStyle, link: (LineRun) -> String?, inCell: InCell): List<Found> {
        val candidates = lines.filterNot { it.shaped || it.turned }.sortedBy { it.baseline }
        val rows = ArrayList<MutableList<TextLine>>()
        for (line in candidates) {
            val last = rows.lastOrNull()
            if (last != null && abs(last.first().baseline - line.baseline) <= 0.3f * line.size.coerceAtLeast(1f)) last += line else rows += mutableListOf(line)
        }
        val rowList = rows.map { Row(it.sortedBy { l -> l.left }) }
        val out = ArrayList<Found>()
        var i = 0
        while (i < rowList.size) {
            if (rowList[i].lines.size < 2) { i++; continue }
            // A run of rows: multi-phrase rows, with single-phrase rows allowed between them, each close to the last.
            var j = i + 1
            var lastMulti = i
            while (j < rowList.size) {
                val step = rowList[j].baseline - rowList[j - 1].baseline
                if (step > 2.6f * rowList[j - 1].size.coerceAtLeast(1f)) break
                if (rowList[j].lines.size >= 2) lastMulti = j
                else if (j - lastMulti > 1) break
                j++
            }
            val run = rowList.subList(i, lastMulti + 1)
            val table = if (run.count { it.lines.size >= 2 } >= 3) tableOf(run, style, link, inCell) else null
            if (table != null) {
                out += table
                i = lastMulti + 1
            } else i++
        }
        return out
    }

    private fun tableOf(rows: List<Row>, style: (LineRun) -> RunStyle, link: (LineRun) -> String?, inCell: InCell): Found? {
        val multi = rows.filter { it.lines.size >= 2 }
        // Column bands: the phrases of the multi-phrase rows, overlapping ones made one.
        val intervals = multi.flatMap { r -> r.lines.map { floatArrayOf(it.left, it.right) } }.sortedBy { it[0] }
        val bands = ArrayList<FloatArray>()
        for (iv in intervals) {
            val last = bands.lastOrNull()
            if (last != null && iv[0] < last[1] - 0.5f) last[1] = maxOf(last[1], iv[1]) else bands += floatArrayOf(iv[0], iv[1])
        }
        val k = bands.size
        if (k < 2) return null
        fun bandOf(line: TextLine): Int {
            val cx = (line.left + line.right) / 2f
            return bands.indexOfFirst { cx >= it[0] - 0.5f && cx <= it[1] + 0.5f }.takeIf { it >= 0 }
                ?: bands.indices.minBy { abs((bands[it][0] + bands[it][1]) / 2f - cx) }
        }
        // Rows whose phrases each fall in their own band.
        val clean = multi.count { r -> r.lines.map(::bandOf).toSet().size == r.lines.size }
        if (clean < multi.size * 0.75f) return null
        // Text columns read as long phrases; table cells are short.
        val lengths = List(k) { b -> multi.flatMap { r -> r.lines.filter { bandOf(it) == b }.map { it.text.length } }.sorted() }
        val medians = lengths.map { if (it.isEmpty()) 0 else it[it.size / 2] }
        val numeric = List(k) { b -> multi.flatMap { r -> r.lines.filter { bandOf(it) == b } }.let { ls -> if (ls.isEmpty()) 0f else ls.count { looksNumeric(it.text) }.toFloat() / ls.size } }
        val ok = if (k == 2) medians.all { it <= 24 } && numeric.any { it >= 0.5f }
        else medians.count { it <= 30 } >= k - 1
        if (!ok) return null
        // Rows of the table: a single phrase close under the row before continues that row's cell (wrapped text).
        val tableRows = ArrayList<MutableMap<Int, MutableList<TextLine>>>()
        var previous: Row? = null
        for (row in rows) {
            val prev = previous
            if (row.lines.size == 1 && prev != null && tableRows.isNotEmpty() && row.baseline - prev.baseline < 1.4f * prev.size) {
                tableRows.last().getOrPut(bandOf(row.lines[0])) { ArrayList() } += row.lines[0]
            } else {
                val cells = HashMap<Int, MutableList<TextLine>>()
                row.lines.forEach { cells.getOrPut(bandOf(it)) { ArrayList() } += it }
                tableRows += cells
            }
            previous = row
        }
        val colEdges = ArrayList<Float>().apply {
            add(bands.first()[0])
            for (b in 0 until k - 1) add((bands[b][1] + bands[b + 1][0]) / 2f)
            add(bands.last()[1])
        }
        val rowEdges = ArrayList<Float>()
        val rowLines = tableRows.map { m -> m.values.flatten() }
        rowEdges += rowLines.first().minOf { it.top }
        for (r in 0 until rowLines.size - 1) rowEdges += (rowLines[r].maxOf { it.bottom } + rowLines[r + 1].minOf { it.top }) / 2f
        rowEdges += rowLines.last().maxOf { it.bottom }
        val cells = ArrayList<DocCell>()
        val columns = List(k) { c -> Column(tableRows.indices.associateWith { r -> tableRows[r][c].orEmpty().map { it.left to it.right } }) }
        tableRows.forEachIndexed { r, m ->
            for (c in 0 until k) {
                val ls = m[c].orEmpty()
                val runs = ls.flatMap { l -> l.runs.map { l to it } }
                val align = alignOf(ls.map { it.left to it.right }, DocRect(bands[c][0], rowEdges[r], bands[c][1], rowEdges[r + 1]), columns[c], r)
                cells += cellOf(r, c, 1, 1, runs, align, style, link)
            }
        }
        val region = DocRect(colEdges.first(), rowEdges.first(), colEdges.last(), rowEdges.last())
        val table = DocTable(0, region, 0, 0, tableRows.size, k, cells, ruled = false, colEdges = colEdges, rowEdges = rowEdges)
        val all = rows.flatMap { it.lines }
        val sides = Strict.columns(all, multi.map { it.lines }, tableRows, bands.map { it[0] to it[1] }, ::bandOf)
            ?: return Found(table, all.toSet())
        // Sure enough of the grid: one editable block per cell (ids 0, 1, 2 … here; the extractor gives the page's numbers).
        val fallback = cells.firstOrNull { it.text.isNotBlank() }?.style ?: RunStyle.PLAIN
        val gutter = (0 until k - 1).minOf { bands[it + 1][0] - bands[it][1] }
        val keep = minOf(gutter / 2f, maxOf(4f, 0.5f * multi.maxOf { it.size }))
        val pad = minOf(CELL_PAD, gutter / 4f)
        val made = ArrayList<DocCell>()
        val blocks = ArrayList<TextBlock>()
        tableRows.forEachIndexed { r, m ->
            val rowBaseline = m.values.flatten().minOf { it.baseline }
            for (c in 0 until k) {
                val id = r * k + c
                val cell = cells[id]
                val ls = m[c].orEmpty()
                val side = sides[c]
                // The room the cell's words may take: its column, and the gutter beside it as far as the next column
                // leaves it free (to the middle when that one grows this way too).
                val left = when {
                    side != DocAlign.RIGHT || c == 0 -> bands[c][0]
                    sides[c - 1] == DocAlign.RIGHT -> minOf(bands[c][0], bands[c - 1][1] + keep)
                    else -> minOf(bands[c][0], colEdges[c] + pad)
                }
                val right = when {
                    side != DocAlign.LEFT || c == k - 1 -> bands[c][1]
                    sides[c + 1] == DocAlign.LEFT -> maxOf(bands[c][1], bands[c + 1][0] - keep)
                    else -> maxOf(bands[c][1], colEdges[c + 1] - pad)
                }
                val room = DocRect(left, rowEdges[r], right, rowEdges[r + 1])
                // A cell follows its column's side; one that does not sit on it (a heading over figures) keeps its own.
                val tolerance = Strict.tolerance(ls.maxOfOrNull { it.size } ?: fallback.size)
                val own = when {
                    ls.isEmpty() -> side
                    side == DocAlign.LEFT && abs(ls.minOf { it.left } - bands[c][0]) <= tolerance -> DocAlign.LEFT
                    side == DocAlign.RIGHT && abs(ls.maxOf { it.right } - bands[c][1]) <= tolerance -> DocAlign.RIGHT
                    side == DocAlign.CENTRE && abs((ls.minOf { it.left } + ls.maxOf { it.right }) / 2f - (bands[c][0] + bands[c][1]) / 2f) <= tolerance -> DocAlign.CENTRE
                    else -> null
                }
                val style = (cell.takeIf { it.text.isNotBlank() } ?: cells.filter { it.col == c && it.text.isNotBlank() }.minByOrNull { abs(it.row - r) + if (it.row == 0) tableRows.size else 0 })?.style ?: fallback
                made += cell.copy(blockId = id)
                blocks += cellBlock(
                    id, if (own == null) room.copy(left = bands[c][0], right = maxOf(room.right, bands[c][1])) else room, DocRect(colEdges[c], rowEdges[r], colEdges[c + 1], rowEdges[r + 1]),
                    ls.flatMap { l -> l.runs.map { l to it } },
                    own ?: DocAlign.LEFT, style, inCell, rowBaseline - style.size * 0.8f
                )
            }
        }
        return Found(table.copy(cells = made, cellBlocks = blocks), all.toSet())
    }

    /**
     * The stricter test a ruleless table passes before its cells become editable: a wrong guess here would cut a
     * paragraph, a list or a form into cells that no longer flow, so every doubt leaves the text as it was.
     */
    internal object Strict {
        private val LIST_MARK = Regex("^(\\(?\\d{1,3}[.)]|\\(?[a-zA-Z][.)]|\\(?[ivxIVX]{1,4}[.)]|[•◦▪■□●○‣⁃*·✓✔➢➤–—-])$")

        /** How far apart two edges may be and still line up, for letters [size] high. */
        fun tolerance(size: Float) = maxOf(1.5f, 0.12f * size)

        /**
         * The side each column's cells line up on, or null when the table is not sure enough. [all]: every phrase of
         * the table; [multi]: the rows of two phrases or more; [rows]: the table's rows, column to phrases; [bands]:
         * each column's left and right.
         */
        fun columns(
            all: List<TextLine>, multi: List<List<TextLine>>, rows: List<Map<Int, List<TextLine>>>, bands: List<Pair<Float, Float>>, bandOf: (TextLine) -> Int
        ): List<DocAlign>? {
            val k = bands.size
            val size = all.map { it.size }.sorted()[all.size / 2].coerceAtLeast(1f)
            val tol = tolerance(size)
            // Three rows and two columns at least, of words that are on the page (hidden OCR words belong to a scan).
            if (k < 2 || rows.count { r -> r.values.count { it.isNotEmpty() } >= 2 } < 3 || all.any { it.invisible }) return null
            // Every phrase inside its own column, one to a column in each row.
            if (all.any { l -> val b = bands[bandOf(l)]; l.left < b.first - 1f || l.right > b.second + 1f }) return null
            if (multi.any { r -> r.map(bandOf).toSet().size != r.size }) return null
            // Clear gutters.
            if ((0 until k - 1).any { bands[it + 1].first - bands[it].second < maxOf(6f, 0.8f * size) }) return null
            val cells = List(k) { c -> rows.mapNotNull { r -> r[c]?.takeIf { it.isNotEmpty() } } }
            if (cells.count { it.size >= 3 } < 2) return null
            // Each column's cells line up on one side: all of them, or all but one (a heading) of four or more.
            fun lined(values: List<Float>, at: Float): Boolean {
                val on = values.count { abs(it - at) <= tol }
                return on == values.size || (values.size >= 4 && on >= values.size - 1)
            }
            val sides = cells.mapIndexed { c, column ->
                val lefts = column.map { ls -> ls.minOf { it.left } }
                val rights = column.map { ls -> ls.maxOf { it.right } }
                val left = lined(lefts, bands[c].first)
                val right = lined(rights, bands[c].second)
                val middle = (bands[c].first + bands[c].second) / 2f
                when {
                    left -> DocAlign.LEFT
                    right -> DocAlign.RIGHT
                    lined(lefts.zip(rights) { a, b -> (a + b) / 2f }, middle) -> DocAlign.CENTRE
                    else -> return null
                }
            }
            val texts = cells.map { column -> column.map { ls -> ls.sortedBy { it.baseline }.joinToString(" ") { it.text.trim() } } }
            // A form: labels that end in a colon, or "label: value" pairs.
            if (texts.any { column -> column.count { t -> t.endsWith(":") || Regex("^[^:]{1,30}:\\s+\\S").containsMatchIn(t) } * 2 >= column.size }) return null
            // A list: its marks in the first column.
            val marks = texts[0].count { LIST_MARK.matches(it) }
            if (marks * 2 >= texts[0].size && (k == 2 || texts[0].none { t -> t.any(Char::isDigit) })) return null
            // Prose set in columns: lines that fill their column, in two columns or more.
            val prose = (0 until k).count { c ->
                val lines = all.filter { bandOf(it) == c }
                val width = bands[c].second - bands[c].first
                lines.size >= 4 && lines.map { it.text.length }.sorted()[lines.size / 2] >= 20 && lines.count { it.right - it.left >= 0.85f * width } * 10 >= lines.size * 6
            }
            if (prose >= 2) return null
            // Two columns alone are a table only as names and figures: the figures end on one line and start on several
            // (a form's values, an address beside a date or two short columns of words start on one line instead).
            if (k == 2) {
                val body = if (texts[1].size >= 4 && !looksNumeric(texts[1][0])) texts[1].drop(1) else texts[1]
                if (body.count(::looksNumeric) * 4 < body.size * 3 || sides[1] != DocAlign.RIGHT) return null
            }
            return sides
        }
    }

    /** Amounts, counts, percentages and dates: what a table's figures column holds. */
    internal fun looksNumeric(text: String): Boolean {
        val t = text.trim().replace(Regex("^(₹|Rs\\.?|INR|\\$|£|€)\\s*"), "").trimEnd('%')
        return t.isNotEmpty() && t.count { it.isDigit() } * 2 >= t.count { !it.isWhitespace() }
    }

    /** Where the lines of a cell's [runs] start and end. */
    private fun edgesOf(runs: List<Pair<TextLine, LineRun>>): List<Pair<Float, Float>> =
        runs.filter { it.second.text.isNotBlank() }.groupBy { it.first }.values.map { rs -> rs.minOf { it.second.left } to rs.maxOf { it.second.right } }

    /** Where the lines of each cell of a column start and end, by the cell's key. */
    private class Column(val cells: Map<Int, List<Pair<Float, Float>>>)

    /**
     * The side the lines [own] of the cell at [rect] are set to: the one they share with each other or with the lines of the other cells
     * (all but [key]) of its [column] (amounts end on one line, however far from the rule), else the one they are near. A changed amount used to
     * go to the left of its cell when it stood more than 4 points from the rule at its right (F899).
     */
    private fun alignOf(own: List<Pair<Float, Float>>, rect: DocRect, column: Column, key: Int): DocAlign {
        if (own.isEmpty()) return DocAlign.LEFT
        val votes = IntArray(3)
        fun compare(a: Pair<Float, Float>, b: Pair<Float, Float>, weight: Int) {
            // As wide as each other they share every side or none.
            if (abs(a.second - a.first - b.second + b.first) < 2f) return
            if (abs(a.first - b.first) < 0.75f) votes[0] += weight
            if (abs(a.second - b.second) < 0.75f) votes[1] += weight
            if (abs(a.first + a.second - b.first - b.second) < 1.5f) votes[2] += weight
        }
        own.forEachIndexed { i, a ->
            for (j in i + 1 until own.size) compare(a, own[j], 3)
            for ((other, lines) in column.cells) if (other != key) for (b in lines) compare(a, b, 1)
        }
        // Lines set to the right all end at one place, and those set to the middle have one middle. The short last line of a justified cell
        // does neither: its first lines ended at the edge, and it was moved there too (F985).
        val ends = own.maxOf { it.second } - own.minOf { it.second } <= 1.5f
        val middles = own.map { (it.first + it.second) / 2f }
        val middle = middles.max() - middles.min() <= 2f
        if (!ends) votes[1] = 0
        if (!middle) votes[2] = 0
        val most = votes.max()
        if (most > 0 && votes.count { it == most } == 1) return listOf(DocAlign.LEFT, DocAlign.RIGHT, DocAlign.CENTRE)[votes.indexOf(most)]
        val before = own.minOf { it.first } - rect.left
        val after = rect.right - own.maxOf { it.second }
        return when {
            middle && abs(before - after) < 4f && before > 6f -> DocAlign.CENTRE
            ends && before > 8f && (after < 4f || after <= 10f && before > 3f * after) -> DocAlign.RIGHT
            else -> DocAlign.LEFT
        }
    }

    /** The room the words of the ruled cell at [rect] may take, now from [left] to [right]: as far inside its rules as they are. */
    private fun roomOf(rect: DocRect, left: Float, right: Float, side: DocAlign): DocRect {
        val from = minOf(rect.left + CELL_PAD, left)
        return when (side) {
            DocAlign.RIGHT -> rect.copy(left = from, right = right)
            DocAlign.CENTRE -> {
                val middle = (left + right) / 2f
                val half = maxOf((right - left) / 2f, minOf(middle - rect.left, rect.right - middle) - CELL_PAD)
                rect.copy(left = middle - half, right = middle + half)
            }
            else -> rect.copy(left = from, right = maxOf(rect.right - ((left - rect.left).takeIf { it in CELL_PAD..12f } ?: CELL_PAD), right))
        }
    }

    private fun cellOf(
        row: Int, col: Int, rowSpan: Int, colSpan: Int, runs: List<Pair<TextLine, LineRun>>, align: DocAlign,
        style: (LineRun) -> RunStyle, link: (LineRun) -> String?
    ): DocCell {
        val sorted = runs.sortedWith(compareBy({ it.first.baseline }, { it.second.left }))
        val text = StringBuilder()
        var lastLine: TextLine? = null
        for ((line, run) in sorted) {
            if (text.isNotEmpty()) text.append(if (line !== lastLine) (if (lastLine != null && line.baseline - lastLine.baseline > 0.1f) " " else " ") else if (run.spaceBefore) " " else "")
            text.append(run.text)
            lastLine = line
        }
        val first = sorted.firstOrNull { it.second.text.isNotBlank() }?.second
        return DocCell(
            row, col, rowSpan, colSpan, text.toString().trim(), first?.let(style) ?: RunStyle.PLAIN, align,
            sorted.firstNotNullOfOrNull { link(it.second) }
        )
    }

    /** Cell padding the editor and the save keep where the cell's own words don't show it: text starts this far inside the rules. */
    const val CELL_PAD = 3f

    /**
     * The editable block of a cell: its words in the paragraphs they make in [room], the space they may take, set to [side]
     * (F899). [cell] is the whole of it, up to its rules. [top]: where the first line of an empty cell starts, and [emptyStyle]
     * what is typed there is set in.
     */
    private fun cellBlock(
        id: Int, room: DocRect, cell: DocRect, runs: List<Pair<TextLine, LineRun>>, side: DocAlign, emptyStyle: RunStyle, inCell: InCell, top: Float
    ): TextBlock {
        val lines = runs.filter { it.second.text.isNotBlank() }.groupBy { it.first }
            .map { (line, rs) -> TextLine(line.page, rs.map { it.second }.sortedBy { it.left }, line.baseline) }.sortedWith(compareBy({ it.baseline }, { it.left }))
        if (lines.isEmpty()) {
            val region = DocRect(room.left, top, room.right, top + emptyStyle.size * 1.2f)
            return TextBlock(id, region, 0, 0, listOf(DocParagraph(listOf(DocRun("", emptyStyle)), region, side)), BlockKind.CELL, band = room)
        }
        val region = DocRect(lines.minOf { it.left }, lines.minOf { it.top }, lines.maxOf { it.right }, lines.maxOf { it.bottom })
        val paragraphs = inCell.paragraphs(lines, room, side)
        return TextBlock(
            id, region, 0, 0, paragraphs, BlockKind.CELL, sourceSpans = lines.flatMap { l -> l.runs.map { it.span.index } }.distinct().sorted(),
            band = room, baseline = paragraphs.first().baseline, lastBaseline = paragraphs.last().lastBaseline,
            spareLeft = (room.left - cell.left - 1f).coerceAtLeast(0f), spareRight = (cell.right - room.right - 1f).coerceAtLeast(0f)
        )
    }
}
