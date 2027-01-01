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
import com.example.scanpro.imaging.PdfLimits
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.SplitMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** F959: Repair after a tool failed on a protected PDF reads the unlocked copy, and the password is there to lock the result again. */
class RepairKeepsProtectionTest : RepositoryTestBase() {
    @Test fun repairAfterAFailedToolOnAProtectedPdf() {
        PDFBoxResourceLoader.init(context); AppStrings.init(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val notifications = AppNotifications(context, SettingsStore(context))
        val vm = PdfToolsViewModel(context, RecentPdfStore(context), ToolResultsStore(context), ocr, OperationRunner(context, DocumentLibrary(repository, scope), scope, notifications), notifications)
        fun finished(what: String) {
            val deadline = System.currentTimeMillis() + 30_000
            while (!(vm.progress.value == null && (vm.failure.value != null || vm.result.value != null)) && System.currentTimeMillis() < deadline) {
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); Thread.sleep(20)
            }
            assertTrue("$what did not end", vm.failure.value != null || vm.result.value != null)
        }
        val file = File(File(context.cacheDir, "p_${System.nanoTime()}").apply { mkdirs() }, "contract.pdf")
        PDDocument().use { d -> repeat(3) { d.addPage(PDPage()) }; d.save(file) }
        val copy = Uri.fromFile(file)
        PdfToolsViewModel::class.java.getDeclaredField("unlocked").apply { isAccessible = true }.set(vm, UnlockedSource(file, Uri.parse("content://files/contract.pdf"), "open-sesame-42", PdfLimits.NONE))
        vm.openedTool = { OpenedTool("split", copy) }
        vm.split(copy, SplitMode.PAGE_RANGES, "90-95", 1)
        finished("Split")
        assertNotNull("pages it does not have", vm.failure.value)

        val failed = vm.ranTool.value?.uri ?: copy
        vm.clearFailure(); vm.openedTool = { OpenedTool("repair", copy) }; vm.repair(failed)
        finished("Repair")
        assertNull("Repair could not read the copy: ${vm.failure.value}", vm.failure.value)
        val protection = PdfSecurity.protection(vm.result.value!!.outputFile)
        assertEquals("locked again with the password typed", com.example.scanpro.imaging.PdfProtection.PASSWORD_REQUIRED, protection)
    }
}
