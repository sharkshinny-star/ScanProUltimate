package com.example.scanpro.scanner

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.ui.REVIEW_MENU_REORDER_TAG
import com.example.scanpro.scanner.ui.REVIEW_NOTE_CHIP_TAG
import com.example.scanpro.scanner.ui.REVIEW_RETAKE_BACK_TAG
import com.example.scanpro.scanner.ui.REVIEW_RETAKE_BOTH_TAG
import com.example.scanpro.scanner.ui.REVIEW_RETAKE_FRONT_TAG
import com.example.scanpro.scanner.ui.REVIEW_UNDO_CHIP_MS
import com.example.scanpro.scanner.ui.REVIEW_UNDO_CHIP_TAG
import com.example.scanpro.scanner.ui.REVIEW_PAGE_AREA_TAG
import com.example.scanpro.scanner.ui.REVIEW_SAVE_BUTTON_TAG
import com.example.scanpro.scanner.ui.REVIEW_SIDE_BRIGHTNESS_TAG
import com.example.scanpro.scanner.ui.REVIEW_SIDE_CONTRAST_TAG
import com.example.scanpro.scanner.ui.ScanReviewScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The review's page area after the 2026-12-17 redesign, on the real screen (no OpenCV): the page gets at least 55 % of
 * the height on a 360 x 800 dp phone and 35 % on a 320 x 568 dp one; brightness and contrast sliders lie along the page's
 * edges in Filters and Adjust and are gone in Crop and Reorder; the dark notice box above the page is a small chip in the
 * top bar that opens the details; nothing is cut off at 200 % text or in Tamil; landscape keeps page left, tools right.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ScanReviewRedesignLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val adjustments = mutableStateMapOf<String, PageAdjustments>()
    private var retakes = 0
    private val sideRetakes = mutableListOf<Boolean>()
    private val filters = mutableStateMapOf<String, PageFilter>()
    private lateinit var firstPage: Uri

    private fun photo(name: String): Uri {
        val file = folder.newFile("$name.jpg")
        val bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    private fun show(pageCount: Int = 3, issues: Set<PageIssue> = emptySet(), folderName: String = "Work", waitForPage: Boolean = true, idSides: Boolean = false) {
        val pages = (0 until pageCount).map { photo("p$it") }
        firstPage = pages.first()
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ScanReviewScreen(
                    pages = remember { mutableStateListOf(*pages.toTypedArray()) },
                    quads = remember { mutableStateMapOf<String, CropQuad>().apply { pages.forEach { put(it.toString(), CropQuad.DEFAULT) } } },
                    filters = filters,
                    adjustments = adjustments,
                    quality = pages.associate { it.toString() to issues },
                    defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                    index = 0, processing = false, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {}, onRetake = { retakes++ },
                    onRetakeIdSide = if (idSides) ({ front -> sideRetakes += front }) else null,
                    name = "", onNameChange = {}, folder = folderName, folders = listOf("Work"), onFolderChange = {}
                )
            }
        }
        compose.waitForIdle()
        // The sliders (like the page) appear once the photo is decoded.
        if (waitForPage) compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(REVIEW_SIDE_BRIGHTNESS_TAG)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun openReorderFromMenu() {
        compose.onNode(hasContentDescription(app.getString(R.string.scan_review_more))).performClick()
        compose.waitForIdle()
        compose.onNode(hasTestTag(REVIEW_MENU_REORDER_TAG)).performClick()
        compose.waitForIdle()
    }

    private fun pageArea() = compose.onNode(hasTestTag(REVIEW_PAGE_AREA_TAG)).getUnclippedBoundsInRoot()
    private fun rootBounds() = compose.onRoot().getUnclippedBoundsInRoot()
    private fun tab(label: Int) = compose.onNode(hasText(app.getString(label), substring = true) and hasClickAction())
    private fun brightness() = compose.onNode(hasTestTag(REVIEW_SIDE_BRIGHTNESS_TAG))
    private fun contrast() = compose.onNode(hasTestTag(REVIEW_SIDE_CONTRAST_TAG))

    private fun share(): Float {
        val page = pageArea()
        val root = rootBounds()
        return (page.bottom - page.top).value / (root.bottom - root.top).value
    }

    private fun layoutOf(node: SemanticsNodeInteraction): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        return layouts.first()
    }

    private fun assertWhole(label: String, node: SemanticsNodeInteraction) {
        val l = layoutOf(node)
        assertFalse("\"$label\" cut short: ${l.lineCount} lines", (0 until l.lineCount).any { l.isLineEllipsized(it) } || l.hasVisualOverflow)
    }

    private fun assertSaveOnScreen() {
        val root = rootBounds()
        val save = compose.onNode(hasTestTag(REVIEW_SAVE_BUTTON_TAG)).getUnclippedBoundsInRoot()
        assertTrue("Save $save outside $root", save.top >= root.top && save.bottom <= root.bottom && save.left >= root.left && save.right <= root.right)
    }

    private fun shoot(name: String) {
        compose.onRoot().captureToImage().asAndroidBitmap().let { bitmap ->
            java.io.File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    // ---- the page's share of the height -------------------------------------------------------------------------

    @Test
    fun pageTakesAtLeast55PercentOfA360x800Phone() {
        show()
        val s = share()
        shoot("review_redesign_360x800")
        assertTrue("page share $s (page ${pageArea()})", s >= 0.55f)
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun pageTakesAtLeast35PercentOfA320x568Phone() {
        show()
        val s = share()
        shoot("review_redesign_320x568")
        assertTrue("page share $s (page ${pageArea()})", s >= 0.35f)
        assertSaveOnScreen()
    }

    // ---- the edge sliders -----------------------------------------------------------------------------------------

    @Test
    fun slidersLieAlongTheEdgesInFiltersAndAdjustWithA48dpTouchWidth() {
        show()
        // Filters is the tab the review opens on.
        listOf(brightness() to true, contrast() to false).forEach { (slider, onLeft) ->
            slider.assertExists()
            val b = slider.getUnclippedBoundsInRoot()
            assertTrue("touch width ${b.right - b.left}", b.right - b.left >= 47.5.dp)
            assertTrue("track height ${b.bottom - b.top}", b.bottom - b.top >= 100.dp)
            val page = pageArea()
            if (onLeft) assertTrue("left slider $b at the page's left edge $page", b.left <= page.left + 12.dp)
            else assertTrue("right slider $b at the page's right edge $page", b.right >= page.right - 12.dp)
            slider.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            slider.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "0"))
        }
        brightness().assert(hasContentDescription(app.getString(R.string.scan_review_side_brightness)))
        contrast().assert(hasContentDescription(app.getString(R.string.scan_review_side_contrast)))
        tab(R.string.scan_review_adjust).performClick()
        compose.waitForIdle()
        brightness().assertExists()
        contrast().assertExists()
        assertTrue(brightness().getUnclippedBoundsInRoot().let { it.right - it.left >= 47.5.dp })
    }

    @Test
    fun slidersAreGoneInCropAndReorder() {
        show()
        tab(R.string.doc_crop).performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasTestTag(REVIEW_SIDE_BRIGHTNESS_TAG)).assertCountEquals(0)
        compose.onAllNodes(hasTestTag(REVIEW_SIDE_CONTRAST_TAG)).assertCountEquals(0)
        openReorderFromMenu()
        compose.onAllNodes(hasTestTag(REVIEW_SIDE_BRIGHTNESS_TAG)).assertCountEquals(0)
        compose.onAllNodes(hasTestTag(REVIEW_SIDE_CONTRAST_TAG)).assertCountEquals(0)
        tab(R.string.doc_filters).performClick()
        compose.waitForIdle()
        brightness().assertExists()
    }

    @Test
    fun draggingTheEdgeSlidersChangesThePagesAdjustmentsAndDoubleTapResets() {
        show()
        val b = brightness().getUnclippedBoundsInRoot()
        val height = (b.bottom - b.top).value * app.resources.displayMetrics.density
        val x = 18f * app.resources.displayMetrics.density
        brightness().performTouchInput { swipe(Offset(x, height * 0.7f), Offset(x, height * 0.3f), 300) }
        compose.waitForIdle()
        val after = adjustments[firstPage.toString()]
        assertNotNull("a drag up sets this page's brightness", after)
        val moved = reviewSliders(after!!).first
        assertTrue("brightness $moved after dragging up", moved > 0)
        // The same state as the Adjust tab's own brightness row.
        tab(R.string.scan_review_adjust).performClick()
        compose.waitForIdle()
        compose.onNode(hasContentDescription(app.getString(R.string.doc_brightness)) and SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, moved.toString()))
        brightness().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, moved.toString()))
        // Double tap puts it back to the neutral value, and the page keeps no entry.
        // The Adjust tab's panel is taller, so the page and its sliders are shorter: aim by the track's present height.
        val now = brightness().getUnclippedBoundsInRoot()
        val mid = (now.bottom - now.top).value * app.resources.displayMetrics.density * 0.5f
        brightness().performTouchInput { doubleClick(Offset(x, mid)) }
        compose.waitForIdle()
        assertNull(adjustments[firstPage.toString()])
        brightness().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "0"))
    }

    @Test
    fun theContrastSliderIsTheContrastAndShowsThroughTalkBackActions() {
        show()
        contrast().performSemanticsAction(SemanticsActions.SetProgress) { it(20f) }
        compose.waitForIdle()
        assertEquals(20, reviewSliders(adjustments[firstPage.toString()]!!).second)
        val actions = contrast().fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }
        assertEquals(listOf(app.getString(R.string.scan_review_slider_increase), app.getString(R.string.scan_review_slider_decrease), app.getString(R.string.common_reset)), actions)
        // Increase moves by a step, Decrease back, Reset returns to 0; each is what a TalkBack menu entry runs.
        fun run(label: String) = runOnUi {
            contrast().fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == label }.action()
        }
        run(app.getString(R.string.scan_review_slider_increase))
        compose.waitForIdle()
        assertEquals(25, reviewSliders(adjustments[firstPage.toString()]!!).second)
        run(app.getString(R.string.scan_review_slider_decrease))
        compose.waitForIdle()
        assertEquals(20, reviewSliders(adjustments[firstPage.toString()]!!).second)
        run(app.getString(R.string.common_reset))
        compose.waitForIdle()
        assertNull(adjustments[firstPage.toString()])
    }

    private fun runOnUi(block: () -> Unit) = compose.runOnUiThread(block)

    // ---- the note chip --------------------------------------------------------------------------------------------

    @Test
    fun aNoteIsASmallChipInTheTopBarAndTheOldNoticeBoxIsGone() {
        show(issues = setOf(PageIssue.BLURRY))
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(REVIEW_NOTE_CHIP_TAG), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        val chip = compose.onNode(hasTestTag(REVIEW_NOTE_CHIP_TAG), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("chip ${chip.bottom - chip.top} high", chip.bottom - chip.top in 28.dp..40.dp)
        val page = pageArea()
        assertTrue("chip $chip sits in the top bar above the page $page", chip.bottom <= page.top)
        // No box with the sentence and its buttons over or above the page, until the chip is opened.
        compose.onAllNodesWithText(app.getString(R.string.scan_quality_blurry), substring = true).assertCountEquals(0)
        compose.onAllNodesWithText(app.getString(R.string.scan_quality_retake)).assertCountEquals(0)
        compose.onNodeWithText(app.getString(R.string.scan_quality_chip_blurry), useUnmergedTree = true).assertExists()
        shoot("review_redesign_chip")
        // The page is as big as without a note.
        assertTrue(share() >= 0.55f)
    }

    @Test
    fun theChipIsAPoliteLiveRegionThatOpensDetailsWithRetakeAndKeep() {
        show(issues = setOf(PageIssue.BLURRY))
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(REVIEW_NOTE_CHIP_TAG), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        val polite = compose.onAllNodes(
            SemanticsMatcher("polite live chip") {
                it.config.getOrNull(SemanticsProperties.LiveRegion) == androidx.compose.ui.semantics.LiveRegionMode.Polite &&
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { d -> d.contains(app.getString(R.string.scan_quality_blurry)) } == true
            },
            useUnmergedTree = true
        )
        assertTrue(polite.fetchSemanticsNodes().isNotEmpty())
        compose.onNode(hasTestTag(REVIEW_NOTE_CHIP_TAG), useUnmergedTree = true).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.getString(R.string.scan_quality_blurry), substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText(app.getString(R.string.scan_quality_retake)) and hasClickAction()).assertExists()
        compose.onNode(hasText(app.getString(R.string.scan_duplicate_keep)) and hasClickAction()).performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasTestTag(REVIEW_NOTE_CHIP_TAG), useUnmergedTree = true).assertCountEquals(0)
        // The strip still marks the page with a dot (its description says it may need a retake).
        compose.onAllNodes(hasContentDescription(app.getString(R.string.scan_quality_page_flagged, 1))).assertCountEquals(1)
    }

    // ---- large text, Tamil, landscape -----------------------------------------------------------------------------

    private fun assertNothingCutOff() {
        assertSaveOnScreen()
        // Tool tab labels, the Enhance chip's label and the visible filter names are whole.
        listOf(R.string.doc_crop, R.string.doc_filters, R.string.scan_review_adjust).forEach {
            assertWhole(app.getString(it), compose.onNode(hasText(app.getString(it)), useUnmergedTree = true))
        }
        assertWhole("Enhance", compose.onNode(hasText(app.getString(R.string.scan_review_enhance)), useUnmergedTree = true))
        PageFilter.entries.forEach { filter ->
            val nodes = compose.onAllNodes(hasText(app.getString(filter.labelRes)), useUnmergedTree = true)
            if (nodes.fetchSemanticsNodes().isNotEmpty()) assertWhole(app.getString(filter.labelRes), nodes[0])
        }
        // Name and Folder can be reached (the tools scroll) and sit fully on screen.
        val root = rootBounds()
        listOf(R.string.scan_review_name_label, R.string.scan_review_folder_label).forEach {
            val cell = compose.onNode(hasText(app.getString(it), substring = true) and hasClickAction())
            // Pinned in the save area at normal text; scrolled with the tools at large text.
            val before = cell.getUnclippedBoundsInRoot()
            if (before.bottom > root.bottom || before.top < root.top) cell.performScrollTo()
            val b = cell.getUnclippedBoundsInRoot()
            assertTrue("${app.getString(it)} $b on screen $root", b.top >= root.top && b.bottom <= root.bottom && b.left >= root.left && b.right <= root.right)
        }
    }

    @Test
    @Config(fontScale = 2.0f)
    fun nothingIsCutOffAt200PercentTextOn360x800() {
        show(issues = setOf(PageIssue.BLURRY))
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(REVIEW_NOTE_CHIP_TAG), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        val chip = compose.onNode(hasTestTag(REVIEW_NOTE_CHIP_TAG), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("chip ${chip.bottom - chip.top} high at 200 %", chip.bottom - chip.top <= 40.dp)
        assertTrue("page ${pageArea()} keeps its minimum", pageArea().let { it.bottom - it.top } >= 190.dp)
        shoot("review_redesign_text200")
        assertNothingCutOff()
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi", fontScale = 2.0f)
    fun nothingIsCutOffAt200PercentTextOnASmallPhone() {
        show()
        assertTrue("page ${pageArea()} keeps a usable height", pageArea().let { it.bottom - it.top } >= 120.dp)
        assertNothingCutOff()
    }

    @Test
    @Config(qualifiers = "ta-w360dp-h800dp-xxhdpi")
    fun nothingIsCutOffInTamil() {
        show(issues = setOf(PageIssue.BLURRY))
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(REVIEW_NOTE_CHIP_TAG), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        // The chip's label: not cut by an ellipsis, and inside the chip (Tamil glyphs make hasVisualOverflow report true
        // on a line that fits, so the width is checked instead).
        val label = compose.onNode(hasText(app.getString(R.string.scan_quality_chip_blurry)), useUnmergedTree = true)
        assertFalse(layoutOf(label).isLineEllipsized(0))
        val chip = compose.onNode(hasTestTag(REVIEW_NOTE_CHIP_TAG), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val text = label.getUnclippedBoundsInRoot()
        assertTrue("label $text inside chip $chip", text.left >= chip.left && text.right <= chip.right && text.top >= chip.top && text.bottom <= chip.bottom)
        assertTrue("page share ${share()}", share() >= 0.55f)
        shoot("review_redesign_tamil")
        assertNothingCutOff()
    }

    @Test
    @Config(qualifiers = "ta-w320dp-h568dp-xhdpi", fontScale = 2.0f)
    fun nothingIsCutOffInTamilAt200PercentOnASmallPhone() {
        show()
        assertNothingCutOff()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xxhdpi")
    fun landscapeKeepsPageLeftToolsRightWithTheSlidersOnThePage() {
        show()
        val page = pageArea()
        val tools = compose.onNode(hasTestTag(com.example.scanpro.scanner.ui.REVIEW_LANDSCAPE_TOOLS_TAG)).getUnclippedBoundsInRoot()
        assertTrue("page $page left of the tools $tools", page.right <= tools.left)
        assertTrue("page is wider than tall in landscape: $page", page.right - page.left > 250.dp)
        val b = brightness().getUnclippedBoundsInRoot()
        val c = contrast().getUnclippedBoundsInRoot()
        assertTrue("brightness $b on the page's left edge, contrast $c on its right", b.left <= page.left + 12.dp && c.right >= page.right - 12.dp)
        assertTrue(b.right - b.left >= 47.5.dp && c.right - c.left >= 47.5.dp)
        assertSaveOnScreen()
        shoot("review_redesign_landscape")
    }

    // ---- compact tools --------------------------------------------------------------------------------------------

    @Test
    fun filterTilesAreAbout72dpTallWithTheirNamesWholeAndEnhanceIsAChipBesideThem() {
        show()
        val tile = compose.onAllNodes(hasTestTag("filter_tile"), useUnmergedTree = true)[0].getUnclippedBoundsInRoot()
        assertTrue("tile ${tile.bottom - tile.top} high", (tile.bottom - tile.top) in 70.dp..74.dp)
        val enhance = compose.onNode(hasTestTag("review_enhance"), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("Enhance chip $enhance level with the tiles $tile", enhance.top >= tile.top - 2.dp && enhance.bottom <= tile.bottom + 2.dp && enhance.right <= tile.left)
        PageFilter.entries.forEach { f ->
            val nodes = compose.onAllNodes(hasText(app.getString(f.labelRes)), useUnmergedTree = true)
            if (nodes.fetchSemanticsNodes().isNotEmpty()) assertWhole(app.getString(f.labelRes), nodes[0])
        }
    }

    @Test
    fun nameAndFolderShareOneLine() {
        show()
        val name = compose.onNode(hasText(app.getString(R.string.scan_review_name_label), substring = true) and hasClickAction()).getUnclippedBoundsInRoot()
        val folderCell = compose.onNode(hasText(app.getString(R.string.scan_review_folder_label), substring = true) and hasClickAction()).getUnclippedBoundsInRoot()
        assertEquals(name.top, folderCell.top)
        assertTrue(name.right <= folderCell.left)
    }

    // ---- the slider's arithmetic ----------------------------------------------------------------------------------

    @Test
    fun theSliderMapsItsTrackToTheAdjustTabsRangeWithZeroInTheMiddle() {
        assertEquals(50, com.example.scanpro.scanner.ui.sideSliderValue(100f, 100f, 300f))
        assertEquals(-50, com.example.scanpro.scanner.ui.sideSliderValue(300f, 100f, 300f))
        assertEquals(0, com.example.scanpro.scanner.ui.sideSliderValue(200f, 100f, 300f))
        // Past either end it stays in range.
        assertEquals(50, com.example.scanpro.scanner.ui.sideSliderValue(-40f, 100f, 300f))
        assertEquals(-50, com.example.scanpro.scanner.ui.sideSliderValue(900f, 100f, 300f))
        assertEquals("+12", com.example.scanpro.scanner.ui.sideSliderText(12))
        assertEquals("-7", com.example.scanpro.scanner.ui.sideSliderText(-7))
        assertEquals("0", com.example.scanpro.scanner.ui.sideSliderText(0))
        assertEquals(REVIEW_SLIDER_MAX, 50)
        assertEquals(REVIEW_SLIDER_MIN, -50)
    }

    @Test
    fun theChipNamesTheOneIssueOrSaysNeedsALook() {
        val label = { issues: Set<PageIssue>, dup: Boolean -> com.example.scanpro.scanner.ui.reviewNoteChipLabelRes(issues, dup) }
        assertEquals(R.string.scan_quality_chip_blurry, label(setOf(PageIssue.BLURRY), false))
        assertEquals(R.string.scan_quality_chip_several, label(setOf(PageIssue.BLURRY, PageIssue.DARK), false))
        assertEquals(R.string.scan_quality_chip_several, label(setOf(PageIssue.GLARE), true))
        assertEquals(R.string.scan_duplicate_chip, label(emptySet(), true))
    }

    // ---- W2-A: Undo chip, Reorder in the menu, Retake front / back --------------------------------------------------

    private fun undoChip() = compose.onAllNodes(hasTestTag(REVIEW_UNDO_CHIP_TAG), useUnmergedTree = true)

    private fun changeTheLook() {
        val tile = compose.onAllNodes(hasTestTag("filter_tile"), useUnmergedTree = true)[1]
        tile.performClick()
        compose.waitForIdle()
    }

    private fun assertChipBounded() {
        undoChip().assertCountEquals(1)
        val chip = compose.onNode(hasTestTag(REVIEW_UNDO_CHIP_TAG), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val root = rootBounds()
        val page = pageArea()
        assertEquals("chip height", 48.dp.value, (chip.bottom - chip.top).value, 0.5f)
        assertTrue("chip ${chip.right - chip.left} wide", chip.right - chip.left in 88.dp..200.dp)
        assertTrue("chip $chip on screen $root", chip.left >= root.left && chip.right <= root.right && chip.top >= root.top && chip.bottom <= root.bottom)
        // At the foot of the page, above the tool tabs and never over the filter tiles.
        assertTrue("chip $chip inside the page area $page", chip.left >= page.left && chip.bottom <= page.bottom && chip.top >= page.top)
        // Not over the "Original" chip that sits at the page's other corner.
        compose.onAllNodes(hasContentDescription(app.getString(R.string.img_tool_original)) and hasClickAction()).fetchSemanticsNodes().takeIf { it.isNotEmpty() }?.let {
            val original = compose.onNode(hasContentDescription(app.getString(R.string.img_tool_original)) and hasClickAction()).getUnclippedBoundsInRoot()
            val apart = chip.right <= original.left || chip.left >= original.right || chip.bottom <= original.top || chip.top >= original.bottom
            assertTrue("chip $chip overlaps the Original chip $original", apart)
        }
        val tabs = tab(R.string.doc_crop).getUnclippedBoundsInRoot()
        assertTrue("chip $chip above the tabs $tabs", chip.bottom <= tabs.top)
        compose.onAllNodes(hasTestTag("filter_tile"), useUnmergedTree = true).fetchSemanticsNodes().indices.forEach { i ->
            val tile = compose.onAllNodes(hasTestTag("filter_tile"), useUnmergedTree = true)[i].getUnclippedBoundsInRoot()
            assertTrue("chip $chip over filter tile $tile", chip.bottom <= tile.top || chip.top >= tile.bottom)
        }
    }

    @Test
    fun noUndoChipUntilThePageChanges() {
        show()
        undoChip().assertCountEquals(0)
    }

    @Test
    fun aChangeShowsABoundedUndoChipThatTakesItBackAndGoesAfterFiveSeconds() {
        show()
        compose.mainClock.autoAdvance = true
        changeTheLook()
        assertNotNull(filters[firstPage.toString()])
        assertChipBounded()
        shoot("review_undo_chip_360x800")
        // A polite live region, spoken as "Undo last change".
        val chipNode = compose.onNode(hasTestTag(REVIEW_UNDO_CHIP_TAG), useUnmergedTree = true).fetchSemanticsNode()
        assertEquals(LiveRegionMode.Polite, chipNode.config[SemanticsProperties.LiveRegion])
        assertEquals(app.getString(R.string.ux3_review_undo_chip_cd), chipNode.config[SemanticsProperties.ContentDescription].first())
        // One tap takes the change back, and the chip goes.
        compose.onNode(hasTestTag(REVIEW_UNDO_CHIP_TAG), useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertNull(filters[firstPage.toString()])
        compose.mainClock.advanceTimeBy(500)
        undoChip().assertCountEquals(0)
    }

    @Test
    fun theUndoChipGoesAfterFiveSecondsOfNoChange() {
        show()
        changeTheLook()
        undoChip().assertCountEquals(1)
        compose.mainClock.advanceTimeBy(REVIEW_UNDO_CHIP_MS - 1_000)
        undoChip().assertCountEquals(1)
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        undoChip().assertCountEquals(0)
        // The change itself stays.
        assertNotNull(filters[firstPage.toString()])
    }

    @Test
    fun aRunOfChangesIsOneUndoBackToWhereTheRunBegan() {
        show()
        changeTheLook()
        val first = filters[firstPage.toString()]
        compose.onAllNodes(hasTestTag("filter_tile"), useUnmergedTree = true)[2].performClick()
        compose.waitForIdle()
        assertNotEquals(first, filters[firstPage.toString()])
        compose.onNode(hasTestTag(REVIEW_UNDO_CHIP_TAG), useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertNull(filters[firstPage.toString()])
    }

    @Test
    @Config(fontScale = 2.0f)
    fun theUndoChipStaysBoundedAt200PercentText() {
        show()
        changeTheLook()
        assertChipBounded()
        shoot("review_undo_chip_text200")
    }

    @Test
    @Config(qualifiers = "ta-w320dp-h568dp-xhdpi", fontScale = 2.0f)
    fun theUndoChipStaysBoundedInTamilAt200PercentOnASmallPhone() {
        show()
        changeTheLook()
        assertChipBounded()
    }

    @Test
    fun theToolTabsAreAlwaysCropFiltersAdjustAndReorderIsInTheMenu() {
        show(pageCount = 3)
        listOf(R.string.doc_crop, R.string.doc_filters, R.string.scan_review_adjust).forEach { tab(it).assertExists() }
        // Reorder is no tab (not a clickable tab with that label before the menu is opened).
        assertEquals(0, compose.onAllNodes(hasText(app.getString(R.string.scan_review_reorder)) and hasClickAction()).fetchSemanticsNodes().size)
        compose.onNode(hasContentDescription(app.getString(R.string.scan_review_more))).performClick()
        compose.waitForIdle()
        compose.onNode(hasTestTag(REVIEW_MENU_REORDER_TAG)).assertExists()
        compose.onNode(hasText(app.getString(R.string.ux3_review_reorder_pages))).assertExists()
        compose.onNode(hasTestTag(REVIEW_MENU_REORDER_TAG)).performClick()
        compose.waitForIdle()
        // The old panel: a "move earlier / later" pair per page, still there for long scans.
        assertTrue(compose.onAllNodes(hasContentDescription(app.getString(R.string.scan_review_move_later))).fetchSemanticsNodes().isNotEmpty())
        listOf(R.string.doc_crop, R.string.doc_filters, R.string.scan_review_adjust).forEach { tab(it).assertExists() }
        shoot("review_reorder_panel_from_menu")
    }

    @Test
    fun aSinglePageHasNoReorderInTheMenu() {
        show(pageCount = 1)
        compose.onNode(hasContentDescription(app.getString(R.string.scan_review_more))).performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasTestTag(REVIEW_MENU_REORDER_TAG)).assertCountEquals(0)
    }

    @Test
    fun aComposedIdPageOffersRetakeFrontBackOrBoth() {
        show(pageCount = 1, idSides = true)
        val retake = compose.onNode(hasContentDescription(app.getString(R.string.scan_review_retake_page)))
        retake.performClick()
        compose.waitForIdle()
        compose.onNode(hasTestTag(REVIEW_RETAKE_FRONT_TAG)).performClick()
        compose.waitForIdle()
        retake.performClick()
        compose.waitForIdle()
        compose.onNode(hasTestTag(REVIEW_RETAKE_BACK_TAG)).performClick()
        compose.waitForIdle()
        retake.performClick()
        compose.waitForIdle()
        compose.onNode(hasTestTag(REVIEW_RETAKE_BOTH_TAG)).performClick()
        compose.waitForIdle()
        assertEquals(listOf(true, false), sideRetakes)
        assertEquals(1, retakes)
    }

    @Test
    fun anOrdinaryPageRetakesAtOnce() {
        show(pageCount = 1)
        compose.onNode(hasContentDescription(app.getString(R.string.scan_review_retake_page))).performClick()
        compose.waitForIdle()
        assertEquals(1, retakes)
        compose.onAllNodes(hasTestTag(REVIEW_RETAKE_FRONT_TAG)).assertCountEquals(0)
    }
}
