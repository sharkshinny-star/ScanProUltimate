package com.example.scanpro.feature.tools.pages

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PageNumbersConfig
import com.example.scanpro.imaging.PdfToolsEngine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Page numbers: the preview's temporary PDF has the pages and numbers that the confirmed output has, and it lives in the app cache. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PageNumbersPreviewTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun thePreviewAndTheConfirmedOutputHaveTheSamePagesAndNumbers() {
        PDFBoxResourceLoader.init(context)
        val dir = File(context.cacheDir, "pn-preview-test").apply { deleteRecursively(); mkdirs() }
        val source = File(dir, "in.pdf")
        PDDocument().use { d -> repeat(4) { d.addPage(PDPage(PDRectangle.A4)) }; d.save(source) }
        val config = PageNumbersConfig(skipFirstPage = true, countCover = false)
        val (preview, previewPages) = runBlocking { buildNumberedPreview(context, Uri.fromFile(source), config) }
        val confirmed = File(dir, "confirmed.pdf")
        val result = runBlocking { PdfToolsEngine.addPageNumbers(context, Uri.fromFile(source), config, confirmed) }
        assertTrue("temporary preview is in the app cache", preview.absolutePath.startsWith(context.cacheDir.absolutePath))
        assertEquals(result.pageCount, previewPages)
        fun text(f: File) = PDDocument.load(f).use { PDFTextStripper().getText(it).replace(Regex("\\s+"), " ").trim() }
        PDDocument.load(preview).use { assertEquals(4, it.numberOfPages) }
        assertEquals(text(confirmed), text(preview))
        assertTrue(preview.delete()) // the screen deletes it on confirm or back
    }
}
