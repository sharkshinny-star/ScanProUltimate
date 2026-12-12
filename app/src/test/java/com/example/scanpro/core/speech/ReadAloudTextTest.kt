package com.example.scanpro.core.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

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

    private fun lang(text: String, phone: String) = ReadAloudLocale.forText(text, Locale.forLanguageTag(phone))

    @Test fun devanagariOnEnglishPhoneIsHindi() = assertEquals("hi", lang("यह एक परीक्षण है", "en-GB").language)
    @Test fun englishOnHindiPhoneIsEnglish() = assertEquals("en", lang("This is a test", "hi-IN").language)
    @Test fun devanagariOnMarathiPhoneStaysMarathi() = assertEquals(Locale.forLanguageTag("mr-IN"), lang("हे एक उदाहरण आहे", "mr-IN"))
    @Test fun latinOnEnglishPhoneKeepsPhoneLocale() = assertEquals(Locale.forLanguageTag("en-GB"), lang("Hello there", "en-GB"))
    @Test fun mixedTextFollowsMajorityScript() {
        assertEquals("hi", lang("यह एक लंबा हिंदी वाक्य है OK", "en-GB").language)
        assertEquals("en", lang("This is mostly English text with one word परीक्षण", "hi-IN").language)
    }
    @Test fun koreanJapaneseAndChineseMap() {
        assertEquals("ko", lang("안녕하세요 반갑습니다", "en-GB").language)
        assertEquals("ja", lang("これは日本語のテストです", "en-GB").language)
        assertEquals("zh", lang("这是一个中文测试", "en-GB").language)
    }
    @Test fun blankTextGivesPhoneLocale() = assertEquals(Locale.forLanguageTag("en-GB"), lang(" \n 123 ", "en-GB"))
}
