package com.example.scanpro.scanner

import com.example.scanpro.R
import com.example.scanpro.scanner.ui.qualityMessages
import org.junit.Assert.assertEquals
import org.junit.Test

/** F515: the review's quality notice reads as sentences, not two run-on lines. */
class QualityMessagesTest {
    @Test
    fun blurredAndDarkTogetherAreOneSentence() {
        assertEquals(listOf(R.string.scan_quality_blurry_dark), qualityMessages(setOf(PageIssue.DARK, PageIssue.BLURRY)))
    }

    @Test
    fun otherIssuesKeepTheirOwnLinesMostSeriousFirst() {
        assertEquals(listOf(R.string.scan_quality_blurry), qualityMessages(setOf(PageIssue.BLURRY)))
        assertEquals(listOf(R.string.scan_quality_dark), qualityMessages(setOf(PageIssue.DARK)))
        assertEquals(
            listOf(R.string.scan_quality_blurry_dark, R.string.scan_quality_glare),
            qualityMessages(setOf(PageIssue.GLARE, PageIssue.DARK, PageIssue.BLURRY))
        )
    }
}
