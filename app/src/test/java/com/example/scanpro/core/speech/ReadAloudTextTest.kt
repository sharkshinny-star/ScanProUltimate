package com.example.scanpro.core.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadAloudTextTest {
    @Test fun shortTextIsOnePiece() = assertEquals(listOf("Hello world."), ReadAloudText.split("  Hello world.  "))

    @Test fun blankTextGivesNothing() = assertTrue(ReadAloudText.split(" \n ").isEmpty())

    @Test fun longTextBreaksAtParagraphsAndSentencesWithinTheLimit() {
        val para = "First sentence here. Second sentence follows. " .repeat(10).trim()
        val text = listOf(para, para, para).joinToString("\n\n")
        val pieces = ReadAloudText.split(text, max = 600)
        assertTrue(pieces.size >= 3)
        assertTrue(pieces.all { it.length <= 600 })
        // Nothing lost or reordered once whitespace is ignored.
        assertEquals(text.filterNot { it.isWhitespace() }, pieces.joinToString("").filterNot { it.isWhitespace() })
        assertTrue("cut at a sentence end", pieces.dropLast(1).all { it.endsWith(".") })
    }

    @Test fun aWordLongerThanTheLimitIsCutHard() {
        val pieces = ReadAloudText.split("x".repeat(250), max = 100)
        assertEquals(listOf(100, 100, 50), pieces.map { it.length })
    }

    @Test fun devanagariFullStopIsASentenceEnd() {
        val text = "यह पहला वाक्य है। ".repeat(40)
        val pieces = ReadAloudText.split(text, max = 200)
        assertTrue(pieces.all { it.length <= 200 && it.endsWith("।") })
    }
}
