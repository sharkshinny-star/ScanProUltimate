package com.example.scanpro.intelligence

import com.example.scanpro.model.ScanMode
import java.util.Locale

/** The fields of a business card, each taken word for word from the recognised text. */
data class BusinessCard(
    val name: String? = null,
    val jobTitle: String? = null,
    val company: String? = null,
    val phones: List<String> = emptyList(),
    val emails: List<String> = emptyList(),
    val website: String? = null,
    val address: String? = null
) {
    /**
     * Worth offering "Add to contacts": it must carry a way to reach someone. A capitalised two-word line is not enough,
     * because it also matches "MacBook Air", a product name or a heading.
     */
    val isUseful: Boolean get() = phones.isNotEmpty() || emails.isNotEmpty()
}

/**
 * Splits business-card text into contact fields with simple, predictable rules: contact details by pattern,
 * then the remaining lines by what they look like (a job title, a company, a person's name, an address).
 */
object BusinessCardParser {
    private val emailRegex = Regex("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", RegexOption.IGNORE_CASE)
    private val phoneRegex = Regex("(?<![\\d])\\+?\\(?\\d[\\d ()./-]{6,}\\d(?![\\d])")
    private val webRegex = Regex("(?i)\\b(?:https?://)?(?:www\\.)?[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.(?:com|in|net|org|io|co|biz|info|ai|app|dev|uk|us|de|ae|sg|au|ca)(?:/[^\\s]*)?\\b")
    // A label is a whole word followed by ":" or "." ("Mob:", "Tel.") or by a space and then a number; a single
    // letter only counts with ":" or "." ("M: …"). Otherwise, "Mark Taylor" would lose its "M".
    private val labelRegex = Regex(
        "(?i)^(?:(?:tel|ph|phone|mob|mobile|cell|fax|off|office|email|e-mail|web|website)\\b\\s*(?:[.:]\\s*|(?=[+(\\d]))|[mtewpf]\\s*[.:]\\s*)"
    )

    private val titleWords = listOf(
        "director", "manager", "ceo", "cto", "cfo", "coo", "founder", "co-founder", "engineer", "consultant", "president",
        "officer", "head", "lead", "designer", "developer", "sales", "marketing", "partner", "executive", "analyst",
        "advocate", "architect", "specialist", "associate", "proprietor", "owner", "chairman", "principal", "vp",
        "vice president", "accountant", "doctor", "md", "gm", "representative", "coordinator", "administrator"
    )
    private val companyWords = listOf(
        "ltd", "limited", "pvt", "private", "inc", "llc", "llp", "gmbh", "corp", "corporation", "company", "co.",
        "technologies", "technology", "solutions", "studio", "group", "labs", "services", "industries", "enterprises",
        "consulting", "systems", "associates", "traders", "agency", "bank", "hospital", "clinic", "university", "pharma"
    )
    private val addressWords = listOf(
        "street", "st.", "road", "rd", "avenue", "ave", "floor", "suite", "nagar", "sector", "block", "lane", "plot",
        "building", "bldg", "tower", "colony", "marg", "highway", "city", "district", "pin", "zip", "po box", "layout", "main"
    )

    /** One pattern per word list, built once: a pattern per word per line cost about 135,000 compilations for a long document. */
    private fun wordsPattern(words: List<String>) =
        Regex("(?<![a-z])(?:" + words.joinToString("|") { Regex.escape(it) } + ")(?![a-z])")
    private val titlePattern by lazy { wordsPattern(titleWords) }
    private val companyPattern by lazy { wordsPattern(companyWords) }
    private val addressPattern by lazy { wordsPattern(addressWords) }
    private val spaces = Regex("\\s+")
    private val postcode = Regex("\\b\\d{5,6}\\b")
    /** A date (03/10/2026, 2026-10-08) or an amount with two decimals (8.37): never a phone number on its own. */
    private val dateOrAmountToken = Regex("""\d{1,2}[/.-]\d{1,2}[/.-]\d{2,4}|\d{4}[/.-]\d{1,2}[/.-]\d{1,2}|\d+[.,]\d{2}""")

    /** Receipts gave "8.37 03/10/2026" as a phone number, so they offered "Add to contacts" instead of the total. */
    private fun looksLikeDateOrAmount(candidate: String) =
        candidate.split(' ').any { dateOrAmountToken.matches(it.trim('(', ')')) }

    fun parse(text: String): BusinessCard {
        val lines = text.lineSequence().map { it.replace(spaces, " ").trim() }.filter { it.length >= 2 }.toList()
        val emails = emailRegex.findAll(text).map { it.value }.distinct().toList()
        val phones = lines.flatMap { line ->
            phoneRegex.findAll(line).map { it.value.trim() }
                .filter { it.count(Char::isDigit) in 8..15 && !looksLikeDateOrAmount(it) }.toList()
        }.distinct()
        val website = lines.asSequence()
            .filter { '@' !in it }
            .firstNotNullOfOrNull { webRegex.find(it)?.value }

        // Drop contact-detail lines; a phone line may carry a short label ("Mob:") but no other words.
        val rest = lines.filterNot { line ->
            val labelLength = labelRegex.find(line)?.value?.length ?: 0
            '@' in line || (website != null && website in line) ||
                (phones.any { it in line } && line.count(Char::isLetter) <= labelLength + 6)
        }.map { it.replace(labelRegex, "").trim() }.filter { it.count(Char::isLetter) >= 2 }

        fun lower(s: String) = s.lowercase(Locale.ROOT)
        fun hasWord(line: String, words: Regex) = words.containsMatchIn(lower(line))

        val jobTitle = rest.firstOrNull { hasWord(it, titlePattern) && !hasWord(it, companyPattern) }
        val company = rest.firstOrNull { it != jobTitle && hasWord(it, companyPattern) }
            // "https://www.acme.com" names Acme, not "Https://www": drop the scheme before the host prefix.
            ?: (emails.firstOrNull()?.substringAfter('@') ?: website?.substringAfter("://")?.removePrefix("www."))
                ?.substringBefore('.')
                ?.takeIf { it.length >= 3 && it !in GENERIC_MAIL_DOMAINS }
                ?.replaceFirstChar { it.titlecase(Locale.ROOT) }
        val addressLines = rest.filter { line ->
            line != jobTitle && line != company &&
                (hasWord(line, addressPattern) || postcode.containsMatchIn(line)) && line.any(Char::isDigit)
        }.take(2)
        val name = rest.firstOrNull { line ->
            val words = line.split(' ')
            line != jobTitle && line != company && line !in addressLines &&
                words.size in 2..4 && line.none(Char::isDigit) &&
                words.all { w -> w.firstOrNull()?.isUpperCase() == true && w.all { it.isLetter() || it == '.' || it == '-' || it == '\'' } } &&
                !hasWord(line, companyPattern) && !hasWord(line, titlePattern)
        }

        return BusinessCard(
            name = name,
            jobTitle = jobTitle,
            company = company,
            phones = phones,
            emails = emails,
            website = website,
            address = addressLines.takeIf { it.isNotEmpty() }?.joinToString(", ")
        )
    }

    /**
     * Whether a scan whose text gave [card] is a business card, so "Business card · Add to contacts" may be offered.
     * The text alone is not enough (phone test, 2026-12-17: a full-page income certificate, its text read with errors,
     * was offered as a business card because one number looked like a phone): the scan must be shaped like a card
     * ([pageAspect], the long side over the short side of its first page as cropped, from [CARD_ASPECT_MIN] to
     * [CARD_ASPECT_MAX]; A4 is 1.41) or scanned in ID card mode, have at most [CARD_MAX_PAGES] pages (a card's two
     * sides) and little text ([CARD_MAX_CHARS], [CARD_MAX_LINES]), and carry two ways to reach someone: a phone and an
     * email or website, or an email and a website.
     */
    fun isCardScan(card: BusinessCard, text: String, pages: Int, pageAspect: Float?, scanMode: ScanMode): Boolean {
        if (pages !in 1..CARD_MAX_PAGES) return false
        val shapedLikeCard = scanMode == ScanMode.ID_CARD || (pageAspect != null && pageAspect in CARD_ASPECT_MIN..CARD_ASPECT_MAX)
        if (!shapedLikeCard) return false
        val trimmed = text.trim()
        if (trimmed.length > CARD_MAX_CHARS || trimmed.lineSequence().count { it.isNotBlank() } > CARD_MAX_LINES) return false
        val reach = listOf(card.phones.isNotEmpty(), card.emails.isNotEmpty(), card.website != null).count { it }
        return reach >= 2 && (card.phones.isNotEmpty() || card.emails.isNotEmpty())
    }

    /** Long side over short side of a [width] × [height] page; null when either is unknown. */
    fun aspectOf(width: Int, height: Int): Float? =
        if (width <= 0 || height <= 0) null else maxOf(width, height).toFloat() / minOf(width, height)

    /** Cards run from 1.55 (85 × 55 mm) and 1.59 (ID-1, 85.6 × 54) to 1.75 (US, 3.5 × 2 in); a loose crop adds a little. */
    const val CARD_ASPECT_MIN = 1.45f
    const val CARD_ASPECT_MAX = 1.95f
    const val CARD_MAX_PAGES = 2
    /** The same as [DocumentIntelligenceEngine]'s longest card text. */
    const val CARD_MAX_CHARS = 700
    const val CARD_MAX_LINES = 20

    private val GENERIC_MAIL_DOMAINS = setOf("gmail", "yahoo", "outlook", "hotmail", "icloud", "proton", "protonmail", "rediffmail", "live", "aol")
}
