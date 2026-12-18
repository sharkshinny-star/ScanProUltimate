package com.example.scanpro.intelligence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** A receipt needs real evidence (owner, 2026-12-18: a laptop-screen photo was named "Receipt"). */
class ReceiptKindTest {
    @Test fun oneReceiptWordOnAScreenIsNotAReceipt() {
        val screen = "Ran 2 commands\nChanged 5 files\nTotal tests run\nShow 2 more\nQueue a message"
        assertNotEquals(DocumentKind.RECEIPT, DocumentIntelligenceEngine.analyze(screen).kind)
    }

    @Test fun oneWordBesideAnAmountIsAReceipt() {
        assertEquals(DocumentKind.RECEIPT, DocumentIntelligenceEngine.analyze("Coffee house\nLatte\nTotal ₹ 180").kind)
    }

    @Test fun twoReceiptWordsAreAReceipt() {
        assertEquals(DocumentKind.RECEIPT, DocumentIntelligenceEngine.analyze("Corner shop\nCash 200\nChange 20\nThank you").kind)
    }
}
