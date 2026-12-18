package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.PdfTextEditor

/**
 * PDF to text on the document model: reading order across columns, a blank line between paragraphs, list items with
 * their bullet or number, tables as tab-separated rows, words split with a hyphen at a line's end made whole (by the
 * model), running headers and footers left out. Pages are separated by a blank line.
 */
internal object DocTextWriter {
    fun text(model: DocModel): String = model.pages.filter { it.hasText }.joinToString("\n\n") { page(it) }.trimEnd() + "\n"

    fun page(page: DocPage): String {
        val parts = ArrayList<String>()
        for (block in page.blocks) when (block) {
            is TextBlock -> if (block.kind != BlockKind.HEADER_FOOTER) block.paragraphs.forEach { p ->
                val text = p.text.trim()
                if (text.isEmpty()) return@forEach
                val indent = "  ".repeat(p.listLevel)
                parts += when (p.list) {
                    PdfTextEditor.ListStyle.NONE -> text
                    PdfTextEditor.ListStyle.BULLET, PdfTextEditor.ListStyle.CHECK -> "$indent• $text"
                    PdfTextEditor.ListStyle.NUMBER -> "$indent${p.listMarker} $text"
                }
            }
            is DocTable -> parts += block.grid().joinToString("\n") { row -> row.joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') } }
        }
        // List items sit on consecutive lines; everything else has a blank line between.
        val out = StringBuilder()
        parts.forEachIndexed { i, part ->
            if (i > 0) {
                val bothItems = isItem(parts[i - 1]) && isItem(part)
                out.append(if (bothItems) "\n" else "\n\n")
            }
            out.append(part)
        }
        return out.toString()
    }

    private fun isItem(s: String) = s.trimStart().startsWith("• ") || DocExtractor.listMarker(s.trimStart())?.first == PdfTextEditor.ListStyle.NUMBER
}
