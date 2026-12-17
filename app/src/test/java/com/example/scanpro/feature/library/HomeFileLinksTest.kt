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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Home's Recent row with the Opened and Results chips: "See all" for each goes to its full list in Files > Processed (it
 * used to scroll the Tools tab), and a long-press on a card opens the file's actions (the Tools rows' menu).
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
                    onBack = {}, onBulkDelete = { false }, onShareSelected = {}, onRenameFolder = { _, _ -> }, onTab = {},
                    recentPdfs = opened, toolResults = results, homeFileActions = fileActions,
                    onSeeAllOpened = { log += "see-all-opened" }
                )
            }
        }
        compose.waitForIdle()
    }

    private fun text(id: Int) = context.getString(id)

    @Test
    fun seeAllForOpenedAndForResultsGoToTheirFullLists() {
        show()
        // Opened is the first chip with something in it.
        compose.onNodeWithText(text(R.string.lib_see_all)).performClick()
        compose.onNodeWithText(text(R.string.tools_results_title)).performClick()
        compose.onNodeWithText(text(R.string.lib_see_all)).performClick()
        assertEquals(listOf("see-all-opened", "see-all-results"), log)
    }

    @Test
    fun longPressOnACardOpensItsActions() {
        show()
        compose.onNodeWithText(text(R.string.tools_results_title)).performClick()
        compose.onNodeWithText("Merged one").performTouchInput { longClick() }
        compose.onNodeWithText(text(R.string.common_share)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.tools_results_save)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.tools_recent_use_with_tool)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.tools_results_delete)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.common_share)).performClick()
        assertEquals(listOf("share:Merged one.pdf"), log)
        // The opened PDFs' card offers Remove from recent and Clear.
        compose.onNodeWithText(text(R.string.home_recent_opened)).performClick()
        compose.onNodeWithText("Invoice").performTouchInput { longClick() }
        compose.onNodeWithText(text(R.string.tools_recent_remove_from_recent)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.tools_pick_clear_recent)).assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText(text(R.string.tools_results_delete)).fetchSemanticsNodes().size)
    }
}
