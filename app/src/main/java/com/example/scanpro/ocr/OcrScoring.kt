package com.example.scanpro.ocr

import java.text.Normalizer

/**
 * Scores recognised text against the text that was drawn (R168): character and word error rates by Levenshtein
 * distance, and a reading-order score. Pure Kotlin, so the instrumented benchmark on the phone and the JVM rescorer
 * (`OcrBenchReport`) give the same numbers for the same strings.
 *
 * Units: characters are Unicode code points after normalisation, not grapheme clusters, so a missing vowel sign in an
 * Indic script counts as one error even though a reader sees one changed letter. This is stricter than the grapheme
 * figures in `OCR_INDIC_FEASIBILITY.md`; compare like with like.
 */
object OcrScoring {

    /**
     * The form both sides are compared in: NFC; Malayalam chillu letters written as consonant + virama + ZWJ mapped to
     * the atomic letters (`OCR_INDIC_FEASIBILITY.md` §4); stray ZWJ/ZWNJ and soft hyphens dropped; line breaks and runs
     * of whitespace collapsed to one space. When [spaced] is false (Chinese, Japanese) all whitespace is removed: those
     * scripts do not separate words, and recognisers insert spaces between characters inconsistently.
     */
    fun normalise(text: String, spaced: Boolean = true): String {
        var s = Normalizer.normalize(text, Normalizer.Form.NFC)
        CHILLU.forEach { (from, to) -> s = s.replace(from, to) }
        s = s.replace("‍", "").replace("‌", "").replace("­", "")
        s = if (spaced) s.replace(WHITESPACE, " ").trim() else s.replace(WHITESPACE, "")
        return s
    }

    /** Edit distance (insertions, deletions, substitutions, each cost 1) between two sequences. Two rows of memory. */
    fun <T> levenshtein(a: List<T>, b: List<T>): Int {
        if (a.isEmpty()) return b.size
        if (b.isEmpty()) return a.size
        var previous = IntArray(b.size + 1) { it }
        var current = IntArray(b.size + 1)
        for (i in 1..a.size) {
            current[0] = i
            val ai = a[i - 1]
            for (j in 1..b.size) {
                val substitution = previous[j - 1] + if (ai == b[j - 1]) 0 else 1
                current[j] = minOf(substitution, previous[j] + 1, current[j - 1] + 1)
            }
            val swap = previous; previous = current; current = swap
        }
        return previous[b.size]
    }

    fun codePoints(s: String): List<Int> = s.codePoints().toArray().toList()

    /**
     * Character error rate: edits to turn the truth into the output, over the truth's length in code points. Can exceed
     * 1.0 when the output has much more text than the truth. An empty truth scores 0 for an empty output, else 1.
     */
    fun cer(truth: String, output: String, spaced: Boolean = true): Double {
        val t = codePoints(normalise(truth, spaced))
        val o = codePoints(normalise(output, spaced))
        if (t.isEmpty()) return if (o.isEmpty()) 0.0 else 1.0
        return levenshtein(t, o).toDouble() / t.size
    }

    /** Word error rate over whitespace-separated words; null for scripts without spaces, where it means nothing. */
    fun wer(truth: String, output: String, spaced: Boolean = true): Double? {
        if (!spaced) return null
        val t = words(truth)
        val o = words(output)
        if (t.isEmpty()) return if (o.isEmpty()) 0.0 else 1.0
        return levenshtein(t, o).toDouble() / t.size
    }

    private fun words(s: String): List<String> = normalise(s, spaced = true).split(' ').filter { it.isNotEmpty() }

    /**
     * Reading order: each truth line (a sentence or paragraph, in the order a person reads them) is located in the
     * output by its first [PREFIX] characters, allowing up to a third of them to be wrong; the score is the share of
     * consecutive located lines whose positions increase. 1.0 means every located line came out in order. Null when
     * fewer than two lines could be located (nothing to order).
     */
    fun readingOrder(truthLines: List<String>, output: String, spaced: Boolean = true): Double? {
        val out = codePoints(normalise(output, spaced))
        val positions = truthLines.mapNotNull { line ->
            val prefix = codePoints(normalise(line, spaced)).take(PREFIX)
            if (prefix.size < MIN_PREFIX) null else locate(prefix, out)
        }
        if (positions.size < 2) return null
        val inOrder = positions.zipWithNext().count { (a, b) -> b > a }
        return inOrder.toDouble() / (positions.size - 1)
    }

    /**
     * Start of the best approximate match of [needle] in [haystack] (semi-global alignment: the match may start and end
     * anywhere in the haystack), or null when even the best match needs more than a third of the needle changed.
     */
    internal fun locate(needle: List<Int>, haystack: List<Int>): Int? {
        if (haystack.isEmpty()) return null
        val n = needle.size
        // cost[i][j]: edits to match needle[0, i) ending at haystack position j; start[i][j]: where that match began.
        var cost = IntArray(haystack.size + 1)
        var start = IntArray(haystack.size + 1) { it }
        for (i in 1..n) {
            val nextCost = IntArray(haystack.size + 1)
            val nextStart = IntArray(haystack.size + 1)
            nextCost[0] = i; nextStart[0] = 0
            for (j in 1..haystack.size) {
                val diagonal = cost[j - 1] + if (needle[i - 1] == haystack[j - 1]) 0 else 1
                val up = cost[j] + 1 // needle character missing from the output
                val left = nextCost[j - 1] + 1 // extra character in the output
                when (minOf(diagonal, up, left)) {
                    diagonal -> { nextCost[j] = diagonal; nextStart[j] = start[j - 1] }
                    up -> { nextCost[j] = up; nextStart[j] = start[j] }
                    else -> { nextCost[j] = left; nextStart[j] = nextStart[j - 1] }
                }
            }
            cost = nextCost; start = nextStart
        }
        var best = 1
        for (j in 1..haystack.size) if (cost[j] < cost[best]) best = j
        return if (cost[best] * 3 > n) null else start[best]
    }

    /** Characters of each line used to find it in the output. */
    const val PREFIX = 14
    private const val MIN_PREFIX = 4

    private val WHITESPACE = Regex("\\s+")

    /** Malayalam chillu letters: consonant + virama + ZWJ (old encoding) to the atomic letter (Unicode 5.1). */
    private val CHILLU = listOf(
        "ണ്‍" to "ൺ", "ന്‍" to "ൻ", "ര്‍" to "ർ",
        "ല്‍" to "ൽ", "ള്‍" to "ൾ", "ക്‍" to "ൿ"
    )
}
