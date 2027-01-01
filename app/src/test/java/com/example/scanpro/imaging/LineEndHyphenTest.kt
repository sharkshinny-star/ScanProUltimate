package com.example.scanpro.imaging

import com.example.scanpro.imaging.LineEndHyphen.Join
import org.junit.Assert.assertEquals
import org.junit.Test

/** F882: a hyphen at a line's end is dropped only when it split a word, never when it is part of one. */
class LineEndHyphenTest {
    private fun joined(above: String, below: String, vararg page: String): String = when (LineEndHyphen(page.asSequence()).between(above, below)) {
        Join.SPLIT_WORD -> above.dropLast(1) + below
        Join.COMPOUND -> above + below
        Join.SPACE -> "$above $below"
    }

    @Test fun aSplitWordIsMadeWhole() {
        for (word in listOf(
            "exam-ple", "infor-mation", "self-ish", "self-less", "well-ness", "well-ington", "high-er", "high-lights", "high-way", "low-est", "non-sense",
            "to-day", "the-ory", "in-side", "on-line", "over-sized", "re-funded", "cor-related", "part-ly", "part-ner", "half-way", "real-ly", "long-er",
            "first-ly", "sec-ond", "ten-ant", "one-self", "un-friendly", "co-operate", "pre-pare", "anti-virus", "multi-ple", "user-name", "well-docu-mented"
        )) {
            val at = word.lastIndexOf('-')
            assertEquals(word, word.removeRange(at, at + 1), joined(word.substring(0, at + 1), word.substring(at + 1)))
        }
        // A soft hyphen is there for nothing else.
        assertEquals("example", joined("exam\u00AD", "ple"))
    }

    @Test fun aWordThatHasAHyphenKeepsIt() {
        for (word in listOf(
            "well-known", "self-employed", "long-term", "short-term", "full-time", "part-time", "real-world", "high-quality", "low-cost", "first-class",
            "third-party", "follow-up", "check-in", "two-year", "twenty-five", "year-old", "non-smoking", "user-friendly", "paper-based", "cross-section",
            "vice-president", "e-mail", "x-ray", "PDF-based", "on-site", "Smith-Jones", "Anne-Marie", "10-12", "1995-96", "A4-size", "COVID-19", "12-month"
        )) {
            val at = word.indexOf('-')
            assertEquals(word, joined("the " + word.substring(0, at + 1), word.substring(at + 1) + " plan").removePrefix("the ").removeSuffix(" plan"))
        }
        // Split at one of the word's own hyphens.
        assertEquals("up-to-date", joined("up-to-", "date"))
        assertEquals("up-to-date", joined("up-", "to-date"))
        assertEquals("state-of-the-art work", joined("state-", "of-the-art work"))
        assertEquals("mother-in-law", joined("mother-", "in-law"))
    }

    @Test fun thePageItselfSettlesIt() {
        assertEquals("a sun-dried", joined("a sun-", "dried", "Tomatoes, sun-dried, in oil"))
        assertEquals("wellbeing", joined("well-", "being", "Your wellbeing matters"))
        assertEquals("teleconference", joined("tele-", "conference", "teleconference"))
        // The word it is asked about says nothing, being split itself.
        assertEquals("example", joined("exam-", "ple", "a good exam-", "ple"))
    }

    @Test fun aWaitingHyphenAndADashKeepTheirSpace() {
        assertEquals("the short- and long-term plan", joined("the short-", "and long-term plan"))
        assertEquals("a dash - then more", joined("a dash -", "then more"))
        assertEquals("no hyphen here", joined("no hyphen", "here"))
        assertEquals("exam- (one)", joined("exam-", "(one)"))
        assertEquals("- then", joined("-", "then"))
    }
}
