package com.example.scanpro.intelligence

import java.math.BigDecimal
import java.util.Locale

/**
 * What a receipt or invoice says, read from its OCR text (W8-A). Every field is null when the text does not give it
 * with confidence: nothing is guessed, so a spreadsheet built from these never holds an invented figure.
 *
 * @property total the amount as a number, [totalText] the same amount as printed ("₹ 1,180.00")
 * @property currency ISO code: INR, GBP, USD, EUR, AED or SAR
 * @property gstin a 15-character Indian GST number whose checksum is right; a misread one is left out, not repaired by guessing
 */
data class ReceiptFields(
    val merchant: String? = null,
    val date: CalendarDate? = null,
    val total: BigDecimal? = null,
    val totalText: String? = null,
    val currency: String? = null,
    val gstin: String? = null
) {
    val isEmpty: Boolean get() = merchant == null && date == null && total == null && gstin == null
}

/** Offline, deterministic: nothing here leaves the phone, and no field is made up. */
object ReceiptParser {
    /**
     * [today] bounds the date: a receipt is never dated in the future, so a later date on it (a due date, an expiry) is not
     * taken as the purchase date.
     */
    fun parse(raw: String, today: CalendarDate = CalendarDate.today()): ReceiptFields {
        if (raw.isBlank()) return ReceiptFields()
        val text = TextDates.asciiDigits(raw.replace('\u0000', ' '))
        val lines = text.lines().map { it.replace(Regex("[ \\t]+"), " ").trim() }
        val gstin = Gstin.find(text)
        val total = findTotal(lines)
        val currency = total?.currency ?: currencyOf(text) ?: if (gstin != null) "INR" else null
        return ReceiptFields(
            merchant = merchant(lines),
            date = purchaseDate(lines, today, monthFirst = TextDates.monthFirst(text)),
            total = total?.amount,
            totalText = total?.printed,
            currency = currency,
            gstin = gstin
        )
    }

    // ---- merchant ------------------------------------------------------------------------------------------------------

    private val notAName = Regex(
        "(?i)(?<![\\p{L}])(?:tax\\s+invoice|invoice|receipt|bill|cash\\s*memo|estimate|tel|ph|phone|mob|gstin|gst|vat|cin|fssai|pan|e-?mail|www|http|date|table|order|token|cashier|customer|welcome|thank|thanks|original|duplicate|road|street|nagar|floor|plot|sector|colony|marg|lane|pincode|opp|near)(?![\\p{L}])"
    )

    private fun merchant(lines: List<String>): String? {
        for (line in lines.filter { it.isNotEmpty() }.take(8)) {
            val clean = line.trim(' ', '*', '=', '-', '_', '~', '#', ':', '|', '.', ',')
            val letters = clean.count { it.isLetter() }
            val digits = clean.count { it.isDigit() }
            if (clean.length !in 3..60 || letters < 3 || digits * 3 > letters) continue
            if ('@' in clean || notAName.containsMatchIn(clean)) continue
            return tidy(clean)
        }
        return null
    }

    /** "BLUE BOTTLE COFFEE" → "Blue Bottle Coffee"; mixed-case names stay as printed. */
    private fun tidy(name: String): String {
        if (name.any { it.isLowerCase() }) return name
        return name.split(' ').joinToString(" ") { word ->
            val letters = word.filter { it.isLetter() }
            // KFC, H&M and the like have no vowels to say them by: keep them as printed.
            if (letters.length in 2..3 && letters.none { it.lowercaseChar() in "aeiou" } || word.any { it.isDigit() }) word
            else word.lowercase(Locale.ROOT).replaceFirstChar { it.uppercaseChar() }
                .let { w -> Regex("(?<=[-'/&])\\p{L}").replace(w) { m -> m.value.uppercase(Locale.ROOT) } }
        }
    }

    // ---- date ----------------------------------------------------------------------------------------------------------

    private val dateLabel = Regex("(?i)\\b(?:bill|invoice|inv|order|txn|transaction|sale|receipt)?\\s*(?:date|dt|dated)\\b")
    private val notPurchase = Regex("(?i)\\b(?:due|expiry|expires|expiration|exp|valid|best\\s*before|renew\\w*|deadline|use\\s*by)\\b")

    private fun purchaseDate(lines: List<String>, today: CalendarDate, monthFirst: Boolean): CalendarDate? {
        val tomorrow = today.plusDays(1)
        fun datesOf(line: String) = TextDates.find(line, monthFirst).map { it.date }.filter { it <= tomorrow && it.year >= 2000 }
        val labelled = lines.firstNotNullOfOrNull { line ->
            if (dateLabel.containsMatchIn(line) && !notPurchase.containsMatchIn(line)) datesOf(line).firstOrNull() else null
        }
        if (labelled != null) return labelled
        return lines.take(40).firstNotNullOfOrNull { line ->
            if (notPurchase.containsMatchIn(line)) null else datesOf(line).firstOrNull()
        }
    }

    // ---- total and currency --------------------------------------------------------------------------------------------

    /** [suffix]: the sign or code printed after the amount (" EUR"), which [printed] leaves out. */
    private data class TotalHit(val amount: BigDecimal, val printed: String, val currency: String?, val suffix: String)

    // Grand-total words that name a payable amount; "balance due / amount due / total due" can sit in payment terms
    // ("Balance due within 30 days"), so they are a separate group that is trusted less (see findTotal).
    private val grandTotal = Regex(
        "(?i)\\bgrand\\s*t[o0]tal\\b|\\bnet\\s*(?:amount\\s*)?payable\\b|\\bamount\\s*payable\\b|\\bt[o0]tal\\s*(?:amount\\s*)?(?:to\\s*pay|payable)\\b|" +
            "\\bbill\\s*t[o0]tal\\b|\\bnet\\s*t[o0]tal\\b|\\bt[o0]tal\\s*amount\\b(?!\\s*due)|\\bt[o0]\\s*pay\\b|कुल\\s*(?:योग|राशि)"
    )
    private val dueTotal = Regex("(?i)\\bbalance\\s*due\\b|\\bamount\\s*due\\b|\\bt[o0]tal\\s*(?:amount\\s*)?due\\b")
    private val plainTotal = Regex("(?i)\\bt[o0]tal\\b|\\bbill\\s*amount\\b|\\bnet\\s*amount\\b|\\bamount\\s*paid\\b|कुल")
    private val notTheTotal = Regex(
        "(?i)\\bsub\\s*-?\\s*t[o0]tal\\b|\\bt[o0]tal\\s*(?:qty|quantity|items?|savings?|saved|discount|vat|tax(?!\\s*invoice)|gst|cgst|sgst|igst|cess|points?)\\b|\\bround(?:ing)?\\s*off\\b|" +
            // The same the other way round ("GST Total 90.00"), but "Incl. GST Total" and "3 Items Total" are what is paid.
            "(?<!\\b(?:inc|incl|including|inclusive of|with|after|plus)\\.?\\s{0,3})(?<!\\d\\s{0,3})" +
            "\\b(?:gst|cgst|sgst|igst|cess|vat|tax|savings?|discount|qty|quantity|items?)\\s*t[o0]tal\\b"
    )
    /** Beside an amount after the total: what was handed over or saved, never what was to be paid. */
    private val notPayable = Regex("(?i)\\b(?:cash|change|tendered|card|paid|saved|savings?|discount|points?|tip)\\b")
    /** Beside an amount after the total: the tax in it, unless the amount is larger ("excl. VAT 500.00 incl. VAT 590.00"). */
    private val taxPart = Regex("(?i)\\b(?:incl\\w*|inc|gst|cgst|sgst|igst|cess|vat|tax(?:es)?)\\b")
    // European "1.234,56" first, then the usual "1,234.56" / "1,23,456.00" / "1180".
    private val number = Regex("(?<![\\d])(?:\\d{1,3}(?:\\.\\d{3})+,\\d{2}|\\d[\\d,]*(?:\\.\\d{1,2})?)(?![\\d])")
    private val europeanGrouped = Regex("\\d{1,3}(?:\\.\\d{3})+,\\d{2}")
    private val minusBefore = Regex("(?:^|[\\s:₹£$€])-(?:(?:₹|£|\\$|€)\\s?)?$")
    /** The start of a number whose digits are grouped with dots, just before its last group: the "1." of "1.234". */
    private val dottedGroupBefore = Regex("(?<![\\d.,])\\d{1,3}(?:\\.\\d{3})*\\.$")
    private val periodAfter = Regex("(?i)^\\s*(?:days?|months?|weeks?|wks?|years?|yrs?)\\b")
    private val prefixSign = Regex("(?i)(?:₹|£|\\$|€|\\bRs\\.?|\\bINR|\\bGBP|\\bUSD|\\bEUR|\\bAED|\\bSAR)\\s?$")
    private val suffixSign = Regex("(?i)^\\s?(?:₹|£|\\$|€|(?:INR|GBP|USD|EUR|AED|SAR)\\b)(?!\\s?\\d)")
    private val percentAfter = Regex("^\\s?%")
    private val moreDigitsAfter = Regex("^[.,]\\d")
    private val moreDigitsBefore = Regex("\\d[.,]$")
    private val lookalikeToken = Regex("(?<![A-Za-z])[\\dOoIl][\\dOoIl,.]*[\\dOoIl](?![A-Za-z])")

    private fun findTotal(lines: List<String>): TotalHit? {
        // Order of trust. A whole number with no currency sign is accepted only on a grand-total line, or, as the very last
        // resort, on a "balance due / amount due / total due" line when nothing better exists.
        val tiers = listOf(
            grandTotal to true,
            dueTotal to false,
            plainTotal to false,
            dueTotal to true
        )
        for ((tier, bareInteger) in tiers) {
            // The last such line wins: a grand total is printed under the lines it adds up.
            val hit = lines.indices.reversed().firstNotNullOfOrNull { i ->
                val line = totalPart(lines[i], tier) ?: return@firstNotNullOfOrNull null
                amountIn(line, bareInteger, tier)
                    ?: lines.getOrNull(i + 1)?.takeIf { next -> next.length <= 24 && !tier.containsMatchIn(next) }?.let { amountIn(it, bareInteger) }
            }
            if (hit != null) return hit
        }
        return null
    }

    /**
     * The part of [line] that can hold the total for [tier], or null. A line that says "Total Qty: 5 Total Amt: 1,180.00"
     * is judged from after its last "not a total" phrase, so the amount that follows is still read.
     */
    internal fun totalPart(line: String, tier: Regex): String? {
        if (!tier.containsMatchIn(line)) return null
        val last = notTheTotal.findAll(line).lastOrNull() ?: return line
        val rest = line.substring(last.range.last + 1)
        return rest.takeIf { tier.containsMatchIn(it) }
    }

    /** The amount to pay on [line] as printed, with its sign or currency code, or null when [tier] is not on it or no amount is. */
    internal fun amountText(line: String, tier: Regex): String? =
        totalPart(line.replace(Regex("[ \\t]+"), " "), tier)?.let { amountIn(it, bareInteger = false, tier) }?.let { it.printed + it.suffix }

    /** An amount on a line: [start] until [end], [grouped] when dots separate its thousands ("1.234"), whose tail is [value]. */
    private class Token(val start: Int, val end: Int, val value: String, val grouped: Boolean)

    private fun tokensIn(line: String): List<Token> = number.findAll(line).mapNotNull { m ->
        val before = line.substring(0, m.range.first)
        val after = line.substring(m.range.last + 1)
        val group = dottedGroupBefore.find(before)
        when {
            // A count of days or months ("within 30 days") or a rate ("VAT 20%") is not an amount.
            periodAfter.containsMatchIn(after) || percentAfter.containsMatchIn(after) -> null
            // Only a part of a longer number: the "1" of "1.234" (its last group stands for it), the "005" of "1180.005".
            moreDigitsAfter.containsMatchIn(after) || (group == null && moreDigitsBefore.containsMatchIn(before)) -> null
            else -> Token(group?.range?.first ?: m.range.first, m.range.last + 1, m.value, grouped = group != null)
        }
    }.toList()

    private fun magnitude(line: String, token: Token): BigDecimal =
        if (token.grouped) BigDecimal(line.substring(token.start, token.end).replace(".", ""))
        else decimalComma(token.value) ?: BigDecimal(token.value.replace(",", "").trimEnd('.'))

    /**
     * Which of the amounts after the total word is the total: the last one ("TOTAL 3 ITEMS 1,180.00"), but not the tax or
     * the cash printed after it ("TOTAL £12.00 (VAT £2.00)", "Total 25.00 Cash 50.00").
     */
    private fun payable(line: String, amounts: List<Token>): Token? {
        var chosen = amounts.firstOrNull() ?: return null
        var partsSeen = false
        amounts.zipWithNext { previous, next ->
            val between = line.substring(previous.end, next.start)
            val handedOver = notPayable.containsMatchIn(between)
            partsSeen = partsSeen || handedOver || taxPart.containsMatchIn(between)
            if (!handedOver && (!partsSeen || magnitude(line, next) > magnitude(line, chosen))) chosen = next
        }
        return chosen
    }

    /**
     * The amount on [raw] after the word [tier] names (or anywhere on it): one with a currency sign or decimals, or with
     * [bareInteger] any whole number; see [payable] for which one.
     */
    private fun amountIn(raw: String, bareInteger: Boolean, tier: Regex? = null): TotalHit? {
        val looked = lookalikeToken.replace(raw) { m ->
            val token = m.value
            if (token.count { it.isDigit() } < 2) token
            else token.map { when (it) { 'O', 'o' -> '0'; 'I', 'l' -> '1'; else -> it } }.joinToString("")
        }
        // A date ("by 15-01-2027", "Total due date 12.01.2027") is not an amount: blank it out before reading numbers.
        val line = blankDates(looked)
        val currency = currencyOf(line)
        val tokens = tokensIn(line)
        val amounts = tokens.filter {
            '.' in it.value || (currency != null && decimalComma(it.value) != null) ||
                prefixSign.containsMatchIn(line.substring(0, it.start)) || suffixSign.containsMatchIn(line.substring(it.end))
        }.ifEmpty { if (currency != null || bareInteger) tokens else emptyList() }
        val wordEnd = tier?.findAll(line)?.lastOrNull()?.range?.last ?: -1
        val chosen = payable(line, amounts.filter { it.start > wordEnd }.ifEmpty { amounts }) ?: return null
        // "1.234 €" in euros is a whole one thousand two hundred and thirty-four; elsewhere it could as well be three
        // decimals, so no total is given rather than a part of one.
        if (chosen.grouped && (currency != "EUR" || chosen.value.length != 3)) return null
        val start = chosen.start
        val value = line.substring(start, chosen.end)
        val magnitude = magnitude(line, chosen)
        if (magnitude.signum() == 0) return null
        // A refund: "-500.00", "₹-500.00" or "(500.00)". It stays negative, so a sum nets it off the spend.
        val before = line.substring(0, start)
        val negative = minusBefore.containsMatchIn(before) ||
            (before.trimEnd().endsWith("(") && line.substring(chosen.end).trimStart().startsWith(")"))
        val amount = if (negative) magnitude.negate() else magnitude
        val sign = prefixSign.find(before)
        val printed = (if (sign != null) line.substring(sign.range.first, chosen.end) else value).trim()
        val suffix = if (sign == null) suffixSign.find(line.substring(chosen.end))?.value.orEmpty() else ""
        return TotalHit(amount, (if (negative) "-$printed" else printed), currency, suffix)
    }

    private fun blankDates(line: String): String {
        val dates = TextDates.find(line)
        if (dates.isEmpty()) return line
        val sb = StringBuilder(line)
        for (d in dates) for (i in d.start until minOf(d.end, sb.length)) sb[i] = ' '
        return sb.toString()
    }

    /** "12,40" (a comma and exactly two digits at the end, no dot) is twelve forty in much of Europe; "1,180" is a thousand. */
    private fun decimalComma(token: String): BigDecimal? {
        if (europeanGrouped.matches(token)) return BigDecimal(token.replace(".", "").replace(',', '.'))
        if ('.' in token || token.count { it == ',' } != 1 || token.length - token.indexOf(',') != 3) return null
        return BigDecimal(token.replace(',', '.'))
    }

    private val rupee = Regex("₹|(?i:\\bRs\\b\\.?|\\bINR\\b)")
    private val pound = Regex("£|(?i:\\bGBP\\b)")
    private val dollar = Regex("\\$|(?i:\\bUSD\\b)")
    private val euro = Regex("€|(?i:\\bEUR\\b)")
    private val dirham = Regex("(?i)\\bAED\\b")
    private val riyal = Regex("(?i)\\bSAR\\b")

    /** The currency the text prices things in: the sign or code it uses most; null when it uses none. */
    fun currencyOf(text: String): String? = listOf("INR" to rupee, "GBP" to pound, "USD" to dollar, "EUR" to euro, "AED" to dirham, "SAR" to riyal)
        .map { (code, regex) -> code to regex.findAll(text).count() }
        .filter { it.second > 0 }
        .maxByOrNull { it.second }?.first
}

/**
 * Indian GST identification numbers: 2-digit state code, the holder's 10-character PAN, an entity number, the letter Z and
 * a check character. A candidate counts only when the format fits and the check character is right, so a number the OCR
 * misread is dropped rather than passed on. A common misreading is undone, and only when that makes the check pass:
 * letters read for digits and the other way round (O/0, I/1, S/5, B/8).
 */
object Gstin {
    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private val format = Regex("(?:0[1-9]|[1-2]\\d|3[0-8]|9[79])[A-Z]{5}\\d{4}[A-Z][1-9A-Z]Z[0-9A-Z]")
    private val label = Regex("(?i)\\bGST\\s*(?:IN(?:\\s*/\\s*UIN)?|N[O0]\\.?|REG\\w*\\.?|IDENTIFICATION)?\\s*(?:NUMBER|NO\\.?|#)?\\s*[:\\-]?\\s*")
    private val loose = Regex("(?<![A-Z0-9])[A-Z0-9]{15}(?![A-Z0-9])")

    /** True when [value] is a well-formed GSTIN with the right check character. */
    fun isValid(value: String): Boolean {
        val g = value.trim().uppercase(Locale.ROOT)
        return g.length == 15 && format.matches(g) && checkChar(g.substring(0, 14)) == g[14]
    }

    /** The check character for the first 14 characters. */
    fun checkChar(first14: String): Char {
        var sum = 0
        first14.forEachIndexed { i, c ->
            val value = ALPHABET.indexOf(c) * if (i % 2 == 0) 1 else 2
            sum += value / 36 + value % 36
        }
        return ALPHABET[(36 - sum % 36) % 36]
    }

    /** The first valid GSTIN in [text] (after a GSTIN / GST No label, or anywhere as a 15-character token), or null. */
    fun find(text: String): String? {
        val upper = text.uppercase(Locale.ROOT)
        val candidates = ArrayList<String>()
        label.findAll(upper).forEach { m ->
            val tail = upper.substring(m.range.last + 1).take(30).lineSequence().first()
            candidates += tail.filter { it.isLetterOrDigit() }.take(15)
        }
        loose.findAll(upper).forEach { m -> candidates += m.value.filter { it.isLetterOrDigit() } }
        for (c in candidates) {
            if (c.length < 15) continue
            val token = c.take(15)
            if (isValid(token)) return token
            repaired(token)?.let { return it }
        }
        return null
    }

    private val toDigit = mapOf('O' to '0', 'Q' to '0', 'D' to '0', 'I' to '1', 'L' to '1', 'S' to '5', 'B' to '8', 'Z' to '2')
    private val toLetter = mapOf('0' to 'O', '1' to 'I', '5' to 'S', '8' to 'B', '2' to 'Z')

    private fun repaired(token: String): String? {
        // Digits at 0-1 and 7-10, letters at 2-6, 11 and 13 (always Z).
        val fixed = token.mapIndexed { i, c ->
            when (i) {
                0, 1, 7, 8, 9, 10 -> toDigit[c] ?: c
                2, 3, 4, 5, 6, 11 -> toLetter[c] ?: c
                13 -> if (c == '2') 'Z' else c
                else -> c
            }
        }.joinToString("")
        return fixed.takeIf { it != token && isValid(it) }
    }
}
