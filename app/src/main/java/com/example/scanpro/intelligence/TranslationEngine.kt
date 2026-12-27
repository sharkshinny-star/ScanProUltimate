package com.example.scanpro.intelligence

import java.text.Collator
import java.util.Locale

/** Translates OCR text on the device. The implementation ships in the on-demand `translate` module. */
interface Translator {
    /**
     * Gets ready to translate a document into [targetTag]: finds its language from [sample] and downloads the language
     * pack if it is missing: [onDownload] is called first then, and again with how much is there, in per cent, once that
     * is known. Throws a message for the person when it cannot, also when the download gets nowhere ([PackDownloadWatch]).
     */
    suspend fun open(sample: String, targetTag: String, onDownload: (percent: Int?) -> Unit = {}): TranslationSession

    /** The languages whose pack is on this phone. English comes with the translator and is not among them. */
    suspend fun packs(): List<String> = emptyList()

    /** Deletes the pack of language [tag] from this phone; it is downloaded again when it is next needed. */
    suspend fun deletePack(tag: String) = Unit

    /** Plain text, translated paragraph by paragraph (a blank line ends one); blank lines stay. */
    suspend fun translate(text: String, targetTag: String): String = open(text, targetTag).use { session ->
        val out = StringBuilder()
        var at = 0
        for (gap in BLANK_LINES.findAll(text)) {
            out.append(part(text.substring(at, gap.range.first), session)).append(gap.value)
            at = gap.range.last + 1
        }
        out.append(part(text.substring(at), session)).toString()
    }

    private suspend fun part(text: String, session: TranslationSession): String =
        if (text.isBlank()) text else TranslationRules.block(text, session)

    private companion object {
        val BLANK_LINES = Regex("\\n[ \\t]*(?:\\n[ \\t]*)+")
    }
}

/** One document being translated. */
interface TranslationSession : AutoCloseable {
    /** The document's language. */
    val sourceTag: String

    /** One paragraph; unchanged when there is nothing to translate in it, or when it is in another language. */
    suspend fun paragraph(text: String): String

    /** Paragraphs left as they were because they are in a language other than the document's. */
    val leftInOtherLanguages: Int
}

object TranslationEngine {
    /** One on-device translation target; its name is shown in the user's language by [label]. */
    data class Target(val languageTag: String) {
        /** The language's name in [displayLocale] (the app's language), never a fixed English word. */
        fun label(displayLocale: Locale = Locale.getDefault()): String =
            Locale.forLanguageTag(languageTag).getDisplayLanguage(displayLocale)
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(displayLocale) else it.toString() }
                .ifBlank { languageTag }
    }

    /**
     * Every language ML Kit Translate 17.0.3 can translate into (its `TranslateLanguage` constants, read from the
     * library, 59 in all). Malayalam is not among them, so it cannot be offered.
     */
    private val allTags = listOf(
        "af", "sq", "ar", "be", "bg", "bn", "ca", "zh", "hr", "cs", "da", "nl", "en", "eo", "et", "fi", "fr", "gl", "ka",
        "de", "el", "gu", "ht", "he", "hi", "hu", "is", "id", "ga", "it", "ja", "kn", "ko", "lt", "lv", "mk", "mr", "ms",
        "mt", "no", "fa", "pl", "pt", "ro", "ru", "sk", "sl", "es", "sv", "sw", "tl", "ta", "te", "th", "tr", "uk", "ur",
        "vi", "cy"
    )

    /** The languages listed first: the ones the app's own users most often need, then the earlier six. */
    private val priorityTags = listOf("en", "hi", "ta", "te", "kn", "bn", "gu", "mr", "ur", "ar", "fr", "es", "de")

    /** All targets, in the order the first-six defaults were offered (see [targetsFor] for the localised order). */
    val commonTargets: List<Target> = (priorityTags + allTags.filter { it !in priorityTags }).map { Target(it) }

    /** The picker's list: [priorityTags] first, the rest sorted by their name in [displayLocale]. */
    fun targetsFor(displayLocale: Locale): List<Target> {
        val collator = Collator.getInstance(displayLocale)
        val rest = commonTargets.drop(priorityTags.size).sortedWith { x, y -> collator.compare(x.label(displayLocale), y.label(displayLocale)) }
        return commonTargets.take(priorityTags.size) + rest
    }

    /** The name of [tag]'s language in [displayLocale]; the tag itself when it is not a known target. */
    fun labelFor(tag: String, displayLocale: Locale): String = Target(tag).label(displayLocale)

    const val MAX_CHUNK = 30_000

    /**
     * Splits text into pieces of at most [max] characters at line, sentence or word boundaries, keeping
     * every separator so the pieces join back exactly. Cutting at fixed offsets split words and sentences
     * (and could split a surrogate pair), which garbled the translation at each boundary.
     */
    fun chunkAtBoundaries(text: String, max: Int): List<String> {
        if (text.length <= max) return listOf(text)
        val chunks = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            var end = minOf(text.length, start + max)
            if (end < text.length) {
                val window = text.substring(start, end)
                val cut = listOf(window.lastIndexOf('\n'), window.lastIndexOfAny(charArrayOf('.', '!', '?')), window.lastIndexOf(' '))
                    .firstOrNull { it > max / 2 }
                end = if (cut != null) start + cut + 1 else end
                if (end < text.length && Character.isHighSurrogate(text[end - 1])) end--
            }
            chunks += text.substring(start, end)
            start = end
        }
        return chunks
    }
}
