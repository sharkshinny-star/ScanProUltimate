package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.PdfTextEditor.LineRun
import com.example.scanpro.imaging.PdfTextEditor.TextLine
import kotlin.math.abs

/**
 * Tables on a page (pulled forward from the plan's R7 for PDF to Word and Excel):
 * - ruled: horizontal and vertical rules that touch form a grid; a missing rule between two grid cells merges them;
 * - ruleless: three or more rows of phrases that line up in the same columns, short enough not to be text columns.
 */
internal object DocTables {
    data class Found(val table: DocTable, val lines: Set<TextLine>)

    /** [style] gives a run's style (with underline and link already worked out). */
    fun detect(lines: List<TextLine>, rules: List<FixedItem.Rule>, style: (LineRun) -> RunStyle, link: (LineRun) -> String?): List<Found> {
        val found = ArrayList<Found>()
        val used = HashSet<TextLine>()
        for (grid in ruledGrids(rules)) {
            val inside = lines.filter { it !in used && grid.region.contains((it.left + it.right) / 2f, (it.top + it.bottom) / 2f, 1f) }
            val table = grid.fill(inside, style, link) ?: continue
            found += Found(table, inside.toSet())
            used += inside
        }
        found += ruleless(lines.filter { it !in used }, style, link)
        return found
    }

    // ---- Ruled tables ----

    private class Grid(val xs: List<Float>, val ys: List<Float>, val rights: Array<BooleanArray>, val belows: Array<BooleanArray>) {
        val region = DocRect(xs.first(), ys.first(), xs.last(), ys.last())

        /** The table with [inside]'s runs in its cells, or null when fewer than two cells hold text. */
        fun fill(inside: List<TextLine>, style: (LineRun) -> RunStyle, link: (LineRun) -> String?): DocTable? {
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
                else g.forEach { spans += intArrayOf(it / cols, it % cols, 1, 1) }
            }
            val texts = HashMap<Int, MutableList<Pair<TextLine, LineRun>>>()
            for (line in inside) for (run in line.runs) {
                val cx = (run.left + run.right) / 2f
                val cy = (run.top + run.bottom) / 2f
                val k = spans.indexOfFirst { s -> cx >= xs[s[1]] && cx <= xs[s[1] + s[3]] && cy >= ys[s[0]] && cy <= ys[s[0] + s[2]] }
                    .takeIf { it >= 0 } ?: spans.indices.minByOrNull { k ->
                        val s = spans[k]
                        abs((xs[s[1]] + xs[s[1] + s[3]]) / 2f - cx) + abs((ys[s[0]] + ys[s[0] + s[2]]) / 2f - cy)
                    } ?: continue
                texts.getOrPut(k) { ArrayList() } += line to run
            }
            if (texts.count { (_, v) -> v.any { it.second.text.isNotBlank() } } < 2) return null
            val made = spans.mapIndexed { k, s ->
                val runs = texts[k].orEmpty()
                val cellRect = DocRect(xs[s[1]], ys[s[0]], xs[s[1] + s[3]], ys[s[0] + s[2]])
                Triple(cellOf(s[0], s[1], s[2], s[3], runs, cellRect, style, link), cellRect, runs)
            }.sortedWith(compareBy({ it.first.row }, { it.first.col }))
            // One editable block per cell (R7); ids are 0, 1, 2 … here and the extractor gives them the page's numbers.
            val fallback = made.firstOrNull { it.first.text.isNotBlank() }?.first?.style ?: RunStyle.PLAIN
            val cells = ArrayList<DocCell>()
            val blocks = ArrayList<TextBlock>()
            made.forEachIndexed { k, (cell, rect, runs) ->
                val colStyle = made.firstOrNull { it.first.col == cell.col && it.first.text.isNotBlank() }?.first?.style ?: fallback
                cells += cell.copy(blockId = k)
                blocks += cellBlock(k, rect, runs, cell, colStyle, style, link)
            }
            return DocTable(0, region, 0, 0, rows, cols, cells, ruled = true, colEdges = xs, rowEdges = ys, cellBlocks = blocks)
        }
    }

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

    private fun ruleless(lines: List<TextLine>, style: (LineRun) -> RunStyle, link: (LineRun) -> String?): List<Found> {
        val candidates = lines.filterNot { it.shaped }.sortedBy { it.baseline }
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
            val table = if (run.count { it.lines.size >= 2 } >= 3) tableOf(run, style, link) else null
            if (table != null) {
                out += table
                i = lastMulti + 1
            } else i++
        }
        return out
    }

    private fun tableOf(rows: List<Row>, style: (LineRun) -> RunStyle, link: (LineRun) -> String?): Found? {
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
        tableRows.forEachIndexed { r, m ->
            for (c in 0 until k) {
                val ls = m[c].orEmpty()
                val runs = ls.flatMap { l -> l.runs.map { l to it } }
                cells += cellOf(r, c, 1, 1, runs, DocRect(bands[c][0], rowEdges[r], bands[c][1], rowEdges[r + 1]), style, link)
            }
        }
        val region = DocRect(colEdges.first(), rowEdges.first(), colEdges.last(), rowEdges.last())
        val table = DocTable(0, region, 0, 0, tableRows.size, k, cells, ruled = false, colEdges = colEdges, rowEdges = rowEdges)
        return Found(table, rows.flatMap { it.lines }.toSet())
    }

    /** Amounts, counts, percentages and dates: what a table's figures column holds. */
    internal fun looksNumeric(text: String): Boolean {
        val t = text.trim().replace(Regex("^(₹|Rs\\.?|INR|\\$|£|€)\\s*"), "").trimEnd('%')
        return t.isNotEmpty() && t.count { it.isDigit() } * 2 >= t.count { !it.isWhitespace() }
    }

    private fun cellOf(
        row: Int, col: Int, rowSpan: Int, colSpan: Int, runs: List<Pair<TextLine, LineRun>>, rect: DocRect,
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
        val first = sorted.firstOrNull()?.second
        val left = sorted.minOfOrNull { it.second.left }
        val right = sorted.maxOfOrNull { it.second.right }
        val align = when {
            left == null || right == null -> DocAlign.LEFT
            abs((left + right) / 2f - rect.centreX) < 2f && left - rect.left > 6f -> DocAlign.CENTRE
            rect.right - right < 4f && left - rect.left > 8f -> DocAlign.RIGHT
            else -> DocAlign.LEFT
        }
        return DocCell(
            row, col, rowSpan, colSpan, text.toString().trim(), first?.let(style) ?: RunStyle.PLAIN, align,
            sorted.firstNotNullOfOrNull { link(it.second) }
        )
    }

    /** Cell padding the editor and the save keep: text starts this far inside the rules. */
    const val CELL_PAD = 3f

    /** The editable block of a cell: its words as one paragraph (wrapped to the cell by the layout), each run in its own style. */
    private fun cellBlock(
        id: Int, rect: DocRect, runs: List<Pair<TextLine, LineRun>>, cell: DocCell, emptyStyle: RunStyle,
        style: (LineRun) -> RunStyle, link: (LineRun) -> String?
    ): TextBlock {
        val inner = DocRect(rect.left + CELL_PAD, rect.top, maxOf(rect.left + CELL_PAD + 4f, rect.right - CELL_PAD), rect.bottom)
        val sorted = runs.filter { it.second.text.isNotBlank() }.sortedWith(compareBy({ it.first.baseline }, { it.second.left }))
        if (sorted.isEmpty()) {
            val top = rect.top + CELL_PAD
            val region = DocRect(inner.left, top, inner.right, top + emptyStyle.size * 1.2f)
            val para = DocParagraph(listOf(DocRun("", emptyStyle)), region, cell.align)
            return TextBlock(id, region, 0, 0, listOf(para), BlockKind.CELL, band = inner)
        }
        val out = ArrayList<DocRun>()
        var lastLine: TextLine? = null
        for ((line, run) in sorted) {
            val sep = if (lastLine == null) "" else if (line !== lastLine) " " else if (run.spaceBefore) " " else ""
            val st = style(run)
            val lk = link(run)
            val text = sep + run.text
            val prev = out.lastOrNull()
            if (prev != null && prev.style == st && prev.link == lk) out[out.lastIndex] = prev.copy(text = prev.text + text) else out += DocRun(text, st, lk)
            lastLine = line
        }
        val baselines = sorted.map { it.first.baseline }.distinct().sorted()
        val size = out.first().style.size.coerceAtLeast(1f)
        val spacing = if (baselines.size > 1) ((baselines.last() - baselines.first()) / (baselines.size - 1) / size).coerceIn(0.8f, 4f) else 1.2f
        val region = DocRect(sorted.minOf { it.second.left }, sorted.minOf { it.second.top }, sorted.maxOf { it.second.right }, sorted.maxOf { it.second.bottom })
        val para = DocParagraph(
            out, region, cell.align, lineSpacing = spacing, lineCount = baselines.size, baseline = baselines.first(), lastBaseline = baselines.last()
        )
        return TextBlock(
            id, region, 0, 0, listOf(para), BlockKind.CELL, sourceSpans = sorted.map { it.second.span.index }.distinct().sorted(),
            band = inner, baseline = baselines.first(), lastBaseline = baselines.last()
        )
    }
}
