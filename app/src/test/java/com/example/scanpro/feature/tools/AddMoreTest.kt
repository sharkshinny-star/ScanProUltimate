package com.example.scanpro.feature.tools

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.ADD_MORE_TAG
import com.example.scanpro.core.ui.ScreenSetup
import com.example.scanpro.feature.tools.convert.ComparePdfsPage
import com.example.scanpro.feature.tools.image.ConvertImageDialog
import com.example.scanpro.feature.tools.image.ImagesToPdfEditor
import com.example.scanpro.feature.tools.pages.MergeEditor
import com.example.scanpro.feature.tools.pages.ORGANIZER_CARD_TAG
import com.example.scanpro.feature.tools.pages.PdfPageOrganizerSheet
import com.example.scanpro.imaging.BatchTools
import com.example.scanpro.imaging.FakePdfRenderer
import com.example.scanpro.imaging.FakePdfRendererPage
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The empty "Add more" page or row on every screen that collects pages or files, on a small phone at normal and double
 * text size, in English and Tamil: it comes after the last one, is as big as its neighbours, stays on the screen, is
 * never a page itself, and what it adds goes after the last page.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, shadows = [FakePdfRenderer::class, FakePdfRendererPage::class])
class AddMoreTest(private val fontScale: Float, private val language: String) {
    @get:Rule(order = 0) val screen = ScreenSetup("$language-w360dp-h640dp-xhdpi", fontScale)
    @get:Rule(order = 1) val rule = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    /** What the system pickers answer, by the kind of file asked for. */
    private var photos: List<Uri> = emptyList()
    private var pdfs: List<Uri> = emptyList()
    private val registry = object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            when (contract) {
                is ActivityResultContracts.GetMultipleContents -> dispatchResult(requestCode, photos as O)
                is ActivityResultContracts.OpenMultipleDocuments -> dispatchResult(requestCode, pdfs as O)
                is ActivityResultContracts.OpenDocument -> dispatchResult(requestCode, pdfs.first() as O)
                else -> dispatchResult(requestCode, android.app.Activity.RESULT_CANCELED, Intent())
            }
        }
    }

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        FakePdfRenderer.reset(4)
    }

    private fun text(id: Int) = context.getString(id)

    private fun photo(name: String, colour: Int = Color.LTGRAY): Uri {
        val file = File(context.cacheDir, "$name.jpg")
        file.outputStream().use { Bitmap.createBitmap(90, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(colour) }.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    private fun pdf(name: String, pages: Int): Uri {
        val file = File(context.cacheDir, "$name.pdf")
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage()) }; doc.save(file) }
        return Uri.fromFile(file)
    }

    private fun show(content: @Composable () -> Unit) {
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        rule.setContent { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { ScanProTheme { content() } } }
        rule.waitForIdle()
    }

    private val name: (Uri) -> String = { it.lastPathSegment.orEmpty() }
    private fun count(matcher: SemanticsMatcher) = rule.onAllNodes(matcher).fetchSemanticsNodes().size
    private fun page(n: Int) = hasContentDescription(context.getString(R.string.tools_page_number, n), substring = true)
    private fun cell() = rule.onNodeWithTag(ADD_MORE_TAG)
    private fun scrollToCell() { rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag(ADD_MORE_TAG)); rule.waitForIdle() }

    private fun bounds(matcher: SemanticsMatcher): Rect {
        val node = rule.onNode(matcher).fetchSemanticsNode()
        val d = rule.density.density
        return Rect(node.positionInRoot.x / d, node.positionInRoot.y / d, (node.positionInRoot.x + node.size.width) / d, (node.positionInRoot.y + node.size.height) / d)
    }

    /** Where the node [tag] is, or null while a part of it is scrolled away. */
    private fun wholeOnScreen(tag: String): Rect? {
        val node = rule.onNodeWithTag(tag).fetchSemanticsNode()
        return node.boundsInRoot.takeIf { it.height >= node.size.height - 1f && it.width >= node.size.width - 1f }
    }

    /** The cell lies wholly inside the width and is easy to hit; nothing in it is stretched. */
    private fun assertBounded(maxHeight: Float) {
        val cell = bounds(hasTestTag(ADD_MORE_TAG))
        assertTrue("$cell inside the screen", cell.left >= 0 && cell.right <= 360.5f)
        assertTrue("$cell is easy to tap", cell.width >= 47.5f && cell.height >= 47.5f)
        assertTrue("$cell is not stretched", cell.height <= maxHeight)
    }

    private var confirmed: List<Uri>? = null
    private var next: () -> Unit = { rule.onNodeWithText(text(R.string.tools_img2pdf_next)).performClick(); rule.waitForIdle() }

    private fun showImages(pages: Int) {
        val picked = List(pages) { photo("p$it") }
        show { ImagesToPdfEditor(picked, name, onDismiss = {}, onConfirm = { confirmed = it }, onScan = { scans++ }) }
        rule.waitUntil(15_000) { count(page(1)) > 0 }
    }

    private var scans = 0

    @Test fun imagesToPdfHasTheCellAfterTheLastPageAndItIsNoPage() {
        showImages(3)
        val first = bounds(page(1))
        scrollToCell()
        val cell = bounds(hasTestTag(ADD_MORE_TAG))
        assertEquals("as wide as a page", first.width, cell.width, 1f)
        assertEquals("as high as a page", first.height, cell.height, 1f)
        val last = bounds(page(3))
        assertTrue("$cell comes after $last", cell.top > last.top + 1 || (kotlin.math.abs(cell.top - last.top) <= 1 && cell.left > last.left))
        assertBounded(maxHeight = 260f)
        // Not to be picked up: a long press and a drag onto page 3 moves nothing and counts nothing.
        cell().performTouchInput {
            down(center); advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            repeat(6) { moveBy(Offset(0f, -40f)) }; up()
        }
        rule.waitForIdle()
        rule.onNodeWithText(context.resources.getQuantityString(R.plurals.core_pages, 3, 3)).assertExists()
        next()
        assertEquals("the empty page is not in the PDF", 3, confirmed?.size)
    }

    @Test fun onePageSaysWhatATapDoesAndNotHowToReorder() {
        showImages(1)
        rule.onNodeWithText(text(R.string.tools_img2pdf_title_one)).assertExists()
        rule.onNodeWithText(context.resources.getQuantityString(R.plurals.core_pages, 1, 1)).assertExists()
        rule.onNodeWithText(text(R.string.tools_img2pdf_one_hint)).assertExists()
        rule.onNodeWithText(text(R.string.tools_img2pdf_drag_hint)).assertDoesNotExist()
        scrollToCell(); assertBounded(maxHeight = 260f)
        val button = bounds(androidx.compose.ui.test.hasText(text(R.string.tools_img2pdf_next)))
        assertTrue("$button", button.left >= 0 && button.right <= 360.5f && button.bottom <= 640.5f && button.height in 47.5f..120f)
    }

    @Test fun photosAndPdfPagesGoAfterTheLastPageAndTheCameraOpens() {
        showImages(2)
        photos = listOf(photo("new", Color.BLUE))
        scrollToCell(); cell().performClick(); rule.waitForIdle()
        rule.onNodeWithText(text(R.string.tools_add_more_photos)).performClick()
        rule.waitUntil(15_000) { count(androidx.compose.ui.test.hasText(context.resources.getQuantityString(R.plurals.core_pages, 3, 3))) > 0 }

        pdfs = listOf(pdf("letter", 4))
        rule.onNodeWithContentDescription(text(R.string.tools_add_more)).performClick(); rule.waitForIdle()
        rule.onNodeWithText(text(R.string.tools_add_more_pdf)).performClick()
        rule.waitUntil(30_000) { count(androidx.compose.ui.test.hasTestTag("pdf_pages_add") and androidx.compose.ui.test.isEnabled()) > 0 }
        rule.onNodeWithTag("page_tile_2").performClick(); rule.waitForIdle() // leaves page 2 out
        rule.onNodeWithTag("pdf_pages_add").performClick()
        rule.waitUntil(30_000) { count(androidx.compose.ui.test.hasText(context.resources.getQuantityString(R.plurals.core_pages, 6, 6))) > 0 }

        next()
        val files = confirmed.orEmpty().map { File(it.path!!) }
        assertEquals(6, files.size)
        val colours = files.map { android.graphics.BitmapFactory.decodeFile(it.path).getPixel(10, 10) }
        assertTrue("the new photo is third", Color.blue(colours[2]) > 200 && Color.red(colours[2]) < 60)
        assertTrue("the PDF's pages come last", colours.drop(3).all { Color.red(it) > 240 && Color.blue(it) > 240 })

        scrollToCell(); cell().performClick(); rule.waitForIdle()
        rule.onNodeWithText(text(R.string.tools_add_more_camera)).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, scans)
    }

    @Test fun scannedPagesGoAfterTheLastPage() {
        val pages = ToolScanPages(listOf(photo("shot")), listOf(com.example.scanpro.model.CropQuad.DEFAULT), listOf(com.example.scanpro.model.PageFilter.ORIGINAL), listOf(null))
        var scanned by mutableStateOf<ToolScanPages?>(null)
        var added: Boolean? = null
        val picked = List(2) { photo("p$it") }
        show {
            ImagesToPdfEditor(
                picked, name, onDismiss = {}, onConfirm = { confirmed = it }, onScan = {}, scanned = scanned,
                drawScan = { val dir = File(context.cacheDir, "drawn").apply { mkdirs() }; dir to listOf(photo("drawn/a", Color.RED)) },
                onScannedAdded = { added = it; scanned = null }
            )
        }
        rule.waitUntil(15_000) { count(page(1)) > 0 }
        scanned = pages
        rule.waitUntil(15_000) { rule.waitForIdle(); added != null }
        rule.waitForIdle()
        assertEquals(true, added)
        next()
        assertEquals(3, confirmed?.size)
        assertTrue(Color.red(android.graphics.BitmapFactory.decodeFile(confirmed!![2].path).getPixel(10, 10)) > 200)
    }

    @Test fun addedPicturesThatCannotBeReadAreCountedUntilTheNextPick() {
        showImages(2)
        fun leftOut(n: Int) = count(androidx.compose.ui.test.hasText(context.resources.getQuantityString(R.plurals.cvt_img2pdf_unreadable, n, n)))
        fun addPhotos() {
            rule.onNodeWithContentDescription(text(R.string.tools_add_more)).performClick(); rule.waitForIdle()
            rule.onNodeWithText(text(R.string.tools_add_more_photos)).performClick()
        }
        val broken = File(context.cacheDir, "broken.jpg").apply { writeBytes(ByteArray(2_000) { (it * 31 + 7).toByte() }) }
        photos = listOf(Uri.fromFile(broken), Uri.fromFile(File(context.cacheDir, "not_there.jpg")))
        addPhotos()
        rule.waitUntil(15_000) { leftOut(2) == 1 }

        photos = listOf(photo("new"))
        addPhotos()
        rule.waitUntil(15_000) { count(androidx.compose.ui.test.hasText(context.resources.getQuantityString(R.plurals.core_pages, 3, 3))) > 0 }
        rule.waitForIdle()
        assertEquals("a pick with nothing wrong clears the notice", 0, leftOut(2))
    }

    @Test fun mergeHasARowAfterTheLastFileThatAddsPdfs() {
        val files = List(2) { pdf("m$it", 2) }
        pdfs = listOf(pdf("third", 2))
        var order: List<Uri>? = null
        show { MergeEditor(files, name, onDismiss = {}, onConfirm = { inOrder, _ -> order = inOrder }) }
        scrollToCell(); assertBounded(maxHeight = 200f)
        cell().performClick()
        val three = context.getString(R.string.tools_merge_action, 3)
        rule.waitUntil(15_000) { count(androidx.compose.ui.test.hasText(three)) > 0 }
        rule.onNodeWithText(three).performClick(); rule.waitForIdle()
        assertEquals(files + pdfs, order)
    }

    /** The organiser has at least [n] of its pages on the screen; with large text the hint above them fills it first, so it is scrolled away. */
    private fun pagesShown(n: Int) = rule.waitUntil(15_000) {
        runCatching { rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag(ORGANIZER_CARD_TAG)) }
        rule.onAllNodesWithTag(ORGANIZER_CARD_TAG).fetchSemanticsNodes().size >= n
    }

    @Test fun organiseHasACellAfterTheLastPageForPagesFromAPdf() {
        var asked = 0
        show { PdfPageOrganizerSheet(pdf("o", 4), "organize", onClose = {}, onApply = { _, _, _ -> }, onInsertPages = { asked += it.size }) }
        pagesShown(1)
        scrollToCell(); assertBounded(maxHeight = 320f)
        cell().performClick(); rule.waitForIdle()
        assertEquals("asked for the four pages as arranged", 4, asked)
    }

    @Test fun nothingToAddOnDeleteExtractAndRotate() {
        var mode by mutableStateOf("delete")
        show { androidx.compose.runtime.key(mode) { PdfPageOrganizerSheet(pdf("d", 2), mode, onClose = {}, onApply = { _, _, _ -> }, onInsertPages = {}) } }
        for (m in listOf("delete", "extract", "rotate")) {
            mode = m
            pagesShown(2)
            assertEquals(m, 0, count(hasTestTag(ADD_MORE_TAG)))
        }
    }

    @Test fun batchHasARowUntilItIsFull() {
        var names by mutableStateOf(listOf("Invoice March", "Invoice April"))
        var asked = 0
        show { BatchDialog(names, onDismiss = {}, onConfirm = { _, _ -> }, onAddFiles = { asked++ }) }
        assertBounded(maxHeight = 200f)
        cell().performScrollTo().performClick()
        assertEquals(1, asked)
        names = List(BatchTools.MAX_FILES) { "File $it" }
        rule.waitForIdle()
        assertEquals("a full batch offers no more", 0, count(hasTestTag(ADD_MORE_TAG)))
    }

    @Test fun compareShowsTheRowForTheFileStillToChoose() {
        var picked = -1
        show { ComparePdfsPage(listOf(pdf("a", 1), null), name, onPick = { picked = it }, onSwap = {}, onDismiss = {}, onConfirm = { _, _, _ -> }) }
        assertBounded(maxHeight = 200f)
        cell().performScrollTo().performClick()
        assertEquals(1, picked)
    }

    @Test fun convertImageAddsPicturesFromOneOrSeveral() {
        var uris by mutableStateOf(listOf(photo("one")))
        var asked = 0
        show { ConvertImageDialog(uris, onDismiss = {}, onCropImage = {}, onConfirm = { _, _ -> }, onConvertToPdf = {}, onAddImages = { asked++ }) }
        // The picture and its new size come in one after the other and push the row down: bring it back until it stays.
        var last: Rect? = null
        var same = 0
        rule.waitUntil(15_000) {
            Thread.sleep(50)
            val now = if (count(hasTestTag(ADD_MORE_TAG)) == 1) { cell().performScrollTo(); wholeOnScreen(ADD_MORE_TAG) } else null
            same = if (now != null && now == last) same + 1 else 0
            last = now
            same >= 20
        }
        assertBounded(maxHeight = 200f); cell().performClick()
        rule.waitForIdle()
        assertEquals("from one picture", 1, asked)
        uris = listOf(photo("one"), photo("two"))
        rule.waitForIdle()
        rule.onNodeWithText(context.resources.getQuantityString(R.plurals.img_pictures_count, 2, 2)).performScrollTo()
        cell().performScrollTo(); assertBounded(maxHeight = 121f); cell().performClick()
        rule.waitForIdle()
        assertEquals("from several", 2, asked)
    }

    @Test fun theDocumentStripEndsWithASmallCellForPhotosAndTheCamera() {
        var camera = 0
        show { com.example.scanpro.feature.document.AddPageCell(true, { camera++ }, {}) }
        assertBounded(maxHeight = 81f)
        cell().performClick(); rule.waitForIdle()
        rule.onNodeWithText(text(R.string.doc_add_page_camera)).performClick()
        assertEquals(1, camera)
    }

    @Test fun theNewFilesGoAfterTheOnesAlreadyThere() {
        val ui = PdfToolsUiState()
        val a = Uri.parse("content://t/a"); val b = Uri.parse("content://t/b"); val c = Uri.parse("content://t/c")
        ui.batchFiles = listOf(a, b)
        assertEquals("only the new ones", listOf(c), ui.addBatchFiles(listOf(b, c)))
        assertEquals(listOf(a, b, c), ui.batchFiles)
        ui.addBatchFiles(List(BatchTools.MAX_FILES) { Uri.parse("content://t/x$it") })
        assertEquals(BatchTools.MAX_FILES, ui.batchFiles?.size)
        assertTrue("the rest were left out, and the page says so", ui.batchTrimmed)
        ui.pendingImageUris = listOf(a)
        ui.addPendingImages(listOf(c, b))
        assertEquals(listOf(a, c, b), ui.pendingImageUris)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "text {0} {1}")
        fun screens(): List<Array<Any>> = listOf(1f, 2f).flatMap { scale -> listOf("en", "ta").map { arrayOf<Any>(scale, it) } }
    }
}

/** The organiser on a phone on its side, where the hint above the pages scrolls with them: "Add pages" is still after the last page. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, shadows = [FakePdfRenderer::class, FakePdfRendererPage::class])
class AddPagesOnItsSideTest(fontScale: Float, language: String) {
    @get:Rule(order = 0) val screen = ScreenSetup("$language-w804dp-h360dp-land-xhdpi", fontScale)
    @get:Rule(order = 1) val rule = createComposeRule()

    @Test fun comesAfterTheLastPageAndAsksForThePagesAsArranged() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        PDFBoxResourceLoader.init(context)
        FakePdfRenderer.reset(4)
        val file = File(context.cacheDir, "side.pdf")
        PDDocument().use { doc -> repeat(4) { doc.addPage(PDPage()) }; doc.save(file) }
        var asked = 0
        rule.setContent { ScanProTheme { PdfPageOrganizerSheet(Uri.fromFile(file), "organize", onClose = {}, onApply = { _, _, _ -> }, onInsertPages = { asked += it.size }) } }
        rule.waitUntil(15_000) { rule.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag(ADD_MORE_TAG))
        rule.waitForIdle()
        val cell = rule.onNodeWithTag(ADD_MORE_TAG).fetchSemanticsNode()
        val last = rule.onAllNodesWithTag(ORGANIZER_CARD_TAG).fetchSemanticsNodes().last()
        assertTrue("after page 4, on its row", cell.positionInRoot.x > last.positionInRoot.x)
        assertTrue("no wider than a page", cell.size.width <= last.size.width + 2)
        rule.onNodeWithTag(ADD_MORE_TAG).performClick()
        rule.waitForIdle()
        assertEquals(4, asked)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "text {0} {1}")
        fun setups() = listOf(arrayOf<Any>(1f, "en"), arrayOf<Any>(2f, "en"), arrayOf<Any>(1f, "ta"), arrayOf<Any>(2f, "ta"))
    }
}
