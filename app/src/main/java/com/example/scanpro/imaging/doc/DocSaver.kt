package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.PdfToolsEngine
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.PdfWordReader
import com.example.scanpro.imaging.PdfTextEditor.BlockShift
import kotlin.math.abs
import com.example.scanpro.imaging.PdfTextEditor.Edit
import com.example.scanpro.imaging.PdfTextEditor.LineRun
import com.example.scanpro.imaging.PdfTextEditor.Part
import com.example.scanpro.imaging.PdfTextEditor.StyledRange
import com.example.scanpro.imaging.ShapedTextLayer
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.util.Matrix
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import java.io.File

/**
 * Document mode's save (plan §4, R2): the blocks the user changed ([TextBlock.dirty]) are cut out of the page (their
 * letters taken out of the content, never covered) and laid out again by [DocLayout] in the PDF's own fonts; the text
 * below them in the same column band moves down when they grew and up when they shrank ([BlockShift]: the same letters,
 * raised or lowered), with the pictures and rules among it (`cm`); a drawing, filled box, form field or clip in the way
 * stops the flow and is reported. What is pushed past the bottom margin continues on a page inserted after (same size,
 * running heads and feet copied). Links move with their text; one in an edited block stays only if its words do.
 * Afterwards the words that left the document are scrubbed from alternative texts and the structure tree.
 *
 * Untouched pages are not rewritten. The caller saves the whole document ([saveTo]), never incrementally, so nothing
 * cut survives in an older revision.
 */
internal object DocSaver {
    data class Options(
        val unicodeFont: (PDDocument) -> PDFont? = { null },
        val shaper: PdfTextEditor.Shaper? = null,
        val fonts: PdfTextEditor.FontSource? = null,
        val background: PdfTextEditor.Background? = null,
        /** Also clear bookmark titles, document details and other notes that quote removed words (R3; the save step's switch). */
        val scrubMentions: Boolean = true,
        /** Reads and writes the JPEG of a scanned page whose OCR text is edited (R6); null: such pages can't be edited. */
        val scanCodec: DocScanPatch.Codec? = DocScanPatch.AndroidCodec,
        /** Makes the image of a picture put in place of another. */
        val imageSource: DocImages.Source = DocImages.AndroidSource
    )

    /** The RichFonts the save measures and draws [doc]'s changed text with, for [options]; the screen makes the same (R5). */
    fun richFonts(doc: PDDocument, options: Options) = PdfTextEditor.RichFonts(doc, options.unicodeFont, options.shaper, options.fonts)

    /**
     * The [DocLayout.TextShaper] the save lays [page]'s changed blocks out with (R5): every run is noted first, so each
     * style's font is chosen for all its text (the PDF's font, a standard one, the shaper for Indian scripts), then the
     * runs are measured shaped. The screen calls this with the same [rich] fonts for the same page, so its line breaks
     * are the save's.
     */
    fun shaperFor(rich: PdfTextEditor.RichFonts, page: DocPage): DocLayout.TextShaper {
        for (b in page.editBlocks) {
            if (!b.dirty && b.kind != BlockKind.SHAPED) continue
            for (p in b.paragraphs) {
                p.runs.forEach { rich.prepare(page.index, it.style, it.text) }
                p.runs.firstOrNull()?.let { rich.prepare(page.index, p.markerStyle ?: it.style, DocLayout.markerText(p).ifEmpty { "•" }) }
            }
        }
        return rich.measure(page.index)
    }

    /** Which of [b]'s paragraphs stay as they are on the page (the user did not change them), given the [original] page. */
    fun keeps(b: TextBlock, original: DocPage?): (DocParagraph) -> Boolean {
        val keepable = if (b.dirty) extractedBlock(b, original)?.paragraphs.orEmpty() else emptyList()
        return { p -> keepable.any { p.unchangedFrom(it) } }
    }

    /** [b], a text block or a table's cell, as it was extracted from the page; null for a new block. */
    fun extractedBlock(b: TextBlock, original: DocPage?): TextBlock? = original?.editBlock(b.id)

    /** Why text below an edit did not move with it. */
    enum class StopReason {
        DRAWING, FILLED_BOX, FORM_FIELD, NESTED_DRAWING, SCANNED_TEXT, TABLE_OVERFLOW,
        /** A curved or slanted drawing lies across the table's cells, so its rows keep their height (the changed cell is still saved). */
        TABLE_SHAPE
    }

    data class FlowStop(val page: Int, val blockId: Int, val reason: StopReason)

    data class Report(
        val edited: Int,
        /** Blocks moved up or down on their page. */
        val shifted: Int,
        /** Pages inserted for text that no longer fits, as indices in the saved document. */
        val newPages: List<Int>,
        val stops: List<FlowStop>,
        /** Blocks left out: hidden OCR text not on a scan, or a scan that could not be changed (see [scanFailed]). */
        val skipped: List<Int>,
        val linksKept: Int,
        val linksDropped: Int,
        /** Notes and markup on edited text, taken off. */
        val annotationsDropped: Int,
        /** Alternative texts and structure entries taken out because they held words no longer in the document. */
        val scrubbed: Int,
        val outcome: PdfTextEditor.Outcome?,
        /** Bookmarks, document details and notes that quote removed words: cleared when [Options.scrubMentions], else left (R3). */
        val mentions: Int = 0,
        /** Scanned pages (R6): OCR blocks retyped; ones too long for their lines (left as they were); ones that could not be changed. */
        val scanEdited: Int = 0,
        val scanTooLong: List<FlowStop> = emptyList(),
        val scanFailed: List<FlowStop> = emptyList(),
        /** How far down each block that moved now is, by page and block id: where a screen showing the saved page finds it. */
        val moved: Map<Int, Map<Int, Float>> = emptyMap(),
        /** Pictures moved, resized, replaced or deleted; and the pages with one that could not be changed. */
        val imagesChanged: Int = 0,
        val imagesFailed: List<Int> = emptyList(),
        /** How far down each picture that moved with the text now is, by page and picture id: as [moved] for blocks. One placed by hand never is. */
        val movedImages: Map<Int, Map<Int, Float>> = emptyMap(),
        /** The pages with a picture that was taken off or replaced, or with changed words, whose hidden words (OCR text) could not be cut: they stay in the file. */
        val hiddenWordsLeft: List<Int> = emptyList(),
        /** How many pages the saved document has. */
        val pageCount: Int = 0,
        /** Where the text of each block's column goes on to a page inserted after its own, by page and block id ([moved] is before that). */
        val jumps: Map<Int, Map<Int, List<PageJump>>> = emptyMap(),
        /** Where what was put in is in the saved PDF: the first cell of a new table, row or column, or an empty page. */
        val landing: Landing? = null,
        /** Why a row, a column or a table could not be added or taken out; the page is then as it was without it. */
        val refused: StopReason? = null,
        /** The pages nothing was changed on, by their number in the saved PDF: the number they had. */
        val untouched: Map<Int, Int> = emptyMap()
    )

    /** A place on page [page] of the saved PDF, in display points. */
    data class Landing(val page: Int, val x: Float, val y: Float)

    /**
     * Lines [from] points down (and lower) are [offset] further down, on the page inserted number [sheet] (from 0) after their own;
     * sheet -1: on their own page, where blank room above them took up part of what the text above grew by (F1066).
     */
    data class PageJump(val from: Float, val sheet: Int, val offset: Float)

    /**
     * A line (or anything moved whole) of a column, as if the page had no end; only one that [moves] can start a new page.
     * [down] is how much lower it is than it was: no further up than that can it go again. [held]: it is below something that
     * does not move, and stays with that. [row]: a table's, which stays as far from the next one as it is.
     */
    class FlowPart(val top: Float, val bottom: Float, val moves: Boolean, val down: Float = if (moves) Float.MAX_VALUE else 0f, val held: Boolean = false, val row: Boolean = false)

    /**
     * How far down a column may reach: at its usual foot, a little into the margin, and as far as anything may go; and on a page put in
     * after its own, where nothing is under it (F1084: a title over two columns went on to four pages, a line on each).
     */
    class Floors(val usual: Float, val most: Float, val next: Float = usual) {
        val near: Float get() = usual + 0.4f * (most - usual)
    }

    /**
     * Where a column of [parts] (top first) is on the page after its text grew, when it no longer fits as it is (F1066): a line or
     * two go into the margin; else blank room between the lines further down takes up the growth, the nearest first, so a form, a
     * certificate or a poster keeps its one page; else it goes on to a new page ([pageJumps]). [stop] is the top of something that
     * does not move: what is above it comes as near to where it was as the room allows. No jumps when everything is simply as far
     * down as the text grew. [room]: how far down it may go when what is under it can go down as well (F1074); [Fitted.longer] when it does.
     * [tops]: where it may begin on each new page, under what other columns have put there.
     */
    fun fit(parts: List<FlowPart>, floors: Floors, pageTop: Float, stop: Float? = null, room: Float? = null, tops: (Int) -> Float = { pageTop }): Fitted {
        if (room != null && room > floors.usual) fit(parts, Floors(room, room), pageTop).let { f -> if (f.sheet.none { it >= 0 }) return f.also { it.longer = true } }
        val off = FloatArray(parts.size)
        if (stop != null) parts.indices.filter { !parts[it].held }.let { free -> spare(free.map(parts::get), stop)?.forEachIndexed { k, o -> off[free[k]] = o } }
        val sheet = IntArray(parts.size) { -1 }
        fun low(floor: Float) = parts.indices.any { parts[it].moves && parts[it].bottom + off[it] > floor + 0.5f }
        if (low(floors.usual) && low(floors.near)) {
            val spared = if (stop != null) null else listOf(floors.near, floors.most).firstNotNullOfOrNull { f -> (spare(parts, f) ?: off).takeIf { s -> parts.indices.none { parts[it].moves && parts[it].bottom + s[it] > f + 0.5f } } }
            if (spared != null) spared.copyOf().copyInto(off) else {
                // (A changed table that reaches a little into the margin stays whole: its last words went to the next page without it, F1084.)
                val foot = maxOf(floors.usual, minOf(floors.most, parts.filter { !it.moves }.maxOfOrNull { it.bottom } ?: 0f))
                val jumps = pageJumps(parts.mapIndexed { k, p -> FlowPart(p.top + off[k], p.bottom + off[k], p.moves) }, floors.next, pageTop, foot, tops)
                for (k in parts.indices) jumps.lastOrNull { parts[k].top + off[k] >= it.from }?.let { off[k] += it.offset; sheet[k] = it.sheet }
            }
        }
        val out = ArrayList<PageJump>()
        for (k in parts.indices) {
            val last = out.lastOrNull()
            if (sheet[k] != (last?.sheet ?: -1) || abs(off[k] - (last?.offset ?: 0f)) > 0.01f) out += PageJump(parts[k].top, sheet[k], off[k])
        }
        return Fitted(off, sheet, out)
    }

    /** What [fit] found: how much further down each part is, on which sheet, and the same as the places where that changes ([jumps]). */
    class Fitted(val offset: FloatArray, val sheet: IntArray, val jumps: List<PageJump>) {
        /** It reaches down to where the column under it was, or further. */
        var longer = false
    }

    /**
     * How far down text of the column [band] of [page] may go whose usual foot is [floor]: most of all to the page's very edge, to its
     * running foot, to what is drawn or to be filled in there ([drawn]), or to the blocks [below] it. [next]: where the page's text ends.
     */
    fun floorsOf(page: DocPage, band: DocRect, floor: Float, drawn: List<DocRect>, below: List<DocBlock>, next: Float): Floors {
        val foot = page.textBlocks.filter { it.kind == BlockKind.HEADER_FOOTER && !it.atTop }.minOfOrNull { it.region.top - 4f } ?: Float.MAX_VALUE
        // (A table's own lines go with it.)
        fun ofTable(r: DocRect) = page.tables.any { t -> t.region.let { r.left >= it.left - 6f && r.right <= it.right + 6f && r.top >= it.top - 6f && r.bottom <= it.bottom + 6f } }
        val things = drawn.filter { it.left < band.right && it.right > band.left && it.bottom > floor + 1f && !ofTable(it) }.minOfOrNull { (if (it.top >= floor - 1f) it.top else it.bottom) - 3f } ?: Float.MAX_VALUE
        return Floors(floor, maxOf(floor, minOf(page.height - EDGE, minOf((below.minOfOrNull { it.region.top } ?: Float.MAX_VALUE) - 2f, foot, things))), maxOf(floor, next))
    }

    /**
     * How much each of [parts] goes up again so that the last of them ends at [floor], or as near to it as the blank room between
     * them allows; null when they end above it as they are. Room no larger than that between two paragraphs is left alone.
     */
    private fun spare(parts: List<FlowPart>, floor: Float): FloatArray? {
        val need = (parts.filter { it.moves }.maxOfOrNull { it.bottom } ?: return null) - floor
        if (need <= 0.5f) return null
        val keep = (0.9f * (parts.map { it.bottom - it.top }.filter { it in 4f..30f }.sorted().let { it.getOrNull(it.size / 2) } ?: 12f)).coerceIn(6f, 14f)
        val most = FloatArray(parts.size)
        var least = Float.MAX_VALUE
        for (k in parts.indices.reversed()) { least = minOf(least, parts[k].down); most[k] = maxOf(least, 0f) }
        val off = FloatArray(parts.size)
        // The blank room first; then, for the little that is left, the lines themselves come a shade closer together.
        for (tight in listOf(0f, TIGHTER)) {
            var saved = 0f
            var foot = Float.MAX_VALUE
            var row = 0f
            for ((k, p) in parts.withIndex()) {
                if (p.moves && foot != Float.MAX_VALUE && p.top > foot - 0.3f * keep) {
                    val room = minOf(maxOf(p.top - foot - keep, if (p.bottom - p.top < 30f && !p.row) tight * (p.top - row) else 0f), need - saved, most[k] - saved)
                    if (room > if (tight == 0f) 0.5f else 0.05f) saved += room
                }
                off[k] = -saved
                if (foot == Float.MAX_VALUE || p.top > foot - 0.3f * keep) row = p.top
                foot = if (foot == Float.MAX_VALUE) p.bottom else maxOf(foot, p.bottom)
            }
            if (saved >= need - 0.5f) break
        }
        return off
    }

    /** How much closer together lines may come so that a page keeps its text, as a share of the distance between them. */
    private const val TIGHTER = 0.06f

    /**
     * Where a column of [parts] (top first) goes on to new pages: the first part past [foot] (on its own page; [floor] on the others)
     * starts one at [pageTop], and so on; lower down where [tops] says that another column's text is there already, or on the page after.
     */
    fun pageJumps(parts: List<FlowPart>, floor: Float, pageTop: Float, foot: Float = floor, tops: (Int) -> Float = { pageTop }): List<PageJump> {
        val first = parts.indexOfFirst { it.moves && it.bottom > foot + 0.5f }
        if (first < 0) return emptyList()
        val out = ArrayList<PageJump>()
        fun open(p: FlowPart, next: Int) {
            var sheet = next
            while (tops(sheet) > pageTop + 0.5f && tops(sheet) + p.bottom - p.top > floor + 0.5f) sheet++
            out += PageJump(p.top, sheet, tops(sheet) - p.top)
        }
        open(parts[first], 0)
        for (p in parts.drop(first)) {
            val last = out.last()
            if (p.bottom + last.offset > floor + 0.5f && p.top + last.offset > tops(last.sheet) + 0.5f) open(p, last.sheet + 1)
        }
        return out
    }

    /**
     * What of the unchanged table [t] goes to a new page together (top and bottom of each): every row by itself, as in a word processor,
     * rows that share a cell together; the whole table when something [drawn] in it (a line down all of it) can't be taken apart (F1081).
     */
    fun rowParts(t: DocTable, drawn: List<DocRect>): List<Pair<Float, Float>> {
        val edges = t.rowEdges
        val whole = listOf(t.region.top to t.region.bottom)
        if (!t.ruled || edges.size != t.rows + 1 || t.rows < 2) return whole
        val cuts = (1 until t.rows).filter { r -> t.cells.none { it.row < r && it.row + it.rowSpan > r } }
        if (cuts.isEmpty()) return whole
        val at = (listOf(0) + cuts + t.rows).map { edges[it] }
        val parts = at.zipWithNext()
        return if (drawn.all { partOf(parts, it) >= 0 }) parts else whole
    }

    /** Which of [parts] (a table's rows, top and bottom) the line or shading [r] is in: one between two rows closes the upper one. -1 when it is in more than one. */
    fun partOf(parts: List<Pair<Float, Float>>, r: DocRect): Int =
        parts.indices.firstOrNull { k -> r.top >= parts[k].first - 3f && r.bottom <= parts[k].second + 3f } ?: -1

    /** How far down the column text of [page] may reach, and where it starts on a new page. */
    fun flowLimits(page: DocPage, margin: Float): Pair<Float, Float> {
        val footerTop = page.textBlocks.filter { it.kind == BlockKind.HEADER_FOOTER && !it.atTop }.minOfOrNull { it.region.top }
        return minOf(page.height - margin, (footerTop ?: Float.MAX_VALUE) - 4f) to
            (page.blocks.filter { it !is TextBlock || it.kind != BlockKind.HEADER_FOOTER }.minOfOrNull { it.region.top } ?: margin)
    }

    /**
     * Loads [input], saves [model]'s changes into it and writes it whole to [output] (never an incremental update). The
     * document is worked on in a scratch file ([PdfToolsEngine.openPdf]): held in memory, a long scan took its whole size
     * of the little that an app is given.
     */
    fun saveTo(input: File, model: DocModel, output: File, options: Options = Options(), original: DocModel? = null, margin: Float? = null): Report =
        PdfToolsEngine.openPdf(input).use { doc ->
            val report = save(doc, model, options, original, margin)
            output.outputStream().use { doc.save(it) }
            report.copy(pageCount = doc.numberOfPages)
        }

    // ---- planning ----------------------------------------------------------------------------------------------

    /** A piece of the flow: one line of text (re-laid or as it is) or one table or picture or rule, moved as a whole. */
    private class Unit(
        val owner: Any, val top: Float, val bottom: Float,
        val laid: DocLayout.Line? = null, val para: DocLayout.Para? = null,
        var runs: List<Pair<LineRun, Float>> = emptyList(), val obj: DocObjects.PageObject? = null,
        /** Where it is drawn: [dy] below where it was (for a re-laid line: below where it was laid). */
        var dy: Float = 0f,
        /** -1: on its page; else the continuation page it goes to. */
        var cont: Int = -1,
        /** How far to the right [obj] goes: a bullet drawn as a shape, with its item's indent (F1052). */
        val dx: Float = 0f,
        /** A form field that goes with the text round it (F1067). */
        val field: FixedItem.Widget? = null,
        /** The table's row (or the whole table) this line or shading goes with, to a new page too (F1081). */
        val with: Unit? = null
    )

    private class PagePlan(val page: DocPage) {
        /** The words taken off the page, by which letters of the page's text they are. */
        val cut = LinkedHashMap<Part, LineRun>()
        val units = ArrayList<Unit>()
        /** How far down the words that stay go. */
        val shifts = HashMap<Part, Float>()
        val objectMoves = HashMap<DocObjects.PageObject, Float>()
        val objectRemoves = HashSet<DocObjects.PageObject>()
        /** Lines, boxes and clips written again taller or shorter where they are: a table's grid and shading, a clip its words outgrow. */
        val stretches = HashMap<DocObjects.PageObject, DocObjects.Stretch>()
        val objectOwner = HashMap<DocObjects.PageObject, Any>()
        val dirty = HashSet<Int>()
        /** The changed blocks and cells laid out again, by their ids, and the page's words as they were. */
        val again = HashMap<Int, Relaid>()
        var lines: List<PdfTextEditor.TextLine> = emptyList()
        var continuations = 0
        /** Where each block's column goes on to a page inserted after, by block id. */
        val jumps = HashMap<Int, List<PageJump>>()
        var source: PDPage? = null
        var byBlock: Map<Int, List<Pair<LineRun, Float>>> = emptyMap()
        val shiftOf = HashMap<Any, Float>()
        val contOf = HashMap<Any, Pair<Int, Float>>()
        /** The form fields that go with the text: the page inserted after this one that each is on (-1: none) and how far down it goes. */
        val fields = LinkedHashMap<FixedItem.Widget, Pair<Int, Float>>()
        /** How far down what is at a height in a changed table goes, by the table's id. */
        val inTable = HashMap<Int, (Float) -> Float>()
        /** Tables with a changed cell (R7). */
        val dirtyTables = HashSet<Int>()
        /** Where a row, column or table was that is taken out. */
        val removed = ArrayList<DocRect>()
        /** What the columns done so far have put on the pages inserted after this one: where each piece is, and on which of them (F1084). */
        val reached = ArrayList<Pair<Int, DocRect>>()
        /** How far down, at least, the columns done so far take what is drawn under more than one of them. */
        val least = HashMap<DocObjects.PageObject, Float>()
        /** Lines and shading drawn for a new table, row or column: the box, its colour, and the page inserted after it that it is on (-1: the page itself). */
        val drawn = ArrayList<Triple<DocRect, Int, Int>>()
        /** Where what was put in is, and on which of those pages. */
        var landing: Triple<Float, Float, Int>? = null
        var refused: StopReason? = null
        /** The page's pictures as the page content draws them now, with their ids in the model. */
        var pictures: Map<DocObjects.PageObject, Int> = emptyMap()
    }

    /**
     * Saves [edited]'s changed blocks into [doc] (in place; the caller writes it whole). [original] is the model as
     * extracted from [doc] before any change (extracted again when null): paragraphs equal to one of it are kept as
     * they are on the page.
     */
    fun save(doc: PDDocument, edited: DocModel, options: Options = Options(), original: DocModel? = null, givenMargin: Float? = null): Report {
        val before = original ?: DocExtractor.extract(doc)
        // What a page has no room for any more goes on to the next, where that can take it (F1038).
        val margin = givenMargin ?: bottomMargin(edited)
        val flowed = runCatching {
            val fonts by lazy { richFonts(doc, options) }
            DocFlow.flow(edited, before, margin) { page, from -> fonts.again().borrow(from); shaperFor(fonts, page) }
        }.getOrElse { DocFlow.Result(edited, emptyMap()) }
        val model = flowed.model
        // Page objects: pages put in on the way change the numbers.
        val pages = (0 until doc.numberOfPages).map { doc.getPage(it) }
        var landed: Triple<PDPage, Float, Float>? = null
        var report = saveText(doc, model, options, before, margin, flowed.fontsFrom) { page, x, y -> landed = Triple(page, x, y) }
        // Pictures the person put on a page lie over what it has: drawn last of all.
        for (page in model.pages) {
            val made = page.images.filter { it.isNew && !it.deleted }.ifEmpty { continue }
            val at = pages.getOrNull(page.index) ?: continue
            val failed = DocImages.add(doc, at, made, options.imageSource)
            report = report.copy(imagesChanged = report.imagesChanged + made.size - failed, imagesFailed = if (failed > 0) report.imagesFailed + page.index else report.imagesFailed)
            if (failed < made.size) dropStalePictures(at)
        }
        for (page in model.pages.filter { it.blanksAfter > 0 }) {
            val at = pages.getOrNull(page.index) ?: continue
            // After the pages its text goes on to.
            val last = doc.getPage((pages.getOrNull(page.index + 1)?.let { doc.pages.indexOf(it) } ?: doc.numberOfPages) - 1)
            repeat(page.blanksAfter) {
                val blank = PDPage(at.mediaBox).apply { cropBox = at.cropBox; rotation = at.rotation; resources = PDResources() }
                doc.pages.insertAfter(blank, last)
                landed = Triple(blank, 0f, 0f)
            }
        }
        val was = before.pages.associateBy { it.index }
        return report.copy(
            landing = landed?.let { (page, x, y) -> doc.pages.indexOf(page).takeIf { it >= 0 }?.let { Landing(it, x, y) } },
            untouched = model.pages.filter { p -> p.editBlocks.none { it.dirty } && p.tables.none { it.change != null } && p.images == was[p.index]?.images }
                .mapNotNull { p -> pages.getOrNull(p.index)?.let { doc.pages.indexOf(it) }?.takeIf { it >= 0 }?.let { it to p.index } }.toMap()
        )
    }

    /** [save] but for the pictures and pages put in; [landed] is told where a new table, row or column is. */
    private fun saveText(doc: PDDocument, model: DocModel, options: Options, before: DocModel, margin: Float, fontsFrom: Map<Int, Int>, landed: (PDPage, Float, Float) -> kotlin.Unit): Report {
        val rich = richFonts(doc, options).borrow(fontsFrom)
        val stops = ArrayList<FlowStop>()
        val skipped = ArrayList<Int>()
        val plans = ArrayList<PagePlan>()
        val cutTexts = ArrayList<String>()
        // 0. Pictures the person moved, resized, replaced or deleted: first, so the text is planned on the page as it
        // then is. A picture taken off or replaced leaves the page's resources too ([DocImages]), and the page's stored
        // thumbnail, which still shows it, goes with it.
        var imagesChanged = 0
        var picturesGone = 0
        val imagesFailed = ArrayList<Int>()
        // Where pictures were taken off or replaced: the hidden words recognised in them go too (steps 2 and 4c).
        val removedPictures = ArrayList<RemovedPictures>()
        val hiddenWordsLeft = ArrayList<Int>()
        for (page in model.pages) {
            if (page.index !in 0 until doc.numberOfPages) continue
            val was = before.pages.firstOrNull { it.index == page.index }?.images.orEmpty().associateBy { it.id }
            val changed = page.images.filter { was[it.id] != null && was[it.id] != it }
            if (changed.isEmpty()) continue
            val result = runCatching { DocImages.apply(doc, page.index, changed, options.imageSource) }.getOrElse { DocImages.Result(0, changed.map { it.id }) }
            imagesChanged += result.changed
            if (result.failed.isNotEmpty()) imagesFailed += page.index
            if (result.changed > 0) dropStalePictures(doc.getPage(page.index))
            // A picture taken off or replaced: what was written about it (its alternative text) goes with it, here,
            // since the scrub of removed words knows only of words cut out of the text.
            if (result.marked.isNotEmpty()) runCatching { DocImages.unlabel(doc, doc.getPage(page.index), result.marked) }
            picturesGone += result.gone
            val gone = changed.filter { (it.deleted || it.replacement != null) && it.id !in result.failed }.map { it.id }.toSet()
            if (gone.isNotEmpty()) removedPictures += RemovedPictures(
                page.index, doc.getPage(page.index), was.values.filter { it.id in gone }.map { it.rect }, was.values.filter { it.id !in gone }.map { it.rect }
            )
        }
        // Page pictures kept in the document's XMP details show the pages as they were.
        if (picturesGone > 0) DocImages.dropXmpThumbnails(doc)
        // Scanned pages: their edited OCR blocks are patched into the photo after the rest (R6); the page objects are
        // kept because continuation pages inserted before them renumber the pages.
        val scans = model.pages.filter { p -> p.index in 0 until doc.numberOfPages && p.textBlocks.any { it.dirty && it.kind == BlockKind.OCR } }
            .map { it to doc.getPage(it.index) }
        for (page in model.pages) {
            if (page.editBlocks.none { it.dirty && it.kind != BlockKind.OCR } && page.tables.none { it.change != null } || page.index !in 0 until doc.numberOfPages) continue
            plans += plan(doc, page, before.pages.firstOrNull { it.index == page.index }, rich, margin, stops, skipped, cutTexts)
        }
        if (plans.isEmpty() && scans.isEmpty() && removedPictures.isEmpty()) return Report(0, 0, emptyList(), stops, skipped, 0, 0, 0, 0, null, imagesChanged = imagesChanged, imagesFailed = imagesFailed)

        // 1. Pictures and rules: moved, or taken out for a continuation page (before the text, whose rewrite renumbers).
        val copies = HashMap<DocObjects.PageObject, List<Any>>()
        for (plan in plans) {
            val charts = chartsOf(plan)
            // The words of a chart that goes now go with it.
            val moved = plan.objectMoves.keys.filter { it.kind == DocObjects.Kind.FORM && it !in charts }.map { it.firstOp }.toSet()
            if (moved.isNotEmpty()) for (r in plan.lines.flatMap { it.runs }) if (r.span.form in moved) plan.shifts.remove(r.part)
            copies += DocObjects.rewrite(doc, plan.page.index, plan.objectMoves - charts, plan.objectRemoves, plan.stretches)
        }

        // 2. The text on the edited pages themselves.
        val edits = ArrayList<Edit>()
        val shifts = ArrayList<BlockShift>()
        val hiddenCuts = HashMap<PagePlan, DocScanPatch.HiddenCut>()
        for (plan in plans) {
            val i = plan.page.index
            val spans = PdfTextEditor.spans(doc, i)
            val number = renumbered(plan, spans)
            fun now(part: Part): Part? = number(part.span)?.let { part.copy(span = it) }
            val visible = plan.cut.entries.mapNotNull { (k, r) -> now(k)?.let { it to r } }.toMap().filterKeys { !spans[it.span].invisible }
                .entries.sortedWith(compareBy({ it.key.span }, { it.key.letters?.first ?: 0 }))
            // The hidden words over a picture taken off or replaced, and those a recognition once read from print that is
            // written anew here (F890), which would still be found and copied: cut with the rest, while they are where
            // those were, and not drawn again with the text they stand among.
            val print = if (spans.none { it.invisible }) emptyList() else visible.map { (_, r) -> DocRect(r.left, r.top, r.right, r.bottom) }
            hiddenOver(removedPictures.firstOrNull { it.index == i }, print, doc, i)?.let { hidden ->
                hiddenCuts[plan] = hidden
                edits += hidden.edit
                cutTexts += hidden.runs.map { it.text }
                for (u in plan.units) if (u.runs.isNotEmpty()) u.runs = u.runs.filter { (r, _) -> number(r.span.index)?.let { r.copy(span = spans[it]) } !in hidden.runs }
            }
            if (visible.isNotEmpty()) edits += Edit(
                i, visible.first().key.span, "", bold = false, italic = false, size = 10f, pushBelow = false,
                joined = visible.map { it.key.span }.distinct(), parts = visible.map { it.key }
            )
            for (u in plan.units.filter { it.cont < 0 }) edits += drawEdits(u, i, i, u.dy, rich)
            for ((dy, parts) in plan.shifts.entries.filter { it.value != 0f && it.key !in plan.cut }.groupBy({ it.value }, { it.key })) shifts += BlockShift(i, parts.mapNotNull(::now), dy)
        }
        val outcome = PdfTextEditor.apply(doc, edits, options.unicodeFont, options.shaper, options.fonts, options.background, shifts, rich)
        val placed = ArrayList(outcome.placed)
        // 2a. The charts that go down, now that the text is where it goes (F1075): their own words would else be read as one line with
        // the page's words they come to stand beside, and those left where they are.
        for (plan in plans) {
            val charts = chartsOf(plan).ifEmpty { continue }
            val now = DocObjects.scan(doc, plan.page.index).filterTo(ArrayList()) { it.kind == DocObjects.Kind.FORM }
            val moves = HashMap<DocObjects.PageObject, Float>()
            for (o in charts) now.firstOrNull { it.name == o.name && sameSpot(it.ctm, o.ctm) && sameBox(it.rect, o.rect) }?.let { now -= it; moves[it] = plan.objectMoves.getValue(o) }
            DocObjects.rewrite(doc, plan.page.index, moves, emptyList())
        }
        for ((plan, hidden) in hiddenCuts) {
            if (hidden.edit in outcome.coveredEdits) { hiddenWordsLeft += plan.page.index; continue }
            // The other hidden words cut with them: back, as far down as the text they stand among went.
            val keep = hidden.keep.map { (run, baseline) -> run to baseline + (plan.shifts[run.part] ?: 0f) }
            if (keep.isNotEmpty()) runCatching { DocScanPatch.writeHidden(doc, doc.getPage(plan.page.index), keep, options.unicodeFont) }
        }

        for (plan in plans) plan.source = doc.getPage(plan.page.index)
        // 3. Continuation pages, last page first so the earlier indices hold.
        val newPageObjects = HashMap<PagePlan, List<PDPage>>()
        for (plan in plans.sortedByDescending { it.page.index }) {
            if (plan.continuations == 0) continue
            val source = doc.getPage(plan.page.index)
            var after = source
            val made = ArrayList<PDPage>()
            repeat(plan.continuations) {
                val page = PDPage(source.mediaBox)
                page.cropBox = source.cropBox
                page.rotation = source.rotation
                page.resources = PDResources()
                doc.pages.insertAfter(page, after)
                after = page
                made += page
            }
            newPageObjects[plan] = made
            for ((k, page) in made.withIndex()) {
                val objects = plan.units.filter { it.cont == k && it.obj != null }
                if (objects.isEmpty()) continue
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { stream ->
                    for (u in objects) {
                        val tokens = copies[u.obj!!] ?: continue
                        DocObjects.drawCopy(source, page, u.obj, tokens, u.dy, u.dx)?.let { @Suppress("DEPRECATION") stream.appendRawCommands(it) }
                    }
                }
            }
        }
        // 3a. The lines and the shading of a new table, row or column.
        for (plan in plans) {
            val sheets = listOf(plan.source!!) + newPageObjects[plan].orEmpty()
            for ((cont, boxes) in plan.drawn.groupBy { it.third }) drawBoxes(doc, sheets[cont + 1], boxes.map { it.first to it.second })
            plan.landing?.let { (x, y, cont) -> landed(sheets[cont + 1], x, y) }
        }
        val more = ArrayList<Edit>()
        val newPages = ArrayList<Int>()
        for ((plan, made) in newPageObjects) {
            for ((k, page) in made.withIndex()) {
                val index = doc.pages.indexOf(page)
                newPages += index
                for (u in plan.units.filter { it.cont == k && it.obj == null }) more += drawEdits(u, index, plan.page.index, u.dy, rich)
                // The old words of a chart that went there with changed ones.
                more += plan.units.filter { it.cont == k && it.obj?.kind == DocObjects.Kind.FORM }.mapNotNull { oldWords(doc, plan, it, index) }
                // The running heads and feet, as they are on the page continued.
                for (b in plan.page.textBlocks.filter { it.kind == BlockKind.HEADER_FOOTER }) {
                    // A changed one in its new words (F914).
                    if (b.id in plan.dirty) for (u in plan.units.filter { it.owner === b && it.cont < 0 }) more += drawEdits(u, index, plan.page.index, u.dy, rich)
                    for (r in runsOf(plan, b)) if (r.first.part !in plan.cut) more += runEdit(r.first, r.first.baseline, index, plan.page.index)
                }
            }
        }
        if (more.isNotEmpty()) {
            val second = PdfTextEditor.apply(doc, more, options.unicodeFont, options.shaper, options.fonts, null, emptyList(), rich)
            placed += second.placed
        }
        options.shaper?.let { shaper -> runCatching { ShapedTextLayer.append(doc, placed.filter { it.mark != 0 }, shaper) } }

        // 4. Links and notes.
        var kept = 0
        var dropped = 0
        var notes = 0
        for (plan in plans) {
            val counts = annotations(doc, plan, newPageObjects[plan].orEmpty())
            kept += counts[0]; dropped += counts[1]; notes += counts[2]
        }

        // An edited page's stored thumbnail and applications' private copies still show the old words: out with them.
        for (plan in plans) (listOfNotNull(plan.source) + newPageObjects[plan].orEmpty()).forEach(::dropStalePictures)

        // 4b. Scanned pages: old ink painted out of the photo, hidden words cut, new words written (R6).
        var scanEdited = 0
        val scanTooLong = ArrayList<FlowStop>()
        val scanFailed = ArrayList<FlowStop>()
        val scanPages = ArrayList<Int>()
        for ((page, pdPage) in scans) {
            val index = doc.pages.indexOf(pdPage)
            if (index < 0) continue
            val blocks = page.textBlocks.filter { it.dirty && it.kind == BlockKind.OCR }
            if (page.kind != PageKind.SCANNED) {
                blocks.forEach { skipped += it.id; scanFailed += FlowStop(page.index, it.id, StopReason.SCANNED_TEXT) }
                continue
            }
            val family = if (options.fonts != null) PdfTextEditor.Family.ROBOTO else PdfTextEditor.Family.SANS
            val result = runCatching {
                DocScanPatch.patch(doc, index, blocks, before.pages.firstOrNull { it.index == page.index }, richFonts(doc, options), options, family)
            }.getOrElse { DocScanPatch.Result(emptyList(), emptyList(), blocks.map { it.id }, emptyList()) }
            scanEdited += result.edited.size
            if (result.edited.isNotEmpty()) { scanPages += index; dropStalePictures(doc.getPage(index)) }
            cutTexts += result.cutTexts
            result.tooLong.forEach { skipped += it; scanTooLong += FlowStop(page.index, it, StopReason.SCANNED_TEXT) }
            result.failed.forEach { skipped += it; scanFailed += FlowStop(page.index, it, StopReason.SCANNED_TEXT) }
        }

        // 4c. The hidden words over a picture taken off or replaced on the other pages.
        for (removed in removedPictures) {
            if (plans.any { it.page.index == removed.index }) continue
            val index = doc.pages.indexOf(removed.page)
            if (index < 0) continue
            val cut = runCatching {
                val hidden = hiddenOver(removed, emptyList(), doc, index) ?: return@runCatching true
                DocScanPatch.cutHidden(doc, hidden, options.unicodeFont).also { if (it) { cutTexts += hidden.runs.map { r -> r.text }; scanPages += index } }
            }.getOrDefault(false)
            if (!cut) hiddenWordsLeft += removed.index
        }

        // 5. Words that left the document: out of alternative texts and the structure tree too.
        val finalText = if (cutTexts.isEmpty()) "" else runCatching { PdfWordReader().getText(doc) }.getOrDefault("")
        val gone = PdfTextEditor.goneWords(cutTexts, listOf(finalText))
        val scrubbed = DocScrub.scrub(doc, gone, plans.map { it.page.index } + scanPages)
        val mentions = DocScrub.mentions(doc, gone, options.scrubMentions)

        val shifted = plans.sumOf { p -> p.shiftOf.count { (k, v) -> v != 0f && k !in p.contOf } }
        return Report(
            plans.sumOf { it.dirty.size } + scanEdited, shifted, newPages.sorted(), stops, skipped, kept, dropped, notes, scrubbed, outcome, mentions,
            scanEdited, scanTooLong, scanFailed,
            plans.associate { p ->
                p.page.index to p.shiftOf.entries.mapNotNull { (k, v) -> if (k is DocBlock && v != 0f) k.id to v else null }.toMap()
            },
            imagesChanged, imagesFailed,
            plans.associate { p ->
                p.page.index to p.objectMoves.entries.mapNotNull { (o, dy) -> p.pictures[o]?.takeIf { dy != 0f && o !in p.objectRemoves }?.let { it to dy } }.toMap()
            },
            hiddenWordsLeft,
            jumps = plans.associate { it.page.index to it.jumps }, refused = plans.firstNotNullOfOrNull { it.refused }
        )
    }

    /**
     * The drawings of [plan]'s page with a content of their own (charts, often with words in them) that go down after the text, in the
     * order they are drawn. Not one with changed words: taking those out makes it part of the page's own content, so it goes before (F1083).
     */
    private fun chartsOf(plan: PagePlan): Set<DocObjects.PageObject> {
        val changed = plan.cut.values.map { it.span.form }.toSet()
        return plan.objectMoves.entries.filter { (o, dy) -> o.kind == DocObjects.Kind.FORM && dy != 0f && o !in plan.objectRemoves && o !in plan.stretches && o.firstOp !in changed }
            .map { it.key }.sortedBy { it.firstOp }.toCollection(LinkedHashSet())
    }

    private fun sameBox(a: DocRect, b: DocRect): Boolean = abs(a.left - b.left) < 0.5f && abs(a.top - b.top) < 0.5f && abs(a.right - b.right) < 0.5f && abs(a.bottom - b.bottom) < 0.5f

    /** Takes the words that were cut out of the drawing [u] out of its copy on page [index] as well; null when it had none. */
    private fun oldWords(doc: PDDocument, plan: PagePlan, u: Unit, index: Int): Edit? {
        val cut = plan.cut.values.filter { it.span.form == u.obj!!.firstOp }.ifEmpty { return null }
        val there = PdfTextEditor.spans(doc, index)
        val parts = cut.mapNotNull { r ->
            there.firstOrNull { it.text == r.span.text && abs(it.left - r.span.left - u.dx) < 0.6f && abs(it.top - r.span.top - u.dy) < 0.6f }?.let { r.part.copy(span = it.index) }
        }.sortedWith(compareBy({ it.span }, { it.letters?.first ?: 0 })).ifEmpty { return null }
        return Edit(index, parts.first().span, "", bold = false, italic = false, size = 10f, pushBelow = false, joined = parts.map { it.span }.distinct(), parts = parts)
    }

    private fun sameSpot(a: Matrix, b: Matrix): Boolean = abs(a.translateX - b.translateX) < 0.05f && abs(a.translateY - b.translateY) < 0.05f &&
        abs(a.scaleX - b.scaleX) < 1e-3f && abs(a.scaleY - b.scaleY) < 1e-3f && abs(a.shearX - b.shearX) < 1e-3f && abs(a.shearY - b.shearY) < 1e-3f

    /**
     * The number each piece of words of [plan]'s page now has ([spans]), from the one it was planned with: they are numbered in the
     * order they stand on the page, which a drawing with words of its own taken out changes (F1075). Null for one that is not there any more.
     */
    private fun renumbered(plan: PagePlan, spans: List<PdfTextEditor.Span>): (Int) -> Int? {
        if ((plan.objectMoves - chartsOf(plan)).values.all { it == 0f } && plan.objectRemoves.isEmpty() && plan.stretches.isEmpty()) return { k -> k.takeIf { it in spans.indices } }
        val gone = plan.objectRemoves.filter { it.kind == DocObjects.Kind.FORM }.map { it.firstOp }.toSet()
        val was = plan.lines.flatMap { l -> l.runs.map { it.span } }.distinctBy { it.index }.filter { it.form !in gone }.sortedBy { it.index }
        val out = HashMap<Int, Int>()
        val taken = HashSet<Int>()
        val byText = spans.indices.groupBy { spans[it].text }
        // First those that are where they were, then those that went with the chart they are part of.
        for (still in listOf(true, false)) for (s in was) if (s.index !in out) {
            val at = byText[s.text].orEmpty().filter { k -> k !in taken && abs(spans[k].left - s.left) < 0.6f && (!still || abs(spans[k].top - s.top) < 0.6f) }
                .minByOrNull { abs(spans[it].top - s.top) }
                // (In one piece now with what came to stand beside it.)
                ?: spans.indices.firstOrNull { k -> !still && abs(spans[k].top - s.top) < 0.6f && spans[k].left < s.left + 0.6f && spans[k].right > s.right - 0.6f && s.text in spans[k].text } ?: continue
            out[s.index] = at
            taken += at
        }
        return out::get
    }

    /** Fills each of [boxes] (display points) of [page] in its colour, over what the page has. */
    private fun drawBoxes(doc: PDDocument, page: PDPage, boxes: List<Pair<DocRect, Int>>) {
        val shape = DocObjects.Shape(page)
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { stream ->
            for ((r, colour) in boxes) {
                val (ax, ay) = shape.page(r.left, r.top)
                val (bx, by) = shape.page(r.right, r.bottom)
                stream.setNonStrokingColor((colour shr 16 and 0xFF) / 255f, (colour shr 8 and 0xFF) / 255f, (colour and 0xFF) / 255f)
                stream.addRect(minOf(ax, bx), minOf(ay, by), abs(bx - ax), abs(by - ay))
                stream.fill()
            }
        }
    }

    /**
     * The pictures taken off or replaced on [page] (page [index] of the model): where they were ([gone]), and where the
     * page's other pictures were ([kept]). Hidden words do not move with a picture, so these are the places before the save.
     */
    private class RemovedPictures(val index: Int, val page: PDPage, val gone: List<DocRect>, val kept: List<DocRect>)

    /**
     * The hidden words of page [index] of [doc] (as it is now) over the pictures [removed], but not those over another
     * picture too, and the ones over [print], lines whose letters are cut; null when there are none.
     */
    private fun hiddenOver(removed: RemovedPictures?, print: List<DocRect>, doc: PDDocument, index: Int): DocScanPatch.HiddenCut? {
        if (removed == null && print.isEmpty()) return null
        val lines = PdfTextEditor.lines(doc, index)
        val runs = lines.flatMap { it.runs }.filter { run ->
            val x = (run.left + run.right) / 2f
            val y = (run.top + run.bottom) / 2f
            run.span.invisible && !run.span.shaped && (
                removed != null && removed.gone.any { it.contains(x, y) } && removed.kept.none { it.contains(x, y) } ||
                    // Read from that print, not from the page under it: a large DRAFT across a scan took the words of every
                    // clause below it along (F960).
                    print.any { it.contains(x, y) && (run.bottom - run.top) in 0.5f * it.height..2f * it.height }
                )
        }.toSet()
        return if (runs.isEmpty()) null else DocScanPatch.HiddenCut(index, lines, runs)
    }

    /** Takes [page]'s thumbnail (/Thumb) and private application data (/PieceInfo) off: both can hold the page as it was. */
    private fun dropStalePictures(page: PDPage) {
        page.cosObject.removeItem(COSName.getPDFName("Thumb"))
        page.cosObject.removeItem(COSName.getPDFName("PieceInfo"))
    }

    /** The bottom margin: the smallest the document keeps below its body text, 24 to 72 points. */
    fun bottomMargin(model: DocModel): Float {
        val margins = model.pages.mapNotNull { p ->
            p.blocks.filter { it !is TextBlock || it.kind != BlockKind.HEADER_FOOTER }.maxOfOrNull { it.region.bottom }?.let { p.height - it }
        }
        return (margins.minOrNull() ?: 72f).coerceIn(24f, 72f)
    }

    private fun bandOf(b: DocBlock): DocRect = when (b) {
        is TextBlock -> b.band ?: b.region
        is DocTable -> b.band ?: b.region
    }

    private fun spansOf(b: DocBlock): List<Int> = when (b) {
        is TextBlock -> b.sourceSpans
        is DocTable -> b.sourceSpans
    }

    /** The runs of the page's lines that belong to [block], each with its line's baseline. */
    private fun runsOf(plan: PagePlan, block: DocBlock): List<Pair<LineRun, Float>> = plan.byBlock[block.id].orEmpty()

    private fun plan(
        doc: PDDocument, page: DocPage, original: DocPage?, rich: PdfTextEditor.RichFonts, margin: Float,
        stops: MutableList<FlowStop>, skipped: MutableList<Int>, cutTexts: MutableList<String>
    ): PagePlan {
        val plan = PagePlan(page)
        val i = page.index
        val text = PdfTextEditor.read(doc, i, DocExtractor.wallsOf(page.fixed))
        // Each run of the page's lines to the block it belongs to.
        val byBlock = HashMap<Int, MutableList<Pair<LineRun, Float>>>()
        for (line in text.lines) for (run in line.runs) {
            val cx = (run.left + run.right) / 2f
            val cy = (run.top + run.bottom) / 2f
            val owners = page.blocks.filter { run.span.index in spansOf(it) }
            // Of two that have a part each of words drawn in one go, the one with a line there: a header's box reaches over more.
            val owner = (if (owners.size < 2) null else owners.firstOrNull { b -> holds(original?.blocks?.firstOrNull { it.id == b.id } ?: b, cx, line.baseline) })
                ?: owners.firstOrNull { it.region.contains(cx, cy, 2f) } ?: owners.firstOrNull() ?: continue
            byBlock.getOrPut(owner.id) { ArrayList() } += run to line.baseline
        }
        plan.byBlock = byBlock
        plan.lines = text.lines
        val scanned = DocObjects.scan(doc, i)
        plan.pictures = picturesOf(page, scanned)
        // A picture the person has placed stays where they put it: it is no part of the flow.
        val byHand = page.images.filter { p -> p.placedByHand(original?.images?.firstOrNull { it.id == p.id }) }.map { it.id }.toSet()
        // Nor is a clip: it goes with whatever is drawn under it ([clipsFollow]).
        val objects = scanned.filter { plan.pictures[it] !in byHand && it.kind != DocObjects.Kind.CLIP }
        val widgets = page.fixed.filterIsInstance<FixedItem.Widget>()

        // Lay out the changed blocks with the PDF's fonts.
        val measure = shaperFor(rich, page)
        val dirty = page.textBlocks.filter { it.dirty }
        for (b in dirty) {
            if (b.kind == BlockKind.OCR) continue
            plan.dirty += b.id
        }
        for (t in page.tables) if (t.change != null || t.cellBlocks.any { it.dirty }) plan.dirtyTables += t.id
        val height = page.height
        val (pageFloor, pageTop) = flowLimits(page, margin)

        val body = page.blocks.filter { it !is TextBlock || it.kind != BlockKind.HEADER_FOOTER }
        // A changed running head or foot is outside the column's flow: laid again on its own, where it is (F914).
        val running = page.textBlocks.filter { it.kind == BlockKind.HEADER_FOOTER && it.id in plan.dirty }
        // (With a changed head, what stands under it at the top of the page: it goes down with the page when that gets longer.)
        val heads = ArrayList(running)
        if (running.any { it.atTop }) for (b in page.textBlocks.filter { it.kind == BlockKind.HEADER_FOOTER && it.atTop }.sortedBy { it.region.top })
            if (b !in heads && heads.any { it.atTop && b.region.top >= it.region.bottom - 3f && b.region.left < it.region.right && b.region.right > it.region.left }) heads += b
        val columns = (body.groupBy { bandOf(it) }.map { (band, own) -> Column(band, own) } + heads.map { Column(it.region, listOf<DocBlock>(it)) }).sortedBy { it.top }
        // A line across the column (a heading's rule), a picture, or the shading behind a row of it, with no other column's text beside
        // it: it may reach further than the words do and still belongs to this column. (Not a shape that runs off the paper: that is the page's.)
        fun across(o: DocObjects.PageObject, mine: Collection<DocBlock>): Boolean =
            (o.kind == DocObjects.Kind.IMAGE || o.kind == DocObjects.Kind.PATH && (if (o.thin) o.rect.width >= o.rect.height else o.seen.left > 4f && o.seen.right < page.width - 4f)) && body.none { other ->
                // (A picture right under the last lines of two columns has neither beside it.)
                other !in mine && other.region.left < o.rect.right && other.region.right > o.rect.left &&
                    other.region.top - 12f < o.rect.bottom && other.region.bottom + (if (o.kind == DocObjects.Kind.IMAGE) -3f else 12f) > o.rect.top
            }
        // Objects inside a block belong to it.
        fun ownerOf(o: DocObjects.PageObject): DocBlock? = (body + running).firstOrNull { b ->
            // (A table's own edge may lie outside the middle of it by its whole thickness.)
            val edge = if (b is DocTable && o.thin) minOf(o.seen.width, o.seen.height) else 0f
            o.seen.top >= b.region.top - 3f - edge && o.seen.bottom <= b.region.bottom + 3f + edge && (
                o.seen.left >= b.region.left - 2f - edge && o.seen.right <= b.region.right + 2f + edge ||
                    (b is TextBlock || !o.thin) && o.kind == DocObjects.Kind.PATH && o.rect.left < b.region.right && o.rect.right > b.region.left && across(o, listOf(b))
                )
        }
        for (o in objects) ownerOf(o)?.let { plan.objectOwner[o] = it }
        val behind = backdrop(page, objects, text.lines)
        // A box drawn round a column's words, and round no others, is that column's, above its first line too.
        for (o in objects) if (o.kind == DocObjects.Kind.PATH && !o.thin && o !in behind && plan.objectOwner[o] == null)
            columns.firstOrNull { c -> c.blocks.any { o.seen.contains(it.region.centreX, it.region.centreY) } && holdsOnly(o, page, c.blocks) }?.let { c -> c.boxes += o; c.head = minOf(c.head, o.seen.top) }
        fun Column.apart() = blocks.all { it is TextBlock && (it.inPlace || it.kind == BlockKind.HEADER_FOOTER || original != null && extractedBlock(it, original) == null) }
        fun below(c: Column) = (page.blocks - c.blocks.toSet()).filter { it.region.top >= c.band.bottom - 1f && it.region.left < c.band.right && it.region.right > c.band.left }
        fun insideOf(o: DocObjects.PageObject, c: Column) = o.seen.left >= c.band.left - 2f && o.seen.right <= c.band.right + 2f || across(o, c.blocks)
        fun alone(w: FixedItem.Widget, c: Column) =
            w.rect.left >= c.band.left - 2f && w.rect.right <= c.band.right + 2f || (page.blocks - c.blocks.toSet()).none { it.region.top < w.rect.bottom && it.region.bottom > w.rect.top }
        // What stands right above its first line beside the beginning of another column: a picture at the head of one of two, goes down with it too (F1084).
        for (c in columns) {
            val beside = columns.filter { it !== c && it.head < c.head && (it.band.right <= c.band.left + 2f || it.band.left >= c.band.right - 2f) }.minOfOrNull { it.head } ?: continue
            val over = page.blocks.filter { it !in c.blocks && it.region.left < c.band.right && it.region.right > c.band.left && it.region.bottom < c.top + 3f }.maxOfOrNull { it.region.bottom } ?: 0f
            fun here(r: DocRect) = r.left < c.band.right && r.right > c.band.left && r.bottom <= c.top + 3f && r.top >= maxOf(over, beside) - 3f
            val first = objects.filter { it !in behind && plan.objectOwner[it] == null && columns.none { o -> it in o.boxes } && here(it.seen) && insideOf(it, c) }.map { it.seen.top } +
                widgets.filter { here(it.rect) && alone(it, c) }.map { it.rect.top }
            c.head = minOf(c.head, first.minOrNull() ?: c.head)
        }
        /** True when the shading [o] is under the change that begins at [from], with nothing on it but words of column [c] that all go down by as much as it does. */
        fun goesAlong(o: DocObjects.PageObject, c: Column, from: Float): Boolean = o.seen.height <= 0.6f * page.height && page.blocks.all { b ->
            b.region.left >= o.seen.right || b.region.right <= o.seen.left || b.region.top >= o.seen.bottom - 1f || b.region.bottom <= o.seen.top + 1f ||
                b in c.blocks && b.region.top >= from - 3f && b.id !in plan.dirty && b.id !in plan.dirtyTables
        }
        /** Why [o], in column [c], does not move with its text, or null; [from] is how far down the first change is. */
        fun reasonOf(o: DocObjects.PageObject, c: Column, from: Float): StopReason? = when {
            !insideOf(o, c) -> StopReason.DRAWING
            o.kind == DocObjects.Kind.FORM -> StopReason.NESTED_DRAWING
            o.kind == DocObjects.Kind.SHADING -> StopReason.DRAWING
            o.kind == DocObjects.Kind.PATH && !o.thin && o.fill != null && (o.seen.top < from - 3f || !holdsOnly(o, page, c.blocks) && !goesAlong(o, c, from)) -> StopReason.FILLED_BOX
            else -> null
        }
        /** The things drawn in column [c] from [from] down to [to], no block's own. */
        fun drawnIn(c: Column, from: Float, to: Float) = objects.filter { o ->
            plan.objectOwner[o] == null && o !in behind && (o in c.boxes && o.seen.top >= minOf(from, c.head) - 1f || o.seen.top >= from - 1f && columns.none { o in it.boxes }) && o.seen.top < to && o.seen.left < c.band.right && o.seen.right > c.band.left
        }
        /** True when all of column [c] can go down: nothing in it stays where it is. */
        fun free(c: Column): Boolean {
            if (c.blocks.any { it is TextBlock && (it.kind == BlockKind.OCR || it.inPlace) }) return false
            if (c.blocks.all { it is TextBlock && it.kind == BlockKind.HEADER_FOOTER }) return true
            val foot = maxOf(c.blocks.maxOf { it.region.bottom }, minOf(pageFloor, (below(c).minOfOrNull { it.region.top } ?: Float.MAX_VALUE) - 2f))
            return drawnIn(c, c.head, foot).all { reasonOf(it, c, c.head) == null } && widgets.none { it.rect.centreY >= c.head && it.rect.top < foot && it.rect.left < c.band.right && it.rect.right > c.band.left && !alone(it, c) }
        }
        /** How far down the last line of [c] above the height [y] is. */
        fun lastOver(c: Column, y: Float) = c.blocks.maxOfOrNull { b -> byBlock[b.id].orEmpty().filter { it.second <= y + 3f }.maxOfOrNull { it.second } ?: 0f } ?: 0f
        /** For something drawn under column [c] and one beside it that goes down too and reaches lower: that one. It goes with it, once (F1084). */
        fun ownerBeside(o: DocObjects.PageObject, c: Column): Column? = lastOver(c, o.seen.top).let { mine ->
            columns.firstOrNull { other ->
                if (other === c || o.seen.left >= other.band.right || o.seen.right <= other.band.left || other.band.left < c.band.right && other.band.right > c.band.left) return@firstOrNull false
                // (Only when what moves that column is over it.)
                if (other.pushed <= 0f && other.blocks.none { (it is TextBlock && it.id in plan.dirty || it is DocTable && it.id in plan.dirtyTables) && it.region.top < o.seen.top }) return@firstOrNull false
                val its = lastOver(other, o.seen.top)
                (its > mine + 0.1f || its > mine - 0.1f && columns.indexOf(other) < columns.indexOf(c)) && reasonOf(o, other, other.head) == null
            }
        }
        val written = ArrayList<Pair<Int, List<Unit>>>()
        for (column in columns) {
            val band = column.band
            val blocks = column.blocks
            val firstDirty = blocks.filter { (it is TextBlock && it.id in plan.dirty) || (it is DocTable && it.id in plan.dirtyTables) }.minByOrNull { it.region.top }
            if (firstDirty == null && column.pushed == 0f) continue
            val changedTop = if (column.pushed > 0f) column.head else firstDirty!!.region.top
            val zoneTop = if (column.pushed > 0f) column.top else changedTop
            val sorted = blocks.sortedBy { it.region.top }
            // Floor: the bottom margin, or the first thing below the band that is not in it.
            // Text added by a tap, and a running head or foot, stays where it was put: only the page's own foot stops it
            // (F916), and nothing round it moves.
            val below = below(column)
            // The columns under this one that can go down when it gets longer (F1074).
            val next = if (blocks.all { it is TextBlock && (it.inPlace || it.kind == BlockKind.HEADER_FOOTER && !it.atTop) }) emptyList()
                else columns.filter { c -> c !== column && c.head >= band.bottom - 1f && c.band.left < band.right && c.band.right > band.left && free(c) }
            val head = blocks.all { it is TextBlock && it.kind == BlockKind.HEADER_FOOTER && it.atTop } && next.isNotEmpty() && drawnIn(column, band.bottom - 3f, next.minOf { it.head }).all { reasonOf(it, column, band.bottom) == null }
            val apart = column.apart() && !head
            // Lines that reach lower than that already have their room: with it left out of account, the last line of a full page
            // went to a page of its own when nothing had grown (F899).
            val own = blocks.maxOf { b -> maxOf(b.region.bottom, (b as? TextBlock)?.takeIf { it.lastBaseline.isFinite() }?.let { t -> t.lastBaseline + 0.25f * (t.paragraphs.lastOrNull()?.let(DocLayout::firstSize) ?: 0f) } ?: 0f) }
            val still = minOf(
                below.filter { b -> next.none { b in it.blocks } }.minOfOrNull { it.region.top } ?: Float.MAX_VALUE,
                columns.filter { c -> c !in next && c.blocks.any { it in below } }.minOfOrNull { it.head } ?: Float.MAX_VALUE
            ) - 2f
            val under = minOf(still, (next.minOfOrNull { it.head } ?: Float.MAX_VALUE) - 2f)
            // (Inside the frame round the whole page, when there is one.)
            val frame = behind.filter { o -> o.kind == DocObjects.Kind.PATH && o.seen.bottom > own && blocks.all { o.seen.contains(it.region.centreX, it.region.centreY) } }.minOfOrNull { it.seen.bottom - 6f } ?: Float.MAX_VALUE
            val floor = if (apart) maxOf(own, height) else maxOf(own, minOf(pageFloor, under, frame))
            val floors = if (apart) Floors(floor, floor) else floorsOf(page, band, floor, objects.map { it.seen } + widgets.map { it.rect }, below, pageFloor)
            // Free objects in the band (not inside a block) below the first change, and what stops the flow.
            val inBand = if (apart) emptyList() else drawnIn(column, if (head) band.bottom - 3f else changedTop, floor)
            class Entry(val top: Float, val block: DocBlock? = null, val obj: DocObjects.PageObject? = null, val stop: StopReason? = null, val field: FixedItem.Widget? = null)
            val entries = ArrayList<Entry>()
            // Words of Indian scripts are read as shapes, each a block of its own over the cell it is in. In a table whose rows change
            // they belong to their row: they move, go and make it taller with it (F1055).
            val inTable = HashMap<DocTable, List<TextBlock>>()
            for (t in sorted) if (t is DocTable && t.id in plan.dirtyTables) inTable[t] = sorted.filterIsInstance<TextBlock>().filter { it.kind == BlockKind.SHAPED && t.region.contains(it.region.centreX, it.region.centreY) }
            val withRow = inTable.values.flatten().map { it.id }.toSet()
            sorted.filter { it.region.top >= zoneTop - 0.5f && it.id !in withRow }.forEach { entries += Entry(it.region.top, block = it) }
            // What is beside the lines of a changed block goes with the line it is at, not with the block's whole growth.
            val beside = HashMap<Int, MutableList<DocObjects.PageObject>>()
            val fieldsBeside = HashMap<Int, MutableList<FixedItem.Widget>>()
            fun besideOf(r: DocRect) = sorted.firstOrNull { b -> b is TextBlock && b.id in plan.dirty && r.top > b.region.top - 3f && r.top < b.region.bottom - 3f }
            for (o in inBand) {
                val reason = reasonOf(o, column, if (column.pushed > 0f) column.head else firstDirty!!.region.bottom)?.takeIf { it != StopReason.DRAWING || ownerBeside(o, column) == null }
                val by = if (reason == null) besideOf(o.seen) else null
                if (by != null) beside.getOrPut(by.id) { ArrayList() } += o else entries += Entry(o.seen.top, obj = o, stop = reason)
            }
            if (!apart) for (w in widgets) if (w.rect.centreY >= zoneTop && w.rect.top < floor && w.rect.left < band.right && w.rect.right > band.left) {
                val alone = alone(w, column)
                val by = if (alone) besideOf(w.rect) else null
                if (by != null) fieldsBeside.getOrPut(by.id) { ArrayList() } += w else entries += Entry(w.rect.top, stop = if (alone) null else StopReason.FORM_FIELD, field = w)
            }
            entries.sortWith(compareBy({ it.top }, { if (it.block != null) 0 else 1 }))

            var d = column.pushed
            var stopped = false
            // The first thing that does not move, how much of the flow is above it, and why the text there stops.
            var stopAt: Entry? = null
            var above = 0
            val flow = ArrayList<Unit>()
            // A changed table is as it is laid: nothing in it or above it comes up again.
            val firm = ArrayList<FlowPart>()
            for ((k, e) in entries.withIndex()) {
                val b = e.block
                if (e.stop != null || (b is TextBlock && b.kind == BlockKind.OCR && b.id !in plan.dirty)) {
                    if (d != 0f && !stopped) {
                        // What is below it stays where it is.
                        if (d > 0f) { stopAt = e; above = flow.size }
                        stopped = true
                    }
                    continue
                }
                val dy = if (stopped) 0f else d
                when {
                    e.obj != null && ownerBeside(e.obj, column) != null -> {
                        plan.least[e.obj] = maxOf(dy, plan.least[e.obj] ?: dy)
                        plan.objectMoves[e.obj]?.let { if (dy > it) plan.objectMoves[e.obj] = dy }
                    }
                    e.obj != null -> {
                        val by = maxOf(dy, plan.least[e.obj] ?: dy)
                        if (by != 0f) flow += Unit(e.obj, e.obj.seen.top, e.obj.seen.bottom, obj = e.obj, dy = by)
                    }
                    e.field != null -> {
                        val shift = page.tables.firstOrNull { it.id in plan.inTable && it.region.contains(e.field.rect.centreX, e.field.rect.centreY) }?.let { plan.inTable.getValue(it.id)(e.field.rect.centreY) } ?: dy
                        if (shift != 0f) flow += Unit(e.field, e.field.rect.top, e.field.rect.bottom, dy = shift, field = e.field)
                    }
                    // Its form fields would be left behind: they are the form's, not the page's.
                    b is DocTable && b.change?.op == TableOp.DELETE_TABLE && widgets.any { b.region.contains(it.rect.centreX, it.rect.centreY) } -> plan.refused = StopReason.TABLE_SHAPE
                    b is DocTable && b.change?.op == TableOp.DELETE_TABLE -> {
                        for (gone in inTable[b].orEmpty() + b) for ((r, _) in byBlock[gone.id].orEmpty()) plan.cut[r.part] = r
                        plan.objectRemoves += objects.filter { o -> plan.objectOwner[o].let { it === b || it is TextBlock && it in inTable[b].orEmpty() } }
                        plan.removed += b.region
                        plan.landing = Triple(b.region.left, b.region.top, -1)
                        if (!stopped) d -= (entries.drop(k + 1).firstOrNull { it.block != null }?.top ?: b.region.bottom) - b.region.top
                    }
                    b is DocTable && b.id in plan.dirtyTables -> {
                        val growth = planTable(plan, page, original, b, if (stopped) 0f else dy, byBlock[b.id].orEmpty(), objects, measure, floors.most, stops, flow, stopped, inTable[b].orEmpty().associateWith { byBlock[it.id].orEmpty() })
                        firm += FlowPart(b.region.top + dy, b.region.bottom + dy + (growth ?: 0f), false)
                        if (growth == null) stopped = true else if (!stopped) d += growth
                    }
                    b is TextBlock && (b.id in plan.dirty || (b.kind == BlockKind.SHAPED && dy != 0f)) -> {
                        if (extractedBlock(b, original) == null) for (line in text.lines) for (r in line.runs) if (r.span.index in b.sourceSpans) plan.cut[r.part] = r
                        val again = relay(plan, b, original, byBlock[b.id].orEmpty(), measure, dy, flow)
                        val laid = again.laid
                        // Things drawn inside the block: underlines of re-laid words go with them; the rest move with the
                        // line they are on, a rule with its heading, anything else with the paragraph nearest to it.
                        for (o in objects.filter { plan.objectOwner[it] === b } + beside[b.id].orEmpty()) {
                            if (again.drops(o)) { plan.objectRemoves += o; continue }
                            val shift = again.shiftOf(o.seen) ?: (dy + laid.delta)
                            val across = again.acrossOf(o)
                            if (shift != 0f || across != 0f) flow += Unit(o, o.seen.top, o.seen.bottom, obj = o, dy = shift, dx = across)
                        }
                        for (w in fieldsBeside[b.id].orEmpty()) {
                            val shift = again.shiftOf(w.rect) ?: (dy + laid.delta)
                            if (shift != 0f) flow += Unit(w, w.rect.top, w.rect.bottom, dy = shift, field = w)
                        }
                        if (!stopped && b.dirty) {
                            d += if (laid.paragraphs.isEmpty() || b.paragraphs.all { it.text.isBlank() }) {
                                val next = entries.drop(k + 1).firstOrNull { it.block != null }
                                -((next?.top ?: b.region.bottom) - b.region.top)
                            } else laid.delta
                        }
                    }
                    b != null -> {
                        plan.shiftOf[b] = dy
                        if (dy == 0f) continue
                        val runs = byBlock[b.id].orEmpty()
                        if (b is DocTable) {
                            val drawn = objects.filter { plan.objectOwner[it] === b }
                            val rows = rowParts(b, drawn.map { it.seen })
                            val units = rows.mapIndexed { r, (top, bottom) ->
                                Unit(b, top, bottom, runs = runs.filter { (run, _) -> rows.size == 1 || rowAt(rows, (run.top + run.bottom) / 2f) == r }, dy = dy)
                            }
                            flow += units
                            for (o in drawn) flow += Unit(o, o.seen.top, o.seen.bottom, obj = o, dy = dy, with = units[partOf(rows, o.seen).coerceAtLeast(0)])
                            continue
                        } else runs.groupBy { it.second }.toSortedMap().forEach { (_, rs) ->
                            flow += Unit(b, rs.minOf { it.first.top }, rs.maxOf { it.first.bottom }, runs = rs, dy = dy)
                        }
                        objects.filter { plan.objectOwner[it] === b }.forEach { flow += Unit(it, it.seen.top, it.seen.bottom, obj = it, dy = dy) }
                    }
                }
            }
            // What no longer fits: blank room takes it up, or it goes to continuation pages, in order ([fit]).
            val held = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Unit, Boolean>()).apply { if (stopAt != null) addAll(flow.drop(above)) }
            flow.sortBy { it.top + it.dy }
            val alone = flow.filter { it.with == null }
            val parts = alone.map { u ->
                val baseline = u.para?.paragraph?.baseline ?: Float.NaN
                FlowPart(u.top + u.dy, u.bottom + u.dy, u.laid != null || u.dy > 0f, if (u.laid == null) maxOf(u.dy, 0f) else if (baseline.isFinite()) u.para!!.firstBaseline - baseline else Float.MAX_VALUE, u in held, u.owner is DocTable)
            }
            val placed = (alone.zip(parts) + firm.map { null to it }).sortedBy { it.second.top }
            // Under it a column that can go down: this one then reaches as far as the page does.
            val room = if (apart || stopAt != null || next.isEmpty()) null else maxOf(own, minOf(pageFloor, still))
            val fitted = fit(placed.map { it.second }, floors, pageTop, stopAt?.let { it.top - 1f }, room) { sheet ->
                val wide = flow.mapNotNull { it.obj?.seen }
                val left = minOf(band.left, wide.minOfOrNull { it.left } ?: band.left); val right = maxOf(band.right, wide.maxOfOrNull { it.right } ?: band.right)
                maxOf(pageTop, (plan.reached.filter { (s, r) -> s == sheet && r.left < right - 1f && r.right > left + 1f }.maxOfOrNull { it.second.bottom } ?: return@fit pageTop) + NEXT_GAP)
            }
            if (fitted.longer) {
                // A table's line down the page begins in this column and ends far below it: only what is above the next one counts.
                val foot = placed.indices.filter { placed[it].second.moves || placed[it].first == null }.maxOfOrNull { k ->
                    val u = placed[k].first
                    (if (u?.obj != null && u.bottom > floor) (if (u.top < own) own else floor) + u.dy else placed[k].second.bottom) + fitted.offset[k]
                } ?: 0f
                val margin = column.boxes.maxOfOrNull { it.seen.bottom - own }?.coerceIn(0f, 12f) ?: 0f
                fun need(c: Column) = foot + margin + minOf(NEXT_GAP, maxOf(0f, c.head - own - margin)) - c.head
                val first = next.minOf { it.head }
                // Those beside each other go down together.
                val most = next.filter { it.head < first + NEXT_GAP }.maxOf(::need)
                for (c in next) c.pushed = maxOf(c.pushed, if (c.head < first + NEXT_GAP) most else need(c)).let { if (it < 0.5f) 0f else it }
            }
            val jumps = fitted.jumps
            if (jumps.isNotEmpty()) {
                for ((k, at) in placed.withIndex()) {
                    val u = at.first ?: continue
                    u.cont = fitted.sheet[k]
                    u.dy += fitted.offset[k]
                    if (u.cont >= 0) plan.contOf[u.owner] = u.cont to u.dy
                }
                for (u in flow) u.with?.let { w -> u.cont = w.cont; u.dy = w.dy; if (u.cont >= 0) plan.contOf[u.owner] = u.cont to u.dy }
                openRows(plan, flow)
                for (u in flow) if (u.cont >= 0) plan.reached += u.cont to (u.obj?.seen ?: band).let { DocRect(it.left, u.top + u.dy, it.right, u.bottom + u.dy) }
                plan.continuations = maxOf(plan.continuations, jumps.maxOf { it.sheet } + 1)
                for (b in blocks) { plan.jumps[b.id] = jumps; if (b is DocTable) for (c in b.cellBlocks) plan.jumps[c.id] = jumps }
            }
            // Only worth a note when the text above still runs into it.
            stopAt?.let { e -> if (flow.any { it !in held && it.cont < 0 && it.bottom + it.dy > e.top - 0.4f }) stops += FlowStop(i, (e.block ?: firstDirty ?: blocks.first()).id, e.stop ?: StopReason.SCANNED_TEXT) }
            for (u in flow) {
                val p = u.para?.paragraph?.takeIf { it.grid != null } ?: continue
                newTable(plan, p, bandOf(u.owner as DocBlock).let { b -> b.copy(right = maxOf(b.right, (u.owner as? TextBlock)?.roomRight?.takeIf { it.isFinite() } ?: b.right)) }, u.top + u.dy, u.cont)
            }
            // What stays moves in place; what goes is cut and drawn again there. (The words of a chart that goes are in it: F1083.)
            val goneCharts = flow.filter { it.cont >= 0 && it.obj?.kind == DocObjects.Kind.FORM }.map { it.obj!!.firstOp }.toSet()
            if (goneCharts.isNotEmpty()) for (u in flow) if (u.laid == null && u.runs.isNotEmpty()) u.runs = u.runs.filter { (r, _) -> r.span.form !in goneCharts }
            for (u in flow) {
                val obj = u.obj
                if (u.field != null) { plan.fields[u.field] = u.cont to u.dy; continue }
                if (obj != null) {
                    if (u.cont >= 0) plan.objectRemoves += obj
                    else if (u.dx != 0f) plan.stretches[obj] = DocObjects.Stretch(x = { x, _ -> x + u.dx }) { y, _ -> y + u.dy }
                    else plan.objectMoves[obj] = u.dy
                    continue
                }
                if (u.laid != null) continue
                for ((r, _) in u.runs) if (u.cont >= 0) plan.cut[r.part] = r else plan.shifts[r.part] = u.dy
            }
            written += page.blocks.indexOfFirst { it in blocks } to flow.filter { it.field == null && (it.laid != null || it.cont >= 0) }
            if (!apart && firstDirty != null) grow(plan, page, objects, blocks, firstDirty, flow)
        }
        // Written in the page's reading order, not from the top down: copied text runs a label into the value beside it otherwise (F1084).
        written.sortedBy { it.first }.forEach { plan.units += it.second }
        clipsFollow(plan, text, scanned)
        // Every style drawn later is chosen now, while the page still holds its fonts.
        for (u in plan.units) {
            for ((r, _) in u.runs) rich.measure(i).width(r.text, styleOf(r.span))
            u.laid?.let { l -> (l.pieces + listOfNotNull(l.hyphen)).forEach { measure.width(it.text, it.style) } }
            u.para?.marker?.let { measure.width(it.text, it.style) }
        }
        for (b in page.textBlocks.filter { it.kind == BlockKind.HEADER_FOOTER }) for ((r, _) in byBlock[b.id].orEmpty()) rich.measure(i).width(r.text, styleOf(r.span))
        plan.cut.values.forEach { cutTexts += it.text }
        return plan
    }

    /** The blocks that share one [band] of a page, top first when they move; [pushed]: how far what is above them pushes them down. */
    private class Column(val band: DocRect, val blocks: List<DocBlock>) {
        val top = blocks.minOf { it.region.top }
        /** Where it begins, the box round its first line included. */
        var head = top
        var pushed = 0f
        /** The boxes drawn round its words alone. */
        val boxes = ArrayList<DocObjects.PageObject>()
    }

    /** The blank room kept above a column that what is above it pushes down, in points: as much as there was, up to this. */
    private const val NEXT_GAP = 14f

    /** The narrowest margin text may reach into at a page's foot. */
    private const val EDGE = 20f

    /**
     * The pictures of [page] that are its background: one that fills most of it with [lines] of words on it, or the strips some programs cut such a picture into; also
     * a frame or a coloured sheet drawn round all of it.
     * Text goes over them, so they neither move with it nor stop it (F1068).
     */
    private fun backdrop(page: DocPage, objects: List<DocObjects.PageObject>, lines: List<PdfTextEditor.TextLine>): Set<DocObjects.PageObject> {
        val pictures = objects.filter { it.kind == DocObjects.Kind.IMAGE && it.seen.width >= 0.5f * page.width }
        val out = HashSet<DocObjects.PageObject>()
        // With words on it: a large photo between a heading and its caption is a picture like any other (F1084).
        fun under(o: DocObjects.PageObject) = o.seen.width * o.seen.height >= 0.5f * page.width * page.height && lines.any { l -> o.seen.contains((l.left + l.right) / 2f, l.baseline) }
        out += pictures.filter(::under)
        out += objects.filter { it.kind == DocObjects.Kind.PATH && !it.thin && it.single && under(it) }
        for (o in pictures) {
            val strips = pictures.filter { abs(it.seen.left - o.seen.left) < 2f && abs(it.seen.right - o.seen.right) < 2f }.sortedBy { it.seen.top }
            if (strips.size < 2 || strips.zipWithNext().any { (a, b) -> abs(b.seen.top - a.seen.bottom) > 2f }) continue
            if (strips.last().seen.bottom - strips.first().seen.top >= 0.7f * page.height) out += strips
        }
        return out
    }

    /** The line that closes a row stays with it: the first row of a table on a new page gets the same one above it (F1081). */
    private fun openRows(plan: PagePlan, flow: List<Unit>) {
        for (rows in flow.filter { it.owner is DocTable }.groupBy { it.owner }.values) for ((above, row) in rows.sortedBy { it.top }.zipWithNext()) {
            if (row.cont == above.cont) continue
            for (line in flow) if (line.with === above && line.obj != null && line.obj.thin && line.obj.fill != null && line.top > row.top - 3f)
                plan.drawn += Triple(line.obj.seen.let { DocRect(it.left, it.top + row.dy, it.right, it.bottom + row.dy) }, line.obj.fill, row.cont)
        }
    }

    /** The row of [parts] the height [y] is in; the nearest one outside them all. */
    private fun rowAt(parts: List<Pair<Float, Float>>, y: Float): Int = parts.indexOfFirst { y < it.second }.let { if (it < 0) parts.lastIndex else it }

    /** True when the filled box [o] has only text of this column ([blocks]) in it, all of it: it goes down with that text when it is under the change. */
    private fun holdsOnly(o: DocObjects.PageObject, page: DocPage, blocks: List<DocBlock>): Boolean {
        val r = o.seen
        if (r.height > 0.6f * page.height) return false
        return page.blocks.all { b ->
            val apart = b.region.left >= r.right || b.region.right <= r.left || b.region.top >= r.bottom - 1f || b.region.bottom <= r.top + 1f
            apart || b in blocks && b.region.left >= r.left - 3f && b.region.right <= r.right + 3f && b.region.top >= r.top - 3f && b.region.bottom <= r.bottom + 3f
        }
    }

    /** A box drawn round the changed text of a column, and round nothing else, gets as much taller as its text needs (F1069). */
    private fun grow(plan: PagePlan, page: DocPage, objects: List<DocObjects.PageObject>, blocks: List<DocBlock>, changed: DocBlock, flow: List<Unit>) {
        for (o in objects) {
            val r = o.rect
            if (o.kind != DocObjects.Kind.PATH || !o.single || o.thin || o in plan.objectMoves || o in plan.objectRemoves || r.height > 0.6f * page.height) continue
            if (r.left > changed.region.left + 3f || r.right < changed.region.right - 3f || plan.dirtyTables.isNotEmpty()) continue
            val inside = page.blocks.filter { r.contains(it.region.centreX, it.region.centreY) }
            if (inside.any { it !in blocks && it !== changed }) continue
            val foot: Float; val was: Float
            if (r.top <= changed.region.top + 3f && r.bottom >= changed.region.bottom - 3f) {
                val ids = inside.toSet<Any>()
                foot = flow.filter { it.cont < 0 && it.owner in ids }.maxOfOrNull { it.bottom + it.dy } ?: continue
                was = inside.maxOf { it.region.bottom }
            } else {
                // Round some of the paragraphs of a text that goes on above or below it: a note on a coloured ground.
                val paragraphs = (changed as? TextBlock)?.paragraphs?.filter { it.baseline.isFinite() }.orEmpty()
                val own = paragraphs.filter { it.baseline > r.top && it.lastBaseline < r.bottom }
                if (own.isEmpty() || paragraphs.any { it !in own && it.baseline < r.bottom && it.lastBaseline > r.top }) continue
                // (A paragraph typed there has no place of its own yet: it goes with the one before it.)
                var on = false
                foot = flow.filter { it.owner === changed && it.cont < 0 && it.obj == null }.sortedBy { it.top + it.dy }.filter { u ->
                    val at = if (u.laid != null) u.para?.paragraph?.baseline ?: Float.NaN else (u.top + u.bottom) / 2f
                    if (at.isFinite()) on = at > r.top && at < r.bottom
                    on
                }.maxOfOrNull { it.bottom + it.dy } ?: continue
                was = own.maxOf { it.lastBaseline + 0.25f * DocLayout.firstSize(it) }
            }
            // (Only when its text is lower than it was: a tight box stays as tight as it is.)
            if (foot < was + 1f) continue
            val room = (r.bottom - was).coerceIn(2f, 10f)
            val more = foot + room - r.bottom
            if (more > 0.5f) plan.stretches[o] = DocObjects.Stretch { y, _ -> if (abs(y - r.bottom) < 1f + o.lineWidth) y + more else y }
        }
    }

    /**
     * Which picture of [page]'s model each of [objects] is, by its box: the numbers no longer agree once a picture is
     * taken off. Both are in drawing order, so pictures in one and the same box are told apart too.
     */
    private fun picturesOf(page: DocPage, objects: List<DocObjects.PageObject>): Map<DocObjects.PageObject, Int> {
        val left = objects.filter { it.kind == DocObjects.Kind.IMAGE }.toMutableList()
        fun near(a: DocRect, b: DocRect) =
            abs(a.left - b.left) <= 0.6f && abs(a.top - b.top) <= 0.6f && abs(a.right - b.right) <= 0.6f && abs(a.bottom - b.bottom) <= 0.6f
        val out = HashMap<DocObjects.PageObject, Int>()
        for (p in page.images) {
            if (p.deleted || p.id < 0) continue
            val o = left.firstOrNull { near(it.rect, p.rect) } ?: continue
            left -= o
            out[o] = p.id
        }
        return out
    }

    /** A changed block laid out again: its [paragraphs] as extracted (top first), what each still there has become, and which one its words were in. */
    private class Relaid(
        val laid: DocLayout.Laid, val paragraphs: List<DocParagraph>, val laidOf: Map<DocParagraph, DocLayout.Para>, val paragraphOf: Map<LineRun, DocParagraph>,
        /** The lines of changed paragraphs that stay as they are drawn (F958). */
        val staying: Set<DocLayout.Line>
    ) {
        /** True for what is drawn with words that were taken off: their underline, or the bullet of an item that is gone. */
        fun drops(o: DocObjects.PageObject): Boolean =
            o.thin && drops(o.rect) || o.kind == DocObjects.Kind.PATH && dotOf(o.rect, paragraphs)?.let { it !in laidOf } == true

        /** The same for a thin line at [rect]. */
        fun drops(rect: DocRect): Boolean = underlines(rect, paragraphs.filter { laidOf[it]?.kept != true }) { p, k -> lineOf(p, k) !in staying }

        /** How far down something at [rect] among the paragraphs goes with them; null when none of them is left. */
        fun shiftOf(rect: DocRect): Float? = objectShift(rect, paragraphs, laidOf, ::lineOf)

        /** How far to the right the bullet [o] goes with its item; 0 for anything else. */
        fun acrossOf(o: DocObjects.PageObject): Float {
            if (o.kind != DocObjects.Kind.PATH) return 0f
            val p = dotOf(o.rect, paragraphs) ?: return 0f
            val now = laidOf[p]?.takeIf { !it.kept }?.paragraph ?: return 0f
            return if (now.align == p.align) now.indentLeft + now.firstIndent - p.indentLeft - p.firstIndent else 0f
        }

        /** What line [k] of [p] on the page has become, when a line still starts where it did. */
        fun lineOf(p: DocParagraph, k: Int): DocLayout.Line? = laidOf[p]?.takeIf { !it.kept }?.lines?.firstOrNull { it.place == k }
    }

    /**
     * Lays [b], a changed text block or table cell whose words on the page are [runs], out again [dy] lower and adds its lines
     * to [flow]: paragraphs the person did not change stay as they are there (moved with a rise), and so do the lines of the
     * others that have the same words as before (F958); the rest is cut and written again.
     */
    private fun relay(
        plan: PagePlan, b: TextBlock, original: DocPage?, runs: List<Pair<LineRun, Float>>, measure: DocLayout.TextShaper, dy: Float, flow: MutableList<Unit>
    ): Relaid {
        val orig = extractedBlock(b, original)
        val laid = DocLayout.block(b, measure, dy, orig, keeps(b, original))
        plan.dirty += b.id
        plan.shiftOf[b] = dy
        val paragraphs = (orig?.paragraphs ?: b.paragraphs).filter { it.baseline.isFinite() }.sortedBy { it.baseline }
        val laidOf = java.util.IdentityHashMap<DocParagraph, DocLayout.Para>()
        for (o in paragraphs) laid.paragraphs.firstOrNull { it.paragraph.samePlace(o) }?.let { laidOf[o] = it }
        val paraOf = java.util.IdentityHashMap<LineRun, DocParagraph>()
        for ((r, y) in runs) paragraphAt(paragraphs, r, y)?.let { paraOf[r] = it }
        // A changed item keeps its own bullet or number, only moved, when it was drawn apart from the words.
        val ownMarker = java.util.IdentityHashMap<DocLayout.Para, List<Pair<LineRun, Float>>>()
        for ((o, para) in laidOf) {
            val mark = if (para.kept || para.marker == null) emptyList() else markerRuns(o, runs.filter { (r, _) -> paraOf[r] === o })
            if (mark.isNotEmpty() && para.paragraph.list == o.list && para.paragraph.listMarker == o.listMarker && para.paragraph.setIn(o)) ownMarker[para] = mark
        }
        val markers = ownMarker.values.flatten().map { it.first.part }.toSet()
        val staying = java.util.IdentityHashMap<DocLayout.Line, MutableList<Pair<LineRun, Float>>>()
        for ((r, y) in runs) {
            val o = paraOf[r]
            val para = o?.let { laidOf[it] }
            if (para?.kept == true || r.part in markers) continue
            // Words drawn as shapes can only be drawn again: letters are raised or lowered as they are, shapes are not (F1055).
            val line = if (r.span.shaped) null else para?.lines?.firstOrNull { it.stays && it.place == placeAt(o, y) }
            if (line != null) staying.getOrPut(line) { ArrayList() } += r to y else plan.cut[r.part] = r
        }
        for (para in laid.paragraphs) {
            if (para.kept) {
                runs.filter { (r, _) -> paraOf[r]?.let { laidOf[it] === para } == true }.groupBy { it.second }.toSortedMap().forEach { (_, rs) ->
                    flow += Unit(b, rs.minOf { it.first.top }, rs.maxOf { it.first.bottom }, runs = rs, dy = para.shift)
                }
                continue
            }
            val mark = ownMarker[para]
            val drawn = if (mark == null) para else para.copy(marker = null)
            for (line in drawn.lines) {
                val own = staying[line]
                // A new table and the empty line under it go to the next page together.
                val table = para.paragraph.grid?.let { g -> DocLayout.firstSize(para.paragraph).let { (g.height(it) + NewGrid.UNDER * it) } }
                flow += if (table != null) Unit(b, line.baseline - table, line.bottom, laid = line, para = drawn)
                else if (own == null) Unit(b, line.top, line.bottom, laid = line, para = drawn)
                else Unit(b, own.minOf { it.first.top }, own.maxOf { it.first.bottom }, runs = own, dy = line.baseline - para.pageBaseline(line, paragraphs))
            }
            if (mark != null) {
                // As high as the line it is on, and after it, so the two always go to the same page.
                val line = para.lines.first()
                val shift = line.baseline - para.paragraph.baseline
                flow += Unit(b, line.top - shift, line.bottom - shift, runs = mark, dy = shift)
            }
        }
        return Relaid(laid, paragraphs, laidOf, paraOf, staying.keys).also { plan.again[b.id] = it }
    }

    /** Where [line], which stays, is on the page: its baseline there, in the one of [extracted] this paragraph is. */
    private fun DocLayout.Para.pageBaseline(line: DocLayout.Line, extracted: List<DocParagraph>): Float =
        extracted.first { paragraph.samePlace(it) }.places[line.place].baseline

    /** Which of [p]'s lines on the page has the baseline [y]: the nearest. */
    private fun placeAt(p: DocParagraph, y: Float): Int = p.places.indices.minByOrNull { abs(p.places[it].baseline - y) } ?: -1

    /**
     * Clips go with what is drawn under them (F898). Many programs cut each cell of a table to its box: a row moved down by a
     * taller one above it went behind the edge of its old place, in the file but out of sight. A clip under which everything
     * moves alike moves with it; one under which only some of it does gets as much taller as its last line went down.
     */
    private fun clipsFollow(plan: PagePlan, text: PdfTextEditor.PageText, objects: List<DocObjects.PageObject>) {
        val clips = objects.filter { it.kind == DocObjects.Kind.CLIP && it.narrow }
        if (clips.isEmpty() || plan.shifts.values.all { it == 0f } && plan.objectMoves.isEmpty() && plan.stretches.isEmpty()) return
        /** Something drawn: the instructions that draw it, its box, and how far its top and its foot go down. */
        class Drawn(val ops: Set<Int>, val at: DocRect, val top: Float, val bottom: Float, val run: LineRun? = null)
        val words = text.lines.flatMap { it.runs }.filter { it.part !in plan.cut }.map { r ->
            val dy = plan.shifts[r.part] ?: 0f
            Drawn(text.instructions(r), DocRect(r.left, r.top, r.right, r.bottom), dy, dy, r)
        }
        val things = objects.filter { it.kind != DocObjects.Kind.CLIP && it.kind != DocObjects.Kind.SHADING && it !in plan.objectRemoves }.map { o ->
            val stretch = plan.stretches[o]
            val dy = plan.objectMoves[o] ?: 0f
            Drawn(
                setOf(o.lastOp), o.rect, if (stretch != null) stretch.y(o.rect.top, o.rect) - o.rect.top else dy,
                if (stretch != null) stretch.y(o.rect.bottom, o.rect) - o.rect.bottom else dy
            )
        }
        for (clip in clips) {
            val box = clip.rect
            val under = (words + things).filter { d ->
                d.ops.any { it > clip.lastOp && it < clip.until } && d.at.top < box.bottom && d.at.bottom > box.top && d.at.left < box.right && d.at.right > box.left
            }
            val ways = under.flatMap { listOf(it.top, it.bottom) }
            if (ways.all { abs(it) < 0.01f }) continue
            if (ways.max() - ways.min() < 0.05f) { plan.objectMoves[clip] = ways.first(); continue }
            // As far below its last line as before, and as far above its first.
            val foot = maxOf(box.bottom, under.maxOf { it.at.bottom + it.bottom } + box.bottom - under.maxOf { it.at.bottom })
            val head = minOf(box.top, under.minOf { it.at.top + it.top } + box.top - under.minOf { it.at.top })
            if (clip.single) {
                if (foot > box.bottom + 0.01f || head < box.top - 0.01f) {
                    plan.stretches[clip] = DocObjects.Stretch { y, _ -> if (abs(y - box.bottom) < 0.5f) y + foot - box.bottom else if (abs(y - box.top) < 0.5f) y + head - box.top else y }
                }
                continue
            }
            // A clip of another shape: the words that would leave it are written anew, over everything and under no clip.
            for (d in under) if (d.run != null && d.top != 0f && (d.at.bottom + d.bottom > box.bottom + 1f || d.at.top + d.top < box.top - 1f)) {
                plan.cut[d.run.part] = d.run
                plan.units += Unit(d.run, d.run.top, d.run.bottom, runs = listOf(d.run to d.run.baseline), dy = d.top)
            }
        }
    }

    /**
     * The one of [paragraphs] that [run], on baseline [y], is in: with a line nearest that baseline and, of several there
     * (a column read together with the one beside it), the one it stands in.
     */
    private fun paragraphAt(paragraphs: List<DocParagraph>, run: LineRun, y: Float): DocParagraph? {
        val lines = paragraphs.flatMap { p -> linesOf(p).map { p to it } }
        val near = lines.minOfOrNull { (_, l) -> abs(l.baseline - y) } ?: return null
        val x = (run.left + run.right) / 2f
        return lines.filter { (_, l) -> abs(l.baseline - y) <= near + 0.2f * run.span.fontSize }
            .minWithOrNull(compareBy({ (_, l) -> maxOf(l.left - x, x - l.right, 0f) }, { (_, l) -> abs(l.baseline - y) }))?.first
    }

    /** True when [b] as found on the page has a line with the baseline [y] that reaches over [x]. */
    private fun holds(b: DocBlock, x: Float, y: Float): Boolean = when (b) {
        is DocTable -> b.cellBlocks.any { holds(it, x, y) }
        is TextBlock -> b.paragraphs.any { p -> p.baseline.isFinite() && linesOf(p).any { l -> abs(l.baseline - y) < 1f && x >= l.left - 1f && x <= l.right + 1f } }
    }

    /** Where [p]'s lines are on the page (one line at its baseline when only that is known). */
    private fun linesOf(p: DocParagraph): List<LinePlace> = p.places.ifEmpty { listOf(LinePlace(0, p.region.left, p.region.right, p.baseline)) }

    /**
     * The runs of [runs] (those of list item [p]) that draw its marker and nothing else: none when the marker is in one
     * piece with the item's words, which is then cut and written again as a whole.
     */
    private fun markerRuns(p: DocParagraph, runs: List<Pair<LineRun, Float>>): List<Pair<LineRun, Float>> {
        val words = p.places.firstOrNull()?.left ?: return emptyList()
        if (p.listMarker.isEmpty()) return emptyList()
        val mark = runs.filter { (r, _) -> r.right <= words + 0.5f && abs(r.baseline - p.baseline) <= 0.6f * DocLayout.firstSize(p) }
        return if (mark.sortedBy { it.first.left }.joinToString("") { it.first.text.trim() } == p.listMarker) mark else emptyList()
    }

    /** The list item of [paragraphs] whose bullet the shape at [rect] is, when it is one: a small filled mark just before the item's words. */
    private fun dotOf(rect: DocRect, paragraphs: List<DocParagraph>): DocParagraph? {
        if (rect.width > 9f || rect.height > 9f) return null
        return paragraphs.firstOrNull { p ->
            val line = p.places.firstOrNull() ?: return@firstOrNull false
            val size = DocLayout.firstSize(p)
            rect.right <= line.left + 0.5f && rect.left > line.left - 3f * size && rect.centreY < line.baseline + 0.1f * size && rect.centreY > line.baseline - size
        }
    }

    /**
     * True when the thin line at [rect] is under or through words of one of [paragraphs] (their underline, drawn again with them),
     * not a rule of the page. [again] says which of a paragraph's lines are written again: the others keep theirs.
     */
    private fun underlines(rect: DocRect, paragraphs: List<DocParagraph>, again: (DocParagraph, Int) -> Boolean): Boolean {
        if (rect.width < rect.height) return false
        return paragraphs.any { p ->
            val size = DocLayout.firstSize(p)
            val decorated = p.runs.any { it.style.underline || it.style.strike }
            linesOf(p).withIndex().any { (k, l) ->
                again(p, k) && rect.centreY >= l.baseline - 0.5f * size && rect.centreY <= l.baseline + 0.4f * size &&
                    rect.left >= l.left - size && rect.right <= l.right + size && (decorated || rect.width < (l.right - l.left) * 0.98f)
            }
        }
    }

    /**
     * How far something at [rect] among [paragraphs] (as extracted, top first) moves with them: with the line it is on; else with
     * the heading above it, or whichever neighbour is nearer. [laidOf] has the paragraphs still there, [lineOf] what each line of
     * the page has become; null when no paragraph is left.
     */
    private fun objectShift(rect: DocRect, paragraphs: List<DocParagraph>, laidOf: Map<DocParagraph, DocLayout.Para>, lineOf: (DocParagraph, Int) -> DocLayout.Line?): Float? {
        fun first(p: DocParagraph) = laidOf[p]?.let { it.firstBaseline - p.baseline }
        fun last(p: DocParagraph) = laidOf[p]?.let { it.lastBaseline - (p.lastBaseline.takeIf { b -> b.isFinite() } ?: p.baseline) }
        // A picture beside several lines goes with the one at its top: text that grows lower down leaves it where it is (F1068).
        val tall = paragraphs.firstOrNull { it.lastBaseline >= rect.top }?.let { rect.height > 2.5f * DocLayout.firstSize(it) } == true
        val y = if (tall) rect.top + 4f else rect.centreY
        val on = paragraphs.filter { p -> val s = DocLayout.firstSize(p); linesOf(p).any { y >= it.baseline - s && y <= it.baseline + 0.25f * s } }
            .minByOrNull { p -> linesOf(p).minOf { abs(it.baseline - 0.35f * DocLayout.firstSize(p) - y) } }
        if (on != null) {
            val k = linesOf(on).indices.minByOrNull { abs(linesOf(on)[it].baseline - 0.35f * DocLayout.firstSize(on) - y) } ?: 0
            lineOf(on, k)?.let { return it.baseline - linesOf(on)[k].baseline }
            first(on)?.let { return it }
        }
        val above = paragraphs.lastOrNull { it.lastBaseline <= y }
        val below = paragraphs.firstOrNull { it.baseline > y }
        val up = above?.let(::last)
        val down = below?.let(::first)
        if (up != null && down != null) {
            val toAbove = rect.top - above.lastBaseline - 0.25f * DocLayout.firstSize(above)
            val toBelow = below.baseline - 0.8f * DocLayout.firstSize(below) - rect.bottom
            return if (above.headingLevel > 0 || toAbove <= toBelow) up else down
        }
        return up ?: down ?: paragraphs.firstOrNull { it.baseline > y && it in laidOf }?.let(::first) ?: paragraphs.lastOrNull { it.baseline <= y && it in laidOf }?.let(::last)
    }

    /** The lines of the new table of [p], its top at [top] in the column [band]. */
    private fun newTable(plan: PagePlan, p: DocParagraph, band: DocRect, top: Float, cont: Int) {
        val g = p.grid ?: return
        val high = g.rowHeight(DocLayout.firstSize(p))
        val half = NEW_LINE / 2f
        for (r in 0..g.rows) plan.drawn += Triple(DocRect(band.left - half, top + r * high - half, band.right + half, top + r * high + half), 0, cont)
        for (c in 0..g.cols) {
            val x = band.left + band.width * c / g.cols
            plan.drawn += Triple(DocRect(x - half, top - half, x + half, top + g.rows * high + half), 0, cont)
        }
        plan.landing = Triple(band.left + band.width / g.cols / 2f, top + high / 2f, cont)
    }

    /** How thick the lines of a new table are, and of a new row's where the table's own are not known. */
    private const val NEW_LINE = 0.75f

    /**
     * A table with a changed cell (R7): cells that grew make their row taller; each row, its rules and shading and the
     * cells' words move down by the rows above them that grew, and everything below the table moves down by the total
     * (the caller adds it to the flow). The table's drawn rules and fills are written again where they are in the content, as
     * tall as its rows now are. Returns how far the table grew, or null when it would run past the page bottom: then its rows keep
     * their height, the table does not move and the flow below stops ([StopReason.TABLE_OVERFLOW]). A table with a curved
     * or slanted drawing across its cells keeps its rows' heights too ([StopReason.TABLE_SHAPE]) and moves as a whole.
     * Either way the changed cells are cut and written again, so words taken out of a cell never stay in the file.
     * [shaped]: words of Indian scripts over its cells, which go with their row (F1055).
     */
    private fun planTable(
        plan: PagePlan, page: DocPage, original: DocPage?, t: DocTable, dyIn: Float, runs: List<Pair<LineRun, Float>>, objects: List<DocObjects.PageObject>,
        measure: DocLayout.TextShaper, floor: Float, stops: MutableList<FlowStop>, flow: MutableList<Unit>, frozen: Boolean,
        shaped: Map<TextBlock, List<Pair<LineRun, Float>>> = emptyMap()
    ): Float? {
        val rows = t.rows
        // A table without rules has no line under a row to keep clear of: a row is as tall as its lowest line of words.
        val pad = if (t.ruled) DocTables.CELL_PAD else 0f
        // Only paths that are positively rules or shading are taken out and redrawn. Any other drawing in a cell is kept
        // and moves with its row; a curve or slanted line that is not inside one cell (rules mixed with other drawing in
        // one path) cannot be told apart, so the table's rows keep their heights and its drawings move as they are.
        val mineAll = objects.filter { plan.objectOwner[it] === t }
        fun inOneCell(r: DocRect) = t.cells.any { c ->
            r.left >= t.colEdges[c.col] && r.right <= t.colEdges[c.col + c.colSpan] && r.top >= t.rowEdges[c.row] && r.bottom <= t.rowEdges[c.row + c.rowSpan]
        }
        val rigid = mineAll.any { it.kind == DocObjects.Kind.PATH && !it.simple && !inOneCell(it.rect) }
        fun cellRect(c: DocCell) = DocRect(t.colEdges[c.col], t.rowEdges[c.row], t.colEdges[c.col + c.colSpan], t.rowEdges[c.row + c.rowSpan])
        // A row or column added or taken out: the lines and words of the others go where they then are, and its own are drawn
        // or cut. Not where a merged cell, or something that is no line, box or word, is in the way.
        val change = t.change?.let { ch ->
            val columns = ch.op == TableOp.ADD_COLUMN || ch.op == TableOp.DELETE_COLUMN
            val fields = page.fixed.any { it is FixedItem.Widget && t.region.contains(it.rect.centreX, it.rect.centreY) }
            val blocked = rigid || fields || t.mergedAcross(ch) || t.cells.any { it.blockId < 0 && it.text.isNotBlank() } ||
                columns && (shaped.isNotEmpty() || mineAll.any { it.kind != DocObjects.Kind.PATH || !it.simple } || TableColumns(t, ch).narrowest < MIN_COLUMN)
            if (blocked) { plan.refused = StopReason.TABLE_SHAPE; null } else ch
        }
        val columns = change?.takeIf { it.op == TableOp.ADD_COLUMN || it.op == TableOp.DELETE_COLUMN }?.let { TableColumns(t, it) }
        fun goes(c: DocCell) = change?.op == TableOp.DELETE_ROW && c.row == change.at || change?.op == TableOp.DELETE_COLUMN && c.col == change.at
        val blockOf = t.cellBlocks.associateBy { it.id }.let { own ->
            if (columns == null) own else own + t.cells.mapNotNull { c -> own[c.blockId]?.takeIf { !goes(c) && (it.dirty || it.text.isNotBlank()) }?.let { it.id to columns.inPlace(it, c) } }
        }
        fun cellOver(b: TextBlock) = t.cells.firstOrNull { cellRect(it).contains(b.region.centreX, b.region.centreY) }
        val grow = FloatArray(rows)
        // Without rules: the last baseline each row has now (its cells' as they were found), which a changed cell may reach.
        val rowLast = if (t.ruled) null else FloatArray(rows) { r ->
            t.cells.filter { it.row == r }.mapNotNull { c -> blockOf[c.blockId]?.lastBaseline?.takeIf { it.isFinite() } }.maxOrNull() ?: Float.NaN
        }
        val needs = t.cells.mapNotNull { c ->
            val b = blockOf[c.blockId]?.takeIf { it.dirty && !goes(c) } ?: return@mapNotNull null
            val laid = DocLayout.block(b, measure, 0f, extractedBlock(b, original), keeps(b, original))
            val need = when {
                b.paragraphs.all { it.text.isBlank() } || laid.lines.isEmpty() -> 0f
                rowLast != null && rowLast[c.row].isFinite() -> t.rowEdges[c.row + 1] - t.rowEdges[c.row] + (laid.lines.maxOf { it.baseline } - rowLast[c.row])
                else -> {
                    // Not more room under the last line than the page itself leaves there: a tight row grew for a letter put right (F958).
                    // Words that hang over the row's lower edge may go on doing so (F989).
                    val last = laid.lines.maxOf { it.baseline }
                    val own = extractedBlock(b, original)?.lastBaseline?.takeIf { it.isFinite() }?.let { t.rowEdges[c.row + c.rowSpan] - it }
                    last + minOf(laid.bottom + pad - last, own ?: Float.MAX_VALUE) - t.rowEdges[c.row]
                }
            }
            c to need
        }.plus(shaped.keys.filter { it.dirty }.mapNotNull { b ->
            val c = cellOver(b)?.takeIf { !goes(it) } ?: return@mapNotNull null
            val laid = DocLayout.block(b, measure, 0f, extractedBlock(b, original), keeps(b, original))
            if (laid.lines.isEmpty()) null else c to laid.bottom + minOf(pad, maxOf(0f, t.rowEdges[c.row + c.rowSpan] - b.region.bottom)) - t.rowEdges[c.row]
        }).sortedBy { it.first.row + it.first.rowSpan }
        for ((c, need) in needs) {
            val last = c.row + c.rowSpan - 1
            val have = (c.row..last).sumOf { (t.rowEdges[it + 1] - t.rowEdges[it] + grow[it]).toDouble() }.toFloat()
            if (need > have + 0.01f) grow[last] += need - have
        }
        // Where the new row starts, under the (perhaps taller) one it comes after.
        var newRow = 0f
        if (change?.op == TableOp.ADD_ROW) { newRow = grow[change.at]; grow[change.at] += newRowHeight(t) }
        if (change?.op == TableOp.DELETE_ROW) grow[change.at] = t.rowEdges[change.at] - t.rowEdges[change.at + 1]
        var total = grow.sum()
        var dy = dyIn
        var overflowed = false
        if (rigid && total > 0f) {
            stops += FlowStop(page.index, t.id, StopReason.TABLE_SHAPE)
            grow.fill(0f); total = 0f
        }
        if ((frozen && total > 0f) || (t.region.bottom + dy + total > floor + 0.5f && (total > 0f || dy > 0f))) {
            stops += FlowStop(page.index, t.id, StopReason.TABLE_OVERFLOW)
            if (change != null) plan.refused = StopReason.TABLE_OVERFLOW
            grow.fill(0f); total = 0f; dy = 0f; overflowed = true
        }
        val cum = FloatArray(rows + 1)
        for (r in 0 until rows) cum[r + 1] = cum[r] + grow[r]
        fun move(y: Float): Float = when {
            y <= t.rowEdges.first() -> y + dy
            y >= t.rowEdges.last() -> y + dy + total
            else -> {
                val k = (0 until rows).first { y < t.rowEdges[it + 1] }
                val h = (t.rowEdges[k + 1] - t.rowEdges[k]).coerceAtLeast(0.01f)
                y + dy + cum[k] + grow[k] * (y - t.rowEdges[k]) / h
            }
        }
        plan.shiftOf[t] = dy
        fun rowDy(row: Int) = dy + cum[row]
        plan.inTable[t.id] = { y -> rowDy((0 until rows).lastOrNull { t.rowEdges[it] <= y } ?: 0) }
        // The words: a changed cell is laid again in its (wider or taller) room, the others move with their row.
        class Changed(val rect: DocRect, val words: DocRect, val again: Relaid)
        val changed = ArrayList<Changed>()
        // The cell a run's words were read into, whatever its box says (F972): in a table with merged cells or large words that stand
        // over a rule, the two could differ, and the words of a changed cell stayed on the page under the new ones.
        val wordsOf = t.cells.mapNotNull { c -> blockOf[c.blockId]?.let { b -> c to (extractedBlock(b, original) ?: b) } }
        val ownersOf = HashMap<Int, MutableList<Pair<DocCell, TextBlock>>>()
        for (w in wordsOf) for (span in w.second.sourceSpans.toSet()) ownersOf.getOrPut(span) { ArrayList() } += w
        fun cellOfRun(run: LineRun): DocCell? {
            val cx = (run.left + run.right) / 2f; val cy = (run.top + run.bottom) / 2f
            val own = ownersOf[run.span.index].orEmpty()
            return (if (own.size < 2) null else own.firstOrNull { (_, b) -> holds(b, cx, run.baseline) })?.first
                ?: own.firstOrNull { (_, b) -> b.region.contains(cx, cy, 2f) }?.first
                ?: own.singleOrNull()?.first
                ?: t.cells.minByOrNull { c -> cellRect(c).let { maxOf(it.left - cx, cx - it.right, 0f) + maxOf(it.top - cy, cy - it.bottom, 0f) } }
        }
        val byCell = runs.groupBy { cellOfRun(it.first) }
        for (c in t.cells) {
            val b = blockOf[c.blockId]
            val cellRuns = byCell[c].orEmpty()
            if (goes(c)) { for ((r, _) in cellRuns) plan.cut[r.part] = r; continue }
            if (b != null && b.dirty) changed += Changed(cellRect(c), b.region, relay(plan, b, original, cellRuns, measure, rowDy(c.row), flow))
            else {
                val shift = rowDy(c.row)
                if (shift != 0f) cellRuns.groupBy { it.second }.toSortedMap().forEach { (_, rs) ->
                    flow += Unit(t, rs.minOf { it.first.top }, rs.maxOf { it.first.bottom }, runs = rs, dy = shift)
                }
            }
        }
        for ((b, own) in shaped) {
            val c = cellOver(b)
            if (c != null && goes(c)) { for ((r, _) in own) plan.cut[r.part] = r; continue }
            val shift = rowDy(c?.row ?: 0)
            if (b.dirty || shift != 0f) relay(plan, b, original, own, measure, shift, flow) else plan.shiftOf[b] = 0f
        }
        when (change?.op) {
            TableOp.DELETE_ROW -> plan.removed += DocRect(t.region.left, t.rowEdges[change.at], t.region.right, t.rowEdges[change.at + 1])
            TableOp.DELETE_COLUMN -> plan.removed += DocRect(t.colEdges[change.at], t.region.top, t.colEdges[change.at + 1], t.region.bottom)
            else -> Unit
        }
        // The drawn things: lines and shading as tall as the rows now are; pictures move with their row.
        val mine = mineAll
        /** Something drawn inside a changed cell, clear of its lines. */
        fun changedAt(r: DocRect) = changed.firstOrNull { c -> r.left > c.rect.left + 1f && r.right < c.rect.right - 1f && r.top > c.rect.top + 1f && r.bottom < c.rect.bottom - 1f }
        /** Drawn in the row or column that goes, and nowhere else: a side of one of its cells, or its shading. */
        fun goesWith(r: DocRect) = when (change?.op) {
            TableOp.DELETE_ROW -> r.height > 2.5f && r.top >= t.rowEdges[change.at] - 1.5f && r.bottom <= t.rowEdges[change.at + 1] + 1.5f
            TableOp.DELETE_COLUMN -> r.width > 2.5f && r.left >= t.colEdges[change.at] - 1.5f && r.right <= t.colEdges[change.at + 1] + 1.5f
            else -> false
        }
        fun rowAt(y: Float) = (0 until rows).lastOrNull { t.rowEdges[it] <= y } ?: 0
        for (o in mine) {
            if (o.kind != DocObjects.Kind.PATH || !o.simple || rigid) continue
            // A line under words of a changed cell goes with them; what is drawn round them grows as they do.
            fun drops(r: DocRect) = r.height <= 2.5f && r.width >= r.height && changedAt(r)?.again?.drops(r) == true
            if (change == null && total == 0f && dy == 0f && !drops(o.rect) && !(changed.isNotEmpty() && o.rect.height > 2.5f)) continue
            plan.stretches[o] = DocObjects.Stretch({ !drops(it) && !goesWith(it) }, columns?.let { cols -> { x, r -> cols.x(x, r) } }) { y, r ->
                val c = changedAt(r)
                when {
                    r.top <= t.rowEdges[rowAt(r.centreY)] + 2.5f || r.bottom >= t.rowEdges[rowAt(r.centreY) + 1] - 2.5f -> move(y)
                    c == null -> y + rowDy(rowAt(r.centreY))
                    r.top <= c.words.top + 1f && r.bottom >= c.words.bottom - 1f && y > r.centreY -> y + rowDy(rowAt(r.centreY)) + c.again.laid.delta
                    else -> y + (c.again.shiftOf(r) ?: rowDy(rowAt(r.centreY)))
                }
            }
        }
        for (o in mine) {
            if (o.kind != DocObjects.Kind.IMAGE && !(o.kind == DocObjects.Kind.PATH && (rigid || !o.simple))) continue
            val row = (0 until rows).lastOrNull { t.rowEdges[it] <= o.rect.centreY }?.coerceAtLeast(0) ?: 0
            if (change?.op == TableOp.DELETE_ROW && row == change.at) { plan.objectRemoves += o; continue }
            val shift = dy + cum[row]
            if (shift != 0f) flow += Unit(o, o.rect.top, o.rect.bottom, obj = o, dy = shift)
        }
        if (change != null && !overflowed) {
            val lines = mineAll.filter { it.kind == DocObjects.Kind.PATH && it.simple }
            val look = lines.filter { it.thin }.maxByOrNull { maxOf(it.rect.width, it.rect.height) } ?: lines.firstOrNull { it.stroke != null }
            val colour = look?.let { it.stroke ?: it.fill } ?: 0
            val half = (look?.let { o -> if (o.stroke == null) minOf(o.rect.width, o.rect.height) else o.lineWidth * maxOf(abs(o.ctm.scaleX), abs(o.ctm.shearX)) } ?: NEW_LINE).coerceIn(0.25f, 3f) / 2f
            fun rowTop(r: Int) = t.rowEdges[r] + dy + cum[r]
            if (change.op == TableOp.ADD_ROW) {
                val y = rowTop(change.at) + t.rowEdges[change.at + 1] - t.rowEdges[change.at] + newRow
                for (c in 0 until t.cols) {
                    if (t.cells.any { it.row <= change.at && it.row + it.rowSpan > change.at + 1 && c in it.col until it.col + it.colSpan }) continue
                    plan.drawn += Triple(DocRect(t.colEdges[c] - half, y - half, t.colEdges[c + 1] + half, y + half), colour, -1)
                }
                plan.landing = Triple((t.colEdges[0] + t.colEdges[1]) / 2f, (y + rowTop(change.at + 1).coerceAtLeast(y)) / 2f, -1)
            }
            val added = columns?.added
            if (added != null) for (r in 0 until rows) {
                val across = t.cells.any { it.col <= change.at && it.col + it.colSpan > change.at + 1 && r in it.row until it.row + it.rowSpan }
                // Shaded as the cell beside it is, when that has a shading of its own.
                val fill = if (across) null else lines.lastOrNull { o ->
                    o.fill != null && !o.thin && o.rect.contains((t.colEdges[change.at] + t.colEdges[change.at + 1]) / 2f, (t.rowEdges[r] + t.rowEdges[r + 1]) / 2f) && o.rect.right < t.colEdges[change.at + 1] + 2.5f
                }?.fill
                if (fill != null) plan.drawn += Triple(DocRect(added.start, rowTop(r), added.endInclusive, rowTop(r + 1)), fill, -1)
            }
            if (added != null) for (r in 0 until rows) {
                val across = t.cells.any { it.col <= change.at && it.col + it.colSpan > change.at + 1 && r in it.row until it.row + it.rowSpan }
                if (across) continue
                for (k in listOf(r, r + 1)) {
                    // One long line that runs under the new column too is there already.
                    val edge = t.colEdges[change.at + 1]
                    if (change.at < t.cols - 1 && lines.any { it.thin && abs(it.rect.centreY - t.rowEdges[k]) < 1.5f && it.rect.left < edge - 3f && it.rect.right > edge + 3f }) continue
                    val y = rowTop(k)
                    plan.drawn += Triple(DocRect(added.start - half, y - half, added.endInclusive + half, y + half), colour, -1)
                }
                plan.drawn += Triple(DocRect(added.endInclusive - half, rowTop(r) - half, added.endInclusive + half, rowTop(r + 1) + half), colour, -1)
            }
            if (added != null) plan.landing = Triple((added.start + added.endInclusive) / 2f, (rowTop(0) + rowTop(1)) / 2f, -1)
            if (change.op == TableOp.DELETE_ROW) plan.landing = Triple((t.colEdges[0] + t.colEdges[1]) / 2f, minOf(change.at, rows - 2).let { r -> rowTop(if (r < change.at) r else r + 1) + 4f }, -1)
            if (change.op == TableOp.DELETE_COLUMN) plan.landing = Triple(t.colEdges[0] + 4f, rowTop(0) + 4f, -1)
        }
        return if (overflowed) null else total
    }

    /** No column is made narrower than this. */
    private const val MIN_COLUMN = 24f

    /** How tall a new row of [t] is: as its lowest one, but with room for a line of its words. */
    private fun newRowHeight(t: DocTable): Float {
        val line = t.cellBlocks.maxOfOrNull { b -> b.paragraphs.maxOfOrNull(DocLayout::firstSize) ?: 0f } ?: RunStyle.PLAIN.size
        return (0 until t.rows).minOf { t.rowEdges[it + 1] - t.rowEdges[it] }.coerceIn(line * 1.25f + DocTables.CELL_PAD, maxOf(60f, line * 1.25f + DocTables.CELL_PAD))
    }

    private fun styleOf(span: PdfTextEditor.Span) = RunStyle(
        fontRef = span.fontName, family = PdfTextEditor.familyOfName(span.fontName), size = span.fontSize,
        bold = span.bold, italic = span.italic, colour = span.colour and 0xFFFFFF
    )

    /** A run of a line as it is, drawn again at its place [dy] lower on page [page] in its own font (from [fontsFrom]). */
    private fun runEdit(run: LineRun, baseline: Float, page: Int, fontsFrom: Int, dy: Float = 0f): Edit {
        val s = run.span
        // Where its first letter stands: for words that do not read across the page, in the corner of the box they start in (F976).
        val foot = 0.25f * s.fontSize.coerceAtLeast(1f)
        val (x, y) = when (s.turn) {
            90 -> run.right - foot to run.bottom
            180 -> run.right to run.top + foot
            270 -> run.left + foot to run.top
            else -> run.left to baseline
        }
        return Edit(
            page, PdfTextEditor.NEW, run.text, bold = s.bold, italic = s.italic, size = s.fontSize, colour = s.colour and 0xFFFFFF,
            x = x, y = y + dy, runs = listOf(StyledRange(0, run.text.length, styleOf(s))),
            letterSpacing = s.charSpacing, wordSpacing = s.wordSpacing, scaling = s.horizontalScaling, fontsFrom = fontsFrom, turn = s.turn.coerceAtLeast(0)
        )
    }

    /** The edits that draw [u] on page [page] (fonts from [fontsFrom]), [dy] below where it was laid or found. */
    private fun drawEdits(u: Unit, page: Int, fontsFrom: Int, dy: Float, rich: PdfTextEditor.RichFonts): List<Edit> {
        val line = u.laid
        if (line == null) return u.runs.map { (r, _) -> runEdit(r, r.baseline, page, fontsFrom, dy) }
        val out = ArrayList<Edit>()
        val para = u.para!!
        val marker = para.marker
        if (marker != null && line === para.lines.first()) out += Edit(
            page, PdfTextEditor.NEW, marker.text, bold = marker.style.bold, italic = marker.style.italic, size = marker.style.size,
            colour = marker.style.colour, x = marker.x, y = line.baseline + dy, runs = listOf(StyledRange(0, marker.text.length, marker.style)), fontsFrom = fontsFrom
        )
        val text = line.text
        if (text.isBlank()) return out
        val first = line.pieces.first().style
        if (line.pieces.any { rich.shaped(fontsFrom, it.style, it.text) }) {
            // Indian scripts: drawn as shapes with their text invisible over them, marked so they stay editable (M1).
            fun shapes(words: String, style: RunStyle, x: Float) = Edit(
                page, PdfTextEditor.NEW, words, family = if (style.family == PdfTextEditor.Family.ORIGINAL) PdfTextEditor.Family.SANS else style.family,
                bold = style.bold, italic = style.italic, size = style.size, colour = style.colour, x = x, y = line.baseline + dy,
                underline = style.underline, strike = style.strike, highlight = style.highlight, lineSpacing = para.paragraph.lineSpacing
            )
            // Shapes are drawn in one style: a line in several is drawn a piece at a time, each in its own (F918).
            if (line.pieces.all { it.style.copy(fontRef = "") == first.copy(fontRef = "") }) out += shapes(text, first, line.left)
            else for (p in line.pieces) when {
                p.text.isBlank() -> kotlin.Unit
                rich.shaped(fontsFrom, p.style, p.text) -> out += shapes(p.text, p.style, p.x)
                else -> out += Edit(
                    page, PdfTextEditor.NEW, p.text, bold = p.style.bold, italic = p.style.italic, size = p.style.size, colour = p.style.colour,
                    x = p.x, y = line.baseline + dy, runs = listOf(StyledRange(0, p.text.length, p.style)), fontsFrom = fontsFrom
                )
            }
            return out
        }
        // The words between two tabs are one edit, each where the layout put it.
        val groups = ArrayList<MutableList<DocLayout.Piece>>().apply { add(ArrayList()) }
        for (p in line.pieces) if (p.text == "\t") groups += ArrayList<DocLayout.Piece>() else groups.last() += p
        for (group in groups) {
            if (group.all { it.text.isBlank() }) continue
            // (The hyphen of a word the page splits at the line's end is drawn with the letters before it.)
            val pieces = if (group === groups.last()) group + listOfNotNull(line.hyphen) else group
            val style = group.first().style
            var at = 0
            val ranges = pieces.map { p -> StyledRange(at, at + p.text.length, p.style).also { at += p.text.length } }
            out += Edit(
                page, PdfTextEditor.NEW, pieces.joinToString("") { it.text }, bold = style.bold, italic = style.italic, size = line.size, colour = style.colour,
                x = group.first().x, y = line.baseline + dy, runs = ranges, wordSpacing = line.wordSpacing, fontsFrom = fontsFrom
            )
        }
        return out
    }

    // ---- links and notes ---------------------------------------------------------------------------------------

    private fun displayRect(page: PDPage, r: PDRectangle): DocRect {
        val box = page.cropBox
        val rotation = ((page.rotation % 360) + 360) % 360
        fun point(x: Float, y: Float): Pair<Float, Float> {
            val rx = x - box.lowerLeftX
            val ry = y - box.lowerLeftY
            return when (rotation) {
                90 -> ry to rx
                180 -> (box.width - rx) to ry
                270 -> (box.height - ry) to (box.width - rx)
                else -> rx to (box.height - ry)
            }
        }
        val (ax, ay) = point(r.lowerLeftX, r.lowerLeftY)
        val (bx, by) = point(r.upperRightX, r.upperRightY)
        return DocRect(minOf(ax, bx), minOf(ay, by), maxOf(ax, bx), maxOf(ay, by))
    }

    private fun pageRect(page: PDPage, d: DocRect): PDRectangle {
        val box = page.cropBox
        val rotation = ((page.rotation % 360) + 360) % 360
        fun point(dx: Float, dy: Float): Pair<Float, Float> {
            val (rx, ry) = when (rotation) {
                90 -> dy to dx
                180 -> (box.width - dx) to dy
                270 -> (box.width - dy) to (box.height - dx)
                else -> dx to (box.height - dy)
            }
            return (box.lowerLeftX + rx) to (box.lowerLeftY + ry)
        }
        val (ax, ay) = point(d.left, d.top)
        val (bx, by) = point(d.right, d.bottom)
        return PDRectangle(minOf(ax, bx), minOf(ay, by), maxOf(ax, bx) - minOf(ax, bx), maxOf(ay, by) - minOf(ay, by))
    }

    /**
     * What became of the words and pictures of [plan]'s page, for what lies over them: the continuation page each went to (-1:
     * none, it is on its own page) and how far below its old place it is there.
     */
    private class Went(private val plan: PagePlan) {
        private class Thing(val rect: DocRect, val cont: Int, val dy: Float, val run: LineRun? = null)
        private val things = ArrayList<Thing>()
        /** Words of paragraphs that were written again, with the block they were in. */
        private val rewritten = java.util.IdentityHashMap<LineRun, Int>()

        init {
            val unitOf = java.util.IdentityHashMap<Any, Unit>()
            for (u in plan.units) { u.runs.forEach { unitOf[it.first] = u }; u.laid?.let { unitOf[it] = u }; u.obj?.let { unitOf[it] = u } }
            val changed = java.util.IdentityHashMap<LineRun, Pair<Int, Float>?>()
            for ((id, again) in plan.again) for ((r, p) in again.paragraphOf) {
                val para = again.laidOf[p]
                if (para?.kept == true || r.part !in plan.cut) continue
                rewritten[r] = id
                // The line that starts as its own did; else its first line, its last one, or as many lines down as it was.
                val places = p.places.map { it.baseline }
                val k = places.indices.minByOrNull { abs(places[it] - r.baseline) } ?: 0
                val line = para?.lines?.let { lines -> lines.firstOrNull { it.place == k } ?: if (k > 0 && k == places.lastIndex) lines.last() else lines[k.coerceAtMost(lines.lastIndex)] }
                changed[r] = line?.let { l -> val u = unitOf[l]; (u?.cont ?: -1) to l.baseline + (u?.dy ?: 0f) - (places.getOrNull(k) ?: r.baseline) }
            }
            for (line in plan.lines) for (r in line.runs) {
                val u = unitOf[r]
                val (cont, dy) = when {
                    u != null -> u.cont to u.dy
                    changed.containsKey(r) -> changed[r] ?: continue
                    else -> -1 to (plan.shifts[r.part] ?: 0f)
                }
                things += Thing(DocRect(r.left, r.top, r.right, r.bottom), cont, dy, r)
            }
            for (o in plan.pictures.keys) if (unitOf[o] != null || o !in plan.objectRemoves) things += Thing(o.rect, unitOf[o]?.cont ?: -1, unitOf[o]?.dy ?: plan.objectMoves[o] ?: 0f)
        }

        /** The block whose changed words are under the middle of [rect]; null when there are none, or they are as they were. */
        fun changedUnder(rect: DocRect): Int? = rewritten.entries.filter { (r, _) ->
            rect.centreX >= r.left - 1.5f && rect.centreX <= r.right + 1.5f && rect.centreY >= r.top - 0.3f * r.span.fontSize && rect.centreY <= r.bottom + 0.3f * r.span.fontSize
        }.minByOrNull { (r, _) -> abs((r.top + r.bottom) / 2f - rect.centreY) }?.value

        /** Where something at [rect] goes: with what is under its middle, else with the words or picture nearest to it. */
        fun of(rect: DocRect): Pair<Int, Float> {
            fun gap(a0: Float, a1: Float, b0: Float, b1: Float) = maxOf(a0 - b1, b0 - a1, 0f)
            val under = things.filter { it.rect.contains(rect.centreX, rect.centreY, 1.5f) }
            val at = under.minByOrNull { it.rect.width * it.rect.height }
                ?: things.minByOrNull { gap(it.rect.top, it.rect.bottom, rect.top, rect.bottom) + 0.5f * gap(it.rect.left, it.rect.right, rect.left, rect.right) + 0.01f * abs(it.rect.centreY - rect.centreY) }
            return if (at == null) -1 to 0f else at.cont to at.dy
        }
    }

    /** The marks on words: gone with the words they were on when those change. */
    private val ON_WORDS = setOf("Highlight", "Underline", "Squiggly", "StrikeOut")

    /**
     * Moves, keeps or drops the annotations of [plan]'s page. A link goes with its words and a mark on words that changed is
     * dropped; everything else (a signature, a stamp, a note, ink) is the person's own and stays, as far below or beside the
     * nearest words as it was (F898). Returns links kept, links dropped, notes dropped.
     */
    private fun annotations(doc: PDDocument, plan: PagePlan, made: List<PDPage>): IntArray {
        val page = plan.source ?: return intArrayOf(0, 0, 0)
        val annots = runCatching { page.annotations }.getOrNull() ?: return intArrayOf(0, 0, 0)
        val keep = ArrayList<PDAnnotation>()
        val moved = HashMap<Int, MutableList<PDAnnotation>>()
        var kept = 0; var dropped = 0; var notes = 0
        val gone = ArrayList<PDAnnotation>()
        val went = Went(plan)
        for (a in annots) {
            val r = a.rectangle
            if (r == null || a is PDAnnotationPopup) { keep += a; continue }
            val rect = displayRect(page, r)
            if (a is PDAnnotationWidget) {
                val (cont, dy) = plan.fields.entries.firstOrNull { (w, _) -> abs(w.rect.left - rect.left) < 0.6f && abs(w.rect.top - rect.top) < 0.6f && abs(w.rect.right - rect.right) < 0.6f && abs(w.rect.bottom - rect.bottom) < 0.6f }?.value ?: (-1 to 0f)
                if (dy != 0f) moveDown(page, a, dy)
                if (cont in made.indices) moved.getOrPut(cont) { ArrayList() } += a else keep += a
                continue
            }
            // In a row, column or table that was taken out: gone with its words, or it lay over those that came in its place (F1056).
            if ((a is PDAnnotationLink || a.subtype in ON_WORDS) && plan.removed.any { it.contains(rect.centreX, rect.centreY) }) {
                if (a is PDAnnotationLink) dropped++ else notes++
                gone += a
                continue
            }
            val changed = if (a is PDAnnotationLink || a.subtype in ON_WORDS) went.changedUnder(rect) else null
            if (changed != null) {
                if (a !is PDAnnotationLink) { notes++; gone += a; continue }
                val uri = (a.action as? PDActionURI)?.uri
                val hit = plan.units.filter { (it.owner as? TextBlock)?.id == changed && it.laid != null }.firstNotNullOfOrNull { u ->
                    val pieces = u.laid!!.pieces.filter { uri != null && it.link == uri }
                    if (pieces.isEmpty()) null else u to DocRect(pieces.minOf { it.x }, u.laid.top + u.dy, pieces.maxOf { it.right }, u.laid.bottom + u.dy)
                }
                if (hit == null) { dropped++; gone += a; continue }
                val (u, box) = hit
                a.cosObject.removeItem(COSName.getPDFName("QuadPoints"))
                if (u.cont >= 0 && u.cont < made.size) {
                    a.rectangle = pageRect(made[u.cont], box)
                    moved.getOrPut(u.cont) { ArrayList() } += a
                } else { a.rectangle = pageRect(page, box); keep += a }
                kept++
                continue
            }
            // One as high as the page (a watermark, a border) belongs to the page, not to a line.
            val (cont, dy) = if (rect.height > plan.page.height / 2f) -1 to 0f else went.of(rect)
            if (dy != 0f) moveDown(page, a, dy)
            if (cont in made.indices) moved.getOrPut(cont) { ArrayList() } += a else keep += a
            if (a is PDAnnotationLink) kept++
        }
        // A note's pop-up is on the page its note is on.
        for ((k, list) in moved) {
            val notesThere = list.map { it.cosObject }
            val popups = keep.filter { it is PDAnnotationPopup && it.cosObject.getDictionaryObject(COSName.PARENT).let { p -> notesThere.any { n -> n === p } } }
            keep -= popups.toSet()
            moved.getValue(k) += popups
        }
        if (gone.isNotEmpty()) {
            // A note or link taken off goes with its pop-up and replies, and is emptied: nothing of it stays in the file
            // behind another reference to it (a pop-up's /Parent, a reply's /IRT, the structure tree's /OBJR).
            val dead = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Any, Boolean>())
            gone.forEach { dead += it.cosObject }
            val irt = COSName.getPDFName("IRT")
            fun orphan(a: PDAnnotation): Boolean {
                val d = a.cosObject
                if (a is PDAnnotationWidget) return false
                val to = d.getDictionaryObject(irt) ?: d.getDictionaryObject(COSName.PARENT).takeIf { d.getNameAsString(COSName.SUBTYPE) == "Popup" }
                return to != null && to in dead
            }
            val lists = listOf<MutableList<PDAnnotation>>(keep) + moved.values
            var more = true
            while (more) {
                more = false
                for (list in lists) {
                    val it = list.iterator()
                    while (it.hasNext()) { val a = it.next(); if (orphan(a)) { dead += a.cosObject; it.remove(); notes++; more = true } }
                }
            }
            for (d in dead) (d as com.tom_roush.pdfbox.cos.COSDictionary).let { dict -> dict.keySet().toList().forEach(dict::removeItem) }
        }
        page.annotations = keep
        for ((k, list) in moved) {
            val target = made[k]
            list.forEach { it.page = target }
            target.annotations = target.annotations + list
        }
        return intArrayOf(kept, dropped, notes)
    }

    /** Moves [a] [dy] display points down on [page]: its box, and the points it is drawn through. */
    private fun moveDown(page: PDPage, a: PDAnnotation, dy: Float) {
        val (vx, vy) = when (((page.rotation % 360) + 360) % 360) { 90 -> dy to 0f; 180 -> 0f to dy; 270 -> -dy to 0f; else -> 0f to -dy }
        a.rectangle?.let { r -> a.rectangle = PDRectangle(r.lowerLeftX + vx, r.lowerLeftY + vy, r.width, r.height) }
        fun moved(points: COSArray): COSArray = COSArray().also { out ->
            for (k in 0 until points.size()) out.add(
                when (val v = points.getObject(k)) {
                    is COSArray -> moved(v)
                    is com.tom_roush.pdfbox.cos.COSNumber -> COSFloat(v.floatValue() + if (k % 2 == 0) vx else vy)
                    else -> points.get(k)
                }
            )
        }
        for (key in listOf("QuadPoints", "InkList", "L", "Vertices", "CL").map(COSName::getPDFName)) {
            (a.cosObject.getDictionaryObject(key) as? COSArray)?.let { a.cosObject.setItem(key, moved(it)) }
        }
    }
}
