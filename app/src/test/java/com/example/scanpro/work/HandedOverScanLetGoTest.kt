package com.example.scanpro.work

import android.net.Uri
import android.os.Looper
import com.example.scanpro.AppViewModel
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RecentPdfStore
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.feature.tools.PdfToolsViewModel
import com.example.scanpro.feature.tools.ToolScanPages
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.navigation.RetakeTarget
import com.example.scanpro.scanner.SESSION_PENDING_IMPORT
import com.example.scanpro.scanner.ScanSessionClaims
import com.example.scanpro.scanner.scannerSessionRoot
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * Pages the camera handed to Add page, Retake or a tool that did not go in are listed under "Unsaved scans" at once: the
 * camera screen's hold on them used to last until the app was restarted, although the app said they were there.
 */
class HandedOverScanLetGoTest : RepositoryTestBase() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val notifications by lazy { AppNotifications(context, SettingsStore(context)) }
    private val library by lazy { DocumentLibrary(repository, scope) }
    private val operations by lazy { OperationRunner(context, library, scope, notifications) }
    private val tools by lazy {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        PdfToolsViewModel(context, RecentPdfStore(context), ToolResultsStore(context), ocr, operations, notifications)
    }
    private val app by lazy {
        val settings = SettingsStore(context)
        AppViewModel(FolderLock(settings, scope), context, repository, settings, operations, library)
    }

    @After
    fun clear() {
        scope.cancel()
        ScanSessionClaims.clearForTests()
        scannerSessionRoot(context).deleteRecursively()
    }

    /** A camera session as the screen leaves it after Done for one of these jobs: photos on disk, still held. */
    private fun heldPhoto(): Uri {
        val dir = File(scannerSessionRoot(context), SESSION).apply { mkdirs() }
        ScanSessionClaims.claim(SESSION, ScanSessionClaims.SCREEN)
        return Uri.fromFile(File(dir, "raw_0.jpg").apply { writeText("photo") })
    }

    private fun scan() = ToolScanPages(listOf(heldPhoto()), listOf(CropQuad.DEFAULT), listOf(PageFilter.ORIGINAL), listOf(null))

    private fun listed() = KeptScanStore.collect(scannerSessionRoot(context), emptySet(), ScanSessionClaims.sessions.value).map { it.id }

    private fun waitFor(done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 20_000
        while (!done() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(20)
        }
    }

    private fun assertListed() {
        waitFor { listed().isNotEmpty() }
        assertEquals(listOf(SESSION), listed())
        assertTrue("with its request", File(scannerSessionRoot(context), "$SESSION/$SESSION_PENDING_IMPORT").isFile)
    }

    @Test
    fun `Add page that failed lists its pages`() {
        app.appendPagesFromCamera("no-such-document", listOf(heldPhoto()), listOf(CropQuad.DEFAULT), listOf(PageFilter.ORIGINAL), listOf(null))
        assertListed()
    }

    @Test
    fun `Retake that failed lists its page`() {
        app.replacePageFromCamera(RetakeTarget("no-such-document", "no-page", 0), heldPhoto(), CropQuad.DEFAULT, PageFilter.ORIGINAL)
        assertListed()
    }

    @Test
    fun `Add scan to PDF that failed lists its pages`() {
        tools.addScanToPdf(Uri.fromFile(File(context.cacheDir, "missing.pdf")), scan())
        assertListed()
    }

    @Test
    fun `pages a tool gave up are listed, pages it still uses are not`() {
        val scan = scan()
        tools.keepScanUnsaved(scan, tell = false)
        waitFor { File(scannerSessionRoot(context), "$SESSION/$SESSION_PENDING_IMPORT").isFile }
        // The hold would be let go right after the marker is written.
        Thread.sleep(200)
        assertTrue("still in use", ScanSessionClaims.isHeld(SESSION))
        assertEquals(emptyList<String>(), listed())

        tools.keepScanUnsaved(scan)
        assertListed()
    }

    @Test
    fun `Images to PDF that failed after its page was given up lists its scans`() {
        val scan = scan()
        tools.keepScanUnsaved(scan, tell = false)
        // Another tool is opened while the save runs; the photo is no picture, so the save then fails.
        tools.imagesToPdf(scan.uris, scans = listOf(scan))
        tools.scansGivenUp(listOf(scan))
        assertEquals("the running save still uses them", emptyList<String>(), listed())
        assertListed()
        assertTrue("it failed", tools.failure.value != null)
    }

    @Test
    fun `Images to PDF that failed with its page still there keeps its scans for the next try`() {
        val scan = scan()
        tools.keepScanUnsaved(scan, tell = false)
        tools.imagesToPdf(scan.uris, scans = listOf(scan))
        waitFor { tools.failure.value != null && tools.progress.value == null }
        assertTrue("it failed", tools.failure.value != null)
        assertEquals(emptyList<String>(), listed())
        // Another tool is opened only now.
        tools.scansGivenUp(listOf(scan))
        assertListed()
    }

    private companion object {
        const val SESSION = "handed-over"
    }
}
