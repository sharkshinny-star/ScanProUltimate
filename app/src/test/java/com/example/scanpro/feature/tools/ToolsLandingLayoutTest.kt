package com.example.scanpro.feature.tools

import androidx.compose.ui.unit.width
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F430: the Tools page reorganised into PDF and Images tabs, with "a Most used section and a folded "Advanced" group.
 * The real Tools screen is rendered on a phone, upright and on its side; tiles and switches must keep a 48 dp target
 * and stay inside the window.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ToolsLandingLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val launched = mutableListOf<String>()

    @Before fun firstVisit() {
        ToolsMemory.forgetForTests()
        ApplicationProvider.getApplicationContext<Application>().getSharedPreferences("tools_ui", 0).edit().clear().commit()
    }

    private fun show() = rule.setContent {
        MaterialTheme { PdfToolsScreen(onLaunchTool = { launched += it.id }) }
    }

    private fun scrollTo(tag: String) = rule.onNodeWithTag("tools-list").performScrollToNode(hasTestTag(tag))

    private fun checkPdfTab() {
        val screen = rule.onRoot().getUnclippedBoundsInRoot()
        ToolsTab.entries.forEach { tab ->
            val node = rule.onNodeWithTag("tools-tab-${tab.key}").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            val b = node.getUnclippedBoundsInRoot()
            assertTrue("tab ${tab.key} leaves the window", b.left >= 0.dp && b.right <= screen.right)
        }
        // The everyday tools sit in their own groups (U18: no separate Most used row), each a tile of at least 48 dp.
        listOf("merge", "compress", CONVERT_TO_PDF_ID, "sign", "split", "ocr").forEach { id ->
            scrollTo("tile-$id")
            val b = rule.onNodeWithTag("tile-$id").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).getUnclippedBoundsInRoot()
            assertTrue("$id leaves the window", b.left >= 0.dp && b.right <= screen.right)
        }
        // Advanced starts folded; its heading is the switch.
        scrollTo("tools-advanced-toggle")
        rule.onNodeWithTag("tools-advanced-toggle").assertHeightIsAtLeast(48.dp)
        assertEquals(0, rule.onAllNodes(hasTestTag("advanced-compare")).fetchSemanticsNodes().size)
        rule.onNodeWithTag("tools-advanced-toggle").performClick()
        ADVANCED_TOOL_IDS.forEach { id ->
            scrollTo("advanced-$id")
            val b = rule.onNodeWithTag("advanced-$id").assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot()
            assertTrue("$id leaves the window", b.left >= 0.dp && b.right <= screen.right)
        }
        // Folding it again takes the tiles away.
        scrollTo("tools-advanced-toggle")
        rule.onNodeWithTag("tools-advanced-toggle").performClick()
        assertEquals(0, rule.onAllNodes(hasTestTag("advanced-batch")).fetchSemanticsNodes().size)
        // The one Fill form tile hands the chooser tile to the screen, which opens the chooser.
        scrollTo("tile-${FILL_TILE.id}")
        rule.onNodeWithTag("tile-${FILL_TILE.id}").performClick()
        assertEquals(listOf(FILL_TILE.id), launched)
    }

    private fun checkImagesTab() {
        rule.onNodeWithTag("tools-tab-images").performClick()
        listOf("crop_img", "compress_img", "convert_img", "resize_img", "enhance_img", "passport_photo", "img2text").forEach { id ->
            scrollTo("image-$id")
            rule.onNodeWithTag("image-$id").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
        // Each tool is there once: no Most used row over a list of six (the owner's report).
        assertEquals(0, rule.onAllNodes(hasTestTag("most-used-compress_img")).fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodes(hasTestTag("advanced-merge")).fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodes(hasTestTag("tools-advanced-toggle")).fetchSemanticsNodes().size)
        // Search from the Images tab still finds a PDF tool under its old name.
        rule.onNodeWithTag("tools-list").performScrollToIndex(0)
        rule.onNode(hasSetTextAction()).performTextInput("Redact areas")
        assertEquals(1, rule.onAllNodes(hasText("Redact areas") and !hasSetTextAction()).fetchSemanticsNodes().size)
    }

    @Test fun phonePortraitPdfTab() { show(); checkPdfTab() }

    @Test fun phonePortraitImagesTab() { show(); checkImagesTab() }

    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    @Test fun phoneLandscapePdfTab() { show(); checkPdfTab() }

    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    @Test fun phoneLandscapeImagesTab() { show(); checkImagesTab() }

    @Config(qualifiers = "w411dp-h891dp-xxhdpi", fontScale = 2f)
    @Test fun largeTextKeepsTabsAndMostUsedInsideTheWindow() { show(); checkPdfTab() }

    /** The owner's change (2026-12-22): Advanced is remembered, the tab is not; each visit starts on PDF. */
    @Test fun advancedIsRememberedForTheNextVisitAndTheTabIsNot() {
        show()
        rule.onNodeWithTag("tools-tab-images").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("tools-tab-pdf").performClick()
        scrollTo("tools-advanced-toggle")
        rule.onNodeWithTag("tools-advanced-toggle").performClick()
        val prefs = ApplicationProvider.getApplicationContext<Application>().getSharedPreferences("tools_ui", 0)
        rule.waitUntil(5_000) { prefs.getBoolean("advanced_open", false) }
        assertEquals(null, prefs.getString("tab", null))
    }

    /** R212: a pin or recent use of the removed Image tools tile moves to Compress image. */
    @Test fun anOldImageToolsPinMovesToItsSuccessor() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("tools_ui", 0).edit().putString("pinned", "image_tools,merge").commit()
        val memory = ToolsMemory(app, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined))
        kotlinx.coroutines.runBlocking { memory.load() }
        assertEquals(listOf("compress_img", "merge"), memory.pinned)
    }

    @Test fun theChooserListsBothToolsAndPicksTheExistingOne() {
        val picked = mutableListOf<String>()
        rule.setContent { MaterialTheme { ToolChooser(FILL_TILE, onPick = { picked += it.id }, onDismiss = {}) } }
        rule.onNodeWithTag("chooser-fill").assertHeightIsAtLeast(48.dp)
        rule.onNodeWithTag("chooser-fill_scan").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("fill_scan"), picked)
    }

    @Test fun searchFindsTheOldNamesOnBothTabsAndInAdvanced() {
        val res = ApplicationProvider.getApplicationContext<Application>().resources
        mapOf(
            "Redact text" to "redact", "Redact areas" to "redact_box", "Fill scanned form" to "fill_scan", "Rotate" to "rotate",
            "Extract pages" to "extract", "PDF to Excel" to "pdf2excel", "Repair" to "repair", "Compare" to "compare",
            "Resize" to "resize_img", "Crop image" to "crop_img", "Invert PDF colours" to "invert_pdf", "Remove hidden data" to "sanitise",
            "Extract images" to "extract_images", "Header and footer" to "header_footer", "Convert Image" to "convert_img", "Greyscale" to "greyscale",
            "OCR" to "ocr", "optical character recognition" to "ocr",
            "Images to PDF" to "img2pdf", "Word to PDF" to CONVERT_TO_PDF_ID, "Office to PDF" to "office", "Convert to PDF" to CONVERT_TO_PDF_ID
        ).forEach { (typed, id) ->
            assertTrue("\"$typed\" should find $id: ${searchTools(typed, res).map { it.tool.id }}", searchTools(typed, res).take(3).any { it.tool.id == id })
        }
    }

    /** F1049: PDF | Images is one track of a fixed size with two equal halves, whatever is chosen or typed below it. */
    private fun tabsKeepTheirSize(tallest: Dp) {
        val track = { rule.onNodeWithTag(TOOLS_TABS_TAG).getUnclippedBoundsInRoot() }
        fun half(tab: ToolsTab) = rule.onNodeWithTag("tools-tab-${tab.key}", useUnmergedTree = true)
        val before = track()
        assertTrue("${before.height}", before.height >= 56.dp && before.height <= tallest)
        val (pdf, images) = half(ToolsTab.PDF).getUnclippedBoundsInRoot() to half(ToolsTab.IMAGES).getUnclippedBoundsInRoot()
        assertEquals(pdf.width.value, images.width.value, 1f)
        assertTrue(pdf.left >= before.left && images.right <= before.right && pdf.right <= images.left + 1.dp)
        half(ToolsTab.PDF).assertIsSelected()
        half(ToolsTab.IMAGES).performClick()
        rule.waitForIdle()
        half(ToolsTab.IMAGES).assertIsSelected()
        half(ToolsTab.PDF).assertIsNotSelected()
        assertEquals(before, track())
        rule.onNode(hasSetTextAction()).performClick()
        rule.onNode(hasSetTextAction()).performTextInput("merge")
        rule.waitForIdle()
        assertEquals(before, track())
    }

    @Test fun theTabsKeepTheirSize() { show(); tabsKeepTheirSize(tallest = 60.dp) }

    @Test @Config(qualifiers = "ta-w320dp-h640dp-xhdpi", fontScale = 2f)
    fun theTabsKeepTheirSizeInTamilWithLargeText() { show(); tabsKeepTheirSize(tallest = 76.dp) }
}
