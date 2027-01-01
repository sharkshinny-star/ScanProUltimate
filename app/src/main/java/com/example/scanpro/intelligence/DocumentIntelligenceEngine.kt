package com.example.scanpro.intelligence

import com.example.scanpro.core.text.AppStrings
import androidx.annotation.StringRes
import com.example.scanpro.R
import com.example.scanpro.model.ScanMode
import java.util.Locale
import kotlin.math.min

/**
 * [label] is the English keyword the engine's own logic works with (suggested tags, issuer matching, summary
 * text, smart titles); [labelRes] is what the screens show for the kind.
 */
// [label] stays English on purpose (owner decision): it feeds smart titles and tags, which are stored and searched.
enum class DocumentKind(val label: String, @StringRes val labelRes: Int) {
    INVOICE("Invoice", R.string.data_kind_invoice),
    RECEIPT("Receipt", R.string.data_kind_receipt),
    CONTRACT("Contract", R.string.data_kind_contract),
    IDENTITY("Identity document", R.string.data_kind_identity),
    BUSINESS_CARD("Business card", R.string.data_kind_business_card),
    LETTER("Letter", R.string.data_kind_letter),
    NOTES("Notes", R.string.data_kind_notes),
    GENERAL("Document", R.string.data_kind_general)
}

data class DocumentInsights(
    val kind: DocumentKind,
    val summary: String,
    val amounts: List<String>,
    val dates: List<String>,
    val emails: List<String>,
    val phoneNumbers: List<String>,
    val references: List<String>,
    val actionItems: List<String>,
    val suggestedTags: List<String>,
    /** The rows that say what is to be paid, best first; empty when none does. */
    val totals: List<String> = emptyList()
)

/**
 * Fully offline, deterministic document intelligence. It never invents data: all returned
 * facts are exact OCR substrings. Cloud LLM integrations should sit behind a separate backend
 * and must not replace this verifiable local layer.
 */
object DocumentIntelligenceEngine {
    // Letter currency codes need word boundaries ("3 years 2024" must not read as "rs 2024"), and the
    // gap between symbol and number is spaces only, so an amount never spans two lines.
    // The number is read whole or not at all: "€1.234,56" is never "€1.23", nor "1.234 EUR" "234 EUR".
    private const val AMOUNT = "(?:\\d{1,3}(?:\\.\\d{3})+(?:,\\d{2})?|\\d[\\d,]*(?:\\.\\d{1,2})?)(?!\\d|[.,]\\d)"
    private val amountRegex = Regex("(?i)(?:₹|\\$|€|£|\\b(?:Rs\\.?|INR|USD|EUR|GBP|AED|SAR)(?![a-z]))[ \\t]?$AMOUNT|(?<!\\d[.,])\\b$AMOUNT[ \\t]?(?:INR|USD|EUR|GBP|AED|SAR)\\b")
    private const val MONTH = "(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|June?|July?|Aug(?:ust)?|Sep(?:t(?:ember)?)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)\\.?"
    // Numeric (12/03/2024, 12-03-24, 08.10.2026, ISO 2026-10-08) and written (Mar 12, 2024 / 12 Mar 2024).
    private val dateRegex = Regex(
        "\\b(?:\\d{1,2}[/.-]\\d{1,2}[/.-](?:\\d{4}|\\d{2})|\\d{4}-\\d{1,2}-\\d{1,2}|$MONTH\\s+\\d{1,2},?\\s+\\d{4}|\\d{1,2}\\s+$MONTH,?\\s+\\d{4})\\b",
        RegexOption.IGNORE_CASE
    )
    private val emailRegex = Regex("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", RegexOption.IGNORE_CASE)
    // No dots: "10.00 20.00 30.00" is a column of prices, not a phone number.
    private val phoneRegex = Regex("(?<!\\d)\\+?\\d[\\d ()-]{7,}\\d(?!\\d)")
    private val referenceRegex = Regex("""(?i)\b(?:invoice|receipt|order|ref(?:erence)?|gstin|tax id|account|contract)[ \t]*(?:(?:no\.?|number|#)[ \t]*)?[:#-]?[ \t]*([A-Z0-9](?=[A-Z0-9/_-]*\d)[A-Z0-9/_-]{3,})""")

    fun analyze(raw: String): DocumentInsights {
        val text = normalize(raw)
        if (text.isBlank()) return DocumentInsights(DocumentKind.GENERAL, "", emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())

        val lower = text.lowercase(Locale.ROOT)
        val kind = classify(lower)
        val amounts = amountRegex.findAll(text).map { it.value.trim() }.distinct().take(8).toList()
        val dates = dateRegex.findAll(text).map { it.value.trim() }.distinct().take(8).toList()
        val emails = emailRegex.findAll(text).map { it.value.trim() }.distinct().take(8).toList()
        // "2026-10-08" and "12-03-2024" fit the phone pattern; a date is not a phone number (nor a reason for a "contact" tag).
        val phones = phoneNumbers(raw)
        val refs = referenceRegex.findAll(text).mapNotNull { it.groups[1]?.value?.trim() }.distinct().take(8).toList()
        val actionItems = extractActionItems(text)
        val summary = structuredSummary(text, kind, dates) ?: extractiveSummary(text, kind, amounts, dates)
        val tags = buildList {
            // Only tags that help find it again: every scan is a "document", and most have a date (F1020).
            if (kind != DocumentKind.GENERAL) add(kind.label.lowercase(Locale.ROOT))
            if (amounts.isNotEmpty()) add("financial")
        }.distinct()

        return DocumentInsights(kind, summary, amounts, dates, emails, phones, refs, actionItems, tags, totalRows(raw))
    }

    /**
     * Numbers to call. On a bill most long numbers are not (bill, card, policy, employee numbers), so one counts only when it is
     * written as a phone number is, or its own label says so; never when the label says it is something else (F1020).
     */
    private fun phoneNumbers(raw: String): List<String> = raw.lineSequence().flatMap { line ->
        phoneRegex.findAll(line.replace(PageRows.CELL_BREAK, " | ")).mapNotNull { match ->
            val number = match.value.trim()
            val digits = number.filter(Char::isDigit)
            if (digits.length !in 8..15 || dateRegex.find(number)?.value?.length == number.length) return@mapNotNull null
            // What stands just before it on its row: its label.
            val label = match.groupValues[0].let { line.replace(PageRows.CELL_BREAK, " | ").take(match.range.first) }.takeLast(40)
            val called = PHONE_LABEL.containsMatchIn(label)
            val other = OTHER_NUMBER_LABEL.containsMatchIn(label)
            val shaped = number.startsWith("+") || number.startsWith("(") || (digits.length == 10 && digits[0] in '6'..'9') ||
                (digits.length in 10..11 && number.any { it == '-' || it == ' ' || it == '(' } && (digits[0] == '0' || Regex("\\(?\\d{3}\\)?[ -]\\d{3}[ -]\\d{4}").matches(number))) ||
                (digits.startsWith("1800") && digits.length in 10..11)
            number.takeIf { called || (shaped && !other) }
        }
    }.distinct().take(8).toList()

    private val PHONE_LABEL = Regex("(?i)\\b(?:tel|telephone|phone|ph|mob|mobile|cell|call|contact|whatsapp|helpline|fax|care)\\b[^|]{0,14}[|:.\\s]*$")
    private val OTHER_NUMBER_LABEL = Regex("(?i)(?:\\b(?:no|nos|number|num|id|card|code|bill|invoice|receipt|order|ref|reference|reg|emp|employee|policy|claim|member|account|a/c|ac|ip|op|uhid|mrn|gstin|gst|pan|serial|sl|token|ticket|pnr|txn|transaction|utr)\\b|#)[^|]{0,8}[|:.#\\s]*$")

    /** Rows about what is to be paid, with their amount: "Net amount   12,450.00". A row of its own for each, never a bare number. */
    private fun totalRows(raw: String): List<String> = raw.lineSequence()
        .map { it.trim().replace(Regex("\\s+"), " ") }
        .filter { it.length in 6..120 && TOTAL_ROW.containsMatchIn(it) && !NOT_A_TOTAL.containsMatchIn(it) && MONEY.containsMatchIn(it) }
        .distinct().toList().takeLast(4).reversed()

    private val TOTAL_ROW = Regex("(?i)\\b(?:grand total|net (?:amount|amt|payable|total)|total|balance|amount (?:due|payable|paid)|payable|due)\\b")
    private val NOT_A_TOTAL = Regex("(?i)\\b(?:sub[ -]?total|due date|total (?:qty|quantity|items|pages|days))\\b")
    private val MONEY = Regex("(?i)(?:₹|rs\\.?|inr|\\$|€|£)\\s?\\d|\\d[\\d,]*\\.\\d{2}(?!\\d)|\\d{1,3}(?:,\\d{2,3})+")

    fun answer(question: String, raw: String): String {
        val text = normalize(raw)
        // Drop question words and filler so "What is the address?" matches on "address", not "the".
        val qTokens = tokens(question).asSequence().filter { it.length >= 3 && it !in STOPWORDS }.toSet()
        if (qTokens.isEmpty() || text.isBlank()) return AppStrings.get(R.string.assistant_ask_specific)

        // Intent shortcuts for natural on-device assistant queries
        if (qTokens.any { it in setOf("summary", "summarise", "overview") }) {
            return analyze(raw).summary.ifBlank { AppStrings.get(R.string.assistant_no_match) }
        }
        if (qTokens.any { it in setOf("total", "amount", "cost", "price", "due", "balance") }) {
            total(text)?.let { return "Total: $it" }
            totalRows(raw).let { rows -> if (rows.isNotEmpty()) return rows.joinToString("\n") }
        }
        if (qTokens.any { it in setOf("date", "dates") }) {
            // The date with its own label, not the whole row.
            val dated = raw.lineSequence().flatMap { line ->
                val cells = line.trim().split(PageRows.CELL_BREAK)
                cells.mapIndexedNotNull { i, cell ->
                    if (!dateRegex.containsMatchIn(cell)) null
                    else if (i > 0 && cell.count(Char::isLetter) < 3) cells[i - 1] + " " + cell else cell
                }
            }.map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.length <= 120 }.distinct().take(6).toList()
            if (dated.isNotEmpty()) return dated.joinToString("\n")
        }
        if (qTokens.any { it in setOf("action", "actions", "todo", "task", "tasks") }) {
            val actions = extractActionItems(text)
            return if (actions.isEmpty()) AppStrings.get(R.string.assistant_no_match) else actions.joinToString("\n• ", prefix = "• ")
        }

        val chunks = text.split(Regex("\\n{2,}|(?<=[.!?])\\s+"))
            .map(String::trim)
            .filter { it.length >= 12 }
            .take(300)

        val ranked = chunks.map { chunk ->
            val chunkTokens = tokens(chunk).toSet()
            // Whole-word overlap only; substring matching let "the" hit "there" and "other".
            chunk to qTokens.count { it in chunkTokens }
        }.filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(3)

        if (ranked.isEmpty()) return AppStrings.get(R.string.assistant_no_match)
        return ranked.joinToString("\n\n") { it.first }.take(1200)
    }

    private fun classify(lower: String): DocumentKind {
        // Match whole words so "mobile" does not hit "automobile" or "change" hit "exchange".
        // Boundaries are only enforced on sides where the term starts/ends with a letter or digit.
        fun hasTerm(term: String): Boolean {
            val t = term.trim()
            val head = if (t.first().isLetterOrDigit()) "(?<![\\p{L}\\p{N}])" else ""
            val tail = if (t.last().isLetterOrDigit()) "(?![\\p{L}\\p{N}])" else ""
            return Regex(head + Regex.escape(t) + tail).containsMatchIn(lower)
        }
        fun score(vararg terms: String) = terms.count { hasTerm(it) }
        // A business card is short and carries two ways to reach someone. One word such as "email" or "manager" on a
        // laptop screen or a menu is not enough, nor one number that looks like a phone in a certificate's misread text
        // (phone test, 2026-12-17), and the label offers "Add to contacts", so it must not misfire.
        val email = EMAIL.containsMatchIn(lower)
        val phone = PHONE.containsMatchIn(lower)
        val web = WEB.containsMatchIn(lower)
        val looksLikeCard = lower.length <= CARD_MAX_CHARS && listOf(email, phone, web).count { it } >= 2 && (email || phone)
        val scores = mapOf(
            DocumentKind.INVOICE to score("invoice", "gstin", "subtotal", "tax invoice", "amount due"),
            // One word such as "total" or "change" on a laptop screen named a photo "Receipt" (owner, 2026-12-18): a
            // receipt needs two of its words, or one beside an amount in rupees or another currency.
            DocumentKind.RECEIPT to score("receipt", "cash", "change", "total", "thank you").let { n ->
                if (n >= 2 || (n == 1 && CURRENCY_AMOUNT.containsMatchIn(lower))) n else 0
            },
            DocumentKind.CONTRACT to score("agreement", "contract", "party", "whereas", "terms and conditions", "signature"),
            DocumentKind.IDENTITY to score(
                "passport", "date of birth", "nationality", "identity", "aadhaar", "driving licence", "driver license",
                "dob", "d.o.b", "year of birth", "uidai", "permanent account number", "income tax department", "election commission"
            ),
            DocumentKind.BUSINESS_CARD to if (looksLikeCard) score("www.", "mobile", "email", "director", "manager", "linkedin") else 0,
            DocumentKind.LETTER to score("dear ", "sincerely", "regards", "subject:"),
            DocumentKind.NOTES to score("notes", "todo", "to do", "agenda", "minutes")
        )
        return scores.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.key ?: DocumentKind.GENERAL
    }

    /**
     * The business or person a document comes from: the first line near the top that reads like a name (mostly
     * letters), skipping headings such as "Tax Invoice", the kind word itself, and contact details.
     */
    fun issuer(text: String, kindLabel: String? = null): String? = text.lineSequence()
        .map { it.replace(Regex("\\s+"), " ").trim() }
        .filter { it.length in 3..80 }
        .take(10)
        .firstOrNull { line ->
            val l = line.lowercase(Locale.ROOT)
            val letters = line.count { it.isLetter() }
            val digits = line.count { it.isDigit() }
            letters >= 3 && digits * 3 <= letters &&
                '@' !in line && "www." !in l && "http" !in l &&
                !FIELD_LABEL.containsMatchIn(line) &&
                (kindLabel == null || kindLabel.lowercase(Locale.ROOT) !in l) &&
                GENERIC_HEADINGS.none { l == it || l.startsWith("$it ") || l.startsWith("$it:") }
        }
        ?.trim()?.trim(':', '-', '–', '|', '.', ',')?.trim()

    /**
     * The amount on the "Total" / "Amount due" / "Balance due" line (the last one, so a grand total wins), never a
     * subtotal, a single item, or a total of something else (tax, savings, quantity). Read by [ReceiptParser], so the
     * saved sheet and the expense list never disagree about one receipt; null when there is no such line.
     */
    fun total(text: String): String? = text.lineSequence()
        .mapNotNull { ReceiptParser.amountText(it, totalWords) }
        .lastOrNull()

    private val totalWords = Regex("(?i)\\b(?:grand\\s+)?total\\b|\\bamount\\s+due\\b|\\bbalance\\s+due\\b")

    /**
     * W4-D: up to [max] names to offer for a document under the name field, best first, each a plain string built only from
     * what the text says (the kind, who it is from, its number or date, its total): "Receipt · Blue Bottle Coffee · 12 Dec",
     * "Invoice INV-2041", "Letter from Priya Raman". Identity documents get their type only, never a name or number, as in
     * the automatic title; so does anything scanned as an ID card ([mode]). Empty when the text says too little.
     * Kind words and month names stay English, as the automatic titles do. Dates in the current year leave out the year.
     */
    fun nameSuggestions(
        raw: String, today: CalendarDate = CalendarDate.today(), max: Int = 3, mode: ScanMode = ScanMode.DOCUMENT
    ): List<String> {
        val text = normalize(raw.take(SUGGESTION_TEXT_CHARS))
        if (text.isBlank()) return emptyList()
        val insights = analyze(text)
        val kind = insights.kind
        // Whatever can be read off an ID card is its holder's, so the name says the type and nothing else.
        if (mode == ScanMode.ID_CARD || IdentityText.isIdentity(text, kind)) return listOf(IdentityText.typeName(text, " · "))
        // With a birth date on the page there is no telling which date it is: a file name never carries one.
        val birthDate = IdentityText.namesABirthDate(text)
        val firstDate = TextDates.find(text, TextDates.monthFirst(raw)).map { it.date }.firstOrNull { it.year >= 2000 && it <= today.plusDays(366) }
        fun day(date: CalendarDate?) = date?.takeUnless { birthDate }?.format(if (date.year == today.year) "d MMM" else "d MMM yyyy", Locale.ENGLISH)
        val out = LinkedHashSet<String>()
        fun add(vararg parts: String?) {
            val title = parts.filterNotNull().filter { it.isNotBlank() }.joinToString(" · ").trim()
            if (title.length in 3..SUGGESTION_MAX_CHARS) out += title
        }
        when (kind) {
            DocumentKind.RECEIPT -> {
                val f = ReceiptParser.parse(text, today)
                val shop = f.merchant?.let(::shortName)
                if (shop != null) {
                    add("Receipt", shop, day(f.date ?: firstDate))
                    add("Receipt", shop, f.totalText)
                    add("Receipt", day(f.date ?: firstDate))
                } else {
                    add("Receipt", f.totalText, day(f.date ?: firstDate))
                    add("Receipt", day(f.date ?: firstDate))
                }
            }
            DocumentKind.INVOICE -> {
                val number = invoiceNumber(text)
                val from = (ReceiptParser.parse(text, today).merchant ?: issuer(text, kind.label))?.let(::shortName)
                if (number != null) out += "Invoice $number"
                add("Invoice", from, day(firstDate))
                add("Invoice", from, total(text))
                if (number != null && from != null) add("Invoice $number", from)
            }
            DocumentKind.LETTER -> {
                val from = (signatory(text) ?: issuer(text, kind.label))?.let(::shortName)
                if (from != null) out += "Letter from $from"
                letterSubject(text)?.let { add("Letter", it) }
                add("Letter", day(firstDate))
            }
            DocumentKind.CONTRACT -> {
                add("Contract", day(firstDate))
                add("Contract", issuer(text, kind.label)?.let(::shortName))
            }
            DocumentKind.IDENTITY -> Unit // Returned above.
            DocumentKind.BUSINESS_CARD -> add("Business card", issuer(text, kind.label)?.let(::shortName))
            DocumentKind.NOTES -> {
                add("Notes", day(firstDate))
                add("Notes", firstHeading(text))
            }
            DocumentKind.GENERAL -> {
                firstHeading(text)?.let { out += it }
                add("Document", day(firstDate))
            }
        }
        return out.filterNot { it.isBlank() }.take(max)
    }

    /** A long name cut at a word, so a suggestion stays readable and within the length limit instead of being dropped. */
    private fun shortName(name: String): String {
        if (name.length <= SUGGESTION_NAME_CHARS) return name
        val cut = name.take(SUGGESTION_NAME_CHARS)
        return cut.substringBeforeLast(' ', cut).trim(',', '.', '-', '&', ' ').ifBlank { cut }
    }

    private fun invoiceNumber(text: String): String? = INVOICE_NUMBER.findAll(text)
        .map { it.groupValues[1].trim('-', '/', '_', ':', '.') }
        .firstOrNull { it.length in 3..24 && it.any(Char::isDigit) && TextDates.find(it).none { d -> d.end - d.start == it.length } }

    private fun letterSubject(text: String): String? = text.lineSequence()
        .map { it.replace(Regex("\\s+"), " ").trim() }
        .firstNotNullOfOrNull { Regex("(?i)^(?:subject|sub|re)\\s*[:-]\\s*(.+)").find(it)?.groupValues?.get(1)?.trim('.', ' ') }
        ?.takeIf { it.length >= 3 }?.take(SUGGESTION_SUBJECT_CHARS)

    /** The name under "Sincerely," / "Regards," at the end of a letter. */
    private fun signatory(text: String): String? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val i = lines.indexOfLast { Regex("(?i)^(?:sincerely|yours (?:sincerely|faithfully|truly)|(?:best |kind |warm )?regards|thanks|thank you)[ ,.!]*$").matches(it) }
        val name = lines.getOrNull(i + 1)?.takeIf { i >= 0 }?.trim(',', '.', ' ') ?: return null
        val letters = name.count { it.isLetter() }
        return name.takeIf { name.length in 3..40 && letters >= 3 && name.none { c -> c.isDigit() } && '@' !in name }
    }

    /** The first line that reads like a heading: mostly letters, not a label such as "Date". */
    private fun firstHeading(text: String): String? = text.lineSequence()
        .map { it.replace(Regex("\\s+"), " ").trim().trim(':', '-', '–', '|', '.', ',', '*', '#').trim() }
        .take(8)
        .firstOrNull { line ->
            val letters = line.count { it.isLetter() }
            line.length in 4..SUGGESTION_SUBJECT_CHARS && letters >= 4 && line.count { it.isDigit() } * 3 <= letters && '@' !in line &&
                GENERIC_HEADINGS.none { line.lowercase(Locale.ROOT) == it }
        }

    /** "Receipt from Blue Bottle Coffee · Total $8.37 · 03/10/2026" for receipts and invoices; null otherwise. */
    private fun structuredSummary(text: String, kind: DocumentKind, dates: List<String>): String? {
        if (kind != DocumentKind.RECEIPT && kind != DocumentKind.INVOICE) return null
        val from = issuer(text, kind.label)
        val total = total(text)
        if (from == null && total == null) return null
        return listOfNotNull(
            if (from != null) "${kind.label} from $from" else kind.label,
            total?.let { "Total $it" },
            dates.firstOrNull()
        ).joinToString(" · ")
    }

    private fun extractActionItems(text: String): List<String> {
        // Whole words, in a line that says something: "design " is not "sign ", and "Pay mode : Card" is no task.
        val marker = Regex("(?i)\\b(?:please|must|needs? to|required to|action:|action item|follow[ -]up|deadline|due by|submit|send|call|review|approve|pay|sign)\\b")
        return text.lineSequence()
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.length in 8..220 }
            .filter { line -> marker.containsMatchIn(line) && line.split(' ').count { w -> w.count(Char::isLetter) > 1 } >= 4 }
            .distinct()
            .take(6)
            .toList()
    }

    private fun extractiveSummary(text: String, kind: DocumentKind, amounts: List<String>, dates: List<String>): String {
        // Only lines that are writing: labels, numbers and scraps joined together made a summary nobody could read (F1020).
        fun isWriting(line: String): Boolean {
            val words = line.split(' ')
            return words.count { it.count(Char::isLetter) >= 2 } >= 5 && line.count { it.isLetter() || it == ' ' } * 5 >= line.length * 4 && " : " !in line
        }
        val lines = text.lineSequence()
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.length in 15..220 && isWriting(it) }
            .distinct()
            .take(40)
            .toList()

        val best = lines.sortedByDescending { line ->
            val lower = line.lowercase(Locale.ROOT)
            var score = min(line.length, 120) / 30
            if (kind != DocumentKind.GENERAL && lower.contains(kind.label.substringBefore(' ').lowercase(Locale.ROOT))) score += 4
            if (amounts.any { line.contains(it) }) score += 3
            if (dates.any { line.contains(it) }) score += 2
            score
        }.take(3)

        // In the order of the page, whichever was the better line.
        return lines.filter { it in best }.joinToString(" ").take(520)
    }

    private fun normalize(value: String) = value.replace('\u0000', ' ').replace(Regex("[ \\t]+"), " ").trim()

    private fun tokens(value: String) = value.lowercase(Locale.ROOT)
        .split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { it.isNotBlank() }

    private const val SUGGESTION_TEXT_CHARS = 20_000
    private const val SUGGESTION_MAX_CHARS = 72
    private const val SUGGESTION_SUBJECT_CHARS = 48
    private const val SUGGESTION_NAME_CHARS = 32
    private val INVOICE_NUMBER = Regex("(?i)\\b(?:tax[ \\t]+)?(?:invoice|inv|bill)[ \\t]*(?:no\\.?|number|num|#)?[ \\t]*[:#.-]?[ \\t]*([A-Z0-9][A-Z0-9/_-]*)")

    /** Longest text still read as a business card. */
    private const val CARD_MAX_CHARS = 700
    private val CURRENCY_AMOUNT = Regex("(₹|rs\\.?|inr|\\$|€|£)\\s?\\d")
    private val EMAIL = Regex("[\\w.+-]+@[\\w-]+\\.[\\w.-]+")
    /** A website outside an email address: "www." or a scheme. */
    private val WEB = Regex("(?<![@\\w.])(?:https?://|www\\.)[\\w-]+\\.[\\w.-]+")

    /** A phone-like number: groups of at least two digits, so a keyboard's row of single digits does not count. */
    private val PHONE = Regex("(?<!\\d)(?:\\+\\d{1,3}[\\s-]?)?\\(?\\d{2,5}\\)?[\\s-]?\\d{3,5}[\\s-]?\\d{3,5}(?!\\d)")

    /** "Admission No : 42", "Patient Name", "Bill Date": what a form asks, not who it is from. */
    private val FIELD_LABEL = Regex("(?i)\\s:\\s|:$|\\b(?:no|number|date|id|name|age|sex|address|code)\\.?$|\\bno\\.?\\s*[:\\d]")

    private val GENERIC_HEADINGS = listOf(
        "tax invoice", "invoice", "receipt", "cash receipt", "bill", "bill to", "ship to", "sold to", "original",
        "duplicate", "customer copy", "merchant copy", "welcome", "thank you", "date", "time", "total", "subtotal",
        "dear", "to", "from", "agreement", "contract", "notes", "agenda", "minutes", "statement", "page"
    )

    private val STOPWORDS = setOf(
        "the", "and", "for", "are", "was", "were", "what", "when", "where", "which", "who", "whom", "why",
        "how", "this", "that", "these", "those", "with", "from", "does", "did", "has", "have", "had", "can",
        "could", "should", "would", "will", "shall", "about", "into", "onto", "any", "all", "you", "your",
        "there", "their", "them", "they", "its", "our", "out", "please", "tell", "show", "give", "find", "much", "many"
    )
}
