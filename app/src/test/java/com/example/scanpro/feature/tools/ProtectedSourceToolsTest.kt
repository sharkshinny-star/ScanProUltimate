package com.example.scanpro.feature.tools

import android.net.Uri
import android.os.Looper
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RecentPdfStore
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.imaging.PdfProtection
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.SplitMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * F601: tools on a password-protected PDF. Its split parts are locked again (they used to leave open inside a zip), and
 * "Try again" keeps the unlocked working copy (it used to be deleted just before the tool ran on it).
 */
class ProtectedSourceToolsTest : RepositoryTestBase() {
    private val password = "open-sesame-42"

    private fun viewModel(): PdfToolsViewModel {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val notifications = AppNotifications(context, SettingsStore(context))
        return PdfToolsViewModel(
            context, RecentPdfStore(context), ToolResultsStore(context), ocr,
            OperationRunner(context, DocumentLibrary(repository, scope), scope, notifications), notifications, scope,
        )
    }

    private fun waitFor(what: String, done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 30_000
        while (!done() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(20)
        }
        assertTrue("timed out waiting for $what", done())
    }

    private fun field(name: String) = PdfToolsViewModel::class.java.getDeclaredField(name).apply { isAccessible = true }

    /**
     * Puts [vm] where it is after the user typed the password of a protected PDF: an unlocked working copy and the
     * password to lock results with again. Set directly, because Robolectric's stand-in PdfRenderer opens any file, so
     * the app's own check never asks for a password here.
     */
    private fun unlock(vm: PdfToolsViewModel, pages: Int): Uri {
        val dir = File(context.cacheDir, "protected_${System.nanoTime()}").apply { mkdirs() }
        val copy = File(dir, "contract.pdf")
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage()) }; doc.save(copy) }
        field("workingCopy").set(vm, copy)
        field("reprotectPassword").set(vm, password)
        return Uri.fromFile(copy)
    }

    @Test fun splitPartsOfAProtectedPdfAreLockedAgain() {
        val vm = viewModel()
        val copy = unlock(vm, pages = 3)
        vm.split(copy, SplitMode.SINGLE_PAGES, "", 1)
        val deadline = System.currentTimeMillis() + 60_000
        while (vm.result.value == null && vm.failure.value == null && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(20)
        }
        assertTrue(
            "no split result: progress=${vm.progress.value} message=${vm.message.value} failure=${vm.failure.value}",
            vm.result.value != null || vm.failure.value != null
        )
        assertEquals(null, vm.failure.value)
        val zip = vm.result.value!!.outputFile
        assertTrue("three parts leave as a zip: ${zip.name}", zip.name.endsWith(".zip"))
        val out = File(context.cacheDir, "unzipped_${System.nanoTime()}").apply { mkdirs() }
        val parts = ZipFile(zip).use { z ->
            z.entries().toList().map { entry -> File(out, File(entry.name).name).also { f -> z.getInputStream(entry).use { i -> f.outputStream().use(i::copyTo) } } }
        }
        assertEquals(3, parts.size)
        parts.forEach { assertEquals("${it.name} must need the password", PdfProtection.PASSWORD_REQUIRED, PdfSecurity.protection(it)) }
    }

    @Test fun tryAgainKeepsTheUnlockedCopy() {
        val vm = viewModel()
        val copy = unlock(vm, pages = 2)
        val file = File(copy.path!!)
        assertTrue(file.exists())
        // What the failure dialog's "Try again" does: the same tool on the working copy itself.
        vm.prepareTool("compress", copy)
        waitFor("the tool to be ready again") { vm.toolReady.value?.uri == copy && vm.sourcePassword.value == null }
        assertTrue("the unlocked copy must still be there", file.exists())
        assertEquals("its password must still be kept to lock the result again", password, field("reprotectPassword").get(vm))
    }
}
