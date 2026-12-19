package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.PdfTextEditor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Document mode R5: Indian scripts reflow in [DocLayout] without cutting a grapheme cluster (plain JVM, fake shaper). */
class DocScriptLayoutTest {
    private val style = RunStyle("F1", PdfTextEditor.Family.SANS, 10f, bold = false, italic = false, colour = 0)

    /** A fake shaper: one advance per grapheme cluster (a conjunct with its vowel signs measures as one letter). */
    private val clusters = DocLayout.TextShaper { text, s -> (DocClusters.boundaries(text).size - 1).coerceAtLeast(0) * s.size * 0.5f }

    private val viramas = setOf(0x094D, 0x0C4D, 0x0CCD, 0x0BCD, 0x0D4D)

    private fun para(text: String) = DocParagraph(listOf(DocRun(text, style)), DocRect(0f, 0f, 0f, 0f))

    /** Fails if a line of [laid] starts with a vowel sign or other mark, or ends with a virama or joiner: a cut cluster. */
    private fun assertNoClusterCut(laid: DocLayout.Para, text: String, script: String) {
        for (line in laid.lines) {
            if (line.start in 1 until text.length) {
                val first = text.codePointAt(line.start)
                val type = Character.getType(first).toByte()
                assertFalse("$script: a line starts with mark U+%04X".format(first), type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK)
                val before = text.codePointBefore(line.start)
                assertFalse("$script: a line starts after a virama", before in viramas || before == 0x200D || before == 0x200C)
            }
            if (line.end in 1 until text.length) {
                assertFalse("$script: a line ends on a virama", text.codePointBefore(line.end) in viramas)
            }
        }
    }

    /** Types [word] after [start] one cluster at a time in a narrow column, checking every reflow. */
    private fun typeAndCheck(script: String, start: String, word: String) {
        val word = word.repeat(3)
        val cuts = DocClusters.boundaries(word)
        for (k in 1 until cuts.size) {
            val text = "$start ${word.substring(0, cuts[k])}"
            val laid = DocLayout.paragraph(para(text), 0f, 40f, 12f, clusters)
            assertNoClusterCut(laid, text, script)
            // The lines, joined at the spaces they broke on (or straight on where a long word was cut), give the text back.
            val rebuilt = buildString {
                laid.lines.forEachIndexed { n, l -> if (n > 0 && text.getOrNull(l.start - 1) == ' ') append(' '); append(text, l.start, l.end) }
            }
            assertEquals(script, text, rebuilt)
            if (k == cuts.size - 1) assertTrue("$script: the long word is cut", laid.lines.count { it.start > start.length + 1 } >= 1)
        }
    }

    // A long word with conjuncts (no spaces) forces cuts inside the word: they must fall between clusters.
    @Test
    fun hindiReflowsWithoutSplittingAConjunct() = typeAndCheck("hi", "हिन्दी में लिखा", "क्षत्रियक्षत्रियक्षत्रियक्षत्रिय")

    @Test
    fun teluguReflowsWithoutSplittingAConjunct() = typeAndCheck("te", "తెలుగు భాష", "క్షేత్రక్షేత్రక్షేత్రక్షేత్ర")

    @Test
    fun kannadaReflowsWithoutSplittingAConjunct() = typeAndCheck("kn", "ಕನ್ನಡ ಭಾಷೆ", "ಕ್ಷೇತ್ರಕ್ಷೇತ್ರಕ್ಷೇತ್ರಕ್ಷೇತ್ರ")

    @Test
    fun tamilReflowsWithoutSplittingAConjunct() = typeAndCheck("ta", "தமிழ் மொழி", "க்ஷேத்திரக்ஷேத்திரக்ஷேத்திர")

    @Test
    fun malayalamReflowsWithoutSplittingAConjunct() = typeAndCheck("ml", "മലയാളം ഭാഷ", "ക്ഷേത്രക്ഷേത്രക്ഷേത്രക്ഷേത്ര")

    @Test
    fun clustersHoldConjunctsVowelSignsAndEmoji() {
        assertEquals(listOf(0, 4), DocClusters.boundaries("क्षा"))
        // A virama keeps the next consonant; a vowel sign stays with its consonant.
        assertFalse(DocClusters.isBoundary("क्ष", 2))
        assertFalse(DocClusters.isBoundary("कि", 1))
        assertFalse(DocClusters.isBoundary("a\uD83D\uDE00", 2))
        assertTrue(DocClusters.isBoundary("ab", 1))
    }

    @Test
    fun latinBreaksAsBefore() {
        val text = "the quick brown fox jumps over the lazy dog and keeps running far away"
        val laid = DocLayout.paragraph(para(text), 0f, 100f, 20f, DocLayout.TextShaper { t, _ -> t.length * 5f })
        assertEquals(PdfTextEditor.layout(text, 100f) { it.length * 5f }, laid.lines.map { it.text })
    }

    @Test
    fun scriptsAreFound() {
        assertEquals(IndicScript.DEVANAGARI, IndicScript.first("abc हिन्दी"))
        assertEquals(IndicScript.TELUGU, IndicScript.first("తెలుగు"))
        assertEquals(IndicScript.KANNADA, IndicScript.first("ಕನ್ನಡ"))
        assertEquals(IndicScript.TAMIL, IndicScript.first("தமிழ்"))
        assertEquals(IndicScript.MALAYALAM, IndicScript.first("മലയാളം"))
        assertEquals(null, IndicScript.first("plain"))
    }
}
