package com.example.scanpro.navigation

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.tools.PdfToolsScreen
import com.example.scanpro.feature.tools.ToolsMemory
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The owner's report: Tools > Images, Home, Tools again still showed Images. A bottom tab tapped from another tab opens
 * fresh; closing a tool or a document, a turn of the screen and the system ending the app keep the place; an open tool
 * (its view model and saved state) is never thrown away by the tabs. The Tools list is the real one.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class TabVisitsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var nav: NavHostController
    private var toolsWork: Work? = null
    private var filesWork: Work? = null

    /** Stands for a tab's own view model: the open tool of Tools, the folder and filters of Files. */
    class Work : ViewModel() { var folder by mutableStateOf("") }

    @Before fun setUp() = ToolsMemory.forgetForTests()

    /** A tab with a saved word and a long list, as Home and Files have. */
    @Composable
    private fun Tab(name: String) {
        var word by rememberSaveable { mutableStateOf("new") }
        val list = rememberLazyListState()
        OnTabTappedAgain { (word != "new").also { word = "new" } }
        TopOnTabTap(list)
        Column {
            Text("$name $word", Modifier.testTag("word-$name"))
            LazyColumn(Modifier.height(300.dp).testTag("list-$name"), list) { items(60) { Text("$name row $it", Modifier.height(48.dp)) } }
        }
        words[name] = { word = it }
    }
    private val words = HashMap<String, (String) -> Unit>()

    @Composable
    private fun App() = ScanProTheme(themeMode = ThemeMode.LIGHT) {
        nav = rememberNavController()
        NavHost(nav, startDestination = ScanProDestinations.HOME) {
            composable(ScanProDestinations.HOME) { entry ->
                val visit by entry.savedStateHandle.getStateFlow(TAB_VISIT_KEY, 0).collectAsStateWithLifecycle()
                FreshEachVisit(visit) { Tab("home") }
            }
            composable(ScanProDestinations.FILES) { entry ->
                val visit by entry.savedStateHandle.getStateFlow(TAB_VISIT_KEY, 0).collectAsStateWithLifecycle()
                FreshEachVisit(visit) { filesWork = viewModel<Work>(); Tab("files") }
            }
            composable(ScanProDestinations.TOOLS) { entry ->
                val visit by entry.savedStateHandle.getStateFlow(TAB_VISIT_KEY, 0).collectAsStateWithLifecycle()
                toolsWork = viewModel<Work>()
                PdfToolsScreen(visit = visit)
            }
            composable(ScanProDestinations.SETTINGS) { Tab("settings") }
            composable(ScanProDestinations.SEARCH) { Text("search") }
            composable(ScanProDestinations.PDF_VIEWER) { Text("viewer") }
        }
    }

    private fun show() { rule.setContent { App() }; rule.waitForIdle() }
    private fun onUi(block: () -> Unit) { rule.runOnUiThread(block); rule.waitForIdle() }
    private fun tap(route: String) = onUi { nav.openTab(route, tapsOnShow) }
    private val tapsOnShow get() = taps
    private var taps = TabTaps()
    private fun route() = nav.currentBackStackEntry?.destination?.route

    /** Tools as the user left it: the Images tab, or a typed search, scrolled. */
    private fun leaveToolsOnImages() {
        tap(ScanProDestinations.TOOLS)
        rule.onNodeWithTag("tools-tab-images").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("tools-tab-images").assertIsSelected()
    }

    @Test fun toolsOpensOnPdfWithAnEmptySearchAfterAnotherTab() {
        show()
        leaveToolsOnImages()
        val work = toolsWork
        tap(ScanProDestinations.HOME)
        tap(ScanProDestinations.TOOLS)
        rule.onNodeWithTag("tools-tab-pdf").assertIsSelected()
        assertSame("a tool that is open, or a running job, is still there", work, toolsWork)
        rule.onNode(hasSetTextAction()).performTextInput("merge")
        rule.waitForIdle()
        tap(ScanProDestinations.FILES)
        tap(ScanProDestinations.TOOLS)
        assertEquals("the search is empty", 0, rule.onAllNodes(hasSetTextAction() and hasText("merge")).fetchSemanticsNodes().size)
        rule.onNodeWithTag("tools-list").performScrollToNode(hasTestTag("tools-advanced-toggle"))
        rule.waitForIdle()
        tap(ScanProDestinations.HOME)
        tap(ScanProDestinations.TOOLS)
        rule.onNodeWithTag("tools-tab-pdf").assertIsDisplayed()
    }

    /** No frame of the old tab before the fresh one, with the clock stopped. */
    @Test fun theOldListIsNeverShownFirst() {
        show()
        leaveToolsOnImages()
        tap(ScanProDestinations.HOME)
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { nav.openTab(ScanProDestinations.TOOLS, taps) }
        repeat(30) { frame ->
            rule.mainClock.advanceTimeByFrame()
            if (rule.onAllNodesWithTag("tools-tab-images").fetchSemanticsNodes().isNotEmpty()) {
                val selected = rule.onNodeWithTag("tools-tab-images").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Selected]
                assertEquals("frame $frame", false, selected)
            }
        }
        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag("tools-tab-pdf").assertIsSelected()
    }

    @Test fun closingAScreenOpenedFromToolsKeepsThePlace() {
        show()
        leaveToolsOnImages()
        onUi { nav.navigate(ScanProDestinations.pdfViewer(Uri.parse("file:///a.pdf"), "a")) }
        onUi { nav.popBackStack() }
        rule.onNodeWithTag("tools-tab-images").assertIsSelected()
    }

    /** What a rotation, the background and the system ending the app do: saved, thrown away, restored. */
    @Test fun aRestoredScreenKeepsThePlace() {
        val tester = StateRestorationTester(rule)
        tester.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { PdfToolsScreen(visit = 3) } }
        rule.waitForIdle()
        rule.onNodeWithTag("tools-tab-images").performClick()
        rule.waitForIdle()
        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        rule.onNodeWithTag("tools-tab-images").assertIsSelected()
    }

    @Test fun homeOpensAtItsTopAndBackKeepsItsPlace() {
        show()
        onUi { words["home"]!!("typed") }
        rule.onNodeWithTag("list-home").performScrollToIndex(40)
        onUi { nav.navigate(ScanProDestinations.SEARCH) }
        onUi { nav.popBackStack() }
        rule.onNodeWithText("home typed").assertExists()
        rule.onNodeWithText("home row 40").assertIsDisplayed()
        tap(ScanProDestinations.FILES)
        tap(ScanProDestinations.HOME)
        rule.onNodeWithText("home new").assertExists()
        rule.onNodeWithText("home row 0").assertIsDisplayed()
    }

    @Test fun filesOpensOnItsFirstLevelButComingBackFromAToolKeepsThePlace() {
        show()
        tap(ScanProDestinations.FILES)
        onUi { words["files"]!!("typed"); filesWork!!.folder = "Trips" }
        val before = filesWork
        // "Use with a tool" and back: the same folder.
        onUi { nav.showToolsKeepingOrigin() }
        onUi { nav.returnToOrigin(ToolsOrigin(ScanProDestinations.FILES)) }
        assertSame(before, filesWork)
        rule.onNodeWithText("files typed").assertExists()
        // The tab, tapped from another one: a new Files.
        tap(ScanProDestinations.SETTINGS)
        tap(ScanProDestinations.FILES)
        assertNotSame(before, filesWork)
        assertEquals("", filesWork!!.folder)
        rule.onNodeWithText("files new").assertExists()
    }

    /** Search stands on Files; a tap on Files from there drops both, and a later return finds the new Files, not the old. */
    @Test fun filesFromSearchLeavesNothingOldBehind() {
        show()
        tap(ScanProDestinations.FILES)
        onUi { words["files"]!!("old") }
        onUi { nav.navigate(ScanProDestinations.SEARCH) }
        tap(ScanProDestinations.FILES)
        assertEquals(ScanProDestinations.FILES, route())
        rule.onNodeWithText("files new").assertExists()
        onUi { words["files"]!!("second") }
        onUi { nav.showToolsKeepingOrigin() }
        onUi { nav.returnToOrigin(ToolsOrigin(ScanProDestinations.FILES)) }
        assertEquals(ScanProDestinations.FILES, route())
        rule.onNodeWithText("files second").assertExists()
        assertEquals(listOf(ScanProDestinations.HOME, ScanProDestinations.FILES), nav.currentBackStack.value.mapNotNull { it.destination.route })
    }

    /** A viewer left on a tab by a hand-over to a tool: the tab's own tap asks for the tab. */
    @Test fun aTabTapClosesTheViewerThatStoodOnIt() {
        show()
        listOf(ScanProDestinations.HOME, ScanProDestinations.FILES).forEach { tab ->
            tap(tab)
            onUi { nav.navigate(ScanProDestinations.pdfViewer(Uri.parse("file:///a.pdf"), "a")) }
            onUi { nav.showToolsKeepingOrigin() }
            assertEquals(ScanProDestinations.TOOLS, route())
            tap(tab)
            assertEquals(tab, route())
        }
    }

    @Test fun tappingTheOpenTabGoesToTheTopThenResets() {
        rule.setContent {
            taps = LocalTabTaps.current
            App()
        }
        rule.waitForIdle()
        onUi { words["home"]!!("typed") }
        rule.onNodeWithTag("list-home").performScrollToIndex(40)
        rule.waitUntil { rule.onAllNodesWithText("home row 40").fetchSemanticsNodes().isNotEmpty() }
        tap(ScanProDestinations.HOME)
        rule.mainClock.advanceTimeBy(2_000) // the list glides to its top
        rule.onNodeWithText("home row 0").assertIsDisplayed()
        rule.onNodeWithText("home typed").assertExists()
        tap(ScanProDestinations.HOME)
        rule.onNodeWithText("home new").assertExists()
        leaveToolsOnImages()
        tap(ScanProDestinations.TOOLS)
        rule.onNodeWithTag("tools-tab-pdf").assertIsSelected()
    }
}
