package com.example.scanpro.core.ui

import com.example.scanpro.feature.library.LIBRARY_LOADING_TAG
import androidx.compose.ui.test.onAllNodesWithTag
import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.LocalMotionEnabled
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.data.LibrarySort
import com.example.scanpro.feature.library.LibraryScreen
import com.example.scanpro.feature.library.saveRender
import com.example.scanpro.feature.phonepdfs.AccessExplainer
import com.example.scanpro.feature.phonepdfs.PHONE_FILES_ALLOW_TAG
import com.example.scanpro.feature.phonepdfs.PHONE_FILES_LOADING_TAG
import com.example.scanpro.feature.phonepdfs.PhoneFilesList
import com.example.scanpro.feature.phonepdfs.PhoneFilesState
import com.example.scanpro.feature.trash.TRASH_EMPTY_BACK_TAG
import com.example.scanpro.feature.trash.TrashScreen
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.navigation.ScanProDestinations
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The shared empty screen and loading outline on the real screens at 360 x 640 dp (100 % and 200 % text, English and
 * Tamil): the bin, an empty folder and the phone's files each show the picture and their one clear button, 48 dp or
 * more, inside the screen, doing what it says; the phone's files show an outline while they are listed.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
abstract class EmptyAndLoadingLayoutBase(private val fontScale: Float) {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val dp get() = rule.density.density
    private val taps = mutableListOf<String>()

    private fun show(content: @Composable () -> Unit) = rule.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { ScanProTheme(themeMode = ThemeMode.LIGHT, content = content) }
    }

    /** The button is a whole target on the screen, and a tap on it does [does]. */
    private fun assertButton(tag: String, does: String) {
        val button = rule.onNodeWithTag(tag)
        button.performScrollTo()
        val b = button.fetchSemanticsNode().boundsInRoot
        assertTrue("$tag is ${b.height / dp} dp tall", b.height / dp >= 48f)
        assertTrue("$tag inside the screen: $b", b.left >= 0f && b.right / dp <= 360.01f && b.top >= 0f && b.bottom / dp <= 640.01f)
        button.performClick()
        assertEquals(does, taps.last())
    }

    private fun render(name: String) = saveRender(rule, "empty-$name-${app.resources.configuration.locales[0].language}-$fontScale")

    @Test fun theEmptyBinLeadsBackToFiles() {
        show { TrashScreen(documents = emptyList(), busy = false, snackbarHostState = remember { SnackbarHostState() }, onBack = { taps += "back" }, onRestore = {}, onDeleteForever = {}, onEmptyTrash = {}) }
        rule.onNodeWithText(app.getString(R.string.trash_empty_state_title)).assertExists()
        render("bin")
        assertButton(TRASH_EMPTY_BACK_TAG, "back")
    }

    @Test fun anEmptyFolderOffersToScanIntoItAndToMoveDocumentsHere() {
        show {
            val none = PagingData.empty<DocumentSummary>(LoadStates(LoadState.NotLoading(true), LoadState.NotLoading(true), LoadState.NotLoading(true)))
            LibraryScreen(
                mode = ScanProDestinations.FILES, overview = LibraryOverview(documentCount = 5, folders = listOf("Work"), revision = 1L),
                items = remember { flowOf(none) }.collectAsLazyPagingItems(), folder = "Work", favoritesOnly = false, sort = LibrarySort.UPDATED,
                onFolderChange = {}, onFavoritesOnlyChange = {}, trashCount = 0, query = "", busy = false, busyLabel = null,
                snackbarHostState = remember { SnackbarHostState() }, onQueryChange = {}, onOpenDocument = {}, onStartScan = { taps += "scan" },
                onImportImages = {}, onImportPdf = {}, onTrash = {}, onSearch = {}, onBack = {}, onBulkDelete = { false }, onShareSelected = {},
                onRenameFolder = { _, _ -> }, onTab = {}
            )
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag(LIBRARY_LOADING_TAG).fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText(app.getString(R.string.lib_empty_folder_is_empty)).assertExists()
        render("folder")
        assertButton(EMPTY_STATE_PRIMARY_TAG, "scan")
        rule.onNodeWithText(app.getString(R.string.r4f_empty_move_here)).performScrollTo().assertExists()
    }

    @Test fun phoneFilesWithoutAccessAskForItAndCanBeLeft() {
        show { AccessExplainer(onAllow = { taps += "allow" }, onNotNow = { taps += "not now" }) }
        render("phone-access")
        assertButton(PHONE_FILES_ALLOW_TAG, "allow")
        rule.onNodeWithText(app.getString(R.string.phone_pdfs_not_now)).performScrollTo().performClick()
        assertEquals("not now", taps.last())
    }

    private fun showPhoneFiles(state: PhoneFilesState) = show {
        PhoneFilesList(
            state = state, onRefresh = { taps += "refresh" }, onQueryChange = { taps += "query:$it" }, onFilterChange = {}, onSortChange = {},
            onToggleSelection = {}, onClearSelection = {}, onOpen = {}, onFileAction = { _, _ -> }, onSelectionAction = {}
        )
    }

    @Test fun aPhoneWithNoFilesOffersToLookAgain() {
        showPhoneFiles(PhoneFilesState(hasAccess = true, all = emptyList()))
        render("phone-none")
        assertButton(EMPTY_STATE_PRIMARY_TAG, "refresh")
    }

    @Test fun phoneFilesThatDoNotMatchOfferToClearTheSearch() {
        showPhoneFiles(PhoneFilesState(hasAccess = true, all = emptyList(), query = "zebra"))
        assertButton(EMPTY_STATE_PRIMARY_TAG, "query:")
    }

    private fun advance(ms: Long) {
        var left = ms
        while (left > 0) {
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(minOf(50L, left))
            left -= 50L
        }
    }

    private fun phoneOutlineCheck(grid: Boolean) {
        rule.mainClock.autoAdvance = false
        showPhoneFiles(PhoneFilesState(hasAccess = true, loading = true, all = null, grid = grid))
        advance(100)
        rule.onNodeWithTag(PHONE_FILES_LOADING_TAG).assertDoesNotExist()
        advance(250)
        val node = rule.onNodeWithTag(PHONE_FILES_LOADING_TAG).fetchSemanticsNode()
        val b = node.boundsInRoot
        assertTrue("inside the list's slot: $b", b.left / dp >= 15f && b.right / dp <= 345.01f && b.bottom / dp <= 640.01f)
        // A screen reader hears one "Loading", not a pile of blocks.
        assertEquals(listOf(app.getString(R.string.r5_loading)), node.config[SemanticsProperties.ContentDescription])
        assertTrue("no blocks of its own for a screen reader", node.children.isEmpty())
        render(if (grid) "phone-loading-grid" else "phone-loading")
    }

    @Test fun phoneFilesShowAnOutlineWhileTheyAreListed() = phoneOutlineCheck(grid = false)
    @Test fun phoneFilesShowAnOutlineOfTheGridWhileTheyAreListed() = phoneOutlineCheck(grid = true)
}

class EmptyAndLoadingLayoutTest : EmptyAndLoadingLayoutBase(1f)

class EmptyAndLoadingLayout2xTest : EmptyAndLoadingLayoutBase(2f)

@Config(qualifiers = "ta-w360dp-h640dp-xhdpi")
class EmptyAndLoadingLayoutTamilTest : EmptyAndLoadingLayoutBase(1f)

@Config(qualifiers = "ta-w360dp-h640dp-xhdpi")
class EmptyAndLoadingLayoutTamil2xTest : EmptyAndLoadingLayoutBase(2f)

/** What the outline itself does: goes at once when the data comes, stands still with animations off, fits a thumbnail. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class LoadingOutlineTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private fun advance(ms: Long) = repeat((ms / 50).toInt()) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(50) }

    private fun centre(): Int {
        val image: Bitmap = rule.onNodeWithTag("slot").captureToImage().asAndroidBitmap()
        return image.getPixel(image.width / 2, image.height / 2)
    }

    private fun showBlock(motion: Boolean) = rule.setContent {
        CompositionLocalProvider(LocalMotionEnabled provides motion) {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                Box(Modifier.size(60.dp).testTag("slot")) { LoadingOutline(loading = true) { OutlineBlock(Modifier.size(60.dp)) } }
            }
        }
    }

    @Test fun withAnimationsOffTheBlocksStandStill() {
        rule.mainClock.autoAdvance = false
        showBlock(motion = false)
        advance(300)
        val first = centre()
        assertNotEquals("the block is drawn", 0, first)
        advance(450)
        assertEquals(first, centre())
    }

    @Test fun withAnimationsOnTheBlocksPulse() {
        rule.mainClock.autoAdvance = false
        showBlock(motion = true)
        advance(300)
        val first = centre()
        advance(450)
        assertNotEquals(first, centre())
    }

    @Test fun theOutlineGoesWhenTheDataComesAndNeverShowsForAFastLoad() {
        rule.mainClock.autoAdvance = false
        var loading by mutableStateOf(true)
        rule.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { LoadingOutline(loading, Modifier.testTag("outline")) { ListOutline(rows = 1) } } }
        advance(300)
        rule.onNodeWithTag("outline").assertExists()
        loading = false
        advance(50)
        rule.onNodeWithTag("outline").assertDoesNotExist()
        loading = true
        advance(100)
        loading = false
        repeat(6) { advance(50); rule.onNodeWithTag("outline").assertDoesNotExist() }
    }

    @Test fun aPageStillBeingDrawnShowsABlockInsideItsCell() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) { Box(Modifier.testTag("slot")) { PageThumbCell("Page 1 of 3", current = false, thumb = null, onJump = {}) } }
        }
        advance(50)
        val before = centre()
        advance(300)
        assertNotEquals("a grey block stands in for the page", before, centre())
        val b = rule.onNodeWithTag("slot").fetchSemanticsNode().boundsInRoot
        assertEquals("the cell keeps its 48 dp", 48f, b.height / rule.density.density, 0.5f)
    }
}
