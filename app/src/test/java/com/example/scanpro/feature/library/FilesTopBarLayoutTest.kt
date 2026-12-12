package com.example.scanpro.feature.library

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.data.LibrarySort
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.feature.phonepdfs.PhoneFileActions
import com.example.scanpro.feature.phonepdfs.PhoneFilesPane
import com.example.scanpro.feature.phonepdfs.PhoneFilesSearchField
import com.example.scanpro.feature.phonepdfs.PhonePdfsViewModel
import com.example.scanpro.navigation.ScanProDestinations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F294: on a phone, Files › On this phone showed the search pill as tall as the screen, the title halfway down and no
 * list. The real Files screen and search field are rendered here; the field must stay 44 dp in the 56 dp bar, also
 * when focused, and also when a parent asks it for far more height (which is how it stretched).
 * Android 10 config: there the screen's file access is an ordinary permission Robolectric can grant.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class FilesTopBarLayoutTest {
    @get:Rule val rule = createComposeRule()

    private fun viewModel(): PhonePdfsViewModel {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        shadowOf(ctx).grantPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        return PhonePdfsViewModel(ctx, ToolResultsStore(ctx)).also { it.checkAccess() }
    }

    @Test fun onThisPhoneKeepsTheSearchInsideTheTopBar() {
        val vm = viewModel()
        var fieldH = 0
        var fieldTop = 0f
        var titleBottom = 0f
        rule.setContent {
            MaterialTheme {
                LibraryScreen(
                    mode = ScanProDestinations.FILES, overview = LibraryOverview(), items = null, folder = "", favoritesOnly = false,
                    sort = LibrarySort.UPDATED, onFolderChange = {}, onFavoritesOnlyChange = {}, trashCount = 0, query = "",
                    busy = false, busyLabel = null, snackbarHostState = remember { SnackbarHostState() }, onQueryChange = {},
                    onOpenDocument = {}, onStartScan = {}, onImportImages = {}, onImportPdf = {}, onTrash = {}, onSearch = {},
                    onBack = {}, onBulkDelete = { false }, onShareSelected = {}, onRenameFolder = { _, _ -> }, onTab = {},
                    phoneFilesPane = { PhoneFilesPane(actions = PhoneFileActions(onOpenPdf = { _, _ -> }, onAddToScanPro = {}, onOpenTools = {}), onNotNow = null, showSearch = false, viewModel = vm) },
                    phoneFilesSearch = { modifier ->
                        PhoneFilesSearchField(modifier.onGloballyPositioned { fieldH = it.size.height; fieldTop = it.positionInRoot().y }, vm)
                    }
                )
            }
        }
        rule.onNodeWithText("On this phone").performClick()
        rule.onNode(hasSetTextAction()).performClick()
        rule.waitForIdle()
        val px = rule.density.density
        assertEquals("search pill height", 44f, fieldH / px, 0.5f)
        // The tabs and the list are still under the bar, so the bar did not take the screen.
        rule.onNodeWithText("My documents").assertExists()
        rule.onNodeWithText("Cloud drives and other apps").assertExists()
        assertTrue("pill below the top of the bar: $fieldTop", fieldTop / px < 56f)
    }

    @Test fun theSearchFieldStays44dpWhenAParentAsksForMore() {
        val vm = viewModel()
        var fieldH = 0
        rule.setContent {
            MaterialTheme {
                Box(Modifier.requiredHeight(800.dp)) {
                    PhoneFilesSearchField(Modifier.fillMaxWidth().fillMaxHeight().onGloballyPositioned { fieldH = it.size.height }, vm)
                }
            }
        }
        rule.waitForIdle()
        // The layout slot may be the parent's; what is drawn (the pill) must be 44 dp. Measured on the text node.
        val pill = rule.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot.height / rule.density.density
        assertEquals("pill height", 44f, pill, 0.5f)
    }
}
