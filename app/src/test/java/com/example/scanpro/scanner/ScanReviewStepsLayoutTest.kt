package com.example.scanpro.scanner

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.ui.REVIEW_ACTION_CROP_TAG
import com.example.scanpro.scanner.ui.REVIEW_ACTION_DELETE_TAG
import com.example.scanpro.scanner.ui.REVIEW_ACTION_FILTERS_TAG
import com.example.scanpro.scanner.ui.REVIEW_ACTION_RETAKE_TAG
import com.example.scanpro.scanner.ui.REVIEW_ACTION_ROTATE_TAG
import com.example.scanpro.scanner.ui.REVIEW_ACTION_ROW_TAG
import com.example.scanpro.scanner.ui.REVIEW_EDITOR_CANCEL_TAG
import com.example.scanpro.scanner.ui.REVIEW_MESSAGE_TAG
import com.example.scanpro.scanner.ui.REVIEW_NEXT_BUTTON_TAG
import com.example.scanpro.scanner.ui.REVIEW_SCOPE_THIS_TAG
import com.example.scanpro.scanner.ui.REVIEW_EDITOR_APPLY_ALL_TAG
import androidx.compose.ui.test.assert
import com.example.scanpro.scanner.ui.REVIEW_PAGE_AREA_TAG
import com.example.scanpro.scanner.ui.REVIEW_PANEL_DONE_TAG
import com.example.scanpro.scanner.ui.REVIEW_SAVE_BUTTON_TAG
import com.example.scanpro.scanner.ui.REVIEW_SAVE_FORMAT_TAG
import com.example.scanpro.scanner.ui.REVIEW_SAVE_PAGER_TAG
import com.example.scanpro.scanner.ui.REVIEW_SAVE_SUMMARY_TAG
import com.example.scanpro.scanner.ui.REVIEW_SAVE_STEP_TAG
import com.example.scanpro.scanner.ui.REVIEW_SIDE_BRIGHTNESS_TAG
import com.example.scanpro.scanner.ui.REVIEW_SIDE_CONTRAST_TAG
import com.example.scanpro.scanner.ui.ReviewSavePager
import com.example.scanpro.scanner.ui.ScanReviewScreen
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * The review in three steps (owner, 2026-12-18), on the real screen with no OpenCV: the main review (a big page, its strip,
 * Crop, Filters, Rotate, Delete, Retake, Next), the Filters editor (sliders at the page's sides, the strip, Apply to all
 * pages, Cancel and Done) and the Save step (name, folder, format, Save). Crop is its own screen too. Sizes at 360 dp wide,
 * also at 200 % text: nothing overlaps, nothing is cut off.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ScanReviewStepsLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val adjustments = mutableStateMapOf<String, PageAdjustments>()
    private val filters = mutableStateMapOf<String, PageFilter>()
    private var saved = 0
    private var saveAsImages by mutableStateOf(false)
    private var defaultFilterSet: PageFilter? = null
    private var notice by mutableStateOf<String?>(null)
    private var processing by mutableStateOf(false)

    private fun photo(name: String): Uri {
        val file = folder.newFile("$name.jpg")
        val bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    private fun show(pageCount: Int = 3, defaultFilter: PageFilter = PageFilter.ORIGINAL) {
        val pages = (0 until pageCount).map { photo("p$it") }
        compose.setContent { content(pages, defaultFilter) }
        compose.waitForIdle()
    }

    @androidx.compose.runtime.Composable
    private fun content(pages: List<Uri>, defaultFilter: PageFilter) {
        ScanProTheme(themeMode = ThemeMode.LIGHT) {
            ScanReviewScreen(
                pages = remember { mutableStateListOf(*pages.toTypedArray()) },
                quads = remember { mutableStateMapOf<String, CropQuad>().apply { pages.forEach { put(it.toString(), CropQuad.DEFAULT) } } },
                filters = filters,
                adjustments = adjustments,
                defaultFilter = defaultFilter, onDefaultFilterChange = { defaultFilterSet = it },
                index = 0, processing = processing, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = { saved++ }, onRetake = {},
                name = "", onNameChange = {}, folder = "Work", folders = listOf("Work"), onFolderChange = {},
                saveAsImages = saveAsImages, onSaveAsImagesChange = { saveAsImages = it },
                notice = notice, onNoticeShown = { notice = null }
            )
        }
    }

    private fun bounds(tag: String) = compose.onNode(hasTestTag(tag)).getUnclippedBoundsInRoot()
    private fun exists(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
    private fun key(i: Int = 0) = filters.keys.firstOrNull() ?: adjustments.keys.firstOrNull()

    private fun overlap(a: DpRect, b: DpRect) = a.left < b.right - 0.5.dp && b.left < a.right - 0.5.dp && a.top < b.bottom - 0.5.dp && b.top < a.bottom - 0.5.dp

    private fun dragBrightnessUp() {
        compose.onNode(hasTestTag(REVIEW_SIDE_BRIGHTNESS_TAG)).performTouchInput {
            swipe(Offset(centerX, height * 0.75f), Offset(centerX, height * 0.3f), 300)
        }
        compose.waitForIdle()
    }

    // ---- the main review ------------------------------------------------------------------------------------------

    @Test
    fun theMainReviewHasOnlyThePageItsStripOneRowOfActionsTheSummaryLineAndSave() {
        show()
        compose.waitForReviewPage()
        // Nothing of the editor or the save step: no sliders, no filter names, no Name, Folder or Save.
        assertFalse(exists(REVIEW_SIDE_BRIGHTNESS_TAG)); assertFalse(exists(REVIEW_SIDE_CONTRAST_TAG))
        compose.onAllNodes(hasText(app.getString(PageFilter.BW.labelRes))).assertCountEquals(0)
        compose.onAllNodes(hasText(app.getString(R.string.scan_review_name_label), substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasText(app.getString(R.string.scan_review_folder_label), substring = true)).assertCountEquals(0)
        // Owner, 2026-12-19: the main button is Save (four taps from the shutter to a saved file), and the line above it
        // says what will be saved: name · folder · format.
        assertTrue(exists(REVIEW_SAVE_BUTTON_TAG))
        compose.onNode(hasTestTag(REVIEW_NEXT_BUTTON_TAG)).assert(
            hasText(listOf(app.getString(R.string.scan_review_name_auto), "Work", app.getString(R.string.scan_save_format_pdf)).joinToString(" · "))
        )
        listOf(REVIEW_ACTION_CROP_TAG, REVIEW_ACTION_FILTERS_TAG, REVIEW_ACTION_ROTATE_TAG, REVIEW_ACTION_DELETE_TAG, REVIEW_ACTION_RETAKE_TAG, REVIEW_NEXT_BUTTON_TAG)
            .forEach { assertTrue("$it missing", exists(it)) }
    }

    @Test
    fun theActionsAreOneBoundedRowWithNoOverlapAndThePageGetsTheRestOfTheHeight() {
        show()
        compose.waitForReviewPage()
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val row = bounds(REVIEW_ACTION_ROW_TAG)
        val tags = listOf(REVIEW_ACTION_CROP_TAG, REVIEW_ACTION_FILTERS_TAG, REVIEW_ACTION_ROTATE_TAG, REVIEW_ACTION_DELETE_TAG, REVIEW_ACTION_RETAKE_TAG)
        val boxes = tags.map { bounds(it) }
        boxes.forEach { b ->
            assertTrue("action $b inside the row $row", b.left >= row.left && b.right <= row.right + 0.5.dp && b.top >= row.top - 0.5.dp && b.bottom <= row.bottom + 0.5.dp)
            assertTrue("action $b is a 48 dp target", b.right - b.left >= 48.dp && b.bottom - b.top >= 48.dp)
        }
        for (i in boxes.indices) for (j in i + 1 until boxes.size) assertFalse("${tags[i]} overlaps ${tags[j]}", overlap(boxes[i], boxes[j]))
        val page = bounds(REVIEW_PAGE_AREA_TAG)
        assertTrue("page $page is at least 58 % of the screen height", (page.bottom - page.top) / (root.bottom - root.top) >= 0.58f)
        assertFalse("the page does not overlap the actions", overlap(page, row))
        assertTrue("Next on screen", bounds(REVIEW_NEXT_BUTTON_TAG).bottom <= root.bottom)
    }

    @Test
    @Config(fontScale = 2.0f)
    fun atTwoTimesTextTheActionLabelsAreWholeAndTheActionsDoNotOverlap() {
        show()
        compose.waitForReviewPage()
        val tags = listOf(REVIEW_ACTION_CROP_TAG, REVIEW_ACTION_FILTERS_TAG, REVIEW_ACTION_ROTATE_TAG, REVIEW_ACTION_DELETE_TAG, REVIEW_ACTION_RETAKE_TAG)
        val boxes = tags.map { bounds(it) }
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        boxes.forEach { assertTrue("$it inside the screen", it.left >= root.left && it.right <= root.right) }
        for (i in boxes.indices) for (j in i + 1 until boxes.size) assertFalse("${tags[i]} overlaps ${tags[j]}", overlap(boxes[i], boxes[j]))
        listOf(R.string.doc_crop, R.string.doc_filters, R.string.scan_review_rotate, R.string.scan_review_action_delete, R.string.scan_review_action_retake).forEach { res ->
            val node = compose.onNode(hasText(app.getString(res)), useUnmergedTree = true)
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            val l = layouts.first()
            assertTrue("\"${app.getString(res)}\" is one whole line", l.lineCount == 1 && !l.isLineEllipsized(0))
        }
        assertTrue(exists(REVIEW_NEXT_BUTTON_TAG))
    }

    // ---- Crop and Filters, each its own screen --------------------------------------------------------------------

    @Test
    fun cropIsItsOwnScreenWithDoneAndNoStripActionsOrNext() {
        show()
        compose.waitForReviewPage()
        compose.onNode(hasTestTag(REVIEW_ACTION_CROP_TAG)).performClick()
        compose.waitForIdle()
        assertTrue(exists(REVIEW_PANEL_DONE_TAG))
        assertFalse(exists(REVIEW_ACTION_ROW_TAG)); assertFalse(exists(REVIEW_NEXT_BUTTON_TAG)); assertFalse(exists(REVIEW_SIDE_BRIGHTNESS_TAG))
        compose.onNode(hasTestTag(REVIEW_PANEL_DONE_TAG)).performClick()
        compose.waitForIdle()
        assertTrue(exists(REVIEW_ACTION_ROW_TAG) && exists(REVIEW_NEXT_BUTTON_TAG))
    }

    @Test
    fun filtersOpensAFullScreenEditorWithSlidersStripAndDoneAndNoNextOrActions() {
        show()
        compose.openReviewEditor()
        assertTrue(exists(REVIEW_SIDE_BRIGHTNESS_TAG) && exists(REVIEW_SIDE_CONTRAST_TAG))
        // The strip is a row that scrolls: its first tiles are there.
        assertTrue("filter tiles", compose.onAllNodes(hasTestTag("filter_tile"), useUnmergedTree = true).fetchSemanticsNodes().size >= 3)
        assertFalse(exists(REVIEW_ACTION_ROW_TAG)); assertFalse(exists(REVIEW_NEXT_BUTTON_TAG))
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val page = bounds(REVIEW_PAGE_AREA_TAG)
        assertTrue("the editor's page is at least half the height: $page", (page.bottom - page.top) / (root.bottom - root.top) >= 0.5f)
    }

    // ---- the sliders ----------------------------------------------------------------------------------------------

    @Test
    fun draggingTheBrightnessSliderOnOriginalChangesTheStateThePreviewReads() {
        show()
        compose.openReviewEditor()
        assertTrue("Original, untouched", adjustments.isEmpty())
        dragBrightnessUp()
        val a = adjustments.values.single()
        assertTrue("brightness ${a.brightness} went up", a.brightness > 0.2f)
        // The picture on screen is toned at once from that state.
        assertNotNull(com.example.scanpro.scanner.ui.reviewLiveToneCurve(PageAdjustments.DEFAULT, a))
    }

    @Test
    fun draggingTheContrastSliderChangesContrastOnAFilterToo() {
        filters.clear()
        show(defaultFilter = PageFilter.AUTO)
        compose.openReviewEditor()
        compose.onNode(hasTestTag(REVIEW_SIDE_CONTRAST_TAG)).performTouchInput {
            swipe(Offset(centerX, height * 0.7f), Offset(centerX, height * 0.3f), 300)
        }
        compose.waitForIdle()
        assertTrue(adjustments.values.single().contrast > 1.1f)
    }

    // ---- Cancel, Done and Back ------------------------------------------------------------------------------------

    @Test
    fun cancelPutsBackEveryPagesLookAndDoneKeepsIt() {
        show()
        compose.openReviewEditor()
        dragBrightnessUp()
        compose.onAllNodes(hasTestTag("filter_tile"), useUnmergedTree = true)[2].performClick()
        compose.waitForIdle()
        assertEquals(1, adjustments.size); assertEquals(1, filters.size)
        compose.onNode(hasTestTag(REVIEW_EDITOR_CANCEL_TAG)).performClick()
        compose.waitForIdle()
        assertTrue("adjustments back to none: $adjustments", adjustments.isEmpty())
        assertTrue("filter back to none: $filters", filters.isEmpty())
        assertTrue("back on the main review", exists(REVIEW_NEXT_BUTTON_TAG))
        // The message with Undo floats over the page: a tool under it would do nothing while it is up.
        val message = bounds(REVIEW_MESSAGE_TAG)
        assertTrue("the message is up: $message", message.bottom - message.top >= 40.dp)
        for (tag in listOf(REVIEW_ACTION_CROP_TAG, REVIEW_ACTION_FILTERS_TAG, REVIEW_ACTION_ROTATE_TAG)) {
            assertTrue("$tag is under the message: $message, ${bounds(tag)}", message.bottom <= bounds(tag).top + 0.5.dp)
        }
        // Done keeps.
        compose.openReviewEditor()
        dragBrightnessUp()
        compose.closeReviewEditor()
        assertEquals(1, adjustments.size)
        assertTrue(exists(REVIEW_NEXT_BUTTON_TAG))
    }

    @Test
    fun allPagesCopiesTheLookStaysThereAndLaterChangesFollow() {
        show()
        compose.openReviewEditor()
        dragBrightnessUp()
        // 2026-12-19: "This page | All pages" is always there (it was a button that came and went), with This page chosen.
        assertTrue(exists(REVIEW_SCOPE_THIS_TAG))
        assertEquals(1, adjustments.size)
        compose.onNode(hasTestTag(REVIEW_EDITOR_APPLY_ALL_TAG)).performClick()
        compose.waitForIdle()
        assertEquals(3, adjustments.size)
        assertEquals(1, adjustments.values.distinct().size)
        // It says what happened and offers Undo.
        compose.onNode(hasText(app.getString(R.string.scan_review_applied_all, 3))).assertExists()
        assertTrue("the control stays", exists(REVIEW_EDITOR_APPLY_ALL_TAG))
        // With All pages chosen a later change goes to every page too.
        compose.onAllNodes(hasTestTag("filter_tile"), useUnmergedTree = true)[2].performClick()
        compose.waitForIdle()
        assertEquals(3, filters.size)
        assertEquals(1, filters.values.distinct().size)
        assertEquals(filters.values.first(), defaultFilterSet)
        // Both halves are full touch targets inside the screen, side by side.
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val one = bounds(REVIEW_SCOPE_THIS_TAG); val all = bounds(REVIEW_EDITOR_APPLY_ALL_TAG)
        assertTrue("$one $all", one.bottom - one.top >= 48.dp && all.bottom - all.top >= 48.dp && one.right <= all.left + 0.5.dp && all.right <= root.right && one.left >= root.left)
    }

    @Test
    fun undoOnTheAppliedMessagePutsTheOtherPagesBack() {
        show()
        compose.openReviewEditor()
        dragBrightnessUp()
        compose.onNode(hasTestTag(REVIEW_EDITOR_APPLY_ALL_TAG)).performClick()
        compose.waitForIdle()
        assertEquals(3, adjustments.size)
        compose.onNode(hasText(app.getString(R.string.common_undo)) and hasClickAction()).performClick()
        compose.waitForIdle()
        assertEquals("only the page that was edited keeps its look", 1, adjustments.size)
    }

    // ---- what the review itself is told --------------------------------------------------------------------------

    /** A failed "Images (JPG)" save says so on the review: the whole text, inside the screen and clear of Save. */
    private fun assertNoticeShownClearOfSave() {
        val text = app.getString(R.string.scan_save_images_failed)
        // Set while the save still runs: it waits for the save to stop, which would otherwise take it down.
        processing = true
        notice = text
        compose.waitForIdle()
        compose.onAllNodes(hasText(text)).assertCountEquals(0)
        processing = false
        compose.waitForIdle()
        compose.onNode(hasText(text)).assertExists()
        assertNull("told once", notice)
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val message = bounds(REVIEW_MESSAGE_TAG)
        assertTrue("message $message inside $root", message.left >= root.left && message.right <= root.right && message.top >= root.top && message.bottom <= root.bottom)
        assertTrue("the message is up: $message", message.bottom - message.top >= 40.dp)
        val save = bounds(REVIEW_SAVE_BUTTON_TAG)
        assertFalse("message $message covers Save $save", overlap(message, save))
        // The same text again (Save tapped again, the same folder) is told again.
        notice = text
        compose.waitForIdle()
        compose.onNode(hasText(text)).assertExists()
        assertNull(notice)
    }

    @Test
    fun aNoticeShowsOnTheMainReviewClearOfSave() {
        show()
        compose.waitForReviewPage()
        assertNoticeShownClearOfSave()
    }

    @Test
    @Config(fontScale = 2.0f)
    fun aNoticeShowsOnTheMainReviewClearOfSaveAtTwoTimesText() {
        show()
        compose.waitForReviewPage()
        assertNoticeShownClearOfSave()
    }

    @Test
    fun aNoticeShowsOnTheSaveStepClearOfSave() {
        show()
        compose.waitForReviewPage()
        compose.openReviewSaveStep()
        assertNoticeShownClearOfSave()
    }

    @Test
    @Config(fontScale = 2.0f)
    fun aNoticeShowsOnTheSaveStepClearOfSaveAtTwoTimesText() {
        show()
        compose.waitForReviewPage()
        compose.openReviewSaveStep()
        assertNoticeShownClearOfSave()
    }

    // ---- the Save step --------------------------------------------------------------------------------------------

    @Test
    fun nextOpensTheSaveStepWithNameFolderFormatAndSave() {
        show()
        compose.waitForReviewPage()
        compose.openReviewSaveStep()
        assertTrue(exists(REVIEW_SAVE_STEP_TAG))
        compose.onNode(hasTestTag(com.example.scanpro.scanner.ui.REVIEW_NAME_FIELD_TAG)).assertExists()
        compose.onNode(hasText(app.getString(R.string.scan_review_folder_label), substring = true) and hasClickAction()).assertExists()
        // S7: the Save step shows a pager of the final pages and "3 pages · about …"; the dead Format cell is gone.
        assertTrue(exists(REVIEW_SAVE_PAGER_TAG))
        compose.onNode(hasTestTag(REVIEW_SAVE_SUMMARY_TAG)).assertExists()
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val save = bounds(REVIEW_SAVE_BUTTON_TAG)
        assertTrue("Save $save on screen $root", save.bottom <= root.bottom && save.right <= root.right && save.left >= root.left)
        assertFalse(exists(REVIEW_ACTION_ROW_TAG))
        compose.onNode(hasTestTag(REVIEW_SAVE_BUTTON_TAG)).performClick()
        assertEquals(1, saved)
    }

    @Test
    @Config(fontScale = 2.0f)
    fun theSaveStepIsReachableAtTwoTimesText() {
        show()
        compose.waitForReviewPage()
        compose.openReviewSaveStep()
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val save = bounds(REVIEW_SAVE_BUTTON_TAG)
        assertTrue("Save $save on screen $root", save.bottom <= root.bottom && save.right <= root.right)
        listOf(com.example.scanpro.scanner.ui.REVIEW_NAME_FIELD_TAG, com.example.scanpro.scanner.ui.REVIEW_FOLDER_CELL_TAG).forEach {
            val cell = compose.onNode(hasTestTag(it))
            val b = cell.getUnclippedBoundsInRoot()
            assertTrue("$it $b inside $root", b.left >= root.left && b.right <= root.right)
        }
    }

    private fun assertSaveStepFits() {
        show()
        compose.waitForReviewPage()
        compose.openReviewSaveStep()
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val save = bounds(REVIEW_SAVE_BUTTON_TAG)
        assertTrue("Save $save on screen $root", save.bottom <= root.bottom && save.right <= root.right && save.left >= root.left)
        val pager = bounds(REVIEW_SAVE_PAGER_TAG)
        assertTrue("pager $pager inside $root", pager.left >= root.left && pager.right <= root.right && (pager.bottom - pager.top) <= 250.dp)
        val summary = bounds(REVIEW_SAVE_SUMMARY_TAG)
        assertTrue("summary $summary inside $root", summary.left >= root.left && summary.right <= root.right)
        assertFalse("pager and summary must not overlap", overlap(pager, summary))
    }

    /** The format cards: PDF first and chosen, each with its one-line example, inside the screen, Save still reachable. */
    private fun assertFormatCardsFit() {
        show()
        compose.waitForReviewPage()
        compose.openReviewSaveStep()
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val cards = compose.onNode(hasTestTag(REVIEW_SAVE_FORMAT_TAG)).performScrollTo().getUnclippedBoundsInRoot()
        assertTrue("cards $cards inside $root", cards.left >= root.left && cards.right <= root.right)
        listOf(R.string.scan_save_format_pdf_example, R.string.scan_save_format_jpg_example).forEach {
            compose.onNode(hasText(app.getString(it))).assertExists()
        }
        assertFalse("PDF is the default", saveAsImages)
        compose.onNode(hasText(app.getString(R.string.scan_save_format_jpg), substring = true)).performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(saveAsImages)
        val save = bounds(REVIEW_SAVE_BUTTON_TAG)
        assertTrue("Save $save on screen $root", save.bottom <= root.bottom && save.right <= root.right)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xxhdpi")
    fun theFormatCardsFitA360By640PhoneAtNormalText() = assertFormatCardsFit()

    @Test
    @Config(qualifiers = "w360dp-h640dp-xxhdpi", fontScale = 2.0f)
    fun theFormatCardsFitA360By640PhoneAtTwoTimesText() = assertFormatCardsFit()

    @Test
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2.0f)
    fun theFormatCardsFitInTamilAtTwoTimesText() = assertFormatCardsFit()

    @Test
    @Config(qualifiers = "w360dp-h640dp-xxhdpi")
    fun theSaveStepFitsA360By640PhoneAtNormalText() = assertSaveStepFits()

    @Test
    @Config(qualifiers = "w360dp-h640dp-xxhdpi", fontScale = 2.0f)
    fun theSaveStepFitsA360By640PhoneAtTwoTimesText() = assertSaveStepFits()

    @Test
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2.0f)
    fun theSaveStepFitsInTamilAtTwoTimesText() = assertSaveStepFits()

    @Test
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi")
    fun theSaveStepFitsInTamilAtNormalText() = assertSaveStepFits()

    @Test
    fun theSaveStepGoesBackToTheMainReviewWithEditsKept() {
        show()
        compose.openReviewEditor()
        dragBrightnessUp()
        compose.closeReviewEditor()
        compose.openReviewSaveStep()
        compose.onNode(hasContentDescriptionOf(R.string.common_back)).performClick()
        compose.waitForIdle()
        assertTrue(exists(REVIEW_NEXT_BUTTON_TAG))
        assertEquals(1, adjustments.size)
    }

    private fun hasContentDescriptionOf(res: Int) = androidx.compose.ui.test.hasContentDescription(app.getString(res))

    // ---- process death --------------------------------------------------------------------------------------------

    @Test
    fun theStepAndTheEditsComeBackAfterTheProcessIsRestored() {
        val tester = StateRestorationTester(compose)
        val pages = (0 until 2).map { photo("r$it") }
        tester.setContent { content(pages, PageFilter.ORIGINAL) }
        compose.openReviewEditor()
        dragBrightnessUp()
        tester.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        // The restored screen decodes its photo again on the shared background pool, and the sliders only appear once it has;
        // a busy full suite can take longer than a quiet single run, so wait for them rather than assert at once.
        compose.waitUntil(10_000) { exists(REVIEW_SIDE_BRIGHTNESS_TAG) }
        assertTrue("still in the editor", exists(REVIEW_SIDE_BRIGHTNESS_TAG))
        assertEquals(1, adjustments.size)
    }

    @Test
    fun saveStepRendersOnePageAtATimeAndDropsThePagesSwipedPast() {
        val pages = (0 until 6).map { photo("p$it") }
        val picture = Bitmap.createBitmap(30, 40, Bitmap.Config.ARGB_8888)
        val started = CopyOnWriteArrayList<String>()
        val running = AtomicInteger()
        val most = AtomicInteger()
        val release = CountDownLatch(1)
        try {
            compose.setContent {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    ReviewSavePager(
                        pages, emptyMap(), emptyMap(), emptyMap(), PageFilter.ORIGINAL, PageAdjustments.DEFAULT, startIndex = 0,
                        modifier = Modifier.requiredHeight(400.dp),
                        render = { file, _, _, _ ->
                            started += file.nameWithoutExtension
                            most.accumulateAndGet(running.incrementAndGet(), ::maxOf)
                            release.await(20, TimeUnit.SECONDS)
                            running.decrementAndGet()
                            picture
                        }
                    )
                }
            }
            compose.waitUntil(5_000) { started.isNotEmpty() }
            for (page in 1..5) {
                compose.onNode(hasTestTag(REVIEW_SAVE_PAGER_TAG)).performScrollToIndex(page)
                compose.waitForIdle()
            }
            // The first page still holds the thread: nothing else may have begun beside it.
            assertEquals(listOf("p0"), started.toList())
        } finally {
            release.countDown()
        }
        val last = app.getString(R.string.viewer_page_of, 6, 6)
        compose.waitUntil(5_000) { compose.onAllNodes(hasContentDescription(last)).fetchSemanticsNodes().isNotEmpty() }
        // p4 is drawn too: its edge shows beside the last page.
        assertEquals("the pages passed over never start", listOf("p0", "p4", "p5"), started.toList())
        assertEquals("one render at a time", 1, most.get())
    }
}
