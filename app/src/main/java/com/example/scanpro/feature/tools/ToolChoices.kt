package com.example.scanpro.feature.tools

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import com.example.scanpro.model.OcrScript

/** Where the tools keep small choices between runs (the same file Compress PDF's last level lives in). */
internal const val TOOL_PREFS = "tools_ui"
private const val LAST_OCR_SCRIPT = "last_ocr_script"

/**
 * The text-recognition script to start with when the user has not picked one yet, from the app's language: Hindi
 * (and Marathi, Nepali) are written in Devanagari. ML Kit has no model for Tamil, Telugu, Kannada or Malayalam script,
 * so those, like English, start on Latin.
 */
internal fun defaultOcrScript(language: String): OcrScript = when (language.lowercase().substringBefore('-').substringBefore('_')) {
    "hi", "mr", "ne", "sa" -> OcrScript.DEVANAGARI
    "zh" -> OcrScript.CHINESE
    "ja" -> OcrScript.JAPANESE
    "ko" -> OcrScript.KOREAN
    else -> OcrScript.LATIN
}

/** The script chosen last time in Make searchable or PDF to text, or the app language's default. */
internal fun initialOcrScript(context: Context): OcrScript {
    val saved = context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).getString(LAST_OCR_SCRIPT, null)
    return OcrScript.entries.firstOrNull { it.name == saved }
        ?: defaultOcrScript(context.resources.configuration.locales[0]?.language.orEmpty())
}

internal fun rememberOcrScriptChoice(context: Context, script: OcrScript) {
    context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).edit().putString(LAST_OCR_SCRIPT, script.name).apply()
}

private const val PDF_TO_EXCEL_ONE_SHEET = "pdf_to_excel_one_sheet"

/** Whether PDF to Excel last put every page on one sheet; off until the user turns it on. */
internal fun initialExcelOneSheet(context: Context): Boolean =
    context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).getBoolean(PDF_TO_EXCEL_ONE_SHEET, false)

internal fun rememberExcelOneSheet(context: Context, oneSheet: Boolean) {
    context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).edit().putBoolean(PDF_TO_EXCEL_ONE_SHEET, oneSheet).apply()
}

/** A saved enum choice for [key], or [default] when nothing is saved or the saved name is no longer an entry. */
internal inline fun <reified E : Enum<E>> readToolChoice(context: Context, key: String, default: E): E {
    val saved = context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).getString(key, null)
    return enumValues<E>().firstOrNull { it.name == saved } ?: default
}

internal fun saveToolChoice(context: Context, key: String, value: Enum<*>) {
    context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).edit().putString(key, value.name).apply()
}

/** A saved int choice for [key] if it is one of [allowed], otherwise [default]. */
internal fun readToolInt(context: Context, key: String, allowed: Collection<Int>, default: Int): Int {
    val saved = context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).getInt(key, default)
    return if (saved in allowed) saved else default
}

internal fun saveToolInt(context: Context, key: String, value: Int) {
    context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).edit().putInt(key, value).apply()
}

internal const val PREF_IMG_EXPORT_FORMAT = "pdf_to_images_format"
internal const val PREF_IMG_EXPORT_DPI = "pdf_to_images_dpi"
internal const val PREF_IMG2PDF_SIZE = "images_to_pdf_size"
internal const val PREF_IMG2PDF_QUALITY = "images_to_pdf_quality"
internal const val PREF_IMG2PDF_MARGIN = "images_to_pdf_margin"
internal const val PREF_SPLIT_MODE = "split_mode"
internal const val PREF_COMPRESS_IMG_MODE = "compress_img_mode"
internal const val PREF_COMPRESS_IMG_QUALITY = "compress_img_quality"
internal const val PREF_COMPRESS_IMG_SIDE = "compress_img_max_side"
internal const val PREF_CONVERT_IMG_FORMAT = "convert_img_format"
internal const val PREF_CONVERT_IMG_QUALITY = "convert_img_quality"
internal const val PREF_RESIZE_IMG_MODE = "resize_img_mode"
internal const val PREF_RESIZE_IMG_PERCENT = "resize_img_percent"
internal const val PREF_RESIZE_IMG_LINKED = "resize_img_linked"
internal const val PREF_RESIZE_IMG_FIT = "resize_img_fit"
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
                onClick = { onSelect(option) }
            )
        }
    }
}
