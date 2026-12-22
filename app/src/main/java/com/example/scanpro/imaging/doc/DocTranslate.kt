package com.example.scanpro.imaging.doc

/** A document's words put into another language, block by block: tables, lists, headings and running heads keep their places. */
internal object DocTranslate {
    /** The first pages' words, to find the document's language from. */
    fun sample(model: DocModel, max: Int = 12_000): String = buildString {
        for (page in model.pages) for (block in page.editBlocks) {
            if (length >= max) return@buildString
            append(block.text).append('\n')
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
                    is DocTable -> block.cellBlocks.fold(block) { table, cell ->
                        val next = words(cell, translate)
                        if (next === cell) table else table.withCellBlock(next)
                    }
                }
            })
        })

    private suspend fun words(block: TextBlock, translate: suspend (String) -> String): TextBlock {
        var changed = false
        val paragraphs = block.paragraphs.map { paragraph ->
            val text = paragraph.text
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
