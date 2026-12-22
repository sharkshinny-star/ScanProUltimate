package com.example.scanpro.intelligence

import java.util.Locale

/** What makes a scan an identity document, and the only name one is ever given: its type, never what it says. */
internal object IdentityText {
    private val birthLabel = Regex("(?i)(?<![\\p{L}\\p{N}])(?:date\\s+of\\s+birth|year\\s+of\\s+birth|birth\\s*date|born|d\\.?\\s?o\\.?\\s?b)(?![\\p{L}\\p{N}])")
    /** An Aadhaar number as cards print it, in three groups of four; its check digit is verified. */
    private val aadhaarNumber = Regex("(?<!\\d)(?<!\\d )[2-9]\\d{3} \\d{4} \\d{4}(?! ?\\d)")

    /** True for the kind itself, and for text of no known kind that carries an Aadhaar number. */
    fun isIdentity(text: String, kind: DocumentKind): Boolean = kind == DocumentKind.IDENTITY ||
        (kind == DocumentKind.GENERAL && aadhaarNumber.findAll(text).any { Verhoeff.isValid(it.value.filter(Char::isDigit)) })

    fun namesABirthDate(text: String): Boolean = birthLabel.containsMatchIn(text)

    /** "ID – Passport" ([separator] between the two), or "ID document" when the type is not named. */
    fun typeName(text: String, separator: String): String {
        val lower = text.lowercase(Locale.ROOT)
        return when {
            "passport" in lower -> "ID${separator}Passport"
            "driving licence" in lower || "driver license" in lower || "driving license" in lower -> "ID${separator}Driving licence"
            "aadhaar" in lower -> "ID${separator}Aadhaar"
            else -> "ID document"
        }
    }
}

/** The Verhoeff check that Aadhaar numbers carry in their last digit. */
internal object Verhoeff {
    private val D = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9), intArrayOf(1, 2, 3, 4, 0, 6, 7, 8, 9, 5),
        intArrayOf(2, 3, 4, 0, 1, 7, 8, 9, 5, 6), intArrayOf(3, 4, 0, 1, 2, 8, 9, 5, 6, 7),
        intArrayOf(4, 0, 1, 2, 3, 9, 5, 6, 7, 8), intArrayOf(5, 9, 8, 7, 6, 0, 4, 3, 2, 1),
        intArrayOf(6, 5, 9, 8, 7, 1, 0, 4, 3, 2), intArrayOf(7, 6, 5, 9, 8, 2, 1, 0, 4, 3),
        intArrayOf(8, 7, 6, 5, 9, 3, 2, 1, 0, 4), intArrayOf(9, 8, 7, 6, 5, 4, 3, 2, 1, 0)
    )
    private val P = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9), intArrayOf(1, 5, 7, 6, 2, 8, 3, 0, 9, 4),
        intArrayOf(5, 8, 0, 3, 7, 9, 6, 1, 4, 2), intArrayOf(8, 9, 1, 6, 0, 4, 3, 5, 2, 7),
        intArrayOf(9, 4, 5, 3, 1, 2, 6, 8, 7, 0), intArrayOf(4, 2, 8, 6, 5, 7, 3, 9, 0, 1),
        intArrayOf(2, 7, 9, 3, 8, 0, 6, 4, 1, 5), intArrayOf(7, 0, 4, 6, 9, 1, 3, 2, 5, 8)
    )

    fun isValid(digits: String): Boolean {
        if (digits.isEmpty() || !digits.all(Char::isDigit)) return false
        var c = 0
        digits.reversed().forEachIndexed { i, ch -> c = D[c][P[i % 8][ch - '0']] }
        return c == 0
    }
}
