package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.pages.BookmarkEditFields
import com.example.scanpro.feature.tools.pages.BookmarksEditorActions
import com.example.scanpro.feature.tools.pages.BookmarksEditorPage
import com.example.scanpro.feature.tools.pages.BookmarksUiState
import com.example.scanpro.feature.tools.pages.actions
import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.example.scanpro.imaging.PdfBookmarkTools
import com.example.scanpro.imaging.PdfBookmarkTools.Bookmark
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Bookmarks editor (N5): the real page on a phone-sized screen, its row tools and dialogs sized and wired up. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class BookmarksEditorPageTest {
    @get:Rule val rule = createComposeRule()

    private val start = listOf(
        Bookmark("Introduction", 0, 0), Bookmark("Background", 1, 1), Bookmark("Results", 3, 0)
    )

    /** The node is laid out inside the last window's visible area (the dialog's), not only present in the tree. */
    private fun SemanticsNodeInteraction.assertOnScreen(firstWindow: Boolean = false) {
        val bounds = fetchSemanticsNode().boundsInRoot
        val roots = rule.onAllNodes(isRoot()).fetchSemanticsNodes()
        val root = (if (firstWindow) roots.first() else roots.last()).boundsInRoot
        assertTrue("$bounds outside $root", bounds.top >= root.top && bounds.bottom <= root.bottom && bounds.left >= root.left && bounds.right <= root.right)
        assertTrue("$bounds has no size", bounds.width > 0f && bounds.height > 0f)
    }

    private fun SemanticsNodeInteraction.sizeDp(): Pair<Float, Float> {
        val b = fetchSemanticsNode().boundsInRoot
        return b.width / rule.density.density to b.height / rule.density.density
    }

    @Test
    fun selectingABookmarkShowsFixedSizeToolsThatEditTheList() {
        var state by mutableStateOf(BookmarksUiState(uri = android.net.Uri.parse("file:///x.pdf"), pageCount = 4, bookmarks = start))
        var saved = false
        val actions = BookmarksEditorActions(
            select = { state = state.copy(selected = if (state.selected == it) -1 else it) },
            moveDown = { val (l, i) = PdfBookmarkTools.moveDown(state.bookmarks, state.selected); state = state.copy(bookmarks = l, selected = i, edited = true) },
            outdent = { state = state.copy(bookmarks = PdfBookmarkTools.outdent(state.bookmarks, state.selected), edited = true) },
            update = { i, title, page -> state = state.copy(bookmarks = state.bookmarks.toMutableList().also { it[i] = it[i].copy(title = title, page = page) }, edited = true) }
        )
        rule.setContent { MaterialTheme { BookmarksEditorPage(state, actions, onDismiss = {}, onSave = { saved = true }) } }

        listOf("Add bookmark", "Build from headings", "Introduction", "Background", "Results", "p. 4").forEach { rule.onNodeWithText(it).assertOnScreen() }
        rule.onNodeWithText("Save bookmarks").assertIsNotEnabled()

        rule.onNodeWithText("Background").performClick()
        // R7: the tools carry visible words, and each is at least 48 dp high.
        for (label in listOf("Edit bookmark", "Move up", "Move down", "Move out one level", "Nest under the bookmark above", "Delete bookmark")) {
            val icon = rule.onNodeWithContentDescription(label)
            icon.assertOnScreen()
            val (w, h) = icon.sizeDp()
            assertTrue("$label width $w", w >= 48f)
            assertTrue("$label height $h", h >= 47.5f && h <= 60f)
        }
        listOf("Edit", "Up", "Down", "Out", "Nest", "Delete").forEach { rule.onNodeWithText(it).assertOnScreen() }
        // Background is the only child of Introduction: it can come out a level but not move down.
        rule.onNodeWithContentDescription("Move down").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Move out one level").performClick()
        assertEquals(listOf(0, 0, 0), state.bookmarks.map { it.level })
        rule.onNodeWithContentDescription("Move down").performClick()
        assertEquals(listOf("Introduction", "Results", "Background"), state.bookmarks.map { it.title })

        // The edit dialog opens (its typing is tested on its fields below: under Robolectric, Compose never goes idle
        // while a dialog holding a text field is open, as ScanReviewNamingTest notes).
        actions.update(2, "Background notes", 2)
        assertEquals(Bookmark("Background notes", 2, 0), state.bookmarks[2])

        rule.onNodeWithText("Save bookmarks").assertIsEnabled()
        rule.onNodeWithText("Save bookmarks").performClick()
        assertTrue(saved)
    }

    @Test
    fun headingsAreReviewedBeforeUse() {
        val found = listOf(Bookmark("Chapter one", 0, 0), Bookmark("1.1 Start", 0, 1), Bookmark("Chapter two", 2, 0))
        var applied: Pair<List<Bookmark>, Boolean>? = null
        val state = BookmarksUiState(uri = android.net.Uri.parse("file:///x.pdf"), pageCount = 3, bookmarks = start, suggestions = found)
        rule.setContent {
            MaterialTheme {
                BookmarksEditorPage(state, BookmarksEditorActions(applySuggestions = { kept, replace -> applied = kept to replace }), onDismiss = {}, onSave = {})
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Headings found")).fetchSemanticsNodes().isNotEmpty() }
        listOf("Headings found", "Chapter one", "1.1 Start", "Chapter two", "Replace the current bookmarks", "Use 3 headings").forEach { rule.onNodeWithText(it).assertOnScreen() }
        rule.onNodeWithText("1.1 Start").performClick()
        rule.onNodeWithText("Replace the current bookmarks").performClick()
        rule.onNodeWithText("Use 2 headings").performClick()
        assertEquals(listOf("Chapter one", "Chapter two") to false, applied!!.first.map { it.title } to applied!!.second)
    }

    @Test
    fun anEmptyFileOffersToAddOrBuild() {
        rule.setContent {
            MaterialTheme {
                BookmarksEditorPage(BookmarksUiState(uri = android.net.Uri.parse("file:///x.pdf"), pageCount = 2), BookmarksEditorActions(), onDismiss = {}, onSave = {})
            }
        }
        rule.onNodeWithText("This PDF has no bookmarks yet. Add one, or build them from the headings in the text.").assertOnScreen()
        rule.onNodeWithText("Add bookmark").assertOnScreen()
        rule.onNodeWithText("Build from headings").assertOnScreen()
        rule.onNodeWithText("Save bookmarks").assertIsNotEnabled()
    }

    @Test
    fun theEditFieldsChooseThePageOnAStripNotByTyping() {
        var title by mutableStateOf("Background")
        var page by mutableStateOf(2)
        rule.setContent {
            MaterialTheme {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.requiredWidth(320.dp)) {
                    BookmarkEditFields(title, { title = it }, page, 4, null, { page = it }, thisPage = 3)
                }
            }
        }
        val field = rule.onNode(hasSetTextAction() and hasText("Background"))
        field.performClick()
        rule.waitForIdle()
        field.assertIsFocused()
        field.assertOnScreen(firstWindow = true)
        assertTrue("title field height ${field.sizeDp().second}", field.sizeDp().second in 48f..72f)
        field.performTextReplacement("Background notes")
        assertEquals("Background notes", title)
        // The page is shown as words, with the shortcut back to the bookmark's own page, and there is no typed page field.
        rule.onNodeWithText("Goes to page 2 of 4").assertOnScreen(firstWindow = true)
        rule.onNodeWithText("This page (3)").performClick()
        assertEquals(3, page)
        assertEquals(1, rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size)
    }
}
