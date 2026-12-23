package com.example.scanpro.feature.library

import android.app.Application
import android.net.Uri
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.FILE_SHEET_FACTS_TAG
import com.example.scanpro.core.ui.FILE_SHEET_NAME_TAG
import com.example.scanpro.core.ui.FILE_SHEET_TAG
import com.example.scanpro.core.ui.INLINE_RENAME_DONE_TAG
import com.example.scanpro.core.ui.INLINE_RENAME_FIELD_TAG
import com.example.scanpro.core.ui.SHEET_HANDLE_TAG
import com.example.scanpro.core.ui.fileSheetRowTag
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.data.LibrarySort
import com.example.scanpro.data.RecentPdf
import com.example.scanpro.data.RecentPdfStore
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.feature.phonepdfs.MadeWithToolsPane
import com.example.scanpro.feature.tools.HomeFileActions
import com.example.scanpro.feature.tools.ProcessedFilesViewModel
import com.example.scanpro.feature.tools.ToolResultActions
import com.example.scanpro.feature.tools.pdfToolsForRecent
import com.example.scanpro.feature.tools.rememberToolResultActions
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.navigation.ScanProDestinations
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** What a sheet must hold at any text size and language. Used for every kind of file. */
internal class FileSheetChecks(private val rule: androidx.compose.ui.test.junit4.ComposeContentTestRule) {
    private val px get() = rule.density.density
    private fun texts(tag: String): List<TextLayoutResult> = rule.onAllNodes(
        SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and (hasAnyAncestor(hasTestTag(tag)) or hasTestTag(tag)), useUnmergedTree = true
    ).fetchSemanticsNodes().map { node -> mutableListOf<TextLayoutResult>().also { node.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.first() }

    /** Every character is drawn, on lines that fit the text's own box (a pixel of rounding allowed). */
    private fun TextLayoutResult.isWhole() = getLineEnd(lineCount - 1, visibleEnd = true) >= layoutInput.text.trimEnd().length &&
        !isLineEllipsized(lineCount - 1) && multiParagraph.height <= size.height + 1f && (0 until lineCount).all { getLineRight(it) <= size.width + 1f }

    fun isOpen() = rule.onAllNodes(hasTestTag(FILE_SHEET_TAG)).fetchSemanticsNodes().isNotEmpty()

    /** The keys of the rows, top to bottom. */
    fun keys(): List<String> = rule.onAllNodes(
        SemanticsMatcher("a row of the sheet") { it.config.getOrNull(SemanticsProperties.TestTag)?.let { t -> t.startsWith("$FILE_SHEET_TAG-") && t !in setOf(FILE_SHEET_NAME_TAG, FILE_SHEET_FACTS_TAG) } == true }
    ).fetchSemanticsNodes().sortedBy { it.positionInRoot.y }.map { it.config[SemanticsProperties.TestTag].removePrefix("$FILE_SHEET_TAG-") }

    /** Exactly the rows [expected], each a named button of 48 dp or more with its whole label, inside the screen, and reachable. */
    fun holds(expected: List<String>) {
        rule.waitForIdle()
        assertEquals(expected, keys())
        val width = rule.onAllNodes(hasTestTag(FILE_SHEET_TAG)).fetchSemanticsNodes().single().boundsInRoot.width
        assertTrue("the name has at most two lines", texts(FILE_SHEET_NAME_TAG).first().lineCount <= 2)
        texts(FILE_SHEET_FACTS_TAG).first().let { assertTrue("the facts are cut: ${it.layoutInput.text}", it.isWhole()) }
        assertTrue("the facts say something", texts(FILE_SHEET_FACTS_TAG).first().layoutInput.text.isNotBlank())
        expected.forEach { key ->
            val row = rule.onNodeWithTag(fileSheetRowTag(key))
            row.performScrollTo().assertHeightIsAtLeast(48.dp).assertIsDisplayed()
            val node = row.fetchSemanticsNode()
            assertTrue("$key is inside the screen", node.boundsInRoot.left >= 0f && node.boundsInRoot.right <= width + 0.5f)
            assertTrue("$key says what it does", node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.isNotBlank() })
            assertEquals("$key is a button", androidx.compose.ui.semantics.Role.Button, node.config.getOrNull(SemanticsProperties.Role))
            texts(fileSheetRowTag(key)).forEach { assertTrue("\"${it.layoutInput.text}\" is cut", it.isWhole()) }
        }
        rule.onNodeWithTag(fileSheetRowTag(expected.first())).performScrollTo()
    }

    /** Back as the phone gives it to the sheet's own window; once. */
    fun back() {
        rule.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    /** Writes a picture of the sheet when SCANPRO_RENDER_DIR names a folder; does nothing otherwise. */
    fun snap(name: String) {
        val dir = System.getenv("SCANPRO_RENDER_DIR") ?: return
        File(dir).mkdirs()
        val view = ShadowDialog.getLatestDialog().window!!.decorView
        val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        File(dir, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    val handleTopDp get() = rule.onNodeWithTag(SHEET_HANDLE_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top / px
}

/**
 * The same ⋮ sheet on every file (design idea 7), on the real Files and Home screens at 360 x 640 dp, text scale 1 and 2,
 * English and Tamil: each kind offers only what it can do, no row is cut or out of reach, and Back closes the sheet in one
 * step. Phone files have their own test ([com.example.scanpro.feature.phonepdfs.PhoneFileSheetLayoutTest]).
 */
abstract class FileSheetsLayoutBase {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val sheet = FileSheetChecks(rule)
    private val log = mutableListOf<String>()
    private val now = System.currentTimeMillis()
    private val longName = "Acme Supplies Private Limited quarterly invoice number 4471 for March 2026 final signed copy.pdf"
    private val result = ToolResultFile(File(app.cacheDir, longName), 182_000, now - 60_000)
    private val zip = ToolResultFile(File(app.cacheDir, "Pages.zip"), 4_000, now - 120_000)
    private val opened = RecentPdf(Uri.parse("content://docs/1"), "Electricity bill November.pdf", now - 180_000)
    private val scan = DocumentSummary(
        id = "s1", title = "Lease agreement", createdAt = now - 240_000, updatedAt = now - 240_000, pdfPath = "", pageCount = 2, coverPath = null, sizeBytes = 300_000L
    )
    private val actions = ToolResultActions(
        open = { log += "open:${it.name}" }, share = { log += "share:${it.name}" }, save = { log += "save:${it.name}" },
        useWithTool = { item, tool -> log += "tool:${tool.id}:${item.name}" }, delete = { log += "delete:${it.name}" }
    )
    private val homeActions = HomeFileActions(
        results = actions, onUseRecentWithTool = { pdf, tool -> log += "tool:$tool:${pdf.name}" }, onForgetRecent = { log += "forget:${it.name}" },
        onClearRecent = { log += "clear" }, onSeeAllResults = {}
    )

    private fun themed(content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { content() } }
        rule.waitForIdle()
    }

    private fun showHome() = themed {
        LibraryScreen(
            mode = ScanProDestinations.HOME, overview = LibraryOverview(recent = listOf(scan), documentCount = 1, favoriteCount = 0, folders = emptyList(), revision = 1L),
            items = null, folder = "", favoritesOnly = false, sort = LibrarySort.UPDATED, onFolderChange = {}, onFavoritesOnlyChange = {}, trashCount = 0,
            query = "", busy = false, busyLabel = null, snackbarHostState = remember { SnackbarHostState() }, onQueryChange = {},
            onOpenDocument = { log += "doc:$it" }, onStartScan = {}, onImportImages = {}, onImportPdf = {}, onTrash = {}, onSearch = {}, onBack = { log += "left" },
            onBulkDelete = { log += "bin:$it"; true }, onShareSelected = { log += "share:$it" }, onRenameFolder = { _, _ -> }, onTab = {},
            onDuplicateDocument = { log += "copy:$it" }, onSaveDocumentToDevice = { id, _ -> log += "save:$id" },
            onRenameDocument = { id, title -> log += "rename:$id:$title" },
            recentPdfs = listOf(opened), toolResults = listOf(result), homeFileActions = homeActions, onOpenPdfViewer = { _, name -> log += "viewer:$name" }
        )
    }

    private fun showMade(openedList: Boolean = false) {
        themed {
            val done = LoadStates(LoadState.NotLoading(true), LoadState.NotLoading(true), LoadState.NotLoading(true))
            val items = remember { flowOf(PagingData.from(listOf(scan), sourceLoadStates = done)) }.collectAsLazyPagingItems()
            LibraryScreen(
                mode = ScanProDestinations.FILES, overview = LibraryOverview(documentCount = 1, favoriteCount = 0, folders = emptyList(), revision = 1L),
                items = items, folder = "", favoritesOnly = false, sort = LibrarySort.UPDATED, onFolderChange = {}, onFavoritesOnlyChange = {}, trashCount = 0,
                query = "", busy = false, busyLabel = null, snackbarHostState = remember { SnackbarHostState() }, onQueryChange = {}, onOpenDocument = {},
                onStartScan = {}, onImportImages = {}, onImportPdf = {}, onTrash = {}, onSearch = {}, onBack = { log += "left" }, onBulkDelete = { false },
                onShareSelected = {}, onRenameFolder = { _, _ -> }, onTab = {},
                madeWithToolsPane = { query, request ->
                    MadeWithToolsPane(
                        results = listOf(result, zip), opened = listOf(opened), actions = actions, onOpenRecent = { log += "viewer:${it.name}" },
                        onUseRecentWithTool = homeActions.onUseRecentWithTool, onForgetRecent = homeActions.onForgetRecent, onClearRecent = {},
                        query = query, onOpenTools = {}, openedRequest = request
                    )
                }
            )
        }
        rule.awaitFirstPage()
        rule.onNodeWithTag(filesSegmentTag(FilesSegment.TOOLS)).performClick()
        rule.waitForIdle()
        if (openedList) rule.onNodeWithTag("processed-chip-opened").performScrollTo().performClick()
        rule.waitForIdle()
    }

    /** The ⋮ of the [index]th file row. */
    private fun more(index: Int) {
        rule.onAllNodes(hasTestTag("file-item-more"))[index].performClick()
        rule.waitForIdle()
        assertTrue("the sheet is open", sheet.isOpen())
    }

    private fun homeMore(index: Int) {
        val list = rule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
        list.performScrollToNode(hasTestTag(HOME_RECENT_ROW_TAG))
        rule.onAllNodes(hasTestTag("file-item-more"))[index].performScrollTo()
        more(index)
    }

    /** The text size is the phone's own (@Config): a density set round the screen does not reach the sheet's window. */
    private fun name(kind: String) =
        "sheet-$kind" + (if (app.resources.configuration.locales[0].language == "ta") "-ta" else "") + if (app.resources.configuration.fontScale > 1f) "-200pc" else ""

    private fun madeSheet() {
        showMade()
        more(0)
        sheet.holds(listOf("open", "share", "save", "tools", "delete"))
        sheet.snap(name("made"))
        // The tools unfold in the sheet, and the first of them is in view at once.
        rule.onNodeWithTag(fileSheetRowTag("tools")).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(fileSheetRowTag("tool-compress")).assertIsDisplayed()
        sheet.snap(name("made-tools"))
        val tools = sheet.keys().filter { it.startsWith("tool-") }
        assertTrue("the tools for a PDF: $tools", tools.size >= 6)
        sheet.holds(listOf("open", "share", "save", "tools") + tools + "delete")
        // Back closes the sheet whole, in one step, with nothing done.
        sheet.back()
        assertFalse("one Back closes the sheet", sheet.isOpen())
        assertEquals(emptyList<String>(), log)
        // Nothing a file made with tools cannot do.
        more(1)
        sheet.holds(listOf("open", "share", "save", "delete"))
    }

    @Test fun madeWithTools() = madeSheet()
    @Test @Config(fontScale = 2f) fun madeWithToolsAtTwiceTheTextSize() = madeSheet()

    private fun openedSheet() {
        showMade(openedList = true)
        more(0)
        sheet.holds(listOf("open", "tools", "remove"))
        sheet.snap(name("opened"))
        rule.onNodeWithTag(fileSheetRowTag("tools")).performScrollTo().performClick()
        rule.waitForIdle()
        val tools = pdfToolsForRecent().map { "tool-${it.id}" }
        rule.onNodeWithTag(fileSheetRowTag(tools.first())).assertIsDisplayed()
        sheet.holds(listOf("open", "tools") + tools + "remove")
        sheet.back()
        assertFalse(sheet.isOpen())
    }

    @Test fun openedFromAnotherApp() = openedSheet()
    @Test @Config(fontScale = 2f) fun openedFromAnotherAppAtTwiceTheTextSize() = openedSheet()

    private fun homeSheets() {
        showHome()
        homeMore(0)
        sheet.holds(listOf("open", "share", "save", "tools", "delete"))
        sheet.back()
        homeMore(1)
        sheet.holds(listOf("open", "tools", "remove", "clear"))
        sheet.back()
        homeMore(2)
        // A scan on Home has the sheet of its card in Files. It opens at half height; from full height Back still closes it at once.
        rule.onNodeWithTag(SHEET_HANDLE_TAG, useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertTrue("full height: ${sheet.handleTopDp}", sheet.handleTopDp < 80f)
        sheet.holds(listOf("open", "select", "rename", "move", "favourite", "duplicate", "share", "save", "details", "trash"))
        sheet.snap(name("scan"))
        sheet.back()
        assertFalse("one Back closes the scan's sheet from full height", sheet.isOpen())
        assertEquals("nothing ran, Home was not left", emptyList<String>(), log)
    }

    @Test fun everyKindOnHome() = homeSheets()
    @Test @Config(fontScale = 2f) fun everyKindOnHomeAtTwiceTheTextSize() = homeSheets()

    @Test fun rowsRunTheirActionAndCloseTheSheet() {
        showMade()
        fun run(key: String) { more(0); rule.onNodeWithTag(fileSheetRowTag(key)).performScrollTo().performClick(); rule.waitForIdle(); assertFalse(sheet.isOpen()) }
        run("open"); run("share"); run("save")
        more(0)
        rule.onNodeWithTag(fileSheetRowTag("tools")).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(fileSheetRowTag("tool-compress")).performClick()
        rule.waitForIdle()
        assertFalse(sheet.isOpen())
        // Delete asks first; Cancel deletes nothing.
        run("delete")
        assertEquals(listOf("open", "share", "save", "tool:compress").map { "$it:$longName" }, log)
        rule.onNodeWithText(app.getString(R.string.common_cancel)).performClick()
        run("delete")
        rule.onNodeWithText(app.getString(R.string.tools_results_delete)).performClick()
        rule.waitForIdle()
        assertEquals("delete:$longName", log.last())
        assertEquals(5, log.size)
    }

    @Test fun removingAnOpenedPdfAsksFirst() {
        showMade(openedList = true)
        more(0)
        rule.onNodeWithTag(fileSheetRowTag("remove")).performClick()
        rule.waitForIdle()
        assertFalse(sheet.isOpen())
        assertEquals(emptyList<String>(), log)
        rule.onNodeWithText(app.getString(R.string.tools_recent_remove)).performClick()
        rule.waitForIdle()
        assertEquals(listOf("forget:${opened.name}"), log)
    }

    /** The real delete: the sheet is gone, the question is answered, and Undo stands on the screen and brings the file back. */
    @Test fun undoIsOnTheScreenAfterTheSheetClosed() {
        val dir = File(app.cacheDir, "sheet-results").apply { deleteRecursively(); mkdirs() }
        val file = File(dir, "Merged.pdf").apply { writeText("x") }
        val store = ToolResultsStore(app).apply { dirProvider = { dir }; refresh() }
        val vm = ProcessedFilesViewModel(app, store, RecentPdfStore(app), CoroutineScope(Dispatchers.IO))
        themed {
            val host = remember { SnackbarHostState() }
            val real = rememberToolResultActions(host, onOpenPdf = { _, _ -> }, onOpenTools = {}, viewModel = vm)
            val items by vm.items.collectAsStateWithLifecycle()
            androidx.compose.material3.Scaffold(snackbarHost = { androidx.compose.material3.SnackbarHost(host) }) { padding ->
                Box(Modifier.padding(padding)) {
                    MadeWithToolsPane(items, emptyList(), real, {}, { _, _ -> }, {}, {}, query = "", onOpenTools = {})
                }
            }
        }
        more(0)
        rule.onNodeWithTag(fileSheetRowTag("delete")).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(app.getString(R.string.tools_results_delete)).performClick()
        rule.waitUntil(5_000) { vm.items.value.isEmpty() }
        rule.waitForIdle()
        assertFalse(sheet.isOpen())
        rule.onNodeWithText(app.getString(R.string.tools_results_deleted)).assertIsDisplayed()
        assertTrue("only hidden while Undo stands", file.exists())
        rule.onNodeWithText(app.getString(R.string.common_undo)).assertIsDisplayed().performClick()
        rule.waitUntil(5_000) { vm.items.value.isNotEmpty() }
        assertTrue(file.exists())
    }

    /** Renaming from Home's sheet edits the name on its own row. */
    @Test fun renamingAScanOnHomeEditsTheNameOnItsRow() {
        showHome()
        homeMore(2)
        rule.onNodeWithTag(fileSheetRowTag("rename")).performScrollTo().performClick()
        rule.waitForIdle()
        assertFalse(sheet.isOpen())
        assertEquals("no other sheet can open meanwhile", 0, rule.onAllNodes(hasTestTag("file-item-more")).fetchSemanticsNodes().size)
        rule.onNodeWithTag(INLINE_RENAME_FIELD_TAG).performTextReplacement("Flat 3B lease")
        rule.onNodeWithTag(INLINE_RENAME_DONE_TAG).performClick()
        rule.waitForIdle()
        assertEquals(listOf("rename:s1:Flat 3B lease"), log)
    }

    /** Selecting on Home takes the ⋮ away and moves nothing; a hold on a scan still selects. */
    @Test fun selectingOnHomeHidesTheButtonsAndKeepsTheNamesInPlace() {
        showHome()
        rule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)).performScrollToNode(hasTestTag(HOME_RECENT_ROW_TAG))
        fun widths() = rule.onAllNodes(hasTestTag("file-item-title"), useUnmergedTree = true).fetchSemanticsNodes().map { it.size.width }
        val before = widths()
        rule.onNode(hasContentDescription("Lease agreement", substring = true) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)).performScrollTo().performTouchInput { longClick() }
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodes(hasTestTag("file-item-more")).fetchSemanticsNodes().size)
        assertEquals(before, widths())
        assertFalse(sheet.isOpen())
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class FileSheetsLayoutTest : FileSheetsLayoutBase()

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
class FileSheetsTamilLayoutTest : FileSheetsLayoutBase()
