package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.edit.EditMode
import com.example.scanpro.feature.viewer.PdfRight

/** Protect replaces the protection a PDF has, so a limited one needs its permissions password first, as in Unlock. */
internal const val PROTECT_ID = "protect"

/** PDF to Word, Excel, PowerPoint or text: one tool, opened on Excel by the second id. Its result never has a password. */
internal val PDF_TO_TEXT_IDS = setOf("pdf2text", "pdf2excel")

/**
 * What [tool] does with the PDF it opens, for a PDF that forbids some of it (protect-2). Taking its text or pictures out
 * into another file, pictures of its pages included, is copying (R413). Null when it takes nothing out and changes nothing
 * (File info) or works on something else.
 */
internal fun changeRightOf(tool: String): PdfRight? = when (tool) {
    "pdf_info" -> null
    "pdf2img", "extract_images", TRANSLATE_ID, in PDF_TO_TEXT_IDS -> PdfRight.COPY
    "fill", "fill_scan", "sign" -> PdfRight.FILL_IN
    "annotate" -> PdfRight.MARK_UP
    "organize", DELETE_PAGES_ID, "extract", "rotate", "split", "blank_pages", ADD_SCAN_ID, "bookmarks" -> PdfRight.PAGES
    else -> PdfRight.CHANGE.takeIf { tool in OPENS_PAGES || tool == PROTECT_ID }
}

/** The same for a mode of the Edit PDF screen, which can be changed while it is open. */
internal val EditMode.right: PdfRight
    get() = when (this) {
        EditMode.SIGN -> PdfRight.FILL_IN
        EditMode.MARK_UP -> PdfRight.MARK_UP
        EditMode.EDIT_TEXT, EditMode.ADD_TEXT, EditMode.IMAGE -> PdfRight.CHANGE
    }
