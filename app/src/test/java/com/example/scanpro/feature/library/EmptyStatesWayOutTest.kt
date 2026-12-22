package com.example.scanpro.feature.library

import androidx.compose.ui.test.onAllNodesWithTag
import android.app.Application
import android.graphics.Bitmap
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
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
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.feature.tools.PdfToolsScreen
import com.example.scanpro.navigation.ScanProDestinations
import java.io.File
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
 * U8 (F393): an empty result has a way out. Files with a search, Favourites or a tag that matches nothing offers
 * "Clear filters"; a Tools search with no hits offers "Show all tools". Each button clears the state.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class EmptyStatesWayOutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun text(id: Int) = app.getString(id)

    private fun capture(name: String) {
        rule.waitForIdle()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun files(dark: Boolean) {
        var query by mutableStateOf("zzz no such file")
        var favourites by mutableStateOf(true)
        var tag by mutableStateOf("Bills")
        rule.setContent {
            val empty = PagingData.empty<DocumentSummary>(LoadStates(LoadState.NotLoading(true), LoadState.NotLoading(true), LoadState.NotLoading(true)))
            val items = remember { flowOf(empty) }.collectAsLazyPagingItems()
            ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                LibraryScreen(
                    mode = ScanProDestinations.FILES, overview = LibraryOverview(), items = items, folder = "", favoritesOnly = favourites,
                    sort = LibrarySort.UPDATED, onFolderChange = {}, onFavoritesOnlyChange = { favourites = it }, trashCount = 0, query = query,
                    busy = false, busyLabel = null, snackbarHostState = remember { SnackbarHostState() }, onQueryChange = { query = it },
                    onOpenDocument = {}, onStartScan = {}, onImportImages = {}, onImportPdf = {}, onTrash = {}, onSearch = {},
                    onBack = {}, onBulkDelete = { false }, onShareSelected = {}, onRenameFolder = { _, _ -> }, onTab = {},
                    tag = tag, onTagChange = { tag = it }
                )
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag(LIBRARY_LOADING_TAG).fetchSemanticsNodes().isEmpty() }
        val button = rule.onNodeWithText(text(R.string.lib_empty_clear_filters))
        val b = button.getBoundsInRoot()
        assertTrue("Clear filters is a full-size target inside the screen: $b", b.bottom - b.top >= 47.5.dp && b.right <= 360.dp)
        capture("u8_files_clear_filters_" + if (dark) "dark" else "light")
        button.performClick()
        rule.waitForIdle()
        assertEquals("", query)
        assertFalse(favourites)
        assertEquals("", tag)
        rule.onNodeWithText(text(R.string.lib_empty_clear_filters)).assertDoesNotExist()
    }

    @Test fun filesClearFiltersClearsSearchFavouritesAndTag() = files(dark = false)

    @Test fun filesClearFiltersInDark() = files(dark = true)

    @Test
    @Config(fontScale = 2.0f)
    fun toolsShowAllToolsEmptiesTheSearch() {
        rule.setContent { ScanProTheme(themeMode = ThemeMode.DARK) { PdfToolsScreen() } }
        rule.onNode(hasSetTextAction()).performTextInput("qqqxyz")
        rule.waitForIdle()
        val button = rule.onNodeWithText(text(R.string.tools_no_match_show_all))
        val b = button.getBoundsInRoot()
        assertTrue("Show all tools inside the screen at 2× text: $b", b.left >= 0.dp && b.right <= 360.dp && b.bottom - b.top >= 47.5.dp)
        capture("u8_tools_show_all_dark_2x")
        button.performClick()
        rule.waitForIdle()
        // The search is empty again: no "nothing matches" message.
        rule.onNodeWithText(text(R.string.tools_no_match_show_all)).assertDoesNotExist()
        rule.onNodeWithText(app.getString(R.string.tools_no_match, "qqqxyz")).assertDoesNotExist()
    }
}
