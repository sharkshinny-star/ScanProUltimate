package com.example.scanpro.intelligence

import java.text.BreakIterator
import java.util.Locale

/**
 * What goes to the on-device translator and what must not. The models work on one sentence at a time: a whole page given
 * at once came back with lines run together, program code "translated" and numbers lost (the owner's report of
 * 2026-12-22). So text is cut into sentences; code, numbers, IDs, addresses and formulas stay as they are; and a
 * sentence whose numbers did not survive is translated again round them. Pure, so it is tested on the JVM.
 */
object TranslationRules {
    /** Kept exactly, always: web and e-mail addresses, and roman numerals ("Unit IV", "Year I" at the end, "I-II"). */
    private val FIXED = Regex(
        "(?:https?://|www\\.)\\S+|[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+|\\b(?=[IVXLC]{2,}\\b)(?:XC|XL|L?X{0,3})(?:IX|IV|V?I{0,3})\\b|\\bI\\b(?=\\s*$|\\s*[-–/&]\\s*[IVX]+\\b)"
    )

    /** Must still be there after translation: numbers, amounts, dates, and IDs that mix letters and digits. */
    private val EXACT = Regex("\\b(?=[\\p{L}\\d-]*\\d)[\\p{L}\\d]+(?:[-/.,:][\\p{L}\\d]+)*")

    private val CODE_START = Regex(
        "^\\s*(?:#\\s*(?:include|define|ifn?def|endif)\\b|//|/\\*|<\\?|</?[a-zA-Z][\\w-]*[ >/]|(?:public|private|protected|static|final|package|import|using|def|elif|return|void|const|var|let|val|fun)\\s+\\S*[\\w.<(\\[*;{=]+.*[;{(:=]|(?:int|float|double|char|long|short|bool|boolean|String)\\s+[\\w*]+\\s*[=;,(\\[]|(?:for|while|if|switch|printf|scanf|cout|cin|System\\.out)\\s*[(.<])"
    )

    /** Whether [text] is program code: it starts like code, or is full of the signs prose does not use. */
    fun isCode(text: String): Boolean {
        val plain = FIXED.replace(text, "").trim()
        if (plain.isEmpty()) return false
        if (CODE_START.containsMatchIn(plain) && plain.any { it in "(){};<>=\"" }) return true
        val signs = plain.count { it in "{}();=<>[]#\\|*+%_" }
        val strong = plain.contains(";") && plain.any { it in "(){}=" } || plain.contains("{") || plain.contains("==") || plain.contains("()")
        return strong && signs >= 3 && signs.toDouble() / plain.length >= 0.07
    }

    /** Whether there are words to translate: not code, a number, a formula, an ID, a lone letter or a short abbreviation. */
    fun hasWords(text: String): Boolean {
        val bare = EXACT.replace(FIXED.replace(text, " "), " ")
        val words = bare.split(Regex("[^\\p{L}\\p{M}]+")).filter { it.isNotEmpty() }
        val real = words.filter { w -> w.length >= 2 || w.any { Character.isIdeographic(it.code) } }
        if (real.isEmpty() || isCode(text)) return false
        // "CSE", "HTML": an abbreviation alone reads the same in every language.
        if (real.size == 1 && words.size == 1 && real[0].length <= 5 && real[0].all { it.isUpperCase() }) return false
        val visible = text.count { !it.isWhitespace() }
        return real.sumOf { it.length } >= visible * 0.35
    }

    /** [text] in sentences that join back to it exactly, each at most [max] characters. */
    fun sentences(text: String, locale: Locale, max: Int = MAX_SENTENCE): List<String> {
        val cutter = BreakIterator.getSentenceInstance(locale).apply { setText(text) }
        val found = ArrayList<String>()
        var from = cutter.first()
        var to = cutter.next()
        while (to != BreakIterator.DONE) {
            found += TranslationEngine.chunkAtBoundaries(text.substring(from, to), max)
            from = to
            to = cutter.next()
        }
        return found
    }

    /**
     * One paragraph translated by [translate], which gets one clean sentence at a time. Line breaks inside a paragraph
     * are only where the page was narrow: they become spaces.
     */
    suspend fun paragraph(text: String, locale: Locale, translate: suspend (String) -> String): String {
        if (!hasWords(text)) return text
        val oneLine = text.replace(Regex("[ \\t\\u00A0]*[\\r\\n]+[ \\t\\u00A0]*"), " ")
        val out = StringBuilder()
        for (sentence in sentences(oneLine, locale)) {
            val lead = sentence.takeWhile { it.isWhitespace() }
            val tail = if (lead.length == sentence.length) "" else sentence.takeLastWhile { it.isWhitespace() }
            val core = sentence.trim()
            out.append(lead).append(if (hasWords(core)) sentence(core, translate) else core).append(tail)
        }
        return out.toString()
    }

    /**
     * Lines read together (a page's plain text): lines that look like code, a list or a table keep their own line; the
     * others are joined into sentences.
     */
    suspend fun block(text: String, session: TranslationSession): String {
        val lines = text.lines()
        val longest = lines.maxOf { it.length }
        val out = ArrayList<String>()
        val open = StringBuilder()
        suspend fun flush() {
            if (open.isNotEmpty()) out += session.paragraph(open.toString())
            open.setLength(0)
        }
        for (line in lines) {
            val own = isCode(line) || !hasWords(line)
            if (own) { flush(); out += line; continue }
            if (LIST_START.containsMatchIn(line)) flush()
            if (open.isNotEmpty()) open.append(' ')
            open.append(line.trim())
            // A line well short of the others ends its paragraph.
            if (line.length < longest * 0.7) flush()
        }
        flush()
        return out.joinToString("\n")
    }

    private val LIST_START = Regex("^\\s*(?:[•●▪◦*–-]|\\(?[\\dA-Za-z]{1,3}[.)])\\s")

    private suspend fun sentence(core: String, translate: suspend (String) -> String): String {
        if (FIXED.containsMatchIn(core)) return around(core, FIXED) { part -> if (hasWords(part)) checked(part, translate) else part }
        return checked(core, translate)
    }

    private suspend fun checked(text: String, translate: suspend (String) -> String): String {
        val given = calm(text)
        val said = translate(given).trim()
        if (said.isEmpty()) return text
        val plain = asciiDigits(said)
        val lost = EXACT.findAll(given).any { it.value !in plain }
        return if (!lost) said else around(text, EXACT) { part -> if (hasWords(part)) translate(calm(part)).trim().ifEmpty { part } else part }
    }

    /** [text] with the matches of [keep] untouched and [work] done on what is between them; spaces stay where they were. */
    private suspend fun around(text: String, keep: Regex, work: suspend (String) -> String): String {
        val out = StringBuilder()
        suspend fun between(part: String) {
            val core = part.trim()
            if (core.isEmpty()) { out.append(part); return }
            out.append(part.takeWhile { it.isWhitespace() }).append(work(core)).append(part.takeLastWhile { it.isWhitespace() })
        }
        var at = 0
        for (match in keep.findAll(text)) {
            between(text.substring(at, match.range.first))
            out.append(match.value)
            at = match.range.last + 1
        }
        between(text.substring(at))
        return out.toString()
    }

    /** A heading in capitals is read better in small letters: "COMPUTER SCIENCE" → "Computer science". */
    private fun calm(text: String): String {
        val letters = text.filter { it.isLetter() }
        val words = text.split(' ').count { w -> w.any { it.isLetter() } }
        val shouting = letters.length >= 6 && letters.all { it.isUpperCase() } && (words > 1 || letters.length > 5)
        return if (shouting) text.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) } else text
    }

    private fun asciiDigits(text: String): String = buildString(text.length) {
        for (ch in text) append(if (ch.isDigit()) Character.digit(ch, 10).digitToChar() else ch)
    }

    const val MAX_SENTENCE = 900

    /** From this many letters on, a paragraph's own language is worth asking for. */
    const val MIN_LANGUAGE_LETTERS = 40

    /**
     * Whether [text], guessed to be in another language than the document's [source], is to be left alone. In the same letters
     * only when there is a good deal of it: names, places and a form's labels are easily taken for another language, and
     * were then left in English (F1027).
     */
    fun leaveAsIs(text: String, source: String): Boolean {
        val letters = text.count { it.isLetter() }
        if (letters < MIN_LANGUAGE_LETTERS) return false
        val latin = text.count { it.isLetter() && it.code < 0x250 }
        val sameLetters = if (source in LATIN) latin * 2 > letters else latin * 2 <= letters
        return !sameLetters || letters >= 150 && text.count { it.isUpperCase() } * 3 < letters
    }

    private val LATIN = setOf(
        "af", "sq", "ca", "hr", "cs", "da", "nl", "en", "eo", "et", "fi", "fr", "gl", "de", "ht", "hu", "is", "id", "ga", "it", "lt", "lv", "ms",
        "mt", "no", "pl", "pt", "ro", "sk", "sl", "es", "sv", "sw", "tl", "tr", "vi", "cy"
    )
}
