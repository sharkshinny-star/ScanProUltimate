package com.example.scanpro.imaging

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** A08: page numbers can leave the skipped cover out of the count. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PageNumberCoverTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun numbersWithAndWithoutTheCover() {
        assertEquals(2 to 10, PageNumberGeometry.numberFor(1, 10, skipFirst = true, countCover = true))
        assertEquals(1 to 9, PageNumberGeometry.numberFor(1, 10, skipFirst = true, countCover = false))
        assertEquals(1 to 10, PageNumberGeometry.numberFor(0, 10, skipFirst = false, countCover = false))
        assertEquals(10 to 10, PageNumberGeometry.numberFor(9, 10, skipFirst = false, countCover = true))
    }

    @Test
    fun theWrittenNumbersFollowTheChoice() = runBlocking {
        PDFBoxResourceLoader.init(context)
        val dir = File(context.cacheDir, "cover").apply { mkdirs() }
        val src = File(dir, "three.pdf").also { f -> PDDocument().use { d -> repeat(3) { d.addPage(PDPage()) }; d.save(f) } }
        val out = File(dir, "numbered.pdf")
        PdfToolsEngine.addPageNumbers(context, Uri.fromFile(src), PageNumbersConfig(skipFirstPage = true, countCover = false), out)
        PDDocument.load(out).use { doc ->
            fun text(page: Int) = PDFTextStripper().apply { startPage = page; endPage = page }.getText(doc).trim()
            assertEquals("", text(1))
            assertEquals("Page 1 of 2", text(2))
            assertEquals("Page 2 of 2", text(3))
        }
    }
}
