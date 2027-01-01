package com.example.scanpro.feature.library

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.unit.Density
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.DocumentFacet
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.data.LibrarySort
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
import java.io.File

/** Where a render is saved when `SCANPRO_RENDER_DIR` names a folder (an agent looks at them; normal runs write nothing). */
internal fun saveRender(rule: ComposeContentTestRule, name: String) {
    val dir = System.getenv("SCANPRO_RENDER_DIR") ?: return
    File(dir).mkdirs()
    val image = rule.onRoot().captureToImage().asAndroidBitmap()
    File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
}

/** Fixed data and recorded actions for the Files > Scans folder tests. */
internal class FolderHarness {
    val opened = mutableListOf<String>()
    val created = mutableListOf<String>()
    val moved = mutableListOf<Pair<Set<String>, String>>()
    val deleted = mutableListOf<Set<String>>()
    val shared = mutableListOf<Set<String>>()
    val renamed = mutableListOf<Pair<String, String>>()
    var scans = 0
    val openedDocs = mutableListOf<String>()
    /** The whole list, for Select all; the pages given to [Screen] are then only the first ones of it. */
    var allListed: (suspend () -> List<DocumentSummary>)? = null
    val starred = mutableListOf<Pair<Set<String>, Boolean>>()
    var loadForExport: suspend (String) -> com.example.scanpro.model.ScanDocument? = { null }

    val others = (1..3).map { i ->
        DocumentSummary(
            id = "o$i", title = "Receipt number $i", createdAt = 1_797_000_000_000L - i * DAY, updatedAt = 1_797_000_000_000L - i * DAY,
            pdfPath = "", pageCount = 1, coverPath = null, sizeBytes = 100_000L, folderName = if (i == 1) "Home" else ""
        )
    }

    fun overview(folders: List<String>, perFolder: Int = 3, extraFacets: List<DocumentFacet> = emptyList()) = LibraryOverview(
        documentCount = folders.size * perFolder + 2,
        favoriteCount = 0,
        folders = folders,
        facets = folders.flatMap { f -> List(perFolder) { DocumentFacet(f, false, emptyList()) } } + extraFacets +
            List(2) { DocumentFacet("", false, emptyList()) },
        revision = 1L
    )

    @Composable
    fun Screen(
        overview: LibraryOverview, folder: String = "", listed: List<String> = emptyList(), fontScale: Float = 1f,
        documents: List<DocumentSummary> = others, locked: Set<String> = emptySet(), hidden: Set<String> = emptySet(),
        grid: Boolean = true, swipeHint: Boolean = false
    ) {
        val done = LoadStates(LoadState.NotLoading(true), LoadState.NotLoading(true), LoadState.NotLoading(endOfPaginationReached = allListed == null))
        val items = remember(documents) { flowOf(PagingData.from(documents, sourceLoadStates = done)) }.collectAsLazyPagingItems()
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                LibraryScreen(
                    mode = ScanProDestinations.FILES, overview = overview, items = items, folder = folder, favoritesOnly = false,
                    sort = LibrarySort.UPDATED, onFolderChange = { opened += it }, onFavoritesOnlyChange = {}, trashCount = 0, query = "",
                    busy = false, busyLabel = null, snackbarHostState = remember { SnackbarHostState() }, onQueryChange = {},
                    onOpenDocument = { openedDocs += it }, loadForExport = loadForExport, onStartScan = { scans++ }, onImportImages = {}, onImportPdf = {}, onTrash = {}, onSearch = {},
                    onBack = {}, onBulkDelete = { deleted += it; true }, onShareSelected = { shared += it }, onRenameFolder = { _, _ -> }, onTab = {},
                    lockedFolders = locked, hiddenFolders = hidden, listedFolders = listed,
                    onCreateFolder = { created += it },
                    onMoveToFolder = { ids, target -> moved += ids to target },
                    documentsToMove = { others }, allListed = allListed, onSetFavorite = { ids, star -> starred += ids to star },
                    savedGrid = grid, swipeHintDue = swipeHint, onRenameDocument = { id, title -> renamed += id to title }
                )
            }
        }
    }

    companion object { const val DAY = 86_400_000L }
}

/**
 * Folders as places (UX round 4, W4-A) on the real Files screen at 360 dp: the tiles and their counts, the "New folder"
 * tile, an empty folder's two buttons, scanning from inside a folder and the way back out. Sizes are asserted, not only
 * looked at: the block is bounded at 200 % text, a long name wraps inside its tile, and every tile is a 48 dp target.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class FolderTilesLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()
    private val h = FolderHarness()

    private fun show(content: @Composable FolderHarness.() -> Unit) {
        rule.setContent { h.content() }
        rule.awaitFirstPage()
        rule.waitForIdle()
    }

    private fun bounds(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    private val dp get() = rule.density.density

    /** A chip's whole rectangle, also when the sideways-scrolling line has part of it off screen (the clipped bounds are empty there). */
    private fun whole(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().let { androidx.compose.ui.geometry.Rect(it.positionInRoot, androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat())) }
    private fun centreY(tag: String) = whole(tag).let { (it.top + it.bottom) / 2f }

    @Test
    fun foldersShowAsOneLineOfChipsWithCountsAndNewFolderLast() {
        show { Screen(overview(listOf("Home", "Work", "Taxes"))) }
        listOf("Home", "Work", "Taxes").forEach { rule.onNodeWithTag(folderTileTag(it)).assertExists() }
        // The count is a bare figure on the chip; the whole phrase is what TalkBack reads.
        rule.onAllNodes(hasText("3"), useUnmergedTree = true).fetchSemanticsNodes().let { assertEquals(3, it.size) }
        rule.onNode(hasTestTag(folderTileTag("Home")) and hasContentDescription("Home folder, 3 documents")).assertExists()
        rule.onNodeWithTag(FOLDER_NEW_TILE_TAG).assertExists()
        // One line, by name: Home, Taxes, Work, then New folder (UX audit 2026-12-19, item 6).
        val tags = listOf(folderTileTag("Home"), folderTileTag("Taxes"), folderTileTag("Work"), FOLDER_NEW_TILE_TAG)
        tags.forEach {
            val b = whole(it)
            assertEquals("$it on the one line", centreY(tags.first()), centreY(it), 1f)
            assertTrue("$it is at least 48 dp tall (${b.height / dp})", b.height / dp >= 47.9f)
            assertTrue("$it is at most 220 dp wide (${b.width / dp})", b.width / dp <= 220.1f)
        }
        tags.zipWithNext().forEach { (l, r) -> assertTrue("$l before $r", whole(l).right <= whole(r).left) }
        assertTrue("the first chip starts inside the screen", bounds(tags.first()).left / dp >= 15.9f)
        // The block is one chip tall, so the documents start right under it.
        assertTrue("block ${bounds(FOLDER_TILES_TAG).height / dp} dp tall", bounds(FOLDER_TILES_TAG).height / dp < 64f)
        rule.onNodeWithText("Receipt number 1").assertExists()
        rule.onNodeWithText("Receipt number 3").assertExists()
        saveRender(rule, "folders-chips-360")
    }

    @Test
    fun tappingATileOpensThatFolder() {
        show { Screen(overview(listOf("Home", "Work"))) }
        rule.onNodeWithTag(folderTileTag("Work")).performClick()
        assertEquals(listOf("Work"), h.opened)
    }

    @Test
    fun aFolderMadeEmptyIsListedWithoutAZero() {
        show { Screen(overview(listOf("Home")), listed = listOf("Receipts")) }
        rule.onNodeWithTag(folderTileTag("Receipts")).assertExists()
        // No "0" on the chip; TalkBack still hears that it is empty.
        assertTrue(rule.onAllNodes(hasText("0"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        rule.onNode(hasTestTag(folderTileTag("Receipts")) and hasContentDescription("Receipts folder, 0 documents")).assertExists()
    }

    @Test
    fun aLockedFolderKeepsItsLockAndHidesItsCountWhileClosed() {
        show { Screen(overview(listOf("Home", "Private")), locked = setOf("private"), hidden = setOf("private")) }
        rule.onNodeWithTag(folderTileTag("Private")).assertExists()
        rule.onNode(hasTestTag(folderTileTag("Private")) and hasContentDescription("Private folder, Locked")).assertExists()
        rule.onNode(hasTestTag(folderTileTag("Home")) and hasContentDescription("Home folder, 3 documents")).assertExists()
        // Only Home's count is drawn.
        rule.onAllNodes(hasText("3"), useUnmergedTree = true).fetchSemanticsNodes().let { assertEquals(1, it.size) }
    }

    @Test
    fun allFoldersOpensTheGridOfTilesAndShowFewerClosesIt() {
        val names = (1..8).map { "Folder $it" }
        show { Screen(overview(names)) }
        // Every folder is on the line (it scrolls sideways), and the line ends in "All folders (8)".
        names.forEach { rule.onNodeWithTag(folderTileTag(it)).assertExists() }
        assertEquals(centreY(folderTileTag("Folder 1")), centreY(folderTileTag("Folder 8")), 1f)
        rule.onNodeWithTag(FOLDER_TILES_TOGGLE_TAG).performScrollTo()
        assertTrue("the toggle is a 48 dp target", bounds(FOLDER_TILES_TOGGLE_TAG).height / dp >= 47.9f)
        rule.onNodeWithText("All folders (8)").performClick()
        rule.waitForIdle()
        // The grid: two columns at 360 dp, each tile with its count in words, all inside the screen.
        names.forEach { rule.onNodeWithTag(folderTileTag(it)).assertExists() }
        assertEquals(bounds(folderTileTag("Folder 1")).top, bounds(folderTileTag("Folder 2")).top, 1f)
        assertTrue(bounds(folderTileTag("Folder 3")).top > bounds(folderTileTag("Folder 1")).bottom)
        rule.onAllNodes(hasText("3 documents"), useUnmergedTree = true).fetchSemanticsNodes().let { assertEquals(8, it.size) }
        names.forEach { bounds(folderTileTag(it)).let { b -> assertTrue("$it inside the screen", b.left >= 0f && b.right / dp <= 360.01f) } }
        rule.onNodeWithText("Show fewer folders").performClick()
        rule.waitForIdle()
        assertEquals(centreY(folderTileTag("Folder 1")), centreY(folderTileTag("Folder 8")), 1f)
    }

    @Test
    fun theLineIsBoundedAtTwiceTheTextSizeAndALongNameWrapsInsideItsChip() {
        val long = "Quarterly accounts and supplier invoices for the Northwind studio"
        show { Screen(overview(listOf("Home", long)), fontScale = 2f) }
        val chip = whole(folderTileTag(long))
        assertTrue("chip ${chip.width / dp} dp wide", chip.width / dp <= 220.1f)
        assertTrue("the first chip starts inside the screen", bounds(folderTileTag("Home")).left / dp >= 15.9f)
        // The name takes at most two lines, then ends in an ellipsis; the line stays a small part of the screen.
        val layout = rule.onNode(hasText(long), useUnmergedTree = true).fetchSemanticsNode().let { n ->
            val out = mutableListOf<TextLayoutResult>(); n.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out); out.first()
        }
        assertTrue("name lines ${layout.lineCount}", layout.lineCount <= 2)
        assertTrue("chip height ${chip.height / dp} dp", chip.height / dp in 47.9f..120f)
        assertTrue("block ${bounds(FOLDER_TILES_TAG).height / dp} dp", bounds(FOLDER_TILES_TAG).height / dp < 130f)
        // New folder is reached by scrolling the line, and is a whole 48 dp target there.
        rule.onNodeWithTag(FOLDER_NEW_TILE_TAG).performScrollTo()
        bounds(FOLDER_NEW_TILE_TAG).let { b -> assertTrue("new folder on screen: ${b.left / dp}..${b.right / dp}", b.left >= 0f && b.right / dp <= 360.01f && b.height / dp >= 47.9f) }
        saveRender(rule, "folders-chips-200pc")
    }

    @Test
    fun theNewFolderTileIsATapTargetWithItsLabel() {
        // The dialog it opens holds a text field, which never goes idle in Robolectric (BUILD_AND_TEST.md): its outcome is
        // the pure newFolderOutcome, tested in FolderTilesTest.
        show { Screen(overview(listOf("Home"))) }
        rule.onNode(hasTestTag(FOLDER_NEW_TILE_TAG) and hasClickAction()).assertExists()
        rule.onNode(hasText("New folder"), useUnmergedTree = true).assertExists()
    }

    @Test
    fun insideAnEmptyFolderTheScreenOffersScanIntoItAndMoveDocumentsHere() {
        show { Screen(overview(listOf("Home", "Work")), folder = "Work", listed = listOf("Work"), documents = emptyList()) }
        // The bar names the folder and has a way back; no tiles inside a folder.
        rule.onNodeWithTag(FOLDER_TILES_TAG).assertDoesNotExist()
        rule.onNode(hasContentDescription("Back to all documents")).assertExists()
        rule.onNodeWithTag(FOLDER_IN_LINE_TAG).assertExists()
        rule.onNodeWithText("New scans go to Work").assertExists()
        rule.onNodeWithText("This folder is empty").assertExists()
        rule.onNodeWithText("Scan into Work").assertExists()
        rule.onNodeWithText("Move documents here").assertExists()
        saveRender(rule, "folders-empty-folder-360")
        // Scanning from inside the folder asks for a scan (the route passes the folder to the camera).
        rule.onNodeWithText("Scan into Work").performClick()
        assertEquals(1, h.scans)
        rule.onNode(hasContentDescription("Back to all documents")).performClick()
        assertEquals(listOf(""), h.opened)
    }

    @Test
    fun moveDocumentsHereMovesTheTickedOnesIntoTheFolder() {
        show { Screen(overview(listOf("Work")), folder = "Work", listed = listOf("Work"), documents = emptyList()) }
        rule.onNodeWithText("Move documents here").performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Receipt number 2")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Receipt number 2").performClick()
        rule.onNodeWithText("Receipt number 3").performClick()
        rule.onNodeWithText("Move 2 documents here").performClick()
        rule.waitForIdle()
        assertEquals(listOf(setOf("o2", "o3") to "Work"), h.moved)
    }

    @Test
    fun theEmptyFolderButtonsStayOnScreenAtTwiceTheTextSize() {
        show { Screen(overview(listOf("Work")), folder = "Work", listed = listOf("Work"), documents = emptyList(), fontScale = 2f) }
        listOf("Scan into Work", "Move documents here").forEach { label ->
            val n = rule.onNode(hasText(label), useUnmergedTree = true)
            n.assertExists()
            val b = n.fetchSemanticsNode().boundsInRoot
            assertTrue("$label within the screen: ${b.left / dp}..${b.right / dp}", b.left >= 0f && b.right / dp <= 360.01f)
        }
        saveRender(rule, "folders-empty-folder-200pc")
    }

    @Test
    fun tilesAreNotShownInsideAFolderOrWithNoDocuments() {
        show { Screen(overview(listOf("Work")), folder = "Work") }
        rule.onNodeWithTag(FOLDER_TILES_TAG).assertDoesNotExist()
        assertFalse(rule.onAllNodes(hasTestTag(FOLDER_NEW_TILE_TAG)).fetchSemanticsNodes().isNotEmpty())
    }
}

/** The same screen in Tamil, the longest language of the app: the tiles keep inside the screen and their labels are translated. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h800dp-xxhdpi")
class FolderTilesTamilLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()
    private val h = FolderHarness()
    private val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun tilesAndTheEmptyFolderStayInsideTheScreenInTamil() {
        rule.setContent { h.Screen(h.overview(listOf("Home", "Work", "Taxes", "Receipts and other long names")), fontScale = 1.3f) }
        rule.awaitFirstPage()
        rule.waitForIdle()
        saveRender(rule, "folders-tiles-tamil")
        val dp = rule.density.density
        val newLabel = app.getString(com.example.scanpro.R.string.r4f_folder_new)
        assertTrue("translated: $newLabel", newLabel != "New folder" && newLabel.isNotBlank())
        // The line of chips: each a 48 dp target, each reached whole by scrolling the line.
        listOf(folderTileTag("Home"), folderTileTag("Receipts and other long names"), FOLDER_NEW_TILE_TAG).forEach {
            rule.onNodeWithTag(it).performScrollTo()
            val b = rule.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot
            assertTrue("chip $it ${b.left / dp}..${b.right / dp}", b.left >= 0f && b.right / dp <= 360.01f)
            assertTrue("chip $it height ${b.height / dp}", b.height / dp >= 47.9f && b.height / dp < 140f)
        }
        // "All folders" opens the grid of tiles, where the counts are written out.
        rule.onNodeWithTag(FOLDER_TILES_TOGGLE_TAG).performScrollTo().performClick()
        rule.waitForIdle()
        listOf(folderTileTag("Home"), folderTileTag("Receipts and other long names"), FOLDER_NEW_TILE_TAG).forEach {
            val b = rule.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot
            assertTrue("$it ${b.left / dp}..${b.right / dp}", b.left >= 0f && b.right / dp <= 360.01f)
            assertTrue("$it height ${b.height / dp}", b.height / dp >= 47.9f && b.height / dp < 200f)
        }
        // The count line is whole ("3 ஆவணங்கள்"), not cut to "3 ஆவண…".
        val counts = rule.onAllNodes(hasText(app.resources.getQuantityString(com.example.scanpro.R.plurals.lib_document_count, 3, 3)), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue(counts.isNotEmpty())
        counts.forEach { n ->
            val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            n.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(out)
            // Every character is on a line: an ellipsis would end the last line before the text's end.
            out.firstOrNull()?.let { l -> assertEquals("count cut short", l.layoutInput.text.length, l.getLineEnd(l.lineCount - 1, visibleEnd = true)) }
        }

    }

    @Test
    fun theEmptyFolderStateInTamilShowsBothButtons() {
        rule.setContent { h.Screen(h.overview(listOf("Work")), folder = "Work", listed = listOf("Work"), documents = emptyList()) }
        rule.awaitFirstPage()
        rule.waitForIdle()
        val dp = rule.density.density
        listOf(app.getString(com.example.scanpro.R.string.r4f_empty_scan_into, "Work"), app.getString(com.example.scanpro.R.string.r4f_empty_move_here)).forEach { label ->
            val b = rule.onNode(hasText(label), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue("$label ${b.left / dp}..${b.right / dp}", b.left >= 0f && b.right / dp <= 360.01f)
        }
        saveRender(rule, "folders-empty-folder-tamil")
    }
}
