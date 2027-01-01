package com.example.scanpro.scanner

import com.example.scanpro.model.ScanMode
import com.example.scanpro.scanner.ui.ModeSwitch
import com.example.scanpro.scanner.ui.modeSwitch
import org.junit.Assert.assertEquals
import org.junit.Test

/** F1004, the owner's video: after the first page no other camera mode could be chosen. */
class ModeSwitchTest {
    private fun go(from: ScanMode?, to: ScanMode?, pages: Int = 1, retaking: Boolean = false, capturing: Boolean = false) = modeSwitch(from, to, pages, retaking, capturing)

    @Test fun anyModeIsFreeBeforeTheFirstPage() {
        val all = listOf(ScanMode.DOCUMENT, ScanMode.ID_CARD, ScanMode.BOOK, ScanMode.TEXT, null)
        for (a in all) for (b in all) assertEquals("$a to $b", if (a == b) ModeSwitch.STAY else ModeSwitch.GO, go(a, b, pages = 0))
    }

    @Test fun documentBookAndTextGoOnInTheSameScan() {
        val many = listOf(ScanMode.DOCUMENT, ScanMode.BOOK, ScanMode.TEXT)
        for (a in many) for (b in many) if (a != b) assertEquals(ModeSwitch.GO, go(a, b, pages = 3))
    }

    @Test fun anIdCardOrACodeAsksAboutThePagesFirst() {
        for (m in listOf(ScanMode.DOCUMENT, ScanMode.BOOK, ScanMode.TEXT)) {
            assertEquals(ModeSwitch.ASK, go(m, ScanMode.ID_CARD)); assertEquals(ModeSwitch.ASK, go(ScanMode.ID_CARD, m)); assertEquals(ModeSwitch.ASK, go(m, null))
        }
    }

    @Test fun nothingChangesDuringARetakeOrAShot() {
        assertEquals(ModeSwitch.LOCKED, go(ScanMode.DOCUMENT, ScanMode.BOOK, retaking = true))
        assertEquals(ModeSwitch.STAY, go(ScanMode.DOCUMENT, ScanMode.ID_CARD, capturing = true))
    }
}
