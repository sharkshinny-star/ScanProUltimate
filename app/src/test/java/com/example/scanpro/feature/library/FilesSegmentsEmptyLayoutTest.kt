package com.example.scanpro.feature.library

import androidx.compose.ui.test.onAllNodesWithTag
import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.data.LibrarySort
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.feature.phonepdfs.MadeWithToolsPane
import com.example.scanpro.feature.phonepdfs.PhoneFileActions
import com.example.scanpro.feature.phonepdfs.PhoneFilesPane
import com.example.scanpro.feature.phonepdfs.PhonePdfsViewModel
import com.example.scanpro.feature.tools.ToolResultActions
import com.example.scanpro.navigation.ScanProDestinations
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Files redesign on a 360 dp phone: the three segments sit on one line, never clipped and at most 56 dp tall, at 1x and
 * 2x font and in Tamil (the longest labels); each empty state shows its title and its button inside the screen, clear of
 * the bottom bar. The real Files screen is rendered, as in [FilesTopBarLayoutTest].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
abstract class FilesSegmentsEmptyLayoutBase(private val fontScale: Float) {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun text(id: Int) = app.getString(id)
    private val noActions = ToolResultActions(open = {}, share = {}, save = {}, useWithTool = { _, _ -> }, delete = {})

    private fun show() {
        val vm = PhonePdfsViewModel(app.also { shadowOf(it).grantPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE) }, ToolResultsStore(app)).also { it.checkAccess() }
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                val empty = PagingData.empty<DocumentSummary>(LoadStates(LoadState.NotLoading(true), LoadState.NotLoading(true), LoadState.NotLoading(true)))
                val items = remember { flowOf(empty) }.collectAsLazyPagingItems()
                MaterialTheme {
                    LibraryScreen(
                        mode = ScanProDestinations.FILES, overview = LibraryOverview(), items = items, folder = "", favoritesOnly = false,
                        sort = LibrarySort.UPDATED, onFolderChange = {}, onFavoritesOnlyChange = {}, trashCount = 0, query = "",
                        busy = false, busyLabel = null, snackbarHostState = remember { SnackbarHostState() }, onQueryChange = {},
                        onOpenDocument = {}, onStartScan = {}, onImportImages = {}, onImportPdf = {}, onTrash = {}, onSearch = {},
                        onBack = {}, onBulkDelete = { false }, onShareSelected = {}, onRenameFolder = { _, _ -> }, onTab = {},
                        phoneFilesPane = { PhoneFilesPane(actions = PhoneFileActions(onOpenPdf = { _, _ -> }, onAddToScanPro = {}, onOpenTools = {}), onNotNow = null, inFiles = true, viewModel = vm) },
                        madeWithToolsPane = { q, r ->
                            MadeWithToolsPane(results = emptyList(), opened = emptyList(), actions = noActions, onOpenRecent = {}, onUseRecentWithTool = { _, _ -> },
                                onForgetRecent = {}, onClearRecent = {}, query = q, onOpenTools = {}, openedRequest = r)
                        }
                    )
                }
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag(LIBRARY_LOADING_TAG).fetchSemanticsNodes().isEmpty() }
        rule.waitForIdle()
    }

    private fun px() = rule.density.density

    @Test fun segmentsAreOneLineEachAndNotClipped() {
        show()
        val row = rule.onNodeWithTag(FILES_SEGMENT_ROW_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("segment row at most 56 dp tall: ${row.height / px()}", row.height / px() <= 56.01f)
        FilesSegment.entries.forEach { segment ->
            val tag = filesSegmentTag(segment)
            val chip = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertEquals("$tag is one 44 dp line", 44f, chip.height / px(), 0.6f)
            val label = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)
            val node = label.fetchSemanticsNode()
            val results = ArrayList<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.single()
            assertEquals("$tag label is on one line", 1, layout.lineCount)
            assertFalse("$tag label is not ellipsised", layout.isLineEllipsized(0))
            assertTrue("$tag label is drawn whole: ${node.size.width} of ${layout.getLineRight(0) - layout.getLineLeft(0)}", node.size.width + 1f >= layout.getLineRight(0) - layout.getLineLeft(0))
            assertTrue("$tag label sits inside its chip", node.size.width <= rule.onNodeWithTag(tag).fetchSemanticsNode().size.width)
        }
    }

    @Test fun scansEmptyStateShowsTitleAndScanButtonClearOfTheBottomBar() {
        show()
        rule.onNodeWithText(text(R.string.lib_empty_library_is_empty)).assertExists()
        val button = rule.onNodeWithText(text(R.string.files_empty_scan_cta))
        button.performScrollTo()
        assertInsideAboveBar(button.fetchSemanticsNode().boundsInRoot)
    }

    @Test fun madeWithToolsEmptyStateShowsTitleAndOpenToolsButton() {
        show()
        rule.onNodeWithTag(filesSegmentTag(FilesSegment.TOOLS)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.files_empty_tools_title)).assertExists()
        val button = rule.onNodeWithText(text(R.string.files_empty_open_tools))
        button.performScrollTo()
        assertInsideAboveBar(button.fetchSemanticsNode().boundsInRoot)
    }

    @Test fun onThisPhoneEmptyStateShowsTitleAndRefreshButton() {
        show()
        rule.onNodeWithTag(filesSegmentTag(FilesSegment.PHONE)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.files_empty_phone_title)).assertExists()
        val button = rule.onNodeWithText(text(R.string.phone_pdfs_refresh))
        button.performScrollTo()
        assertInsideAboveBar(button.fetchSemanticsNode().boundsInRoot)
    }

    private fun assertInsideAboveBar(b: androidx.compose.ui.geometry.Rect) {
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue("button inside the screen width: $b", b.left >= 0f && b.right <= root.right + 0.5f)
        // The bottom bar is at least 56 dp tall: nothing of the button may reach into it.
        assertTrue("button above the bottom bar: ${b.bottom / px()} of ${root.bottom / px()}", b.bottom <= root.bottom - 56f * px())
    }
}

class FilesSegmentsEmptyLayoutTest : FilesSegmentsEmptyLayoutBase(1f)

// The same on a shorter, 360 x 640 dp phone.
@Config(qualifiers = "w360dp-h640dp-xxhdpi")
class FilesSegmentsEmptyShortPhoneLayoutTest : FilesSegmentsEmptyLayoutBase(1f)

@Config(qualifiers = "w360dp-h640dp-xxhdpi")
class FilesSegmentsEmptyShortPhoneLayout2xTest : FilesSegmentsEmptyLayoutBase(2f)

@Config(qualifiers = "ta-w360dp-h640dp-xxhdpi")
class FilesSegmentsEmptyShortPhoneLayoutTamilTest : FilesSegmentsEmptyLayoutBase(1f)

@Config(qualifiers = "ta-w360dp-h640dp-xxhdpi")
class FilesSegmentsEmptyShortPhoneLayoutTamil2xTest : FilesSegmentsEmptyLayoutBase(2f)

@Config(qualifiers = "w360dp-h740dp-xxhdpi")
class FilesSegmentsEmptyLayout2xTest : FilesSegmentsEmptyLayoutBase(2f)

@Config(qualifiers = "ta-w360dp-h740dp-xxhdpi")
class FilesSegmentsEmptyLayoutTamilTest : FilesSegmentsEmptyLayoutBase(1f)

@Config(qualifiers = "ta-w360dp-h740dp-xxhdpi")
class FilesSegmentsEmptyLayoutTamil2xTest : FilesSegmentsEmptyLayoutBase(2f)
