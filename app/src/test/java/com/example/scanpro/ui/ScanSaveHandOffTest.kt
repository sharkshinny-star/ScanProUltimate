package com.example.scanpro.ui

import com.example.scanpro.navigation.ScanProDestinations
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A scan being saved must be visible wherever the person lands after the scanner closes (after-scan audit, 2026-12-16),
 * and since U29 that is "Saving your scan", not a detour through Home.
 */
class ScanSaveHandOffTest {
    @Test fun everyTabHandsOverToTheSavingScreen() {
        ScanProDestinations.topLevel.forEach { assertTrue("$it", savingScreenFor(it)) }
    }

    @Test fun screensInUseOrAlreadyTheAnswerStay() {
        assertFalse("a document being read is not left", savingScreenFor(ScanProDestinations.DOCUMENT))
        assertFalse("nor the camera, when the next scan has already begun", savingScreenFor(ScanProDestinations.CAMERA_ROUTE))
        assertFalse("the saving screen is already on", savingScreenFor(ScanProDestinations.SAVING_SCAN_ROUTE))
        assertFalse(savingScreenFor(null))
    }

    @Test fun aFinishedScanOpensFromTabsAndFromTheSavingScreenOnly() {
        ScanProDestinations.topLevel.forEach { assertTrue("$it", opensSavedScanFrom(it)) }
        assertTrue(opensSavedScanFrom(ScanProDestinations.SAVING_SCAN_ROUTE))
        assertTrue(opensSavedScanFrom(null))
        assertFalse("editing a document is not interrupted", opensSavedScanFrom(ScanProDestinations.DOCUMENT))
        assertFalse(opensSavedScanFrom(ScanProDestinations.CAMERA_ROUTE))
        assertFalse(opensSavedScanFrom(ScanProDestinations.KEPT_SCANS))
    }
}
