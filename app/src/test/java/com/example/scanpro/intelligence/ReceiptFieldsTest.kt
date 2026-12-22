package com.example.scanpro.intelligence

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W8-A: what is read from a receipt's text, on realistic Indian and UK receipts, with the mistakes OCR makes. */
class ReceiptFieldsTest {
    private val today = CalendarDate(2026, 12, 17)

    private val indianRestaurant = """
        SHRI SAGAR RESTAURANT
        12, MG Road, Bengaluru - 560001
        Tel: 080 2558 1234
        GSTIN: 29AABCT1332L1ZA
        Bill No: 4521      Date: 14/11/2026
        Masala Dosa x2        160.00
        Filter Coffee x2       80.00
        Thali x3              660.00
        Sub Total             900.00
        CGST 2.5%              22.50
        SGST 2.5%              22.50
        Round off               0.00
        Grand Total        ₹  945.00
        Thank you, visit again
    """.trimIndent()

    @Test
    fun `an Indian restaurant bill gives merchant, date, grand total, rupees and a valid GSTIN`() {
        val f = ReceiptParser.parse(indianRestaurant, today)
        assertEquals("Shri Sagar Restaurant", f.merchant)
        assertEquals(CalendarDate(2026, 11, 14), f.date)
        assertEquals(BigDecimal("945.00"), f.total)
        assertEquals("₹ 945.00", f.totalText)
        assertEquals("INR", f.currency)
        assertEquals("29AABCT1332L1ZA", f.gstin)
    }

    @Test
    fun `OCR noise in the keyword, the digits and the GSTIN is read through`() {
        val noisy = """
            Reliance Fresh
            GSTIN : O7AAACG2115R1ZJ
            Dt: 02-12-26
            Atta 5kg      Rs. 245.00
            T0TAL         Rs 1,2O0.00/-
        """.trimIndent()
        val f = ReceiptParser.parse(noisy, today)
        assertEquals("Reliance Fresh", f.merchant)
        assertEquals(CalendarDate(2026, 12, 2), f.date)
        assertEquals(BigDecimal("1200.00"), f.total)
        assertEquals("INR", f.currency)
        assertEquals("a letter O read for the 0 of the state code is put right, because the check then passes", "07AAACG2115R1ZJ", f.gstin)
    }

    @Test
    fun `a bill in Devanagari digits and a Hindi total label`() {
        val bilingual = "श्री गणेश स्टोर्स\nदिनांक: १२/१२/२०२६\nचीनी ०२.००\nकुल ₹ ४५०.००"
        val f = ReceiptParser.parse(bilingual, today)
        assertEquals(CalendarDate(2026, 12, 12), f.date)
        assertEquals(BigDecimal("450.00"), f.total)
        assertEquals("INR", f.currency)
    }

    @Test
    fun `a total printed without decimals or a sign is read on a grand total line, and a lone item count is not a total`() {
        val f = ReceiptParser.parse("Sweet Corner\nGrand Total 1180\nTotal Items 3", today)
        assertEquals(BigDecimal("1180"), f.total)
        assertNull(ReceiptParser.parse("Sweet Corner\nTotal Items 3", today).total)
    }

    @Test
    fun `payment terms and due dates are not read as the total (M1)`() {
        val terms = ReceiptParser.parse("Sweet Corner\nGrand Total ₹1,180.00\nBalance due within 30 days", today)
        assertEquals(BigDecimal("1180.00"), terms.total)
        assertNull(ReceiptParser.parse("Sweet Corner\nAmount due by 15-01-2027", today).total)
        assertNull(ReceiptParser.parse("Sweet Corner\nAmount due by 15-01-2027\nPlease pay promptly", today).total)
        assertNull(ReceiptParser.parse("Sweet Corner\nTotal due date 12.01.2027", today).total)
        assertNull(ReceiptParser.parse("Sweet Corner\nBalance due within 30 days", today).total)
        // A better total beats a bare whole number on a due line; with nothing better, the whole number is the fallback.
        assertEquals(BigDecimal("1180.00"), ReceiptParser.parse("Sweet Corner\nTotal 1,180.00\nBalance due 30 days", today).total)
        assertEquals(BigDecimal("1180"), ReceiptParser.parse("Sweet Corner\nBalance due 1180", today).total)
    }

    @Test
    fun `refunds are negative amounts (m4)`() {
        assertEquals(BigDecimal("-500.00"), ReceiptParser.parse("Sweet Corner\nTOTAL -500.00", today).total)
        assertEquals(BigDecimal("-500.00"), ReceiptParser.parse("Sweet Corner\nGrand Total (500.00)", today).total)
        val dbg = ReceiptParser.parse("Sweet Corner\nTOTAL ₹-500.00", today)
        assertEquals(dbg.toString(), BigDecimal("-500.00"), dbg.total)
        assertEquals(BigDecimal("500.00"), ReceiptParser.parse("Sweet Corner\nTOTAL - 500.00", today).total)
    }

    @Test
    fun `European thousands and decimal comma (m5)`() {
        val f = ReceiptParser.parse("Café Central\nTOTAL € 1.234,56", today)
        assertEquals(BigDecimal("1234.56"), f.total)
        assertEquals("EUR", f.currency)
        assertEquals(BigDecimal("1180.00"), ReceiptParser.parse("Shop\nTotal ₹ 1,180.00", today).total)
    }

    @Test
    fun `a quantity and a total on one line still give the total (m6)`() {
        assertEquals(BigDecimal("1180.00"), ReceiptParser.parse("Sweet Corner\nTotal Qty: 5   Total Amt: 1,180.00", today).total)
        assertNull(ReceiptParser.parse("Sweet Corner\nTotal Qty: 5   Sub Total 1,180.00", today).total)
    }

    private val ukReceipt = """
        TESCO EXPRESS
        Unit 4, High Street
        London N1 9GU
        VAT No: GB 220 4302 31
        12/12/2026 14:35
        Meal Deal             £3.65
        Oat Milk 1L           £1.80
        SUBTOTAL              £5.45
        TOTAL TO PAY          £5.45
        Card Payment          £5.45
        VAT 20%               £0.91
    """.trimIndent()

    @Test
    fun `a UK till receipt gives pounds, the date and no GSTIN`() {
        val f = ReceiptParser.parse(ukReceipt, today)
        assertEquals("Tesco Express", f.merchant)
        assertEquals(CalendarDate(2026, 12, 12), f.date)
        assertEquals(BigDecimal("5.45"), f.total)
        assertEquals("GBP", f.currency)
        assertNull(f.gstin)
    }

    @Test
    fun `a pound total with letters misread as digits`() {
        val f = ReceiptParser.parse("Greggs\n03 Dec 2026\nTOTAL  £l2.4O", today)
        assertEquals(BigDecimal("12.40"), f.total)
        assertEquals("GBP", f.currency)
        assertEquals(CalendarDate(2026, 12, 3), f.date)
    }

    @Test
    fun `dollars and euros, and a decimal comma`() {
        val us = ReceiptParser.parse("BLUE BOTTLE COFFEE\nLatte 4.50\nSubtotal 7.70\nTotal \$8.37\nThank you\n03/10/2026", today)
        assertEquals("Blue Bottle Coffee", us.merchant)
        assertEquals(BigDecimal("8.37"), us.total)
        assertEquals("USD", us.currency)
        assertEquals("a dollar receipt writes the month first", CalendarDate(2026, 3, 10), us.date)
        val eu = ReceiptParser.parse("Café Central\nTotal 12,40 €", today)
        assertEquals(BigDecimal("12.40"), eu.total)
        assertEquals("EUR", eu.currency)
    }

    @Test
    fun `a due date is not the purchase date, and a future date is never one`() {
        val f = ReceiptParser.parse("Broadband Ltd\nInvoice date 01/12/2026\nDue date 31/12/2026\nTotal due £30.00", today)
        assertEquals(CalendarDate(2026, 12, 1), f.date)
        assertNull(ReceiptParser.parse("Shop\nValid until 31/12/2026\nTotal £3.00", today).date)
    }

    @Test
    fun `text with nothing to read gives nothing, not guesses`() {
        assertTrue(ReceiptParser.parse("", today).isEmpty)
        assertTrue(ReceiptParser.parse("   \n  ", today).isEmpty)
        val f = ReceiptParser.parse("Dear Sir,\nI write to confirm our meeting.", today)
        assertNull(f.total)
        assertNull(f.currency)
        assertNull(f.gstin)
    }

    @Test
    fun `GSTIN checksum accepts real numbers and rejects a changed character`() {
        listOf("27AAPFU0939F1ZV", "07AAACG2115R1ZJ", "29AABCT1332L1ZA", "33AAACR5055K1ZE", "36AAACS8577K2ZP").forEach { assertTrue(it, Gstin.isValid(it)) }
        assertFalse("check character wrong", Gstin.isValid("27AAPFU0939F1ZW"))
        assertFalse("one digit changed", Gstin.isValid("27AAPFU0938F1ZV"))
        assertFalse("state code 00", Gstin.isValid("00AAPFU0939F1ZV"))
        assertFalse("14th character must be Z", Gstin.isValid("27AAPFU0939F1AV"))
        assertFalse("too short", Gstin.isValid("27AAPFU0939F1Z"))
        assertEquals('V', Gstin.checkChar("27AAPFU0939F1Z"))
    }

    @Test
    fun `a GSTIN is found after a label with spaces, or bare, and a bad one is dropped`() {
        assertEquals("27AAPFU0939F1ZV", Gstin.find("GST No. 27 AAPFU 0939 F1ZV\nother"))
        assertEquals("27AAPFU0939F1ZV", Gstin.find("Supplier\n27AAPFU0939F1ZV\nPune"))
        assertEquals("27AAPFU0939F1ZV", Gstin.find("GSTIN/UIN: 27AAPFU0939F1ZV"))
        assertNull(Gstin.find("GSTIN: 27AAPFU0939F1ZX"))
        assertNull(Gstin.find("Invoice INV20261217ABCD1 total 100"))
    }

    @Test
    fun `an Indian invoice with an invoice number and a rupee total`() {
        val invoice = "ACME TRADERS PVT LTD\nTAX INVOICE\nInvoice No: INV-2041\nInvoice Date: 05/12/2026\nGSTIN: 27AAPFU0939F1ZV\nTotal Amount: INR 2,360.00"
        val f = ReceiptParser.parse(invoice, today)
        assertEquals("Acme Traders PVT LTD", f.merchant)
        assertEquals(BigDecimal("2360.00"), f.total)
        assertEquals("INR", f.currency)
        assertEquals(CalendarDate(2026, 12, 5), f.date)
        assertEquals("27AAPFU0939F1ZV", f.gstin)
    }

    @Test
    fun `a total with dots between the thousands is read whole or not at all`() {
        val euros = ReceiptParser.parse("Hotel Adler\nTotal 1.234 \u20ac", today)
        assertEquals(BigDecimal("1234"), euros.total)
        assertEquals("1.234", euros.totalText)
        assertEquals(BigDecimal("1234.56"), ReceiptParser.parse("Hotel Adler\nTotal 1.234,56 \u20ac", today).total)
        // Could be twelve and a half with three decimals or twelve thousand five hundred: no total, never 500.
        assertEquals(null, ReceiptParser.parse("Corner Shop\nGrand Total 12.500", today).total)
    }

    @Test
    fun `a receipt in dollars writes the month first`() {
        assertEquals(CalendarDate(2026, 3, 4), ReceiptParser.parse("Joe's Diner\n03/04/2026\nTotal \$12.50", today).date)
        assertEquals(CalendarDate(2026, 4, 3), ReceiptParser.parse("Joe's Diner\n03/04/2026\nTotal \u00a312.50", today).date)
    }

    @Test
    fun `the tax or the cash after the total on its line is not the total`() {
        fun total(line: String) = ReceiptParser.parse("Corner Shop\n$line", today).total
        assertEquals(BigDecimal("12.00"), total("TOTAL £12.00 (VAT £2.00)"))
        assertEquals(BigDecimal("590.00"), total("Grand Total ₹590.00 incl. GST ₹90.00"))
        assertEquals(BigDecimal("590"), total("Grand Total 590 GST 90"))
        assertEquals(BigDecimal("25.00"), total("Total 25.00 Cash 50.00"))
        assertEquals(BigDecimal("590.00"), total("Total 500.00 CGST 45.00 SGST 45.00 590.00"))
        assertEquals(BigDecimal("590.00"), total("Total 590.00\nGST Total 90.00"))
    }

    @Test
    fun `a receipt in another country's dollars writes the day first`() {
        assertEquals(CalendarDate(2026, 4, 3), ReceiptParser.parse("Corner Cafe\nABN 12 345 678 901\n03/04/2026\nTotal \$12.50", today).date)
    }
}
