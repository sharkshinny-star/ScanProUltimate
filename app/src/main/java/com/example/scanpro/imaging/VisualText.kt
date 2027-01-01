package com.example.scanpro.imaging

import java.text.Bidi
import java.text.Normalizer

/**
 * Text read off a PDF page comes in the order the letters stand on the page (left to right), which for Hebrew or
 * Arabic is backwards, and with presentation forms (ligatures such as "ﬁ", Arabic letter shapes) instead of plain
 * letters. [logical] turns such a line into reading order with plain letters, the way PDFBox's own text extraction
 * does (F290/R94): an edit box, Find and an Excel cell then read the words as a person writes them.
 */
internal object VisualText {

    fun logical(visual: String): String {
        val plain = plainLetters(visual)
        if (plain.none(::isRightToLeft)) return plain
        val bidi = Bidi(plain, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT)
        if (bidi.isLeftToRight) return plain
        val count = bidi.runCount
        val levels = ByteArray(count) { bidi.getRunLevel(it).toByte() }
        val runs = Array<Any>(count) { it }
        Bidi.reorderVisually(levels, 0, runs, 0, count)
        val out = StringBuilder(plain.length)
        for (r in runs) {
            val run = r as Int
            val start = bidi.getRunStart(run)
            val end = bidi.getRunLimit(run)
            if (levels[run].toInt() and 1 == 1) {
                // A right-to-left run stands reversed on the page: read it back, brackets turned the other way.
                for (i in end - 1 downTo start) out.append(mirror(plain[i]))
            } else {
                out.append(plain, start, end)
            }
        }
        return out.toString()
    }

    /** Presentation forms (U+FB00 to U+FDFF, U+FE70 to U+FEFF) as plain letters; everything else as it is. */
    fun plainLetters(text: String): String {
        if (text.none { it.code in 0xFB00..0xFDFF || it.code in 0xFE70..0xFEFF }) return text
        val out = StringBuilder(text.length)
        for (ch in text) {
            if (ch.code in 0xFB00..0xFDFF || ch.code in 0xFE70..0xFEFF) out.append(Normalizer.normalize(ch.toString(), Normalizer.Form.NFKC))
            else out.append(ch)
        }
        return out.toString()
    }

    internal fun isRightToLeft(ch: Char): Boolean {
        val d = Character.getDirectionality(ch)
        return d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
    }

    private fun mirror(ch: Char): Char = when (ch) {
        '(' -> ')'; ')' -> '('
        '[' -> ']'; ']' -> '['
        '{' -> '}'; '}' -> '{'
        '<' -> '>'; '>' -> '<'
        else -> ch
    }
}
