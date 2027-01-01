package com.example.scanpro.feature.tools.pages

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.tools.ReorderablePageGrid
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * UX audit 2026-12-19, item 4 (and the Organise part of item 2): on a 360 x 640 dp phone, at normal and 200 % text, in
 * English and Tamil, the organiser's Save is a full-width bottom button that says what it saves ("Save 6 pages"), a
 * line over it says how many pages are removed and brings them back, the page number is under the page and never on
 * it, and a chosen page is marked by a border and a numbered pill above the page picture (no tick, nothing on the page).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class OrganizerSaveBarLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private val pages = mutableStateListOf<ThumbnailPageModel>()
    private val picked = mutableStateListOf<Int>()
    private var saves = 0

    private fun show(fontScale: Float, mode: String = "organize") {
        pages.clear(); picked.clear()
        pages.addAll((0 until 7).map { ThumbnailPageModel(it, selected = it != 2) })
        // Picked in this order: page 2 first, then page 1.
        picked.addAll(listOf(1, 0))
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    Column(Modifier.fillMaxSize()) {
                        ReorderablePageGrid(
                            items = pages, key = { it.index }, columns = GridCells.Adaptive(minSize = 100.dp),
                            modifier = Modifier.weight(1f).fillMaxWidth(), onMove = { _, _ -> }
                        ) { item, index, dragging ->
                            OrganizerPageCard(
                                item = item, position = index + 1, thumbnail = null, mode = mode, isDragging = dragging,
                                picked = item.index in picked,
                                pickOrder = picked.indexOf(item.index).takeIf { it >= 0 }?.plus(1),
                                onTogglePick = { if (item.index in picked) picked.remove(item.index) else picked.add(item.index) },
                                onClick = {}, onPreview = {}, onMore = {}
                            )
                        }
                        val kept = pages.count { it.selected }
                        OrganizerSaveBar(
                            label = organizerActionLabel(mode, kept, pages.size),
                            enabled = true,
                            onSave = { saves++ },
                            removedCount = pages.size - kept,
                            onRestoreRemoved = { pages.indices.forEach { i -> pages[i] = pages[i].copy(selected = true) } }
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun checkBar(fontScale: Float) {
        show(fontScale)
        val bar = rule.onNodeWithTag(ORGANIZER_SAVE_BAR_TAG).getUnclippedBoundsInRoot()
        val save = rule.onNodeWithTag(ORGANIZER_SAVE_BUTTON_TAG).getUnclippedBoundsInRoot()
        val restore = rule.onNodeWithTag(ORGANIZER_RESTORE_TAG).getUnclippedBoundsInRoot()
        // The bar is at the foot of the screen, inside it, and no taller than its two lines need.
        assertTrue("bar $bar on a 640 dp screen", bar.bottom <= 640.5.dp && bar.left >= 0.dp && bar.right <= 360.5.dp)
        assertTrue("bar ${bar.bottom - bar.top} tall at x$fontScale", bar.bottom - bar.top <= 200.dp)
        // Save: full width less the margins, a 52 dp target at least, wholly on screen.
        assertTrue("save ${save.right - save.left} wide", save.right - save.left >= 320.dp)
        assertTrue("save ${save.bottom - save.top} tall", save.bottom - save.top >= 52.dp)
        assertTrue("save $save inside the bar", save.top >= bar.top && save.bottom <= bar.bottom)
        // Restore: a 48 dp target, on screen, above the button.
        assertTrue("restore ${restore.bottom - restore.top} tall", restore.bottom - restore.top >= 48.dp)
        assertTrue("restore $restore", restore.right <= 360.5.dp && restore.bottom <= save.top + 1.dp)
        // The pages keep at least half the screen.
        assertTrue("pages keep ${bar.top}", bar.top >= 320.dp)
        rule.onNodeWithTag(ORGANIZER_SAVE_BUTTON_TAG).performClick()
        assertEquals(1, saves)
    }

    @Test fun theBarFitsA360By640PhoneInEnglish() {
        checkBar(1f)
        rule.onNodeWithText("Save 6 pages").assertIsDisplayed()
        rule.onNodeWithText("1 page removed").assertIsDisplayed()
    }

    @Test fun theBarFitsAt200PercentText() = checkBar(2f)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun theBarFitsInTamil() = checkBar(1f)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun theBarFitsInTamilAt200PercentText() = checkBar(2f)

    @Test fun restoreBringsTheRemovedPageBackAndTheLineGoes() {
        show(1f)
        rule.onNodeWithTag(ORGANIZER_RESTORE_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Save 7 pages").assertIsDisplayed()
        rule.onAllNodesWithTag(ORGANIZER_RESTORE_TAG).assertCountEquals(0)
    }

    @Test fun theButtonNamesWhatEachModeDoes() {
        show(1f, mode = "extract")
        rule.onNodeWithText("Extract 6 pages").assertIsDisplayed()
    }

    private fun checkCards(fontScale: Float) {
        show(fontScale)
        // Only what is laid out on screen, matched by place (the grid does not list its cards in page order).
        fun placed(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().filter { it.boundsInRoot.width > 0f }
        val cards = placed(ORGANIZER_CARD_TAG)
        val images = placed(ORGANIZER_PAGE_IMAGE_TAG)
        val numbers = placed("page_number_badge")
        // The cards that are whole on screen (the grid cuts the last row at its lower edge).
        val whole = cards.filter { c -> numbers.any { c.boundsInRoot.contains(it.boundsInRoot.center) } && images.any { c.boundsInRoot.contains(it.boundsInRoot.center) } }
        assertTrue("${whole.size} whole cards on screen", whole.size >= 3)
        // The page number is under the page picture, inside its card: nothing is drawn on the page.
        whole.forEach { cardNode ->
            val card = cardNode.boundsInRoot
            val image = images.map { it.boundsInRoot }.single { card.contains(it.center) }
            val number = numbers.map { it.boundsInRoot }.single { card.contains(it.center) }
            assertTrue("number $number under the page $image", number.top >= image.bottom - 0.5f)
            assertTrue("number inside its card", number.bottom <= card.bottom + 0.5f && number.left >= card.left)
        }
        // Two pages are chosen: each has a pill, 20 dp tall, that ends where the page picture begins.
        val pills = placed(SELECTION_PILL_TAG)
        assertEquals(2, pills.size)
        val density = rule.density.density
        pills.forEach { pill ->
            val b = pill.boundsInRoot
            assertEquals("pill height", 20f, b.height / density, 0.6f)
            val centre = (b.left + b.right) / 2f
            val image = images.map { it.boundsInRoot }.filter { centre in it.left..it.right }.minByOrNull { kotlin.math.abs(it.top - b.bottom) }!!
            assertTrue("pill $b above the page $image", b.bottom <= image.top + 0.5f)
            assertTrue("pill on screen", b.top >= 0f && b.right <= 360.5f * density)
        }
        // The number is the 48 dp target that selects the page: a tap on an unchosen page's number adds a third pill.
        val freeCard = whole.map { it.boundsInRoot }.first { card -> pills.none { card.contains(it.boundsInRoot.center) } && card.top >= 0f }
        val free = numbers.map { it.boundsInRoot }.single { freeCard.contains(it.center) }
        rule.onRoot().performTouchInput { click(free.center) }
        rule.waitForIdle()
        assertEquals(3, placed(SELECTION_PILL_TAG).size)
    }

    @Test fun theNumberIsUnderThePageAndTheChosenMarkIsAPillAboveIt() = checkCards(1f)

    @Test fun theSameAt200PercentText() = checkCards(2f)

    /** "Delete 0 pages" said nothing useful (seen on a phone): with nothing chosen the button says what to do first. */
    @Test fun withNothingChosenTheButtonSaysWhatToDo() {
        val labels = mutableListOf<String>()
        rule.setContent {
            labels.clear()
            labels += organizerActionLabel("delete", keptCount = 14, total = 14)
            labels += organizerActionLabel("delete", keptCount = 12, total = 14)
            labels += organizerActionLabel("extract", keptCount = 0, total = 14)
        }
        rule.waitForIdle()
        assertEquals(listOf("Choose pages to delete", "Delete 2 pages", "Choose pages to extract"), labels)
    }
}
