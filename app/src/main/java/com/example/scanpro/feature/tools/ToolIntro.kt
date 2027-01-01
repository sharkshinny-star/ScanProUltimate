package com.example.scanpro.feature.tools

import androidx.annotation.StringRes
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.HintInput

/** What a tool's "How it works" says: what it does, what it starts from, and how that is picked. */
internal class ToolIntro(@StringRes val description: Int, val input: HintInput) {
    @get:StringRes
    val pickStep: Int
        get() = when (input) {
            HintInput.Pdf -> R.string.hint_tool_step_pick_pdf
            HintInput.Pdfs -> R.string.hint_tool_step_pick_pdfs
            HintInput.Image -> R.string.hint_tool_step_pick_image
            HintInput.Images -> R.string.hint_tool_step_pick_images
            HintInput.Office -> R.string.hint_tool_step_pick_office
            HintInput.AnyFile -> R.string.hint_tool_step_pick_any
        }
}

/** What each tile on the Tools screen does, by tool id; null for anything without a description. */
internal fun toolIntro(toolId: String): ToolIntro? = when (toolId) {
    "merge" -> ToolIntro(R.string.hint_tool_merge, HintInput.Pdfs)
    "split" -> ToolIntro(R.string.hint_tool_split, HintInput.Pdf)
    // Rotate and Extract are modes of Organise (search-only, no tile), and Delete pages opens it: its joined
    // introduction covers them.
    "organize", "rotate", "extract", DELETE_PAGES_ID -> ToolIntro(R.string.hint_tool_organize, HintInput.Pdf)
    "compress" -> ToolIntro(R.string.hint_tool_compress, HintInput.Pdf)
    "repair" -> ToolIntro(R.string.hint_tool_repair, HintInput.Pdf)
    "page_numbers" -> ToolIntro(R.string.hint_tool_page_numbers, HintInput.Pdf)
    "sign" -> ToolIntro(R.string.hint_tool_sign, HintInput.Pdf)
    "img2pdf" -> ToolIntro(R.string.hint_tool_img2pdf, HintInput.Images)
    "office" -> ToolIntro(R.string.hint_tool_office, HintInput.Office)
    CONVERT_TO_PDF_ID -> ToolIntro(R.string.hint_tool_convert_pdf, HintInput.AnyFile)
    "ocr" -> ToolIntro(R.string.hint_tool_ocr, HintInput.Pdf)
    "fill" -> ToolIntro(R.string.hint_tool_fill, HintInput.Pdf)
    "pdf2img" -> ToolIntro(R.string.hint_tool_pdf2img, HintInput.Pdf)
    "pdf2text" -> ToolIntro(R.string.hint_tool_pdf2text, HintInput.Pdf)
    "pdf2excel" -> ToolIntro(R.string.hint_tool_pdf2excel, HintInput.Pdf)
    "pdf2ppt" -> ToolIntro(R.string.hint_tool_pdf2ppt, HintInput.Pdf)
    "protect" -> ToolIntro(R.string.hint_tool_protect, HintInput.Pdf)
    "unlock" -> ToolIntro(R.string.hint_tool_unlock, HintInput.Pdf)
    "crop_img" -> ToolIntro(R.string.hint_tool_crop_img, HintInput.Image)
    "compress_img" -> ToolIntro(R.string.hint_tool_compress_img, HintInput.Image)
    "convert_img" -> ToolIntro(R.string.hint_tool_convert_img, HintInput.Images)
    "resize_img" -> ToolIntro(R.string.hint_tool_resize_img, HintInput.Image)
    "enhance_img" -> ToolIntro(R.string.hint_tool_enhance_img, HintInput.Image)
    PASSPORT_ID -> ToolIntro(R.string.hint_tool_passport, HintInput.Image)
    "img2text" -> ToolIntro(R.string.hint_tool_img2text, HintInput.Image)
    "blank_pages" -> ToolIntro(R.string.hint_tool_blank_pages, HintInput.Pdf)
    "greyscale" -> ToolIntro(R.string.hint_tool_greyscale, HintInput.Pdf)
    "edit_pdf" -> ToolIntro(R.string.hint_tool_edit_pdf, HintInput.Pdf)
    "invert_pdf" -> ToolIntro(R.string.hint_tool_invert_pdf, HintInput.Pdf)
    "flatten" -> ToolIntro(R.string.hint_tool_flatten, HintInput.Pdf)
    "crop_pdf" -> ToolIntro(R.string.hint_tool_crop_pdf, HintInput.Pdf)
    "redact" -> ToolIntro(R.string.hint_tool_redact, HintInput.Pdf)
    "redact_box" -> ToolIntro(R.string.hint_tool_redact_box, HintInput.Pdf)
    "annotate" -> ToolIntro(R.string.hint_tool_annotate, HintInput.Pdf)
    "fill_scan" -> ToolIntro(R.string.hint_tool_fill_scan, HintInput.Pdf)
    "straighten" -> ToolIntro(R.string.hint_tool_straighten, HintInput.Pdf)
    "stamp_watermark" -> ToolIntro(R.string.hint_tool_stamp_watermark, HintInput.Pdf)
    ADD_SCAN_ID -> ToolIntro(R.string.hint_tool_add_scan, HintInput.Pdf)
    "sanitise" -> ToolIntro(R.string.hint_tool_sanitise, HintInput.Pdf)
    "nup" -> ToolIntro(R.string.hint_tool_nup, HintInput.Pdf)
    "compare" -> ToolIntro(R.string.hint_tool_compare, HintInput.Pdfs)
    "bookmarks" -> ToolIntro(R.string.hint_tool_bookmarks, HintInput.Pdf)
    "pdfa" -> ToolIntro(R.string.hint_tool_pdfa, HintInput.Pdf)
    "batch" -> ToolIntro(R.string.hint_tool_batch, HintInput.Pdfs)
    "header_footer" -> ToolIntro(R.string.hint_tool_header_footer, HintInput.Pdf)
    "extract_images" -> ToolIntro(R.string.hint_tool_extract_images, HintInput.Pdf)
    "pdf_info" -> ToolIntro(R.string.hint_tool_pdf_info, HintInput.AnyFile)
    TRANSLATE_ID -> ToolIntro(R.string.hint_tool_translate, HintInput.Pdf)
    else -> null
}
