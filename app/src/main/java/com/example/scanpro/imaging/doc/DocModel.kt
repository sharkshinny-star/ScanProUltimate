package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.PdfTextEditor
import kotlin.math.abs

/**
 * Document mode's model of a PDF (plan `editpdf_document_mode_plan.md` §2): pages of text blocks in reading order, each
 * block of paragraphs of styled runs, plus tables and the things on the page that are not text ([FixedItem]). Pure
 * Kotlin, so the extraction and the writers built on it (PDF to Word, Excel, text) are tested on the JVM.
 *
 * Coordinates are display points from the shown page's top-left corner, as [PdfTextEditor.Span] uses.
 */
internal data class DocModel(
    val pages: List<DocPage>,
    /** The size most of its letters are set in, as it was read (NaN: not said). */
    val bodySize: Float = Float.NaN
) {
    /** How it was read, for reading the same PDF again so that every block has the number it has here. */
    val reading: DocReading get() = DocReading(bodySize, pages.associate { p -> p.index to p.textBlocks.filter { it.kind == BlockKind.HEADER_FOOTER }.flatMap { it.sourceSpans }.toSet() })

    val paragraphCount: Int get() = pages.sumOf { p -> p.textBlocks.sumOf { it.paragraphs.size } }
    val tableCount: Int get() = pages.sumOf { it.tables.size }
    val imageCount: Int get() = pages.sumOf { p -> p.fixed.count { it is FixedItem.Image } }
}

/**
 * What the numbers of a page's blocks follow from besides the page itself: the PDF's usual letter size, and which words of each
 * page ([running], by its number) are its running head and foot. Both are found by looking at all pages, and a working copy
 * of which only the changed pages were read has others than the same file read from end to end (F1054).
 */
internal class DocReading(val bodySize: Float, val running: Map<Int, Set<Int>>)

internal data class DocRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centreX: Float get() = (left + right) / 2f
    val centreY: Float get() = (top + bottom) / 2f
    fun contains(x: Float, y: Float, slack: Float = 0f) = x >= left - slack && x <= right + slack && y >= top - slack && y <= bottom + slack
    fun intersects(o: DocRect) = o.left < right && o.right > left && o.top < bottom && o.bottom > top
    fun union(o: DocRect) = DocRect(minOf(left, o.left), minOf(top, o.top), maxOf(right, o.right), maxOf(bottom, o.bottom))

    companion object {
        fun around(rects: Iterable<DocRect>): DocRect = rects.reduce { a, b -> a.union(b) }
    }
}

internal enum class PageKind { VECTOR, SCANNED, MIXED, EMPTY }

internal data class DocPage(
    val index: Int,
    val width: Float,
    val height: Float,
    val rotation: Int,
    val kind: PageKind,
    /** Text blocks and tables, in reading order ([DocBlock.order]). */
    val blocks: List<DocBlock>,
    val fixed: List<FixedItem>,
    val columns: List<ColumnBand>,
    /** The page's pictures as the editor takes hold of them ([DocImages]); a changed one differs from the extracted page's. */
    val images: List<DocImage> = emptyList(),
    /** The editor's: empty pages the person put in after this one, which the save makes. */
    val blanksAfter: Int = 0
) {
    val textBlocks: List<TextBlock> get() = blocks.filterIsInstance<TextBlock>()
    val tables: List<DocTable> get() = blocks.filterIsInstance<DocTable>()
    /** What the editor can put a cursor in: the text blocks and the cells of tables ([BlockKind.CELL] blocks, R7). */
    val editBlocks: List<TextBlock> by lazy(LazyThreadSafetyMode.PUBLICATION) { blocks.flatMap { b -> if (b is DocTable) b.cellBlocks else listOfNotNull(b as? TextBlock) } }
    private val editBlockOf by lazy(LazyThreadSafetyMode.PUBLICATION) { HashMap<Int, TextBlock>().apply { for (b in editBlocks) putIfAbsent(b.id, b) } }
    /** The block of [editBlocks] with this [id]: the save asks for it several times for every cell of a table (F1040). */
    fun editBlock(id: Int): TextBlock? = editBlockOf[id]
    val hasText: Boolean get() = blocks.isNotEmpty()

    companion object {
        fun empty(index: Int, width: Float, height: Float) = DocPage(index, width, height, 0, PageKind.EMPTY, emptyList(), emptyList(), emptyList())
    }
}

/** A text block or a table. */
internal sealed interface DocBlock {
    val id: Int
    val region: DocRect
    val column: Int
    val order: Int
}

/**
 * What a text block is. [TURNED]: a line that does not read across the page as it is shown (up its side, or at an angle, as a
 * stamp over it). The editor cannot lay it out, so it stays as it is drawn and only moves with the text round it (F976).
 */
internal enum class BlockKind { BODY, CELL, HEADER_FOOTER, OCR, SHAPED, TURNED }

internal data class TextBlock(
    override val id: Int,
    override val region: DocRect,
    override val column: Int,
    override val order: Int,
    val paragraphs: List<DocParagraph>,
    val kind: BlockKind = BlockKind.BODY,
    /** Top or bottom of the page, for a [BlockKind.HEADER_FOOTER] block. */
    val atTop: Boolean = false,
    /**
     * The editor's: changed since extraction (re-laid on save; [RunStyle.fontRef] names the PDF font a run is drawn in,
     * empty for [RunStyle.family]), and how far it moved down (R2).
     */
    val dirty: Boolean = false,
    val shiftY: Float = 0f,
    /** The page's spans ([PdfTextEditor.Span.index]) this block's words are in: what saving a change cuts out (R2). */
    val sourceSpans: List<Int> = emptyList(),
    /** The column band it flows in (its reading-order leaf), or null for one of its own. */
    val band: DocRect? = null,
    /** Its first and last baselines as extracted (NaN for a new block): where a re-laid block starts, and how far it grew. */
    val baseline: Float = Float.NaN,
    val lastBaseline: Float = Float.NaN,
    /**
     * How far right a line of it may grow while typing where that is past [band]: in a column none of whose lines wraps, the
     * band is only as wide as its longest line, not as wide as the page allows (F955). NaN: the band's right edge.
     */
    val roomRight: Float = Float.NaN,
    /** A cell of a form ([DocForms]): it is laid in [band] alone and nothing round it moves. */
    val inPlace: Boolean = false,
    /**
     * How far past [band] there is nothing on either side of it: a line that got a hair longer than before stays one line there
     * (F973). A heading as wide as its column became two lines when a letter of it was put right.
     */
    val spareLeft: Float = 0f,
    val spareRight: Float = 0f,
    /** Which way a [BlockKind.TURNED] line reads on the page as it is shown ([PdfTextEditor.Span.turn]). */
    val turn: Int = 0
) : DocBlock {
    val text: String get() = paragraphs.joinToString("\n") { it.text }
}

internal enum class DocAlign { LEFT, CENTRE, RIGHT, JUSTIFY }

internal data class DocParagraph(
    val runs: List<DocRun>,
    val region: DocRect,
    val align: DocAlign = DocAlign.LEFT,
    /** Points from the column's left edge, from its right edge, and the first line's extra indent (negative: hanging). */
    val indentLeft: Float = 0f,
    val indentRight: Float = 0f,
    val firstIndent: Float = 0f,
    val spaceBefore: Float = 0f,
    val spaceAfter: Float = 0f,
    /** Baseline step as a multiple of the size (1.2 is single spacing for most fonts). */
    val lineSpacing: Float = 1.2f,
    val list: PdfTextEditor.ListStyle = PdfTextEditor.ListStyle.NONE,
    /** The marker as printed ("•", "3.", "(b)"), taken off the runs; empty for none. */
    val listMarker: String = "",
    val listLevel: Int = 0,
    /** 1 to 3 for a heading (by size and weight against the body text), 0 for body text. */
    val headingLevel: Int = 0,
    val lineCount: Int = 1,
    /** First baseline as extracted, and how far below the last baseline of the paragraph before it (NaN: new, or first). */
    val baseline: Float = Float.NaN,
    val gapBefore: Float = Float.NaN,
    val lastBaseline: Float = Float.NaN,
    /** Its lines as they are on the page (empty for a new paragraph): true for [text] only while the words are unchanged. */
    val places: List<LinePlace> = emptyList(),
    /** What [listMarker] is drawn in when that is not the words' own style (a bullet from a symbol font, or a larger one). */
    val markerStyle: RunStyle? = null,
    /** Where the words after each tab start on the page (a date at the right end of a job's line). */
    val tabs: List<Float> = emptyList(),
    /** How large the largest letters of its first line are on the page (NaN: not on it): [baseline] leaves room for those. */
    val firstSize: Float = Float.NaN,
    /** The editor's: a new, empty table the save draws above this (empty) paragraph, in room it makes for it. */
    val grid: NewGrid? = null,
    /** The paragraph goes on at the top of the next page ([DocFlow]): its last line here is as full as the others. */
    val goesOn: Boolean = false
) {
    val text: String get() = runs.joinToString("") { it.text }

    /** True when the user left it as [extracted], the paragraph of the page on the same baseline: it can stay as drawn there. */
    fun unchangedFrom(extracted: DocParagraph): Boolean =
        samePlace(extracted) && runs == extracted.runs && align == extracted.align && list == extracted.list && listMarker == extracted.listMarker &&
            lineSpacing == extracted.lineSpacing && setIn(extracted)

    /** True when it is as far in from the column's sides as [other] is. */
    fun setIn(other: DocParagraph): Boolean = indentLeft == other.indentLeft && indentRight == other.indentRight && firstIndent == other.firstIndent

    /**
     * True when it is [extracted], the user's changes aside: the paragraph that starts on the same baseline of the page, and in
     * the same place on it (two columns read as one have paragraphs side by side, F896).
     */
    fun samePlace(extracted: DocParagraph): Boolean = baseline.isFinite() && extracted.baseline.isFinite() &&
        kotlin.math.abs(baseline - extracted.baseline) < 0.01f && kotlin.math.abs(region.left - extracted.region.left) < 1f

    /** A paragraph like this one that is not on the page yet (split off by Enter, or moved): no place of its own. */
    fun unplaced(): DocParagraph = copy(baseline = Float.NaN, lastBaseline = Float.NaN, gapBefore = Float.NaN, places = emptyList(), firstSize = Float.NaN)
}

/** A new table of [rows] by [cols] empty cells ([DocParagraph.grid]). */
internal data class NewGrid(val rows: Int, val cols: Int) {
    /** How tall a row is for words [size] large. */
    fun rowHeight(size: Float): Float = maxOf(20f, size * 1.25f + 2 * DocTables.CELL_PAD + 2f)
    fun height(size: Float): Float = rows * rowHeight(size)

    companion object {
        /** What is free between the words above and the table, and between the table and the line under it, in parts of the letters' size. */
        const val ABOVE = 0.75f
        const val UNDER = 0.5f
    }
}

/** What the person does to a whole row, column or table ([DocTable.change]). */
internal enum class TableOp { ADD_ROW, ADD_COLUMN, DELETE_ROW, DELETE_COLUMN, DELETE_TABLE }

/** [op] at row or column [at]: a new one comes right after it. */
internal data class TableChange(val op: TableOp, val at: Int)

/** One line of a paragraph as drawn on the page: its words from offset [start] of the paragraph's text, from [left] to [right] on [baseline]. */
internal data class LinePlace(val start: Int, val left: Float, val right: Float, val baseline: Float)

internal data class DocRun(val text: String, val style: RunStyle, val link: String? = null)

/** [text] as one paragraph in the style of its first run, its place and spacing kept (for an editor writing plain text back). */
internal fun DocParagraph.withText(text: String): DocParagraph =
    copy(runs = listOf(DocRun(text, runs.firstOrNull()?.style ?: RunStyle.PLAIN)))

/** [this] changed by the user: re-laid and saved by [DocSaver] (R2). */
internal fun TextBlock.edited(paragraphs: List<DocParagraph>): TextBlock = copy(paragraphs = paragraphs, dirty = true)

/** [model] with [block] in place of the block with the same id on page [page]. */
internal fun DocModel.withBlock(page: Int, block: DocBlock): DocModel =
    copy(pages = pages.map { p ->
        if (p.index != page) p
        else if (block is TextBlock && block.kind == BlockKind.CELL) p.copy(blocks = p.blocks.map { t -> if (t is DocTable) t.withCellBlock(block) else t })
        else p.copy(blocks = p.blocks.map { if (it.id == block.id) block else it })
    })

/** [this] with cell block [block] in place (its cell's text follows, for the exports). */
internal fun DocTable.withCellBlock(block: TextBlock): DocTable = withCellBlocks(listOf(block))

/** [withCellBlock] for many of its cells at once: one by one, a table of 3,000 cells was copied 3,000 times (F1040). */
internal fun DocTable.withCellBlocks(blocks: List<TextBlock>): DocTable {
    val next = blocks.associateBy { it.id }
    if (cellBlocks.none { it.id in next }) return this
    val there = cellBlocks.mapTo(HashSet()) { it.id }
    return copy(
        cellBlocks = cellBlocks.map { next[it.id] ?: it },
        cells = cells.map { c -> next[c.blockId]?.takeIf { it.id in there }?.let { c.copy(text = it.text) } ?: c }
    )
}

internal data class RunStyle(
    val fontRef: String,
    val family: PdfTextEditor.Family,
    val size: Float,
    val bold: Boolean,
    val italic: Boolean,
    /** 0xRRGGBB. */
    val colour: Int,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val highlight: Int? = null,
    val script: PdfTextEditor.Script = PdfTextEditor.Script.NONE,
    /** How far above the line's baseline a raised letter's own is, in points (below: negative), as the page has it; 0 for the usual of its [script]. */
    val rise: Float = 0f
) {
    companion object {
        val PLAIN = RunStyle("", PdfTextEditor.Family.SANS, 11f, bold = false, italic = false, colour = 0)
    }
}

/**
 * A table: [rows] × [cols] grid; each cell sits at its top-left grid position with its spans. [ruled] when its grid came
 * from drawn lines, otherwise from text aligned in columns. [colEdges] and [rowEdges] are the grid lines (cols + 1 and
 * rows + 1 values).
 */
internal data class DocTable(
    override val id: Int,
    override val region: DocRect,
    override val column: Int,
    override val order: Int,
    val rows: Int,
    val cols: Int,
    val cells: List<DocCell>,
    val ruled: Boolean,
    val colEdges: List<Float>,
    val rowEdges: List<Float>,
    /** The page's spans its cells' words are in, and its column band (as for [TextBlock]). */
    val sourceSpans: List<Int> = emptyList(),
    val band: DocRect? = null,
    /** One editable block per grid cell, empty cells too (R7): [DocCell.blockId] names it. Ids are the page's block ids. */
    val cellBlocks: List<TextBlock> = emptyList(),
    /** The editor's: a row or column to be added or taken out, which the save does to what is drawn on the page. */
    val change: TableChange? = null
) : DocBlock {
    fun cell(row: Int, col: Int): DocCell? = cells.firstOrNull { it.row == row && it.col == col }
    /** Cell text by grid position ("" for none or a position covered by a merged cell). */
    fun grid(): List<List<String>> = List(rows) { r -> List(cols) { c -> cell(r, c)?.text.orEmpty() } }
}

internal data class DocCell(
    val row: Int,
    val col: Int,
    val rowSpan: Int = 1,
    val colSpan: Int = 1,
    val text: String,
    val style: RunStyle = RunStyle.PLAIN,
    val align: DocAlign = DocAlign.LEFT,
    val link: String? = null,
    /** The id of this cell's [DocTable.cellBlocks] block, or -1. */
    val blockId: Int = -1
)

/** What is on the page besides text (plan §2): kept in place and steering layout (images, rules, fills, links). */
internal sealed interface FixedItem {
    val rect: DocRect

    /** [data] is the image file (JPEG or PNG, see [mime]) when asked for and readable. */
    data class Image(override val rect: DocRect, val data: ByteArray? = null, val mime: String? = null, val pixelWidth: Int = 0, val pixelHeight: Int = 0) : FixedItem {
        override fun equals(other: Any?) = other is Image && other.rect == rect && other.mime == mime && other.data?.size == data?.size
        override fun hashCode() = rect.hashCode()
    }
    /** A drawn line or a thin box: [horizontal] when wider than tall. */
    data class Rule(override val rect: DocRect, val colour: Int = 0) : FixedItem {
        val horizontal: Boolean get() = rect.width >= rect.height
    }
    data class Fill(override val rect: DocRect, val colour: Int) : FixedItem
    /** A small round or square mark, as large as a bullet: one drawn as a shape rather than as a letter. */
    data class Dot(override val rect: DocRect) : FixedItem
    data class Link(override val rect: DocRect, val uri: String?) : FixedItem
    data class Annot(override val rect: DocRect, val subtype: String) : FixedItem
    data class Widget(override val rect: DocRect, val name: String?) : FixedItem
}

/** Why a picture cannot be selected in the editor. */
internal enum class ImageLock {
    /** Stored inside the page's instructions, not as a picture of its own. */
    INLINE,
    /** Inside a drawing (a form XObject). */
    IN_DRAWING,
    /** Under a clip that is not its own (moved, it would be cut or hidden), cropped by its clip, or under a soft mask. */
    CLIPPED,
    /** Set at a slant. */
    TURNED,
    /** A stencil: a shape painted in a colour, not a picture. */
    MASK,
    /** As large as the page: a scan's photo or a background. Taps on it go to the text, as before. */
    WHOLE_PAGE
}

/**
 * A picture on a page. [id]: its number among the pictures the page's own content draws, in drawing order (below zero
 * for one inside a drawing). [rect] is where it is now, in display points: a move or resize changes it. [deleted]: taken
 * off the page. [replacement]: the file (JPEG or PNG) of the picture put in its place. [lock] says why it is left alone.
 */
internal data class DocImage(
    val id: Int, val rect: DocRect, val lock: ImageLock? = null, val deleted: Boolean = false, val replacement: String? = null
) {
    /** One the person put on the page, from [replacement]: the PDF has none of this number. */
    val isNew: Boolean get() = id >= NEW

    companion object {
        /** The numbers of pictures put in by the person start here, far above any page's own. */
        const val NEW = 1_000_000
    }
}

/**
 * True when the person put this picture where it is, given it as extracted ([original]): its middle is elsewhere. Such a
 * picture stays there whatever the text above it does. One only replaced (its box refitted about the same middle) or
 * left alone goes on moving with the text.
 */
internal fun DocImage.placedByHand(original: DocImage?): Boolean =
    original != null && (abs(rect.centreX - original.rect.centreX) > 0.5f || abs(rect.centreY - original.rect.centreY) > 0.5f)

internal data class ColumnBand(val left: Float, val right: Float, val top: Float, val bottom: Float)

/** [model] with [block] added to page [page] (a block the user started by tapping blank space), after the others in reading order. */
internal fun DocModel.withNewBlock(page: Int, block: DocBlock): DocModel =
    copy(pages = pages.map { p -> if (p.index != page) p else p.copy(blocks = p.blocks + block) })

/** [this] without the block [id] on page [page]. */
internal fun DocModel.withoutBlock(page: Int, id: Int): DocModel =
    copy(pages = pages.map { p -> if (p.index != page) p else p.copy(blocks = p.blocks.filter { it.id != id }) })

/** The picture [id] of page [page], or null. */
internal fun DocModel.image(page: Int, id: Int): DocImage? = pages.firstOrNull { it.index == page }?.images?.firstOrNull { it.id == id }

/** [this] with [image] in place of the picture with the same id on page [page]. */
internal fun DocModel.withImage(page: Int, image: DocImage): DocModel =
    copy(pages = pages.map { p -> if (p.index != page) p else p.copy(images = p.images.map { if (it.id == image.id) image else it }) })

/** The pictures the person moved, resized, replaced or deleted: those that differ from [original]'s. Pairs of page index and picture. */
internal fun DocModel.changedImages(original: DocModel): List<Pair<Int, DocImage>> = pages.flatMap { p ->
    val was = original.pages.firstOrNull { it.index == p.index }?.images.orEmpty().associateBy { it.id }
    p.images.filter { if (it.isNew) !it.deleted else was[it.id] != null && was[it.id] != it }.map { p.index to it }
}

/** [this] with the new picture [image] on page [page]. */
internal fun DocModel.withNewImage(page: Int, image: DocImage): DocModel =
    copy(pages = pages.map { p -> if (p.index != page) p else p.copy(images = p.images + image) })

/**
 * The pages whose build the person changed: a page put in after it, a new table, a row or column added or taken out. Such a
 * change is written into the working copy at once and the page is read again, so that what is new can be typed in.
 */
internal fun DocModel.rebuiltPages(): List<Int> = pages.filter { p ->
    p.blanksAfter > 0 || p.blocks.any { b -> if (b is DocTable) b.change != null else b is TextBlock && b.paragraphs.any { it.grid != null } }
}.map { it.index }

/** The block [id] of page [page], or null. */
internal fun DocModel.textBlock(page: Int, id: Int): TextBlock? =
    pages.firstOrNull { it.index == page }?.editBlocks?.firstOrNull { it.id == id }

/**
 * The blocks the user changed: dirty ones, but not a new block that is still empty (it writes nothing). Pairs of page
 * index and block.
 */
internal fun DocModel.changedBlocks(original: DocModel): List<Pair<Int, TextBlock>> = pages.flatMap { p ->
    p.editBlocks.filter { b ->
        b.dirty && !(b.text.isBlank() && original.textBlock(p.index, b.id) == null && b.paragraphs.none { it.grid != null })
    }.map { p.index to it }
}

/** [this] with the empty new blocks taken out, as it is saved. */
internal fun DocModel.withoutEmptyNewBlocks(original: DocModel): DocModel =
    copy(pages = pages.map { p ->
        p.copy(blocks = p.blocks.filter { b -> !(b is TextBlock && b.dirty && b.text.isBlank() && original.textBlock(p.index, b.id) == null && b.paragraphs.none { it.grid != null }) })
    })
