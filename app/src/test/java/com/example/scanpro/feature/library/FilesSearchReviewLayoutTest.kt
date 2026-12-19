package com.example.scanpro.feature.library

import android.app.Application
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.data.LibrarySort
import com.example.scanpro.data.SNIPPET_MATCH_END
import com.example.scanpro.data.SNIPPET_MATCH_START
import com.example.scanpro.feature.phonepdfs.PhoneFile
import com.example.scanpro.feature.phonepdfs.PhoneFiles
import com.example.scanpro.feature.phonepdfs.PhoneFilesList
import com.example.scanpro.feature.phonepdfs.PhoneFilesState
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.navigation.ScanProDestinations
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Files and search design review (2026-12-16), on the real screen at 360 x 800 dp:
 * a document name never breaks inside a word at 200 % text (the grid showed "Lease agreemen / t, flat 3B": it is one
 * column of bounded cards there now); the list shows the whole name, size and date at 200 %; a search hit shows its
 * matched word; the list does not move when selection starts; and everything that takes a tap on Files, in selection
 * mode and on Search is a 48 dp target that does not reach into its neighbour.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class FilesSearchReviewLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private val titles = listOf(
        "Acme Supplies invoice 4471", "Lease agreement, flat 3B", "Blue Bottle receipt", "Passport copy",
        "Sprint planning whiteboard", "Chapter 4, field notes"
    )
    private val documents = titles.mapIndexed { i, title ->
        DocumentSummary(
            id = "doc$i", title = title, createdAt = 1_797_000_000_000L - i * DAY, updatedAt = 1_797_000_000_000L - i * DAY,
            pdfPath = "", pageCount = i + 12, coverPath = "", sizeBytes = 412_500L * (i + 1), isFavorite = i == 0,
            folderName = if (i % 2 == 0) "Work" else "Home",
            // What FTS returns for a page-text hit: up to a dozen words before the matched word.
            matchSnippet = if (i == 0) "Due: 13 Nov 2026 Bill to: ${SNIPPET_MATCH_START}Northwind$SNIPPET_MATCH_END Studio, accounts@example.com…" else null
        )
    }

    private fun show(
        mode: String, grid: Boolean = true, fontScale: Float = 1f, query: String = "", recent: List<String> = emptyList(),
        found: List<DocumentSummary> = documents, sort: LibrarySort = LibrarySort.UPDATED
    ) {
        rule.setContent {
            val done = LoadStates(LoadState.NotLoading(true), LoadState.NotLoading(true), LoadState.NotLoading(true))
            val items = remember { flowOf(PagingData.from(found, sourceLoadStates = done)) }.collectAsLazyPagingItems()
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                FontScale(fontScale) {
                    LibraryScreen(
                        mode = mode, overview = LibraryOverview(documentCount = documents.size, favoriteCount = 1, folders = listOf("Work", "Home")),
                        items = items, folder = "", favoritesOnly = false, sort = sort, onFolderChange = {},
                        onFavoritesOnlyChange = {}, trashCount = 0, query = query, busy = false, busyLabel = null,
                        snackbarHostState = remember { SnackbarHostState() }, onQueryChange = {}, onOpenDocument = {}, onStartScan = {},
                        onImportImages = {}, onImportPdf = {}, onTrash = {}, onSearch = {}, onBack = {}, onBulkDelete = { false },
                        onShareSelected = {}, onRenameFolder = { _, _ -> }, onTab = {}, savedGrid = grid, recentSearches = recent,
                        // Search shows its hits in sections (W5-A): the scans given here are the library's hits.
                        oneSearch = if (mode == ScanProDestinations.SEARCH) OneSearchUi(OneSearchState(query, query.isNotBlank(), OneSearchResults(scans = found))) else null
                    )
                }
            }
        }
        // The first page comes through Paging: wait until the first-load spinner has gone.
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag(LIBRARY_FIRST_LOAD_TAG)).fetchSemanticsNodes().isEmpty() }
        rule.waitForIdle()
    }

    @Composable
    private fun FontScale(scale: Float, content: @Composable () -> Unit) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, scale), content = content)
    }

    private fun layoutOf(node: SemanticsNode): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.first()
    }

    /** The lines of [title] as drawn; fails when a line ends inside a word. */
    private fun assertBreaksOnlyBetweenWords(title: String) {
        val node = rule.onNode(hasText(title), useUnmergedTree = true).fetchSemanticsNode()
        val l = layoutOf(node)
        val lines = (0 until l.lineCount).map { title.substring(l.getLineStart(it), l.getLineEnd(it, visibleEnd = false)) }
        for (line in 0 until l.lineCount - 1) {
            val end = l.getLineEnd(line, visibleEnd = false)
            val before = title[end - 1]
            val after = title.getOrNull(end)
            assertTrue(
                "\"$title\" breaks inside a word: $lines",
                before.isWhitespace() || before == '-' || after == null || after.isWhitespace()
            )
        }
    }

    @Test
    fun gridNamesBreakOnlyBetweenWordsAtTwiceTheTextSize() {
        show(ScanProDestinations.FILES, grid = true, fontScale = 2f)
        // The folders block heads the list now, so the first cards are scrolled into view; the others are checked as far as the lazy grid has laid them out.
        scrollToTitle(titles[1])
        val shown = titles.filter { rule.onAllNodes(hasText(it), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue("cards on screen: $shown", titles[0] in shown && titles[1] in shown)
        shown.forEach(::assertBreaksOnlyBetweenWords)
    }

    /** Scrolls the list until [title] is laid out (the folders block above the documents takes the first screenful). */
    private fun scrollToTitle(title: String) {
        rule.onNode(androidx.compose.ui.test.hasScrollAction() and !androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)).performScrollToNode(hasText(title))
        rule.waitForIdle()
    }

    private fun top(text: String) = rule.onNode(hasText(text), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
    private fun left(text: String) = rule.onNode(hasText(text), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left

    @Test
    fun gridIsOneColumnWithABoundedPreviewAtTwiceTheTextSize() {
        // Ordered by name: with date headers (the default order) each card sits under its own header, which is not what this test is about.
        show(ScanProDestinations.FILES, grid = true, fontScale = 2f, sort = LibrarySort.NAME)
        val firstLeft = left(titles[0])
        val firstTop = top(titles[0])
        // The control row under the segments takes room, so the second card may start below the fold: scroll to it.
        rule.onNode(androidx.compose.ui.test.hasScrollAction() and !androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)).performScrollToNode(hasText(titles[1]))
        rule.waitForIdle()
        assertEquals("one column: the names start at the same x", firstLeft, left(titles[1]), 1f)
        assertTrue("the second card is on its own row (under the first one's top: $firstTop)", top(titles[1]) > 0f)
        val px = rule.density.density
        val previews = rule.onAllNodes(hasTestTag(DOCUMENT_GRID_PREVIEW_TAG), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("previews on screen", previews.isNotEmpty())
        previews.forEach { assertTrue("preview ${it.size.height / px} dp tall", it.size.height / px <= 200.5f) }
        // The whole name: nothing cut at the end either, with the card's full width for it.
        titles.take(2).forEach { assertFalse("\"$it\" is cut short", layoutOf(rule.onNode(hasText(it), useUnmergedTree = true).fetchSemanticsNode()).hasVisualOverflow) }
    }

    @Test
    fun gridKeepsTwoColumnsOfPageShapedPreviewsAtTheNormalTextSize() {
        show(ScanProDestinations.FILES, grid = true)
        assertEquals("two columns: the first two names share a row", top(titles[0]), top(titles[1]), 1f)
        assertTrue(left(titles[1]) > left(titles[0]) + 100)
        val px = rule.density.density
        // (360 - 32 - 12) / 2 = 158 dp cards, 138 dp inside: the preview is as wide as that and page-shaped.
        val preview = rule.onAllNodes(hasTestTag(DOCUMENT_GRID_PREVIEW_TAG), useUnmergedTree = true).fetchSemanticsNodes().first()
        assertEquals(138f, preview.size.width / px, 0.7f)
        assertEquals(138f / 0.78f, preview.size.height / px, 1f)
    }

    @Test
    fun gridColumnsFollowTheTextSize() {
        // A 360 dp phone has 328 dp for the grid, a 411 dp one 379 dp, an 840 dp tablet 808 dp.
        assertEquals(2, documentGridColumns(328.dp, 1f))
        assertEquals(2, documentGridColumns(328.dp, 1.5f))
        assertEquals(1, documentGridColumns(328.dp, 1.8f))
        assertEquals(1, documentGridColumns(328.dp, 2f))
        assertEquals(2, documentGridColumns(379.dp, 1.8f))
        assertEquals(1, documentGridColumns(379.dp, 2f))
        assertEquals(4, documentGridColumns(808.dp, 1f))
        assertEquals(3, documentGridColumns(808.dp, 2f))
        assertEquals("never none", 1, documentGridColumns(100.dp, 1f))
    }

    @Test
    fun listShowsTheWholeNameSizeAndDateAtTwiceTheTextSize() {
        show(ScanProDestinations.FILES, grid = false, fontScale = 2f)
        val name = layoutOf(rule.onNode(hasText(titles[0]), useUnmergedTree = true).fetchSemanticsNode())
        assertFalse("the name is cut short at ${name.lineCount} lines", name.hasVisualOverflow)
        val meta = layoutOf(rule.onAllNodes(hasText("12 pages", substring = true), useUnmergedTree = true).fetchSemanticsNodes().first())
        assertFalse("pages, size and date are cut short", meta.hasVisualOverflow)
    }

    @Test
    fun searchSnippetShowsTheMatchedWordAtTwiceTheTextSize() {
        show(ScanProDestinations.SEARCH, fontScale = 2f, query = "northwind", found = documents.take(1))
        val node = rule.onNode(hasText("Northwind Studio", substring = true), useUnmergedTree = true).fetchSemanticsNode()
        val text = node.config[SemanticsProperties.Text].first().text
        val l = layoutOf(node)
        val shownUpTo = l.getLineEnd(l.lineCount - 1, visibleEnd = true)
        val wordEnd = text.indexOf("Northwind") + "Northwind".length
        assertTrue("\"$text\" is shown up to $shownUpTo, the matched word ends at $wordEnd", shownUpTo >= wordEnd)
    }

    @Test
    fun snippetStartsNearItsMatchedWord() {
        val open = SNIPPET_MATCH_START
        val close = SNIPPET_MATCH_END
        assertEquals("…Bill to: ${open}Northwind$close Studio", snippetFromMatch("Due: 13 Nov 2026 Bill to: ${open}Northwind$close Studio"))
        // Near the start already, or no marked word: unchanged.
        assertEquals("Bill to: ${open}Northwind$close", snippetFromMatch("Bill to: ${open}Northwind$close"))
        assertEquals("no marks here at all, only words", snippetFromMatch("no marks here at all, only words"))
        // No space to cut on close before the match: cut at the match itself.
        assertEquals("…${open}northwind$close.example", snippetFromMatch("first words then accounts-payable-department@${open}northwind$close.example"))
    }

    @Test
    fun listDoesNotMoveWhenSelectionStarts() {
        show(ScanProDestinations.FILES, grid = false)
        // The first name takes two lines beside its star and ⋮; without ⋮ it used to fit on one, and the list moved up.
        val before = top(titles[1])
        rule.selectViaSheet(rule.onNodeWithText(titles[2]))
        rule.waitForIdle()
        rule.onNodeWithText("1 selected").assertExists()
        assertEquals("the second row stays where it was", before, top(titles[1]), 1f)
    }

    @Test
    fun sortButtonSaysWhichOrderIsOn() {
        show(ScanProDestinations.FILES)
        // The sort button moved from the bar into the control row (UX round 3); it still names the order as its state.
        rule.onNode(androidx.compose.ui.test.SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Recent, Newest first")).assertExists()
    }

    @Test
    fun aSearchThatFindsNothingOffersToClearTheSearch() {
        show(ScanProDestinations.SEARCH, query = "zebra", found = emptyList())
        rule.onNodeWithText("Clear search").assertExists()
        rule.onNodeWithText("Clear filters").assertDoesNotExist()
    }

    @Test
    fun onThisPhoneRowKeepsSizeAndDateWhenTheFolderPathIsLong() {
        val name = "Rental agreement 2026.docx"
        val file = PhoneFile(
            Uri.parse("content://media/external/file/1"), name, PhoneFiles.kindOf(null, name)!!, PhoneFiles.mimeForName(name),
            64_000, 1_763_280_000_000L, "Download/WhatsApp Documents"
        )
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                PhoneFilesList(
                    state = PhoneFilesState(hasAccess = true, all = listOf(file)), onRefresh = {}, onQueryChange = {}, onFilterChange = {},
                    onSortChange = {}, onToggleSelection = {}, onClearSelection = {}, onOpen = {}, onFileAction = { _, _ -> }, onSelectionAction = {}
                )
            }
        }
        rule.waitForIdle()
        val node = rule.onNode(hasText("WhatsApp", substring = true), useUnmergedTree = true).fetchSemanticsNode()
        val text = node.config[SemanticsProperties.Text].first().text
        val l = layoutOf(node)
        // The folder is shown by its last name only ("…/WhatsApp Documents": UX audit 2026-12-19, item 7), still after the size and the date.
        assertTrue("only the last folder is named: \"$text\"", "Download/" !in text && text.endsWith("…/WhatsApp Documents"))
        val folderAt = text.indexOf("…/")
        assertTrue("size and date come first: \"$text\"", folderAt > text.indexOf("2025") && text.indexOf("2025") > text.indexOf("kB"))
        assertTrue("\"$text\" is shown up to ${l.getLineEnd(0, visibleEnd = true)}", l.getLineEnd(0, visibleEnd = true) >= folderAt)
    }

    @Test
    fun gridNamesBreakOnlyBetweenWordsAtOneAndAHalfTimesTheTextSize() {
        show(ScanProDestinations.FILES, grid = true, fontScale = 1.5f)
        scrollToTitle(titles[1])
        titles.filter { rule.onAllNodes(hasText(it), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            .also { assertTrue("cards on screen: $it", it.size >= 2) }
            .forEach(::assertBreaksOnlyBetweenWords)
    }

    @Test
    fun listNamesBreakOnlyBetweenWordsAtTwiceTheTextSize() {
        show(ScanProDestinations.FILES, grid = false, fontScale = 2f)
        scrollToTitle(titles[1])
        titles.filter { rule.onAllNodes(hasText(it), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            .also { assertTrue("cards on screen: $it", it.size >= 2) }
            .forEach(::assertBreaksOnlyBetweenWords)
    }

    private fun name(node: SemanticsNode): String =
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: "node ${node.id}"

    /**
     * What is wrong with the tap targets wholly on screen: one whose touch area is under 48 dp either way, or two
     * whose touch areas overlap (a small button's area is stretched to 48 dp; it must not reach into its neighbour).
     * A target inside another (a card's ⋮, the field's clear button) is not an overlap.
     */
    private fun smallTargets(): List<String> {
        val px = rule.density.density
        val nodes = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter {
            val shown = it.boundsInRoot
            shown.width >= it.size.width - 1 && shown.height >= it.size.height - 1
        }
        val problems = mutableListOf<String>()
        nodes.forEach { node ->
            val t = node.touchBoundsInRoot
            if (t.width / px < 47.5f || t.height / px < 47.5f) problems += "${name(node)} ${t.width / px}x${t.height / px}"
        }
        for (i in nodes.indices) for (j in i + 1 until nodes.size) {
            val a = nodes[i].touchBoundsInRoot
            val b = nodes[j].touchBoundsInRoot
            val both = a.intersect(b)
            val inside = both == a || both == b
            if (both.width > px && both.height > px && !inside) problems += "${name(nodes[i])} overlaps ${name(nodes[j])} by ${both.width / px}x${both.height / px}"
        }
        return problems
    }

    @Test
    fun filesGridTapTargetsAre48dp() {
        show(ScanProDestinations.FILES, grid = true)
        assertTrue("under 48 dp: ${smallTargets()}", smallTargets().isEmpty())
    }

    @Test
    fun filesListTapTargetsAre48dp() {
        show(ScanProDestinations.FILES, grid = false)
        assertTrue("under 48 dp: ${smallTargets()}", smallTargets().isEmpty())
    }

    @Test
    fun selectionModeTapTargetsAre48dp() {
        show(ScanProDestinations.FILES, grid = true)
        rule.selectViaSheet(rule.onNodeWithText(titles[0]))
        rule.waitForIdle()
        rule.onNodeWithText("1 selected").assertExists()
        assertTrue("under 48 dp: ${smallTargets()}", smallTargets().isEmpty())
    }

    @Test
    fun searchResultsTapTargetsAre48dp() {
        show(ScanProDestinations.SEARCH, query = "northwind")
        assertTrue("under 48 dp: ${smallTargets()}", smallTargets().isEmpty())
    }

    @Test
    fun recentSearchesTapTargetsAre48dp() {
        show(ScanProDestinations.SEARCH, recent = listOf("invoice", "passport"))
        rule.onNodeWithText("passport").assertExists()
        assertTrue("under 48 dp: ${smallTargets()}", smallTargets().isEmpty())
    }
}

private const val DAY = 24L * 60 * 60 * 1000
