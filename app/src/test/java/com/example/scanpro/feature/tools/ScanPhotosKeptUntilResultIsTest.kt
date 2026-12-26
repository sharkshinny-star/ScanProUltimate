package com.example.scanpro.feature.tools

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import com.example.scanpro.R
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RecentPdfStore
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.imaging.NativeOpenCv
import com.example.scanpro.imaging.PdfExporter
import com.example.scanpro.imaging.PdfProtection
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.PdfToolsEngine
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.scanner.SESSION_PENDING_IMPORT
import com.example.scanpro.scanner.ScanSessionClaims
import com.example.scanpro.scanner.scannerSessionRoot
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/**
 * keep-1: the photos scanned for Add scan to PDF and Images to PDF exist nowhere else, so they are removed only once the
 * result is locked again (if it had to be) and safe in Made with tools, not as soon as the PDF is written.
 */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScanPhotosKeptUntilResultIsTest : RepositoryTestBase() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val results by lazy { ToolResultsStore(context) }
    private val session by lazy { File(scannerSessionRoot(context), "scanned-for-a-tool") }
    private val vm by lazy {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        val notifications = AppNotifications(context, SettingsStore(context))
        PdfToolsViewModel(
            context, RecentPdfStore(context), results, ocr,
            OperationRunner(context, DocumentLibrary(repository, scope), scope, notifications), notifications,
        )
    }

    private val realWriteStep = PdfExporter.writeStep

    @Before
    fun prepare() {
        NativeOpenCv.require()
        // Robolectric cannot run android.graphics.pdf, so PDFBox writes the pages (as in ToolEnginesEndToEndTest).
        PdfExporter.writeStep = { pages, destination, _, _, _, _, _, _, _, _, _ ->
            PDDocument().use { doc -> repeat(pages.size) { doc.addPage(PDPage()) }; doc.save(destination) }
            emptyList()
        }
    }

    @After
    fun clear() {
        PdfExporter.writeStep = realWriteStep
        scope.cancel()
        ScanSessionClaims.clearForTests()
        scannerSessionRoot(context).deleteRecursively()
    }

    /** One photo as the camera leaves it after Done: on disk, still held by the camera screen. */
    private fun scan(): ToolScanPages {
        session.mkdirs()
        ScanSessionClaims.claim(session.name, ScanSessionClaims.SCREEN)
        val photo = File(session, "raw_0.jpg")
        Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
            .let { picture -> photo.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        return ToolScanPages(listOf(Uri.fromFile(photo)), listOf(CropQuad.DEFAULT), listOf(PageFilter.ORIGINAL), listOf(null))
    }

    /** The unlocked copy of a protected PDF, whose result is locked again with [password] (see ProtectedSourceToolsTest). */
    private fun unlockedBase(password: String): Uri {
        val copy = File(File(context.cacheDir, "protected_${System.nanoTime()}").apply { mkdirs() }, "contract.pdf")
        vm // PDFBox is set up with it.
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(copy) }
        mapOf("workingCopy" to copy, "reprotectPassword" to password).forEach { (name, value) ->
            PdfToolsViewModel::class.java.getDeclaredField(name).apply { isAccessible = true }.set(vm, value)
        }
        return Uri.fromFile(copy)
    }

    private fun waitForTheRun() {
        val deadline = System.currentTimeMillis() + 60_000
        while ((vm.progress.value != null || (vm.result.value == null && vm.failure.value == null)) && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(20)
        }
        assertNull("still running", vm.progress.value)
    }

    private fun assertPhotosListed() {
        assertTrue("the photo", File(session, "raw_0.jpg").isFile)
        assertTrue("its marker", File(session, SESSION_PENDING_IMPORT).isFile)
        assertFalse("free to be listed under Unsaved scans", ScanSessionClaims.isHeld(session.name))
    }

    @Test
    fun `the photos stay when the result cannot be locked again`() {
        val base = unlockedBase("open-sesame-42")
        // The locked copy cannot be written: a folder with something in it has its place.
        val out = PdfToolsEngine.outputLocation(context, OutputName.of("contract", "with scan", "pdf"))
        val blocker = File(out.parentFile, out.name + ".protecting/in the way").apply { mkdirs() }
        vm.addScanToPdf(base, scan())
        waitForTheRun()
        assertEquals(context.getString(R.string.msg_tools_reprotect_failed), vm.failure.value)
        assertTrue("the lock step is what failed", blocker.exists())
        assertFalse("nothing is left open", out.exists())
        assertPhotosListed()
    }

    @Test
    fun `running out of memory while locking leaves no open copy in the cache`() {
        val base = unlockedBase("open-sesame-42")
        val out = PdfToolsEngine.outputLocation(context, OutputName.of("contract", "with scan", "pdf"))
        var openCopy = false
        vm.lockPdf = { from, to, _ ->
            openCopy = from == out && from.isFile
            to.writeText("half of it")
            throw OutOfMemoryError("no room for the pages")
        }
        vm.addScanToPdf(base, scan())
        waitForTheRun()
        assertEquals(context.getString(R.string.msg_tools_out_of_memory), vm.failure.value)
        assertTrue("the open result was there to be locked", openCopy)
        assertEquals("nothing of it is left", emptyList<String>(), out.parentFile!!.list()!!.filter { it.startsWith(out.name) })
        assertPhotosListed()
    }

    @Test
    fun `the photos go once the locked result is in Made with tools`() {
        vm.addScanToPdf(unlockedBase("open-sesame-42"), scan())
        waitForTheRun()
        assertNull(vm.failure.value)
        val made = vm.result.value!!.outputFile
        assertEquals(results.dir(), made.parentFile)
        assertEquals(PdfProtection.PASSWORD_REQUIRED, PdfSecurity.protection(made))
        assertFalse("the session is gone", session.exists())
    }

    @Test
    fun `Images to PDF removes its scans once the result is in Made with tools`() {
        val scan = scan()
        vm.imagesToPdf(scan.uris, scans = listOf(scan))
        waitForTheRun()
        assertNull(vm.failure.value)
        assertEquals(results.dir(), vm.result.value!!.outputFile.parentFile)
        assertFalse("the session is gone", session.exists())
    }

    @Test
    fun `Images to PDF leaves its scans when the result could only stay in the cache`() {
        val scan = scan()
        // Neither a copy nor a move into the folder works: its place is taken by a file.
        val taken = File(context.cacheDir, "taken_${System.nanoTime()}").apply { writeText("") }
        vm
        results.dirProvider = { taken }
        results.copyFile = { _, _ -> throw IOException("No space left on device") }
        vm.imagesToPdf(scan.uris, scans = listOf(scan))
        waitForTheRun()
        assertNull(vm.failure.value)
        assertTrue("the result is only in the cache", vm.result.value!!.outputFile.isFile)
        assertPhotosListed()
    }
}
