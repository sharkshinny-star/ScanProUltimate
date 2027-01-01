package com.example.scanpro.feature.tools.pages

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.longClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.tools.ReorderablePageGrid
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * W2-D: Organise pages on a 360 dp phone. Three pages across, each with its number on it; a tap selects (several pages
 * can be); a bar at the foot (Rotate, Delete, Extract, Move) acts on the selection; "7 of 8 pages kept" says what will be
 * saved; holding and dragging a page still reorders. The sheet itself cannot open a PDF here (PdfRenderer does not run),
 * so this is the organiser's real card, grid, summary line and bar in the same arrangement.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class OrganizerSelectionLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val pages = mutableStateListOf<ThumbnailPageModel>()
    private val picked = mutableStateListOf<Int>()
    private var moves = mutableListOf<Pair<Int, Int>>()
    private var extracts = 0
    private var deletes = 0
    private var rotates = 0
    private var movedToStart = 0
    private var movedToEnd = 0
    private var cleared = 0
    private val outDir = File(System.getProperty("user.dir"), "build/screenshots")

    private fun show(count: Int = 8, kept: Int = count, withExtract: Boolean = true, preselect: List<Int> = emptyList()) {
        pages.clear(); picked.clear(); moves.clear()
        pages.addAll((0 until count).map { ThumbnailPageModel(it, selected = it < kept) })
        picked.addAll(preselect)
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                Column(Modifier.fillMaxSize()) {
                    OrganizerOutcome("organize", totalPages = count, keptCount = pages.count { it.selected }, turnedCount = 0, fileSize = 0L, reason = null)
                    OrganizerHint("organize", extractsEverything = false)
                    ReorderablePageGrid(
                        items = pages,
                        key = { it.index },
                        columns = GridCells.Adaptive(minSize = 100.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        onMove = { from, to -> moves += from to to; pages.add(to, pages.removeAt(from)) }
                    ) { item, index, dragging ->
                        OrganizerPageCard(
                            item = item, position = index + 1, thumbnail = null, mode = "organize", isDragging = dragging,
                            picked = item.index in picked,
                            onClick = { if (item.index in picked) picked.remove(item.index) else picked.add(item.index) },
                            onPreview = {}, onMore = {}
                        )
                    }
                    if (picked.isNotEmpty()) {
                        val set = picked.toSet()
                        OrganizerSelectionBar(
                            pickedCount = set.size, allPicked = set.size == pages.size, deleteMeansKeep = pickedAreAllRemoved(pages, set),
                            onRotate = { rotates++ }, onDelete = { deletes++ },
                            onExtract = if (withExtract) ({ extracts++ }) else null,
                            onMoveToStart = { movedToStart++ }, onMoveToEnd = { movedToEnd++ },
                            onSelectAll = { picked.clear(); picked.addAll(pages.map { it.index }) }, onClear = { picked.clear(); cleared++ }
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun card(position: Int) = rule.onNode(
        SemanticsMatcher("page card $position") { n -> n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Page $position" } == true }
    )

    private fun shoot(name: String) {
        val image = rule.onRoot().captureToImage().asAndroidBitmap()
        outDir.mkdirs()
        File(outDir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // ---- the arithmetic ------------------------------------------------------------------------------------------

    private val six = (0 until 6).map { ThumbnailPageModel(it) }

    @Test fun rotateTurnsOnlyThePickedPagesAQuarter() {
        val turned = rotatePicked(six, setOf(1, 4))
        assertEquals(listOf(0, 90, 0, 0, 90, 0), turned.map { it.rotation })
        assertEquals(listOf(0, 1, 2, 3, 4, 5), turned.map { it.index })
    }

    @Test fun deleteMarksPickedRemovedAndKeepBringsThemBack() {
        val removed = keepPicked(six, setOf(2, 3), kept = false)
        assertEquals(listOf(true, true, false, false, true, true), removed.map { it.selected })
        assertTrue(pickedAreAllRemoved(removed, setOf(2, 3)))
        assertFalse(pickedAreAllRemoved(removed, setOf(1, 2)))
        assertFalse(pickedAreAllRemoved(removed, emptySet()))
        assertEquals(six, keepPicked(removed, setOf(2, 3), kept = true))
    }

    @Test fun moveKeepsThePickedPagesTogetherInTheOrderTheyWerePicked() {
        // The pills say 1 on page 5 and 2 on page 2, so that is the order they land in.
        assertEquals(listOf(4, 1, 0, 2, 3, 5), movePicked(six, listOf(4, 1), toStart = true).map { it.index })
        assertEquals(listOf(0, 2, 3, 5, 4, 1), movePicked(six, listOf(4, 1), toStart = false).map { it.index })
    }

    @Test fun extractTicksOnlyThePickedPagesAndKeepsOrderAndTurns() {
        val arranged = listOf(ThumbnailPageModel(2, rotation = 90), ThumbnailPageModel(0), ThumbnailPageModel(1, selected = false))
        val result = pickedForExtract(arranged, setOf(2, 1))
        assertEquals(listOf(2, 0, 1), result.map { it.index })
        assertEquals(listOf(true, false, true), result.map { it.selected })
        assertEquals(90, result[0].rotation)
    }

    // ---- the screen ----------------------------------------------------------------------------------------------

    @Test fun threePagesAcrossOnA360dpPhoneEachWithItsNumber() {
        show()
        val tops = (1..8).map { card(it).getUnclippedBoundsInRoot() }
        // The first three share a row, the fourth starts the next.
        assertEquals(tops[0].top, tops[1].top)
        assertEquals(tops[1].top, tops[2].top)
        assertTrue("fourth page ${tops[3]} starts a new row", tops[3].top > tops[0].bottom - 1.dp)
        assertEquals(tops[0].left, tops[3].left)
        tops.take(3).forEach { assertTrue("card ${it.right - it.left} wide", it.right - it.left in 95.dp..115.dp) }
        // A number badge on each page that is on screen, carrying the right number.
        val badges = rule.onAllNodesWithTag("page_number_badge", useUnmergedTree = true)
        assertTrue(badges.fetchSemanticsNodes().size >= 6)
        (1..3).forEach { n -> rule.onAllNodes(hasText("$n"), useUnmergedTree = true).fetchSemanticsNodes().let { assertTrue("badge $n", it.isNotEmpty()) } }
        shoot("organise_pages_3_columns_360dp")
    }

    @Test fun theSummarySaysHowManyPagesAreKept() {
        show(count = 8, kept = 7)
        rule.onNodeWithText("7 of 8 pages kept").assertIsDisplayed()
    }

    @Test fun aTapSelectsSeveralPagesAndTheBarAppearsWithTheCount() {
        show()
        rule.onAllNodesWithTag("organizer_selection_bar").assertCountEquals(0)
        card(1).performClick()
        card(3).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("organizer_selection_bar").assertIsDisplayed()
        rule.onNodeWithText("2 pages selected").assertIsDisplayed()
        assertEquals(listOf(0, 2), picked.toList())
        // The selected cards say so to a screen reader.
        assertEquals("Selected", card(1).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        // A second tap lets go.
        card(1).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("1 page selected").assertIsDisplayed()
        shoot("organise_pages_selection_bar_360dp")
    }

    private fun assertBarBounded() {
        val bar = rule.onNodeWithTag("organizer_selection_bar").getUnclippedBoundsInRoot()
        val root = rule.onRoot().getUnclippedBoundsInRoot()
        assertTrue("bar $bar inside the screen $root", bar.left >= root.left && bar.right <= root.right && bar.bottom <= root.bottom)
        assertTrue("bar ${bar.bottom - bar.top} tall", bar.bottom - bar.top <= 170.dp)
        val tags = listOf("organizer_action_rotate", "organizer_action_delete", "organizer_action_extract", "organizer_action_move")
        val bounds = tags.map { rule.onNodeWithTag(it).getUnclippedBoundsInRoot() }
        bounds.forEach { b ->
            assertTrue("action $b is under 56 dp", b.bottom - b.top >= 55.5.dp)
            assertTrue("action $b is over 120 dp tall", b.bottom - b.top <= 120.dp)
            assertTrue("action $b outside the bar $bar", b.left >= bar.left && b.right <= bar.right && b.top >= bar.top && b.bottom <= bar.bottom)
        }
        // Side by side, in this order, equal in width.
        bounds.zipWithNext().forEach { (a, b) -> assertTrue("$a before $b", a.right <= b.left + 0.5.dp) }
        assertEquals(bounds[0].right.value - bounds[0].left.value, bounds[3].right.value - bounds[3].left.value, 1f)
        // Select all and Clear are 48 dp targets.
        listOf("organizer_select_all", "organizer_clear_selection").forEach {
            val b = rule.onNodeWithTag(it).getUnclippedBoundsInRoot()
            assertTrue("$it ${b.bottom - b.top}", b.bottom - b.top >= 47.5.dp && b.right <= root.right)
        }
    }

    @Test fun theBarIsBoundedAt360dp() {
        show(preselect = listOf(0, 1))
        assertBarBounded()
    }

    @Test @Config(fontScale = 2.0f)
    fun theBarIsBoundedAt200PercentText() {
        show(preselect = listOf(0, 1))
        assertBarBounded()
        shoot("organise_pages_selection_bar_360dp_200pc")
    }

    @Test @Config(qualifiers = "ta-w320dp-h568dp-xhdpi", fontScale = 2.0f)
    fun theBarIsBoundedInTamilAt200PercentOnASmallPhone() {
        show(preselect = listOf(0, 1))
        val bar = rule.onNodeWithTag("organizer_selection_bar").getUnclippedBoundsInRoot()
        val root = rule.onRoot().getUnclippedBoundsInRoot()
        assertTrue("bar $bar inside $root", bar.left >= root.left && bar.right <= root.right && bar.bottom <= root.bottom)
        assertTrue("bar ${bar.bottom - bar.top} tall", bar.bottom - bar.top <= 190.dp)
        listOf("organizer_action_rotate", "organizer_action_delete", "organizer_action_extract", "organizer_action_move").forEach {
            val b = rule.onNodeWithTag(it).getUnclippedBoundsInRoot()
            assertTrue("$it $b", b.right <= root.right && b.left >= root.left && b.bottom - b.top >= 55.5.dp)
        }
    }

    @Test fun theBarsActionsDoTheirWork() {
        show(preselect = listOf(0, 1))
        rule.onNodeWithTag("organizer_action_rotate").performClick()
        rule.onNodeWithTag("organizer_action_delete").performClick()
        rule.onNodeWithTag("organizer_action_extract").performClick()
        rule.onNodeWithTag("organizer_action_move").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("organizer_move_start").performClick()
        rule.onNodeWithTag("organizer_action_move").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("organizer_move_end").performClick()
        rule.onNodeWithTag("organizer_clear_selection").performClick()
        rule.waitForIdle()
        assertEquals(listOf(1, 1, 1, 1, 1, 1), listOf(rotates, deletes, extracts, movedToStart, movedToEnd, cleared))
        rule.onAllNodesWithTag("organizer_selection_bar").assertCountEquals(0)
    }

    @Test fun deleteReadsKeepWhenEveryPickedPageIsRemovedAlready() {
        show(count = 8, kept = 6, preselect = listOf(6, 7))
        rule.onNodeWithTag("organizer_action_delete").assertIsDisplayed()
        rule.onNode(hasTestTag("organizer_action_delete") and androidx.compose.ui.test.hasContentDescription(app.getString(R.string.ux3_org_action_keep))).assertExists()
    }

    @Test fun extractIsLeftOutWhenThereIsNoModeSwitch() {
        show(preselect = listOf(0), withExtract = false)
        rule.onAllNodesWithTag("organizer_action_extract").assertCountEquals(0)
        rule.onNodeWithTag("organizer_action_move").assertIsDisplayed()
    }

    @Test fun holdingAndDraggingAPageStillReorders() {
        show()
        card(1).performTouchInput {
            down(center)
            advanceEventTime(700)
            // Past the card's own slot into the next one.
            moveBy(androidx.compose.ui.geometry.Offset(width * 1.1f, 0f))
            advanceEventTime(100)
            up()
        }
        rule.waitForIdle()
        assertTrue("onMove was called: $moves", moves.isNotEmpty())
        assertEquals(0, moves.first().first)
        assertEquals(1, moves.first().second)
    }
}
