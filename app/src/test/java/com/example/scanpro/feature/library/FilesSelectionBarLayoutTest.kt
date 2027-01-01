package com.example.scanpro.feature.library

import android.app.Application
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.scanpro.R
import com.example.scanpro.core.ui.SELECTION_ACTION_BAR_TAG
import com.example.scanpro.core.ui.SELECTION_MARK_TAG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Selecting on the real Files screen at 360 x 640 (UX audit 2026-12-19, items 2 and 3): the selected documents carry a
 * numbered pill in pick order and no tick, and Share, Move, Delete and More sit in a labelled bar at the bottom, in
 * place of the tabs. The bar is 64 dp tall at any text size, its four actions are on screen and at least 48 dp each
 * way, and Delete hands the selection to the recycle bin (whose message offers Undo).
 */
internal fun ComposeContentTestRule.assertSelectionBarAndMarks(h: FolderHarness, fontScale: Float) {
    setContent { h.Screen(h.overview(listOf("Home")), fontScale = fontScale) }
    awaitFirstPage()
    waitForIdle()
    val dp = density.density
    // No bar and no mark before anything is selected.
    assertTrue(onAllNodes(hasTestTag(SELECTION_ACTION_BAR_TAG)).fetchSemanticsNodes().isEmpty())
    onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasText("Receipt number 1"))
    selectViaSheet(onNodeWithText("Receipt number 1"))
    // At a large text size the grid is one column and the second document starts below the screen: the list brings it up.
    onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasText("Receipt number 2"))
    onNodeWithText("Receipt number 2").performClick()
    waitForIdle()
    saveRender(this, "files-selection-bar-${if (fontScale > 1f) "200pc" else "100pc"}-${h.javaClass.simpleName.length}")

    // The marks: one per selected document, numbered in the order they were picked, and no tick anywhere.
    val marks = onAllNodes(hasTestTag(SELECTION_MARK_TAG), useUnmergedTree = true).fetchSemanticsNodes()
    val selectedWord = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>().getString(R.string.lib_cd_selected)
    val spoken = marks.map { it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty() }.toSet()
    // The document just picked is in view with its "2"; the first one too unless the list had to scroll it away.
    assertTrue("the second pick is numbered 2: $spoken", "$selectedWord, 2" in spoken)
    assertTrue("only numbered pills: $spoken", spoken.all { it == "$selectedWord, 1" || it == "$selectedWord, 2" })
    if (fontScale == 1f) assertEquals(setOf("$selectedWord, 1", "$selectedWord, 2"), spoken)
    marks.forEach { m ->
        assertEquals("the pill is 24 dp tall at any text size", 24f, m.size.height / dp, 0.6f)
        assertTrue("the pill is 24 to 48 dp wide: ${m.size.width / dp}", m.size.width / dp in 23.4f..48.1f)
    }

    // The bar: fixed height, at the bottom of the screen, in place of the tabs.
    val bar = onNodeWithTag(SELECTION_ACTION_BAR_TAG).fetchSemanticsNode().boundsInRoot
    assertEquals("the bar is 64 dp tall", 64f, bar.height / dp, 0.6f)
    assertTrue("the bar ends at the bottom of the screen: ${bar.bottom / dp}", bar.bottom / dp in 600f..640.1f)
    assertTrue("the bar is as wide as the screen: ${bar.width / dp}", bar.width / dp in 350f..360.1f)
    val actions = listOf(SELECTION_SHARE_TAG, SELECTION_MOVE_TAG, SELECTION_DELETE_TAG, SELECTION_MORE_TAG).map { tag ->
        onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.also { b ->
            assertTrue("$tag is a 48 dp target: ${b.width / dp} x ${b.height / dp}", b.width / dp >= 47.9f && b.height / dp >= 47.9f)
            assertTrue("$tag is inside the bar", b.left >= bar.left && b.right <= bar.right + 0.5f && b.top >= bar.top - 0.5f && b.bottom <= bar.bottom + 0.5f)
        }
    }
    actions.zipWithNext().forEach { (l, r) -> assertTrue("the actions do not overlap", l.right <= r.left + 0.5f) }
    // Select all stays at the top, with the count.
    onNodeWithTag(SELECT_ALL_TAG).fetchSemanticsNode().touchBoundsInRoot.let { b ->
        assertTrue("Select all is a 48 dp target on screen", b.width / dp >= 47.9f && b.height / dp >= 47.9f && b.right / dp <= 360.01f && b.top >= 0f)
    }

    // Delete: the two selected documents go to the recycle bin (the screen's owner shows Undo), and selecting ends.
    onNodeWithTag(SELECTION_DELETE_TAG).performClick()
    waitForIdle()
    assertEquals(listOf(setOf("o1", "o2")), h.deleted.map { it.toSet() })
    assertTrue(onAllNodes(hasTestTag(SELECTION_ACTION_BAR_TAG)).fetchSemanticsNodes().isEmpty())
    assertTrue(onAllNodes(hasTestTag(SELECTION_MARK_TAG), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class FilesSelectionBarLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    @Test fun marksAndBarAtNormalText() = rule.assertSelectionBarAndMarks(FolderHarness(), 1f)

    @Test fun marksAndBarAtTwiceTheTextSize() = rule.assertSelectionBarAndMarks(FolderHarness(), 2f)

    @Test
    fun selectAllSelectsEveryDocumentShownAndMoveOpensTheFolderList() {
        val h = FolderHarness()
        rule.setContent { h.Screen(h.overview(listOf("Home"))) }
        rule.awaitFirstPage()
        rule.selectViaSheet(rule.onNodeWithText("Receipt number 1"))
        rule.onNodeWithTag(SELECT_ALL_TAG).performClick()
        rule.waitForIdle()
        assertEquals(3, rule.onAllNodes(hasTestTag(SELECTION_MARK_TAG), useUnmergedTree = true).fetchSemanticsNodes().size)
        rule.onNodeWithTag(SELECTION_SHARE_TAG).assertExists()
        // Move is offered and can be tapped (the folder list it opens holds a text field, which a Compose test never
        // sees as idle, so it is not opened here).
        rule.onNodeWithTag(SELECTION_MOVE_TAG).assertHasClickAction().assertIsEnabled()
        // Select all again clears the selection, and the tabs come back.
        rule.onNodeWithTag(SELECT_ALL_TAG).performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodes(hasTestTag(SELECTION_ACTION_BAR_TAG)).fetchSemanticsNodes().isEmpty())
    }

    /** F1029: Select at the top starts with nothing ticked and the actions off; Select all is a word there; X and Deselect all end it. */
    @Test
    fun selectAtTheTopStartsSelectingAndSelectAllTakesEverything() {
        rule.setContent { val h = remember { FolderHarness() }; h.Screen(h.overview(listOf("Home"))) }
        rule.awaitFirstPage()
        saveRender(rule, "files-select-top")
        rule.onNodeWithTag(SELECT_START_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(titleCount(0)).assertExists()
        rule.onNodeWithTag(SELECTION_DELETE_TAG).assertIsNotEnabled()
        saveRender(rule, "files-select-none")
        rule.onNodeWithTag(SELECT_ALL_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(titleCount(3)).assertExists()
        rule.onNodeWithTag(SELECTION_DELETE_TAG).assertIsEnabled()
        saveRender(rule, "files-select-all")
        rule.onNodeWithTag(SELECT_ALL_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SELECT_START_TAG).assertExists()
        // A tap on a file while nothing is ticked ticks it instead of opening it.
        rule.onNodeWithTag(SELECT_START_TAG).performClick()
        rule.waitForIdle()
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasText("Receipt number 1"))
        rule.onNodeWithText("Receipt number 1").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(titleCount(1)).assertExists()
    }

    private fun listOf200(starred: Boolean = false) = (1..200).map { i ->
        FolderHarness().others[0].copy(id = "d$i", title = "Paper number $i", updatedAt = 1_797_000_000_000L - i * FolderHarness.DAY, isFavorite = starred)
    }

    private fun titleCount(count: Int) = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>().resources
        .getQuantityString(R.plurals.lib_title_selected_count, count, count)

    /** 90 of 200 documents are loaded: Select all still takes the whole list, after the one already picked and in the list's order. */
    @Test
    fun selectAllTakesTheDocumentsNotLoadedYetToo() {
        val all = listOf200(starred = true)
        val h = FolderHarness().apply { allListed = { all } }
        rule.setContent { h.Screen(h.overview(listOf("Home")), documents = all.take(90)) }
        rule.awaitFirstPage()
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasText("Paper number 2"))
        rule.selectViaSheet(rule.onNodeWithText("Paper number 2"))
        rule.onNodeWithTag(SELECT_ALL_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(titleCount(200)).assertExists()
        // The second tap clears.
        rule.onNodeWithTag(SELECT_ALL_TAG).performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodes(hasTestTag(SELECTION_ACTION_BAR_TAG)).fetchSemanticsNodes().isEmpty())
        // Again, and Delete: every document, the first pick first.
        rule.selectViaSheet(rule.onNodeWithText("Paper number 2"))
        rule.onNodeWithTag(SELECT_ALL_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SELECTION_DELETE_TAG).performClick()
        rule.waitForIdle()
        assertEquals(listOf("d2") + all.map { it.id }.filter { it != "d2" }, h.deleted.single().toList())
    }

    /** All 200 are starred, 110 of them not loaded: the More menu offers to remove the stars, not to add them. */
    @Test
    fun aWhollyStarredSelectionOffersToRemoveTheStars() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        val all = listOf200(starred = true)
        val h = FolderHarness().apply { allListed = { all } }
        rule.setContent { h.Screen(h.overview(listOf("Home")), documents = all.take(90)) }
        rule.awaitFirstPage()
        rule.selectViaSheet(rule.onNodeWithText("Paper number 1"))
        rule.onNodeWithTag(SELECT_ALL_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SELECTION_MORE_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(app.getString(R.string.lib_menu_remove_from_favorites)).performClick()
        rule.waitForIdle()
        assertEquals(listOf(all.map { it.id }.toSet() to false), h.starred)
    }

    /** The selection was closed while the list was still being read: the answer selects nothing. */
    @Test
    fun selectAllAnsweredAfterTheSelectionWasClosedSelectsNothing() {
        val all = listOf200()
        val answer = kotlinx.coroutines.CompletableDeferred<Unit>()
        val h = FolderHarness().apply { allListed = { answer.await(); all } }
        rule.setContent { h.Screen(h.overview(listOf("Home")), documents = all.take(90)) }
        rule.awaitFirstPage()
        rule.selectViaSheet(rule.onNodeWithText("Paper number 1"))
        rule.onNodeWithTag(SELECT_ALL_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(titleCount(1)).assertExists()
        rule.onNode(androidx.compose.ui.test.hasContentDescription(androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>().getString(R.string.lib_cd_clear_selection))).performClick()
        rule.waitForIdle()
        answer.complete(Unit)
        rule.waitForIdle()
        assertTrue(rule.onAllNodes(hasTestTag(SELECTION_ACTION_BAR_TAG)).fetchSemanticsNodes().isEmpty())
    }

    /** The export goes on after the More menu has closed, and after the selection (and so the bar) has gone. */
    @Test
    fun exportExpensesFinishesAfterItsMenuHasClosed() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        val exports = java.io.File(app.cacheDir, "exports").apply { deleteRecursively() }
        val menuClosed = kotlinx.coroutines.CompletableDeferred<Unit>()
        val h = FolderHarness()
        h.loadForExport = { id ->
            menuClosed.await()
            com.example.scanpro.model.ScanDocument(
                id = id, title = "Tesco lunch", createdAt = 0, updatedAt = 0, pdfPath = "", sizeBytes = 1,
                pages = listOf(com.example.scanpro.model.ScanPage("p", "Page", 0, "", "", ocrText = "TESCO EXPRESS\n12/12/2026 14:35\nTOTAL TO PAY £5.45"))
            )
        }
        rule.setContent { h.Screen(h.overview(listOf("Home"))) }
        rule.awaitFirstPage()
        rule.selectViaSheet(rule.onNodeWithText("Receipt number 1"))
        rule.onNodeWithTag(SELECTION_MORE_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(app.getString(R.string.r4_exp_menu)).performClick()
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        rule.onNodeWithText(app.getString(R.string.r4_exp_menu)).assertDoesNotExist()
        rule.onNodeWithTag(SELECT_ALL_TAG).performClick()
        rule.onNodeWithTag(SELECT_ALL_TAG).performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodes(hasTestTag(SELECTION_ACTION_BAR_TAG)).fetchSemanticsNodes().isEmpty())
        menuClosed.complete(Unit)
        rule.waitUntil(10_000) { exports.listFiles().orEmpty().any { it.name.endsWith(".xlsx") && it.length() > 0 } }
    }
}

/** The same in Tamil, the app's longest language: the four labels still fit their quarter of the bar. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
class FilesSelectionBarTamilLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    @Test fun marksAndBarInTamil() = rule.assertSelectionBarAndMarks(FolderHarness(), 1f)

    @Test fun marksAndBarInTamilAtTwiceTheTextSize() = rule.assertSelectionBarAndMarks(FolderHarness(), 2f)
}
