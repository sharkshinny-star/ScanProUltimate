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
    val cleaned = value.replace(UNSAFE_FILE_CHARS, "_").trim().trim('.').takeWhole(80).trim().trim('.')
    return cleaned.ifBlank { "Document" }
}
