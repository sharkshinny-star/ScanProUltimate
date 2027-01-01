package com.example.scanpro.feature.library

import android.app.Application
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.data.LibrarySort
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.feature.phonepdfs.PhoneFile
import com.example.scanpro.feature.phonepdfs.PhoneFiles
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.navigation.ScanProDestinations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Fixed hits and recorded actions for the Search screen tests (English and Tamil share them). */
internal class SearchHarness {
    val app: Application = ApplicationProvider.getApplicationContext()
    var typeChosen: SearchType? = null
    var dateChosen: SearchDate? = null
    var phoneSearches = 0
    var folderChosen: String? = null
    val openedDocs = mutableListOf<String>()
    val openedTools = mutableListOf<String>()
    val openedPhone = mutableListOf<String>()
    val openedAppTools = mutableListOf<String>()
    val openedSettings = mutableListOf<String>()
    /** The app's real tools and settings rows, in the language of the test's configuration. */
    val catalogue by lazy { buildSearchCatalogue(app, app.resources) }

    private val t = 1_797_000_000_000L
    val scans = (1..5).map { i ->
        DocumentSummary(
            id = "s$i", title = "Invoice scan $i", createdAt = t - i * DAY, updatedAt = t - i * DAY, pdfPath = "", pageCount = 2,
            coverPath = null, sizeBytes = 200_000L, folderName = if (i % 2 == 0) "Work" else ""
        )
    }
    val tools = (1..4).map { i -> ToolResultFile(File("/data/results/Invoice merged $i.pdf"), 300_000L, t - i * DAY) }
    val phone: List<PhoneFile> = (1..7).map { i ->
        val name = "Invoice bank statement $i.pdf"
        PhoneFile(Uri.parse("content://media/external/file/$i"), name, PhoneFiles.kindOf(null, name)!!, PhoneFiles.mimeForName(name), 90_000L, t - i * DAY, "Download")
    }

    fun full(query: String = "invoice", phoneState: PhoneSearch = PhoneSearch.DONE) = OneSearchState(
        query = query, active = true, results = OneSearchResults(scans, tools.map(::toolHit), phone.map(::phoneHit), phoneState)
    )

    private fun toolHit(f: ToolResultFile) = SearchFileHit(f.name, f.sizeBytes, f.modifiedAt, PhoneFiles.kindOf(null, f.name)!!, tool = f)
    private fun phoneHit(f: PhoneFile) = SearchFileHit(f.name, f.size, f.modified, f.kind, phone = f)

    fun ui(state: OneSearchState, type: SearchType = SearchType.ANY, date: SearchDate = SearchDate.ANY, phoneOffered: Boolean = true) = OneSearchUi(
        state = state, type = type, date = date,
        onTypeChange = { typeChosen = it }, onDateChange = { dateChosen = it },
        phoneOffered = phoneOffered, onSearchOnPhone = { phoneSearches++ },
        onOpenTool = { openedTools += it.name }, onOpenPhone = { openedPhone += it.name },
        onOpenAppTool = { openedAppTools += it.id }, onOpenSetting = { openedSettings += it.page },
        suggested = OneSearch.SUGGESTED_TOOLS.mapNotNull { id -> catalogue.tools.firstOrNull { it.id == id } }
    )

    @Composable
    fun Screen(state: OneSearchState, fontScale: Float = 1f, type: SearchType = SearchType.ANY, date: SearchDate = SearchDate.ANY,
               folder: String = "", recent: List<String> = emptyList(), phoneOffered: Boolean = true, query: String = state.query) {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                LibraryScreen(
                    mode = ScanProDestinations.SEARCH, overview = LibraryOverview(documentCount = 5, folders = listOf("Work", "Home"), revision = 1L),
                    items = null, folder = folder, favoritesOnly = false, sort = LibrarySort.UPDATED, onFolderChange = { folderChosen = it },
                    onFavoritesOnlyChange = {}, trashCount = 0, query = query, busy = false, busyLabel = null,
                    snackbarHostState = remember { SnackbarHostState() }, onQueryChange = {}, onOpenDocument = { openedDocs += it },
                    onStartScan = {}, onImportImages = {}, onImportPdf = {}, onTrash = {}, onSearch = {}, onBack = {},
                    onBulkDelete = { false }, onShareSelected = {}, onRenameFolder = { _, _ -> }, onTab = {}, recentSearches = recent,
                    oneSearch = remember(state, type, date, phoneOffered) { ui(state, type, date, phoneOffered) }
                )
            }
        }
    }

    companion object { const val DAY = 86_400_000L }
}

/**
 * One search (UX round 4, W5-A) on the real Search screen at 360 dp: the three sections with their counts, three hits each
 * then Show all, the Type, Folder and Date chips (each a 48 dp target that stays inside the screen), the way on when
 * nothing is found (search the phone, say that scans are still being read) and the filter-only browse.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class OneSearchLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()
    private val h = SearchHarness()
    private val dp get() = rule.density.density

    private fun show(content: @Composable SearchHarness.() -> Unit) {
        rule.setContent { h.content() }
        rule.waitForIdle()
    }

    private fun bounds(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    @Test
    fun hitsAreGroupedInThreeSectionsWithTheirCounts() {
        show { Screen(full()) }
        saveRender(rule, "search-sections-360")
        rule.onNodeWithTag(searchSectionTag(SearchSection.SCANS)).assertExists()
        rule.onNodeWithText("Scans (5)").assertExists()
        rule.onNodeWithText("Invoice scan 1").assertExists()
        // Three scans, then Show all: the fourth is not drawn.
        rule.onNodeWithText("Invoice scan 3").assertExists()
        rule.onNodeWithText("Invoice scan 4").assertDoesNotExist()
        rule.onNodeWithTag(searchShowAllTag(SearchSection.SCANS)).assertExists()
        rule.onNodeWithTag(SEARCH_RESULTS_TAG).performScrollToNode(hasText("Made with tools (4)"))
        rule.onNodeWithText("Made with tools (4)").assertExists()
        rule.onNodeWithTag(SEARCH_RESULTS_TAG).performScrollToNode(hasText("On this phone (7)"))
        rule.onNodeWithText("On this phone (7)").assertExists()
        saveRender(rule, "search-sections-360-scrolled")
    }

    @Test
    fun showAllOpensTheRestOfASectionAndShowFewerClosesItAgain() {
        show { Screen(full()) }
        rule.onNodeWithTag(searchShowAllTag(SearchSection.SCANS)).performClick()
        rule.onNodeWithTag(SEARCH_RESULTS_TAG).performScrollToNode(hasText("Invoice scan 5"))
        rule.onNodeWithText("Invoice scan 5").assertExists()
        rule.onNodeWithTag(SEARCH_RESULTS_TAG).performScrollToNode(hasTestTag(searchShowAllTag(SearchSection.SCANS)))
        rule.onNodeWithText("Show fewer").assertExists()
        rule.onNodeWithTag(searchShowAllTag(SearchSection.SCANS)).performClick()
        rule.onNodeWithText("Invoice scan 5").assertDoesNotExist()
    }

    @Test
    fun aSectionWithThreeHitsOrFewerHasNoShowAll() {
        val state = OneSearchState("invoice", true, OneSearchResults(scans = h.scans.take(3)))
        show { Screen(state) }
        rule.onNodeWithText("Scans (3)").assertExists()
        rule.onNodeWithTag(searchShowAllTag(SearchSection.SCANS)).assertDoesNotExist()
        rule.onNodeWithTag(searchSectionTag(SearchSection.TOOLS)).assertDoesNotExist()
        rule.onNodeWithTag(searchSectionTag(SearchSection.PHONE)).assertDoesNotExist()
    }

    @Test
    fun aTapOnEachKindOfHitOpensIt() {
        show { Screen(full()) }
        rule.onNodeWithText("Invoice scan 1").performClick()
        assertEquals(listOf("s1"), h.openedDocs)
        rule.onNodeWithTag(SEARCH_RESULTS_TAG).performScrollToNode(hasText("Invoice merged 1", substring = true))
        rule.onNodeWithText("Invoice merged 1", substring = true).performClick()
        assertEquals(listOf("Invoice merged 1.pdf"), h.openedTools)
        rule.onNodeWithTag(SEARCH_RESULTS_TAG).performScrollToNode(hasText("Invoice bank statement 1", substring = true))
        rule.onNodeWithText("Invoice bank statement 1", substring = true).performClick()
        assertEquals(listOf("Invoice bank statement 1.pdf"), h.openedPhone)
    }

    @Test
    fun aLongPressOnAScanHitSelectsItAsInFilesAndATapThenTogglesIt() {
        show { Screen(full()) }
        rule.selectViaSheet(rule.onNodeWithText("Invoice scan 2"))
        rule.waitForIdle()
        rule.onNodeWithText("1 selected").assertExists()
        rule.onNodeWithText("Invoice scan 3").performClick()
        rule.onNodeWithText("2 selected").assertExists()
        assertTrue("a tap while selecting selects, it does not open", h.openedDocs.isEmpty())
    }

    /** Select all takes the scans listed, not the two behind Show all; with the section open it takes all five. */
    @Test
    fun selectAllTakesOnlyTheScansListed() {
        show { Screen(full()) }
        rule.selectViaSheet(rule.onNodeWithText("Invoice scan 2"))
        rule.onNodeWithTag(SELECT_ALL_TAG).performClick()
        rule.onNodeWithText("3 selected").assertExists()
        rule.onNodeWithTag(searchShowAllTag(SearchSection.SCANS)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SELECT_ALL_TAG).performClick()
        rule.onNodeWithText("5 selected").assertExists()
        // Show fewer hides two of them again: they leave the selection too.
        rule.onNodeWithTag(searchShowAllTag(SearchSection.SCANS)).performClick()
        rule.onNodeWithText("3 selected").assertExists()
    }

    /** A Type or Date chip lists other scans, so the selection made before it ends, as with the folder and tag filters. */
    @Test
    fun aNewTypeOrDateEndsTheSelection() {
        var type by androidx.compose.runtime.mutableStateOf(SearchType.ANY)
        var date by androidx.compose.runtime.mutableStateOf(SearchDate.ANY)
        val state = h.full()
        show { Screen(state, type = type, date = date) }
        rule.selectViaSheet(rule.onNodeWithText("Invoice scan 2"))
        rule.onNodeWithText("1 selected").assertExists()
        rule.runOnIdle { type = SearchType.PDF }
        rule.waitForIdle()
        rule.onNodeWithText("1 selected").assertDoesNotExist()
        // Another scan: the long press left the first one's whole name on show as a tip.
        rule.selectViaSheet(rule.onNodeWithText("Invoice scan 3"))
        rule.onNodeWithText("1 selected").assertExists()
        rule.runOnIdle { date = SearchDate.entries.last() }
        rule.waitForIdle()
        rule.onNodeWithText("1 selected").assertDoesNotExist()
    }

    @Test
    fun theFilterChipsAre48dpTargetsInsideTheScreenAndOpenTheirChoices() {
        show { Screen(full()) }
        listOf(SEARCH_TYPE_CHIP_TAG, SEARCH_FOLDER_CHIP_TAG, SEARCH_DATE_CHIP_TAG).forEach { tag ->
            val b = bounds(tag)
            // The chip is drawn 32 dp tall; its touch area is stretched to 48 dp.
            val touch = rule.onNodeWithTag(tag).fetchSemanticsNode().touchBoundsInRoot
            assertTrue("$tag touch area is ${touch.height / dp} dp tall", touch.height / dp >= 47.5f)
            assertTrue("$tag stays on the screen: ${b.left / dp}..${b.right / dp}", b.left >= 0f && b.right / dp <= 360.01f)
        }
        rule.onNodeWithTag(SEARCH_TYPE_CHIP_TAG).performClick()
        rule.onNodeWithText("Images").performClick()
        assertEquals(SearchType.IMAGES, h.typeChosen)
        rule.onNodeWithTag(SEARCH_DATE_CHIP_TAG).performClick()
        rule.onNodeWithText("This week").performClick()
        assertEquals(SearchDate.WEEK, h.dateChosen)
        rule.onNodeWithTag(SEARCH_FOLDER_CHIP_TAG).performClick()
        rule.onNode(hasText("Work") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isPopup())).performClick()
        assertEquals("Work", h.folderChosen)
    }

    @Test
    fun aChosenFilterShowsItsValueOnTheChip() {
        show { Screen(full(), type = SearchType.PDF, date = SearchDate.TODAY, folder = "Work") }
        rule.onNodeWithTag(SEARCH_TYPE_CHIP_TAG).assertExists()
        rule.onNode(hasText("PDF") and hasTestTag(SEARCH_TYPE_CHIP_TAG)).assertExists()
        rule.onNode(hasText("Today") and hasTestTag(SEARCH_DATE_CHIP_TAG)).assertExists()
        rule.onNode(hasText("Work") and hasTestTag(SEARCH_FOLDER_CHIP_TAG)).assertExists()
        // Files have no folder: the screen says why only scans are shown.
        rule.onNodeWithText("Folders hold scans only, so only scans are shown.").assertExists()
    }

    @Test
    fun noResultsOffersSearchingOnThisPhoneAndSaysScansAreStillBeingRead() {
        val none = OneSearchState("zebra", true, OneSearchResults(phoneSearch = PhoneSearch.NOT_SEARCHED), scansStillReading = 2)
        show { Screen(none) }
        // The empty state names the search (UX audit 2026-12-19, item 16).
        rule.onNodeWithText("No results for “zebra”").assertExists()
        rule.onNodeWithTag(SEARCH_STILL_READING_TAG).assertExists()
        rule.onNodeWithText("2 scans are still being read. They may match in a moment.").assertExists()
        rule.onNodeWithTag(SEARCH_ON_PHONE_TAG).assertExists()
        assertTrue("target ${rule.onNodeWithTag(SEARCH_ON_PHONE_TAG).fetchSemanticsNode().touchBoundsInRoot.height / dp} dp", rule.onNodeWithTag(SEARCH_ON_PHONE_TAG).fetchSemanticsNode().touchBoundsInRoot.height / dp >= 47.5f)
        saveRender(rule, "search-no-results-360")
        rule.onNodeWithTag(SEARCH_ON_PHONE_TAG).performClick()
        assertEquals(1, h.phoneSearches)
        rule.onNodeWithText("Clear search").assertExists()
    }

    @Test
    fun noResultsWithNothingStillBeingReadAndThePhoneAlreadySearchedOffersNothingExtra() {
        val none = OneSearchState("zebra", true, OneSearchResults(phoneSearch = PhoneSearch.DONE), scansStillReading = 0)
        show { Screen(none) }
        // The empty state names the search (UX audit 2026-12-19, item 16).
        rule.onNodeWithText("No results for “zebra”").assertExists()
        rule.onNodeWithTag(SEARCH_STILL_READING_TAG).assertDoesNotExist()
        rule.onNodeWithTag(SEARCH_ON_PHONE_TAG).assertDoesNotExist()
    }

    @Test
    fun theSearchOnThisPhoneButtonIsLeftOutWhereThePhoneCannotListFiles() {
        val none = OneSearchState("zebra", true, OneSearchResults(phoneSearch = PhoneSearch.NOT_SEARCHED))
        show { Screen(none, phoneOffered = false) }
        rule.onNodeWithTag(SEARCH_ON_PHONE_TAG).assertDoesNotExist()
    }

    @Test
    fun aFilterThatMatchesNothingOffersClearFilters() {
        val none = OneSearchState("", true, OneSearchResults(phoneSearch = PhoneSearch.DONE))
        show { Screen(none, type = SearchType.IMAGES) }
        rule.onNodeWithText("No matching documents").assertExists()
        rule.onNodeWithText("Clear filters").assertExists()
    }

    @Test
    fun whileThePhoneFilesAreStillBeingListedTheHitsShowAndASpinnerLineSaysSo() {
        val state = OneSearchState("invoice", true, OneSearchResults(scans = h.scans.take(2), phoneSearch = PhoneSearch.LOOKING))
        show { Screen(state) }
        rule.onNodeWithText("Invoice scan 1").assertExists()
        rule.onNodeWithTag(SEARCH_RESULTS_TAG).performScrollToNode(hasTestTag(SEARCH_PHONE_LOOKING_TAG))
        rule.onNodeWithTag(SEARCH_PHONE_LOOKING_TAG).assertExists()
    }

    @Test
    fun nothingTypedShowsTheRecentSearchesAndNoResults() {
        show { Screen(OneSearchState(), recent = listOf("invoice", "passport")) }
        rule.onNodeWithText("passport").assertExists()
        rule.onAllNodesWithTag(SEARCH_RESULTS_TAG).fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        // The chips are there to browse by.
        rule.onNodeWithTag(SEARCH_TYPE_CHIP_TAG).assertExists()
    }

    @Test
    fun theSectionsStayInsideTheScreenAtTwiceTheTextSize() {
        show { Screen(full(), fontScale = 2f) }
        listOf(SEARCH_TYPE_CHIP_TAG, searchSectionTag(SearchSection.SCANS), searchShowAllTag(SearchSection.SCANS)).forEach { tag ->
            val b = bounds(tag)
            assertTrue("$tag ${b.left / dp}..${b.right / dp}", b.left >= 0f && b.right / dp <= 360.01f)
        }
        // The chip row is one bounded strip, not the height of the screen.
        assertTrue("chips ${bounds(SEARCH_FILTERS_TAG).height / dp} dp", bounds(SEARCH_FILTERS_TAG).height / dp < 120f)
        saveRender(rule, "search-sections-200pc")
    }

    /** A scan pushed behind Show all by a new hit above it is not listed any more, so Share and Delete must not reach it. */
    @Test
    fun aSelectedScanThatANewHitHidesLeavesTheSelection() {
        var state by androidx.compose.runtime.mutableStateOf(h.full())
        show { Screen(state) }
        rule.selectViaSheet(rule.onNodeWithText("Invoice scan 3"))
        rule.onNodeWithText("Invoice scan 1").performClick()
        rule.onNodeWithText("2 selected").assertExists()
        // The same query, with a scan just read sorted first: scan 3 is now the fourth.
        val fresh = h.scans.first().copy(id = "new", title = "Invoice just read")
        rule.runOnIdle { state = state.copy(results = state.results.copy(scans = listOf(fresh) + h.scans)) }
        rule.waitForIdle()
        rule.onNodeWithText("1 selected").assertExists()
        // No results yet (the search starts again when the app comes back) is not "nothing listed".
        rule.runOnIdle { state = OneSearchState(query = "invoice") }
        rule.waitForIdle()
        rule.onNodeWithText("1 selected").assertExists()
    }
}

/** The Search screen in Tamil: the section titles, chips and the no-results note keep inside the screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h800dp-xxhdpi")
class OneSearchTamilLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()
    private val h = SearchHarness()

    @Test
    fun sectionsAndChipsFitInTamil() {
        rule.setContent { h.Screen(h.full(), fontScale = 1.3f) }
        rule.waitForIdle()
        saveRender(rule, "search-sections-tamil")
        val dp = rule.density.density
        val title = h.app.getString(R.string.r4s_section_scans, 5)
        assertTrue("translated: $title", !title.startsWith("Scans"))
        listOf(SEARCH_TYPE_CHIP_TAG, SEARCH_FOLDER_CHIP_TAG, searchSectionTag(SearchSection.SCANS), searchShowAllTag(SearchSection.SCANS)).forEach { tag ->
            val b = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertTrue("$tag ${b.left / dp}..${b.right / dp}", b.left >= 0f && b.right / dp <= 360.01f)
        }
        rule.onNodeWithText(title).assertExists()
        // The section title is on one line, whole: the Show all button wraps under it rather than squeezing it.
        val node = rule.onNode(hasText(title), useUnmergedTree = true).fetchSemanticsNode()
        val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        assertEquals("title lines", 1, out.first().lineCount)
    }

    @Test
    fun theNoResultsStateInTamilShowsTheNotesAndTheButton() {
        val none = OneSearchState("zebra", true, OneSearchResults(phoneSearch = PhoneSearch.NOT_SEARCHED), scansStillReading = 2)
        rule.setContent { h.Screen(none) }
        rule.waitForIdle()
        saveRender(rule, "search-no-results-tamil")
        val dp = rule.density.density
        listOf(SEARCH_STILL_READING_TAG, SEARCH_ON_PHONE_TAG).forEach { tag ->
            val b = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertTrue("$tag ${b.left / dp}..${b.right / dp}", b.left >= 0f && b.right / dp <= 360.01f)
        }
    }
}
