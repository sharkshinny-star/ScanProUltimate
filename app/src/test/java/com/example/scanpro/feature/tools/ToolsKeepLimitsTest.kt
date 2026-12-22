package com.example.scanpro.feature.tools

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
import com.example.scanpro.imaging.BatchStep
import com.example.scanpro.imaging.PdfProtection
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.PdfToolResult
import com.example.scanpro.imaging.ProtectRequest
import com.example.scanpro.imaging.SplitMode
import com.example.scanpro.imaging.SplitOutput
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * A PDF that opens without a password but limits printing, copying or editing: a tool's result keeps those limits (it
 * used to come out without them, and nothing said so). Unlock still removes them.
 */
class ToolsKeepLimitsTest : RepositoryTestBase() {
    private val vm by lazy {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val notifications = AppNotifications(context, SettingsStore(context))
        PdfToolsViewModel(
            context, RecentPdfStore(context), ToolResultsStore(context), ocr,
            OperationRunner(context, DocumentLibrary(repository, scope), scope, notifications), notifications
        )
    }

    private fun restricted(pages: Int = 3): File {
        vm
        val open = File(context.filesDir, "open_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage()) }; doc.save(open) }
        return File(context.filesDir, "contract_${System.nanoTime()}.pdf").also {
            PdfSecurity.protect(open, it, ProtectRequest(permissionsPassword = "owner-secret-1"))
        }
    }

    private fun result(): PdfToolResult {
        val deadline = System.currentTimeMillis() + 30_000
        while ((vm.progress.value != null || (vm.result.value == null && vm.failure.value == null)) && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(20)
        }
        assertNull(vm.failure.value)
        return vm.result.value!!
    }

    private fun assertLimited(source: File, made: File) {
        assertEquals("opens without a password, with limits", PdfProtection.RESTRICTED_ONLY, PdfSecurity.protection(made))
        assertEquals(PdfSecurity.restrictionFlags(source), PdfSecurity.restrictionFlags(made))
    }

    @Test fun rotatedPagesKeepTheLimits() {
        val source = restricted()
        assertNotNull(PdfSecurity.restrictionFlags(source))
        vm.organize("rotate", Uri.fromFile(source), emptyList(), emptyList(), mapOf(0 to 90))
        val made = result()
        assertLimited(source, made.outputFile)
        PDDocument.load(made.outputFile).use { assertEquals(90, it.getPage(0).rotation); assertEquals(3, it.numberOfPages) }
        assertFalse(made.message.contains(context.getString(R.string.tools_limits_not_kept)))
    }

    @Test fun everySplitPartKeepsTheLimits() {
        val source = restricted()
        vm.split(Uri.fromFile(source), SplitMode.EVERY_N_PAGES, "", 1, output = SplitOutput.SEPARATE)
        val made = result()
        assertEquals(3, made.parts.size)
        made.parts.forEach { assertLimited(source, it) }
    }

    /** Save a copy with nothing left to write copies the opened file as it is, limits and all. */
    @Test fun aCopySavedFromEditPdfKeepsTheLimits() {
        val source = restricted()
        vm.saveEditSession(Uri.fromFile(source), null, "copy", locked = false, notes = "", write = { _, _, _ -> error("nothing to write") }, source = Uri.fromFile(source))
        assertLimited(source, result().outputFile)
    }

    @Test fun batchFilesKeepTheLimits() {
        val source = restricted()
        vm.batch(listOf(Uri.fromFile(source)), listOf(BatchStep.Rotate(90)), null)
        assertLimited(source, result().outputFile)
    }

    @Test fun unlockStillRemovesThem() {
        vm.unlock(Uri.fromFile(restricted()), "")
        assertEquals(PdfProtection.NONE, PdfSecurity.protection(result().outputFile))
    }

    /** Limits that cannot be put back leave the file as it was. */
    @Test fun aFileThatCannotBeLimitedStaysAsItIs() {
        vm
        val broken = File(context.filesDir, "broken.pdf").apply { writeText("not a pdf") }
        assertFalse(PdfSecurity.restrictInPlace(broken, -3904))
        assertEquals("not a pdf", broken.readText())
        assertTrue(File(broken.parentFile, broken.name + ".protecting").exists().not())
    }
}
