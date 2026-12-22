package com.example.scanpro.imaging

import com.example.scanpro.model.ScanMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartTitleTest {
    @Test
    fun `invoice title is concise and classified`() {
        val value = SmartTitle.fromOcr("ACME SERVICES\nTax Invoice\nAmount INR 900", "Fallback")
        assertTrue(value.startsWith("Invoice"))
        assertTrue(value.length <= 72)
    }

    @Test
    fun `falls back when OCR has no useful line`() {
        assertEquals("Fallback", SmartTitle.fromOcr("x\n1", "Fallback"))
    }

    @Test
    fun `receipt is named by kind, shop and date`() {
        val text = "Receipt\nBlue Bottle Coffee\n12 Market St\nDate: 03/10/2026\nLatte 4.50\nTotal $4.50\nCash 5.00\nChange 0.50\nThank you"
        assertEquals("Receipt – Blue Bottle Coffee – 03-10-2026", SmartTitle.fromOcr(text, "Fallback"))
    }

    @Test
    fun `invoice skips generic headings and picks the issuer`() {
        val text = "TAX INVOICE\nNorthwind Traders Pvt Ltd\nGSTIN 29ABCDE1234F1Z5\nInvoice No: INV-2041\nDate 12 Mar 2026\nSubtotal 900\nAmount due INR 1,062"
        assertEquals("Invoice – Northwind Traders Pvt Ltd – 12 Mar 2026", SmartTitle.fromOcr(text, "Fallback"))
    }

    @Test
    fun `letter uses its subject line`() {
        val text = "Dear Ms Rao,\nSubject: Renewal of lease\nPlease find attached the renewal terms.\nSincerely,\nAnand"
        assertEquals("Letter – Renewal of lease", SmartTitle.fromOcr(text, "Fallback"))
    }

    @Test
    fun `identity documents never put the name or number in the title`() {
        val text = "REPUBLIC OF INDIA\nPassport\nSurname SHARMA\nGiven names PRIYA\nNationality INDIAN\nDate of birth 01/02/1990\nP1234567"
        assertEquals("ID – Passport", SmartTitle.fromOcr(text, "Fallback"))
    }

    @Test
    fun `long titles are cut at a word boundary`() {
        val text = "Receipt\n" + "Very Long Restaurant Name With Many Words Going On And On Forever Bistro\nTotal 9.00 cash change"
        val title = SmartTitle.fromOcr(text, "Fallback")
        assertTrue(title.length <= 72)
        assertFalse(title.endsWith(" "))
    }

    @Test
    fun `an ID card without the usual words is still named by type only`() {
        val aadhaar = "Government of India\nRavi Kumar\nDOB: 15/08/1990\nMale"
        assertEquals("ID document", SmartTitle.fromOcr(aadhaar, "Fallback"))
        assertEquals("ID document", SmartTitle.fromOcr("Government of India\nRavi Kumar\n2345 6789 0124", "Fallback"))
        assertEquals("ID document", SmartTitle.fromOcr("INCOME TAX DEPARTMENT\nRAVI KUMAR\nABCPK1234F\n15/08/1990", "Fallback"))
        // Twelve digits that are no Aadhaar number, and an ordinary letter from the government, are not taken for a card.
        assertEquals("Government of India", SmartTitle.fromOcr("Government of India\n2345 6789 0123", "Fallback"))
    }

    @Test
    fun `a birth date is never part of a title`() {
        val title = SmartTitle.fromOcr("Receipt\nCity Clinic\nBorn 15/08/1990\nTotal 9.00 cash", "Fallback")
        assertEquals("Receipt \u2013 City Clinic", title)
    }

    @Test
    fun `a scan made as an ID card gets no title from its text`() {
        val text = "RAVI KUMAR\n12 Mar 2026"
        assertEquals(null, SmartTitle.forScan(text, ScanMode.ID_CARD, autoTitle = true))
        assertEquals("RAVI KUMAR \u2013 12 Mar 2026", SmartTitle.forScan(text, ScanMode.DOCUMENT, autoTitle = true))
        assertEquals(null, SmartTitle.forScan(text, ScanMode.DOCUMENT, autoTitle = false))
    }
}
