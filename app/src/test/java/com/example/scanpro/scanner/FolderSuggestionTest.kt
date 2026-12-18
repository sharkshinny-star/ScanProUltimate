package com.example.scanpro.scanner

import com.example.scanpro.model.ScanMode
import com.example.scanpro.scanner.FolderSuggestion.Reason
import com.example.scanpro.scanner.FolderSuggestion.Sample
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W5-B: the folder suggested for a new scan comes only from the folders on offer, and only when the history is clear. */
class FolderSuggestionTest {
    private val folders = listOf("Bills", "Expenses", "Work", "Tax")

    private fun receipts(folder: String, n: Int) = List(n) { Sample(folder, "Receipt $it", ScanMode.RECEIPT) }

    @Test fun receiptsGoToTheFolderMostReceiptsWentTo() {
        val history = receipts("Expenses", 6) + receipts("Work", 1) + receipts("", 2)
        val s = FolderSuggestion.suggest(ScanMode.RECEIPT, "", history, folders)
        assertEquals(FolderSuggestion.Suggestion("Expenses", Reason.SAME_KIND), s)
    }

    @Test fun aKindNeedsEnoughScansAndAClearMajority() {
        // Two is not a habit yet.
        assertNull(FolderSuggestion.suggest(ScanMode.RECEIPT, "", receipts("Expenses", 2), folders))
        // Three in a folder, but ten more were left in no folder: most receipts are not filed, so nothing is suggested.
        assertNull(FolderSuggestion.suggest(ScanMode.RECEIPT, "", receipts("Expenses", 3) + receipts("", 10), folders))
        // Evenly split between two folders: not clear.
        assertNull(FolderSuggestion.suggest(ScanMode.RECEIPT, "", receipts("Expenses", 3) + receipts("Work", 3), folders))
        // Plain documents have no kind to go by.
        assertNull(FolderSuggestion.suggest(ScanMode.DOCUMENT, "", List(8) { Sample("Work", "Doc $it", ScanMode.DOCUMENT) }, folders))
        // Other kinds do not count: receipts in Expenses say nothing about an ID card.
        assertNull(FolderSuggestion.suggest(ScanMode.ID_CARD, "", receipts("Expenses", 6), folders))
    }

    @Test fun aNameLikeAnEarlierDocumentsNameSuggestsItsFolder() {
        val history = listOf(
            Sample("Bills", "Airtel broadband bill – Nov", ScanMode.DOCUMENT),
            Sample("Work", "Offer letter – Infosys", ScanMode.DOCUMENT),
            Sample("Tax", "Form 16 2025", ScanMode.DOCUMENT)
        )
        assertEquals(
            FolderSuggestion.Suggestion("Bills", Reason.SIMILAR_NAME),
            FolderSuggestion.suggest(ScanMode.DOCUMENT, "Airtel bill – Dec", history, folders)
        )
        // The name beats the kind.
        assertEquals(
            FolderSuggestion.Suggestion("Bills", Reason.SIMILAR_NAME),
            FolderSuggestion.suggest(ScanMode.RECEIPT, "Airtel", history + receipts("Expenses", 6), folders)
        )
    }

    @Test fun datesMonthsAndAutomaticWordsNameNothing() {
        val history = listOf(Sample("Work", "Scan 12 Nov 2026", ScanMode.DOCUMENT), Sample("Tax", "Document 2026-12-16", ScanMode.DOCUMENT))
        assertNull(FolderSuggestion.suggest(ScanMode.DOCUMENT, "Scan 18 Dec 2026", history, folders))
        // One short shared word is chance; a long one (a shop, a company) or two words is not.
        val short = listOf(Sample("Work", "Tax slip", ScanMode.DOCUMENT))
        assertNull(FolderSuggestion.suggest(ScanMode.DOCUMENT, "Tax", short, folders))
        assertEquals("Work", FolderSuggestion.suggest(ScanMode.DOCUMENT, "Tax slip", short, folders)?.folder)
    }

    @Test fun twoFoldersEquallyLikelyByNameGiveNoNameSuggestion() {
        val history = listOf(Sample("Bills", "Airtel bill", ScanMode.DOCUMENT), Sample("Work", "Airtel quote", ScanMode.DOCUMENT))
        assertNull(FolderSuggestion.suggest(ScanMode.DOCUMENT, "Airtel", history, folders))
        // The more convincing folder wins when one has more to show.
        assertEquals("Bills", FolderSuggestion.suggest(ScanMode.DOCUMENT, "Airtel", history + Sample("Bills", "Airtel bill Oct", ScanMode.DOCUMENT), folders)?.folder)
    }

    @Test fun aFolderNotOnOfferIsNeverSuggestedAndNothingInItCounts() {
        // "Private" is a locked folder that is still closed: it is not in the list a scan can be saved into.
        val history = List(8) { Sample("Private", "Airtel bill $it", ScanMode.RECEIPT) } + receipts("Expenses", 3)
        assertNull(FolderSuggestion.suggest(ScanMode.DOCUMENT, "Airtel bill", history, folders))
        // Its receipts are ignored altogether: three in Expenses, nothing else visible, so Expenses it is.
        assertEquals("Expenses", FolderSuggestion.suggest(ScanMode.RECEIPT, "", history, folders)?.folder)
        // A folder that was deleted since is not offered either.
        assertNull(FolderSuggestion.suggest(ScanMode.RECEIPT, "", receipts("Old", 6), folders))
    }

    @Test fun theFoldersOwnSpellingIsReturnedAndAChosenFolderEndsTheSuggestion() {
        val history = receipts("expenses ", 4)
        assertEquals("Expenses", FolderSuggestion.suggest(ScanMode.RECEIPT, "", history, folders)?.folder)
        assertNull(FolderSuggestion.suggest(ScanMode.RECEIPT, "", history, folders, current = "Tax"))
        assertNull(FolderSuggestion.suggest(ScanMode.RECEIPT, "", history, emptyList()))
    }

    @Test fun indianScriptNamesAreComparedToo() {
        val history = listOf(Sample("Bills", "बिजली बिल नवंबर", ScanMode.DOCUMENT))
        assertEquals("Bills", FolderSuggestion.suggest(ScanMode.DOCUMENT, "बिजली बिल दिसंबर", history, folders)?.folder)
    }

    @Test fun whateverTheHistoryTheAnswerIsAFolderOnOfferOrNothing() {
        val rnd = Random(11)
        val names = listOf("Airtel bill", "Receipt Reliance", "Form 16", "Offer letter", "Scan 12 Nov", "Hotel invoice", "Rent receipt", "")
        val places = folders + listOf("", "Private", "Old", "bills")
        repeat(300) {
            val history = List(rnd.nextInt(0, 40)) { Sample(places.random(rnd), names.random(rnd), ScanMode.entries.random(rnd)) }
            val offered = folders.shuffled(rnd).take(rnd.nextInt(0, folders.size + 1))
            val s = FolderSuggestion.suggest(ScanMode.entries.random(rnd), names.random(rnd), history, offered)
            assertTrue("$s is not in $offered", s == null || s.folder in offered)
        }
    }
}
