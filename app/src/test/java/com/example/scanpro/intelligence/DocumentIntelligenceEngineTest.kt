package com.example.scanpro.intelligence

import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentIntelligenceEngineTest {
    @Test
    fun `invoice facts remain exact OCR substrings`() {
        val text = """
            TAX INVOICE
            Invoice No: INV-8831
            Date 08/10/2026
            Amount Due INR 12,450.00
            billing@example.com
        """.trimIndent()

        val insights = DocumentIntelligenceEngine.analyze(text)

        assertEquals(DocumentKind.INVOICE, insights.kind)
        assertTrue(insights.amounts.contains("INR 12,450.00"))
        assertTrue(insights.dates.contains("08/10/2026"))
        assertTrue(insights.emails.contains("billing@example.com"))
        assertTrue(insights.references.contains("INV-8831"))
    }

    @Test
    fun `action items are copied from OCR instead of invented`() {
        val text = "Please send the signed agreement by Friday.\nReference ABC-9911"
        val insights = DocumentIntelligenceEngine.analyze(text)
        assertTrue(insights.actionItems.contains("Please send the signed agreement by Friday."))
    }

    @Test
    fun `question answering refuses unsupported answers`() {
        val text = "Order 7128 ships on 08/10/2026. Total INR 900."
        val answer = DocumentIntelligenceEngine.answer("What is the customer address?", text)
        // The refusal, not a passage: in the user's language on a device, the resource id in JVM tests.
        assertEquals(AppStrings.get(R.string.assistant_no_match), answer)
    }

    @Test
    fun `question answering resolves summary and total queries`() {
        val text = "TAX INVOICE\nNorthwind Traders Pvt Ltd\nGSTIN 29ABCDE1234F1Z5\nSubtotal INR 900\nAmount due INR 1,062"
        val summaryAnswer = DocumentIntelligenceEngine.answer("Give me a summary", text)
        assertTrue(summaryAnswer.contains("Northwind Traders") && summaryAnswer.contains("1,062"))

        val totalAnswer = DocumentIntelligenceEngine.answer("What is the total amount due?", text)
        assertEquals("Total: INR 1,062", totalAnswer)
    }

    @Test
    fun receiptSummaryNamesTheShopTotalAndDate() {
        val text = "Receipt\nBlue Bottle Coffee\n12 Market Street\nDate: 03/10/2026\nLatte 4.50\nSubtotal 7.75\nTax 0.62\nTotal $8.37\nCash 10.00\nChange 1.63\nThank you"
        assertEquals("Receipt from Blue Bottle Coffee · Total $8.37 · 03/10/2026", DocumentIntelligenceEngine.analyze(text).summary)
    }

    @Test
    fun invoiceSummaryUsesTheAmountDue() {
        val text = "TAX INVOICE\nNorthwind Traders Pvt Ltd\nGSTIN 29ABCDE1234F1Z5\nSubtotal INR 900\nAmount due INR 1,062"
        assertEquals("Invoice from Northwind Traders Pvt Ltd · Total INR 1,062", DocumentIntelligenceEngine.analyze(text).summary)
    }

    @Test
    fun aRealBusinessCardIsRecognised() {
        val text = "Asha Rao\nDirector, Rao & Sons\nMobile +91 98765 43210\nasha@raoandsons.in\nwww.raoandsons.in"
        assertEquals(DocumentKind.BUSINESS_CARD, DocumentIntelligenceEngine.analyze(text).kind)
    }

    @Test
    fun aPhotoOfALaptopIsNotABusinessCard() {
        // OCR of a keyboard and a screen: a row of single digits, a stray "manager" and "email", but no way to reach anyone.
        val text = "esc F1 F2 F3 tab caps lock shift control option command\n1 2 3 4 5 6 7 8 9 0\nQ W E R T Y U I O P\nemail manager mobile"
        assertTrue(DocumentIntelligenceEngine.analyze(text).kind != DocumentKind.BUSINESS_CARD)
    }

    @Test
    fun aLongPageWithAnEmailAddressIsNotABusinessCard() {
        val text = "Dear team, " + "please read the attached report carefully before the meeting. ".repeat(20) +
            "Questions to the manager at help@example.com or the mobile desk."
        assertTrue(DocumentIntelligenceEngine.analyze(text).kind != DocumentKind.BUSINESS_CARD)
    }

    @Test
    fun theTotalIsNotASavingTaxOrQuantityPrintedUnderIt() {
        assertEquals("\u20b9500.00", DocumentIntelligenceEngine.total("Total \u20b9500.00\nTotal Savings \u20b950.00"))
        assertEquals("1180.00", DocumentIntelligenceEngine.total("Grand Total 1180.00\nTotal GST 180.00"))
        assertEquals("1,180.00", DocumentIntelligenceEngine.total("Total Qty: 5 Total Amt: 1,180.00"))
        assertEquals(null, DocumentIntelligenceEngine.total("Subtotal 100.00"))
    }

    /** Tax, cash and change printed after the total on its line are not the total. */
    @Test
    fun theTotalIsReadBeforeTheTaxOrCashOnItsLine() {
        fun total(text: String) = DocumentIntelligenceEngine.total(text)
        assertEquals("£12.00", total("TOTAL £12.00 (VAT £2.00)"))
        assertEquals("₹590.00", total("Grand Total ₹590.00 incl. GST ₹90.00"))
        assertEquals("25.00", total("Total 25.00 Cash 50.00"))
        assertEquals("25.00", total("Total 25.00 Cash 50.00 Change 25.00"))
        assertEquals("£12.00", total("Total (incl. VAT 20%) £12.00"))
        assertEquals("1,180.00", total("TOTAL 3 ITEMS 1,180.00"))
        // The larger figure after the tax is the total with it.
        assertEquals("590.00", total("Total 500.00 GST 90.00 590.00"))
        assertEquals("£590.00", total("Total excl. VAT £500.00 incl. VAT £590.00"))
        assertEquals("590.00", total("Total 500.00 GST 90.00 Grand Total 590.00"))
    }

    @Test
    fun theTotalIsNotATaxOrSavingsTotalWithTheWordsTheOtherWayRound() {
        for (line in listOf("GST Total 90.00", "VAT Total 90.00", "Tax Total: 90.00", "Savings Total 90.00", "Qty Total 90.00")) {
            assertEquals(line, "590.00", DocumentIntelligenceEngine.total("Grand Total 590.00\n$line"))
        }
        assertEquals("590.00", DocumentIntelligenceEngine.total("Total tax invoice value 590.00"))
        assertEquals("590.00", DocumentIntelligenceEngine.total("Incl. GST Total 590.00"))
        assertEquals("45.00", DocumentIntelligenceEngine.total("3 Items Total 45.00"))
    }

    /** "1.234" is a thousand and more in euros: the whole number is read, or none. */
    @Test
    fun aTotalWithDotsBetweenTheThousandsIsReadWhole() {
        assertEquals("1.234 EUR", DocumentIntelligenceEngine.total("Total 1.234 EUR"))
        assertEquals("€1.234,56", DocumentIntelligenceEngine.total("Total €1.234,56"))
        assertEquals(null, DocumentIntelligenceEngine.total("Total £12.500"))
        assertEquals(listOf("€1.234,56", "1.234 EUR"), DocumentIntelligenceEngine.analyze("Room €1.234,56\nDeposit 1.234 EUR").amounts)
        assertEquals(listOf("₹1,18,000.50"), DocumentIntelligenceEngine.analyze("Paid ₹1,18,000.50 today").amounts)
    }

    /** F1020: made-up bill text, read row by row. */
    private val billText = """
        Green Valley Clinic
        Bill No   :   2304418876   Bill Date   :   12/03/2026
        Employee No   :   9876501234   Policy No   :   55501234567
        Phone   :   040 2345 6789
        Pay mode   :   Card
        Room charges   4,000.00
        Sub total   11,000.00
        Net amount   12,450.00
    """.trimIndent()

    @Test fun billAndPolicyNumbersAreNotPhoneNumbers() {
        assertEquals(listOf("040 2345 6789"), DocumentIntelligenceEngine.analyze(billText).phoneNumbers)
        assertEquals(listOf("+91 98765 43210"), DocumentIntelligenceEngine.analyze("Ring us on\n+91 98765 43210").phoneNumbers)
    }

    @Test fun theTotalIsTheRowThatSaysSo() {
        assertEquals("Net amount 12,450.00", DocumentIntelligenceEngine.analyze(billText).totals.first())
        assertTrue(DocumentIntelligenceEngine.analyze(billText).totals.none { it.startsWith("Sub") })
    }

    @Test fun labelsAndNumbersMakeNoSummaryAndNoTasks() {
        val found = DocumentIntelligenceEngine.analyze(billText)
        assertEquals("", found.summary)
        assertEquals(emptyList<String>(), found.actionItems)
        assertTrue(found.suggestedTags.none { it in setOf("document", "dated", "contact") })
    }

    @Test fun writingStillGetsASummary() {
        val letter = "The garden club meets every Tuesday evening in the old hall.\nPlease bring your own gloves and a small spade with you."
        val found = DocumentIntelligenceEngine.analyze(letter)
        assertTrue(found.summary.isNotBlank())
        assertTrue(found.actionItems.any { it.startsWith("Please bring") })
    }
}
