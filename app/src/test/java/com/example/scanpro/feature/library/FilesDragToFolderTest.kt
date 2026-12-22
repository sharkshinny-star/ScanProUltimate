package com.example.scanpro.feature.library

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.IntOffset
import com.example.scanpro.core.security.moveAfterUnlock
import com.example.scanpro.core.security.LocalDeviceUnlock
import com.example.scanpro.data.DocumentSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A file dragged onto a folder, on the real Files screen at 360 x 640 dp: press and hold, move past the touch slop,
 * let go over a folder chip or tile. The drop calls the screen's Move with the file (or the whole selection) and the
 * folder; a drop anywhere else calls nothing; press and hold without moving still opens the preview card. Sizes are
 * asserted at text scale 1 and 2, in English and Tamil: the badge is 40 dp, the folder under the finger keeps its
 * 48 dp, and the line of folders shown over a scrolled list is one bounded line.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class FilesDragToFolderTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()
    private val h = FolderHarness()
    private val dp get() = rule.density.density

    private val many = (1..14).map { i ->
        DocumentSummary(
            id = "m$i", title = "Invoice number $i", createdAt = 1_797_000_000_000L - i * FolderHarness.DAY, updatedAt = 1_797_000_000_000L - i * FolderHarness.DAY,
            pdfPath = "", pageCount = 1, coverPath = null, sizeBytes = 100_000L, folderName = ""
        )
    }

    private fun show(content: @Composable FolderHarness.() -> Unit) {
        rule.setContent { h.content() }
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag(LIBRARY_FIRST_LOAD_TAG)).fetchSemanticsNodes().isEmpty() }
        rule.waitForIdle()
    }

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    private fun exists(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    /** Press and hold on the card, then move the finger to [to] (root coordinates) in steps. The finger stays down. */
    private fun holdAndDragTo(cardTag: String, to: Offset) {
        val card = bounds(cardTag)
        val start = Offset(card.width / 2f, card.height / 2f)
        val end = to - card.topLeft
        rule.onNodeWithTag(cardTag).performTouchInput {
            down(start)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            for (i in 1..8) { moveTo(start + (end - start) * (i / 8f)); advanceEventTime(16) }
        }
        rule.waitForIdle()
    }

    private fun lift(cardTag: String) {
        rule.onNodeWithTag(cardTag).performTouchInput { up() }
        rule.waitForIdle()
    }

    @Test fun `list - a file dropped on a folder chip is moved there`() {
        show { Screen(overview(listOf("Work", "Home")), grid = false) }
        holdAndDragTo(documentListCardTag("o2"), bounds(folderTileTag("Work")).center)
        // The folder under the finger is outlined and marked, and the badge is out.
        rule.onNodeWithTag(folderTileTag("Work")).assertIsSelected()
        assertTrue(exists(FILE_DRAG_BADGE_TAG))
        assertTrue("nothing moves before the finger lifts", h.moved.isEmpty())
        lift(documentListCardTag("o2"))
        assertEquals(listOf(setOf("o2") to "Work"), h.moved)
        assertTrue("the badge goes with the drop", !exists(FILE_DRAG_BADGE_TAG))
        assertTrue("the preview the hold opened is closed", !exists(DOC_PREVIEW_TAG))
    }

    @Test fun `grid - a file dropped on a folder chip is moved there`() {
        show { Screen(overview(listOf("Work", "Home")), grid = true) }
        holdAndDragTo(documentGridCardTag("o3"), bounds(folderTileTag("Home")).center)
        lift(documentGridCardTag("o3"))
        assertEquals(listOf(setOf("o3") to "Home"), h.moved)
    }

    @Test fun `a file dropped on a tile of All folders is moved there`() {
        show { Screen(overview(listOf("Work", "Home", "Tax")), grid = false) }
        rule.onNodeWithTag(FOLDER_TILES_TOGGLE_TAG).performTouchInput { down(center); up() }
        rule.waitForIdle()
        holdAndDragTo(documentListCardTag("o2"), bounds(folderTileTag("Tax")).center)
        rule.onNodeWithTag(folderTileTag("Tax")).assertIsSelected()
        lift(documentListCardTag("o2"))
        assertEquals(listOf(setOf("o2") to "Tax"), h.moved)
    }

    @Test fun `a drop away from every folder moves nothing`() {
        show { Screen(overview(listOf("Work", "Home")), grid = false) }
        val card = bounds(documentListCardTag("o2"))
        holdAndDragTo(documentListCardTag("o2"), card.center + Offset(0f, 90 * dp))
        assertTrue(exists(FILE_DRAG_BADGE_TAG))
        lift(documentListCardTag("o2"))
        assertTrue("nothing moved: ${h.moved}", h.moved.isEmpty())
        assertTrue(!exists(FILE_DRAG_BADGE_TAG))
        assertTrue("nothing deleted or opened either", h.deleted.isEmpty() && h.opened.isEmpty())
    }

    @Test fun `press and hold without moving still opens the preview card`() {
        show { Screen(overview(listOf("Work", "Home")), grid = false) }
        rule.onNodeWithTag(documentListCardTag("o2")).performTouchInput { longClick() }
        rule.waitForIdle()
        assertTrue(exists(DOC_PREVIEW_TAG))
        assertTrue(!exists(FILE_DRAG_BADGE_TAG))
        assertTrue(h.moved.isEmpty())
    }

    @Test fun `grid - press and hold without moving still opens the preview card`() {
        show { Screen(overview(listOf("Work", "Home")), grid = true) }
        rule.onNodeWithTag(documentGridCardTag("o2")).performTouchInput { longClick() }
        rule.waitForIdle()
        assertTrue(exists(DOC_PREVIEW_TAG))
        assertTrue(h.moved.isEmpty())
    }

    @Test fun `the selection travels together and the badge counts it`() {
        show { Screen(overview(listOf("Work", "Home")), grid = false) }
        // Select two through the preview card's Select, then a tap.
        rule.onNodeWithTag(documentListCardTag("o2")).performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(docPreviewActionTag("select")).performTouchInput { down(center); up() }
        rule.waitForIdle()
        rule.onNodeWithTag(documentListCardTag("o3")).performTouchInput { down(center); up() }
        rule.waitForIdle()
        holdAndDragTo(documentListCardTag("o3"), bounds(folderTileTag("Work")).center)
        rule.onNodeWithText("2").assertExists()
        lift(documentListCardTag("o3"))
        assertEquals(listOf(setOf("o2", "o3") to "Work"), h.moved)
    }

    @Test fun `a closed locked folder asks for the unlock before anything moves`() {
        // No unlock is provided here (the default refuses), as when the phone's unlock is cancelled.
        show { Screen(overview(listOf("Work", "Home")), grid = false, locked = setOf("work"), hidden = setOf("work")) }
        holdAndDragTo(documentListCardTag("o2"), bounds(folderTileTag("Work")).center)
        lift(documentListCardTag("o2"))
        assertTrue("not moved without the unlock: ${h.moved}", h.moved.isEmpty())
    }

    @Test fun `a closed locked folder takes the file once the phone is unlocked`() {
        show {
            CompositionLocalProvider(LocalDeviceUnlock provides { onSuccess -> onSuccess() }) {
                Screen(overview(listOf("Work", "Home")), grid = false, locked = setOf("work"), hidden = setOf("work"))
            }
        }
        holdAndDragTo(documentListCardTag("o2"), bounds(folderTileTag("Work")).center)
        lift(documentListCardTag("o2"))
        assertEquals(listOf(setOf("o2") to "Work"), h.moved)
    }

    /** The rule every move in Files goes through (the Move menu too, whose dialog cannot be driven here). */
    @Test fun `a move asks for the unlock only for a closed locked folder`() {
        val log = mutableListOf<String>()
        fun move(folder: String, hidden: Set<String>, granted: Boolean) {
            log.clear()
            moveAfterUnlock(folder, hidden, { onSuccess -> log += "asked"; if (granted) onSuccess() }, { log += "opened $it" }) { log += "moved" }
        }
        move("Home", setOf("work"), granted = false)
        assertEquals(listOf("moved"), log)
        // Folder names ignore case, as a name typed in the dialog may.
        move(" WORK ", setOf("work"), granted = false)
        assertEquals(listOf("asked"), log)
        move("Work", setOf("work"), granted = true)
        assertEquals(listOf("asked", "opened Work", "moved"), log)
        // Out of every folder: no lock to open.
        move("", setOf("work"), granted = false)
        assertEquals(listOf("moved"), log)
    }

    @Test fun `the folder line scrolls only while the finger is at one of its ends`() {
        val row = Rect(0f, 100f, 1000f, 200f)
        assertEquals(0f, chipRowAutoScrollStep(Offset(500f, 150f), row, 100f, 20f), 0f)
        assertEquals(-20f, chipRowAutoScrollStep(Offset(0f, 150f), row, 100f, 20f), 0.01f)
        assertEquals(10f, chipRowAutoScrollStep(Offset(950f, 150f), row, 100f, 20f), 0.01f)
        // Far above or below the line: the list is being crossed, not the line.
        assertEquals(0f, chipRowAutoScrollStep(Offset(0f, 600f), row, 100f, 20f), 0f)
        assertEquals(0f, chipRowAutoScrollStep(Offset(0f, 150f), Rect.Zero, 100f, 20f), 0f)
    }

    @Test fun `a folder hidden behind the line over the list takes no drop`() {
        val state = FileDragState()
        state.register("Behind", 0, Rect(100f, 0f, 200f, 100f))
        state.register("Lower", 0, Rect(100f, 100f, 200f, 200f))
        state.register("On the line", 1, Rect(0f, 0f, 90f, 100f))
        state.start("o1", Offset(150f, 50f))
        assertEquals("Behind", state.hovered)
        state.dock = Rect(0f, 0f, 1000f, 100f)
        assertEquals("between the line's folders: nothing, not the folder behind", null, state.hovered)
        state.moveTo(Offset(50f, 50f))
        assertEquals("On the line", state.hovered)
        state.moveTo(Offset(150f, 150f))
        assertEquals("Lower", state.hovered)
    }

    @Test fun `the badge stays inside the list and clear of the finger`() {
        val area = Rect(0f, 100f, 1000f, 1100f)
        // Above and to the right of the finger.
        assertEquals(IntOffset(520, 340), badgeOffset(Offset(500f, 500f), area, size = 40f, gap = 20f))
        // Near the right edge it is on the finger's left; at the top it does not go under the top bar.
        assertEquals(IntOffset(920, 340), badgeOffset(Offset(980f, 500f), area, size = 40f, gap = 20f))
        assertEquals(0, badgeOffset(Offset(500f, 110f), area, size = 40f, gap = 20f).y)
    }

    private fun sizes(fontScale: Float, grid: Boolean) {
        show { Screen(overview(listOf("Work", "Home")), grid = grid, fontScale = fontScale, documents = many) }
        // Scroll the folders away: the line of folders must then come to the finger.
        val listTag = if (grid) documentGridCardTag("m1") else documentListCardTag("m1")
        rule.onNodeWithTag(listTag).performTouchInput { swipeUp(startY = centerY, endY = centerY - 260 * density) }
        rule.waitForIdle()
        val tags = many.map { if (grid) documentGridCardTag(it.id) else documentListCardTag(it.id) }
        val cardTag = tags.first { tag -> exists(tag) && bounds(tag).let { it.height > 40 * dp && it.top > 200 * dp && it.bottom < 600 * dp } }
        val card = bounds(cardTag)
        holdAndDragTo(cardTag, card.center + Offset(0f, 30 * dp))
        assertTrue("the folder line is shown over the scrolled list", exists(FILE_DRAG_DOCK_TAG))
        val dock = bounds(FILE_DRAG_DOCK_TAG)
        assertEquals("the line is as wide as the screen", 360f, dock.width / dp, 1f)
        assertTrue("one bounded line: ${dock.height / dp} dp", dock.height / dp in 48f..(60f + 64f * fontScale))
        val badge = bounds(FILE_DRAG_BADGE_TAG)
        assertEquals(40f, badge.width / dp, 0.5f)
        assertEquals(40f, badge.height / dp, 0.5f)
        val chip = bounds(folderDropChipTag("Work"))
        assertTrue("a 48 dp target: ${chip.height / dp}", chip.height / dp >= 47.5f)
        assertTrue("never wider than 220 dp: ${chip.width / dp}", chip.width / dp <= 220.5f)
        // And the drop on it moves the file.
        rule.onNodeWithTag(cardTag).performTouchInput { moveTo(chip.center - card.topLeft) }
        rule.waitForIdle()
        rule.onNodeWithTag(folderDropChipTag("Work")).assertIsSelected()
        saveRender(rule, "files_drag_${if (grid) "grid" else "list"}_$fontScale")
        lift(cardTag)
        assertEquals(1, h.moved.size)
        assertEquals("Work", h.moved.single().second)
        assertTrue(!exists(FILE_DRAG_DOCK_TAG))
    }

    @Test fun `english scale 1 list`() = sizes(1f, grid = false)
    @Test fun `english scale 2 list`() = sizes(2f, grid = false)
    @Test fun `english scale 1 grid`() = sizes(1f, grid = true)
    @Test fun `english scale 2 grid`() = sizes(2f, grid = true)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun `tamil scale 1 list`() = sizes(1f, grid = false)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun `tamil scale 2 list`() = sizes(2f, grid = false)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun `tamil scale 2 grid`() = sizes(2f, grid = true)
}
