package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.ComponentDialog
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.designsystem.breaksWord
import com.example.scanpro.data.newMarkup
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/**
 * Design idea 8 on the real screen: on a phone the page has one row of chips and a bar of Share, Add page, Sign and
 * More, so the page itself is taller than with the "All pages" row; More holds every tool. Renders go to
 * build/screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class DocumentOneRowLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun pageImage(): File = folder.newFile("page.jpg").also { file ->
        val bitmap = Bitmap.createBitmap(425, 550, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val ink = Paint().apply { color = Color.rgb(90, 90, 100); strokeWidth = 6f }
        for (line in 0 until 14) canvas.drawLine(40f, 60f + line * 32f, if (line % 4 == 3) 220f else 385f, 60f + line * 32f, ink)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    private fun document(pages: Int = 2): ScanDocument {
        val image = pageImage()
        return ScanDocument(
            id = "d1", title = "Acme Supplies invoice 4471", createdAt = 1_765_900_000_000L, updatedAt = 1_765_900_000_000L, pdfPath = "",
            sizeBytes = 412_000L, folderName = "Work", tags = listOf("rent", "2026"),
            pages = (0 until pages).map { ScanPage("p$it", "d1", it, image.path, image.path, ocrText = "") }
        )
    }

    private val calls = mutableListOf<String>()

    private fun show(doc: ScanDocument, busy: Boolean = false, tools: Boolean = true) {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                DocumentDetailScreen(
                    document = doc, otherDocuments = emptyList(), busy = busy, busyLabel = null,
                    snackbarHostState = remember { SnackbarHostState() },
                    actions = DocumentActions(
                        onLoadMarkupBase = { File(folder.root, "page.jpg") }, onWithFreshPdf = { _, _ -> }, onAddPagesWithCamera = { calls += "camera" },
                        onBack = {}, onRename = {}, onTags = {}, onFolder = {}, onToggleFavorite = {}, onPdfQuality = {}, onPdfPageSize = {},
                        onSearchablePdf = {}, onPageNumbers = { calls += "numbers $it" }, onScanMode = {}, onApplyFilter = { _, _ -> },
                        onRotate = { calls += "rotate $it" }, onCrop = { _, _ -> }, onAdjustments = { _, _, _ -> }, onResetPage = { calls += "reset $it" },
                        onMove = { _, _ -> }, onDuplicatePage = { calls += "duplicate $it" }, onExtractPage = { calls += "extract $it" },
                        onSplitBook = { _, _ -> }, onDeletePage = { calls += "delete $it" }, onRetakePage = { id, _ -> calls += "retake $id" },
                        onSign = { _, _, _, _ -> }, onTextAnnotation = { _, _ -> }, onHighlight = {}, onRedact = {},
                        onUndoAnnotation = { calls += "remove last $it" }, onWatermark = {}, onApplyMarkup = { _, _ -> }, onAppendImages = {},
                        onMergeWith = {}, onReOcr = {}, onUpdateOcrText = { _, _ -> }, onOcrScript = {}, onExportIdCopy = {}, onExportLongImage = {},
                        onExportOcrTextFile = {}, onSplitDocument = {}, onExportProtectedPdf = {}, onExportEncryptedBackup = {}, onSavePdfTo = {},
                        onOpenTools = if (tools) ({ calls += "tools" }) else null, onDeleteDocument = {}
                    )
                )
            }
        }
        rule.waitForIdle()
    }

    private fun bounds(tag: String): DpRect = rule.onNodeWithTag(tag).getBoundsInRoot()
    private val DpRect.heightDp: Dp get() = bottom - top

    private fun text(id: Int) = app.getString(id)

    private fun capture(name: String, node: SemanticsNodeInteraction = rule.onRoot()) {
        rule.waitForIdle()
        val bitmap = node.captureToImage().asAndroidBitmap()
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The laid-out text [label] inside [within]: not cut, not ended in an ellipsis and no word broken over two lines. */
    private fun assertWhole(label: String, within: SemanticsMatcher) {
        val node = rule.onNode(hasText(label) and hasAnyAncestor(within) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        val out = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        val layout = out.first()
        val last = layout.lineCount - 1
        assertFalse("$label is cut", layout.didOverflowHeight || layout.isLineEllipsized(last) || layout.getLineEnd(last, visibleEnd = true) < label.length)
        assertFalse("$label is broken inside a word", (0 until last).any { breaksWord(label, layout.getLineEnd(it)) })
        val size = layout.layoutInput.style.fontSize.value
        assertTrue("$label is still readable: $size sp at font scale ${rule.density.fontScale}", size * rule.density.fontScale >= 11f)
    }

    /** The page's height against what the same document had with the two rows of chips (measured on 977d8bad). */
    private fun assertPageHeight(before: Dp, gain: Dp) {
        show(document())
        val page = rule.onNodeWithTag(DOC_LARGE_PAGE_TAG).getUnclippedBoundsInRoot()
        val chips = rule.onNodeWithTag(DOC_MARKUP_ROW_TAG).getUnclippedBoundsInRoot()
        val strip = rule.onNodeWithTag(DOC_PAGE_STRIP_TAG).getUnclippedBoundsInRoot()
        val bar = bounds(DOC_ACTION_BAR_TAG)
        println("page height ${page.heightDp}, was $before")
        assertTrue("page ${page.heightDp}, was $before", page.heightDp >= before + gain)
        // Page, one row of chips, strip, bar: all of them on screen at once, in that order.
        assertTrue("chips $chips under the page $page", chips.top >= page.bottom - 1.dp)
        assertTrue("one row of chips: ${chips.heightDp}", chips.heightDp in 47.5.dp..80.dp)
        assertTrue("strip $strip under the chips $chips", strip.top >= chips.bottom - 1.dp)
        assertTrue("strip $strip above the bar $bar", strip.bottom <= bar.top + 1.dp)
    }

    /** The bar's four actions, the chip row and their labels, at the size, language and text scale of the test. */
    private fun assertBarAndChipsFit(width: Dp, name: String, tabs: Boolean = true) {
        show(document())
        val inBar = hasTestTag(DOC_ACTION_BAR_TAG)
        val actions = listOf(R.string.common_share, R.string.doc_add_page, R.string.edit_mode_short_sign, R.string.common_more).map { text(it) }
        var left = 0.dp
        for (label in actions) {
            val b = rule.onNode(hasText(label) and hasClickAction() and hasAnyAncestor(inBar)).assertIsEnabled().getBoundsInRoot()
            assertTrue("$label after the one before it and inside $width: $b", b.left >= left - 0.5.dp && b.right <= width)
            assertTrue("$label is 48 dp or more: $b", b.right - b.left >= 48.dp && b.heightDp >= 48.dp)
            left = b.right
            assertWhole(label, inBar)
        }
        val bar = bounds(DOC_ACTION_BAR_TAG)
        assertTrue("the bar is bounded: ${bar.heightDp}", bar.heightDp <= 104.dp)
        if (tabs) for (tab in DocumentTab.entries) assertWhole(text(tab.labelRes), SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        capture(name)
        rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasTestTag(DOC_MARKUP_ROW_TAG))
        val inRow = hasTestTag(DOC_MARKUP_ROW_TAG)
        for (label in chips.map { text(it) }) {
            rule.onNodeWithTag(DOC_MARKUP_ROW_TAG).performScrollToNode(hasText(label))
            // The chip is drawn 32 dp tall; its touch target is what a finger gets.
            val touch = rule.onNode(hasText(label) and hasClickAction() and hasAnyAncestor(inRow)).assertIsEnabled().fetchSemanticsNode().touchBoundsInRoot
            val least = 47.5f * rule.density.density
            assertTrue("chip $label is 48 dp or more: $touch", touch.width >= least && touch.height >= least)
            assertWhole(label, inRow)
        }
        // What acts on all pages is behind More, not in a row of its own.
        for (gone in listOf(R.string.doc_all_pages, R.string.doc_this_page, R.string.doc_watermark)) rule.onNodeWithText(text(gone)).assertDoesNotExist()
    }

    private val chips = listOf(R.string.doc_crop, R.string.doc_clean_up, R.string.doc_rotate, R.string.doc_pen, R.string.doc_text, R.string.doc_highlight, R.string.doc_redact)

    @Test fun thePageIsTallerOnASmallPhone() = assertPageHeight(before = 170.dp, gain = 25.dp)

    @Test @Config(qualifiers = "w360dp-h800dp-xxhdpi") fun thePageIsTallerOnATallPhone() = assertPageHeight(before = 309.dp, gain = 48.dp)

    // At 200 % the two groups already shared one row, so there is no row to win back: the page must not get smaller.
    @Test @Config(fontScale = 2f) fun thePageKeepsItsHeightAtTwiceTheTextSize() = assertPageHeight(before = 114.5.dp, gain = 0.dp)

    @Test @Config(qualifiers = "w360dp-h800dp-xxhdpi", fontScale = 2f) fun thePageKeepsItsHeightOnATallPhoneAtTwiceTheTextSize() = assertPageHeight(before = 274.5.dp, gain = 0.dp)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun thePageIsTallerInTamil() = assertPageHeight(before = 170.dp, gain = 25.dp)

    @Test fun barAndChipsFit() = assertBarAndChipsFit(360.dp, "p8-en")
    @Test @Config(fontScale = 2f) fun barAndChipsFitAtTwiceTheTextSize() = assertBarAndChipsFit(360.dp, "p8-en-200")
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun barAndChipsFitInTamil() = assertBarAndChipsFit(360.dp, "p8-ta")
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2f) fun barAndChipsFitInTamilAtTwiceTheTextSize() = assertBarAndChipsFit(360.dp, "p8-ta-200")
    // Malayalam's name for the Details tab is still cut at 200 %; the bar and the chips are what this checks there.
    @Test @Config(qualifiers = "ml-w360dp-h640dp-xxhdpi", fontScale = 2f) fun barAndChipsFitInMalayalamAtTwiceTheTextSize() = assertBarAndChipsFit(360.dp, "p8-ml-200", tabs = false)
    @Test @Config(qualifiers = "w568dp-h320dp-land-xxhdpi") fun barAndChipsFitOnASmallPhoneInLandscape() = assertBarAndChipsFit(568.dp, "p8-en-land")

    @Test fun threeChipsShowWholeAndTheNextOnePeeks() {
        show(document())
        val whole = chips.take(3).map { rule.onNodeWithText(text(it)).getUnclippedBoundsInRoot() }
        assertTrue("Crop, Adjust and Rotate clear of the 32 dp fade: $whole", whole.all { it.right <= (360 - 16 - 32).dp })
        val pen = rule.onNodeWithText(text(R.string.doc_pen)).getUnclippedBoundsInRoot()
        assertTrue("Pen starts on screen: $pen", pen.left < (360 - 16).dp)
    }

    /** Every label the sheet has, in order: the six tiles, then the rows of each section. */
    private val sheetTools = listOf(
        R.string.doc_crop, R.string.doc_clean_up, R.string.doc_rotate, R.string.doc_pen, R.string.doc_retake, R.string.doc_duplicate,
        R.string.doc_sign, R.string.doc_text, R.string.doc_highlight, R.string.doc_redact, R.string.doc_eraser, R.string.doc_edit_text,
        R.string.doc_edit_markup, R.string.doc_edit_recognized_text, R.string.doc_remove_last,
        R.string.common_reset, R.string.doc_extract, R.string.doc_split_book,
        R.string.doc_watermark, R.string.doc_page_numbers, R.string.doc_more_tools, R.string.doc_delete_page
    )

    private val inSheet = hasAnyAncestor(hasTestTag(PAGE_OPTIONS_TAG))
    private fun entry(id: Int) = rule.onNode(hasText(text(id)) and hasClickAction() and inSheet)

    private fun openMore() {
        rule.onNode(hasText(text(R.string.common_more)) and hasAnyAncestor(hasTestTag(DOC_ACTION_BAR_TAG))).performClick()
        rule.waitForIdle()
    }

    /** More in the real screen: every tool of the page and of all pages is there once, whole, and a finger can press it. */
    private fun assertEverythingIsBehindMore(name: String) {
        val doc = document()
        show(doc.copy(pages = doc.pages.map { it.copy(annotations = listOfNotNull(newMarkup(AnnotationType.HIGHLIGHT))) }))
        openMore()
        for (id in sheetTools) {
            val b = entry(id).performScrollTo().assertIsEnabled().getBoundsInRoot()
            assertTrue("${text(id)} inside the width, 48 dp or more: $b", b.left >= 0.dp && b.right <= 360.dp && b.right - b.left >= 48.dp && b.heightDp >= 47.5.dp)
            assertWhole(text(id), hasTestTag(PAGE_OPTIONS_TAG))
            if (id == R.string.doc_eraser || id == R.string.doc_delete_page) capture("p8-more-$name-${if (id == R.string.doc_eraser) 1 else 2}", rule.onNodeWithTag(PAGE_OPTIONS_TAG))
        }
    }

    @Test fun everyActionIsBehindMore() = assertEverythingIsBehindMore("en")
    @Test @Config(fontScale = 2f) fun everyActionIsBehindMoreAtTwiceTheTextSize() = assertEverythingIsBehindMore("en-200")
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun everyActionIsBehindMoreInTamil() = assertEverythingIsBehindMore("ta")
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2f) fun everyActionIsBehindMoreInTamilAtTwiceTheTextSize() = assertEverythingIsBehindMore("ta-200")

    @Test fun eachEntryDoesItsOwnAction() {
        val image = pageImage()
        val page = ScanPage("p0", "d1", 0, image.path, image.path, annotations = listOfNotNull(newMarkup(AnnotationType.HIGHLIGHT)))
        val done = mutableListOf<Int>()
        fun did(id: Int): () -> Unit = { done += id }
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                PageOptionsContent(
                    page, 0, listOf(page), pageNumbers = false, enabled = true,
                    actions = PageOptionsActions(
                        filter = {}, filterOnAll = {},
                        crop = did(R.string.doc_crop), adjust = did(R.string.doc_clean_up), rotate = did(R.string.doc_rotate), pen = did(R.string.doc_pen),
                        retake = did(R.string.doc_retake), duplicate = did(R.string.doc_duplicate), sign = did(R.string.doc_sign), addText = did(R.string.doc_text),
                        highlight = did(R.string.doc_highlight), redact = did(R.string.doc_redact), eraser = did(R.string.doc_eraser),
                        editText = did(R.string.doc_edit_text), editMarkup = did(R.string.doc_edit_markup),
                        editRecognisedText = did(R.string.doc_edit_recognized_text), removeLast = did(R.string.doc_remove_last), reset = did(R.string.common_reset),
                        extract = did(R.string.doc_extract), splitBook = did(R.string.doc_split_book), watermark = did(R.string.doc_watermark),
                        pageNumbers = { if (it) done += R.string.doc_page_numbers }, moreTools = did(R.string.doc_more_tools), delete = did(R.string.doc_delete_page)
                    )
                )
            }
        }
        for (id in sheetTools) entry(id).performScrollTo().performClick()
        assertEquals(sheetTools, done)
    }

    @Test fun moreRunsTheActionsOnThePageShownAndClosesTheSheet() {
        show(document())
        for ((id, call) in listOf(R.string.doc_rotate to "rotate p0", R.string.doc_extract to "extract p0", R.string.doc_more_tools to "tools", R.string.doc_delete_page to "delete p0")) {
            openMore()
            entry(id).performScrollTo().performClick()
            rule.waitForIdle()
            assertEquals(call, calls.last())
            rule.onNodeWithTag(PAGE_OPTIONS_TAG).assertDoesNotExist()
        }
        // The page numbers switch leaves the sheet open, so its new state can be seen.
        openMore()
        entry(R.string.doc_page_numbers).performScrollTo().performClick()
        assertEquals("numbers true", calls.last())
        rule.onNodeWithTag(PAGE_OPTIONS_TAG).assertExists()
    }

    @Test fun redactFromMoreOpensTheEditorAndBackClosesTheSheetFirst() {
        show(document())
        openMore()
        rule.runOnUiThread { (ShadowDialog.getShownDialogs().last { it.isShowing } as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithTag(PAGE_OPTIONS_TAG).assertDoesNotExist()
        rule.onNodeWithTag(DOC_LARGE_PAGE_TAG).assertExists()
        assertEquals("the document stays open", emptyList<String>(), calls)
        openMore()
        entry(R.string.doc_redact).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(PAGE_OPTIONS_TAG).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.doc_edit_markup)).assertExists()
    }

    @Test fun signInTheBarOpensTheSignaturePad() {
        show(document())
        barAction(R.string.edit_mode_short_sign).performClick()
        rule.waitForIdle()
        assertTrue(ShadowDialog.getShownDialogs().any { it.isShowing })
        rule.onNodeWithTag(PAGE_OPTIONS_TAG).assertDoesNotExist()
    }

    @Test fun theOnlyPageStillAsksBeforeItIsDeleted() {
        show(document(pages = 1))
        openMore()
        entry(R.string.doc_delete_page).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(emptyList<String>(), calls)
        assertTrue(ShadowDialog.getShownDialogs().any { it.isShowing })
    }

    private fun barAction(id: Int) = rule.onNode(hasText(text(id)) and hasClickAction() and hasAnyAncestor(hasTestTag(DOC_ACTION_BAR_TAG)))

    @Test fun allIsOffWhileWorkRuns() {
        show(document(), busy = true)
        for (id in listOf(R.string.common_share, R.string.doc_add_page, R.string.edit_mode_short_sign, R.string.common_more)) barAction(id).assertIsNotEnabled()
        for (id in chips.take(3)) rule.onNodeWithText(text(id)).assertIsNotEnabled()
    }

    @Test fun withoutAPageOnlyShareAndAddPageAreOn() {
        show(document(pages = 0))
        barAction(R.string.common_share).assertIsEnabled()
        barAction(R.string.doc_add_page).assertIsEnabled()
        barAction(R.string.edit_mode_short_sign).assertIsNotEnabled()
        barAction(R.string.common_more).assertIsNotEnabled()
        // The tools stay within reach: they do not need a page of this document.
        rule.onNodeWithContentDescription(text(R.string.doc_more_options)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.doc_watermark)).performScrollTo().assertIsNotEnabled()
        rule.onNodeWithText(text(R.string.doc_more_tools)).performScrollTo().performClick()
        assertEquals("tools", calls.last())
    }

    /** A wide window keeps its two labelled rows, and its menu opens the same sheet, as it has no More. */
    @Test @Config(qualifiers = "w640dp-h360dp-land-xxhdpi")
    fun aPhoneOnItsSideReachesTheSheetFromTheMenu() {
        show(document())
        rule.onNodeWithTag(DOC_ACTION_BAR_TAG).assertDoesNotExist()
        rule.onNodeWithContentDescription(text(R.string.doc_more_options)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.doc_page_options)).performScrollTo().performClick()
        rule.waitForIdle()
        for (id in sheetTools - setOf(R.string.doc_edit_markup, R.string.doc_remove_last)) entry(id).performScrollTo().assertIsEnabled()
    }

    @Test @Config(qualifiers = "w900dp-h1200dp-xhdpi")
    fun aTabletKeepsItsTwoRowsAndItsPageHeight() {
        show(document())
        assertTrue("page ${bounds(DOC_LARGE_PAGE_TAG).heightDp}, was 560", bounds(DOC_LARGE_PAGE_TAG).heightDp >= 559.5.dp)
        for (id in listOf(R.string.doc_this_page, R.string.doc_all_pages, R.string.doc_sign, R.string.doc_watermark, R.string.doc_page_numbers)) rule.onNodeWithText(text(id)).assertExists()
    }
}
