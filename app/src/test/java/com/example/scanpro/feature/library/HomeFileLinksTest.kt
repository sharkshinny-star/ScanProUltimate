package com.example.scanpro.feature.library

import android.app.Application
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.data.LibrarySort
import com.example.scanpro.data.RecentPdf
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.feature.tools.HomeFileActions
import com.example.scanpro.feature.tools.ToolResultActions
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.navigation.ScanProDestinations
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Home's Recent list (U28): scans, what the tools made and PDFs opened in one list in time order, with no chips; "See all"
 * opens Files, and a long-press on a file's row opens the file's actions (the Tools rows' menu).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class HomeFileLinksTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val log = mutableListOf<String>()

    private val overview = LibraryOverview(
        recent = emptyList(), documentCount = 0, favoriteCount = 0, folders = emptyList(), revision = 1L
    )

    private fun show() {
        val results = listOf(ToolResultFile(File(context.cacheDir, "Merged one.pdf"), 2048, 2_000))
        val opened = listOf(RecentPdf(Uri.parse("content://docs/1"), "Invoice.pdf", 5_000))
        val results0 = ToolResultActions(
            open = { log += "open:${it.name}" }, share = { log += "share:${it.name}" }, save = {}, useWithTool = { _, _ -> }, delete = {}
        )
        val fileActions = HomeFileActions(
            results = results0,
            onUseRecentWithTool = { _, _ -> },
            onForgetRecent = { log += "forget:${it.name}" },
            onClearRecent = {},
            onSeeAllResults = { log += "see-all-results" }
        )
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                LibraryScreen(
                    mode = ScanProDestinations.HOME, overview = overview, items = null, folder = "", favoritesOnly = false,
                    sort = LibrarySort.UPDATED, onFolderChange = {}, onFavoritesOnlyChange = {}, trashCount = 0, query = "",
                    busy = false, busyLabel = null, snackbarHostState = remember { SnackbarHostState() }, onQueryChange = {},
                    onOpenDocument = {}, onStartScan = {}, onImportImages = {}, onImportPdf = {}, onTrash = {}, onSearch = {},
                    onBack = {}, onBulkDelete = { false }, onShareSelected = {}, onRenameFolder = { _, _ -> },
                    onTab = { log += "tab:$it" },
                    recentPdfs = opened, toolResults = results, homeFileActions = fileActions,
                    onOpenPdfViewer = { _, name -> log += "viewer:$name" }
                )
            }
        }
        compose.waitForIdle()
    }

    private fun text(id: Int) = context.getString(id)

    @Test
    fun oneListShowsBothKindsNewestFirstWithNoChips() {
        show()
        // Opened (5 s) is newer than the tool result (2 s): both are in the one list, and there are no kind chips.
        compose.onNodeWithText("Invoice").assertIsDisplayed()
        compose.onNodeWithText("Merged one").assertIsDisplayed()
        // No chip says "Made with tools" or "Opened" on its own any more (a row's meta line says it, with the size and time).
        assertEquals(0, compose.onAllNodesWithText(text(R.string.tools_results_title)).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText(text(R.string.home_recent_opened)).fetchSemanticsNodes().size)
        val tops = listOf("Invoice", "Merged one").map { compose.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.top }
        assertTrue("newest first: $tops", tops[0] < tops[1])
    }

    @Test
    fun seeAllOpensFilesAndATapOpensTheFile() {
        show()
        compose.onNodeWithText(text(R.string.lib_see_all)).performClick()
        compose.onNodeWithText("Invoice").performClick()
        assertEquals(listOf("tab:${ScanProDestinations.FILES}", "viewer:Invoice.pdf"), log)
    }

    @Test
    fun longPressOnARowOpensItsActions() {
        show()
        compose.onNodeWithText("Merged one").performTouchInput { longClick() }
        compose.onNodeWithText(text(R.string.common_share)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.tools_results_save)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.tools_recent_use_with_tool)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.tools_results_delete)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.common_share)).performClick()
        assertEquals(listOf("share:Merged one.pdf"), log)
        // The opened PDF's row offers Remove from recent and Clear.
        compose.onNodeWithText("Invoice").performTouchInput { longClick() }
        compose.onNodeWithText(text(R.string.tools_recent_remove_from_recent)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.tools_pick_clear_recent)).assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText(text(R.string.tools_results_delete)).fetchSemanticsNodes().size)
    }
}
