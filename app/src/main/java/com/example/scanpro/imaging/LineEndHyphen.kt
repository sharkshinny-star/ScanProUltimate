package com.example.scanpro.imaging

/**
 * How the text of a line that ends with a hyphen goes on in the next line (F882). A hyphen there either only splits a word
 * ("exam-", "ple") or belongs to it ("well-", "known"), and a PDF does not say which. Taking the wrong one changed the
 * user's words: an edited paragraph was saved with "wellknown", "Smith- Jones" and "10- 12".
 *
 * [page]: the page's own text, which settles it when the word is there a second time, not at a line's end.
 */
internal class LineEndHyphen(page: Sequence<String> = emptySequence()) {
    enum class Join {
        /** The hyphen only split the word: taken out, nothing between the parts. */
        SPLIT_WORD,
        /** The hyphen is part of the word, or the script has no spaces between its words: kept as it is, nothing between the parts. */
        COMPOUND,
        /** Two words: a space between them. */
        SPACE
    }

    private val words: Set<String> by lazy {
        page.flatMap { text -> WORD.findAll(text.trim().removeSuffix("-").lowercase()).map { it.value } }.toHashSet()
    }

    /** What goes between [above], a line's text, and [below], the next line's. */
    fun between(above: String, below: String): Join {
        val end = above.lastOrNull()
        val before = above.getOrNull(above.length - 2)
        val next = below.firstOrNull()
        // Chinese, Japanese or Thai: a line ends anywhere, and a space there was not in the text (F985).
        if (end != null && next != null && unspaced(end) && unspaced(next)) return Join.COMPOUND
        if (next == null || before == null || !before.isLetterOrDigit() || !next.isLetterOrDigit()) return Join.SPACE
        if (end == SOFT) return Join.SPLIT_WORD
        if (end != '-') return Join.SPACE
        val first = above.dropLast(1).takeLastWhile(::ofWord)
        val second = below.takeWhile(::ofWord).trimEnd('-', '\'', '’')
        // "pre-" and "and post-war": the hyphen waits for a word that comes later.
        if (second in LINKS) return Join.SPACE
        // Numbers ("10-", "12"), names ("Smith-", "Jones") and capitals are never taken apart by a program that splits words.
        if (!before.isLetter() || !next.isLowerCase()) return if (known(first + second) && !known("$first-$second")) Join.SPLIT_WORD else Join.COMPOUND
        return if (belongs(first, second)) Join.COMPOUND else Join.SPLIT_WORD
    }

    private fun known(word: String) = word.lowercase() in words

    private fun belongs(first: String, second: String): Boolean {
        if (known("$first-$second")) return true
        if (known(first + second)) return false
        // One letter ("e-mail", "x-ray") or an abbreviation ("PDF-based") is never the start of a word that was split.
        val start = first.substringAfterLast('-')
        if (start.length == 1 || start.length <= 6 && start.all { it.isUpperCase() }) return true
        // "up-to-" and "date", "state-" and "of-the-art": split at one of the word's own hyphens.
        if ('-' in first && start.lowercase() in SMALL || '-' in second && second.substringBefore('-').lowercase() in SMALL) return true
        val a = start.lowercase()
        val b = second.substringBefore('-').lowercase()
        return when {
            b.length < 2 || ENDINGS.any { b == it } -> false
            a in ANY_WORD -> NOT_AFTER[a].orEmpty().none { b.startsWith(it) }
            a in NUMBERS -> b in NUMBERS || b in COUNTED
            b in MAKERS -> a.length >= 3 && a !in PREFIXES
            else -> b in PAIRS[a].orEmpty()
        }
    }

    companion object {
        /** A soft hyphen: only ever there to split a word. */
        const val SOFT = '\u00AD'
        /** Scripts written without spaces between the words. */
        private val UNSPACED = setOf(
            Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.BOPOMOFO,
            Character.UnicodeScript.THAI, Character.UnicodeScript.LAO, Character.UnicodeScript.KHMER, Character.UnicodeScript.MYANMAR
        )
        /** True for a letter of one of them, for their punctuation and for full-width signs; half of a rare ideograph too. */
        private fun unspaced(c: Char) = c in '\u3000'..'\u303F' || c in '\uFF01'..'\uFF9F' || c in '\uD840'..'\uD8BF' || Character.UnicodeScript.of(c.code) in UNSPACED
        private val WORD = Regex("[\\p{L}\\p{N}'’]+(?:-[\\p{L}\\p{N}'’]+)*")
        private fun ofWord(c: Char) = c.isLetterOrDigit() || c == '-' || c == '\'' || c == '’'

        private fun list(text: String) = text.split(' ').toHashSet()
        private val LINKS = list("and or nor und oder et ou y e")
        private val SMALL = list("to of the and in on up by for a an or off out down at as is it do")
        /** Endings of ordinary words, also after a word that often starts a compound: "self-ish", "high-er". */
        private val ENDINGS = list("ness er ers est ish less ly ed ing ings age ages en ened ening")
        /** With these the hyphen stays before any word but the ones in [NOT_AFTER]. */
        private val ANY_WORD = list("well self non user high low")
        private val NOT_AFTER = mapOf(
            "well" to listOf("ington"), "self" to listOf("hood"), "user" to listOf("name"),
            "non" to listOf("sens", "chalan", "descript", "pluss", "entit", "etheless"),
            "high" to listOf("light", "way", "land", "chair", "brow", "jack"), "low" to listOf("land", "life", "ered", "ering")
        )
        private val NUMBERS = list("one two three four five six seven eight nine ten eleven twelve twenty thirty forty fifty sixty seventy eighty ninety")
        private val COUNTED = list("year years day week month hour minute way storey story bedroom person page part step digit star piece third thirds quarter quarters dimensional sided time")
        /** Second words that make a compound of nearly any word before them: "paper-based", "family-friendly". */
        private val MAKERS = list("based friendly related oriented driven specific sized shaped consuming owned funded")
        private val PREFIXES = list("over under out down up un dis mis re inter super trans cor")
        private val PAIRS: Map<String, Set<String>> = listOf(
            "long short medium near" to "term range lived standing haul distance lasting run",
            "full part half" to "time timer size sized scale day length year yearly hour price term empty open finished dozen",
            "real" to "time life world estate",
            "first second third" to "class hand party time year floor person quarter generation degree rate half",
            "year month week day" to "old long end round",
            "good best better top poor middle world" to "quality level looking selling known class performing",
            "mid" to "term year range size sized century week season",
            "cross" to "section sections border platform reference references country check functional cultural",
            "vice" to "president presidents chancellor chairman chair principal captain",
            "ex" to "husband wife president minister employee employees serviceman servicemen partner",
            "co" to "founder founders author authors owner owners worker workers",
            "pre" to "existing owned approved war tax booked loaded",
            "post" to "war graduate mortem tax sale sales",
            "anti" to "social war inflammatory clockwise corruption fraud slip glare ageing aging terrorism",
            "multi" to "purpose storey level million year user page use colour day",
            "in on off" to "site house person depth app store screen demand street season peak",
            "follow check sign log drop pick warm built plug set back start make clean line mix" to "up ups in ins",
            "drop one trade pay kick" to "off offs", "opt" to "out in", "add hands clip" to "on ons", "drop top" to "down",
            "time cost energy labour labor water heat fire" to "saving efficient effective intensive resistant",
            "mother father son daughter brother sister" to "in",
            "decision problem policy" to "making maker makers solving",
            "air hand" to "conditioned conditioning conditioner tight held written"
        ).flatMap { (starts, ends) -> starts.split(' ').map { it to ends.split(' ') } }.groupBy({ it.first }, { it.second }).mapValues { (_, ends) -> ends.flatten().toHashSet() }
    }
}
