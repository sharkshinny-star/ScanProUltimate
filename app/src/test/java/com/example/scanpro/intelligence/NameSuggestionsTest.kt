package com.example.scanpro.intelligence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** W4-D: the names offered under the Name field. */
class NameSuggestionsTest {
    private val today = CalendarDate(2026, 12, 17)
    private fun names(text: String) = DocumentIntelligenceEngine.nameSuggestions(text, today)

    @Test
    fun `a receipt offers kind, shop and date first`() {
        val n = names("BLUE BOTTLE COFFEE\nLatte 4.50\nCroissant 3.20\nSubtotal 7.70\nTotal $8.37\nThank you\n12/12/2026")
        assertEquals("Receipt · Blue Bottle Coffee · 12 Dec", n.first())
        assertTrue(n.contains("Receipt · Blue Bottle Coffee · $8.37"))
        assertEquals(3, n.size)
    }

    @Test
    fun `a date in another year keeps its year`() {
        val n = names("CORNER SHOP\nTotal £4.00\nThank you\n03/05/2025")
        assertEquals("Receipt · Corner Shop · 3 May 2025", n.first())
    }

    @Test
    fun `an invoice offers its number first`() {
        val n = names("ACME TRADERS\nTAX INVOICE\nInvoice No: INV-2041\nInvoice Date: 05/12/2026\nGSTIN: 27AAPFU0939F1ZV\nTotal Amount: INR 2,360.00")
        assertEquals("Invoice INV-2041", n.first())
        assertTrue(n.any { it.startsWith("Invoice · Acme Traders") })
        assertTrue(n.size <= 3)
    }

    @Test
    fun `a letter offers who it is from, by signature`() {
        val n = names("Dear Mr Rao,\nSubject: Renewal of lease\nThe lease ends on 31 March.\nSincerely,\nPriya Raman")
        assertEquals("Letter from Priya Raman", n.first())
        assertTrue(n.contains("Letter · Renewal of lease"))
    }

    @Test
    fun `an identity document gets its type only, never a name or number`() {
        val n = names("REPUBLIC OF INDIA\nPassport\nName: Priya Raman\nPassport No: Z1234567\nDate of birth 01/02/1990\nNationality Indian")
        assertEquals(listOf("ID · Passport"), n)
    }

    @Test
    fun `no text, no suggestions, and never more than three`() {
        assertEquals(emptyList<String>(), names(""))
        assertEquals(emptyList<String>(), names("   \n "))
        assertTrue(names("BLUE BOTTLE COFFEE\nTotal $8.37\n12/12/2026").size <= 3)
    }

    @Test
    fun `suggestions are single lines of a sensible length`() {
        val long = "A".repeat(200) + " TRADING COMPANY\nTotal $8.37\n12/12/2026"
        names(long).forEach { assertTrue(it, it.length <= 72); assertFalse(it.contains('\n')) }
    }

    @Test
    fun `a long shop name is cut at a word, not dropped`() {
        val n = names("THE VERY LONG NAMED BLUE BOTTLE COFFEE AND TEA ROASTERS\nTotal $8.37\n12/12/2026")
        assertEquals("Receipt · The Very Long Named Blue Bottle · 12 Dec", n.first())
    }

    @Test
    fun `a scan made as an ID card is offered its type only, whatever could be read`() {
        fun card(text: String) = DocumentIntelligenceEngine.nameSuggestions(text, today, mode = com.example.scanpro.model.ScanMode.ID_CARD)
        assertEquals(listOf("ID document"), card("RAVI KUMAR\n12 Mar 2026"))
        assertEquals(listOf("ID · Driving licence"), card("Driving Licence\nRAVI KUMAR\n12 Mar 2026"))
    }

    @Test
    fun `an Aadhaar number or a birth date never puts a name or the date in a suggestion`() {
        // 2345 6789 0124 passes the Aadhaar check digit.
        assertEquals(listOf("ID document"), names("RAVI KUMAR\n2345 6789 0124"))
        assertTrue(names("School leaving form\nBorn 12 Mar 2026").none { "12 Mar" in it })
    }

    @Test
    fun `a dollar invoice reads its date as the reminder does`() {
        assertTrue(names("ACME TRADERS\nInvoice No: INV-2041\nDate 03/04/2026\nTotal \$25.00").any { it.endsWith("4 Mar") })
        assertTrue(names("ACME TRADERS\nInvoice No: INV-2041\nDate 03/04/2026\nTotal S\$25.00").any { it.endsWith("3 Apr") })
    }
}
