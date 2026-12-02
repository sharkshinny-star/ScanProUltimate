package com.example.scanpro.intelligence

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

    private val GENERIC_MAIL_DOMAINS = setOf("gmail", "yahoo", "outlook", "hotmail", "icloud", "proton", "protonmail", "rediffmail", "live", "aol")
}
