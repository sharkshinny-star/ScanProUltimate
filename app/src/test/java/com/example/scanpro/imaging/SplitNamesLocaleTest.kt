package com.example.scanpro.imaging

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppStrings
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** A09: Split names its parts in the phone's language. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "hi")
class SplitNamesLocaleTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun hindiPartNames() = runBlocking {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        val dir = File(context.cacheDir, "split-hi").apply { deleteRecursively(); mkdirs() }
        val src = File(dir, "Bill.pdf").also { f -> PDDocument().use { d -> repeat(4) { d.addPage(PDPage()) }; d.save(f) } }
        val parts = PdfToolsEngine.splitPdf(context, Uri.fromFile(src), SplitMode.EVERY_N_PAGES, everyNPages = 2, outputDir = File(dir, "out"))
        assertEquals(listOf("Bill भाग 1 पेज 1 से 2.pdf", "Bill भाग 2 पेज 3 से 4.pdf"), parts.map { it.name })
    }
}
