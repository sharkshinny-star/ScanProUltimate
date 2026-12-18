package com.example.scanpro.feature.library

import android.app.Application
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.feature.document.stripThumbnailPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Review round 4: m14 (folders with no document yet), m15 (a locked folder's documents in Move here) and m16 (strip thumbnails). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class FolderTilesReviewTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()
    private val h = FolderHarness()

    private fun show(content: @androidx.compose.runtime.Composable FolderHarness.() -> Unit) {
        rule.setContent { h.content() }
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag(LIBRARY_FIRST_LOAD_TAG)).fetchSemanticsNodes().isEmpty() }
        rule.waitForIdle()
    }

    @Test
    fun theFoldersBlockAndNewFolderShowEvenWithNoDocumentAtAll() {
        show { Screen(LibraryOverview(), listed = listOf("Receipts"), documents = emptyList()) }
        rule.onNodeWithTag(FOLDER_TILES_TAG).assertExists()
        rule.onNodeWithTag(folderTileTag("Receipts")).assertExists()
        rule.onNodeWithTag(FOLDER_NEW_TILE_TAG).assertExists()
        // The empty library's own way in is still there below it.
        rule.onNodeWithText("Scan a document").assertExists()
    }

    @Test
    fun aDocumentFromAnOpenLockedFolderIsMarkedWithALockInMoveHere() {
        show { Screen(overview(listOf("Work")), folder = "Work", listed = listOf("Work"), documents = emptyList(), locked = setOf("home")) }
        rule.onNodeWithText("Move documents here").performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Receipt number 1")).fetchSemanticsNodes().isNotEmpty() }
        // Only the document of the locked folder ("Home") carries the lock mark; it is offered, not left out.
        assertEquals(1, rule.onAllNodes(hasTestTag(MOVE_HERE_LOCK_TAG), useUnmergedTree = true).fetchSemanticsNodes().size)
        rule.onNodeWithText("Receipt number 1").assertExists()
    }

    @Test
    fun withNoLockedFolderNoDocumentInMoveHereHasALockMark() {
        show { Screen(overview(listOf("Work")), folder = "Work", listed = listOf("Work"), documents = emptyList()) }
        rule.onNodeWithText("Move documents here").performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Receipt number 1")).fetchSemanticsNodes().isNotEmpty() }
        assertFalse(rule.onAllNodes(hasTestTag(MOVE_HERE_LOCK_TAG), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun emptyListedFoldersAreOfferedWhenSavingAScan() {
        val names = saveFolderChoices(listOf("Work", "home"), listOf("Receipts", "HOME", "Private"), setOf("private"))
        assertEquals(listOf("home", "Receipts", "Work"), names)
        assertEquals(emptyList<String>(), saveFolderChoices(emptyList(), emptyList(), emptySet()))
    }

    @Test
    fun theStripThumbnailIsDecodedAtItsCellSizeNotAtTheGridSize() {
        assertEquals(222, stripThumbnailPx(3f))
        assertTrue(stripThumbnailPx(3f) < com.example.scanpro.core.designsystem.THUMBNAIL_GRID)
        assertTrue(stripThumbnailPx(1f) in 1..80)
    }
}
