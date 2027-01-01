package com.example.scanpro.ui

import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.data.LibrarySort
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.feature.library.FilesSegment
import com.example.scanpro.feature.library.LibraryScreen
import com.example.scanpro.feature.library.filesSegmentTag
import com.example.scanpro.feature.phonepdfs.PhoneFileFilter
import com.example.scanpro.feature.phonepdfs.PhoneFileSort
import com.example.scanpro.feature.phonepdfs.PhonePdfsViewModel
import com.example.scanpro.feature.settings.SettingsScreen
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.navigation.LocalTabTaps
import com.example.scanpro.navigation.ScanProDestinations
import com.example.scanpro.navigation.TabTaps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The tab that is open, tapped again: the real Settings and Files start over, and then have nothing left to do. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class TabTappedAgainTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val taps = TabTaps()

    private fun show(content: @Composable () -> Unit) {
        rule.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { CompositionLocalProvider(LocalTabTaps provides taps) { content() } } }
        rule.waitForIdle()
    }

    private fun tapAgain(): Boolean {
        val did = rule.runOnUiThread { taps.tappedAgain() }
        rule.waitForIdle()
        return did
    }

    @Test fun settingsGoesBackToItsMainList() {
        show {
            SettingsScreen(
                pdfQuality = PdfQuality.BALANCED, autoTitle = true, appLock = false, themeMode = ThemeMode.LIGHT, dynamicColor = false,
                documentCount = 3, trashCount = 0, storageBytes = 1L, snackbarHostState = remember { SnackbarHostState() },
                onPdfQualityChange = {}, onAutoTitleChange = {}, onAppLockChange = {}, onThemeModeChange = {}
            )
        }
        assertFalse(tapAgain())
        rule.onNode(hasSetTextAction()).performTextInput("theme")
        rule.waitForIdle()
        assertTrue(tapAgain())
        assertEquals(0, rule.onAllNodes(hasSetTextAction() and hasText("theme")).fetchSemanticsNodes().size)
        assertFalse(tapAgain())
    }

    @Test fun filesGoesBackToAllItsScans() {
        var folder by mutableStateOf("Trips")
        var favourites by mutableStateOf(true)
        show {
            LibraryScreen(
                mode = ScanProDestinations.FILES,
                overview = LibraryOverview(documentCount = 1, favoriteCount = 1, folders = emptyList(), revision = 1L),
                items = null, folder = folder, favoritesOnly = favourites, sort = LibrarySort.CREATED, onFolderChange = { folder = it },
                onFavoritesOnlyChange = { favourites = it }, trashCount = 0, query = "", busy = false, busyLabel = null,
                snackbarHostState = remember { SnackbarHostState() }, onQueryChange = {}, onOpenDocument = {}, onStartScan = {},
                onImportImages = {}, onImportPdf = {}, onTrash = {}, onSearch = {}, onBack = {}, onBulkDelete = { false },
                onShareSelected = {}, onRenameFolder = { _, _ -> }, onTab = {},
                madeWithToolsPane = { _, _ -> Text("made-pane") }
            )
        }
        rule.onNodeWithTag(filesSegmentTag(FilesSegment.TOOLS)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("made-pane").assertExists()
        assertTrue(tapAgain())
        rule.onNodeWithText("made-pane").assertDoesNotExist()
        assertEquals("", folder)
        assertFalse(favourites)
        assertFalse(tapAgain())
    }

    /** The phone files: everything but the sort, which a new visit (a new view model) finds as it was chosen. */
    @Test fun phoneFilesStartOverWithTheChosenSort() {
        val vm = PhonePdfsViewModel(context, ToolResultsStore(context))
        vm.setSort(PhoneFileSort.NAME)
        vm.setSort(PhoneFileSort.NAME)
        vm.setFilter(PhoneFileFilter.PDF)
        vm.openFolder("Download")
        assertTrue(vm.startAfresh())
        assertEquals(null, vm.state.value.folderPath)
        assertEquals(PhoneFileFilter.ALL, vm.state.value.filter)
        assertFalse(vm.startAfresh())
        val next = PhonePdfsViewModel(context, ToolResultsStore(context)).state.value
        assertEquals(PhoneFileSort.NAME to false, next.sort to next.ascending)
    }
}
