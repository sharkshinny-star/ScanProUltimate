package com.example.scanpro.feature.trash

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.scanpro.data.DocumentSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * first-run-home-1: tapping a trashed document's row did nothing; Restore and Delete permanently were reachable only
 * through the small three-dot button. The real Recycle bin screen is rendered with two documents; a tap on a row must
 * open that document's menu, the row and the button keep at least 48 dp, and a busy screen ignores the tap.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class TrashRowTapTest {
    @get:Rule val rule = createComposeRule()

    private val now = System.currentTimeMillis()
    private val restored = mutableListOf<String>()
    private fun doc(id: String, title: String) = DocumentSummary(
        id = id, title = title, createdAt = now, updatedAt = now, pdfPath = "", pageCount = 2, coverPath = null,
        sizeBytes = 2048, isTrashed = true, trashedAt = now - 60_000
    )

    private fun render(busy: Boolean = false, docs: List<DocumentSummary> = listOf(doc("a", "Invoice March"), doc("b", "Lease"))) {
        rule.setContent {
            MaterialTheme {
                TrashScreen(
                    documents = docs, busy = busy,
                    snackbarHostState = remember { SnackbarHostState() }, onBack = {}, onRestore = { restored += it },
                    onDeleteForever = {}, onEmptyTrash = {}
                )
            }
        }
    }

    @Test fun tappingARowOpensItsRestoreAndDeleteMenu() {
        render()
        rule.onNodeWithText("Delete permanently").assertDoesNotExist()
        val row = rule.onNodeWithTag(TRASH_ROW_TAG_PREFIX + "a")
        val config = row.fetchSemanticsNode().config
        assertEquals(Role.Button, config.getOrNull(SemanticsProperties.Role))
        assertEquals("View document", config.getOrNull(SemanticsActions.OnClick)?.label)
        row.performClick()
        rule.waitForIdle()
        // H8: the tap shows the document read-only, with Restore (naming the destination) and Delete permanently.
        rule.onNodeWithText("Restore to Files").assertIsDisplayed()
        rule.onNodeWithText("Delete permanently").assertIsDisplayed()
    }

    @Test fun rowAndMenuButtonKeepTheirSize() {
        render()
        val px = rule.density.density
        val rowH = rule.onNodeWithTag(TRASH_ROW_TAG_PREFIX + "a").fetchSemanticsNode().size.height / px
        assertTrue("row height $rowH", rowH >= 48f)
        // Only the top bar keeps a ⋮ menu; each row has Restore on it (UX audit 2026-12-19, item 14).
        val buttons = rule.onAllNodesWithContentDescription("More actions").fetchSemanticsNodes()
        assertEquals(1, buttons.size)
        buttons.forEach {
            val touch = it.touchBoundsInRoot
            assertTrue("button touch $touch", touch.width / px >= 47.5f && touch.height / px >= 47.5f)
        }
        listOf("a", "b").forEach { id ->
            val b = rule.onNodeWithTag(TRASH_RESTORE_TAG_PREFIX + id).fetchSemanticsNode().boundsInRoot
            assertTrue("Restore is a 48 dp target: ${b.width / px} x ${b.height / px}", b.width / px >= 47.5f && b.height / px >= 47.5f)
            assertTrue("Restore inside the screen: ${b.right / px}", b.left >= 0f && b.right / px <= 360.01f)
        }
        // Thumbnail 66 dp plus 12 dp padding above and below: the row is not stretched by the new tap target.
        assertTrue("row height $rowH", rowH in 89f..140f)
    }

    @Test fun busyScreenIgnoresTheRowTap() {
        render(busy = true)
        rule.onNodeWithTag(TRASH_ROW_TAG_PREFIX + "b").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Delete permanently").assertDoesNotExist()
        rule.onAllNodesWithContentDescription("More actions").fetchSemanticsNodes().let { assertEquals(1, it.size) }
        // Restore does nothing while the screen is busy.
        rule.onNodeWithTag(TRASH_RESTORE_TAG_PREFIX + "b").performClick()
        assertTrue(restored.isEmpty())
    }

    @Test fun restoreOnTheRowRestoresThatDocumentInOneTap() {
        render()
        rule.onNodeWithTag(TRASH_RESTORE_TAG_PREFIX + "b").performClick()
        rule.waitForIdle()
        assertEquals(listOf("b"), restored)
        // With two documents there is nothing to sort: no sort chips.
        rule.onNodeWithText("Soonest to expire").assertDoesNotExist()
    }

    @Test fun restoreStaysOnScreenAtTwiceTheTextSizeAndSortChipsComeWithALongList() {
        val docs = (1..6).map { doc("d$it", "Acme Supplies invoice number $it") }
        rule.setContent {
            val base = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(base.density, 2f)) {
                MaterialTheme {
                    TrashScreen(documents = docs, busy = false, snackbarHostState = remember { SnackbarHostState() }, onBack = {}, onRestore = { restored += it }, onDeleteForever = {}, onEmptyTrash = {})
                }
            }
        }
        val px = rule.density.density
        val b = rule.onNodeWithTag(TRASH_RESTORE_TAG_PREFIX + "d1").fetchSemanticsNode().boundsInRoot
        assertTrue("Restore inside the screen at 200 %: ${b.left / px}..${b.right / px}", b.left >= 0f && b.right / px <= 360.01f)
        assertTrue("Restore 48 dp tall at 200 %: ${b.height / px}", b.height / px >= 47.5f)
        rule.onNodeWithText("Soonest to expire").assertExists()
    }

    /** first-run-home-2: the Delete permanently dialog names the document it will destroy. */
    @Test fun deleteDialogNamesTheDocument() {
        render(docs = listOf(doc("a", "Passport scan"), doc("b", "Passport scan copy")))
        rule.onNodeWithTag(TRASH_ROW_TAG_PREFIX + "a").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Delete permanently").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("This document will be deleted for good. This can't be undone.").assertIsDisplayed()
        // The confirm shows the name beside the cover (H8): the row behind it and the dialog header.
        assertTrue(rule.onAllNodesWithText("Passport scan", useUnmergedTree = true).fetchSemanticsNodes().size >= 2)
    }

    @Test fun deleteDialogFallsBackWhenTheTitleIsBlank() {
        render(docs = listOf(doc("a", " ")))
        rule.onNodeWithTag(TRASH_ROW_TAG_PREFIX + "a").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Delete permanently").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("This document will be deleted for good. This can't be undone.").assertIsDisplayed()
    }

    /** R230: the Empty bin dialog says how many documents will be deleted. */
    @Test fun emptyBinDialogSaysHowManyDocumentsGo() {
        render()
        // The top bar's button is the highest of the "More actions" buttons (the others are on the rows).
        val buttons = rule.onAllNodesWithContentDescription("More actions")
        val top = buttons.fetchSemanticsNodes().withIndex().minBy { it.value.boundsInRoot.top }.index
        buttons[top].performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Empty bin").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("2 documents in the recycle bin will be deleted for good. This can't be undone.").assertIsDisplayed()
    }
}
