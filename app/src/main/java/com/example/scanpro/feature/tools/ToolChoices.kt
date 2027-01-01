package com.example.scanpro.feature.tools

import android.content.Context
import com.example.scanpro.data.prefs.ToolUiPrefs
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.ocrScriptForLanguage

/** Where the tools keep small choices between runs (the same file Compress PDF's last level lives in). */
internal const val TOOL_PREFS = ToolUiPrefs.FILE
private const val LAST_OCR_SCRIPT = "last_ocr_script"

/**
 * The text-recognition script to start with when the user has not picked one yet, from the app's language: Hindi
 * (and Marathi, Nepali) are written in Devanagari. ML Kit has no model for Tamil, Telugu, Kannada or Malayalam script,
 * so those, like English, start on Latin.
 */
internal fun defaultOcrScript(language: String): OcrScript = ocrScriptForLanguage(language)

/** The script chosen last time in Make searchable or PDF to text, or the app language's default. */
internal fun initialOcrScript(context: Context): OcrScript {
    val saved = ToolUiPrefs(context).getString(LAST_OCR_SCRIPT, null)
    return OcrScript.entries.firstOrNull { it.name == saved }
        ?: defaultOcrScript(context.resources.configuration.locales[0]?.language.orEmpty())
}

internal fun rememberOcrScriptChoice(context: Context, script: OcrScript) {
    ToolUiPrefs(context).putString(LAST_OCR_SCRIPT, script.name)
}

private const val PDF_TO_EXCEL_ONE_SHEET = "pdf_to_excel_one_sheet"

/** Whether PDF to Excel last put every page on one sheet; off until the user turns it on. */
internal fun initialExcelOneSheet(context: Context): Boolean =
    ToolUiPrefs(context).getBoolean(PDF_TO_EXCEL_ONE_SHEET, false)

internal fun rememberExcelOneSheet(context: Context, oneSheet: Boolean) {
    ToolUiPrefs(context).putBoolean(PDF_TO_EXCEL_ONE_SHEET, oneSheet)
}

/** A saved enum choice for [key], or [default] when nothing is saved or the saved name is no longer an entry. */
internal inline fun <reified E : Enum<E>> readToolChoice(context: Context, key: String, default: E): E {
    val saved = ToolUiPrefs(context).getString(key, null)
    return enumValues<E>().firstOrNull { it.name == saved } ?: default
}

internal fun saveToolChoice(context: Context, key: String, value: Enum<*>) {
    ToolUiPrefs(context).putString(key, value.name)
}

/** A saved int choice for [key] if it is one of [allowed], otherwise [default]. */
internal fun readToolInt(context: Context, key: String, allowed: Collection<Int>, default: Int): Int {
    val saved = ToolUiPrefs(context).getInt(key, default)
    return if (saved in allowed) saved else default
}

internal fun saveToolInt(context: Context, key: String, value: Int) {
    ToolUiPrefs(context).putInt(key, value)
}

internal fun readToolFloat(context: Context, key: String, default: Float): Float =
    ToolUiPrefs(context).getString(key, null)?.toFloatOrNull()?.takeIf { it.isFinite() } ?: default

internal fun saveToolFloat(context: Context, key: String, value: Float) {
    ToolUiPrefs(context).putString(key, value.toString())
}

internal fun readToolBool(context: Context, key: String, default: Boolean): Boolean =
    ToolUiPrefs(context).getBoolean(key, default)

internal fun saveToolBool(context: Context, key: String, value: Boolean) {
    ToolUiPrefs(context).putBoolean(key, value)
}

// Page numbers, Watermark, Header/footer and Merge remember their last options (the file also holds the keys below).
internal const val PREF_PN_POSITION = "page_numbers_position"
internal const val PREF_PN_FORMAT = "page_numbers_format"
internal const val PREF_PN_SKIP_COVER = "page_numbers_skip_cover"
internal const val PREF_PN_COUNT_COVER = "page_numbers_count_cover"
internal const val PREF_PN_FONT = "page_numbers_font"
internal const val PREF_PN_BOLD = "page_numbers_bold"
internal const val PREF_PN_ITALIC = "page_numbers_italic"
internal const val PREF_PN_UNDERLINE = "page_numbers_underline"
internal const val PREF_PN_SIZE = "page_numbers_size"
internal const val PREF_PN_COLOUR = "page_numbers_colour"
internal const val PREF_PN_ROOM = "page_numbers_room"
internal const val PREF_WM_TEXT = "watermark_text"
internal const val PREF_WM_COLOUR = "watermark_colour_index"
internal const val PREF_WM_OPACITY = "watermark_opacity"
internal const val PREF_WM_SIZE = "watermark_size"
internal const val PREF_WM_ANGLE = "watermark_angle"
internal const val PREF_WM_TILED = "watermark_tiled"
internal const val PREF_WM_BEHIND = "watermark_behind"
internal const val PREF_HF_HEADER = "header_footer_header"
internal const val PREF_HF_FOOTER = "header_footer_footer"
internal const val PREF_HF_ALIGN = "header_footer_align"
internal const val PREF_HF_SKIP_FIRST = "header_footer_skip_first"
internal const val PREF_HF_SIZE = "header_footer_size"
internal const val PREF_HF_ROOM = "header_footer_room"
internal const val PREF_MERGE_INTERLEAVE = "merge_interleave"
internal const val PREF_MERGE_REVERSE = "merge_reverse_second"
internal const val PREF_MERGE_PAGE_SIZE = "merge_page_size"
internal const val PREF_OFFICE_PAGE_SIZE = "office_page_size"
internal const val PREF_OFFICE_LANDSCAPE = "office_landscape"

internal const val PREF_IMG_EXPORT_FORMAT = "pdf_to_images_format"
internal const val PREF_IMG_EXPORT_DPI = "pdf_to_images_dpi"
internal const val PREF_IMG2PDF_SIZE = "images_to_pdf_size"
internal const val PREF_IMG2PDF_QUALITY = "images_to_pdf_quality"
internal const val PREF_IMG2PDF_MARGIN = "images_to_pdf_margin"
internal const val PREF_SPLIT_MODE = "split_mode"
internal const val PREF_SPLIT_OUTPUT = "split_output"
internal const val PREF_COMPRESS_IMG_MODE = "compress_img_mode"
internal const val PREF_COMPRESS_IMG_QUALITY = "compress_img_quality"
internal const val PREF_COMPRESS_IMG_SIDE = "compress_img_max_side"
internal const val PREF_CONVERT_IMG_FORMAT = "convert_img_format"
internal const val PREF_CONVERT_IMG_QUALITY = "convert_img_quality"
internal const val PREF_RESIZE_IMG_MODE = "resize_img_mode"
internal const val PREF_RESIZE_IMG_PERCENT = "resize_img_percent"
internal const val PREF_RESIZE_IMG_LINKED = "resize_img_linked"
internal const val PREF_RESIZE_IMG_FIT = "resize_img_fit"
/** Edit PDF: small print is shown larger while it is typed in. */
internal const val PREF_EDIT_LARGER = "edit_pdf_type_larger"
internal const val PREF_PASSPORT_FORM = "passport_for_form"
internal const val PREF_PASSPORT_FORM_KB = "passport_form_kb"
internal const val PREF_PASSPORT_SIZE = "passport_size"
internal const val PREF_PASSPORT_PAPER = "passport_paper"
internal const val PREF_PASSPORT_COUNT = "passport_count"
internal const val PREF_PASSPORT_PDF = "passport_pdf"
internal const val PREF_ENHANCE_IMG_LOOK = "enhance_img_look"
internal const val PREF_ENHANCE_IMG_SHADOWS = "enhance_img_shadows"

/** The script choice shared by Make searchable and PDF to text, as one card per script. */
@Composable
internal fun OcrScriptChoices(selected: OcrScript, onSelect: (OcrScript) -> Unit) {
    ChoiceGroup {
        OcrScript.entries.forEach { option ->
            ChoiceCard(
                selected = selected == option,
                title = if (option == OcrScript.LATIN) stringResource(R.string.tools_ocr_latin_label) else stringResource(option.labelRes),
                // T10: the languages each choice reads, so nobody has to know what "Devanagari" means.
                subtitle = when (option) {
                    OcrScript.LATIN -> null
                    OcrScript.DEVANAGARI -> stringResource(R.string.r7_ocr_eg_devanagari)
                    OcrScript.CHINESE -> stringResource(R.string.r7_ocr_eg_chinese)
                    OcrScript.JAPANESE -> stringResource(R.string.r7_ocr_eg_japanese)
                    OcrScript.KOREAN -> stringResource(R.string.r7_ocr_eg_korean)
                },
                onClick = { onSelect(option) }
            )
        }
        // The scripts ML Kit has no model for, said here as in Settings so nobody reads a Tamil page as Latin.
        ToolHint(stringResource(R.string.settings_ocr_scripts_note))
    }
}
