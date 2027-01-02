package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.LineEndHyphen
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
        val formCells: Boolean = false,
        /** The editor: a drawn grid is a table also while nothing, or only one word, is in it, so that it can be typed in. */
        val emptyTables: Boolean = false
    )

    /** What one page gives before the cross-page passes. */
    internal class Raw(
        val index: Int, val width: Float, val height: Float, val rotation: Int, val lines: List<TextLine>, val fixed: List<FixedItem>,
        val images: List<DocImage> = emptyList()
    )

    /** [how]: as this very PDF was read before, so that its blocks get the same numbers ([DocModel.reading]). */
    fun extract(doc: PDDocument, options: Options = Options(), how: DocReading? = null): DocModel =
        build((0 until doc.numberOfPages).map { raw(doc, it, options) }, options, how)

    /** One page alone (headers and footers need the other pages, so only page numbers are found as such). */
    fun extractPage(doc: PDDocument, pageIndex: Int, options: Options = Options()): DocPage = build(listOf(raw(doc, pageIndex, options)), options).pages.single()

    internal fun raw(doc: PDDocument, pageIndex: Int, options: Options): Raw {
        val page = doc.getPage(pageIndex)
        val rotation = ((page.rotation % 360) + 360) % 360
        val box = page.cropBox
        val (w, h) = if (rotation == 90 || rotation == 270) box.height to box.width else box.width to box.height
        val fixed = FixedItemScanner.scan(doc, pageIndex, options.withImageData)
        val lines = runCatching { PdfTextEditor.lines(doc, pageIndex, walls = wallsOf(fixed)) }.getOrDefault(emptyList()).filter { it.text.isNotBlank() }
        val images = runCatching { DocImages.scan(doc, pageIndex) }.getOrDefault(emptyList())
        return Raw(pageIndex, w, h, rotation, lines.map { onWords(refine(it, fixed)) }, fixed, images)
    }

    /** The upright lines among [fixed]: the save reads the page's words with the same ones, so its runs are the model's. */
    internal fun wallsOf(fixed: List<FixedItem>): List<PdfTextEditor.Wall> =
        fixed.filterIsInstance<FixedItem.Rule>().filter { !it.horizontal }.map { PdfTextEditor.Wall(it.rect.centreX, it.rect.top, it.rect.bottom) }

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

    internal fun build(raws: List<Raw>, options: Options = Options(), how: DocReading? = null): DocModel {
        val bodySize = how?.bodySize?.takeIf { it.isFinite() } ?: bodySize(raws.flatMap { it.lines })
        val found by lazy(LazyThreadSafetyMode.NONE) { runningLines(raws) }
        return DocModel(raws.map { raw ->
            val running = how?.running?.get(raw.index)?.let { spans -> raw.lines.filter { l -> l.runs.any { it.span.index in spans } }.toSet() } ?: found
            page(raw, bodySize, running, options)
        }, bodySize)
    }

    /** What words typed in an empty table are set in: as most of the page's plain words are. */
    private fun plainStyle(raw: Raw, bodySize: Float, style: (LineRun) -> RunStyle): RunStyle =
        raw.lines.asSequence().filter { !it.shaped && !it.turned }.flatMap { it.runs }.filter { it.text.isNotBlank() && !it.span.invisible }
            .groupBy({ style(it).copy(underline = false, strike = false, highlight = null, script = PdfTextEditor.Script.NONE, rise = 0f) }) { it.text.length }
            .filterKeys { !it.bold && abs(it.size - bodySize) < 2f }.maxByOrNull { (_, n) -> n.sum() }?.key?.copy(colour = 0)
            ?: RunStyle.PLAIN.copy(size = bodySize.takeIf { it in 6f..24f } ?: RunStyle.PLAIN.size)

    /**
     * [extract] for a PDF most of whose pages are known: [known] (by page number) are taken as they are, the others are read, with a
     * few known ones beside them, so that the heads and feet they have in common are still found. [bodySize]: of the model the
     * known ones are from.
     */
    fun extractRest(doc: PDDocument, known: Map<Int, DocPage>, options: Options = Options(), bodySize: Float = Float.NaN): DocModel {
        val all = 0 until doc.numberOfPages
        val missing = all.filter { it !in known }
        if (missing.isEmpty()) return DocModel(all.map { known.getValue(it) }, bodySize)
        val beside = all.filter { it in known }.sortedBy { i -> missing.minOf { abs(it - i) } }.take(4)
        val read = build((missing + beside).sorted().map { raw(doc, it, options) }, options, DocReading(bodySize, emptyMap()))
        val pages = read.pages.associateBy { it.index }
        return DocModel(all.map { known[it] ?: pages.getValue(it) }, read.bodySize)
    }

    /** The size most letters are set in. */
    private fun bodySize(lines: List<TextLine>): Float =
        lines.filterNot { it.invisible }.ifEmpty { lines }
            .groupBy { (it.size * 2).roundToInt() / 2f }
            .maxByOrNull { (_, ls) -> ls.sumOf { it.text.length } }?.key ?: 11f

    // ---- Headers and footers (plan §2, step 6) ----

    /** How much the height of a running line may differ from page to page, in points. */
    private const val SAME_HEIGHT = 6f

    private val PAGE_NUMBER = Regex("^(page\\s*)?[-–—(\\[]?\\s*\\d{1,4}\\s*[-–—)\\]]?(\\s*(of|/)\\s*\\d{1,4})?$", RegexOption.IGNORE_CASE)

    private val DIGITS = Regex("\\d+")
    private val SPACES = Regex("\\s+")

    private fun normalised(text: String) = text.lowercase().replace(DIGITS, "#").replace(SPACES, " ").trim()

    /**
     * Lines in the top or bottom 8 % that repeat on 60 % of pages or more at the same height, or that are page numbers; and what
     * stands at the foot on its own, clear of the text above it (a letter's address, F899): it stays there while the text grows.
     * The height counts because a form that goes on over two pages has rows in both ("12a", a row of dots) that only read alike.
     */
    private fun runningLines(raws: List<Raw>): Set<TextLine> {
        fun inBand(raw: Raw, line: TextLine) = line.bottom <= raw.height * 0.08f || line.top >= raw.height * 0.92f
        /** How far down the page [line] is, or, at the foot, how far up (below 0). */
        fun height(raw: Raw, line: TextLine) = if (line.bottom <= raw.height * 0.08f) line.baseline else line.baseline - raw.height
        val seen = HashMap<String, MutableList<Pair<Raw, Float>>>()
        for (raw in raws) for (line in raw.lines) if (inBand(raw, line) && !line.invisible) seen.getOrPut(normalised(line.text)) { ArrayList() } += raw to height(raw, line)
        val out = HashSet<TextLine>()
        // Asked once for a text at a height: the footer of a 2,000-page book was compared with itself four million times (F1040).
        val known = HashMap<Pair<String, Float>, Boolean>()
        for (raw in raws) for (line in raw.lines) {
            if (line.invisible || !inBand(raw, line)) continue
            val repeated = raws.size >= 2 && height(raw, line).let { h ->
                val words = normalised(line.text)
                known.getOrPut(words to h) {
                    val there = seen[words].orEmpty().filter { (_, y) -> (y < 0f) == (h < 0f) && abs(y - h) <= SAME_HEIGHT }
                    there.map { it.first.index }.distinct().size >= maxOf(2, kotlin.math.ceil(raws.size * 0.6f).toInt())
                }
            }
            if (repeated || PAGE_NUMBER.matches(line.text.trim())) out += line
        }
        for (raw in raws) {
            val (foot, text) = raw.lines.filterNot { it.invisible }.partition { it.top >= raw.height * 0.92f }
            if (foot.isEmpty() || text.isEmpty()) continue
            if (foot.minOf { it.top } - text.maxOf { it.bottom } >= maxOf(30f, 3f * foot.maxOf { it.size })) out += foot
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
        val hyphens = LineEndHyphen(raw.lines.asSequence().map { it.text })
        // How far the words on a baseline reach: a line much longer than that is a heading's rule, not an underline.
        val reach = HashMap<TextLine, Pair<Float, Float>>()
        // (Lines by their height, so a page of thousands of cells is not looked through from end to end for each of them, F1040.)
        val byHeight = raw.lines.sortedBy { it.baseline }
        fun reachOf(line: TextLine) = reach.getOrPut(line) {
            val near = 0.3f * line.size
            var left = line.left; var right = line.right
            val own = byHeight.binarySearchBy(line.baseline) { it.baseline }
            for (step in intArrayOf(-1, 1)) {
                var k = if (step < 0) own else own + 1
                while (k in byHeight.indices && abs(byHeight[k].baseline - line.baseline) <= near) {
                    left = minOf(left, byHeight[k].left); right = maxOf(right, byHeight[k].right); k += step
                }
            }
            left to right
        }
        fun styleOf(run: LineRun): RunStyle = styles.getOrPut(run) {
            val line = lineOf[run]
            val size = run.span.fontSize.coerceAtLeast(1f)
            // Small letters above or below the others' baseline: "15th", "m2", "CO2" (F897).
            val rise = if (line == null || size > PdfTextEditor.SCRIPT_SIZE * line.size) 0f else line.baseline - run.baseline
            val script = when {
                line == null || abs(rise) < 0.05f * line.size -> PdfTextEditor.Script.NONE
                rise > 0f -> PdfTextEditor.Script.SUPER
                else -> PdfTextEditor.Script.SUB
            }
            val baseline = if (line == null || script != PdfTextEditor.Script.NONE) run.baseline else line.baseline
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
            RunStyle(
                fontRef = run.span.fontName, family = familyOf(run.span.fontName), size = size, bold = run.span.bold, italic = run.span.italic,
                colour = run.span.colour and 0xFFFFFF, underline = underline, strike = strike, script = script,
                rise = if (script == PdfTextEditor.Script.NONE) 0f else (rise * 10f).roundToInt() / 10f
            )
        }
        fun linkOf(run: LineRun): String? = links.firstOrNull { it.rect.contains((run.left + run.right) / 2f, (run.top + run.bottom) / 2f, 1.5f) }?.uri
        // Work out decorations first so table grids never take an underline for a rule.
        raw.lines.forEach { l -> l.runs.forEach { styleOf(it) } }

        val headerFooter = raw.lines.filter { it in running }
        val shaped = raw.lines.filter { it.shaped && it !in running }
        var body = raw.lines.filter { it !in running && !it.shaped }
        val turned = ArrayList<TextLine>()

        val dots = raw.fixed.filterIsInstance<FixedItem.Dot>().map { it.rect }
        val inCell = DocTables.InCell { lines, room, align -> paragraphs(lines, room, ::styleOf, ::linkOf, bodySize, room.right, dots, hyphens, align).map { it.copy(headingLevel = 0) } }
        val tables = (if (options.detectTables) DocTables.detect(body, rules.filter { it !in decoration }, ::styleOf, ::linkOf, inCell, if (options.emptyTables) plainStyle(raw, bodySize, ::styleOf) else null) else emptyList())
            .filter { !options.formCells || it.table.cellBlocks.isNotEmpty() }
        val tableLines = tables.flatMap { it.lines }.toSet()
        val tableLinesOf = tables.associate { it.table to it.lines.toList() }
        body.filterTo(turned) { it.turned && it !in tableLines }
        body = attachMarkers(body.filter { it !in tableLines && !it.turned })
        val forms = if (!options.formCells) emptyList() else
            DocForms.cells(body, rules.filter { it !in decoration }, tables.map { it.table.region } + shaped.map { it.rectOf() } + headerFooter.map { it.rectOf() }, raw.width).orEmpty()
        if (forms.isNotEmpty()) {
            val inForms = forms.flatMap { c -> c.lines.flatMap { it.runs } }.map { it.span.index to it.left }.toSet()
            body = body.filter { l -> l.runs.none { (it.span.index to it.left) in inForms } }
        }

        val items = body.map { Item.Line(it) } + tables.map { Item.Table(it.table) } + shaped.map { Item.Shaped(it) }
        val textExtent = if (items.isEmpty()) DocRect(0f, 0f, raw.width, raw.height) else DocRect.around(items.map { it.rect })
        val leaves = ArrayList<Leaf>()
        cut(items, textExtent, 0, leaves, bodySize)
        // Words that go on past the paper's edge, where nobody sees them (rows of dots cut off by a box), do not make the column wider
        // than the paper: a changed title ran off the page with them (F1078).
        for ((k, l) in leaves.withIndex()) if (l.band.right > raw.width - 2f) {
            val drawn = raw.fixed.filter { it !is FixedItem.Link && it.rect.right <= raw.width - 9f }.maxOfOrNull { it.rect.right } ?: 0f
            val right = maxOf(raw.width - textExtent.left.coerceIn(12f, 36f), drawn, l.band.left + 1f)
            leaves[k] = Leaf(l.items, l.band.copy(right = right), l.column, minOf(l.fitRight, right))
        }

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
                    // Words at both ends of the line (a title, and the page's number): each keeps its place (F1070).
                    joined.runs.withIndex().any { (k, r) -> k > 0 && r.text.startsWith('\t') } -> DocAlign.LEFT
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
            // Printed lines, and hidden ones that a scan's words were recognised as, are never one block: changing it would
            // print the hidden words over the photo they are read from.
            val printed = ArrayList<TextLine>()
            val hidden = ArrayList<TextLine>()
            fun block(lines: ArrayList<TextLine>) {
                if (lines.isEmpty()) return
                val pending = lines.toList().also { lines.clear() }
                val paragraphs = paragraphs(pending, leaf.band, ::styleOf, ::linkOf, bodySize, leaf.fitRight, dots, hyphens, sideOf(pending, leaf.band))
                val kind = if (pending.all { it.invisible }) BlockKind.OCR else BlockKind.BODY
                blocks += TextBlock(
                    id++, DocRect.around(pending.map { it.rectOf() }), leaf.column, 0, paragraphs, kind,
                    sourceSpans = spansOf(pending), band = leaf.band, baseline = paragraphs.first().baseline, lastBaseline = paragraphs.last().lastBaseline
                )
            }
            fun flush() { block(printed); block(hidden) }
            fun add(line: TextLine) {
                val own = if (line.invisible) hidden else printed
                val others = if (line.invisible) printed else hidden
                // Lines of the other kind between this one and the last of its own keep the two apart; lines over the same
                // place (a page recognised although it had its text) do not.
                val above = own.lastOrNull()?.rectOf()
                val here = line.rectOf()
                if (above != null && others.any { it.rectOf().centreY in above.bottom..here.top }) block(own)
                own += line
            }
            for (item in sorted) when (item) {
                is Item.Line -> add(item.line)
                is Item.Table -> {
                    flush()
                    val tid = id++
                    val base = id
                    // (A cell the editor leaves alone has no block, but the others keep the numbers of their places.)
                    id += (item.table.cellBlocks.maxOfOrNull { it.id } ?: -1) + 1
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
        // Lines that run up the page or at an angle: each on its own, moving with the column it stands in (a drawing's label); one at
        // another angle than the page's, as a stamp over it, stays where it is.
        for (line in turned) {
            val rect = line.rectOf()
            val turn = line.runs.first().span.turn
            val band = if (turn < 0) null else leaves.map { it.band }.firstOrNull { rect.left >= it.left && rect.right <= it.right && rect.top >= it.top && rect.bottom <= it.bottom }
            val para = paragraphOf(listOf(line), band ?: rect, ::styleOf, ::linkOf).copy(baseline = line.baseline, lastBaseline = line.baseline)
            blocks += TextBlock(
                id++, rect, 0, 0, listOf(para), BlockKind.TURNED, sourceSpans = spansOf(listOf(line)), band = band, baseline = line.baseline, lastBaseline = line.baseline, turn = turn
            )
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
     * the edge of a box they stand in. In a column whose lines do wrap, its width is known and stays. Every block gets how much
     * room there is right beside it ([TextBlock.spareRight], F973).
     */
    private fun withRoom(blocks: List<DocBlock>, raw: Raw): List<DocBlock> {
        val wraps = blocks.filterIsInstance<TextBlock>().filter { b -> b.paragraphs.any { it.lineCount > 1 } }.map { it.band }.toSet()
        val body = blocks.filter { it !is TextBlock || it.kind == BlockKind.BODY }
        val margin = body.minOfOrNull { it.region.left }?.let { minOf(maxOf(it, 18f), raw.width * 0.2f) } ?: return blocks
        val furthest = maxOf(raw.width - margin, minOf(body.maxOf { it.region.right }, raw.width - 9f))
        return blocks.map { b ->
            val band = (b as? TextBlock)?.band
            if (b !is TextBlock || band == null || b.kind != BlockKind.BODY) return@map b
            val at = b.region
            val foot = at.bottom + 4f * at.height / b.paragraphs.size.coerceAtLeast(1)
            /** How far left and right words from [at]'s own ends can go, with what reaches from its top down to [to] beside them; within a box as far as on its other side, or up to [edge] from its side. */
            fun free(to: Float, from: Float, until: Float, edge: Float? = null): Pair<Float, Float> {
                var left = from
                var right = until
                for (o in blocks) if (o !== b && o.region.bottom > at.top && o.region.top < to) {
                    if (o.region.left >= at.right - 1f) right = minOf(right, (o.region.left + at.right) / 2f)
                    if (o.region.right <= at.left + 1f) left = maxOf(left, (o.region.right + at.left) / 2f)
                }
                for (f in raw.fixed) if (f !is FixedItem.Link && f.rect.bottom > at.top && f.rect.top < minOf(to, foot)) {
                    val r = f.rect
                    // A line under the words, as long as they are, is no box they stand in.
                    val round = r.left <= at.left + 1f && r.right >= at.right - 1f && (r.height > 2.5f || to > at.bottom)
                    if (r.left >= at.right - 1f) right = minOf(right, r.left - 4f)
                    else if (round) right = minOf(right, r.right - (edge ?: maxOf(2f, at.left - r.left)))
                    if (r.right <= at.left + 1f) left = maxOf(left, r.right + 4f)
                    else if (round) left = maxOf(left, r.left + (edge ?: maxOf(2f, r.right - at.right)))
                }
                return left to right
            }
            // Beside a line there is the page's margin as well, for a letter: half of it.
            val (near, far) = free(at.bottom, margin / 2f, maxOf(raw.width - margin / 2f, furthest), edge = 2f)
            val spared = b.copy(spareLeft = (band.left - near).coerceAtLeast(0f), spareRight = (far - band.right).coerceAtLeast(0f))
            val right = if (band in wraps) band.right else free(Float.MAX_VALUE, margin, furthest).second
            if (right > band.right + 1f) spared.copy(roomRight = right) else spared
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
        // The same for every paragraph of a size, list items apart (F1040); null where the page has nothing to go by.
        val pitches = HashMap<Pair<Float, Boolean>, Float?>()
        fun shared(p: DocParagraph): Float? {
            val long = all.filter { it.lineCount >= 2 && alike(it, p) }
            val best = long.filter { (it.list != ListStyle.NONE) == (p.list != ListStyle.NONE) }.ifEmpty { long }
            if (best.isNotEmpty()) return best.map { it.lineSpacing }.sorted().let { it[it.size / 2] }
            val size = DocLayout.firstSize(p).coerceAtLeast(1f)
            val near = blocks.filterIsInstance<TextBlock>().flatMap { it.paragraphs.zipWithNext() }
                .filter { (a, b) -> alike(a, p) && alike(b, p) && b.gapBefore.isFinite() }.map { (_, b) -> b.gapBefore / size }.filter { it in 1f..1.35f }
            return near.minOrNull()
        }
        fun pitchOf(p: DocParagraph): Float {
            val key = DocLayout.firstSize(p) to (p.list != ListStyle.NONE)
            if (key !in pitches) pitches[key] = shared(p)
            return pitches[key] ?: p.lineSpacing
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

    /**
     * The side [lines], all of a block in the column [band], are set to when it is the right or the middle and their ends show it
     * (F974); null for the left, and when they leave it open. Each line by itself does not tell: the longest one of a centred
     * title fills its column, was taken for one set to the left, and stood off the middle once it was changed.
     */
    private fun sideOf(lines: List<TextLine>, band: DocRect): DocAlign? {
        if (lines.size < 2 || lines.any { it.invisible || listMarker(it.text) != null || MARK_ALONE.matches(it.text.trim()) }) return null
        val rows = lines.sortedBy { it.baseline }
        // Words side by side on one line are a table's, or a form's.
        if (rows.zipWithNext().any { (a, b) -> b.baseline - a.baseline <= 0.3f * maxOf(a.size, b.size) }) return null
        val widths = rows.map { it.right - it.left }
        if (widths.max() - widths.min() < (if (rows.size == 2) 5f else 1f) * rows.maxOf { it.size }) return null
        if (rows.all { abs(band.right - it.right) <= 1.5f } && rows.map { it.left }.sorted().zipWithNext().all { (a, b) -> b - a > 1.5f }) return DocAlign.RIGHT
        val middles = rows.map { (it.left + it.right) / 2f }
        return if (middles.max() - middles.min() <= 2f) DocAlign.CENTRE else null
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
     * sides) is cut into columns, read left to right, each cut again. So are columns whose lines are at different heights,
     * with no clear gap across both: three lines on each side beside each other (F896). Everything else reads as one flow, top
     * to bottom, unless it shows a [narrow] gutter on a second look: journals set their columns as close as one em, which is taken
     * for a gutter only with five full lines of text at least on either side of it (F990).
     */
    private fun cut(
        items: List<Item>, extent: DocRect, column: Int, out: MutableList<Leaf>, bodySize: Float, fitRight: Float = extent.right, narrow: Boolean = false
    ) {
        if (items.isEmpty()) return
        val em = items.filterIsInstance<Item.Line>().map { it.line.size }.sorted().let { if (it.isEmpty()) bodySize else it[it.size / 2] }
        val gutterMin = (if (narrow) 0.9f else 1.5f) * em
        fun fullLines(g: FloatArray, all: List<Item>): Boolean {
            val long = all.filter { it is Item.Line && it.rect.width >= 12f * em }
            return long.count { it.rect.right in g[0] - 3f * em..g[0] + 0.5f } >= 5 && long.count { it.rect.left in g[1] - 0.5f..g[1] + 2f * em } >= 5
        }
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
        class Group(val bands: MutableList<List<Item>>, var gaps: List<FloatArray>)
        val groups = ArrayList<Group>()
        /** The gutter of [g] when it is two columns of running text: most lines on its left nearly reach it. */
        fun running(g: Group): FloatArray? {
            val all = g.bands.flatten()
            val gap = gutters(g.gaps, all).singleOrNull() ?: return null
            val left = all.filter { it is Item.Line && it.rect.right <= gap[0] + 0.5f }
            return gap.takeIf { left.size >= 3 && left.count { it.rect.right >= gap[0] - 3f * em } >= 0.6f * left.size && all.count { it.rect.left >= gap[1] - 0.5f && it.rect.left <= gap[1] + em } >= 3 }
        }
        /**
         * A short line that ends a paragraph leaves much more room before the other column than the lines round it do, and was read as
         * a row of its own across both columns (F1072): it belongs to the columns above or below it when its words start where theirs do.
         */
        fun joinShortRows() {
            var k = 0
            while (k + 1 < groups.size) {
                val a = groups[k]; val b = groups[k + 1]
                val (big, small) = if (a.bands.size >= b.bands.size) a to b else b to a
                val gap = running(big)
                val rows = small.bands.flatten()
                val own = gutters(small.gaps, rows).singleOrNull()
                val merged = if (gap == null || own == null || small.bands.size > 2 && running(small) == null || abs(own[1] - gap[1]) > 0.6f * em) null else intersect(a.gaps, b.gaps)
                val both = a.bands.flatten() + b.bands.flatten()
                if (merged != null && gap != null && (gutters(merged, both).maxOfOrNull { it[1] - it[0] } ?: 0f) >= 0.8f * (gap[1] - gap[0])) {
                    a.bands += b.bands; a.gaps = merged; groups.removeAt(k + 1); k = maxOf(0, k - 1)
                } else k++
            }
        }
        /**
         * The lines at the head of one column with nothing but a picture beside them: no text on the other side, so each was a row of its
         * own, and the title over both columns took them for its text (F1084). Three or more that lead into that column as its own lines do.
         */
        fun joinHeads() {
            var k = 1
            while (k < groups.size) {
                val g = groups[k]
                val gap = running(g)
                if (gap != null) for (right in listOf(true, false)) {
                    fun mine(r: DocRect) = if (right) r.left >= gap[1] - 0.5f else r.right <= gap[0] + 0.5f
                    val first = g.bands.flatten().filter { mine(it.rect) }.minByOrNull { it.rect.top } as? Item.Line ?: continue
                    var next = first
                    var from = k
                    while (from > 0) {
                        val line = groups[from - 1].bands.singleOrNull()?.singleOrNull() as? Item.Line ?: break
                        val same = mine(line.rect) && abs(line.line.size - first.line.size) < 0.3f && line.rect.left - first.rect.left in -3f * em..3f * em
                        if (!same || next.rect.top - line.rect.bottom > 0.8f * em) break
                        next = line; from--
                    }
                    if (k - from < 3) continue
                    val head = groups.subList(from, k)
                    val gaps = head.fold(g.gaps) { now, h -> intersect(now, h.gaps) }
                    if (gutters(gaps, head.flatMap { it.bands.flatten() } + g.bands.flatten()).isEmpty()) continue
                    g.bands.addAll(0, head.flatMap { it.bands }); g.gaps = gaps
                    head.clear(); k = from
                }
                k++
            }
        }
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
                if (joined > 0f && (narrow || joined >= 0.7f * widest(gutters(gaps, band)) && joined >= 0.7f * widest(gutters(last.gaps, groupItems)))) {
                    last.bands += band; last.gaps = merged; continue
                }
            }
            groups += Group(mutableListOf(band), gaps)
        }
        joinShortRows()
        joinHeads()
        // Flow groups next to each other read as one.
        val flow = ArrayList<Item>()
        var nextColumn = column
        fun flushFlow() {
            if (flow.isEmpty()) return
            val band = extent.copy(top = flow.minOf { it.rect.top }, bottom = flow.maxOf { it.rect.bottom })
            // Lines beside a picture, and a line under that picture with nothing of them above it: two texts, not one (F1073).
            val rows = flow.sortedBy { it.rect.top }
            val at = (4..rows.lastIndex).firstOrNull { k ->
                val over = rows.take(k); val under = rows.drop(k)
                under.first().rect.top - over.maxOf { it.rect.bottom } > 0.8f * em &&
                    (over.minOf { it.rect.left } - under.maxOf { it.rect.right } > em || under.minOf { it.rect.left } - over.maxOf { it.rect.right } > em)
            }
            if (at != null) {
                val over = rows.take(at); val under = rows.drop(at)
                val right = over.minOf { it.rect.left } > under.maxOf { it.rect.right }
                val side = if (right) band.copy(left = over.minOf { it.rect.left }) else band.copy(right = under.minOf { it.rect.left } - em)
                out += Leaf(over, side.copy(bottom = over.maxOf { it.rect.bottom }), nextColumn++, if (right) maxOf(fitRight, extent.right) else side.right)
                out += Leaf(under, band.copy(top = under.minOf { it.rect.top }), nextColumn++, maxOf(fitRight, extent.right))
                flow.clear()
                return
            }
            if (narrow || flow.size < 10) out += Leaf(flow.toList(), band, column, maxOf(fitRight, extent.right))
            else cut(flow.toList(), band, column, out, bodySize, fitRight, narrow = true)
            flow.clear()
        }
        fun beside(g: FloatArray, all: List<Item>): Boolean {
            val left = all.filter { it.rect.right <= g[0] + 0.5f }
            val right = all.filter { it.rect.left >= g[1] - 0.5f }
            val from = maxOf(left.minOf { it.rect.top }, right.minOf { it.rect.top })
            val to = minOf(left.maxOf { it.rect.bottom }, right.maxOf { it.rect.bottom })
            return left.count { it.rect.centreY in from..to } >= 3 && right.count { it.rect.centreY in from..to } >= 3
        }
        for (group in groups) {
            val all = group.bands.flatten()
            val gs = gutters(group.gaps, all)
            val twoSided = gs.firstOrNull()?.let { g -> group.bands.count { b -> b.any { it.rect.right <= g[0] + 0.5f } && b.any { it.rect.left >= g[1] - 0.5f } } } ?: 0
            if (gs.isEmpty() || (group.bands.size < 3 || twoSided < 2) && !beside(gs.first(), all) || narrow && gs.any { !fullLines(it, all) }) { flow += all; continue }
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

    /** What of [text] goes to the next line in one piece: a word, or one letter where a line may end after any (Chinese, Japanese; F990). */
    private fun firstWord(text: String): String {
        val first = if (text.isEmpty()) return text else text.codePointAt(0)
        return if (Character.isIdeographic(first) || first in 0x3040..0x30FF) text.substring(0, Character.charCount(first)) else text.substringBefore(' ')
    }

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
        BULLET.find(text)?.let { m ->
            // "\u2022 CAUTION \u2022" and the page number "- 5 -" have the sign at both ends for its looks: it makes no list (F985).
            val end = text.trimEnd()
            val both = end.length > m.value.length && end.endsWith(m.value.trim()) && end.dropLast(m.value.trim().length).lastOrNull()?.isWhitespace() == true
            return if (both) null else ListStyle.BULLET to m.value
        }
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

    /**
     * The lines of [lines] (top first) that stand round a middle of their own, well in from the column's left, among text set to the
     * left: the day, the place and the hour on a notice (F1079). Three in a row at least, of different widths.
     */
    private fun middleOfTheirOwn(lines: List<TextLine>, band: DocRect): Set<TextLine> {
        val out = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<TextLine, Boolean>())
        fun middle(l: TextLine) = (l.left + l.right) / 2f
        fun fits(l: TextLine) = l.left - band.left > 3f * l.size && !l.invisible && listMarker(l.text) == null
        var k = 0
        while (k < lines.size) {
            var end = k + 1
            while (end < lines.size && abs(middle(lines[end]) - middle(lines[k])) <= 2f && lines[end].baseline - lines[end - 1].baseline < 3f * maxOf(lines[end].size, lines[end - 1].size)) end++
            val run = lines.subList(k, end)
            if (run.size >= 3 && run.all(::fits) && run.maxOf { it.right - it.left } - run.minOf { it.right - it.left } >= run.maxOf { it.size }) out += run
            k = end
        }
        return out
    }

    /**
     * [input], the lines of one block in the column [band], as paragraphs. [align]: how they are all set, for a table's cell,
     * where the other cells of its column say so; null to tell it from each paragraph's own lines.
     */
    private fun paragraphs(
        input: List<TextLine>, band: DocRect, style: (LineRun) -> RunStyle, link: (LineRun) -> String?, bodySize: Float,
        fitRight: Float = band.right, dots: List<DocRect> = emptyList(), hyphens: LineEndHyphen = LineEndHyphen(), align: DocAlign? = null
    ): List<DocParagraph> {
        // Set to the right or the middle, a line's left end says nothing: how much of the room it fills does.
        val byWidth = align == DocAlign.CENTRE || align == DocAlign.RIGHT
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
        val aside = if (align == null) middleOfTheirOwn(lines, band) else emptySet()
        for (line in lines) {
            val para = groups.lastOrNull()
            val prev = para?.last()
            val joins = prev != null && (prev in aside) == (line in aside) && run {
                val byWidth = byWidth || line in aside
                val size = maxOf(prev.size, line.size)
                val step = line.baseline - prev.baseline
                val sameSize = abs(prev.size - line.size) <= 0.12f * size
                val stepOk = step >= 0.85f * size && step <= 1.75f * size
                val marker = listMarker(line.text) != null
                val boldChange = allBold(prev) != allBold(line)
                val paraLeft = if (para.size >= 2) para[1].left else null
                val firstMarker = listMarker(para.first().text)
                val leftOk = when {
                    byWidth -> true
                    paraLeft != null -> abs(line.left - paraLeft) <= tolerance(line)
                    // A list whose lines wrap back under the marker (F951): the item goes on unless its sentence ended there.
                    abs(line.left - prev.left) <= tolerance(line) -> firstMarker == null ||
                        !hangs && !(prev.text.trimEnd().lastOrNull().let { it != null && it in SENTENCE_END } && line.text.firstOrNull { it.isLetterOrDigit() }?.isLowerCase() != true)
                    firstMarker != null -> line.left > prev.left && line.left - prev.left <= 4f * size
                    // First-line indent: the second line starts left of the first.
                    else -> line.left < prev.left && prev.left - line.left <= 5f * size
                }
                val hyphen = prev.text.endsWith("-") || prev.text.endsWith(LineEndHyphen.SOFT)
                // (In a narrow cell a short line is only one before a long word.)
                val short = !hyphen && align == null && prev.right < band.right - band.width * 0.5f
                // The line broke early on purpose when the next line's first word would have fitted after it.
                val firstWord = line.runs.first().let { r -> val w = firstWord(r.text); (r.right - r.left) * w.length / r.text.length.coerceAtLeast(1) }
                val end = if (byWidth) band.left + prev.right - prev.left else prev.right
                val roomLeft = !hyphen && end + 0.3f * size + firstWord * 1.25f < maxOf(fitRight, band.right) - 1f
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
            // A line that happens to stand in the middle of its column, but starts where the lines round it do, is set to the left like them (F1071).
            val withOthers = align ?: if (g.first() in aside) DocAlign.CENTRE else DocAlign.LEFT.takeIf {
                val others = lines.filter { it !in g && g.all { l -> abs(l.left - it.left) <= 1.5f } }
                others.size >= 2 && (others + g).let { all -> all.maxOf { it.right } - all.minOf { it.right } > 2f * g.first().size }
            }
            var p = paragraphOf(g, band, style, link, hyphens, withOthers).copy(baseline = g.first().baseline, lastBaseline = g.last().baseline)
            if (justified && p.align == DocAlign.LEFT && g.size >= 2 && g.dropLast(1).all { band.right - it.right <= 1.5f }) p = p.copy(align = DocAlign.JUSTIFY)
            previous?.let { prev ->
                val step = g.first().baseline - prev.last().baseline
                p = p.copy(spaceBefore = (step - prev.last().size * 1.2f).coerceIn(0f, 72f), gapBefore = step)
            }
            out += withHeading(p, bodySize)
            previous = g
        }
        if (align == null) besidePicture(out, band)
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

    /** [lines] (top first) as one paragraph: runs joined, a word split with a hyphen at a line's end made whole ([hyphens]). */
    private fun paragraphOf(
        lines: List<TextLine>, band: DocRect, style: (LineRun) -> RunStyle, link: (LineRun) -> String?, hyphens: LineEndHyphen = LineEndHyphen(), align: DocAlign? = null
    ): DocParagraph {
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
                if (last != null) when (hyphens.between(runs.takeLast(4).joinToString("") { it.text }, line.text)) {
                    LineEndHyphen.Join.SPLIT_WORD -> runs[runs.lastIndex] = last.copy(text = last.text.dropLast(1))
                    LineEndHyphen.Join.COMPOUND -> Unit
                    LineEndHyphen.Join.SPACE -> if (!last.text.endsWith(' ')) runs[runs.lastIndex] = last.copy(text = last.text + " ")
                }
            }
            starts[i] = runs.sumOf { it.text.length }
            line.runs.forEachIndexed { k, r -> add((if (k > 0 && r.spaceBefore) " " else "") + r.text, onLine(style(r), r, line), link(r)) }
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
        val markStyle = marker?.let { onLine(style(first.runs.first()), first.runs.first(), first) }
        val places = lines.mapIndexed { i, l -> LinePlace(if (i == 0) 0 else (starts[i] - dropped).coerceAtLeast(0), if (i == 0) textLeft else l.left, l.right, l.baseline) }
        val tabs = lines.flatMapIndexed { i, l -> l.runs.filterIndexed { k, r -> k > 0 && r.text.startsWith('\t') && (i > 0 || r.left > textLeft + 0.5f) }.map { it.left } }
        val rest = if (lines.size >= 2) lines.drop(1).minOf { it.left } else first.left
        val size = first.size.coerceAtLeast(1f)
        val steps = lines.zipWithNext { a, b -> b.baseline - a.baseline }.sorted()
        val nonLast = lines.dropLast(1)
        val justified = lines.size >= 3 && nonLast.count { band.right - it.right <= 1.5f } >= nonLast.size * 0.8f &&
            lines.last().right < band.right - 1.5f
        val centred = if (align != null) align == DocAlign.CENTRE
        else lines.all { l ->
            val before = l.left - band.left
            val after = band.right - l.right
            // An indented line that nearly reaches the other side is not in the middle.
            abs((l.left + l.right) / 2f - band.centreX) <= maxOf(2f, band.width * 0.02f) && before > 1.5f * size && after > 0.5f * before
        }
        val right = if (align != null) align == DocAlign.RIGHT else !centred && lines.all { band.right - it.right <= 2f && it.left - band.left > band.width * 0.3f }
        val markerText = marker?.second?.trim().orEmpty()
        val markerWidth = if (marker != null) {
            // Where the later lines start: under the words when the list hangs, else where they are.
            (if (lines.size >= 2 && abs(rest - textLeft) > 1f) rest - first.left else textLeft - first.left).coerceAtLeast(0f)
        } else 0f
        val indentLeft = if (marker != null) (first.left - band.left + markerWidth).coerceAtLeast(0f) else (rest - band.left).coerceAtLeast(0f)
        // Lines set to a middle of their own, off the one of their wide column (the words beside a poster's picture): the room either
        // side of that middle is theirs, or a changed line went to the middle of the page (F1079).
        val off = if (align == DocAlign.CENTRE) (lines.minOf { it.left } + lines.maxOf { it.right }) / 2f - band.centreX else 0f
        val aside = abs(off) > maxOf(2f, band.width * 0.02f)
        return DocParagraph(
            runs = runs,
            region = DocRect(lines.minOf { it.left }, lines.minOf { it.top }, lines.maxOf { it.right }, lines.maxOf { it.bottom }),
            align = when { centred -> DocAlign.CENTRE; right -> DocAlign.RIGHT; justified -> DocAlign.JUSTIFY; else -> DocAlign.LEFT },
            indentLeft = if (aside) (2f * off).coerceAtLeast(0f) else if (centred || right) 0f else indentLeft,
            indentRight = if (aside) (-2f * off).coerceAtLeast(0f) else 0f,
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

    /**
     * Lines under each other that all begin at one place and end at one place are text run round a picture, not centred text, also when
     * their narrow column stands in the middle of the wide one (F989): a changed line was set across the whole width, over both pictures.
     */
    private fun besidePicture(paragraphs: MutableList<DocParagraph>, band: DocRect) {
        fun same(a: LinePlace, b: LinePlace) = abs(a.left - b.left) <= 1f && abs(a.right - b.right) <= 1f
        var i = 0
        while (i < paragraphs.size) {
            val first = paragraphs[i].takeIf { it.align == DocAlign.CENTRE }?.places?.firstOrNull()
            var end = i
            if (first != null) while (end < paragraphs.size && paragraphs[end].let { p -> p.align == DocAlign.CENTRE && p.places.all { same(it, first) } }) end++
            if (first != null && (i until end).sumOf { paragraphs[it].lineCount } >= 3) for (k in i until end) paragraphs[k] = paragraphs[k].copy(
                align = if (paragraphs[k].lineCount >= 2) DocAlign.JUSTIFY else DocAlign.LEFT,
                indentLeft = (first.left - band.left).coerceAtLeast(0f), indentRight = (band.right - first.right).coerceAtLeast(0f)
            )
            i = maxOf(end, i + 1)
        }
    }

    /** [style], that of [run], with how much higher or lower than [line]'s baseline it stands: a form's answer is often a little off the line of its label (F975). */
    private fun onLine(style: RunStyle, run: LineRun, line: TextLine): RunStyle {
        val up = line.baseline - run.baseline
        return if (style.rise != 0f || style.script != PdfTextEditor.Script.NONE || run.span.invisible || abs(up) < 0.4f) style else style.copy(rise = (up * 10f).roundToInt() / 10f)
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
