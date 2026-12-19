package com.example.scanpro.imaging.doc

import java.text.BreakIterator

/**
 * The Indian scripts document mode supports (R5), each with the phone's own font for it. The app carries no font for
 * them, so the font is the system one (Noto on Android); when it is missing, Android's own fallback draws the letters.
 */
internal enum class IndicScript(val language: String, val first: Int, val last: Int, val virama: Int, val systemFont: String) {
    DEVANAGARI("hi", 0x0900, 0x097F, 0x094D, "/system/fonts/NotoSansDevanagari-Regular.ttf"),
    TAMIL("ta", 0x0B80, 0x0BFF, 0x0BCD, "/system/fonts/NotoSansTamil-Regular.ttf"),
    TELUGU("te", 0x0C00, 0x0C7F, 0x0C4D, "/system/fonts/NotoSansTelugu-Regular.ttf"),
    KANNADA("kn", 0x0C80, 0x0CFF, 0x0CCD, "/system/fonts/NotoSansKannada-Regular.ttf"),
    MALAYALAM("ml", 0x0D00, 0x0D7F, 0x0D4D, "/system/fonts/NotoSansMalayalam-Regular.ttf");

    companion object {
        /** The script of code point [cp], or null for any other. */
        fun of(cp: Int): IndicScript? = entries.firstOrNull { cp in it.first..it.last }

        /** The first Indian script letter in [text], or null when it has none. */
        fun first(text: String): IndicScript? {
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                of(cp)?.let { return it }
                i += Character.charCount(cp)
            }
            return null
        }
    }
}

/**
 * Where text may be cut without splitting what is drawn as one letter (a grapheme cluster): an emoji, a letter with its
 * accents, and in Indian scripts a conjunct (consonant, virama, consonant) with its vowel signs. The character
 * [BreakIterator] gives the clusters; on top of it, a virama, a zero-width joiner or non-joiner always holds on to the
 * letter after it and a combining mark to the letter before it, so the result is the same on every Java (older ones
 * cut after a virama) and on the phone.
 */
internal object DocClusters {
    /** True when [text] may be cut just before index [i] (0 and the length always may). */
    fun isBoundary(text: String, i: Int): Boolean {
        if (i <= 0 || i >= text.length) return true
        if (text[i].isLowSurrogate() && text[i - 1].isHighSurrogate()) return false
        val before = text.codePointBefore(i)
        val at = text.codePointAt(i)
        if (at == ZWJ || at == ZWNJ || isMark(at)) return false
        if (before == ZWJ || before == ZWNJ) return false
        if (IndicScript.entries.any { it.virama == before } && IndicScript.of(at) != null) return false
        return characterBreaks(text, i)
    }

    /** Every index [text] may be cut at, from 0 to its length, in order. */
    fun boundaries(text: String): List<Int> = (0..text.length).filter { isBoundary(text, it) }

    /** The last boundary at or before [i]. */
    fun floor(text: String, i: Int): Int {
        var at = i.coerceIn(0, text.length)
        while (at > 0 && !isBoundary(text, at)) at--
        return at
    }

    /** The first boundary at or after [i]. */
    fun ceiling(text: String, i: Int): Int {
        var at = i.coerceIn(0, text.length)
        while (at < text.length && !isBoundary(text, at)) at++
        return at
    }

    private fun characterBreaks(text: String, i: Int): Boolean {
        val it = BreakIterator.getCharacterInstance()
        it.setText(text)
        return it.isBoundary(i)
    }

    private fun isMark(cp: Int): Boolean = when (Character.getType(cp).toByte()) {
        Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
        else -> cp in 0xFE00..0xFE0F
    }

    private const val ZWJ = 0x200D
    private const val ZWNJ = 0x200C
}
