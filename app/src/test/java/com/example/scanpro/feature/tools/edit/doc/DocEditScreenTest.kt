package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.doc.textBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R3, the Word-like screen on the real composables (a hand-made model and plain bitmaps for the pages): the page is full
 * width at 360 dp, a tap puts the cursor in the block at the tapped letter, typing updates the model, Undo restores, a long
 * press selects a word and offers "Move or resize line…", a tap on blank space starts a block, TalkBack gets one node per
 * block with Edit and Delete; and the layout holds at 360 by 640 dp, text size 1 and 2 (UI-3).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
open class DocEditScreenTest {
    @get:Rule val rule = createComposeRule()

    /** The app does this as it starts; without it the PDF fonts fail to load for every later test of the same process. */
    @org.junit.Before fun pdfFonts() = com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
    protected val context: Application = ApplicationProvider.getApplicationContext()
    private val vm = DocEditViewModel().also { it.begin("file:///a.pdf"); it.loaded(DocEditTestKit.model()) }
    private var moved = 0

    protected fun show(fontScale: Float = 1f) {
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                ScanProTheme {
                    DocEditScreen(
                        uri = Uri.parse("file:///a.pdf"), vm = vm, host = DocEditTestKit.host, onMoveLine = { moved++ },
                        source = DocEditTestKit.FakePages()
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    /** Pixels per point on the page at 360 dp, xxhdpi (3 px per dp). */
    private val scale get() = 360f * 3f / 595f
    private fun tapAt(xPt: Float, yPt: Float) = rule.onNodeWithTag(DOC_PAGE_TAG + 0).performTouchInput { click(Offset(xPt * scale, yPt * scale)) }
    private fun text(id: Int = 1) = vm.model!!.textBlock(0, id)!!.text

    @Test fun thePageIsFullWidthAt360dp() {
        show()
        rule.onNodeWithTag(DOC_PAGE_TAG + 0).assertWidthIsEqualTo(360.dp)
        rule.onNodeWithTag(DOC_PAGE_TAG + 0).assertExists()
    }

    @Test fun aTapOnTheBlocksTextPutsTheCursorAtTheTouchedLetter() {
        show()
        // Left of the first letter, on the line: the start of the text.
        tapAt(73f, 107f)
        assertEquals(1, vm.focus!!.blockId)
        assertEquals(0, vm.focus!!.field.selection.start)
        // Well past the last letter, inside the block: the end of the text.
        tapAt(72f + 299f, 107f)
        assertEquals(DocEditTestKit.FIRST.length, vm.focus!!.field.selection.start)
        // Another block: the focus moves, with the cursor where it was touched.
        tapAt(73f, 167f)
        assertEquals(2, vm.focus!!.blockId)
        assertEquals(0, vm.focus!!.field.selection.start)
    }

    @Test fun aTapInTheMiddleOfTheTextLandsBetweenItsFirstAndLastLetter() {
        show()
        tapAt(72f + 60f, 107f)
        val at = vm.focus!!.field.selection.start
        assertTrue("cursor $at", at in 3..DocEditTestKit.FIRST.length - 3)
    }

    @Test fun typingUpdatesTheModelAndUndoRestoresIt() {
        show()
        tapAt(73f, 107f)
        rule.onNodeWithTag(DOC_FIELD_TAG).performTextInput("Oh, ")
        rule.waitForIdle()
        assertEquals("Oh, " + DocEditTestKit.FIRST, text())
        assertTrue(vm.model!!.textBlock(0, 1)!!.dirty)
        rule.onNodeWithContentDescription(context.getString(R.string.common_undo)).performClick()
        rule.waitForIdle()
        assertEquals(DocEditTestKit.FIRST, text())
        rule.onNodeWithTag(DOC_FIELD_TAG).assertTextEquals(DocEditTestKit.FIRST)
        rule.onNodeWithContentDescription(context.getString(R.string.common_redo)).performClick()
        rule.waitForIdle()
        assertEquals("Oh, " + DocEditTestKit.FIRST, text())
    }

    /** F923: the cursor goes to the word Undo put back, not to the end of the block. */
    @Test fun undoPutsTheCursorAtWhatItChanged() {
        show()
        tapAt(73f, 107f)
        rule.runOnIdle { vm.typed(0, 1, "Hello new world") }
        rule.waitForIdle()
        rule.onNodeWithContentDescription(context.getString(R.string.common_undo)).performClick()
        rule.waitForIdle()
        assertEquals("Hello brave ".length, vm.focus!!.field.selection.start)
    }

    /** F923: what is between two fingers stays between them as they zoom, here well to the right and below the top. */
    @Test fun aPinchZoomsAboutTheFingers() {
        show()
        val list = rule.onNodeWithTag(DOC_LIST_TAG).fetchSemanticsNode().boundsInRoot
        val centre = Offset(700f, 500f)
        fun under(): Offset {
            val node = rule.onNodeWithTag(DOC_PAGE_TAG + 0).fetchSemanticsNode()
            val at = node.positionInRoot
            return Offset((list.left + centre.x - at.x) / node.size.width, (list.top + centre.y - at.y) / node.size.height)
        }
        val before = under()
        rule.onNodeWithTag(DOC_SCREEN_TAG).performTouchInput {
            val at = Offset(list.left, list.top) + centre
            down(0, at - Offset(100f, 0f)); down(1, at + Offset(100f, 0f))
            for (k in 1..10) { updatePointerTo(0, at - Offset(100f + 10f * k, 0f)); updatePointerTo(1, at + Offset(100f + 10f * k, 0f)); move() }
            up(0); up(1)
        }
        rule.waitForIdle()
        val width = rule.onNodeWithTag(DOC_PAGE_TAG + 0).fetchSemanticsNode().size.width
        assertEquals(2f, width / 1080f, 0.02f)
        val after = under()
        assertEquals(before.x, after.x, 0.01f)
        assertEquals(before.y, after.y, 0.01f)
    }

    @Test fun aTapOnAPageWithoutTextStartsABlockBetweenItsMargins() {
        val m = DocEditTestKit.model()
        val bare = m.pages[0].copy(blocks = emptyList(), columns = emptyList())
        assertEquals(59.5f to 535.5f, columnAt(bare, 300f))
        assertNull(columnAt(bare, 20f))
    }

    @Test fun aTapOutsideTheColumnOrBackLetsGo() {
        show()
        tapAt(73f, 107f)
        assertNotNull(vm.focus)
        // Left of the column, away from any text.
        tapAt(20f, 400f)
        assertNull(vm.focus)
    }

    @Test fun aTapOnBlankSpaceInAColumnStartsANewBlock() {
        show()
        tapAt(200f, 400f)
        val focus = vm.focus!!
        assertEquals(3, focus.blockId)
        assertEquals("", focus.field.text.toString())
        assertNotNull(vm.model!!.textBlock(0, 3))
        rule.onNodeWithTag(DOC_FIELD_TAG).performTextInput("Brand new")
        rule.waitForIdle()
        assertEquals("Brand new", text(3))
    }

    @Test fun aLongPressSelectsTheWordAndOffersTheOldLineEditor() {
        show()
        rule.onNodeWithTag(DOC_PAGE_TAG + 0).performTouchInput { longClick(Offset(73f * scale, 107f * scale)) }
        rule.waitForIdle()
        assertEquals("Hello", DocEditTestKit.FIRST.substring(vm.focus!!.field.selection.min, vm.focus!!.field.selection.max))
        rule.onNodeWithTag(DOC_MOVE_LINE_TAG).assertExists()
        rule.onNodeWithText(context.getString(R.string.doc_edit_move_line)).performClick()
        assertEquals(1, moved)
    }

    @Test fun eachBlockIsOneTalkBackNodeWithEditAndDeleteActions() {
        show()
        val node = rule.onNodeWithTag(DOC_BLOCK_TAG + "0_1").fetchSemanticsNode()
        val actions = node.config.getOrNull(SemanticsActions.CustomActions)!!
        assertEquals(listOf(context.getString(R.string.doc_edit_action_edit), context.getString(R.string.doc_edit_action_delete)), actions.map { it.label })
        assertTrue(node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)!!.single().contains(DocEditTestKit.FIRST))
        rule.runOnIdle { actions[0].action() }
        rule.waitForIdle()
        assertEquals(1, vm.focus!!.blockId)
        rule.runOnIdle { actions[1].action() }
        rule.waitForIdle()
        assertEquals("", text())
        assertNull(vm.focus)
    }

    @Test fun backLetsGoOfTheBlockBeforeLeaving() {
        show()
        tapAt(73f, 107f)
        rule.onNodeWithContentDescription(context.getString(R.string.common_back)).performClick()
        assertNull(vm.focus)
    }

    /** UI-3: at 360 by 640 dp the page keeps its full width, the counter and the field stay inside the screen, at both text sizes. */
    protected fun layoutHolds(fontScale: Float) {
        show(fontScale)
        rule.onNodeWithTag(DOC_PAGE_TAG + 0).assertWidthIsEqualTo(360.dp)
        val screen = rule.onNodeWithTag(DOC_SCREEN_TAG).fetchSemanticsNode().boundsInRoot
        val counter = rule.onNodeWithTag(com.example.scanpro.feature.tools.edit.EDIT_PAGE_COUNTER_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("counter $counter in $screen", counter.left >= screen.left && counter.right <= screen.right && counter.height > 0f)
        tapAt(73f, 107f)
        val page = rule.onNodeWithTag(DOC_PAGE_TAG + 0).fetchSemanticsNode().boundsInRoot
        val field = rule.onNodeWithTag(DOC_FIELD_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("field $field in page $page", field.left >= page.left - 1f && field.right <= page.right + 1f)
        // The field is one line of the page's text, not stretched over the page (F294).
        assertTrue("field height ${field.height}", field.height > 0f && field.height < page.height / 4f)
    }

    @Test fun layoutHoldsAtTextSize1() = layoutHolds(1f)
    @Test fun layoutHoldsAtTextSize2() = layoutHolds(2f)

    /** F1031: hold a word, go on down without letting go, and the text in between is selected; the handles then move its ends. */
    @Test fun holdingAWordAndMovingOnSelectsOverBlocks() {
        show()
        val page = rule.onNodeWithTag(DOC_PAGE_TAG + 0)
        page.performTouchInput {
            down(Offset(73f * scale, 107f * scale)); advanceEventTime(800); move()
        }
        rule.mainClock.advanceTimeBy(800)
        page.performTouchInput { moveTo(Offset(100f * scale, 140f * scale)); moveTo(Offset((72f + 290f) * scale, 167f * scale)) }
        rule.waitForIdle()
        page.performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(DocEditTestKit.FIRST + "\nSecond block", DocRange.text(vm.parts()))
        assertNull(vm.focus)
        rule.onNodeWithTag(DOC_MOVE_LINE_TAG).assertDoesNotExist()
        // The second handle, back up to the first block: the first word of the two ends stays.
        val list = rule.onNodeWithTag(DOC_LIST_TAG).fetchSemanticsNode().positionInRoot
        val end = lastHandle()
        rule.onNodeWithTag(DOC_LIST_TAG).performTouchInput { down(end + Offset(0f, 20f)); moveBy(Offset(-20f, 0f)); moveTo(Offset(110f * scale, end.y - 60f * scale)); up() }
        rule.waitForIdle()
        assertTrue("now ${DocRange.text(vm.parts())}", vm.parts().last().block.id == 1 && list.y >= 0f)
        // Delete: what is selected goes, in one step.
        rule.runOnIdle { vm.select(DocSelection(DocPos(0, 1, 5), DocPos(0, 2, 6))) }
        rule.onNodeWithTag(DOC_RANGE_DELETE_TAG).performClick()
        rule.waitForIdle()
        assertEquals("Hello block", text())
    }

    private fun lastHandle(): Offset {
        // Right of the last letter, at the foot of the last line: as the handle is drawn.
        val lines = vm.model!!.textBlock(0, 2)!!.let { com.example.scanpro.imaging.doc.DocLayout.block(it, DocScreenText.plain().measure, 0f, it) { true } }.let { docFieldLines(it) }
        val page = rule.onNodeWithTag(DOC_PAGE_TAG + 0).fetchSemanticsNode().positionInRoot
        val list = rule.onNodeWithTag(DOC_LIST_TAG).fetchSemanticsNode().positionInRoot
        return Offset(docPlaceOn(lines.last(), 12, DocScreenText.plain().measure) * scale, lines.last().bottom * scale) + page - list
    }

    /** F1031: one press offers to go on selecting from the word, and Back ends it. */
    @Test fun theMenuOffersToSelectMore() {
        show()
        rule.onNodeWithTag(DOC_PAGE_TAG + 0).performTouchInput { longClick(Offset(73f * scale, 107f * scale)) }
        rule.waitForIdle()
        rule.onNodeWithTag(DOC_SELECT_MORE_TAG).performClick()
        rule.waitForIdle()
        assertEquals("Hello", DocRange.text(vm.parts()))
        rule.onNodeWithTag(DOC_RANGE_BAR_TAG).assertExists()
        rule.onNodeWithTag(DOC_RANGE_ALL_TAG).performClick()
        rule.waitForIdle()
        assertEquals(4, vm.parts().size)
        // A tap beside the text ends it and starts nothing new.
        tapAt(200f, 400f)
        rule.waitForIdle()
        assertNull(vm.range); assertNull(vm.focus)
    }

    /** F1032: find from the menu, go on to the next one, replace one, then all the others. */
    @Test fun findAndReplace() {
        show()
        rule.onNodeWithTag(com.example.scanpro.feature.tools.edit.EDIT_MORE_TAG).performClick()
        rule.onNodeWithTag(DOC_OPEN_FIND_TAG).performClick()
        rule.onNodeWithTag(DOC_FIND_TAG).performTextInput("new")
        fun count(words: String) = rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasText(words), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        count("1/2")
        rule.onNodeWithTag(DOC_FIND_NEXT_TAG).performClick()
        count("2/2")
        rule.onNodeWithTag(DOC_FIND_NEXT_TAG).performClick()
        count("1/2")
        rule.onNodeWithTag(DOC_REPLACE_TAG).performTextInput("old")
        rule.onNodeWithTag(DOC_REPLACE_ONE_TAG).performClick()
        count("1/1")
        assertEquals("Hello brave old world", text())
        assertEquals(DocEditTestKit.FIRST, vm.model!!.textBlock(1, 1)!!.text)
        rule.onNodeWithTag(DOC_REPLACE_ALL_TAG).performClick()
        rule.waitForIdle()
        assertEquals("Hello brave old world", vm.model!!.textBlock(1, 1)!!.text)
        rule.onNodeWithTag(DOC_FIND_CLOSE_TAG).performClick()
        rule.onNodeWithTag(DOC_FIND_BAR_TAG).assertDoesNotExist()
    }
}

/** UI-3 in Tamil (the longest strings and the tallest script). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
class DocEditScreenTamilTest : DocEditScreenTest()
