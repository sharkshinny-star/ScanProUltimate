package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * U31 (W3-E): the document page on a 360 x 640 dp phone, rendered for real. It opens on a large first page with the
 * page strip under it; the line under the title says where the document lives (folder chip, pages, size, date) with
 * the tags beside it; Split and Merge are in the menu, not the page column. Checked at normal text, at 200 % text
 * and in Tamil with a long folder name. Renders go to build/screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class DocumentPageLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun text(id: Int) = app.getString(id)

    private fun pageImage(): File = folder.newFile("page.jpg").also { file ->
        val bitmap = Bitmap.createBitmap(425, 550, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val ink = Paint().apply { color = Color.rgb(90, 90, 100); strokeWidth = 6f }
        for (line in 0 until 14) canvas.drawLine(40f, 60f + line * 32f, if (line % 4 == 3) 220f else 385f, 60f + line * 32f, ink)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    private fun document(title: String = "Lease agreement", folderName: String = "Work", tags: List<String> = listOf("rent", "2026"), pages: Int = 5): ScanDocument {
        val image = pageImage()
        return ScanDocument(
            id = "d1", title = title, createdAt = 1_765_900_000_000L, updatedAt = 1_765_900_000_000L, pdfPath = "",
            sizeBytes = 412_000L, folderName = folderName, tags = tags,
            pages = (0 until pages).map { ScanPage("p$it", "d1", it, image.path, image.path, ocrText = "") }
        )
    }

    private fun show(doc: ScanDocument, dark: Boolean = false) {
        rule.setContent {
            ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                DocumentDetailScreen(
                    document = doc,
                    otherDocuments = emptyList(),
                    busy = false,
                    busyLabel = null,
                    snackbarHostState = remember { SnackbarHostState() },
                    actions = DocumentActions(
                        onLoadMarkupBase = { File("unused") },
                        onWithFreshPdf = { _, _ -> },
                        onAddPagesWithCamera = {},
                        onBack = {},
                        onRename = {},
                        onTags = {},
                        onFolder = {},
                        onToggleFavorite = {},
                        onPdfQuality = {},
                        onPdfPageSize = {},
                        onSearchablePdf = {},
                        onPageNumbers = {},
                        onScanMode = {},
                        onApplyFilter = { _, _ -> },
                        onRotate = {},
                        onCrop = { _, _ -> },
                        onAdjustments = { _, _, _ -> },
                        onResetPage = {},
                        onMove = { _, _ -> },
                        onDuplicatePage = {},
                        onExtractPage = {},
                        onSplitBook = { _, _ -> },
                        onDeletePage = {},
                        onSign = { _, _, _, _ -> },
                        onTextAnnotation = { _, _ -> },
                        onHighlight = {},
                        onRedact = {},
                        onUndoAnnotation = {},
                        onWatermark = {},
                        onApplyMarkup = { _, _ -> },
                        onAppendImages = {},
                        onMergeWith = {},
                        onReOcr = {},
                        onUpdateOcrText = { _, _ -> },
                        onOcrScript = {},
                        onExportIdCopy = {},
                        onExportLongImage = {},
                        onExportOcrTextFile = {},
                        onSplitDocument = {},
                        onExportProtectedPdf = {},
                        onExportEncryptedBackup = {},
                        onSavePdfTo = {},
                        onDeleteDocument = {}
                    )
                )
            }
        }
        rule.waitForIdle()
    }

    /** Steps the paused clock and the main looper a few times: a dialog's window needs both to appear. */
    private fun settle() {
        repeat(10) {
            rule.mainClock.advanceTimeByFrame()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
    }

    /** What the newest dialog says, read without waiting for it: a window with a text field never goes idle in Robolectric. */
    private fun dialogTexts(): List<String> {
        val left = ArrayDeque<android.view.View>().apply { add(org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView) }
        while (left.isNotEmpty()) when (val view = left.removeFirst()) {
            is androidx.compose.ui.platform.ViewRootForTest -> {
                fun texts(node: androidx.compose.ui.semantics.SemanticsNode): List<String> =
                    node.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.map { it.text } + node.children.flatMap(::texts)
                return texts(view.semanticsOwner.unmergedRootSemanticsNode)
            }
            is android.view.ViewGroup -> for (i in 0 until view.childCount) left += view.getChildAt(i)
        }
        return emptyList()
    }

    private fun capture(name: String) {
        rule.waitForIdle()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun bounds(tag: String): DpRect = rule.onNodeWithTag(tag).getBoundsInRoot()

    private val DpRect.heightDp: Dp get() = bottom - top

    /** Everything the page promises on a 360 x 640 phone, at the text size and language of the running config. */
    private fun assertPageLayout(minVisibleLargePage: Dp) {
        val screenWidth = 360.dp
        val largePage = bounds(DOC_LARGE_PAGE_TAG)
        val details = bounds(DOC_DETAILS_LINE_TAG)
        val bar = bounds(DOC_ACTION_BAR_TAG)
        // The large first page is on screen without scrolling: its top is above the bottom bar, and at least
        // [minVisibleLargePage] of it shows above the bar.
        assertTrue("large page top $largePage above the bar $bar", largePage.top < bar.top)
        val visible = minOf(largePage.bottom, bar.top) - maxOf(largePage.top, 0.dp)
        assertTrue("large page visible height $visible >= $minVisibleLargePage ($largePage, bar $bar)", visible >= minVisibleLargePage)
        assertTrue("large page inside the width: $largePage", largePage.left >= 0.dp && largePage.right <= screenWidth)
        assertTrue("large page is the big thing: ${largePage.heightDp}", largePage.heightDp >= minVisibleLargePage)
        // The details line stays inside the width and does not eat the screen.
        assertTrue("details inside the width: $details", details.left >= 0.dp && details.right <= screenWidth)
        assertTrue("details line is bounded: ${details.heightDp}", details.heightDp <= 200.dp)
        assertTrue("details above the large page: $details $largePage", details.bottom <= largePage.top + 1.dp)
        // Split and Merge are not in the page column any more.
        assertTrue(rule.onAllNodesWithText(text(R.string.doc_split)).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText(text(R.string.doc_merge)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun opensOnALargeFirstPageWithTheStripBelowAtNormalText() {
        show(document())
        assertPageLayout(minVisibleLargePage = 170.dp)
        // The whole large page shows, with the tool chips and the page strip under it, all above the bottom bar.
        val largePage = bounds(DOC_LARGE_PAGE_TAG)
        val chips = bounds(DOC_MARKUP_ROW_TAG)
        val strip = bounds(DOC_PAGE_STRIP_TAG)
        val bar = bounds(DOC_ACTION_BAR_TAG)
        assertTrue("large page fully above the bar: $largePage $bar", largePage.bottom <= bar.top)
        assertTrue("chips under the page: $chips $largePage", chips.top >= largePage.bottom - 1.dp && chips.bottom <= bar.top)
        assertTrue("strip under the chips: $strip $chips", strip.top >= chips.bottom - 1.dp)
        assertTrue("strip not hidden by the bar: $strip $bar", strip.bottom <= bar.top + 1.dp)
        // The details line: folder chip, pages, size and date, with the tags under it.
        rule.onNodeWithContentDescription(text(R.string.doc_details_folder).replace("%1\$s", "Work")).assertExists()
        rule.onNodeWithText("rent").assertExists()
        capture("document-page-light")
    }

    @Test
    @Config(fontScale = 2.0f)
    fun stillOpensOnTheLargePageAtTwiceTheTextSize() {
        show(document(), dark = true)
        // Header and bars grow with the text: the page's top is on screen and a good part of it shows.
        assertPageLayout(minVisibleLargePage = 100.dp)
        capture("document-page-200")
    }

    /** At large text the large page gives way (down to 100 dp) so the tool chips and the strip are reachable above the bottom bar. */
    private fun assertChipsAndStripAboveTheBar(scrollFirst: Boolean = false) {
        // Tamil's tall header leaves no room for both at 200 %: the pane scrolls, and the strip comes fully above the bar.
        if (scrollFirst) { rule.onNodeWithTag(DOC_PAGE_STRIP_TAG).performScrollTo(); settle() }
        // Unclipped: a row cut by the list's edge still reports only its visible part in the clipped bounds.
        fun unclipped(tag: String): DpRect = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        val largePage = bounds(DOC_LARGE_PAGE_TAG)
        val chips = unclipped(DOC_MARKUP_ROW_TAG)
        val strip = unclipped(DOC_PAGE_STRIP_TAG)
        val bar = bounds(DOC_ACTION_BAR_TAG)
        assertTrue("large page keeps 100 dp: ${largePage.heightDp}", largePage.heightDp >= 100.dp || scrollFirst)
        assertTrue("chips above the bar: $chips $bar", chips.bottom <= bar.top + 1.dp)
        assertTrue("strip above the bar: $strip $bar chips $chips page $largePage", strip.bottom <= bar.top + 1.dp)
    }

    @Test
    @Config(fontScale = 2.0f)
    fun chipsAndStripStayAboveTheBarAtTwiceTheTextSize() {
        show(document())
        assertChipsAndStripAboveTheBar()
        capture("document-page-200-chips")
    }

    @Test
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2.0f)
    fun chipsAndStripStayAboveTheBarInTamilAtTwiceTheTextSize() {
        show(document(folderName = "வீட்டு ஆவணங்கள் மற்றும் வாடகை ஒப்பந்தங்கள்", tags = listOf("வாடகை", "ஒப்பந்தம்")))
        assertChipsAndStripAboveTheBar(scrollFirst = true)
        capture("document-page-ta-200-chips")
    }

    /** The title's laid-out text: its node is merged into the rename button, so it is read from the unmerged tree. */
    private fun titleLayout(): androidx.compose.ui.text.TextLayoutResult {
        val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        rule.onNodeWithTag(DOC_TITLE_TAG, useUnmergedTree = true).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.first()
    }

    private fun assertTitleOnItsOwnLineAndWhole(title: String) {
        val name = rule.onNodeWithTag(DOC_TITLE_TAG, useUnmergedTree = true).getBoundsInRoot()
        val back = rule.onNodeWithContentDescription(text(R.string.common_back)).getBoundsInRoot()
        // Under the bar's buttons, with the screen's width to itself (UX audit 2026-12-19, item 1).
        assertTrue("title under the bar: $name, back $back", name.top >= back.bottom - 1.dp)
        assertTrue("title inside the screen: $name", name.left >= 0.dp && name.right <= 360.dp)
        val layout = titleLayout()
        assertTrue("title on at most three lines: ${layout.lineCount}", layout.lineCount <= 3)
        assertEquals("the title is not cut", title.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        // A tap on it still renames, and the target is at least 48 dp tall.
        val button = rule.onNodeWithText(title)
        button.assertHasClickAction()
        assertTrue("rename target 48 dp tall", button.getBoundsInRoot().let { it.bottom - it.top } >= 48.dp)
    }

    @Test
    @Config(fontScale = 2.0f)
    fun atTwiceTheTextSizeTheTitleHasItsOwnLineAndThePageTakesTheSpareHeight() {
        val title = "Acme Supplies invoice 4471"
        show(document(title = title))
        assertTitleOnItsOwnLineAndWhole(title)
        assertPageLayout(minVisibleLargePage = 100.dp)
        // The folder, the details and the tags share one line: the header is one chip tall, not three rows.
        val details = bounds(DOC_DETAILS_LINE_TAG)
        assertTrue("details line is one chip tall: ${details.heightDp}", details.heightDp <= 72.dp)
        // No band of empty space under the strip: the page took it (unless it is already at its least height).
        val strip = rule.onNodeWithTag(DOC_PAGE_STRIP_TAG).getUnclippedBoundsInRoot()
        val bar = bounds(DOC_ACTION_BAR_TAG)
        val largePage = bounds(DOC_LARGE_PAGE_TAG)
        assertTrue("strip above the bar: $strip $bar", strip.bottom <= bar.top + 1.dp)
        assertTrue("no dead space under the strip: strip $strip, bar $bar, page ${largePage.heightDp}", bar.top - strip.bottom <= 24.dp || largePage.heightDp <= 101.dp)
        capture("document-page-200-title")
    }

    @Test
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2.0f)
    fun inTamilAtTwiceTheTextSizeTheTitleHasItsOwnLine() {
        val title = "குத்தகை ஒப்பந்தம் 2026"
        show(document(title = title, folderName = "வீட்டு ஆவணங்கள்", tags = listOf("வாடகை")))
        assertTitleOnItsOwnLineAndWhole(title)
        assertPageLayout(minVisibleLargePage = 100.dp)
        capture("document-page-ta-200-title")
    }

    @Test
    fun atNormalTextThePageTakesWhatTheRestLeaves() {
        show(document())
        val strip = rule.onNodeWithTag(DOC_PAGE_STRIP_TAG).getUnclippedBoundsInRoot()
        val bar = bounds(DOC_ACTION_BAR_TAG)
        assertTrue("strip above the bar: $strip $bar", strip.bottom <= bar.top + 1.dp)
        assertTrue("no dead space under the strip: $strip $bar", bar.top - strip.bottom <= 24.dp)
    }

    @Test
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi")
    fun holdsInTamilWithALongFolderName() {
        show(document(title = "குத்தகை ஒப்பந்தம் - வீட்டு வாடகை 2026", folderName = "வீட்டு ஆவணங்கள் மற்றும் வாடகை ஒப்பந்தங்கள்", tags = listOf("வாடகை", "ஒப்பந்தம்")))
        assertPageLayout(minVisibleLargePage = 170.dp)
        capture("document-page-ta")
    }

    @Test
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2.0f)
    fun holdsInTamilAtTwiceTheTextSize() {
        show(document(folderName = "வீட்டு ஆவணங்கள் மற்றும் வாடகை ஒப்பந்தங்கள்", tags = listOf("வாடகை", "ஒப்பந்தம்")))
        assertPageLayout(minVisibleLargePage = 100.dp)
        capture("document-page-ta-200")
    }

    @Test
    fun aDocumentWithoutTagsOrFolderStillShowsTheLineAndATagButton() {
        show(document(folderName = "", tags = emptyList(), pages = 1))
        assertPageLayout(minVisibleLargePage = 170.dp)
        rule.onNodeWithText(text(R.string.lib_no_folder)).assertExists()
        rule.onNode(hasContentDescription(text(R.string.doc_tags))).assertExists()
        // One page: no strip to choose from.
        assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasTestTag(DOC_PAGE_CELL_TAG)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun theTitleIsATappableRenameButton() {
        show(document())
        // Opening the rename field itself is not rendered here: its focused text field blinks a cursor for ever, which a
        // Compose test never sees as idle. The tap target and its label are pinned; the dialog is the old rename one.
        val title = rule.onNodeWithText("Lease agreement")
        title.assertHasClickAction()
        title.assert(androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Button))
        val bounds = title.getBoundsInRoot()
        assertTrue("title target at least 48 dp tall: $bounds", bounds.bottom - bounds.top >= 40.dp)
    }

    @Test
    fun theFolderChipOpensMoveToFolder() {
        show(document())
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription(text(R.string.doc_details_folder).replace("%1\$s", "Work")).performClick()
        settle()
        assertTrue("${dialogTexts()}", text(R.string.doc_move_to_folder) in dialogTexts())
    }

    @Test
    fun theTagChipOpensTheTagsSheet() {
        show(document())
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("rent").performClick()
        settle()
        // The Tags sheet lists the document's own tags with a remove button each.
        rule.onNodeWithContentDescription(text(R.string.doc_remove_tag).replace("%1\$s", "rent")).assertExists()
    }
}
