package com.example.scanpro.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OcrScoringTest {

    @Test fun levenshteinKnownDistances() {
        fun d(a: String, b: String) = OcrScoring.levenshtein(a.toList(), b.toList())
        assertEquals(3, d("kitten", "sitting"))
        assertEquals(0, d("same", "same"))
        assertEquals(4, d("", "abcd"))
        assertEquals(4, d("abcd", ""))
        assertEquals(2, d("ab", "ba"))
    }

    @Test fun cerCountsEditsOverTruthLength() {
        assertEquals(0.0, OcrScoring.cer("Hello world", "Hello world"), 0.0)
        assertEquals(1.0 / 11, OcrScoring.cer("Hello world", "Hellp world"), 1e-9)
        // Missing text and extra text both count; extra text can push CER above 1.
        assertEquals(1.0, OcrScoring.cer("abc", ""), 0.0)
        assertEquals(2.0, OcrScoring.cer("ab", "abcdef"), 0.0)
        assertEquals(0.0, OcrScoring.cer("", ""), 0.0)
    }

    @Test fun whitespaceAndLineBreaksDoNotCount() {
        assertEquals(0.0, OcrScoring.cer("one two\nthree", "  one   two three \n"), 0.0)
    }

    @Test fun nfcMakesComposedAndDecomposedEqual() {
        val composed = "café naïve"
        val decomposed = "café naïve"
        assertEquals(0.0, OcrScoring.cer(composed, decomposed), 0.0)
        // Devanagari nukta: the precomposed QA (U+0958) and KA + NUKTA are the same after normalisation.
        assertEquals(0.0, OcrScoring.cer("क़", "क़"), 0.0)
        assertEquals(OcrScoring.normalise("क़"), OcrScoring.normalise("क़"))
    }

    @Test fun malayalamChilluEncodingsAreEqual() {
        // ന് + ZWJ (old encoding) and the atomic chillu ൻ.
        assertEquals(0.0, OcrScoring.cer("ഞാൻ", "ഞാന്‍"), 0.0)
    }

    @Test fun unspacedScriptsIgnoreInsertedSpaces() {
        assertEquals(0.0, OcrScoring.cer("图书馆每天开门", "图书馆 每天 开门", spaced = false), 0.0)
        assertNull(OcrScoring.wer("图书馆", "图书馆", spaced = false))
    }

    @Test fun cerCountsCodePointsNotUtf16Units() {
        // One astral character (two UTF-16 units) replaced by another: one edit over a one-character truth.
        assertEquals(1.0, OcrScoring.cer("𠀀", "𠀁"), 0.0)
    }

    @Test fun werCountsWordEdits() {
        assertEquals(0.25, OcrScoring.wer("the quick brown fox", "the quick brown f0x")!!, 1e-9)
        assertEquals(0.75, OcrScoring.wer("the quick brown fox", "the brown fox fox fox")!!, 1e-9) // 1 deletion + 2 insertions
    }

    @Test fun readingOrderPerfectSwappedAndMissing() {
        val lines = listOf("First line of the page here", "Second line comes after it", "Third and final line of text")
        assertEquals(1.0, OcrScoring.readingOrder(lines, lines.joinToString("\n"))!!, 0.0)
        // Columns read the wrong way round: the third line first.
        assertEquals(0.5, OcrScoring.readingOrder(lines, "Third and final line of text\nFirst line of the page here\nSecond line comes after it")!!, 1e-9)
        // A few OCR errors in a line still find it.
        assertEquals(1.0, OcrScoring.readingOrder(lines, "First 1ine of the paqe here Second line c0mes after it Third and final line")!!, 0.0)
        // Nothing to order.
        assertNull(OcrScoring.readingOrder(lines, "completely different text"))
    }

    @Test fun locateRejectsPoorMatches() {
        val hay = OcrScoring.codePoints("xxxx hello world yyyy")
        assertEquals(5, OcrScoring.locate(OcrScoring.codePoints("hello world"), hay))
        assertNull(OcrScoring.locate(OcrScoring.codePoints("zzzzzzzzzz"), hay))
    }
}
