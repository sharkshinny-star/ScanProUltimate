package com.example.scanpro.feature.tools.edit.doc

import com.example.scanpro.imaging.doc.BlockKind
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocPage
import com.example.scanpro.imaging.doc.TextBlock
import com.example.scanpro.imaging.doc.textBlock

/** A place in the document's text: before character [offset] of block [block] on page [page]. */
internal data class DocPos(val page: Int, val block: Int, val offset: Int)

/** Text selected over any number of blocks and pages (F1031): from [anchor], which stays, to [head], which follows the finger. */
internal data class DocSelection(val anchor: DocPos, val head: DocPos)

/** What of one block is selected: characters [from] until [to] of its text. */
internal class DocPart(val page: Int, val block: TextBlock, val from: Int, val to: Int) {
    val whole: Boolean get() = from == 0 && to == block.text.length
    val text: String get() = block.text.substring(from, to)
}

/** One place the words looked for are at (F1032). */
internal data class DocMatch(val page: Int, val block: Int, val from: Int, val to: Int)

/** The document's text as one text to read, select and search in: its blocks in reading order, page after page. Pure Kotlin. */
internal object DocRange {
    /** The text blocks of [page] in reading order; OCR text only on a scan (R6), and none that were deleted or joined into another (F919). */
    fun order(page: DocPage): List<TextBlock> {
        // A table row by row: words in the middle or at the foot of their cell are not after those of a taller one beside it (F1059).
        val rows = page.tables.flatMap { t -> t.cells.map { it.blockId to t.rowEdges[it.row] } }.toMap()
        return page.editBlocks.filter { editableKind(page, it) && it.paragraphs.isNotEmpty() }.sortedWith(compareBy({ it.order }, { rows[it.id] ?: it.region.top }, { it.region.left }))
    }

    /** The blocks a selection runs through: not the running heads and feet, as in a word processor. */
    private fun flow(page: DocPage): List<TextBlock> = order(page).filter { it.kind != BlockKind.HEADER_FOOTER }

    /** All of the text; null for a document without any. */
    fun all(model: DocModel): DocSelection? {
        val first = model.pages.firstNotNullOfOrNull { p -> flow(p).firstOrNull()?.let { DocPos(p.index, it.id, 0) } } ?: return null
        val last = model.pages.asReversed().firstNotNullOfOrNull { p -> flow(p).lastOrNull()?.let { DocPos(p.index, it.id, it.text.length) } } ?: return null
        return DocSelection(first, last)
    }

    /** What [selection] holds of each block, in reading order; a selection inside one block may be in a running head too. */
    fun parts(model: DocModel, selection: DocSelection): List<DocPart> {
        val (a, b) = selection
        if (a.page == b.page && a.block == b.block) {
            val block = model.textBlock(a.page, a.block) ?: return emptyList()
            val n = block.text.length
            val from = minOf(a.offset, b.offset).coerceIn(0, n); val to = maxOf(a.offset, b.offset).coerceIn(0, n)
            return if (from == to) emptyList() else listOf(DocPart(a.page, block, from, to))
        }
        val pages = minOf(a.page, b.page)..maxOf(a.page, b.page)
        val all = model.pages.filter { it.index in pages }.sortedBy { it.index }.flatMap { p -> flow(p).map { p.index to it } }
        val i = all.indexOfFirst { (p, k) -> p == a.page && k.id == a.block }
        val j = all.indexOfFirst { (p, k) -> p == b.page && k.id == b.block }
        if (i < 0 || j < 0) return emptyList()
        val (start, end) = if (i < j) a to b else b to a
        return (minOf(i, j)..maxOf(i, j)).mapNotNull { k ->
            val (page, block) = all[k]
            val n = block.text.length
            val from = if (k == minOf(i, j)) start.offset.coerceIn(0, n) else 0
            val to = if (k == maxOf(i, j)) end.offset.coerceIn(0, n) else n
            if (to > from) DocPart(page, block, from, to) else null
        }
    }

    /** The words of [parts] to be copied: a new line between blocks, a tab between the cells of one table row. */
    fun text(parts: List<DocPart>): String = buildString {
        parts.forEachIndexed { i, p ->
            if (i > 0) {
                val a = parts[i - 1].block; val b = p.block
                val sameRow = a.kind == BlockKind.CELL && b.kind == BlockKind.CELL && parts[i - 1].page == p.page &&
                    (a.band ?: a.region).let { r -> (b.band ?: b.region).let { s -> r.top < s.bottom - 1f && s.top < r.bottom - 1f } } && b.region.left >= a.region.right - 1f
                append(if (sameRow) '\t' else '\n')
            }
            append(p.text)
        }
    }

    /** Every place [query] is at, in reading order, running heads and feet included; words broken over two paragraphs are not found. */
    fun find(model: DocModel, query: String, matchCase: Boolean): List<DocMatch> {
        val wanted = query.replace('\u00A0', ' ')
        if (wanted.isBlank()) return emptyList()
        val out = ArrayList<DocMatch>()
        for (page in model.pages) for (block in order(page)) {
            // A space that does not break is a space to the one who looks for it.
            val text = block.text.replace('\u00A0', ' ')
            var at = text.indexOf(wanted, 0, ignoreCase = !matchCase)
            while (at >= 0) {
                out += DocMatch(page.index, block.id, at, at + wanted.length)
                at = text.indexOf(wanted, at + wanted.length, ignoreCase = !matchCase)
            }
        }
        return out
    }

    /** The first of [matches] at or after [from] in reading order (the very first when there is none, or no [from]); -1 for no matches. */
    fun nextFrom(model: DocModel, matches: List<DocMatch>, from: DocPos?): Int {
        if (matches.isEmpty()) return -1
        if (from == null) return 0
        val place = model.pages.firstOrNull { it.index == from.page }?.let { p -> order(p).indexOfFirst { it.id == from.block } } ?: -1
        val ranks = HashMap<Int, Int>()
        model.pages.firstOrNull { it.index == from.page }?.let { p -> order(p).forEachIndexed { i, b -> ranks[b.id] = i } }
        val i = matches.indexOfFirst { m ->
            m.page > from.page || m.page == from.page && (ranks[m.block] ?: -1).let { it > place || it == place && m.from >= from.offset }
        }
        return if (i < 0) 0 else i
    }
}

/** [this] with every block of [changed] (by page) in place of its own, each page gone through once; a block whose text is null is taken out. */
internal fun DocModel.withBlocks(changed: Map<Int, Map<Int, TextBlock?>>): DocModel = copy(pages = pages.map { p ->
    val now = changed[p.index] ?: return@map p
    p.copy(blocks = p.blocks.mapNotNull { b ->
        when {
            b is com.example.scanpro.imaging.doc.DocTable -> {
                if (b.cellBlocks.none { it.id in now }) b else b.copy(
                    cellBlocks = b.cellBlocks.map { now[it.id] ?: it },
                    cells = b.cells.map { c -> now[c.blockId]?.let { c.copy(text = it.text) } ?: c }
                )
            }
            b.id in now -> now[b.id]
            else -> b
        }
    })
})
