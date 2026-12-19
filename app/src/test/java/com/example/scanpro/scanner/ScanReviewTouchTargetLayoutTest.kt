package com.example.scanpro.scanner

import com.example.scanpro.scanner.ui.ScanReviewScreen
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * review-after-scan-1: the real review screen's tool tabs, crop buttons and Name/Folder rows take taps on at least
 * 48 dp, and Save stays on screen at 200% font and in landscape.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ScanReviewTouchTargetLayoutTest {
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

    private fun show() {
        val pages = listOf(photo("a"), photo("b"))
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ScanReviewScreen(
                    pages = remember { mutableStateListOf(*pages.toTypedArray()) },
                    quads = remember { mutableStateMapOf<String, CropQuad>().apply { pages.forEach { put(it.toString(), CropQuad.DEFAULT) } } },
                    filters = remember { mutableStateMapOf<String, PageFilter>() },
                    defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                    index = 0, processing = false, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {},
                    name = "", onNameChange = {}, folder = "", folders = listOf("Tax"), onFolderChange = {}
                )
            }
        }
        compose.waitForIdle()
    }

    private fun button(text: String) = compose.onNode(hasText(text, substring = true) and hasClickAction(), useUnmergedTree = false)

    // The laid-out size, not touchBoundsInRoot: Compose's hit test already stretches small targets towards 48 dp when
    // nothing else is nearer, but a 38 dp tab beside other controls still looks and behaves like a small one.
    private fun assertTarget(label: String) {
        val b = button(label).getUnclippedBoundsInRoot()
        val h = b.bottom - b.top
        assertTrue("$label height $h", h >= 47.5.dp)
    }

    private fun assertSaveOnScreen() {
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        // Since 2026-12-19 the main review's button is Save itself; the summary line above it opens the Save step.
        val save = compose.onNode(androidx.compose.ui.test.hasTestTag(com.example.scanpro.scanner.ui.REVIEW_SAVE_BUTTON_TAG)).getUnclippedBoundsInRoot()
        val line = compose.onNode(androidx.compose.ui.test.hasTestTag(com.example.scanpro.scanner.ui.REVIEW_NEXT_BUTTON_TAG)).getUnclippedBoundsInRoot()
        assertTrue("summary line $line outside $root or under 48 dp", line.top >= root.top && line.bottom <= save.top + 0.5.dp && line.left >= root.left && line.right <= root.right && line.bottom - line.top >= 47.5.dp)
        assertTrue("Save $save outside $root", save.top >= root.top && save.bottom <= root.bottom && save.left >= root.left && save.right <= root.right)
    }

    @Test
    fun toolTabsCropButtonsAndSaveRowsTakeTapsOn48dp() {
        show()
        listOf(R.string.doc_crop, R.string.doc_filters, R.string.scan_review_rotate, R.string.scan_review_action_delete).forEach { assertTarget(app.getString(it)) }
        assertTrue(compose.onNode(androidx.compose.ui.test.hasTestTag(com.example.scanpro.scanner.ui.REVIEW_SAVE_BUTTON_TAG)).getUnclippedBoundsInRoot().let { it.bottom - it.top >= 47.5.dp })
        assertSaveOnScreen()
        button(app.getString(R.string.doc_crop)).performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(app.getString(R.string.scan_review_auto_detect), substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertTarget(app.getString(R.string.scan_review_auto_detect))
        assertTarget(app.getString(R.string.scan_review_no_crop))
        assertTarget(app.getString(R.string.scan_review_curve))
        // Crop is its own screen: Done closes it, and the Name, Folder and Save rows are on the Save step.
        compose.onNode(androidx.compose.ui.test.hasTestTag(com.example.scanpro.scanner.ui.REVIEW_PANEL_DONE_TAG)).performClick()
        compose.waitForIdle()
        assertSaveOnScreen()
        compose.openReviewSaveStep()
        listOf(com.example.scanpro.scanner.ui.REVIEW_NAME_FIELD_TAG, com.example.scanpro.scanner.ui.REVIEW_FOLDER_CELL_TAG).forEach { tag ->
            val b = compose.onNode(androidx.compose.ui.test.hasTestTag(tag)).getUnclippedBoundsInRoot()
            assertTrue("$tag height ${b.bottom - b.top}", b.bottom - b.top >= 47.5.dp)
        }
    }

    // UI standards pass 2026-12-11: the screen reads as edit above, save below. Name, Folder and Save sit inside the
    // tinted save area, which starts below the tool tabs and ends on screen.
    @Test
    fun saveAreaHoldsSaveAndNameAndFolderSitAboveItOnTheSaveStep() {
        show()
        compose.openReviewSaveStep()
        val area = compose.onNode(androidx.compose.ui.test.hasTestTag("review_save_area")).getUnclippedBoundsInRoot()
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        assertTrue("save area $area must end on screen $root", area.bottom <= root.bottom)
        val save = button(app.getString(R.string.scan_review_save_all, 2)).getUnclippedBoundsInRoot()
        assertTrue("Save $save inside the save area $area", save.top >= area.top && save.bottom <= area.bottom)
        listOf(com.example.scanpro.scanner.ui.REVIEW_NAME_FIELD_TAG, com.example.scanpro.scanner.ui.REVIEW_FOLDER_CELL_TAG).forEach { label ->
            val b = compose.onNode(androidx.compose.ui.test.hasTestTag(label)).getUnclippedBoundsInRoot()
            assertTrue("$label $b above the save area $area", b.bottom <= area.top)
        }
    }

    // review-after-scan-2: turning Curve on keeps the label as the plain string (no appended check mark for TalkBack to
    // read) and reports the state through stateDescription.
    @Test
    fun curveOnKeepsPlainLabelAndReportsState() {
        show()
        button(app.getString(R.string.doc_crop)).performClick()
        val curve = app.getString(R.string.scan_review_curve)
        val enabledCurve = hasText(curve, substring = true) and hasClickAction() and isEnabled()
        compose.waitUntil(5_000) { compose.onAllNodes(enabledCurve).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(enabledCurve).performClick()
        compose.waitForIdle()
        compose.onNode(enabledCurve)
            .assertTextEquals(curve)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, app.getString(R.string.scan_review_state_on)))
    }

    @Test
    @Config(fontScale = 2.0f)
    fun saveStaysOnScreenAtLargeFont() {
        show()
        assertTarget(app.getString(R.string.doc_crop))
        assertSaveOnScreen()
        compose.openReviewSaveStep()
        assertTrue(compose.onNode(androidx.compose.ui.test.hasTestTag(com.example.scanpro.scanner.ui.REVIEW_NAME_FIELD_TAG)).getUnclippedBoundsInRoot().let { it.bottom - it.top >= 47.5.dp })
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val save = button(app.getString(R.string.scan_review_save_all, 2)).getUnclippedBoundsInRoot()
        assertTrue("Save $save outside $root", save.bottom <= root.bottom && save.right <= root.right)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xxhdpi")
    fun saveStaysOnScreenInLandscape() {
        show()
        assertTarget(app.getString(R.string.doc_crop))
        assertSaveOnScreen()
        compose.openReviewSaveStep()
        assertTrue(compose.onNode(androidx.compose.ui.test.hasTestTag(com.example.scanpro.scanner.ui.REVIEW_NAME_FIELD_TAG)).getUnclippedBoundsInRoot().let { it.bottom - it.top >= 47.5.dp })
    }

    // a11y-adaptive-2: the Adjust panel's brightness, contrast and saturation rows.
    private val sliderLabels get() = listOf(R.string.doc_saturation).map { app.getString(it) }

    private fun openAdjust() {
        compose.openReviewEditor()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasContentDescription(app.getString(R.string.doc_saturation))).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun slider(label: String) = compose.onNode(
        hasContentDescription(label) and SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
    )

    private fun assertSlidersRoomy() {
        sliderLabels.forEach { label ->
            // Material's slider lays out at 44 dp; the old 36 dp row squeezed it.
            val b = slider(label).getUnclippedBoundsInRoot()
            assertTrue("$label slider height ${b.bottom - b.top}", b.bottom - b.top >= 43.5.dp)
            val text = compose.onNode(hasText(label) and SemanticsMatcher.keyNotDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true)
            val layouts = mutableListOf<TextLayoutResult>()
            text.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            val l = layouts.first()
            // Not cut off below its last line and not ending in an ellipsis.
            assertFalse("$label label clipped", l.didOverflowHeight || l.isLineEllipsized(l.lineCount - 1))
        }
        // The rows sit one under another, so the pitch between sliders is the row height: at least 48 dp, so each
        // slider's touch area has its own 48 dp band.
        sliderLabels.map { slider(it).getUnclippedBoundsInRoot().top }.zipWithNext().forEach { (a, b) ->
            assertTrue("row pitch ${b - a}", b - a >= 47.5.dp)
        }
    }

    @Test
    fun adjustSlidersTake48dpAndReportTheirValue() {
        show()
        openAdjust()
        assertSlidersRoomy()
        slider(app.getString(R.string.doc_saturation)).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "0"))
    }

    @Test
    @Config(fontScale = 2.0f)
    fun adjustLabelsAndSlidersFitAtLargeFont() {
        show()
        openAdjust()
        assertSlidersRoomy()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xxhdpi")
    fun adjustRowsFitInLandscape() {
        show()
        openAdjust()
        assertSlidersRoomy()
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        // The side column scrolls in landscape, so the last row can be brought fully on screen.
        slider(app.getString(R.string.doc_saturation)).performScrollTo()
        val last = slider(app.getString(R.string.doc_saturation)).getUnclippedBoundsInRoot()
        assertTrue("saturation $last outside $root", last.top >= root.top && last.bottom <= root.bottom)
    }
}
