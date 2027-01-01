package com.example.scanpro.core.util

import com.example.scanpro.core.text.takeWhole

// Moved from data/DocumentRepository.kt (R311): imaging and data both use it, and imaging may not depend on data.

/**
 * A title as a file name: only the characters file systems and share targets reject are replaced, so
 * titles in any script survive the trip.
 */
private val UNSAFE_FILE_CHARS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+")

fun fileSafeName(value: String): String {
    // Cut to length first, then trimmed: a cut that lands after a space or dot left "name ." or "name " as a file name.
    val cleaned = value.replace(UNSAFE_FILE_CHARS, "_").trim().trim('.').takeWhole(80).takeBytes(MAX_BASE_BYTES).trim().trim('.')
    return cleaned.ifBlank { "Document" }
}

/** What a base name takes at most, so a tool's word, a number, the ending and a temporary file's mark still fit behind it. */
private const val MAX_BASE_BYTES = 180

/** What a whole file name takes at most: the file system stops at 255 bytes, and " (2)" or ".protecting" can still be added. */
const val MAX_NAME_BYTES = 235

private fun String.byteSize() = toByteArray(Charsets.UTF_8).size

/**
 * As much of the text's start as fits in [max] bytes. A file system counts a name in bytes, and a Hindi, Tamil, Telugu, Kannada or
 * Malayalam letter takes three: 80 of them with a chapter's title behind were too long, and nothing could be saved (F884).
 */
fun String.takeBytes(max: Int): String {
    var used = 0
    var at = 0
    while (at < length) {
        val point = codePointAt(at)
        used += if (point < 0x80) 1 else if (point < 0x800) 2 else if (point < 0x10000) 3 else 4
        if (used > max) return substring(0, at)
        at += Character.charCount(point)
    }
    return this
}

/** The file name [build] makes of [base], with [base] shortened when the whole would be too long to write. */
fun fittingName(base: String, build: (String) -> String): String {
    val name = build(base)
    val over = name.byteSize() - MAX_NAME_BYTES
    return if (over <= 0) name else build(base.takeBytes((base.byteSize() - over).coerceAtLeast(0)).trim())
}
