package com.example.scanpro.feature.library

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.scanpro.data.SNIPPET_MATCH_END
import com.example.scanpro.data.SNIPPET_MATCH_START
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The one box on the real Search screen at 360 x 640 dp, at 100 % and 200 % text, in English and Tamil, with the search
 * field focused: the groups (files, inside your scans with the page, tools, settings) each under a heading, every row
 * a full-width target of 48 dp or more that opens what it names; four suggested tools and the recent searches before
 * anything is typed; the way on when nothing is found; and the outline while the words typed are being searched.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class OneBoxSearchLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()
    private val h = SearchHarness()
    private val dp get() = rule.density.density

    private fun show(content: @Composable SearchHarness.() -> Unit) {
        rule.setContent { h.content() }
        rule.waitForIdle()
    }

    private fun advance(ms: Long) {
        var left = ms
        while (left > 0) {
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(minOf(50L, left))
            left -= 50L
        }
    }

    private fun grouped(): OneSearchState {
        val inside = h.scans[1].copy(
            id = "in1", title = "Bank letter", matchSnippet = "your ${SNIPPET_MATCH_START}invoice$SNIPPET_MATCH_END is due on the first", matchPage = 3
        )
        return OneSearchState(
            query = "invoice", active = true,
            results = OneSearchResults(
                scans = listOf(h.scans[0], inside),
                appTools = h.catalogue.tools.filter { it.id == "merge" || it.id == "compress" },
                settings = h.catalogue.settings.filter { it.page == "BACKUP" }.take(2)
            )
        )
    }

    /** A row is a target of 48 dp or more, inside the 360 dp screen. */
    private fun assertRow(tag: String) {
        val b = rule.onAllNodesWithTag(tag).onFirst().fetchSemanticsNode().boundsInRoot
        assertTrue("$tag is ${b.height / dp} dp tall", b.height / dp >= 48f)
        assertTrue("$tag stays on the screen: ${b.left / dp}..${b.right / dp}", b.left >= 0f && b.right / dp <= 360.01f)
        assertTrue("$tag is as wide as the list: ${b.width / dp}", b.width / dp >= 300f)
    }

    private fun focusTheSearchField(fontScale: Float) {
        rule.onNode(hasSetTextAction()).performClick()
        rule.waitForIdle()
        val field = rule.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        // Focused, the field keeps its place and size under the bar: it does not take the screen (F294).
        assertTrue("field height ${field.height / dp}", field.height / dp <= 64f * fontScale)
        assertTrue("field top ${field.top / dp}", field.top / dp < 160f)
        assertTrue("field inside the screen", field.left >= 0f && field.right / dp <= 360.01f)
    }

    private fun groupsCheck(fontScale: Float) {
        show { Screen(grouped(), fontScale = fontScale) }
        saveRender(rule, "onebox-groups-${h.app.resources.configuration.locales[0].language}-$fontScale")
        focusTheSearchField(fontScale)
        val list = rule.onNodeWithTag(SEARCH_RESULTS_TAG)
        // Each group has its heading, in the order files, inside your scans, tools, settings.
        listOf(SearchSection.SCANS, SearchSection.INSIDE, SearchSection.APP_TOOLS, SearchSection.SETTINGS).forEach { section ->
            list.performScrollToNode(hasTestTag(searchSectionTag(section)))
            assertTrue("$section has a heading", rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).fetchSemanticsNodes().isNotEmpty())
        }
        // Inside your scans names the page the words are on.
        list.performScrollToNode(hasTestTag(SEARCH_PAGE_TAG))
        rule.onNodeWithTag(SEARCH_PAGE_TAG).assertExists()
        // A tool row opens the tool, a settings row its page.
        list.performScrollToNode(hasTestTag(SEARCH_TOOL_ROW_TAG))
        assertRow(SEARCH_TOOL_ROW_TAG)
        rule.onAllNodesWithTag(SEARCH_TOOL_ROW_TAG).onFirst().performClick()
        assertEquals(1, h.openedAppTools.size)
        assertTrue(h.openedAppTools.single() in setOf("merge", "compress"))
        list.performScrollToNode(hasTestTag(SEARCH_SETTING_ROW_TAG))
        assertRow(SEARCH_SETTING_ROW_TAG)
        rule.onAllNodesWithTag(SEARCH_SETTING_ROW_TAG).onFirst().performClick()
        assertEquals(listOf("BACKUP"), h.openedSettings)
    }

    @Test fun groupsInEnglish() = groupsCheck(1f)
    @Test fun groupsInEnglishAtTwiceTheTextSize() = groupsCheck(2f)
    @Config(qualifiers = "ta-w360dp-h640dp-xhdpi")
    @Test fun groupsInTamil() = groupsCheck(1f)
    @Config(qualifiers = "ta-w360dp-h640dp-xhdpi")
    @Test fun groupsInTamilAtTwiceTheTextSize() = groupsCheck(2f)

    @Test fun theGroupHeadingsSayWhatTheyHoldAndThePageIsNamed() {
        show { Screen(grouped()) }
        val list = rule.onNodeWithTag(SEARCH_RESULTS_TAG)
        listOf("Scans (1)", "Inside your scans (1)", "Tools (2)", "Settings (2)", "Found on page 3").forEach { text ->
            list.performScrollToNode(androidx.compose.ui.test.hasText(text))
            rule.onNodeWithText(text).assertExists()
        }
    }

    private fun startCheck(fontScale: Float) {
        show { Screen(OneSearchState(), fontScale = fontScale, recent = listOf("invoice", "rent")) }
        saveRender(rule, "onebox-start-${h.app.resources.configuration.locales[0].language}-$fontScale")
        focusTheSearchField(fontScale)
        // Recent searches as chips, then four suggested tools.
        rule.onNodeWithText("invoice").assertExists()
        rule.onNodeWithText("rent").assertExists()
        rule.onNodeWithTag(SEARCH_SUGGESTED_TAG).assertExists()
        assertEquals(4, rule.onAllNodesWithTag(SEARCH_TOOL_ROW_TAG).fetchSemanticsNodes().size)
        rule.onAllNodesWithTag(SEARCH_TOOL_ROW_TAG).onFirst().performScrollTo()
        assertRow(SEARCH_TOOL_ROW_TAG)
        rule.onAllNodesWithTag(SEARCH_TOOL_ROW_TAG).onFirst().performClick()
        assertEquals(listOf("merge"), h.openedAppTools)
    }

    @Test fun beforeTypingRecentSearchesAndFourSuggestedTools() = startCheck(1f)
    @Test fun beforeTypingAtTwiceTheTextSize() = startCheck(2f)
    @Config(qualifiers = "ta-w360dp-h640dp-xhdpi")
    @Test fun beforeTypingInTamil() = startCheck(1f)
    @Config(qualifiers = "ta-w360dp-h640dp-xhdpi")
    @Test fun beforeTypingInTamilAtTwiceTheTextSize() = startCheck(2f)

    @Test fun withRememberSearchesOffThereAreNoChipsButTheToolsAreStillSuggested() {
        // Off stores nothing (RememberSearchesTest), so the screen is handed no recent searches.
        show { Screen(OneSearchState(), recent = emptyList()) }
        rule.onNodeWithText("Recent searches").assertDoesNotExist()
        rule.onNodeWithText("Search your files, the words inside your scans, tools and settings.").assertExists()
        assertEquals(4, rule.onAllNodesWithTag(SEARCH_TOOL_ROW_TAG).fetchSemanticsNodes().size)
    }

    private fun nothingFoundCheck(fontScale: Float) {
        val none = OneSearchState("zebra", true, OneSearchResults(phoneSearch = PhoneSearch.NOT_SEARCHED))
        show { Screen(none, fontScale = fontScale, type = SearchType.PDF) }
        saveRender(rule, "onebox-none-${h.app.resources.configuration.locales[0].language}-$fontScale")
        focusTheSearchField(fontScale)
        // The Type filter kept the scans out: the one clear button looks inside them; the phone and Clear stay reachable.
        listOf(SEARCH_INSIDE_SCANS_TAG, SEARCH_ON_PHONE_TAG, EMPTY_CLEAR_TAG).forEach { tag ->
            rule.onNodeWithTag(tag).performScrollTo()
            val b = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertTrue("$tag is ${b.height / dp} dp tall", b.height / dp >= 48f)
            assertTrue("$tag stays on the screen", b.left >= 0f && b.right / dp <= 360.01f)
        }
        rule.onNodeWithTag(SEARCH_INSIDE_SCANS_TAG).performScrollTo().performClick()
        assertEquals(SearchType.ANY, h.typeChosen)
        rule.onNodeWithTag(SEARCH_ON_PHONE_TAG).performScrollTo().performClick()
        assertEquals(1, h.phoneSearches)
    }

    @Test fun nothingFoundOffersToSearchInsideScansAndOnThePhone() = nothingFoundCheck(1f)
    @Test fun nothingFoundAtTwiceTheTextSize() = nothingFoundCheck(2f)
    @Config(qualifiers = "ta-w360dp-h640dp-xhdpi")
    @Test fun nothingFoundInTamilAtTwiceTheTextSize() = nothingFoundCheck(2f)

    @Test fun nothingFoundNamesTheSearchAndLooksOnThePhoneWhenScansWereSearched() {
        val none = OneSearchState("zebra", true, OneSearchResults(phoneSearch = PhoneSearch.NOT_SEARCHED))
        show { Screen(none) }
        rule.onNodeWithText("No results for “zebra”").assertExists()
        rule.onNodeWithTag(SEARCH_INSIDE_SCANS_TAG).assertDoesNotExist()
        rule.onNodeWithText("Look on this phone").assertExists()
        rule.onNodeWithText("Clear search").assertExists()
    }

    @Test fun whileTheWordsTypedAreSearchedTheOutlineShowsButNotForAFastSearch() {
        rule.mainClock.autoAdvance = false
        rule.setContent { h.Screen(OneSearchState(), query = "inv") }
        // The 180 ms pause after the last letter and a search under 150 ms: what was there stays, no outline.
        advance(200)
        rule.onNodeWithTag(SEARCH_LOADING_TAG).assertDoesNotExist()
        rule.onNodeWithTag(SEARCH_SUGGESTED_TAG).assertExists()
        advance(250)
        val b = rule.onNodeWithTag(SEARCH_LOADING_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("outline inside the screen: ${b.left / dp}..${b.right / dp}", b.left / dp >= 15f && b.right / dp <= 345.01f)
        // The rows fill the slot under the filters and are clipped at the bottom of the screen (HomeRecentOutlineTest
        // checks the height of a row).
        assertTrue("outline fills its slot: ${b.height / dp}", b.height / dp > 400f && b.bottom / dp <= 640.01f)
    }

    @Test fun hitsOfTheWordsBeforeStayWhileTheNextSearchRuns() {
        rule.mainClock.autoAdvance = false
        rule.setContent { h.Screen(h.full("in"), query = "inv") }
        advance(400)
        rule.onNodeWithTag(SEARCH_LOADING_TAG).assertDoesNotExist()
        rule.onNodeWithTag(SEARCH_RESULTS_TAG).assertExists()
    }

    /** Select all takes the scans listed in both groups, never one still behind Show all; Show fewer lets go of those it hides. */
    @Test fun selectAllTakesTheScansListedInBothGroups() {
        val inside = h.scans.drop(1).map { it.copy(matchSnippet = "the ${SNIPPET_MATCH_START}invoice$SNIPPET_MATCH_END is due", matchPage = 1) }
        show { Screen(OneSearchState("invoice", true, OneSearchResults(scans = listOf(h.scans[0]) + inside))) }
        rule.selectViaSheet(rule.onNodeWithText(h.scans[0].title))
        rule.onNodeWithTag(SELECT_ALL_TAG).performClick()
        rule.onNodeWithText("4 selected").assertExists()
        val showAll = searchShowAllTag(SearchSection.INSIDE)
        rule.onNodeWithTag(SEARCH_RESULTS_TAG).performScrollToNode(hasTestTag(showAll))
        rule.onNodeWithTag(showAll).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SELECT_ALL_TAG).performClick()
        rule.onNodeWithText("5 selected").assertExists()
        rule.onNodeWithTag(SEARCH_RESULTS_TAG).performScrollToNode(hasTestTag(showAll))
        rule.onNodeWithTag(showAll).performClick()
        rule.onNodeWithText("4 selected").assertExists()
    }
}
