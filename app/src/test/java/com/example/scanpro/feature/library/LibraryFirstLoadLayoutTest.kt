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
import androidx.compose.ui.unit.width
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
    fun `first load shows the page loader at a bounded size in the middle of the list space`() {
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
        advance(150)
        compose.onNodeWithTag(LIBRARY_FIRST_LOAD_TAG).assertDoesNotExist()
        advance(450)
        val loader = compose.onNodeWithTag(LIBRARY_FIRST_LOAD_TAG).getUnclippedBoundsInRoot()
        assertTrue("width ${loader.width}", loader.width in 48.dp..120.dp)
        assertTrue("height ${loader.height}", loader.height in 48.dp..120.dp)
        // Centred across the screen, not pinned to a corner.
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val centreOffset = (loader.left + loader.right) / 2 - (root.left + root.right) / 2
        assertTrue("horizontal centre off by $centreOffset", centreOffset in (-8).dp..8.dp)
    }
}
