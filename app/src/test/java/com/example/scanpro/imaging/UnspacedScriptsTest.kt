package com.example.scanpro.imaging

import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.ocrScriptForLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** F602: the searchable-PDF text layer puts no space after Chinese or Japanese text, and a scan's script follows the language. */
class UnspacedScriptsTest {
    @Test fun chineseAndJapaneseEndWithoutASpaceOthersKeepIt() {
        assertTrue(endsUnspaced("发票"))
        assertTrue(endsUnspaced("ありがとう"))
        assertTrue(endsUnspaced("カタカナ"))
        assertTrue(endsUnspaced("合同。"))
        assertFalse(endsUnspaced("invoice"))
        assertFalse(endsUnspaced("चालान"))
        assertFalse("Korean separates words with spaces", endsUnspaced("영수증"))
        assertFalse(endsUnspaced("发票 No. 12"))
        assertFalse(endsUnspaced(""))
    }

    @Test fun aNewScansScriptFollowsTheLanguage() {
        assertEquals(OcrScript.DEVANAGARI, ocrScriptForLanguage("hi"))
        assertEquals(OcrScript.DEVANAGARI, ocrScriptForLanguage("mr-IN"))
        assertEquals(OcrScript.CHINESE, ocrScriptForLanguage("zh_CN"))
        assertEquals(OcrScript.JAPANESE, ocrScriptForLanguage("ja"))
        assertEquals(OcrScript.KOREAN, ocrScriptForLanguage("ko"))
        assertEquals(OcrScript.LATIN, ocrScriptForLanguage("en"))
        assertEquals("ML Kit has no Tamil model: Latin", OcrScript.LATIN, ocrScriptForLanguage("ta"))
        assertEquals(OcrScript.LATIN, ocrScriptForLanguage(""))
    }
}
