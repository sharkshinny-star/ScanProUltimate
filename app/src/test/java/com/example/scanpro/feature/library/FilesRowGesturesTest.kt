package com.example.scanpro.feature.library

import org.robolectric.util.ReflectionHelpers
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.click
import androidx.compose.ui.input.key.Key
import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.ui.INLINE_RENAME_DONE_TAG
import com.example.scanpro.core.ui.INLINE_RENAME_FIELD_TAG
import com.example.scanpro.core.ui.INLINE_RENAME_TAG
import com.example.scanpro.core.ui.SELECTION_ACTION_BAR_TAG
import com.example.scanpro.core.ui.SWIPE_END_PANEL_TAG
import com.example.scanpro.data.DocumentSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val LONG_NAME = "Acme Supplies quarterly invoice 4471 March 2026"

private fun ComposeContentTestRule.showFiles(
    h: FolderHarness, grid: Boolean = false, fontScale: Float = 1f, swipeHint: Boolean = false,
    documents: List<DocumentSummary> = h.others, onBack: (OnBackPressedDispatcher?) -> Unit = {}
) {
    setContent {
        val owner = LocalOnBackPressedDispatcherOwner.current
        SideEffect { onBack(owner?.onBackPressedDispatcher) }
        h.Screen(h.overview(emptyList()), fontScale = fontScale, grid = grid, swipeHint = swipeHint, documents = documents)
    }
    waitUntil(10_000) { onAllNodes(hasTestTag(LIBRARY_FIRST_LOAD_TAG)).fetchSemanticsNodes().isEmpty() }
    waitForIdle()
}

private fun ComposeContentTestRule.exists(tag: String) = onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

/** Drags the list row of document [id] sideways by [dp] (positive: to the right) and lets go. */
private fun ComposeContentTestRule.dragRow(id: String, dp: Float) {
    onNodeWithTag(documentListCardTag(id)).performTouchInput {
        down(center)
        // Past the touch slop first, then the distance itself.
        moveBy(Offset(if (dp > 0) 30.dp.toPx() else -30.dp.toPx(), 0f))
        moveBy(Offset(dp.dp.toPx(), 0f))
        up()
    }
    waitForIdle()
}

/**
 * Swipes, press-and-hold preview and renaming in place on the real Files screen at 360 x 640 (list layout). What the
 * swipes and the buttons do is checked through the screen's own callbacks: the delete goes to the same call as the
 * sheet's "Move to recycle bin" (never a permanent delete; [LibrarySwipeUndoTest] checks its Undo).
 */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class FilesRowGesturesTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()
    private val h = FolderHarness()
    private val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()

    @Test fun swipeLeftSendsTheFileToTheRecycleBinAndTheRowReturns() {
        rule.showFiles(h)
        rule.onNodeWithTag(documentListCardTag("o2")).performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertEquals(listOf(setOf("o2")), h.deleted)
        // The row is back in place with nothing uncovered.
        rule.onNodeWithText("Receipt number 2").assertExists()
        assertTrue(!rule.exists(SWIPE_END_PANEL_TAG))
    }

    @Test fun aPartialSwipeThatIsLetGoReturnsAndDoesNothing() {
        rule.showFiles(h)
        val before = rule.onNodeWithTag(documentListCardTag("o2")).fetchSemanticsNode().boundsInRoot
        rule.dragRow("o2", -40f)
        assertTrue(h.deleted.isEmpty())
        assertTrue(!rule.exists(SWIPE_END_PANEL_TAG))
        assertEquals(before, rule.onNodeWithTag(documentListCardTag("o2")).fetchSemanticsNode().boundsInRoot)
        // A short pull to the right closes again too: no buttons left uncovered.
        rule.dragRow("o2", 10f)
        assertTrue(!rule.exists(SWIPE_SHARE_TAG))
    }

    @Test fun swipeRightUncoversShareAndMoveAndShareSharesThatFile() {
        rule.showFiles(h)
        rule.dragRow("o3", 110f)
        rule.onNodeWithTag(SWIPE_MOVE_TAG).assertHasClickAction()
        rule.onNodeWithTag(SWIPE_SHARE_TAG).performClick()
        rule.waitForIdle()
        assertEquals(listOf(setOf("o3")), h.shared)
        assertTrue("the row closes after the action", !rule.exists(SWIPE_SHARE_TAG))
        assertTrue(h.deleted.isEmpty())
    }

    @Test fun aTapOnAnOpenRowClosesItInsteadOfOpeningTheFile() {
        rule.showFiles(h)
        rule.dragRow("o3", 110f)
        assertTrue(rule.exists(SWIPE_SHARE_TAG))
        rule.onNodeWithTag(documentListCardTag("o3")).performClick()
        rule.waitForIdle()
        assertTrue(!rule.exists(SWIPE_SHARE_TAG))
    }

    @Test fun swipeIsOffWhileSelecting() {
        rule.showFiles(h)
        rule.selectViaSheet(rule.onNodeWithText("Receipt number 1"))
        assertTrue(rule.exists(SELECTION_ACTION_BAR_TAG))
        rule.onNodeWithTag(documentListCardTag("o2")).performTouchInput { swipeLeft() }
        rule.waitForIdle()
        rule.dragRow("o3", 110f)
        assertTrue(h.deleted.isEmpty())
        assertTrue(!rule.exists(SWIPE_SHARE_TAG) && !rule.exists(SWIPE_END_PANEL_TAG))
        // And TalkBack is offered no swipe actions on a row then.
        assertTrue(rule.onNodeWithTag(documentListCardTag("o2")).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).isNullOrEmpty())
    }

    @Test fun gridTilesDoNotSwipe() {
        rule.showFiles(h, grid = true)
        rule.onNodeWithText("Receipt number 2").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertTrue(h.deleted.isEmpty())
        // Press and hold still opens the preview on a tile.
        rule.onNodeWithText("Receipt number 2").performTouchInput { longClick() }
        rule.onNodeWithTag(DOC_PREVIEW_TAG).assertExists()
    }

    @Test fun talkBackGetsTheSwipesAsCustomActionsOnTheRow() {
        rule.showFiles(h)
        val actions = rule.onNodeWithTag(documentListCardTag("o2")).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertEquals(
            listOf(app.getString(R.string.doc_move_to_recycle_bin), app.getString(R.string.common_share), app.getString(R.string.lib_move)),
            actions.map { it.label }
        )
        rule.runOnUiThread { actions[0].action() }
        rule.runOnUiThread { actions[1].action() }
        rule.waitForIdle()
        assertEquals(listOf(setOf("o2")), h.deleted)
        assertEquals(listOf(setOf("o2")), h.shared)
    }

    @Test fun pressAndHoldOpensThePreviewWithEveryAction() {
        rule.showFiles(h)
        rule.onNodeWithText("Receipt number 2").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(DOC_PREVIEW_TAG).assertExists()
        rule.onNodeWithTag(DOC_PREVIEW_IMAGE_TAG).assertExists()
        listOf("rename", "share", "move", "trash", "select", "more").forEach { rule.onNodeWithTag(docPreviewActionTag(it)).assertHasClickAction() }
        assertTrue("press and hold does not select", !rule.exists(SELECTION_ACTION_BAR_TAG))
        // Delete on the card: the recycle bin, and the card closes.
        rule.onNodeWithTag(docPreviewActionTag("trash")).performClick()
        rule.waitForIdle()
        assertEquals(listOf(setOf("o2")), h.deleted)
        rule.onNodeWithTag(DOC_PREVIEW_TAG).assertDoesNotExist()
        // More: the full sheet, with the actions the card does not carry.
        rule.onNodeWithText("Receipt number 3").performTouchInput { longClick() }
        rule.onNodeWithTag(docPreviewActionTag("more")).performClick()
        rule.waitForIdle()
        listOf("open", "select", "rename", "move", "favourite", "share", "details", "trash").forEach { rule.onNodeWithTag(docSheetRowTag(it)).assertExists() }
    }

    @Test fun selectOnThePreviewStartsMultiSelect() {
        rule.showFiles(h)
        rule.selectViaSheet(rule.onNodeWithText("Receipt number 2"))
        assertTrue(rule.exists(SELECTION_ACTION_BAR_TAG))
        rule.onNodeWithTag(DOC_PREVIEW_TAG).assertDoesNotExist()
    }

    private fun startRename(title: String) {
        rule.onNodeWithText(title).performTouchInput { longClick() }
        rule.onNodeWithTag(docPreviewActionTag("rename")).performClick()
        rule.waitForIdle()
    }

    @Test fun renameInPlaceSavesWithTheKeyboardsDone() {
        rule.showFiles(h)
        startRename("Receipt number 2")
        // The old name is in the field, all of it selected, so typing replaces it.
        val field = rule.onNodeWithTag(INLINE_RENAME_FIELD_TAG)
        val selection = field.fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TextSelectionRange)
        assertEquals(androidx.compose.ui.text.TextRange(0, "Receipt number 2".length), selection)
        field.performTextReplacement("  Rent receipt March  ")
        field.performImeAction()
        rule.waitForIdle()
        assertEquals(listOf("o2" to "Rent receipt March"), h.renamed)
        assertTrue(!rule.exists(INLINE_RENAME_TAG))
    }

    @Test fun renameInPlaceSavesWithTheTickAndIgnoresAnUnchangedOrBlankName() {
        rule.showFiles(h)
        startRename("Receipt number 2")
        rule.onNodeWithTag(INLINE_RENAME_FIELD_TAG).performTextReplacement("   ")
        rule.onNodeWithTag(INLINE_RENAME_DONE_TAG).assertIsNotEnabled()
        rule.onNodeWithTag(INLINE_RENAME_FIELD_TAG).performTextReplacement("Receipt number 2")
        rule.onNodeWithTag(INLINE_RENAME_DONE_TAG).performClick()
        rule.waitForIdle()
        assertTrue("the same name renames nothing", h.renamed.isEmpty())
        assertTrue(!rule.exists(INLINE_RENAME_TAG))
        startRename("Receipt number 2")
        rule.onNodeWithTag(INLINE_RENAME_FIELD_TAG).performTextReplacement("Rent")
        rule.onNodeWithTag(INLINE_RENAME_DONE_TAG).performClick()
        rule.waitForIdle()
        assertEquals(listOf("o2" to "Rent"), h.renamed)
    }

    @Test fun backCancelsRenamingInPlace() {
        var dispatcher: OnBackPressedDispatcher? = null
        rule.showFiles(h, onBack = { dispatcher = it })
        startRename("Receipt number 2")
        rule.onNodeWithTag(INLINE_RENAME_FIELD_TAG).performTextReplacement("Something else")
        rule.runOnUiThread { dispatcher!!.onBackPressed() }
        rule.waitForIdle()
        assertTrue(h.renamed.isEmpty())
        assertTrue(!rule.exists(INLINE_RENAME_TAG))
        rule.onNodeWithText("Receipt number 2").assertExists()
    }

    /** A tap on another file ends the edit (nothing is renamed) and opens nothing; the next tap opens. No other row swipes meanwhile. */
    @Test fun aTapOnAnotherFileEndsTheRenameInsteadOfOpeningIt() {
        rule.showFiles(h)
        startRename("Receipt number 2")
        rule.onNodeWithTag(INLINE_RENAME_FIELD_TAG).performTextReplacement("Half typed")
        rule.dragRow("o3", -300f)
        assertTrue("no other file goes to the bin while a name is edited", h.deleted.isEmpty())
        assertTrue(rule.exists(INLINE_RENAME_TAG))
        rule.onNodeWithText("Receipt number 3").performClick()
        rule.waitForIdle()
        assertTrue("the tap opened ${h.openedDocs}", h.openedDocs.isEmpty())
        assertTrue(!rule.exists(INLINE_RENAME_TAG))
        assertTrue(h.renamed.isEmpty())
        rule.onNodeWithText("Receipt number 2").assertExists()
        rule.onNodeWithText("Receipt number 3").performClick()
        rule.waitForIdle()
        assertEquals(listOf("o3"), h.openedDocs)
    }

    /** Empty space, a header and the bar's buttons end the edit as another file does; a tap on the field does not. */
    @Test fun aTapOnEmptySpaceOrTheBarEndsTheRename() {
        rule.showFiles(h)
        startRename("Receipt number 2")
        rule.onNodeWithTag(INLINE_RENAME_FIELD_TAG).performTextReplacement("Half typed")
        rule.onNodeWithTag(INLINE_RENAME_FIELD_TAG).performClick()
        rule.waitForIdle()
        assertTrue("a tap on the field edits on", rule.exists(INLINE_RENAME_TAG))
        val screen = rule.onAllNodes(isRoot())[0] // the text cursor's handle is a root of its own
        val field = rule.onNodeWithTag(INLINE_RENAME_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val last = rule.onNodeWithText("Receipt number 3").fetchSemanticsNode().boundsInRoot
        val root = screen.fetchSemanticsNode().boundsInRoot
        val empty = androidx.compose.ui.geometry.Offset(root.center.x, (last.bottom + root.bottom) / 2f)
        assertTrue("the space under the last row", empty !in field && empty.y > last.bottom + 60f)
        screen.performTouchInput { click(empty) }
        rule.waitForIdle()
        assertTrue(!rule.exists(INLINE_RENAME_TAG))
        assertTrue("nothing renamed, opened: ${h.renamed} ${h.openedDocs}", h.renamed.isEmpty() && h.openedDocs.isEmpty())
        // The title bar.
        startRename("Receipt number 2")
        screen.performTouchInput { click(androidx.compose.ui.geometry.Offset(60f, 40f)) }
        rule.waitForIdle()
        assertTrue(!rule.exists(INLINE_RENAME_TAG))
    }

    /** On a keyboard, Tab goes on to the tick, which must save the typed name and not find it dropped. */
    @Test fun tabThenEnterSavesTheTypedName() {
        rule.showFiles(h)
        startRename("Receipt number 2")
        // A key press on a phone ends touch mode, in which a button cannot take the focus.
        val view = (rule.onNodeWithTag(INLINE_RENAME_FIELD_TAG).fetchSemanticsNode().root as ViewRootForTest).view
        rule.runOnIdle {
            ReflectionHelpers.callInstanceMethod<Any?>(
                view.viewTreeObserver, "dispatchOnTouchModeChanged", ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, false)
            )
        }
        rule.onNodeWithTag(INLINE_RENAME_FIELD_TAG).performTextReplacement("Rent receipt")
        rule.onNodeWithTag(INLINE_RENAME_FIELD_TAG).performKeyInput { pressKey(Key.Tab) }
        rule.waitForIdle()
        assertTrue("the edit goes on; focused: ${rule.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.config }}", rule.exists(INLINE_RENAME_TAG))
        rule.onNodeWithTag(INLINE_RENAME_DONE_TAG).assertIsFocused()
        rule.onNodeWithTag(INLINE_RENAME_DONE_TAG).performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertEquals(listOf("o2" to "Rent receipt"), h.renamed)
        assertTrue(!rule.exists(INLINE_RENAME_TAG))
    }

    @Test fun renameInPlaceWorksOnAGridTileToo() {
        rule.showFiles(h, grid = true)
        startRename("Receipt number 2")
        rule.onNodeWithTag(INLINE_RENAME_FIELD_TAG).performTextReplacement("Tile name")
        rule.onNodeWithTag(INLINE_RENAME_FIELD_TAG).performImeAction()
        rule.waitForIdle()
        assertEquals(listOf("o2" to "Tile name"), h.renamed)
    }

    @Test fun theSwipeHintShowsOnceAndGotItRemovesIt() {
        rule.showFiles(h, swipeHint = true)
        rule.onNodeWithText(app.getString(R.string.lib_swipe_hint)).assertExists()
        rule.onNodeWithTag(FILES_SWIPE_HINT_DISMISS_TAG).performClick()
        rule.waitForIdle()
        assertTrue(!rule.exists(FILES_SWIPE_HINT_TAG))
    }
}

/**
 * The sizes of the same pieces on the real Files screen at 360 x 640, at the normal and twice the text size: the swipe
 * buttons, the hint, the preview card and the rename field are all bounded and on screen, with 48 dp targets.
 */
internal fun ComposeContentTestRule.assertFilesGestureLayout(h: FolderHarness, fontScale: Float, name: String) {
    val docs = listOf(h.others[0].copy(title = LONG_NAME)) + h.others.drop(1)
    showFiles(h, fontScale = fontScale, swipeHint = true, documents = docs)
    val dp = density.density
    saveRender(this, "files-gestures-$name")

    // The hint: inside the screen, its button a 48 dp target.
    val hint = onNodeWithTag(FILES_SWIPE_HINT_TAG).fetchSemanticsNode().boundsInRoot
    assertTrue("the hint is inside the screen: $hint", hint.left >= 0f && hint.right / dp <= 360.01f)
    // At most half the screen, also in Tamil at twice the text size (it is dismissed with one tap, and shown once ever).
    assertTrue("the hint is bounded: ${hint.height / dp}", hint.height / dp <= 320f)
    onNodeWithTag(FILES_SWIPE_HINT_DISMISS_TAG).fetchSemanticsNode().boundsInRoot.let { b ->
        assertTrue("Got it is a 48 dp target: ${b.width / dp} x ${b.height / dp}", b.width / dp >= 47.9f && b.height / dp >= 47.9f)
    }
    onNodeWithTag(FILES_SWIPE_HINT_DISMISS_TAG).performClick()
    waitForIdle()

    // The swipe buttons: 72 dp wide each, as tall as the row, inside it; the row keeps its height.
    onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Receipt number 2"))
    val row = onNodeWithTag(documentListCardTag("o2")).fetchSemanticsNode().boundsInRoot
    dragRow("o2", 110f)
    saveRender(this, "files-gestures-swiped-$name")
    val buttons = listOf(SWIPE_SHARE_TAG, SWIPE_MOVE_TAG).map { tag ->
        onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.also { b ->
            assertEquals("$tag is 72 dp wide", 72f, b.width / dp, 0.6f)
            assertTrue("$tag is at least 48 dp tall: ${b.height / dp}", b.height / dp >= 47.9f)
            assertTrue("$tag is inside the row: $b in $row", b.top >= row.top - 0.5f && b.bottom <= row.bottom + 0.5f && b.left >= row.left - 0.5f)
        }
    }
    assertTrue("the two buttons do not overlap", buttons[0].right <= buttons[1].left + 0.5f)
    assertEquals("the swiped row keeps its height", row.height, onNodeWithTag(documentListCardTag("o2")).fetchSemanticsNode().boundsInRoot.height, 0.5f)
    onNodeWithTag(documentListCardTag("o2")).performClick()
    waitForIdle()

    // The preview card: the page at most 60 % of the screen's height, the card at most 90 %, the whole name shown.
    onNode(hasScrollToNodeAction()).performScrollToNode(hasText(LONG_NAME))
    onNodeWithText(LONG_NAME).performTouchInput { longClick() }
    waitForIdle()
    // The card is in its own window, so it is saved by itself (the screen's root is no longer the only one).
    System.getenv("SCANPRO_RENDER_DIR")?.let { dir ->
        java.io.File(dir).mkdirs()
        java.io.File(dir, "files-gestures-preview-$name.png").outputStream().use {
            onNodeWithTag(DOC_PREVIEW_TAG).captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
    val image = onNodeWithTag(DOC_PREVIEW_IMAGE_TAG).fetchSemanticsNode().size
    assertTrue("the page is at most 60 % of the screen's height: ${image.height / dp}", image.height / dp <= 640f * 0.6f + 0.5f)
    assertTrue("the page is large: ${image.height / dp}", image.height / dp >= 150f)
    val card = onNodeWithTag(DOC_PREVIEW_TAG).fetchSemanticsNode().size
    assertTrue("the card is bounded: ${card.width / dp} x ${card.height / dp}", card.height / dp <= 640f * 0.9f + 0.5f && card.width / dp <= 360.01f)
    val shownName = onAllNodes(hasTestTag("file-name") and hasAnyAncestor(hasTestTag(DOC_PREVIEW_NAME_TAG)), useUnmergedTree = true).onFirst()
        .fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString("") { it.text }
    assertEquals("the name is whole on the card", LONG_NAME, shownName)
    // Everything on the card shows without scrolling at the normal text size, on this short screen too.
    if (fontScale == 1f) listOf("rename", "trash", "select", "more").forEach { onNodeWithTag(docPreviewActionTag(it)).assertIsDisplayed() }
    listOf("rename", "share", "move", "trash", "select", "more").forEach { key ->
        val b = onNodeWithTag(docPreviewActionTag(key)).fetchSemanticsNode().size
        assertTrue("$key is a 48 dp target: ${b.width / dp} x ${b.height / dp}", b.width / dp >= 47.9f && b.height / dp >= 47.9f)
        assertTrue("$key is inside the card", b.width <= card.width)
    }

    // Renaming in place: one bounded line with a 48 dp tick, and the row stays on the screen.
    onNodeWithTag(docPreviewActionTag("rename")).performClick()
    waitForIdle()
    saveRender(this, "files-gestures-rename-$name")
    val field = onNodeWithTag(INLINE_RENAME_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("the rename field is one bounded line: ${field.height / dp}", field.height / dp in 47.9f..72f)
    assertTrue("the rename field is on the screen: $field", field.left >= 0f && field.right / dp <= 360.01f && field.top >= 0f && field.bottom / dp <= 640.01f)
    onNodeWithTag(INLINE_RENAME_DONE_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.let { b ->
        assertEquals("the tick is 48 dp wide", 48f, b.width / dp, 0.6f)
        assertEquals("the tick is 48 dp tall", 48f, b.height / dp, 0.6f)
        assertTrue("the tick is on the screen", b.right / dp <= 360.01f)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class FilesRowGesturesLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    @Test fun sizesAtNormalText() = rule.assertFilesGestureLayout(FolderHarness(), 1f, "en-100pc")

    @Test fun sizesAtTwiceTheTextSize() = rule.assertFilesGestureLayout(FolderHarness(), 2f, "en-200pc")
}

/** The same in Tamil, the app's longest language. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
class FilesRowGesturesTamilLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    @Test fun sizesInTamil() = rule.assertFilesGestureLayout(FolderHarness(), 1f, "ta-100pc")

    @Test fun sizesInTamilAtTwiceTheTextSize() = rule.assertFilesGestureLayout(FolderHarness(), 2f, "ta-200pc")
}
