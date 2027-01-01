package com.example.scanpro.feature.viewer

import android.app.Application
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.PickedSave
import com.example.scanpro.core.ui.copyFileToPickedUri
import com.example.scanpro.feature.tools.SAVE_SHEET_SAVE_TAG
import com.example.scanpro.imaging.PdfProtection
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Fixes from the 2026-12-19 tools and viewer review (M1, M2, M6, m4, m5). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi", shadows = [OnePagePdfRenderer::class])
class ViewerReviewFixesTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    private fun pdf(name: String, pages: Int = 1): File {
        PDFBoxResourceLoader.init(ctx)
        val file = folder.newFile(name)
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage()) }; doc.save(file) }
        return file
    }

    private fun pagesShown() = rule.onAllNodes(hasTestTag(VIEWER_PAGES_TAG)).fetchSemanticsNodes().isNotEmpty()

    /**
     * M1: the load effect's onDispose marks the viewer closed; a reload (here another file, the same key change as the
     * reload after "Replace this PDF") must still show its pages rather than drop its renderer as stale.
     */
    @Test
    fun aReloadedViewerShowsItsPagesAgain() {
        val first = pdf("first.pdf")
        val second = pdf("second.pdf")
        var uri by mutableStateOf(Uri.fromFile(first))
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                PdfViewerScreen(title = "doc.pdf", pdfUri = uri, onBack = {}, onShare = {})
            }
        }
        rule.waitUntil(10_000) { pagesShown() }
        rule.runOnIdle { uri = Uri.fromFile(second) }
        rule.waitForIdle()
        rule.waitUntil(10_000) { pagesShown() }
    }

    /** M2: "Save as copy" ends markup mode and still shows "Saved as …" with Share and Save to device. */
    @Test
    fun saveAsCopyShowsItsConfirmationAfterMarkupEnds() {
        val source = pdf("report.pdf", pages = 2)
        val markup = ViewerMarkup()
        markup.active = true
        markup.add(markup.newStroke(0, listOf(0.1f, 0.1f, 0.3f, 0.2f, 0.5f, 0.1f)))
        val kept = mutableListOf<File>()
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                val snackbar = remember { SnackbarHostState() }
                var requested by remember { mutableStateOf(true) }
                // As in PdfViewerScreen: composed whether or not markup mode is on.
                MarkupSaveFlow(
                    markup = markup, pdfUri = Uri.fromFile(source), openedFile = null, password = null, title = "report.pdf",
                    pageSizePt = { 612f to 792f }, sheetRequested = requested, onSheetDismiss = { requested = false },
                    snackbar = snackbar, onFinished = { markup.reset() },
                    saverFor = { context -> ViewerMarkupSaver(context, { it.also(kept::add) }) }
                )
                if (markup.active) Text("marking")
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag(SAVE_SHEET_SAVE_TAG)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag(SAVE_SHEET_SAVE_TAG).performClick()
        rule.waitUntil(20_000) { kept.isNotEmpty() }
        rule.waitForIdle()
        assertFalse("markup mode ended", markup.active)
        val title = ctx.getString(R.string.viewer_mk_saved_copy, kept.single().nameWithoutExtension)
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(title)).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(rule.onAllNodes(hasText(ctx.getString(R.string.viewer_mk_save_device))).fetchSemanticsNodes().isNotEmpty())
    }

    /** F968: the viewer leaves the screen while the PDF is replaced; the marks came back and were written a second time. */
    @Test
    fun marksWrittenIntoThePdfAreForgottenEvenIfTheViewerIsGone() {
        // In the app's own folder: only there may a file be written over.
        val source = pdf("lease.pdf", pages = 1).copyTo(java.io.File(ctx.filesDir, "lease.pdf"), overwrite = true)
        val uri = Uri.fromFile(source)
        val markup = ViewerMarkup()
        markup.active = true
        markup.add(markup.newStroke(0, listOf(0.1f, 0.1f, 0.3f, 0.2f, 0.5f, 0.1f)))
        val id = markup.id
        val state = android.os.Bundle().apply { putByteArray("viewer_marks", markup.toBytes()); putString("viewer_marks_id", id) }
        fun restored() = ViewerMarkupHolder(androidx.lifecycle.SavedStateHandle(mapOf("viewer_marks" to state))) { ViewerPrefs.writtenMarks(ctx, uri) == it }.markup
        assertEquals("not written yet: they come back", 1, restored().strokes.size)
        var onScreen by mutableStateOf(true)
        var finished = false
        val reached = java.util.concurrent.CountDownLatch(1)
        val gone = java.util.concurrent.CountDownLatch(1)
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                var requested by remember { mutableStateOf(true) }
                if (onScreen) MarkupSaveFlow(
                    markup = markup, pdfUri = uri, openedFile = null, password = null, title = "lease.pdf",
                    pageSizePt = { 612f to 792f }, sheetRequested = requested, onSheetDismiss = { requested = false },
                    snackbar = remember { SnackbarHostState() }, onFinished = { finished = true },
                    saverFor = { context -> ViewerMarkupSaver(context, { kept -> reached.countDown(); gone.await(); java.io.File(ctx.filesDir, kept.name).also { kept.copyTo(it, true) } }) }
                )
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag(com.example.scanpro.feature.tools.SAVE_SHEET_REPLACE_TAG)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag(com.example.scanpro.feature.tools.SAVE_SHEET_REPLACE_TAG).performClick()
        rule.onNodeWithTag(SAVE_SHEET_SAVE_TAG).performClick()
        rule.waitUntil(20_000) { reached.count == 0L }
        rule.runOnIdle { onScreen = false }
        rule.waitForIdle()
        gone.countDown()
        rule.waitUntil(20_000) { markup.strokes.isEmpty() }
        assertFalse("the screen was gone", finished)
        PDDocument.load(source).use { assertEquals(1, it.getPage(0).annotations.size) }
        assertTrue("an older saved state does not bring them back", restored().strokes.isEmpty())
    }

    /** M6: pages or a smaller copy made from a protected PDF's unlocked copy leave locked with the same password. */
    @Test
    fun sharedCopiesOfAProtectedPdfAreLockedAgain() = runBlocking {
        val copy = pdf("contract (pages).pdf", pages = 2)
        assertEquals(PdfProtection.NONE, PdfSecurity.protection(copy))
        val shared = lockSharedCopy(copy, "short")
        assertEquals(PdfProtection.PASSWORD_REQUIRED, PdfSecurity.protection(shared))
        PDDocument.load(shared, "short").use { assertEquals(2, it.numberOfPages) }
        val open = pdf("plain.pdf")
        assertEquals("no password: shared as it is", PdfProtection.NONE, PdfSecurity.protection(lockSharedCopy(open, null)))
    }

    /** m4: a save over the original whose restore failed names the kept copy; other failures say the PDF was left alone. */
    @Test
    fun aDamagedOriginalIsNamedInTheFailureMessage() {
        val damaged = markupFailureText(MarkupOriginalDamaged("report (before markup).pdf", RuntimeException()), "failed") { "damaged: $it" }
        assertEquals("damaged: report (before markup).pdf", damaged)
        assertEquals("failed", markupFailureText(IllegalStateException(), "failed") { "damaged: $it" })
    }

    /** m5: a copy that fails deletes the document the picker created. */
    @Test
    fun aFailedSaveToDeviceDeletesThePickedFile() {
        val source = pdf("copy.pdf")
        val madeByThePicker = Uri.fromFile(folder.newFile("out.pdf"))
        val deleted = mutableListOf<Uri>()
        assertEquals(PickedSave.Failed, copyFileToPickedUri(ctx, File(folder.root, "gone.pdf").path, madeByThePicker, { it }) { deleted += it })
        assertEquals(listOf(madeByThePicker), deleted)
        val target = folder.newFile("target.pdf")
        assertEquals(PickedSave.Saved, copyFileToPickedUri(ctx, source.absolutePath, Uri.fromFile(target), { it }) { deleted += it })
        assertEquals(1, deleted.size)
        assertNotEquals(0L, target.length())
    }

    /** The save step is composed for every PDF opened: it asks the file's app for the name only once Save is tapped. */
    @Test
    fun openingAPdfAsksItsProviderNothingUntilSave() {
        NamedPdfProvider.queries = 0
        org.robolectric.Robolectric.setupContentProvider(NamedPdfProvider::class.java, "test.named.pdf")
        val markup = ViewerMarkup()
        markup.active = true
        markup.add(markup.newStroke(0, listOf(0.1f, 0.1f, 0.3f, 0.2f, 0.5f, 0.1f)))
        var requested by mutableStateOf(false)
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                MarkupSaveFlow(
                    markup = markup, pdfUri = Uri.parse("content://test.named.pdf/7"), openedFile = null, password = null, title = "shared.pdf",
                    pageSizePt = { 612f to 792f }, sheetRequested = requested, onSheetDismiss = { requested = false },
                    snackbar = remember { SnackbarHostState() }, onFinished = {}
                )
            }
        }
        rule.waitForIdle()
        assertEquals("no query while the viewer draws", 0, NamedPdfProvider.queries)
        rule.runOnIdle { requested = true }
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag(SAVE_SHEET_SAVE_TAG)).fetchSemanticsNodes().isNotEmpty() }
        assertFalse("asked off the main thread", NamedPdfProvider.askedOnMain)
        assertTrue(rule.onAllNodes(hasText("Lease from Asha", substring = true)).fetchSemanticsNodes().isNotEmpty())
    }
}

/** Another app's provider that counts how often it is asked for a file's name, and whether that was on the main thread. */
class NamedPdfProvider : android.content.ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): android.database.Cursor {
        queries++
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) askedOnMain = true
        return android.database.MatrixCursor(arrayOf(android.provider.OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf("Lease from Asha.pdf")) }
    }
    override fun getType(uri: Uri) = "application/pdf"
    override fun insert(uri: Uri, values: android.content.ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: android.content.ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object {
        @Volatile var queries = 0
        @Volatile var askedOnMain = false
    }
}
