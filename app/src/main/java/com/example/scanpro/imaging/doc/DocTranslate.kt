package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.PdfOwnLetters
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlin.math.roundToInt

/** A document's words put into another language, block by block: tables, lists, headings and running heads keep their places. */
internal object DocTranslate {
    /** The first pages' words, to find the document's language from. */
    fun sample(model: DocModel, max: Int = 12_000): String = buildString {
        for (page in model.pages) for (block in page.blocks) {
            if (length >= max) return@buildString
            when (block) {
                is TextBlock -> append(PdfOwnLetters.named(block.text)).append('\n')
                is DocTable -> block.cells.forEach { append(PdfOwnLetters.named(it.text)).append('\n') }
            }
        }
    }

    /**
     * [model] with every paragraph given to [translate]; [onPage] hears each page (from 0) before it starts. A paragraph
     * that comes back the same is left untouched, so what is not translated is not drawn again either.
     */
    suspend fun translate(model: DocModel, onPage: (Int) -> Unit, translate: suspend (String) -> String): DocModel =
        DocModel(model.pages.mapIndexed { index, page ->
            onPage(index)
            page.copy(blocks = page.blocks.map { block ->
                when (block) {
                    is TextBlock -> words(block, translate)
                    // Cells with no block of their own (columns not sure enough to edit) still go into Word and plain text.
                    is DocTable -> block.cellBlocks.fold(
                        block.copy(cells = block.cells.map { if (it.blockId >= 0 || it.text.isBlank()) it else it.copy(text = translate(PdfOwnLetters.named(it.text))) })
                    ) { table, cell ->
                        val next = words(cell, translate)
                        if (next === cell) table else table.withCellBlock(next)
                    }
                }
            })
        })

    /**
     * [model] with letters made smaller where the new words need more room than the old ones had (F1027): a form's cell until it fits
     * its place, running text a little on the whole page when that saves it from spilling on to a new one.
     */
    fun fitted(doc: PDDocument, model: DocModel, options: DocSaver.Options): DocModel {
        val rich = DocSaver.richFonts(doc, options)
        val margin = DocSaver.bottomMargin(model)
        return DocModel(model.pages.map { page ->
            if (page.textBlocks.none { it.dirty && it.kind == BlockKind.BODY }) return@map page
            val measure = DocSaver.shaperFor(rich, page)
            val flowing = page.textBlocks.filter { it.dirty && it.kind == BlockKind.BODY && !it.inPlace }
            val floor = DocSaver.flowLimits(page, margin).first
            fun staysOnPage(k: Float) = flowing.groupBy { it.band }.all { (band, blocks) ->
                val foot = page.blocks.filter { it.region.bottom <= floor && (it is TextBlock && it.band == band || it is DocTable && it.band == band) }.maxOfOrNull { it.region.bottom } ?: return@all true
                foot + blocks.sumOf { DocLayout.block(scaled(it, k), measure).delta.toDouble() } <= floor
            }
            val k = if (flowing.isEmpty()) 1f else RUNNING_SIZES.firstOrNull(::staysOnPage) ?: 1f
            // One size for cells that were one size, or every label came out different; only what still does not fit goes smaller.
            val cells = page.textBlocks.filter { it.dirty && it.inPlace }
            val needed = cells.associate { b -> b.id to (CELL_SIZES.firstOrNull { fits(scaled(b, it), measure) } ?: CELL_SIZES.last()) }
            fun sizeOf(b: TextBlock) = (b.paragraphs.firstOrNull()?.let(DocLayout::firstSize) ?: 0f).roundToInt()
            val common = cells.groupBy(::sizeOf).mapValues { (_, same) -> same.minOf { needed.getValue(it.id) }.coerceAtLeast(SMALLEST_COMMON) }
            page.copy(blocks = page.blocks.map { b ->
                when {
                    b !is TextBlock || !b.dirty || b.kind != BlockKind.BODY -> b
                    b.inPlace -> scaled(b, minOf(needed.getValue(b.id), common.getValue(sizeOf(b))))
                    else -> scaled(b, k)
                }
            })
        })
    }

    private const val SMALLEST_COMMON = 0.8f
    private val RUNNING_SIZES = listOf(1f, 0.95f, 0.9f, 0.85f, 0.8f)
    private val CELL_SIZES = listOf(1f, 0.95f, 0.9f, 0.85f, 0.8f, 0.75f, 0.7f, 0.65f, 0.6f)

    private fun fits(block: TextBlock, measure: DocLayout.TextShaper): Boolean {
        val room = block.band ?: return true
        // No word may be cut in two to get it in.
        val whole = block.paragraphs.all { p -> p.runs.all { r -> r.text.split(' ').all { it.isEmpty() || measure.width(it, r.style) <= room.width + 0.5f } } }
        return whole && DocLayout.block(block, measure).paragraphs.all { p -> p.lines.all { it.bottom <= room.bottom + 0.5f } }
    }

    private fun scaled(block: TextBlock, k: Float): TextBlock = if (k == 1f) block else block.copy(
        paragraphs = block.paragraphs.map { p ->
            p.copy(runs = p.runs.map { it.copy(style = it.style.copy(size = it.style.size * k)) }, markerStyle = p.markerStyle?.let { it.copy(size = it.size * k) })
        }
    )

    private suspend fun words(block: TextBlock, translate: suspend (String) -> String): TextBlock {
        // Words that do not read across the page cannot be laid out again: they stay as they are (F976).
        if (block.kind == BlockKind.TURNED) return block
        var changed = false
        val paragraphs = block.paragraphs.map { paragraph ->
            // Shapes the PDF has no letter for are none in another language either (F982).
            val text = PdfOwnLetters.named(paragraph.text)
            val next = if (text.isBlank()) text else translate(text)
            if (next == text) paragraph
            else {
                changed = true
                // One look for the whole paragraph: which translated word was the bold one is not known.
                val look = paragraph.runs.groupBy { it.style }.maxByOrNull { (_, runs) -> runs.sumOf { it.text.length } }?.key ?: RunStyle.PLAIN
                paragraph.copy(runs = listOf(DocRun(next, look)))
            }
        }
        return if (changed) block.edited(paragraphs) else block
    }
}
