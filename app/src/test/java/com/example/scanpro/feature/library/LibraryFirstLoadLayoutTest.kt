package com.example.scanpro.feature.library

import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.data.LibrarySort
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.navigation.ScanProDestinations
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * PLAN-load-2: while Files waits for its first page it shows the page loader (after the shared 250 ms delay) at its
 * own fixed size, centred in the list's space, instead of an empty box with no feedback.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi", application = Application::class)
class LibraryFirstLoadLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    private fun advance(ms: Long) {
        var left = ms
        while (left > 0) {
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(minOf(50L, left))
            left -= 50L
        }
    }

    @Test
    fun `first load shows the outline of the list inside the list space, and not for a load under 150 ms`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                LibraryScreen(
                    mode = ScanProDestinations.FILES, overview = LibraryOverview(), items = null, folder = "", favoritesOnly = false,
                    sort = LibrarySort.UPDATED, onFolderChange = {}, onFavoritesOnlyChange = {}, trashCount = 0, query = "",
                    busy = false, busyLabel = null, snackbarHostState = remember { SnackbarHostState() }, onQueryChange = {},
                    onOpenDocument = {}, onStartScan = {}, onImportImages = {}, onImportPdf = {}, onTrash = {}, onSearch = {},
                    onBack = {}, onBulkDelete = { false }, onShareSelected = {}, onRenameFolder = { _, _ -> }, onTab = {}
                )
            }
        }
        // The first page is on its way: nothing is drawn for the first 150 ms (a fast load never flashes an outline).
        advance(100)
        compose.onNodeWithTag(LIBRARY_FIRST_LOAD_TAG).assertDoesNotExist()
        advance(300)
        // Then the outline of the rows, not a spinner: as wide as the list (16 dp margins), starting under the bar.
        val outline = compose.onNodeWithTag(LIBRARY_FIRST_LOAD_TAG).getUnclippedBoundsInRoot()
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        assertTrue("left ${outline.left}", outline.left in 15.dp..17.dp)
        assertTrue("right ${outline.right}", outline.right in (root.right - 17.dp)..(root.right - 15.dp))
        assertTrue("top ${outline.top}", outline.top > 56.dp)
        // Enough 90 dp rows to fill the list's slot, and nothing past the bottom of the screen.
        assertTrue("height ${outline.height}", outline.height > 400.dp)
        assertTrue("bottom ${outline.bottom}", outline.bottom <= root.bottom)
    }
}
