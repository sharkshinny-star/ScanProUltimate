package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** N11: Bates numbers, a prefix and a running number with leading zeros on every numbered page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BatesNumbersTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() = PDFBoxResourceLoader.init(context)

    @Test
    fun labelsRunFromTheStartWithLeadingZeros() {
        val bates = BatesConfig("ACME-", 7, 4)
        assertEquals("ACME-0007", bates.label(0))
        assertEquals("ACME-0009", bates.label(2))
        // Never cut short when the number outgrows its digits; at least one digit.
        assertEquals("123", BatesConfig("", 123, 2).label(0))
        assertEquals("5", BatesConfig("", 5, 0).label(0))
        assertEquals("X0000000001Y", BatesConfig("X", 1, 99, "Y").label(0))
    }

    @Test
    fun onlyWhatThePdfFontsCanWriteIsKept() {
        assertEquals("ncd  A_1/#", BatesConfig.clean("Ünïcödé 名 A_1/#"))
        assertEquals(BatesConfig.MAX_AFFIX, BatesConfig.clean("A".repeat(50)).length)
    }

    @Test
    fun everyNumberedPageGetsTheNextNumber() = runBlocking {
        val source = File(context.cacheDir, "bates_in.pdf")
        PDDocument().use { doc -> repeat(3) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(source) }
        val output = File(context.cacheDir, "bates_out.pdf")

        val result = PdfToolsEngine.addPageNumbers(
            context, Uri.fromFile(source), PageNumbersConfig(skipFirstPage = true, bates = BatesConfig("ACME", 41, 6)), output
        )

        PDDocument.load(output).use { doc ->
            val text = (1..3).map { page -> PDFTextStripper().apply { startPage = page; endPage = page }.getText(doc).trim() }
            assertFalse(text[0].contains("ACME"))
            assertEquals("ACME000041", text[1])
            assertEquals("ACME000042", text[2])
        }
        assertTrue(result.message, result.message.contains("ACME000041") && result.message.contains("ACME000042"))
    }
}
