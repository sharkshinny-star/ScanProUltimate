package com.example.scanpro.scanner

import com.example.scanpro.scanner.ui.ScanReviewScreen
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** T107 (F420): the real review screen for a page whose edges the finder was unsure of (phone width, bounded sizes). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ScanReviewCheckEdgesLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun photo(name: String): Uri {
        val file = folder.newFile("$name.jpg")
        val bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    private val quality = mutableStateMapOf<String, Set<PageIssue>>()

    private fun show(pages: List<Uri>, flagged: List<Uri>) = compose.also { flagged.forEach { quality[it.toString()] = setOf(PageIssue.CHECK_EDGES) } }.setContent {
        ScanProTheme(themeMode = ThemeMode.LIGHT) {
            ScanReviewScreen(
                pages = remember { mutableStateListOf(*pages.toTypedArray()) },
                quads = remember { mutableStateMapOf<String, CropQuad>().apply { pages.forEach { put(it.toString(), CropQuad.DEFAULT) } } },
                filters = remember { mutableStateMapOf<String, PageFilter>() },
                quality = quality,
                onCropEdited = { key -> quality[key]?.let { quality[key] = it - PageIssue.CHECK_EDGES } },
                defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                index = 0, processing = false, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {}, onRetake = {}
            )
        }
    }

    private fun cropPanelOpen() =
        compose.onAllNodesWithText(app.getString(R.string.scan_review_auto_detect), substring = true).fetchSemanticsNodes().isNotEmpty()

    private val chipTag = com.example.scanpro.scanner.ui.REVIEW_NOTE_CHIP_TAG
    private fun chip() = compose.onNode(androidx.compose.ui.test.hasTestTag(chipTag), useUnmergedTree = true)
    private fun chipShown() = compose.onAllNodes(androidx.compose.ui.test.hasTestTag(chipTag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    // 2026-12-17: the note is a chip in the top bar; its sheet has the sentence and the buttons.
    @Test
    fun inABatchTheChipOpensASheetWithOneTapAdjustCropAndNothingOpensByItself() {
        val a = photo("a"); val b = photo("b")
        show(listOf(a, b), listOf(a))
        compose.waitUntil(5_000) { chipShown() }
        assertTrue("batch review must not jump into the crop editor", !cropPanelOpen())
        // The chip stays inside the phone width and is a small, bounded chip.
        val chip = chip().getUnclippedBoundsInRoot()
        assertTrue(chip.left >= 0.dp && chip.right <= 360.dp && (chip.bottom - chip.top) <= 40.dp)
        compose.onNodeWithText(app.getString(R.string.scan_quality_chip_check_edges), useUnmergedTree = true).assertExists()
        // The strip badges the flagged page only.
        compose.onAllNodesWithContentDescription(app.getString(R.string.scan_quality_page_flagged, 1)).assertCountEquals(1)
        chip().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.getString(R.string.scan_quality_check_edges)).fetchSemanticsNodes().isNotEmpty() }
        val adjust = compose.onNode(hasText(app.getString(R.string.scan_quality_adjust_crop)) and hasClickAction())
        val b1 = adjust.getUnclippedBoundsInRoot()
        assertTrue("Adjust crop height ${b1.bottom - b1.top}", (b1.bottom - b1.top) in 47.dp..64.dp && b1.right <= 360.dp)
        compose.onNode(hasText(app.getString(R.string.scan_quality_retake)) and hasClickAction()).assertExists()
        adjust.performClick()
        compose.waitUntil(5_000) { cropPanelOpen() }
    }

    @Test
    fun aLonePageOpensStraightInTheCropEditorWithTheChip() {
        val a = photo("solo")
        show(listOf(a), listOf(a))
        compose.waitUntil(5_000) { cropPanelOpen() }
        compose.waitUntil(5_000) { chipShown() }
        compose.onNodeWithText(app.getString(R.string.scan_quality_chip_check_edges), useUnmergedTree = true).assertExists()
        // Already in the editor: no second route into it.
        chip().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText(app.getString(R.string.scan_quality_adjust_crop)).assertCountEquals(0)
    }

    /** Setting the crop by hand settles the note: it goes, and the strip badge with it. */
    @Test
    fun editingTheCropClearsTheChipAndTheBadge() {
        val a = photo("a"); val b = photo("b")
        show(listOf(a, b), listOf(a))
        compose.waitUntil(5_000) { chipShown() }
        chip().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.getString(R.string.scan_quality_adjust_crop)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText(app.getString(R.string.scan_quality_adjust_crop)) and hasClickAction()).performClick()
        compose.waitUntil(5_000) { cropPanelOpen() }
        compose.onNode(hasText(app.getString(R.string.scan_review_no_crop), substring = true) and hasClickAction()).performClick()
        compose.waitUntil(5_000) { !chipShown() }
        compose.onAllNodesWithContentDescription(app.getString(R.string.scan_quality_page_flagged, 1)).assertCountEquals(0)
    }
}
