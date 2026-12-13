package com.example.scanpro.imaging

import com.example.scanpro.feature.tools.redact.appendRedactTerms
import com.example.scanpro.imaging.SensitiveDataFinder.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** E10: Redact suggests personal details found in the text; checksums keep ordinary long numbers out. */
class SensitiveDataFinderTest {

    @Test
    fun checksums() {
        assertTrue(SensitiveDataFinder.luhnValid("4111111111111111"))
        assertFalse(SensitiveDataFinder.luhnValid("4111111111111112"))
        assertTrue(SensitiveDataFinder.verhoeffValid("234567890124"))
        assertFalse(SensitiveDataFinder.verhoeffValid("234567890123"))
        assertTrue(SensitiveDataFinder.ibanValid("GB82 WEST 1234 5698 7654 32"))
        assertFalse(SensitiveDataFinder.ibanValid("GB82 WEST 1234 5698 7654 33"))
    }

    @Test
    fun findsEachKindOnceInPriorityOrder() {
        val text = "Contact jane.doe@example.com or +91 98765 43210. Card 4111 1111 1111 1111 exp 12/27. " +
            "PAN ABCPE1234F, Aadhaar 2345 6789 0124, SSN 123-45-6789, IBAN GB82 WEST 1234 5698 7654 32."
        val found = SensitiveDataFinder.findIn(text)
        assertEquals(
            listOf(
                Kind.EMAIL to "jane.doe@example.com",
                Kind.ID to "GB82 WEST 1234 5698 7654 32",
                Kind.CARD to "4111 1111 1111 1111",
                Kind.ID to "2345 6789 0124",
                Kind.ID to "ABCPE1234F",
                Kind.ID to "123-45-6789",
                Kind.PHONE to "+91 98765 43210",
            ),
            found
        )
    }

    @Test
    fun commonPhoneFormats() {
        for (phone in listOf("9876543210", "(555) 123-4567", "+44 20 7946 0958", "020 7946 0958", "+1-555-123-4567")) {
            assertEquals(phone, listOf(Kind.PHONE to phone), SensitiveDataFinder.findIn("Call $phone today"))
        }
    }

    @Test
    fun ordinaryNumbersAreNotSuggested() {
        val text = "Invoice 1234567, order 2026-12-02 10:30, total 1,234,567.89, years 2019 2020 2021, " +
            "pi 3.14159265358979, card-like 4111 1111 1111 1112, ref 0000000000, date 02.12.2026 14 30"
        assertEquals(emptyList<Pair<Kind, String>>(), SensitiveDataFinder.findIn(text))
    }

    @Test
    fun repeatsAreCountedAndFrequentOnesComeFirst() {
        val found = SensitiveDataFinder.find(listOf("a@b.co and c@d.org", "c@d.org again", "", "c@d.org"))
        assertEquals(listOf(Kind.EMAIL to "c@d.org", Kind.EMAIL to "a@b.co"), found.map { it.kind to it.text })
        assertEquals(listOf(3, 1), found.map { it.count })
    }

    @Test
    fun addingSuggestionsKeepsTheTypedWordsAndSkipsRepeats() {
        assertEquals("a@b.co\n9876543210", appendRedactTerms("", listOf("a@b.co", "9876543210")))
        assertEquals("Secret\na@b.co", appendRedactTerms("Secret\n", listOf("A@B.CO".lowercase(), "secret")))
        assertEquals("x, y", appendRedactTerms("x, y", listOf("Y", "x")))
    }
}
