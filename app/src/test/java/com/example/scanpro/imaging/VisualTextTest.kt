package com.example.scanpro.imaging

import org.junit.Assert.assertEquals
import org.junit.Test

/** R94: text read off a page in visual order comes back in reading order with plain letters. */
class VisualTextTest {

    @Test fun latinTextIsLeftAlone() {
        assertEquals("Total: 100 (net)", VisualText.logical("Total: 100 (net)"))
    }

    @Test fun hebrewStandingBackwardsOnThePageIsReadForwards() {
        // "שלום" (shalom) as it stands on the page, left to right: ם ו ל ש.
        assertEquals("שלום", VisualText.logical("םולש"))
    }

    @Test fun numbersInsideRightToLeftTextKeepTheirOrder() {
        // "שלום 123" stands on the page as "123 םולש": the number stays left to right.
        assertEquals("שלום 123", VisualText.logical("123 םולש"))
    }

    @Test fun ligaturesAndArabicShapesBecomePlainLetters() {
        assertEquals("office", VisualText.plainLetters("oﬃce"))
        // ARABIC LETTER BEH, isolated form, is the plain letter BEH.
        assertEquals("ب", VisualText.plainLetters("ﺏ"))
    }
}
