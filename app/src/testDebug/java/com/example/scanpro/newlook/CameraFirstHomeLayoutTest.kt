package com.example.scanpro.newlook

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The camera-first home on a small phone (360 x 640 dp), in English and Tamil, with ordinary and with doubled text.
 * Everything placed in the drawer keeps a fixed size: the drawer's peek, the fan, the Open button, and the search
 * field, also while it is typed in (the rule after F294, where a search field in a slot grew to the whole screen).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class CameraFirstHomeLayoutTest {
    @get:Rule val rule = createComposeRule()

    private val papers = listOf(
        NewLookPaper("1", "Rental agreement with a very long name that cannot fit", "2 pages, 22 Dec", null, "Home"),
        NewLookPaper("2", "Corner Cafe", "1 page, 24 Dec", null, "Receipts"),
        NewLookPaper("3", "Chemistry notes", "1 page, 20 Dec", null)
    )
    private val tools = listOf(NewLookTool("merge", "Merge PDF", "", true), NewLookTool("sign", "Sign PDF", "", true), NewLookTool("split", "Split PDF", "Pages"))
    private val opened = ArrayList<String>()

    private fun show(papers: List<NewLookPaper> = this.papers) {
        rule.setContent {
            MaterialTheme {
                CameraFirstHome(
                    papers = papers, tools = tools,
                    camera = { slot -> Box(slot.background(Color.DarkGray)) },
                    thumbnail = { _, m -> Box(m.background(Color.LightGray)) },
                    actions = CameraFirstActions(openPaper = { opened += it })
                )
            }
        }
        rule.waitForIdle()
    }

    private fun peekAndPullUp() {
        show()
        // At rest: the camera has everything above the drawer's 232 dp, and the drawer starts exactly where it ends.
        rule.onNodeWithTag(NewLookTags.CAMERA).assertHeightIsEqualTo(408.dp)
        rule.onNodeWithTag(NewLookTags.DRAWER).assertTopPositionInRootIsEqualTo(408.dp)
        rule.onNodeWithTag(NewLookTags.FAN).assertHeightIsEqualTo(112.dp)
        val open = rule.onNodeWithTag(NewLookTags.OPEN).assertHeightIsEqualTo(48.dp).getUnclippedBoundsInRoot()
        assertTrue("Open is on the screen: $open", open.left >= 0.dp && open.right <= 360.dp && open.bottom <= 640.dp)
        val seeAll = rule.onNodeWithTag(NewLookTags.SEE_ALL).assertHeightIsEqualTo(48.dp).getUnclippedBoundsInRoot()
        assertTrue("See all is on the screen: $seeAll", seeAll.left >= 0.dp && seeAll.right <= 360.dp)
        rule.onNodeWithTag(NewLookTags.OPEN).performClick()
        assertEquals("Open opens the paper in front", listOf("1"), opened)

        // Pulled up: the drawer stops 84 dp under the top; the search field and the tabs keep their heights.
        rule.onNodeWithTag(NewLookTags.SEE_ALL).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(NewLookTags.DRAWER).assertTopPositionInRootIsEqualTo(84.dp)
        rule.onNodeWithTag(NewLookTags.SEARCH).assertHeightIsEqualTo(54.dp)
        rule.onNodeWithTag(NewLookTags.TABS).assertHeightIsEqualTo(52.dp)
        rule.onNodeWithTag(NewLookTags.BACK_TO_CAMERA).assertHeightIsEqualTo(56.dp)
        rule.onNode(hasSetTextAction()).performClick()
        rule.onNode(hasSetTextAction()).performTextInput("corner")
        rule.waitForIdle()
        val field = rule.onNodeWithTag(NewLookTags.SEARCH).assertHeightIsEqualTo(54.dp).getUnclippedBoundsInRoot()
        assertTrue("the search field stays inside the drawer's top: $field", field.top >= 84.dp && field.bottom <= 260.dp)
        assertEquals("the tabs make way for the results", 0, rule.onAllNodes(androidx.compose.ui.test.hasTestTag(NewLookTags.TABS)).fetchSemanticsNodes().size)

        // Back to the camera: the drawer rests where it started.
        rule.onNodeWithTag(NewLookTags.BACK_TO_CAMERA).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(NewLookTags.DRAWER).assertTopPositionInRootIsEqualTo(408.dp)
    }

    @Test fun english() = peekAndPullUp()
    @Test @Config(fontScale = 2f) fun englishLargeText() = peekAndPullUp()
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi") fun tamil() = peekAndPullUp()
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi", fontScale = 2f) fun tamilLargeText() = peekAndPullUp()

    @Test @Config(qualifiers = "w360dp-h480dp-xhdpi") fun onAShortScreenThePeekDropsTheFan() {
        show()
        rule.onNodeWithTag(NewLookTags.DRAWER).assertTopPositionInRootIsEqualTo(356.dp)
        rule.onNodeWithTag(NewLookTags.CAMERA).assertHeightIsEqualTo(356.dp)
        assertEquals("no fan on a short screen", 0, rule.onAllNodes(androidx.compose.ui.test.hasTestTag(NewLookTags.FAN)).fetchSemanticsNodes().size)
        val open = rule.onNodeWithTag(NewLookTags.OPEN).assertHeightIsEqualTo(48.dp).getUnclippedBoundsInRoot()
        assertTrue("Open is on the screen: $open", open.right <= 360.dp && open.bottom <= 480.dp)
        rule.onNodeWithTag(NewLookTags.OPEN).performClick()
        assertEquals(listOf("1"), opened)
    }

    @Test fun withNoPaperTheDrawerSaysWhatItIsFor() {
        show(emptyList())
        rule.onNodeWithTag(NewLookTags.DRAWER).assertTopPositionInRootIsEqualTo(408.dp)
        assertEquals("nothing to open yet", 0, rule.onAllNodes(androidx.compose.ui.test.hasTestTag(NewLookTags.OPEN)).fetchSemanticsNodes().size)
        rule.onNodeWithTag(NewLookTags.SEE_ALL).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(NewLookTags.DRAWER).assertTopPositionInRootIsEqualTo(84.dp)
    }
}
