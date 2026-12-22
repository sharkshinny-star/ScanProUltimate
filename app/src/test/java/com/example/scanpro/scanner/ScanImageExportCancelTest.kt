package com.example.scanpro.scanner

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Images (JPG)" and a scan discarded while the pictures are being written: nothing more goes to the user's folder. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ScanImageExportCancelTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val tree = Uri.parse("content://docs/tree/primary%3AScans")
    private val pages = (0 until 3).map { ScanImagePage(File("p$it.jpg"), CropQuad.DEFAULT, PageFilter.ORIGINAL, PageAdjustments()) }
    private val drawn = mutableListOf<String>()
    private val copied = mutableListOf<String>()

    /** Runs the export; [afterDraw] and [afterCopy] get the export's own job, to cancel it part-way. */
    private fun export(afterDraw: (Job) -> Unit = {}, afterCopy: (Job) -> Unit = {}): Pair<Int?, Job> {
        var written: Int? = null
        val job = runBlocking {
            launch {
                val me = currentCoroutineContext()[Job]!!
                written = exportScanJpegs(
                    app, pages, "Trip", tree,
                    copyToTree = { _, files, _ -> copied += files.map { it.name }; afterCopy(me); files.count { it.exists() } },
                    render = { _, out -> out.writeText("x"); drawn += out.name; afterDraw(me) }
                )
            }.also { it.join() }
        }
        return written to job
    }

    private fun workFolders() = app.cacheDir.listFiles().orEmpty().filter { it.name.startsWith("scan_jpg_") }

    @Test
    fun `every page is drawn and written in order`() {
        val (written, _) = export()
        assertEquals(3, written)
        assertEquals(listOf("Trip_1.jpg", "Trip_2.jpg", "Trip_3.jpg"), copied)
        assertTrue(workFolders().isEmpty())
    }

    @Test
    fun `cancelled after the first page nothing is written and the work folder goes`() {
        val (written, job) = export(afterDraw = { it.cancel() })
        assertTrue(job.isCancelled)
        assertEquals(null, written)
        assertEquals(listOf("Trip_1.jpg"), drawn)
        assertTrue("nothing reached the user's folder: $copied", copied.isEmpty())
        assertTrue(workFolders().isEmpty())
    }

    @Test
    fun `cancelled while writing stops before the next picture`() {
        val (written, _) = export(afterCopy = { it.cancel() })
        assertEquals(null, written)
        assertEquals(listOf("Trip_1.jpg"), copied)
        assertTrue(workFolders().isEmpty())
    }
}
