package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.PdfTextEditor.LineRun
import com.example.scanpro.imaging.PdfTextEditor.ListStyle
import com.example.scanpro.imaging.PdfTextEditor.TextLine
import com.example.scanpro.model.OcrWord
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Builds the [DocModel] of a PDF (plan §2, round R1): lines from [PdfTextEditor.lines] (one per baseline phrase),
 * fixed items from [FixedItemScanner], tables from [DocTables], then columns by recursive XY-cut, paragraphs with
 * indents, lists and alignment, headings by size against the body text, and running headers and footers.
 */
internal object DocExtractor {
    data class Options(
        /** Read image files too (for writers that embed them). */
        val withImageData: Boolean = false,
        val detectTables: Boolean = true,
        /** Translate PDF: a form's labels and values each in their own place ([DocForms]); tables only where their columns are sure. */
        val formCells: Boolean = false
    )

    /** What one page gives before the cross-page passes. */
    internal class Raw(
        val index: Int, val width: Float, val height: Float, val rotation: Int, val lines: List<TextLine>, val fixed: List<FixedItem>,
        val images: List<DocImage> = emptyList()
    )

    fun extract(doc: PDDocument, options: Options = Options()): DocModel =
        build((0 until doc.numberOfPages).map { raw(doc, it, options) }, options)

    /** One page alone (headers and footers need the other pages, so only page numbers are found as such). */
    fun extractPage(doc: PDDocument, pageIndex: Int, options: Options = Options()): DocPage = build(listOf(raw(doc, pageIndex, options)), options).pages.single()

    internal fun raw(doc: PDDocument, pageIndex: Int, options: Options): Raw {
        val page = doc.getPage(pageIndex)
        val rotation = ((page.rotation % 360) + 360) % 360
        val box = page.cropBox
        val (w, h) = if (rotation == 90 || rotation == 270) box.height to box.width else box.width to box.height
        val lines = runCatching { PdfTextEditor.lines(doc, pageIndex) }.getOrDefault(emptyList()).filter { it.text.isNotBlank() }
        val fixed = FixedItemScanner.scan(doc, pageIndex, options.withImageData)
        val images = runCatching { DocImages.scan(doc, pageIndex) }.getOrDefault(emptyList())
        return Raw(pageIndex, w, h, rotation, lines.map { onWords(refine(it, fixed)) }, fixed, images)
    }

    /**
     * [line] on the baseline its words stand on: a bullet in a larger size or drawn a little higher or lower is on the
     * same line, but must not move it.
     */
    private fun onWords(line: TextLine): TextLine {
        if (line.runs.size < 2) return line
        val size = line.size
        val words = line.runs.filter { it.span.fontSize == size && !MARK_ALONE.matches(it.text.trim()) }.ifEmpty { return line }
        return line.copy(baseline = words.map { it.baseline }.average().toFloat())
    }

    /**
     * [line] with any run that a link or a thin rule covers only in part cut at its words, so the link and the underline
     * land on the right words (one span often holds a sentence and the address in it). Word edges are estimated from
     * the run's width shared out by letters.
     */
    private fun refine(line: TextLine, fixed: List<FixedItem>): TextLine {
        val marks = fixed.filter { it is FixedItem.Link || (it is FixedItem.Rule && it.horizontal && it.rect.height <= 1.8f) }.map { it.rect }
        if (marks.isEmpty()) return line
        var changed = false
        val runs = line.runs.flatMap { run ->
            val width = run.right - run.left
            val partial = marks.any { m ->
                val overlap = minOf(m.right, run.right) - maxOf(m.left, run.left)
                m.bottom >= run.top - 1f && m.top <= run.bottom + 2f && overlap > 0.5f && overlap < width * 0.9f
            }
            val words = run.text.split(' ')
            if (!partial || words.size < 2 || width <= 0f) return@flatMap listOf(run)
            changed = true
            val perChar = width / run.text.length
            var x = run.left
            words.mapIndexedNotNull { i, w ->
                val left = x
                x += (w.length + 1) * perChar
                if (w.isEmpty()) null else LineRun(w, left, run.top, left + w.length * perChar, run.bottom, run.span, spaceBefore = if (i == 0) run.spaceBefore else true)
            }
        }
        return if (changed) TextLine(line.page, runs, line.baseline) else line
    }

    /** A page read by OCR: [words] are fractions of the page, as [OcrWord] holds them. */
    internal fun rawFromWords(index: Int, width: Float, height: Float, words: List<OcrWord>): Raw {
        val pieces = words.filter { it.text.isNotBlank() }.mapIndexed { i, w ->
            val top = w.top * height
            val bottom = w.bottom * height
            // The word's box is its letters' height: about 0.75 of the font size for mixed-case text.
            val size = ((bottom - top) / 0.95f).coerceIn(4f, 72f)
            val span = PdfTextEditor.Span(index, i, w.text, w.left * width, top, w.right * width, bottom, "", size, bold = false, italic = false, colour = 0)
            LineRun(w.text, w.left * width, top, w.right * width, bottom + 0.0f, span)
        }
        return Raw(index, width, height, 0, PdfTextEditor.joinLines(index, pieces, 1.2f), emptyList())
    }

    /** A page known only as text (OCR without word boxes): one line per text line, a blank line between paragraphs. */
    internal fun rawFromText(index: Int, width: Float, height: Float, text: String): Raw {
        val size = 11f
        var top = 72f
        val pieces = ArrayList<LineRun>()
        var n = 0
        var blank = false
        for (line in text.lines()) {
            if (line.isBlank()) { blank = true; continue }
            if (blank) top += size
            blank = false
            val t = line.trim()
            val right = 72f + t.length * size * 0.5f
            val span = PdfTextEditor.Span(index, n++, t, 72f, top, right, top + size * 1.15f, "", size, bold = false, italic = false, colour = 0)
            pieces += LineRun(t, 72f, top, right, top + size * 1.15f, span)
            top += size * 1.2f
        }
        return Raw(index, width, height, 0, PdfTextEditor.joinLines(index, pieces), emptyList())
    }

    internal fun build(raws: List<Raw>, options: Options = Options()): DocModel {
        val bodySize = bodySize(raws.flatMap { it.lines })
        val running = runningLines(raws)
        return DocModel(raws.map { page(it, bodySize, running, options) })
    }

    /** The size most letters are set in. */
    private fun bodySize(lines: List<TextLine>): Float =
        lines.filterNot { it.invisible }.ifEmpty { lines }
            .groupBy { (it.size * 2).roundToInt() / 2f }
            .maxByOrNull { (_, ls) -> ls.sumOf { it.text.length } }?.key ?: 11f

    // ---- Headers and footers (plan §2, step 6) ----

    private val PAGE_NUMBER = Regex("^(page\\s*)?[-–—(\\[]?\\s*\\d{1,4}\\s*[-–—)\\]]?(\\s*(of|/)\\s*\\d{1,4})?$", RegexOption.IGNORE_CASE)

    private fun normalised(text: String) = text.lowercase().replace(Regex("\\d+"), "#").replace(Regex("\\s+"), " ").trim()

    /** Lines in the top or bottom 8 % that repeat on 60 % of pages or more, or that are page numbers. */
    private fun runningLines(raws: List<Raw>): Set<TextLine> {
        fun inBand(raw: Raw, line: TextLine) = line.bottom <= raw.height * 0.08f || line.top >= raw.height * 0.92f
        val counts = HashMap<String, Int>()
        for (raw in raws) raw.lines.filter { inBand(raw, it) && !it.invisible }.map { normalised(it.text) }.toSet().forEach { counts[it] = (counts[it] ?: 0) + 1 }
        val out = HashSet<TextLine>()
        for (raw in raws) for (line in raw.lines) {
            if (line.invisible || !inBand(raw, line)) continue
            val repeated = raws.size >= 2 && (counts[normalised(line.text)] ?: 0) >= maxOf(2, (raws.size * 0.6f).let { kotlin.math.ceil(it).toInt() })
            if (repeated || PAGE_NUMBER.matches(line.text.trim())) out += line
        }
        return out
    }

    // ---- One page ----

    private fun page(raw: Raw, bodySize: Float, running: Set<TextLine>, options: Options): DocPage {
        val rules = raw.fixed.filterIsInstance<FixedItem.Rule>()
        val links = raw.fixed.filterIsInstance<FixedItem.Link>().filter { !it.uri.isNullOrBlank() }
        val decoration = HashSet<FixedItem.Rule>()
        val styles = HashMap<LineRun, RunStyle>()
        val lineOf = HashMap<LineRun, TextLine>()
        raw.lines.forEach { l -> l.runs.forEach { lineOf[it] = l } }
        // How far the words on a baseline reach: a line much longer than that is a heading's rule, not an underline.
        val reach = HashMap<TextLine, Pair<Float, Float>>()
        fun reachOf(line: TextLine) = reach.getOrPut(line) {
            val row = raw.lines.filter { abs(it.baseline - line.baseline) <= 0.3f * line.size }
            row.minOf { it.left } to row.maxOf { it.right }
        }
        fun styleOf(run: LineRun): RunStyle = styles.getOrPut(run) {
            val line = lineOf[run]
            val baseline = line?.baseline ?: (run.bottom - 0.25f * run.span.fontSize)
            val size = run.span.fontSize.coerceAtLeast(1f)
            var underline = false
            var strike = false
            for (rule in rules) {
                if (!rule.horizontal || rule.rect.height > 1.8f) continue
                val overlap = minOf(rule.rect.right, run.right) - maxOf(rule.rect.left, run.left)
                if (overlap < (run.right - run.left) * 0.7f) continue
                if (line != null && reachOf(line).let { (l, r) -> rule.rect.left < l - size || rule.rect.right > r + size }) continue
                val y = rule.rect.centreY
                if (y >= baseline - 0.5f && y <= baseline + 0.3f * size) { underline = true; decoration += rule }
                else if (abs(y - (baseline - 0.3f * size)) <= 0.15f * size) { strike = true; decoration += rule }
            }
            val script = when {
                line != null && size < line.size * 0.8f && baseline < line.baseline - 0.2f * line.size -> PdfTextEditor.Script.SUPER
                else -> PdfTextEditor.Script.NONE
            }
            RunStyle(
                fontRef = run.span.fontName, family = familyOf(run.span.fontName), size = size, bold = run.span.bold, italic = run.span.italic,
                colour = run.span.colour and 0xFFFFFF, underline = underline, strike = strike, script = script
            )
        }
        fun linkOf(run: LineRun): String? = links.firstOrNull { it.rect.contains((run.left + run.right) / 2f, (run.top + run.bottom) / 2f, 1.5f) }?.uri
        // Work out decorations first so table grids never take an underline for a rule.
        raw.lines.forEach { l -> l.runs.forEach { styleOf(it) } }

        val headerFooter = raw.lines.filter { it in running }
        val shaped = raw.lines.filter { it.shaped && it !in running }
        var body = raw.lines.filter { it !in running && !it.shaped }

        val tables = (if (options.detectTables) DocTables.detect(body, rules.filter { it !in decoration }, ::styleOf, ::linkOf) else emptyList())
            .filter { !options.formCells || it.table.cellBlocks.isNotEmpty() }
        val tableLines = tables.flatMap { it.lines }.toSet()
        val tableLinesOf = tables.associate { it.table to it.lines.toList() }
        body = attachMarkers(body.filter { it !in tableLines })
        val forms = if (!options.formCells) emptyList() else
            DocForms.cells(body, rules.filter { it !in decoration }, tables.map { it.table.region } + shaped.map { it.rectOf() } + headerFooter.map { it.rectOf() }, raw.width).orEmpty()
        if (forms.isNotEmpty()) {
            val inForms = forms.flatMap { c -> c.lines.flatMap { it.runs } }.map { it.span.index to it.left }.toSet()
            body = body.filter { l -> l.runs.none { (it.span.index to it.left) in inForms } }
        }
        val dots = raw.fixed.filterIsInstance<FixedItem.Dot>().map { it.rect }

        val items = body.map { Item.Line(it) } + tables.map { Item.Table(it.table) } + shaped.map { Item.Shaped(it) }
        val textExtent = if (items.isEmpty()) DocRect(0f, 0f, raw.width, raw.height) else DocRect.around(items.map { it.rect })
        val leaves = ArrayList<Leaf>()
        cut(items, textExtent, 0, leaves, bodySize)

        val blocks = ArrayList<DocBlock>()
        var id = 0
        val tops = headerFooter.filter { it.bottom <= raw.height * 0.5f }
        val bottoms = headerFooter - tops.toSet()
        fun runningBlock(ls: List<TextLine>, atTop: Boolean) {
            if (ls.isEmpty()) return
            val rows = ls.groupBy { (it.baseline * 2).roundToInt() }.values.map { same ->
                val sorted = same.sortedBy { it.left }
                val joined = joinSameBaseline(sorted)
                val para = paragraphOf(listOf(joined), DocRect(0f, 0f, raw.width, raw.height), ::styleOf, ::linkOf).copy(baseline = joined.baseline, lastBaseline = joined.baseline)
                val centre = (joined.left + joined.right) / 2f
                para.copy(align = when {
                    abs(centre - raw.width / 2f) < raw.width * 0.06f -> DocAlign.CENTRE
                    joined.left > raw.width * 0.5f -> DocAlign.RIGHT
                    else -> DocAlign.LEFT
                })
            }
            val sorted = ls.sortedBy { it.baseline }
            val inOrder = rows.sortedBy { it.baseline }
            val paragraphs = inOrder.mapIndexed { i, p -> if (i == 0) p else p.copy(gapBefore = p.baseline - inOrder[i - 1].baseline) }
            blocks += TextBlock(
                id++, DocRect.around(ls.map { it.rectOf() }), 0, 0, paragraphs, BlockKind.HEADER_FOOTER, atTop = atTop,
                sourceSpans = spansOf(ls), band = DocRect(0f, 0f, raw.width, raw.height), baseline = sorted.first().baseline, lastBaseline = sorted.last().baseline
            )
        }
        runningBlock(tops, true)
        for (leaf in leaves) {
            // Lines between tables and shaped blocks make text blocks, in top-to-bottom order within the leaf.
            val sorted = leaf.items.sortedBy { it.rect.top }
            var pending = ArrayList<TextLine>()
            fun flush() {
                if (pending.isEmpty()) return
                val paragraphs = paragraphs(pending, leaf.band, ::styleOf, ::linkOf, bodySize, leaf.fitRight, dots)
                val kind = if (pending.all { it.invisible }) BlockKind.OCR else BlockKind.BODY
                blocks += TextBlock(
                    id++, DocRect.around(pending.map { it.rectOf() }), leaf.column, 0, paragraphs, kind,
                    sourceSpans = spansOf(pending), band = leaf.band, baseline = pending.minOf { it.baseline }, lastBaseline = pending.maxOf { it.baseline }
                )
                pending = ArrayList()
            }
            for (item in sorted) when (item) {
                is Item.Line -> pending += item.line
                is Item.Table -> {
                    flush()
                    val tid = id++
                    val base = id
                    id += item.table.cellBlocks.size
                    blocks += item.table.copy(
                        id = tid, column = leaf.column, sourceSpans = spansOf(tableLinesOf[item.table].orEmpty()), band = leaf.band,
                        cells = item.table.cells.map { it.copy(blockId = if (it.blockId >= 0) base + it.blockId else -1) },
                        cellBlocks = item.table.cellBlocks.map { it.copy(id = base + it.id, column = leaf.column) }
                    )
                }
                is Item.Shaped -> {
                    flush()
                    val para = paragraphOf(listOf(item.line), leaf.band, ::styleOf, ::linkOf).let { p ->
                        // Rows of shaped words come as one span with line breaks.
                        p.copy(runs = p.runs.map { r -> r.copy(text = r.text.replace('\n', ' ')) })
                    }
                    blocks += TextBlock(
                        id++, item.rect, leaf.column, 0, listOf(para.copy(baseline = item.line.baseline, lastBaseline = item.line.baseline)), BlockKind.SHAPED,
                        sourceSpans = spansOf(listOf(item.line)), band = leaf.band, baseline = item.line.baseline, lastBaseline = item.line.baseline
                    )
                }
            }
            flush()
        }
        runningBlock(bottoms, false)
        val cells = forms.map { c ->
            val p = paragraphOf(c.lines, c.room, ::styleOf, ::linkOf)
            val para = if (p.list != PdfTextEditor.ListStyle.NONE) p else p.copy(align = if (c.centred) DocAlign.CENTRE else DocAlign.LEFT, indentLeft = 0f, indentRight = 0f, firstIndent = 0f)
            val first = c.lines.first().baseline
            val last = c.lines.last().baseline
            TextBlock(
                id++, DocRect.around(c.lines.map { it.rectOf() }), 0, 0, listOf(para.copy(baseline = first, lastBaseline = last)), BlockKind.BODY,
                sourceSpans = spansOf(c.lines), band = c.room, baseline = first, lastBaseline = last, inPlace = true
            )
        }
        val ordered = inRows(withRoom(withPitch(justified(blocks)), raw), cells).mapIndexed { order, b -> when (b) { is TextBlock -> b.copy(order = order); is DocTable -> b.copy(order = order, cellBlocks = b.cellBlocks.map { it.copy(order = order) }) } }

        val images = raw.fixed.filterIsInstance<FixedItem.Image>()
        val text = raw.lines
        val scanned = text.isNotEmpty() && text.all { it.invisible } && images.any { it.rect.width * it.rect.height >= raw.width * raw.height * 0.85f }
        val kind = when {
            text.isEmpty() && images.isEmpty() -> PageKind.EMPTY
            text.isEmpty() -> PageKind.SCANNED
            scanned -> PageKind.SCANNED
            text.any { it.invisible } -> PageKind.MIXED
            else -> PageKind.VECTOR
        }
        val columns = leaves.map { ColumnBand(it.band.left, it.band.right, it.band.top, it.band.bottom) }
        // A picture as large as the page is the page itself (a scan's photo, a background): not one to take hold of.
        // (Whatever else locks it: taps on it must go on working as taps on the page.)
        val pictures = raw.images.map { i -> if (i.rect.width * i.rect.height >= raw.width * raw.height * 0.85f) i.copy(lock = ImageLock.WHOLE_PAGE) else i }
        return DocPage(raw.index, raw.width, raw.height, raw.rotation, kind, ordered, raw.fixed, columns, pictures)
    }

    /**
     * Gives the blocks of a column in which no line wraps the free room to their right ([TextBlock.roomRight], F955): as far
     * as the page's margin on the other side, half way to words beside or below them, and not over a picture, a line or
     * the edge of a box they stand in. In a column whose lines do wrap, its width is known and stays.
     */
    private fun withRoom(blocks: List<DocBlock>, raw: Raw): List<DocBlock> {
        val wraps = blocks.filterIsInstance<TextBlock>().filter { b -> b.paragraphs.any { it.lineCount > 1 } }.map { it.band }.toSet()
        val margin = blocks.filter { it !is TextBlock || it.kind == BlockKind.BODY }.minOfOrNull { it.region.left }?.let { minOf(maxOf(it, 18f), raw.width * 0.2f) } ?: return blocks
        return blocks.map { b ->
            val band = (b as? TextBlock)?.band
            if (b !is TextBlock || band == null || b.kind != BlockKind.BODY || band in wraps) return@map b
            val at = b.region
            val foot = at.bottom + 4f * at.height / b.paragraphs.size.coerceAtLeast(1)
            var right = raw.width - margin
            for (o in blocks) if (o !== b && o.region.bottom > at.top && o.region.left >= at.right - 1f) right = minOf(right, (o.region.left + at.right) / 2f)
            for (f in raw.fixed) if (f !is FixedItem.Link && f.rect.bottom > at.top && f.rect.top < foot) {
                val r = f.rect
                if (r.left >= at.right - 1f) right = minOf(right, r.left - 4f)
                else if (r.left <= at.left + 1f && r.right >= at.right - 1f) right = minOf(right, r.right - maxOf(2f, at.left - r.left))
            }
            if (right > band.right + 1f) b.copy(roomRight = right) else b
        }
    }

    /**
     * Two lines alone do not say whether they are justified; a column does: when nearly every line in it that is not a
     * paragraph's last ends at its right edge (three at least), its paragraphs of two lines are justified as well.
     */
    private fun justified(blocks: List<DocBlock>): List<DocBlock> {
        val columns = blocks.filterIsInstance<TextBlock>().filter { it.kind == BlockKind.BODY && it.band != null }.groupBy { it.band!! }
        fun full(p: DocParagraph, band: DocRect) = p.places.dropLast(1).map { band.right - it.right in -1f..0.75f }
        val even = columns.filter { (band, bs) ->
            val lines = bs.flatMap { b -> b.paragraphs.filter { it.align == DocAlign.LEFT || it.align == DocAlign.JUSTIFY }.flatMap { full(it, band) } }
            lines.size >= 3 && lines.count { it } >= lines.size * 0.9f
        }.keys
        if (even.isEmpty()) return blocks
        return blocks.map { b ->
            val band = (b as? TextBlock)?.band
            if (b !is TextBlock || band == null || b.kind != BlockKind.BODY || band !in even) b
            else b.copy(paragraphs = b.paragraphs.map { p -> if (p.align == DocAlign.LEFT && p.lineCount == 2 && full(p, band).all { it }) p.copy(align = DocAlign.JUSTIFY) else p })
        }
    }

    /**
     * A paragraph of one line does not say how far apart its lines would be: it takes the pitch of the page's longer
     * paragraphs in its size (list items first, for an item), else that of the closest lines in its size, so a line that
     * wraps while it is edited sits as the page's other lines do and not as its paragraphs do.
     */
    private fun withPitch(blocks: List<DocBlock>): List<DocBlock> {
        val all = blocks.filterIsInstance<TextBlock>().filter { it.kind == BlockKind.BODY || it.kind == BlockKind.OCR }.flatMap { it.paragraphs }
        fun alike(a: DocParagraph, b: DocParagraph): Boolean { val s = DocLayout.firstSize(a); val t = DocLayout.firstSize(b); return abs(s - t) <= 0.12f * maxOf(s, t) }
        fun pitchOf(p: DocParagraph): Float {
            val long = all.filter { it.lineCount >= 2 && alike(it, p) }
            val best = long.filter { (it.list != ListStyle.NONE) == (p.list != ListStyle.NONE) }.ifEmpty { long }
            if (best.isNotEmpty()) return best.map { it.lineSpacing }.sorted().let { it[it.size / 2] }
            val size = DocLayout.firstSize(p).coerceAtLeast(1f)
            val near = blocks.filterIsInstance<TextBlock>().flatMap { it.paragraphs.zipWithNext() }
                .filter { (a, b) -> alike(a, p) && alike(b, p) && b.gapBefore.isFinite() }.map { (_, b) -> b.gapBefore / size }.filter { it in 1f..1.35f }
            return near.minOrNull() ?: p.lineSpacing
        }
        return blocks.map { b ->
            if (b !is TextBlock || b.kind != BlockKind.BODY) b
            else b.copy(paragraphs = b.paragraphs.mapIndexed { i, p ->
                val pitch = if (p.lineCount >= 2) p.lineSpacing else pitchOf(p)
                val room = if (p.gapBefore.isFinite()) (p.gapBefore - pitch * DocLayout.firstSize(p)).coerceIn(0f, 72f) else {
                    // The first of its block: as far apart as the next one like it, for one added after it.
                    val next = b.paragraphs.getOrNull(i + 1)?.takeIf { alike(it, p) && it.list == p.list && abs(it.indentLeft - p.indentLeft) < 1f && it.gapBefore.isFinite() }
                    next?.let { (it.gapBefore - pitch * DocLayout.firstSize(p)).coerceIn(0f, 72f) } ?: p.spaceBefore
                }
                if (pitch == p.lineSpacing && room == p.spaceBefore) p else p.copy(lineSpacing = pitch, spaceBefore = room)
            })
        }
    }

    /** [cells] row by row, left to right, among the page's other [blocks]. */
    private fun inRows(blocks: List<DocBlock>, cells: List<TextBlock>): List<DocBlock> {
        if (cells.isEmpty()) return blocks
        val rows = ArrayList<MutableList<TextBlock>>()
        for (c in cells.sortedBy { it.region.centreY }) {
            val row = rows.lastOrNull()
            if (row != null && c.region.centreY < row.first().region.bottom) row += c else rows += mutableListOf(c)
        }
        val out = ArrayList(blocks)
        for (row in rows) {
            val top = row.minOf { it.region.top }
            val at = out.indexOfFirst { it.region.top > top }.takeIf { it >= 0 } ?: out.size
            out.addAll(at, row.sortedBy { it.region.left })
        }
        return out
    }

    private fun TextLine.rectOf() = DocRect(left, top, right, bottom)

    private fun spansOf(lines: Collection<TextLine>): List<Int> = lines.flatMap { l -> l.runs.map { it.span.index } }.distinct().sorted()

    private fun familyOf(name: String): PdfTextEditor.Family {
        val n = name.lowercase()
        return when {
            listOf("courier", "mono", "consol", "menlo").any { it in n } -> PdfTextEditor.Family.MONO
            listOf("times", "serif", "georgia", "garamond", "cambria", "book", "palatino", "minion").any { it in n } && "sans" !in n -> PdfTextEditor.Family.SERIF
            else -> PdfTextEditor.Family.SANS
        }
    }

    // ---- Columns and reading order (plan §2, step 2): recursive XY-cut ----

    private sealed interface Item {
        val rect: DocRect
        class Line(val line: TextLine) : Item { override val rect = DocRect(line.left, line.top, line.right, line.bottom) }
        class Table(val table: DocTable) : Item { override val rect = table.region }
        class Shaped(val line: TextLine) : Item { override val rect = DocRect(line.left, line.top, line.right, line.bottom) }
    }

    /** [fitRight]: how far right a line in this leaf could reach (the middle of the gutter to its right). */
    private class Leaf(val items: List<Item>, val band: DocRect, val column: Int, val fitRight: Float = band.right)

    /**
     * Splits [items] into bands at every clear horizontal gap, then groups neighbouring bands that share a vertical
     * gutter at least 1.5 em wide with text on both sides; such a group (three bands or more, two with text on both
     * sides) is cut into columns, read left to right, each cut again. Everything else reads as one flow, top to bottom.
     */
    private fun cut(items: List<Item>, extent: DocRect, column: Int, out: MutableList<Leaf>, bodySize: Float, fitRight: Float = extent.right) {
        if (items.isEmpty()) return
        val em = items.filterIsInstance<Item.Line>().map { it.line.size }.sorted().let { if (it.isEmpty()) bodySize else it[it.size / 2] }
        val gutterMin = 1.5f * em
        val sorted = items.sortedBy { it.rect.top }
        val bands = ArrayList<MutableList<Item>>()
        var bandBottom = Float.NEGATIVE_INFINITY
        for (item in sorted) {
            if (bands.isEmpty() || item.rect.top >= bandBottom - 0.5f) bands += mutableListOf(item) else bands.last() += item
            bandBottom = if (bands.last().size == 1) item.rect.bottom else maxOf(bandBottom, item.rect.bottom)
        }
        // Clear spans across [extent] of each band.
        fun clear(group: List<Item>): List<FloatArray> {
            val spans = group.map { floatArrayOf(it.rect.left, it.rect.right) }.sortedBy { it[0] }
            val out2 = ArrayList<FloatArray>()
            var x = extent.left
            for (s in spans) { if (s[0] > x) out2 += floatArrayOf(x, s[0]); x = maxOf(x, s[1]) }
            if (extent.right > x) out2 += floatArrayOf(x, extent.right)
            return out2
        }
        fun intersect(a: List<FloatArray>, b: List<FloatArray>): List<FloatArray> = a.flatMap { p -> b.mapNotNull { q ->
            val l = maxOf(p[0], q[0]); val r = minOf(p[1], q[1]); if (r > l) floatArrayOf(l, r) else null } }
        /** Gutters of [g] (clear across all its bands, text on both sides, wide enough). */
        fun gutters(gaps: List<FloatArray>, g: List<Item>): List<FloatArray> = gaps.filter { gap ->
            gap[1] - gap[0] >= gutterMin && g.any { it.rect.right <= gap[0] + 0.5f } && g.any { it.rect.left >= gap[1] - 0.5f }
        }
        data class Group(val bands: MutableList<List<Item>>, var gaps: List<FloatArray>)
        val groups = ArrayList<Group>()
        for (band in bands) {
            val gaps = clear(band)
            val last = groups.lastOrNull()
            if (last != null) {
                val merged = intersect(last.gaps, gaps)
                val groupItems = last.bands.flatten()
                val all = groupItems + band
                fun widest(gs: List<FloatArray>) = gs.maxOfOrNull { it[1] - it[0] } ?: 0f
                val joined = widest(gutters(merged, all))
                // A band joins the columns above only if the gutter keeps most of its width on both sides: a title
                // centred over two columns narrows it and stays out.
                if (joined > 0f && joined >= 0.7f * widest(gutters(gaps, band)) && joined >= 0.7f * widest(gutters(last.gaps, groupItems))) {
                    last.bands += band; last.gaps = merged; continue
                }
            }
            groups += Group(mutableListOf(band), gaps)
        }
        // Flow groups next to each other read as one.
        val flow = ArrayList<Item>()
        var nextColumn = column
        fun flushFlow() {
            if (flow.isEmpty()) return
            out += Leaf(flow.toList(), extent.copy(top = flow.minOf { it.rect.top }, bottom = flow.maxOf { it.rect.bottom }), column, maxOf(fitRight, extent.right))
            flow.clear()
        }
        for (group in groups) {
            val all = group.bands.flatten()
            val gs = gutters(group.gaps, all)
            val twoSided = gs.firstOrNull()?.let { g -> group.bands.count { b -> b.any { it.rect.right <= g[0] + 0.5f } && b.any { it.rect.left >= g[1] - 0.5f } } } ?: 0
            if (gs.isEmpty() || group.bands.size < 3 || twoSided < 2) { flow += all; continue }
            flushFlow()
            val edges = listOf(extent.left) + gs.flatMap { listOf(it[0], it[1]) } + listOf(extent.right)
            for (c in 0..gs.size) {
                val l = edges[2 * c]; val r = edges[2 * c + 1]
                val inColumn = all.filter { it.rect.centreX in l..r }
                if (inColumn.isEmpty()) continue
                val sub = DocRect(inColumn.minOf { it.rect.left }, inColumn.minOf { it.rect.top }, inColumn.maxOf { it.rect.right }, inColumn.maxOf { it.rect.bottom })
                val fitRight = if (c < gs.size) (gs[c][0] + gs[c][1]) / 2f else extent.right
                if (inColumn.size == all.size) { out += Leaf(inColumn, sub, nextColumn++, fitRight); continue }
                cut(inColumn, sub, nextColumn++, out, bodySize, fitRight)
            }
        }
        flushFlow()
    }

    // ---- Paragraphs (plan §2, step 3) ----

    private const val SENTENCE_END = ".!?:;"
    private val BULLET = Regex("^([•◦▪▫‣⁃∙·●○■□➢➤►▶✓✔✗\\-–—*\uF0B7\uF0A7\uF076\uF0D8\uF0FC])\\s+")
    private val NUMBER = Regex("^((\\d{1,3}(\\.\\d{1,3})*|[a-z]|[ivxlcdm]{1,5}|[IVXLCDM]{1,5}|[A-H])[.)]|\\((\\d{1,3}|[a-z]|[ivxlcdm]{1,5})\\))\\s+")

    /** A marker with nothing after it: a line of its own only because its words are a wide gap away, or drawn separately. */
    internal val MARK_ALONE = Regex("^([•◦▪▫‣⁃∙·●○■□➢➤►▶✓✔✗\\-–—*\uF0B7\uF0A7\uF076\uF0D8\uF0FC]|(\\d{1,3}|[a-z])[.)]|\\((\\d{1,3}|[a-z])\\))$")

    /** [lines] with each list marker drawn apart from its item ([MARK_ALONE]) taken into the item's first line, before columns are looked for. */
    private fun attachMarkers(lines: List<TextLine>): List<TextLine> {
        val marks = lines.filter { MARK_ALONE.matches(it.text.trim()) }
        if (marks.isEmpty()) return lines
        val words = lines.filter { l -> marks.none { it === l } }
        val markOf = java.util.IdentityHashMap<TextLine, TextLine>()
        val gone = java.util.IdentityHashMap<TextLine, Boolean>()
        for (m in marks) {
            val item = words.filter { w ->
                w.invisible == m.invisible && !w.shaped && w.left >= m.right - 1f && w.left - m.right <= 4f * w.size && abs(w.baseline - m.baseline) <= 0.6f * w.size
            }.minByOrNull { it.left + 4f * abs(it.baseline - m.baseline) } ?: continue
            if (item in markOf) continue
            markOf[item] = m
            gone[m] = true
        }
        return lines.filter { it !in gone }.map { l -> markOf[l]?.let { joinSameBaseline(listOf(it, l)) } ?: l }
    }

    internal fun listMarker(text: String): Pair<ListStyle, String>? {
        BULLET.find(text)?.let { return ListStyle.BULLET to it.value }
        NUMBER.find(text)?.let { m -> if (text.length > m.value.length) return ListStyle.NUMBER to m.value }
        return null
    }

    /** Lines on one baseline in one column as one line: a tab for a wide gap (a dotted leader, a form's label). */
    private fun joinSameBaseline(lines: List<TextLine>): TextLine {
        if (lines.size == 1) return lines[0]
        val runs = ArrayList<LineRun>()
        for ((i, l) in lines.withIndex()) {
            l.runs.forEachIndexed { k, r ->
                runs += if (i > 0 && k == 0) r.copy(text = "\t" + r.text, spaceBefore = false) else r
            }
        }
        // The baseline most of the letters are on: a marker in another font or size does not move its words.
        return TextLine(lines[0].page, runs, lines.maxBy { if (MARK_ALONE.matches(it.text.trim())) 0 else it.text.length }.baseline)
    }

    private fun paragraphs(
        input: List<TextLine>, band: DocRect, style: (LineRun) -> RunStyle, link: (LineRun) -> String?, bodySize: Float,
        fitRight: Float = band.right, dots: List<DocRect> = emptyList()
    ): List<DocParagraph> {
        // Same-baseline lines inside one column become one line.
        val rows = ArrayList<MutableList<TextLine>>()
        for (l in input.sortedBy { it.baseline }) {
            val last = rows.lastOrNull()
            if (last != null && abs(last.first().baseline - l.baseline) <= 0.3f * maxOf(1f, l.size)) last += l else rows += mutableListOf(l)
        }
        val lines = rows.map { joinSameBaseline(it.sortedBy { l -> l.left }) }
        val groups = ArrayList<MutableList<TextLine>>()
        val tolerance = { l: TextLine -> maxOf(1.5f, l.size * 0.15f) }
        fun allBold(l: TextLine) = l.runs.all { style(it).bold }
        /** A bullet drawn as a shape stands before [l]: a new item starts. */
        fun dotted(l: TextLine) = dots.any { d -> d.right <= l.left + 1f && l.left - d.right <= 3f * l.size && d.centreY <= l.baseline && d.centreY >= l.baseline - l.size }
        // Lists whose wrapped lines start under the words: there, a line under the marker is not the item's.
        val hangs = lines.zipWithNext().any { (a, b) -> listMarker(a.text) != null && listMarker(b.text) == null && b.left - a.left > 0.6f * a.size && b.left - a.left <= 4f * a.size }
        for (line in lines) {
            val para = groups.lastOrNull()
            val prev = para?.last()
            val joins = prev != null && run {
                val size = maxOf(prev.size, line.size)
                val step = line.baseline - prev.baseline
                val sameSize = abs(prev.size - line.size) <= 0.12f * size
                val stepOk = step >= 0.85f * size && step <= 1.75f * size
                val marker = listMarker(line.text) != null
                val boldChange = allBold(prev) != allBold(line)
                val paraLeft = if (para.size >= 2) para[1].left else null
                val firstMarker = listMarker(para.first().text)
                val leftOk = when {
                    paraLeft != null -> abs(line.left - paraLeft) <= tolerance(line)
                    // A list whose lines wrap back under the marker (F951): the item goes on unless its sentence ended there.
                    abs(line.left - prev.left) <= tolerance(line) -> firstMarker == null ||
                        !hangs && !(prev.text.trimEnd().lastOrNull().let { it != null && it in SENTENCE_END } && line.text.firstOrNull { it.isLetterOrDigit() }?.isLowerCase() != true)
                    firstMarker != null -> line.left > prev.left && line.left - prev.left <= 4f * size
                    // First-line indent: the second line starts left of the first.
                    else -> line.left < prev.left && prev.left - line.left <= 5f * size
                }
                val hyphen = prev.text.endsWith("-")
                val short = !hyphen && prev.right < band.right - band.width * 0.5f
                // The line broke early on purpose when the next line's first word would have fitted after it.
                val firstWord = line.runs.first().let { r -> val w = r.text.substringBefore(' '); (r.right - r.left) * w.length / r.text.length.coerceAtLeast(1) }
                val roomLeft = !hyphen && prev.right + 0.3f * size + firstWord * 1.25f < maxOf(fitRight, band.right) - 1f
                sameSize && stepOk && !marker && !dotted(line) && !boldChange && leftOk && !short && !roomLeft && !prev.text.endsWith('\t')
            }
            if (joins) para!!.add(line) else groups += mutableListOf(line)
        }
        val out = ArrayList<DocParagraph>()
        var previous: List<TextLine>? = null
        // Justified text by all of the column's paragraphs: two lines of one say too little on their own (F951).
        val full = groups.filter { it.size >= 2 }.flatMap { it.dropLast(1) }
        val justified = full.size >= 3 && full.count { band.right - it.right <= 1.5f } >= full.size * 0.9f
        for (g in groups) {
            var p = paragraphOf(g, band, style, link).copy(baseline = g.first().baseline, lastBaseline = g.last().baseline)
            if (justified && p.align == DocAlign.LEFT && g.size >= 2 && g.dropLast(1).all { band.right - it.right <= 1.5f }) p = p.copy(align = DocAlign.JUSTIFY)
            previous?.let { prev ->
                val step = g.first().baseline - prev.last().baseline
                p = p.copy(spaceBefore = (step - prev.last().size * 1.2f).coerceIn(0f, 72f), gapBefore = step)
            }
            out += withHeading(p, bodySize)
            previous = g
        }
        // List levels by where the markers sit.
        val markerLefts = groups.zip(out).filter { it.second.list != ListStyle.NONE }.map { it.first.first().left }.distinctBy { (it / 6f).roundToInt() }.sorted()
        return groups.zip(out).map { (g, p) ->
            if (p.list == ListStyle.NONE) p
            else p.copy(listLevel = markerLefts.indexOfFirst { abs(it - g.first().left) < 6f }.coerceIn(0, 3))
        }
    }

    private fun withHeading(p: DocParagraph, bodySize: Float): DocParagraph {
        if (p.list != ListStyle.NONE || p.lineCount > 3 || p.text.length > 150 || p.runs.isEmpty()) return p
        val size = p.runs.groupBy { it.style.size }.maxBy { (_, rs) -> rs.sumOf { it.text.length } }.key
        val bold = p.runs.filter { it.text.isNotBlank() }.all { it.style.bold }
        val level = when {
            size >= bodySize * 1.6f -> 1
            size >= bodySize * 1.3f -> 2
            size >= bodySize * 1.12f -> 3
            bold && p.lineCount == 1 && size >= bodySize * 0.95f && p.text.length <= 80 && !p.text.trimEnd().endsWith('.') && !p.text.contains('\t') -> 3
            else -> 0
        }
        return p.copy(headingLevel = level)
    }

    /** [lines] (top first) as one paragraph: runs joined, a word split with a hyphen at a line's end made whole. */
    private fun paragraphOf(lines: List<TextLine>, band: DocRect, style: (LineRun) -> RunStyle, link: (LineRun) -> String?): DocParagraph {
        val runs = ArrayList<DocRun>()
        // Where each line starts in the text.
        val starts = IntArray(lines.size)
        fun add(text: String, s: RunStyle, l: String?) {
            if (text.isEmpty()) return
            val last = runs.lastOrNull()
            if (last != null && last.style == s && last.link == l) runs[runs.lastIndex] = last.copy(text = last.text + text) else runs += DocRun(text, s, l)
        }
        lines.forEachIndexed { i, line ->
            if (i > 0) {
                val last = runs.lastOrNull()
                val nextText = line.text
                if (last != null && last.text.endsWith("-") && last.text.length >= 2 && last.text[last.text.length - 2].isLetter() &&
                    nextText.firstOrNull()?.isLowerCase() == true
                ) runs[runs.lastIndex] = last.copy(text = last.text.dropLast(1))
                else if (last != null && !last.text.endsWith(' ')) runs[runs.lastIndex] = last.copy(text = last.text + " ")
            }
            starts[i] = runs.sumOf { it.text.length }
            line.runs.forEachIndexed { k, r -> add((if (k > 0 && r.spaceBefore) " " else "") + r.text, style(r), link(r)) }
        }
        // A list marker comes off the runs.
        val marker = listMarker(lines.first().text)
        val whole = runs.sumOf { it.text.length }
        if (marker != null) {
            var drop = marker.second.length
            while (drop > 0 && runs.isNotEmpty()) {
                val r = runs[0]
                if (r.text.length <= drop) { drop -= r.text.length; runs.removeAt(0) } else { runs[0] = r.copy(text = r.text.substring(drop)); drop = 0 }
            }
            if (runs.isNotEmpty()) runs[0] = runs[0].copy(text = runs[0].text.trimStart())
        }
        val first = lines.first()
        val dropped = whole - runs.sumOf { it.text.length }
        // The words after the marker: where they start, and what the marker is drawn in.
        val textLeft = if (marker == null) first.left else wordsAfter(first, dropped)
        val markStyle = marker?.let { style(first.runs.first()) }
        val places = lines.mapIndexed { i, l -> LinePlace(if (i == 0) 0 else (starts[i] - dropped).coerceAtLeast(0), if (i == 0) textLeft else l.left, l.right, l.baseline) }
        val tabs = lines.flatMapIndexed { i, l -> l.runs.filterIndexed { k, r -> k > 0 && r.text.startsWith('\t') && (i > 0 || r.left > textLeft + 0.5f) }.map { it.left } }
        val rest = if (lines.size >= 2) lines.drop(1).minOf { it.left } else first.left
        val size = first.size.coerceAtLeast(1f)
        val steps = lines.zipWithNext { a, b -> b.baseline - a.baseline }.sorted()
        val nonLast = lines.dropLast(1)
        val justified = lines.size >= 3 && nonLast.count { band.right - it.right <= 1.5f } >= nonLast.size * 0.8f &&
            lines.last().right < band.right - 1.5f
        val centred = lines.all { abs((it.left + it.right) / 2f - band.centreX) <= maxOf(2f, band.width * 0.02f) && it.left - band.left > 1.5f * size }
        val right = !centred && lines.all { band.right - it.right <= 2f && it.left - band.left > band.width * 0.3f }
        val markerText = marker?.second?.trim().orEmpty()
        val markerWidth = if (marker != null) {
            // Where the later lines start: under the words when the list hangs, else where they are.
            (if (lines.size >= 2 && abs(rest - textLeft) > 1f) rest - first.left else textLeft - first.left).coerceAtLeast(0f)
        } else 0f
        val indentLeft = if (marker != null) (first.left - band.left + markerWidth).coerceAtLeast(0f) else (rest - band.left).coerceAtLeast(0f)
        return DocParagraph(
            runs = runs,
            region = DocRect(lines.minOf { it.left }, lines.minOf { it.top }, lines.maxOf { it.right }, lines.maxOf { it.bottom }),
            align = when { centred -> DocAlign.CENTRE; right -> DocAlign.RIGHT; justified -> DocAlign.JUSTIFY; else -> DocAlign.LEFT },
            indentLeft = if (centred || right) 0f else indentLeft,
            indentRight = 0f,
            firstIndent = if (centred || right) 0f else if (marker != null) -markerWidth else first.left - rest,
            lineSpacing = if (steps.isEmpty()) 1.2f else (steps[steps.size / 2] / size).coerceIn(0.8f, 3f),
            list = marker?.first ?: ListStyle.NONE,
            listMarker = markerText,
            lineCount = lines.size,
            places = places,
            markerStyle = markStyle?.takeIf { it != runs.firstOrNull()?.style },
            tabs = tabs,
            firstSize = firstLineSize(runs, places.getOrNull(1)?.start ?: Int.MAX_VALUE)
        )
    }

    /** The size of the largest letters among the first [length] of [runs], raised and lowered ones aside, as [DocLayout] measures a line. */
    private fun firstLineSize(runs: List<DocRun>, length: Int): Float {
        var at = 0
        val first = runs.filter { r -> (at < length && r.text.isNotEmpty()).also { at += r.text.length } }.map { it.style }
        return first.filter { it.script == PdfTextEditor.Script.NONE }.maxOfOrNull { it.size } ?: first.firstOrNull()?.size ?: Float.NaN
    }

    /** Where the words of [line] start once its first [drop] letters, the list marker, are taken off. */
    private fun wordsAfter(line: TextLine, drop: Int): Float {
        var at = 0
        line.runs.forEachIndexed { k, r ->
            if (k > 0 && r.spaceBefore) at++
            val lead = r.text.length - r.text.trimStart().length
            if (at + lead >= drop) return r.left
            if (at + r.text.length > drop) return r.left + (r.right - r.left) * (drop - at) / r.text.length
            at += r.text.length
        }
        return line.right
    }
}
