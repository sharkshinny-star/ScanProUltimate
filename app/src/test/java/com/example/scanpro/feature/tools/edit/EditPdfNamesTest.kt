package com.example.scanpro.feature.tools.edit

import org.junit.Assert.assertEquals
import org.junit.Test

/** The names Edit PDF shortens itself: the typed Save name and the name of a recovered working copy. */
class EditPdfNamesTest {
    private val letters = "a".repeat(79)
    private val emoji = "\uD83D\uDCC4"

    @Test fun aSaveNameIsNeverCutInTheMiddleOfAnEmoji() {
        assertEquals(letters, typedSaveName(letters + emoji))
        assertEquals("a".repeat(78) + emoji, typedSaveName("a".repeat(78) + emoji + "b"))
    }

    @Test fun aSaveNameStaysOnOneLineAndWithinItsLimit() {
        assertEquals("Rent 2025", typedSaveName("Rent\n2025"))
        assertEquals(80, typedSaveName("a".repeat(200)).length)
    }

    @Test fun aWorkingCopyNameIsNeverCutInTheMiddleOfAnEmoji() {
        assertEquals(letters, workingCopyTitle("$letters$emoji.pdf"))
    }

    @Test fun aWorkingCopyNameKeepsItsRules() {
        assertEquals("a_b", workingCopyTitle(" a/b. .pdf"))
        assertEquals("PDF", workingCopyTitle(null))
        assertEquals("PDF", workingCopyTitle(" .pdf"))
    }
}
