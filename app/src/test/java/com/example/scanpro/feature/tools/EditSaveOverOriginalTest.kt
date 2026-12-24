package com.example.scanpro.feature.tools

import android.net.Uri
import android.os.Looper
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.FileRecycleBin
import com.example.scanpro.data.RecentPdfStore
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.ToolResultsStore
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * keep-2: Edit PDF's save over the original has the version before in Made with tools before it cuts the original off, and
 * moves it on to the Recycle bin once the save is done.
 */
class EditSaveOverOriginalTest : RepositoryTestBase() {
    private val results by lazy { ToolResultsStore(context) }
    private val bin by lazy { FileRecycleBin(context) }
    private val vm by lazy {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val notifications = AppNotifications(context, SettingsStore(context))
        PdfToolsViewModel(
            context, RecentPdfStore(context), results, ocr,
            OperationRunner(context, DocumentLibrary(repository, scope), scope, notifications), notifications, recycleBin = bin
        )
    }

    private fun pdf(name: String, pages: Int) = File(context.filesDir, name).also { f ->
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage()) }; doc.save(f) }
    }

    @Test fun theVersionBeforeIsInMadeWithToolsDuringTheWriteAndOnlyInTheBinAfterIt() {
        vm
        val original = pdf("invoice.pdf", 1)
        val before = original.readBytes()
        val edited = pdf("working copy.pdf", 2)
        val uri = Uri.fromFile(original)
        var listedAtWrite: List<ByteArray>? = null
        shadowOf(context.contentResolver).registerOutputStreamSupplier(uri) {
            listedAtWrite = results.items.value.map { it.file.readBytes() }
            original.outputStream()
        }

        vm.saveEditSession(Uri.fromFile(edited), null, "invoice", locked = false, notes = "", write = { _, _, _ -> error("nothing to write") }, overwrite = uri)
        val deadline = System.currentTimeMillis() + 30_000
        while ((vm.progress.value != null || (vm.result.value == null && vm.failure.value == null)) && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(20)
        }

        assertNull(vm.failure.value)
        assertArrayEquals("listed, whole, before the original is cut off", before, listedAtWrite!!.single())
        PDDocument.load(original).use { assertEquals(2, it.numberOfPages) }
        assertArrayEquals(before, bin.refresh().single().file.readBytes())
        assertEquals("only the edited file is left in Made with tools", listOf(vm.result.value!!.outputFile), results.items.value.map { it.file })
        assertTrue(results.items.value.single().file.isFile)
    }
}
