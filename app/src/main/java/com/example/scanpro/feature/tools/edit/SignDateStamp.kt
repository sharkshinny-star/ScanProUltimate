package com.example.scanpro.feature.tools.edit

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** E22: the ways a date stamp can be written (18/12/2026, 18 Dec 2026, 2026-12-18, Dec 18, 2026). */
internal enum class SignDateFormat(private val pattern: String) {
    DAY_MONTH_YEAR("dd/MM/yyyy"),
    DAY_SHORT_MONTH("d MMM yyyy"),
    ISO("yyyy-MM-dd"),
    SHORT_MONTH_DAY("MMM d, yyyy");

    fun format(millis: Long, locale: Locale = Locale.getDefault()): String = SimpleDateFormat(pattern, locale).format(Date(millis))
}

/**
 * A date stamp's look and day, kept in its picture's file name so a placed date can be restyled later (E22) without
 * any more saved state: `date_<FORMAT>_<ARGB hex>_<millis>_<unique>.png`.
 */
internal data class SignDateStamp(val format: SignDateFormat, val argb: Int, val millis: Long) {
    val text: String get() = format.format(millis)

    fun fileIn(folder: File): File = File(folder, "date_${format.name}_${Integer.toHexString(argb)}_${millis}_${System.nanoTime()}.png")

    companion object {
        fun of(file: File): SignDateStamp? {
            val parts = file.nameWithoutExtension.split('_')
            if (parts.size < 5 || parts[0] != "date") return null
            // The format's own name has underscores: the last three parts are colour, day and the unique number.
            val format = runCatching { SignDateFormat.valueOf(parts.subList(1, parts.size - 3).joinToString("_")) }.getOrNull() ?: return null
            val argb = parts[parts.size - 3].toLongOrNull(16)?.toInt() ?: return null
            val millis = parts[parts.size - 2].toLongOrNull() ?: return null
            return SignDateStamp(format, argb, millis)
        }
    }
}
