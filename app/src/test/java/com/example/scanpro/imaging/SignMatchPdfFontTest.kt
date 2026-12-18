package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Typeface
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.sign.SignPdfViewModel
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Sign PDF "Match PDF": text stamped in the PDF's own embedded font, real extractable text, picture fallback. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class SignMatchPdfFontTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "sign-match-test").apply { deleteRecursively(); mkdirs() }
    }

    private fun source(): File {
        val file = File(dir, "embedded.pdf")
        val ttf = File("src/main/res/font/roboto_regular.ttf")
        assertTrue("font file at ${ttf.absolutePath}", ttf.isFile)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val font = ttf.inputStream().use { PDType0Font.load(doc, it, false) }
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText(); cs.setFont(font, 12f); cs.newLineAtOffset(100f, 600f); cs.showText("Agreement between the parties"); cs.endText()
            }
            doc.save(file)
        }
        return file
    }

    private fun stampPicture(text: String): File {
        val bitmap = SignPdfViewModel.textStampBitmap(text, 0xFF111111.toInt(), Typeface.DEFAULT)
        return File(dir, "stamp_${text.hashCode()}.png").also { ImageProcessor.saveSignature(bitmap, it) }
    }

    private fun placement(text: String) =
        SignPlacement(0, stampPicture(text), 0.5f, 0.29f, 0.3f, 0f, text, 0xFF111111.toInt(), false)

    @Test fun matchPdfWritesRealTextInThePdfsOwnEmbeddedFont() = runBlocking {
        val output = File(dir, "out.pdf")
        SignPdfEngine.stamp(source(), listOf(placement("Signed Ravi")), output)
        PDDocument.load(output).use { doc ->
            val text = PDFTextStripper().getText(doc)
            assertTrue("extractable: $text", text.contains("Signed Ravi"))
            val resources = doc.getPage(0).resources
            val fonts = resources.fontNames.map { resources.getFont(it) }
            assertTrue("fonts ${fonts.map { it.name }}", fonts.isNotEmpty() && fonts.all { it.name.contains("Roboto", ignoreCase = true) })
            assertTrue("embedded", fonts.all { it.isEmbedded })
        }
    }

    @Test fun charactersTheFontCannotShowFallBackToThePictureNeverBoxes() = runBlocking {
        val output = File(dir, "out2.pdf")
        SignPdfEngine.stamp(source(), listOf(placement("हस्ताक्षर")), output)
        PDDocument.load(output).use { doc ->
            val resources = doc.getPage(0).resources
            assertTrue("the picture is drawn instead", resources.xObjectNames.any { resources.isImageXObject(it) })
            assertTrue("no Hindi text drawn in a font without it", !PDFTextStripper().getText(doc).contains("हस्ताक्षर"))
        }
    }

    @Test fun theFamilyIsGuessedFromTheFontName() {
        assertEquals(PdfTextEditor.Family.SERIF, PdfTextEditor.familyOfName("ABCDEF+TimesNewRomanPSMT"))
        assertEquals(PdfTextEditor.Family.MONO, PdfTextEditor.familyOfName("Courier-Bold"))
        assertEquals(PdfTextEditor.Family.SANS, PdfTextEditor.familyOfName("ABCDEF+Roboto-Regular"))
    }
}
