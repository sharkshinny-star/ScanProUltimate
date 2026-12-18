package com.example.scanpro.feature.tools

import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RecentPdfStore
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.ToolResultsStore
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 5, M4 and m7: the first page of a tool is a window over the Tools screen, so (M4) it closes once a readable file is
 * chosen, leaving the screen's messages and progress visible, and says a gone file's message inside itself; and (m7) Cancel on
 * the options page or the unlock prompt goes back to that page, not to the Tools grid.
 */
class ToolStartPageNavigationTest : RepositoryTestBase() {
    private fun pick(file: File) = PickFile(Uri.fromFile(file), file.name, 1_000L, file.length(), null)

    private fun viewModel(): PdfToolsViewModel {
        AppStrings.init(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val notifications = AppNotifications(context, SettingsStore(context))
        return PdfToolsViewModel(
            context, RecentPdfStore(context), ToolResultsStore(context), ocr,
            OperationRunner(context, DocumentLibrary(repository, scope), scope, notifications), notifications,
        )
    }

    @Test fun aGoneRecentFileGivesItsMessageAndTheFirstPageStaysToShowIt() = runBlocking {
        val viewModel = viewModel()
        val ui = PdfToolsUiState().apply { selectedTool = "compress"; toolPageId = "compress" }
        val gone = pick(File(context.cacheDir, "gone-since-the-list-was-made.pdf"))

        val usable = chooseOnStartPage(ui, "compress", listOf(gone)) { viewModel.checkRecent(it) }

        assertTrue(usable.isEmpty())
        val text = viewModel.message.value
        assertEquals(context.getString(R.string.tools_recent_unavailable), text)
        // The page stays, and the message that would sit under its window is said inside it.
        assertEquals("compress", ui.toolPageId)
        assertTrue(ui.showOnStartPage(text!!))
        assertEquals(text, ui.toolPageNotice)
    }

    @Test fun aReadableFileClosesThePageSoTheScreensMessagesAndProgressShow() = runBlocking {
        val viewModel = viewModel()
        val ui = PdfToolsUiState().apply { selectedTool = "split"; toolPageId = "split"; toolPageNotice = "old" }
        val file = File(context.cacheDir, "readable.pdf").apply { writeText("%PDF-1.4") }

        val usable = chooseOnStartPage(ui, "split", listOf(pick(file))) { viewModel.checkRecent(it) }

        assertEquals(1, usable.size)
        assertNull("the first page is closed", ui.toolPageId)
        assertNull(ui.toolPageNotice)
        // Messages now belong to the Tools screen's own snackbar.
        assertFalse(ui.showOnStartPage("Could not open this PDF"))
    }

    @Test fun aPickFromTheSheetDoesNotRememberAFirstPage() = runBlocking {
        val ui = PdfToolsUiState() // no first page is up
        val file = File(context.cacheDir, "sheet.pdf").apply { writeText("%PDF-1.4") }
        chooseOnStartPage(ui, "compress", listOf(pick(file))) { true }
        assertNull(ui.returnToolPage)
    }

    @Test fun cancelOnTheOptionsPageGoesBackToTheToolsFirstPage() {
        val ui = PdfToolsUiState().apply { selectedTool = "compress"; toolPageId = "compress" }
        ui.startPageDone("compress")          // a file was chosen: options open, the first page gives way
        ui.showCompressDialog = true
        assertTrue(ui.pageToolOptionsOpen)
        assertNull(ui.toolPageId)

        ui.showCompressDialog = false          // Cancel
        ui.backToStartPage()

        assertEquals("compress", ui.toolPageId)
        assertEquals("compress", ui.selectedTool)
        assertNull("only once", ui.returnToolPage)
        ui.backToStartPage()
        assertEquals("compress", ui.toolPageId)
    }

    @Test fun cancelOnTheUnlockPromptGoesBackToTheFirstPageToo() {
        val ui = PdfToolsUiState().apply { selectedTool = "split"; toolPageId = "split" }
        ui.startPageDone("split")
        ui.askPassword(Uri.parse("file:///locked.pdf"), "unlock")   // the file turned out to be protected
        assertEquals("unlock", ui.selectedTool)

        ui.showPasswordDialog = false
        ui.backToStartPage()

        assertEquals("split", ui.toolPageId)
        assertEquals("split", ui.selectedTool)
    }

    @Test fun cancelWithoutAFirstPageStaysWhereItWas() {
        val ui = PdfToolsUiState().apply { selectedTool = "ocr" }
        ui.backToStartPage()
        assertNull(ui.toolPageId)
        assertEquals("ocr", ui.selectedTool)
    }

    @Test fun theWayBackSurvivesATurnOfTheScreen() {
        val ui = PdfToolsUiState().apply { toolPageId = "merge" }
        ui.startPageDone("merge")
        val saved = with(PdfToolsUiState.Saver) { object : androidx.compose.runtime.saveable.SaverScope { override fun canBeSaved(value: Any) = true }.save(ui) }!!
        val restored = PdfToolsUiState.Saver.restore(saved)!!
        restored.backToStartPage()
        assertEquals("merge", restored.toolPageId)
    }

    /** The tools moved to first pages later keep the way back: Cancel on their options, prompts and editors returns to the page. */
    @Test fun cancelGoesBackToTheFirstPageForTheLaterTools() {
        listOf("ocr", "greyscale", "redact", "organize", "unlock", "pdf_info", "compare", "sign", "translate", "pdf2text").forEach { id ->
            assertTrue("$id has a first page", usesToolPage(id))
            val ui = PdfToolsUiState().apply { selectedTool = id; toolPageId = id }
            ui.startPageDone(id)                     // a file was chosen: the page gives way
            assertNull(ui.toolPageId)
            ui.backToStartPage()                      // Cancel on whatever opened
            assertEquals(id, ui.toolPageId)
            assertEquals(id, ui.selectedTool)
        }
    }

    @Test fun aJobThatRunsEndsTheWayBackForLaterTools() {
        val ui = PdfToolsUiState().apply { selectedTool = "flatten"; toolPageId = "flatten" }
        ui.startPageDone("flatten")
        ui.returnToolPage = null                     // what the screen does once the job is running
        ui.backToStartPage()
        assertNull(ui.toolPageId)
    }

    @Test fun aGoneFileOnALaterToolsPageIsSaidInsideItAndAReadableOneClosesIt() = runBlocking {
        val viewModel = viewModel()
        val ui = PdfToolsUiState().apply { selectedTool = "rotate"; toolPageId = "rotate" }
        val gone = pick(File(context.cacheDir, "gone-since-the-list-was-made-2.pdf"))
        assertTrue(chooseOnStartPage(ui, "rotate", listOf(gone)) { viewModel.checkRecent(it) }.isEmpty())
        assertEquals("rotate", ui.toolPageId)
        assertTrue(ui.showOnStartPage(viewModel.message.value!!))

        val file = File(context.cacheDir, "readable-2.pdf").apply { writeText("%PDF-1.4") }
        assertEquals(1, chooseOnStartPage(ui, "rotate", listOf(pick(file))) { true }.size)
        assertNull(ui.toolPageId)
        assertEquals("rotate", ui.returnToolPage)
    }

    @Test fun compareAndBatchNeedOneFileAndMergeTwo() {
        assertEquals(2, minFilesFor("merge"))
        assertEquals(1, minFilesFor("compare"))
        assertEquals(1, minFilesFor("batch"))
        assertEquals(PickKind.SEVERAL, pickKindFor("compare"))
        assertEquals(PickKind.SEVERAL, pickKindFor("batch"))
        assertEquals(PickKind.ONE_ANY_FILE, pickKindFor("pdf_info"))
    }
}
