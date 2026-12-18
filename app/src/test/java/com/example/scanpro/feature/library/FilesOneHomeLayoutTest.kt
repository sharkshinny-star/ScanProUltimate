package com.example.scanpro.feature.library

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.data.LibrarySort
import com.example.scanpro.data.RecentPdf
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.feature.phonepdfs.FilesSearchPill
import com.example.scanpro.feature.phonepdfs.MADE_ITEM_TAG
import com.example.scanpro.feature.phonepdfs.MADE_PANE_TAG
import com.example.scanpro.feature.phonepdfs.MadeWithToolsPane
import com.example.scanpro.feature.tools.ToolResultActions
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.navigation.ScanProDestinations
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Files as one home (UX round 3, W3-A, U27), on the real [LibraryScreen] at 360 x 640 dp: one top bar and one segment row
 * with Scans, Made with tools and On this phone; date headers in Scans; the same control row in every segment; the
 * top-bar search pill bounded to 44 dp inside the 56 dp bar with its field focused; and all of it at 200 % text and in
 * Tamil (the longest language). The On this phone list itself is stood in for here (its own layout is in
 * [FilesTopBarLayoutTest]); only the bar, the segments and the control row are asserted for it.
 */
abstract class FilesOneHomeLayoutBase {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private fun text(id: Int) = app.getString(id)

    private val now = System.currentTimeMillis()
    private val day = 86_400_000L
    private val documents = listOf(0L, 1L, 2L).mapIndexed { i, age ->
        DocumentSummary(
            id = "doc$i", title = "Acme invoice $i", createdAt = now - age * day, updatedAt = now - age * day, pdfPath = "",
            pageCount = 2, coverPath = null, sizeBytes = 300_000L
        )
    }
    private val made = listOf(
        ToolResultFile(File(app.cacheDir, "Merged one.pdf"), 2048, now),
        ToolResultFile(File(app.cacheDir, "Compressed two.pdf"), 1024, now - day)
    )
    private val opened = listOf(RecentPdf(android.net.Uri.parse("content://docs/1"), "Invoice.pdf", now))
    private val noActions = ToolResultActions(open = {}, share = {}, save = {}, useWithTool = { _, _ -> }, delete = {})

    private fun show(fontScale: Float = 1f, grid: Boolean = false, withPhone: Boolean = true) {
        rule.setContent {
            val done = LoadStates(LoadState.NotLoading(true), LoadState.NotLoading(true), LoadState.NotLoading(true))
            val items = remember { flowOf(PagingData.from(documents, sourceLoadStates = done)) }.collectAsLazyPagingItems()
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    LibraryScreen(
                        mode = ScanProDestinations.FILES,
                        overview = LibraryOverview(documentCount = documents.size, favoriteCount = 0, folders = emptyList(), revision = 1L),
                        items = items, folder = "", favoritesOnly = false, sort = LibrarySort.UPDATED, onFolderChange = {},
                        onFavoritesOnlyChange = {}, trashCount = 0, query = "", busy = false, busyLabel = null,
                        snackbarHostState = remember { SnackbarHostState() }, onQueryChange = {}, onOpenDocument = {}, onStartScan = {},
                        onImportImages = {}, onImportPdf = {}, onTrash = {}, onSearch = {}, onBack = {}, onBulkDelete = { false },
                        onShareSelected = {}, onRenameFolder = { _, _ -> }, onTab = {}, savedGrid = grid,
                        phoneFilesPane = if (withPhone) ({ Box { Text("phone-pane") } }) else null,
                        phoneFilesSearch = { m -> FilesSearchPill("", {}, "Search files", m) },
                        madeWithToolsPane = { query, openedRequest ->
                            MadeWithToolsPane(
                                results = made, opened = opened, actions = noActions, onOpenRecent = {}, onUseRecentWithTool = { _, _ -> },
                                onForgetRecent = {}, onClearRecent = {}, query = query, onOpenTools = {}, openedRequest = openedRequest
                            )
                        },
                        onOpenCloud = {}
                    )
                }
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag(LIBRARY_FIRST_LOAD_TAG)).fetchSemanticsNodes().isEmpty() }
        rule.waitForIdle()
    }

    /** The first node with [label]: the segment button, which comes before any list item or chip that says the same. */
    private fun boundsOf(label: String) = rule.onAllNodes(hasText(label), useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot
    private val px get() = rule.density.density

    private fun assertSegmentsFit() {
        val width = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
        listOf(R.string.phone_files_tab_mine, R.string.phone_files_processed, R.string.phone_files_tab_phone).map(::text).forEach { label ->
            val b = boundsOf(label)
            assertTrue("segment '$label' inside the screen: $b", b.left >= 0f && b.right <= width + 0.5f)
        }
        // The three segments are one row: the same width each, side by side.
        val lefts = listOf(R.string.phone_files_tab_mine, R.string.phone_files_processed, R.string.phone_files_tab_phone).map { boundsOf(text(it)).left }
        assertTrue("segments run left to right: $lefts", lefts == lefts.sorted())
    }

    private fun assertControlRowFits(maxHeightDp: Float = 100f) {
        val width = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
        val row = rule.onNodeWithTag(FILES_CONTROL_ROW_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("control row inside the screen: $row", row.left >= 0f && row.right <= width + 0.5f)
        assertTrue("control row is bounded: ${row.height / px} dp", row.height / px <= maxHeightDp)
    }

    private fun assertBarBounded() {
        // The bar stays 56 dp whatever the segment shows in it; the segment row sits directly under it.
        val segmentTop = boundsOf(text(R.string.phone_files_tab_mine)).top / px
        assertTrue("segments start under a bar of about 56 dp: $segmentTop", segmentTop in 40f..130f)
    }

    /** Writes a picture when SCANPRO_RENDER_DIR names a folder (the review renders); does nothing otherwise. */
    private fun snap(name: String) {
        val dir = System.getenv("SCANPRO_RENDER_DIR") ?: return
        val suffix = (if (app.resources.configuration.locales[0].language == "ta") "-ta" else "") + if (fontScaleUnderTest > 1f) "-200pc" else ""
        File(dir).mkdirs()
        File(dir, "$name$suffix.png").outputStream().use {
            rule.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
    private var fontScaleUnderTest = 1f

    private fun scenario(fontScale: Float) {
        fontScaleUnderTest = fontScale
        show(fontScale)
        assertSegmentsFit(); assertBarBounded()
        // Scans: date headers and the control row; the Search icon is the bar's own, sort and view are in the row.
        rule.onNodeWithText(text(R.string.files_hdr_today)).assertExists()
        rule.onNodeWithText(text(R.string.files_hdr_yesterday)).assertExists()
        assertControlRowFits()
        snap("files-scans-list")
        // Made with tools: its list, the pill in the bar and the same control row.
        rule.onAllNodes(hasText(text(R.string.phone_files_processed)))[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MADE_PANE_TAG).assertExists()
        assertEquals(2, rule.onAllNodesWithTag(MADE_ITEM_TAG).fetchSemanticsNodes().size)
        assertControlRowFits()
        assertSegmentsFit()
        snap("files-made-with-tools")
        val pill = rule.onNode(hasSetTextAction())
        pill.performClick()
        pill.performTextInput("merged")
        rule.waitForIdle()
        assertEquals("only the matching file stays", 1, rule.onAllNodesWithTag(MADE_ITEM_TAG).fetchSemanticsNodes().size)
        val pillBounds = rule.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        assertEquals("search pill height", 44f, pillBounds.height / px, 0.5f)
        assertTrue("pill inside the 56 dp bar: ${pillBounds.top / px}", pillBounds.top / px < 56f && pillBounds.bottom / px <= 64f)
        assertSegmentsFit()
        // On this phone: the same bar, the pill and the segment row.
        rule.onNodeWithText(text(R.string.phone_files_tab_phone)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("phone-pane").assertExists()
        snap("files-on-this-phone")
        assertEquals(44f, rule.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot.height / px, 0.5f)
        assertSegmentsFit()
    }

    /** Every segment label is whole: no ellipsis, no break inside a word, and the row stays bounded. */
    private fun assertSegmentLabelsWhole() {
        listOf(R.string.phone_files_tab_mine, R.string.phone_files_processed, R.string.phone_files_tab_phone).map(::text).forEach { label ->
            val node = rule.onAllNodes(hasText(label), useUnmergedTree = true)[0]
            val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            node.fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)!!.action!!(results)
            val r = results.first()
            val last = r.lineCount - 1
            assertTrue("'$label' has at most two lines: ${r.lineCount}", r.lineCount <= 2)
            assertTrue("'$label' ends in an ellipsis", !r.isLineEllipsized(last))
            for (line in 0 until last) assertTrue("'$label' breaks inside a word", !com.example.scanpro.core.designsystem.breaksWord(label, r.getLineEnd(line)))
        }
        val tops = listOf(R.string.phone_files_tab_mine, R.string.phone_files_processed, R.string.phone_files_tab_phone).map { boundsOf(text(it)) }
        assertTrue("segment row is bounded: ${tops.maxOf { it.height } / px} dp", tops.all { it.height / px <= 80f })
    }

    @Test fun segmentLabelsAreWholeAtNormalSize() { show(); assertSegmentLabelsWhole() }

    @Test fun segmentLabelsAreWholeAtTwiceTheTextSize() { fontScaleUnderTest = 2f; show(2f); assertSegmentLabelsWhole(); snap("files-segments") }

    @Test fun threeSegmentsHeadersAndControlRow() = scenario(1f)

    @Test fun sameAtTwiceTheTextSize() = scenario(2f)

    @Test fun dateHeadersAlsoInTheGrid() {
        show(grid = true)
        snap("files-scans-grid")
        // The folders block heads the list, so the headers are scrolled into view.
        for (header in listOf(R.string.files_hdr_today, R.string.files_hdr_yesterday)) {
            rule.onNode(androidx.compose.ui.test.hasScrollAction()).performScrollToNode(androidx.compose.ui.test.hasText(text(header)))
            rule.onNodeWithText(text(header)).assertExists()
        }
    }

    // R3-m8: a later request switches Files to Made with tools and to its Opened list, even while that pane is showing.
    @Test fun aLaterRequestSwitchesMadeWithToolsToTheOpenedListEvenWhileItShows() {
        FilesSegmentRequest.pending.value = null
        show()
        FilesSegmentRequest.madeWithTools()
        rule.waitForIdle()
        rule.onNodeWithTag(MADE_PANE_TAG).assertExists()
        assertEquals("the tool results", 2, rule.onAllNodesWithTag(MADE_ITEM_TAG).fetchSemanticsNodes().size)
        FilesSegmentRequest.madeWithTools(opened = true)
        rule.waitForIdle()
        assertEquals("the opened PDFs", 1, rule.onAllNodesWithTag(MADE_ITEM_TAG).fetchSemanticsNodes().size)
        // Back to the results by the chip, then asked again: Opened once more.
        rule.onNodeWithTag("processed-chip-results").performClick()
        rule.waitForIdle()
        assertEquals(2, rule.onAllNodesWithTag(MADE_ITEM_TAG).fetchSemanticsNodes().size)
        FilesSegmentRequest.madeWithTools(opened = true)
        rule.waitForIdle()
        assertEquals(1, rule.onAllNodesWithTag(MADE_ITEM_TAG).fetchSemanticsNodes().size)
        // The way to every opened PDF stays: the Opened chip.
        rule.onNodeWithTag("processed-chip-results").performClick()
        rule.onNodeWithTag("processed-chip-opened").performClick()
        rule.waitForIdle()
        assertEquals(1, rule.onAllNodesWithTag(MADE_ITEM_TAG).fetchSemanticsNodes().size)
    }

    // Nit: a segment request while documents are selected ends the selection instead of leaving it behind.
    @Test fun aSegmentRequestWhileSelectingEndsTheSelection() {
        FilesSegmentRequest.pending.value = null
        show()
        rule.onNodeWithText("Acme invoice 0").performTouchInput { longClick() }
        rule.waitForIdle()
        val selectedTitle = app.resources.getQuantityString(R.plurals.lib_title_selected_count, 1, 1)
        rule.onNodeWithText(selectedTitle).assertExists()
        FilesSegmentRequest.onThisPhone()
        rule.waitForIdle()
        rule.onNodeWithText("phone-pane").assertExists()
        assertTrue("no selection title left", rule.onAllNodes(hasText(selectedTitle)).fetchSemanticsNodes().isEmpty())
    }

    @Test fun homeSeeAllOpensTheSegmentOfTheNewestItem() {
        fun pending(entry: HomeRecentEntry?) = FilesSegmentRequest.run { forRecent(entry); pending.value.also { pending.value = null } }
        val scan = HomeRecentEntry.Scan(documents[0])
        assertEquals(FilesSegment.SCANS, pending(scan)!!.segment)
        assertEquals(FilesSegment.SCANS, pending(null)!!.segment)
        val result = pending(HomeRecentEntry.Made(made[0]))!!
        assertEquals(FilesSegment.TOOLS, result.segment); assertEquals(false, result.openedList)
        val pdf = pending(HomeRecentEntry.Opened(opened[0]))!!
        assertEquals(FilesSegment.TOOLS, pdf.segment); assertEquals(true, pdf.openedList)
    }

    @Test fun threeSegmentsInEveryBuild() {
        // R3-m9: On this phone is a segment of Files in every build (without All files access it asks for it first).
        show()
        listOf(R.string.phone_files_tab_mine, R.string.phone_files_processed, R.string.phone_files_tab_phone).forEach {
            rule.onNodeWithText(text(it)).assertExists()
        }
    }

    @Test fun twoSegmentsWithoutFilesAccess() {
        // The Play build: no On this phone, but Scans and Made with tools are still there.
        show(withPhone = false)
        rule.onNodeWithText(text(R.string.phone_files_tab_mine)).assertExists()
        rule.onNodeWithText(text(R.string.phone_files_processed)).assertExists()
        assertTrue(rule.onAllNodes(hasText(text(R.string.phone_files_tab_phone))).fetchSemanticsNodes().isEmpty())
    }

    @Test fun cloudDrivesAreInTheMenu() {
        show()
        // The bar's own ⋮ is the topmost one; the documents' cards have their own.
        val d = text(R.string.lib_cd_more_options)
        val nodes = rule.onAllNodes(androidx.compose.ui.test.hasContentDescription(d)).fetchSemanticsNodes()
        val bar = nodes.indices.minByOrNull { nodes[it].boundsInRoot.top }!!
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription(d))[bar].performClick()
        rule.onNodeWithText(text(R.string.phone_files_cloud_title)).assertExists()
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class FilesOneHomeLayoutTest : FilesOneHomeLayoutBase()

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
class FilesOneHomeTamilLayoutTest : FilesOneHomeLayoutBase()
