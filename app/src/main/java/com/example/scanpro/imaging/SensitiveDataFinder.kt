package com.example.scanpro.imaging

/**
 * Redact suggestions (E10): finds personal details in a document's text so the user can review them and add them to
 * the words to black out. Everything runs on the phone, on text already read for Redact; nothing is sent anywhere.
 *
 * What is looked for, most specific first, so one stretch of text is one finding: email addresses; bank account
 * numbers in IBAN form (with their mod-97 check); payment card numbers (13 to 19 digits, card-like grouping, Luhn
 * check); Aadhaar numbers (12 digits in 4-4-4, Verhoeff check), PAN (AAAPA9999A) and US social security numbers
 * (999-99-9999); and phone numbers (10 to 13 digits, written the usual ways). Checksums keep most other long numbers
 * (invoice and order numbers) out; what is left is a suggestion for the user to tick or untick, never redacted unseen.
 */
object SensitiveDataFinder {

    enum class Kind { EMAIL, PHONE, CARD, ID }

    /** One value found, as it appears in the text (spaces made single), and how many times. */
    data class Finding(val kind: Kind, val text: String, val count: Int)

    private val EMAIL = Regex("""(?<![\w.%+-])[A-Za-z0-9][A-Za-z0-9._%+-]*@[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)*\.[A-Za-z]{2,24}(?![\w-])""")
    private val IBAN = Regex("""(?<![A-Za-z0-9])[A-Z]{2}\d{2}(?: ?[A-Z0-9]{4}){2,7}(?: ?[A-Z0-9]{1,4})?(?![A-Za-z0-9])""")
    // Not part of a longer run of digit groups ("1234 5678 9012 3456 7890" is no card and no Aadhaar number).
    private val CARD = Regex("""(?<![\d.,-])(?<!\d )\d(?:[ -]?\d){12,18}(?![\d.,-]?\d)(?! \d)""")
    private val AADHAAR = Regex("""(?<![\d.,-])(?<!\d )[2-9]\d{3}[ -]?\d{4}[ -]?\d{4}(?![\d.,-]?\d)(?! \d)""")
    private val PAN = Regex("""(?<![A-Za-z0-9])[A-Z]{3}[ABCFGHJLPT][A-Z]\d{4}[A-Z](?![A-Za-z0-9])""")
    private val SSN = Regex("""(?<![\d-])(?!000|666|9\d\d)\d{3}-(?!00)\d{2}-(?!0000)\d{4}(?![\d-])""")
    private val PHONE = Regex("""(?<![\w/.,:+-])(?:\+\d{1,3}[ .-]?)?(?:\(\d{1,5}\)[ .-]?)?\d{2,5}(?:[ .-]?\d{2,5}){1,4}(?![\w/:-])""")
    private val DATE_START = Regex("""^(?:(?:19|20)\d{2}[-./]\d{1,2}[-./]\d{1,2}|\d{1,2}[-./]\d{1,2}[-./](?:19|20)\d{2})""")
    private val SPACES = Regex("""\s+""")

    /** Personal details in [texts] (page texts, comments, form fields), most frequent first within each kind. */
    fun find(texts: List<String>): List<Finding> {
        val counts = LinkedHashMap<Pair<Kind, String>, Int>()
        for (text in texts) {
            if (text.isBlank()) continue
            for ((kind, value) in findIn(text)) {
                val key = kind to value
                counts[key] = (counts[key] ?: 0) + 1
            }
        }
        return counts.entries
            .map { (key, count) -> Finding(key.first, key.second, count) }
            .sortedWith(compareBy<Finding> { it.kind.ordinal }.thenByDescending { it.count })
    }

    /** [find] over the text Redact already read: every page and every comment or form field. */
    fun find(index: PdfRedactTools.TextIndex): List<Finding> =
        find(index.pages.flatMap { page -> listOf(page.exact) + page.annotations.map { it.exact } })

    /** Each value in one text, in priority order; a stretch claimed by one kind is not looked at again. */
    internal fun findIn(text: String): List<Pair<Kind, String>> {
        val claimed = ArrayList<IntRange>()
        val out = ArrayList<Pair<Kind, String>>()
        fun take(regex: Regex, kind: Kind, accept: (String) -> Boolean) {
            for (match in regex.findAll(text)) {
                val range = match.range
                if (claimed.any { it.first <= range.last && range.first <= it.last }) continue
                if (!accept(match.value)) continue
                claimed += range
                out += kind to match.value.replace(SPACES, " ").trim()
            }
        }
        take(EMAIL, Kind.EMAIL) { true }
        take(IBAN, Kind.ID) { ibanValid(it) }
        take(CARD, Kind.CARD) { cardLike(it) }
        take(AADHAAR, Kind.ID) { verhoeffValid(digitsOf(it)) }
        take(PAN, Kind.ID) { true }
        take(SSN, Kind.ID) { true }
        take(PHONE, Kind.PHONE) { phoneLike(it) }
        return out
    }

    private fun digitsOf(value: String): String = value.filter(Char::isDigit)

    /** 13 to 19 digits, grouped the way cards are printed (no gaps, fours, or 4-6-5 / 4-6-4), passing the Luhn check. */
    internal fun cardLike(value: String): Boolean {
        val digits = digitsOf(value)
        if (digits.length !in 13..19 || !luhnValid(digits)) return false
        if (digits.all { it == digits[0] }) return false // 0000 0000 0000 0000 and the like
        val groups = value.split(' ', '-').filter { it.isNotEmpty() }.map { it.length }
        return groups.size == 1 ||
            groups.all { it == 4 } ||
            (groups.size >= 3 && groups.dropLast(1).all { it == 4 } && groups.last() in 1..4) ||
            groups == listOf(4, 6, 5) || groups == listOf(4, 6, 4)
    }

    /** 10 to 13 digits; numbers that are clearly something else (one digit repeated, a year range) are left out. */
    internal fun phoneLike(value: String): Boolean {
        val digits = digitsOf(value)
        if (digits.length !in 10..13) return false
        if (digits.all { it == digits[0] }) return false
        // "2019-2020 2021" style runs of years are not numbers to call.
        val groups = value.split(' ', '-', '.').filter { it.isNotEmpty() }
        if (groups.size >= 2 && groups.all { it.length == 4 && it.toIntOrNull() in 1900..2100 }) return false
        // A date followed by a time or a number ("2026-12-02 10 30") is not a phone number either.
        if (DATE_START.containsMatchIn(value)) return false
        return true
    }

    /** The Luhn (mod 10) check that every payment card number passes. */
    internal fun luhnValid(digits: String): Boolean {
        if (digits.isEmpty() || !digits.all(Char::isDigit)) return false
        var sum = 0
        digits.reversed().forEachIndexed { i, ch ->
            var d = ch - '0'
            if (i % 2 == 1) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
        }
        return sum % 10 == 0
    }

    private val VERHOEFF_D = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9), intArrayOf(1, 2, 3, 4, 0, 6, 7, 8, 9, 5),
        intArrayOf(2, 3, 4, 0, 1, 7, 8, 9, 5, 6), intArrayOf(3, 4, 0, 1, 2, 8, 9, 5, 6, 7),
        intArrayOf(4, 0, 1, 2, 3, 9, 5, 6, 7, 8), intArrayOf(5, 9, 8, 7, 6, 0, 4, 3, 2, 1),
        intArrayOf(6, 5, 9, 8, 7, 1, 0, 4, 3, 2), intArrayOf(7, 6, 5, 9, 8, 2, 1, 0, 4, 3),
        intArrayOf(8, 7, 6, 5, 9, 3, 2, 1, 0, 4), intArrayOf(9, 8, 7, 6, 5, 4, 3, 2, 1, 0)
    )
    private val VERHOEFF_P = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9), intArrayOf(1, 5, 7, 6, 2, 8, 3, 0, 9, 4),
        intArrayOf(5, 8, 0, 3, 7, 9, 6, 1, 4, 2), intArrayOf(8, 9, 1, 6, 0, 4, 3, 5, 2, 7),
        intArrayOf(9, 4, 5, 3, 1, 2, 6, 8, 7, 0), intArrayOf(4, 2, 8, 6, 5, 7, 3, 9, 0, 1),
        intArrayOf(2, 7, 9, 3, 8, 0, 6, 4, 1, 5), intArrayOf(7, 0, 4, 6, 9, 1, 3, 2, 5, 8)
    )

    /** The Verhoeff check that Aadhaar numbers carry in their last digit. */
    internal fun verhoeffValid(digits: String): Boolean {
        if (digits.isEmpty() || !digits.all(Char::isDigit)) return false
        var c = 0
        digits.reversed().forEachIndexed { i, ch -> c = VERHOEFF_D[c][VERHOEFF_P[i % 8][ch - '0']] }
        return c == 0
    }

    /** ISO 13616: 15 to 34 letters and digits whose rearranged number leaves 1 when divided by 97. */
    internal fun ibanValid(value: String): Boolean {
        val compact = value.replace(" ", "")
        if (compact.length !in 15..34) return false
        val rearranged = compact.substring(4) + compact.substring(0, 4)
        var remainder = 0
        for (ch in rearranged) {
            val part = when (ch) {
                in '0'..'9' -> (ch - '0').toString()
                in 'A'..'Z' -> (ch - 'A' + 10).toString()
                else -> return false
            }
            for (d in part) remainder = (remainder * 10 + (d - '0')) % 97
        }
        return remainder == 1
    }
}
