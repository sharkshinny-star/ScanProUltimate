package com.example.scanpro.feature.qr

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.example.scanpro.data.ScanHistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F433: "Clear all" in the QR history offers Undo, which puts every entry back at its old place. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class QrHistoryClearUndoTest {
    @get:Rule val rule = createComposeRule()

    private val saved = listOf(ScanHistoryEntry("https://example.org/a", 256, 8, 3L), ScanHistoryEntry("WIFI:S:home;;", 256, 9, 2L), ScanHistoryEntry("12345670", 32, 5, 1L))

    private fun clearThen(storageAvailable: Boolean, restored: MutableList<Pair<String, Int>>): () -> Int {
        var entries by mutableStateOf(saved)
        var cleared = 0
        rule.setContent {
            MaterialTheme {
                QrHistoryScreen(
                    entries = entries, saveHistory = true, onSaveHistoryChange = {}, onFavourite = { _, _ -> }, onRemove = {},
                    onClear = { cleared++; entries = emptyList() }, onBack = {}, storageAvailable = storageAvailable,
                    onRestore = { entry, index -> restored += entry.raw to index }
                )
            }
        }
        rule.onAllNodesWithText("Clear all").onFirst().performScrollTo().performClick()
        rule.waitForIdle()
        // The dialog's own "Clear all" is in another window; its place among the matches is not fixed.
        val matches = rule.onAllNodesWithText("Clear all")
        val count = matches.fetchSemanticsNodes().size
        rule.mainClock.autoAdvance = false
        for (i in 0 until count) { if (cleared == 0) runCatching { matches[i].performClick() }; rule.mainClock.advanceTimeBy(100) }
        rule.mainClock.advanceTimeBy(600)
        return { cleared }
    }

    @Test fun clearAllOffersUndoThatPutsEveryEntryBack() {
        val restored = ArrayList<Pair<String, Int>>()
        val cleared = clearThen(storageAvailable = true, restored)
        assertEquals(1, cleared())
        rule.onNodeWithText("History cleared").assertExists()
        rule.onNodeWithText("Undo").assertHeightIsAtLeast(36.dp).performClick()
        rule.mainClock.advanceTimeBy(600)
        assertEquals(saved.mapIndexed { index, entry -> entry.raw to index }, restored)
    }

    @Test fun withoutUndoNothingIsPutBack() {
        val restored = ArrayList<Pair<String, Int>>()
        val cleared = clearThen(storageAvailable = true, restored)
        rule.mainClock.advanceTimeBy(30_000)
        assertEquals(1, cleared())
        assertEquals(emptyList<Pair<String, Int>>(), restored)
    }
}
