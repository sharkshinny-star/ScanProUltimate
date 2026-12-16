package com.example.scanpro.ui

import com.example.scanpro.navigation.ScanProDestinations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A scan being saved must be visible wherever the person lands after the scanner closes (after-scan audit, 2026-12-16):
 * Tools and Settings show no progress for it, so Home, which does, takes over; every other screen stays.
 */
class ScanSaveTabTest {
    @Test fun toolsAndSettingsHandOverToHome() {
        assertEquals(ScanProDestinations.HOME, tabShowingScanSave(ScanProDestinations.TOOLS))
        assertEquals(ScanProDestinations.HOME, tabShowingScanSave(ScanProDestinations.SETTINGS))
    }

    @Test fun screensThatShowTheWorkOrAreInUseStay() {
        assertNull(tabShowingScanSave(ScanProDestinations.HOME))
        assertNull(tabShowingScanSave(ScanProDestinations.FILES))
        assertNull("a document being read is not left", tabShowingScanSave(ScanProDestinations.DOCUMENT))
        assertNull("nor the camera, when the next scan has already begun", tabShowingScanSave(ScanProDestinations.CAMERA_ROUTE))
        assertNull(tabShowingScanSave(null))
    }
}
