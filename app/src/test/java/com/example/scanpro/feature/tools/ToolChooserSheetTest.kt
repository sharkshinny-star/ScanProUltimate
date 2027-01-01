package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.scenes.BEFORE_AFTER_PAGE
import com.example.scanpro.core.designsystem.scenes.hasBeforeAfter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The group chooser is a bottom sheet of large cards, the same for every grouped tile. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h900dp-xxhdpi")
class ToolChooserSheetTest {
    @get:Rule val rule = createComposeRule()
    private val picked = mutableListOf<String>()

    @Before fun clean() {
        ApplicationProvider.getApplicationContext<Application>().getSharedPreferences("tools_ui", 0).edit().clear().commit()
    }

    private fun show(tile: PdfToolCard) = rule.setContent {
        MaterialTheme { ToolChooser(tile, onPick = { picked += it.id }, onDismiss = {}) }
    }

    private fun checkCards(tile: PdfToolCard) {
        show(tile)
        checkShown(tile)
    }

    private fun checkShown(tile: PdfToolCard) {
        rule.onNodeWithTag("chooser-sheet").assertExists()
        val width = 360.dp
        chooserTools(tile.id).forEach { tool ->
            val b = rule.onNodeWithTag("chooser-${tool.id}").assertHeightIsAtLeast(88.dp).getUnclippedBoundsInRoot()
            assertTrue("${tool.id} leaves the window", b.left >= 0.dp && b.right <= width)
            // The two pages keep their size and stay inside the card, whatever the text size (rule after F294).
            for (page in listOf("before", "after")) {
                val p = rule.onNodeWithTag("$page-${tool.id}", useUnmergedTree = true).getUnclippedBoundsInRoot()
                assertEquals("$page ${tool.id} width", BEFORE_AFTER_PAGE.width.value, (p.right - p.left).value, 0.5f)
                assertEquals("$page ${tool.id} height", BEFORE_AFTER_PAGE.height.value, (p.bottom - p.top).value, 0.5f)
                assertTrue("$page ${tool.id} leaves its card", p.left >= b.left && p.right <= b.right && p.top >= b.top && p.bottom <= b.bottom)
            }
        }
    }

    @Test fun everyGroupHasAQuestionAndAnExampleForEveryOption() {
        CHOOSER_TILES.forEach { tile ->
            assertTrue("${tile.id} has a question", tile.id in CHOOSER_QUESTIONS)
            assertEquals("${tile.id} offers two tools", 2, chooserTools(tile.id).size)
            chooserTools(tile.id).forEach {
                assertTrue("${it.id} has an example", it.id in CHOOSER_OPTIONS)
                assertTrue("${it.id} has a before and after picture", hasBeforeAfter(it.id))
            }
        }
        assertEquals(TOOL_CHOOSERS.keys, CHOOSER_TILES.map { it.id }.toSet())
    }

    @Test fun everyGroupOpensTheSheetWithLargeCards() {
        var current by mutableStateOf(CHOOSER_TILES.first())
        rule.setContent { MaterialTheme { androidx.compose.runtime.key(current.id) { ToolChooser(current, onPick = { picked += it.id }, onDismiss = {}) } } }
        CHOOSER_TILES.forEach { tile ->
            current = tile
            rule.waitForIdle()
            checkShown(tile)
            // Each card, tapped, opens its own tool.
            chooserTools(tile.id).forEach { tool ->
                picked.clear()
                rule.onNodeWithTag("chooser-${tool.id}").performClick()
                assertEquals(listOf(tool.id), picked)
            }
        }
    }

    @Test fun theFileInfoGroupHasBothCardsAndTheLastUsedBadge() {
        show(INFO_TILE)
        rule.onNodeWithTag("chooser-pdf_info").assertExists()
        assertEquals(0, rule.onAllNodes(hasTestTag("chooser-last-sanitise")).fetchSemanticsNodes().size)
        rule.onNodeWithTag("chooser-sanitise").performClick()
        assertEquals(listOf("sanitise"), picked)
        val prefs = ApplicationProvider.getApplicationContext<Application>().getSharedPreferences("tools_ui", 0)
        assertEquals("sanitise", prefs.getString("chooser_last_${INFO_TILE.id}", null))
    }

    @Config(qualifiers = "w360dp-h900dp-xxhdpi", fontScale = 2f)
    @Test fun largeTextKeepsTheCardsInsideTheWindow() { checkCards(PDF_TO_IMAGES_TILE) }

    @Config(qualifiers = "ta-w360dp-h900dp-xxhdpi")
    @Test fun tamilKeepsTheCardsInsideTheWindow() { checkCards(INFO_TILE) }
}
