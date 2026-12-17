package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppStrings
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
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

/**
 * #25: Compress to a custom size rebuilds pages from pictures drawn by Android's renderer, which shows no form values or
 * annotations. It draws a copy with them flattened in, as Redact does, and leaves no copy behind.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, shadows = [FakePdfRenderer::class, FakePdfRendererPage::class])
class CompressFlattensFirstTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        FakePdfRenderer.reset()
        dir = File(context.cacheDir, "compress-flat").apply { deleteRecursively(); mkdirs() }
    }

    private fun filledForm(name: String): File {
        val file = File(dir, name)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.LETTER).also { doc.addPage(it) }
            val form = PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }
            form.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }
            form.defaultAppearance = "/Helv 0 Tf 0 g"
            val field = PDTextField(form).apply { partialName = "name"; defaultAppearance = "/Helv 12 Tf 0 g" }
            val widget = field.widgets.first().apply { rectangle = PDRectangle(50f, 700f, 200f, 20f); this.page = page }
            form.fields.add(field)
            page.annotations = listOf<PDAnnotation>(widget)
            field.value = "Ada Lovelace"
            // Padding so a custom target below the file's size is allowed.
            val pad = com.tom_roush.pdfbox.cos.COSStream()
            pad.createOutputStream().use { it.write(ByteArray(40_000) { i -> (i * 31 % 251).toByte() }) }
            page.cosObject.setItem(COSName.getPDFName("Padding"), pad)
            doc.save(file)
        }
        return file
    }

    @Test
    fun `a custom size draws the pages from a flattened copy and removes it afterwards`() = runBlocking {
        val source = filledForm("form.pdf")
        FakePdfRenderer.pageSizes = listOf(612 to 792)
        val out = File(dir, "out.pdf")

        CompressPdfEngine.compressPdf(
            context, Uri.fromFile(source), CompressionPreset.BALANCED, out, customTargetBytes = source.length() / 2
        )

        assertTrue(FakePdfRenderer.openedFiles.toString(), FakePdfRenderer.openedFiles.isNotEmpty())
        assertTrue(FakePdfRenderer.openedFiles.toString(), FakePdfRenderer.openedFiles.all { it.contains("_flat_") })
        assertTrue(dir.walkTopDown().none { it.name.contains("_flat_") })
        assertTrue(context.cacheDir.walkTopDown().none { it.name.contains("_flat_") })
    }

    @Test
    fun `a PDF with nothing to flatten is still drawn as it is`() = runBlocking {
        val source = File(dir, "plain.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.LETTER).also { doc.addPage(it) }
            PDPageContentStream(doc, page).use { it.addRect(10f, 10f, 100f, 100f); it.fill() }
            val pad = com.tom_roush.pdfbox.cos.COSStream()
            pad.createOutputStream().use { it.write(ByteArray(40_000) { i -> (i * 31 % 251).toByte() }) }
            page.cosObject.setItem(COSName.getPDFName("Padding"), pad)
            doc.save(source)
        }
        FakePdfRenderer.pageSizes = listOf(612 to 792)

        CompressPdfEngine.compressPdf(
            context, Uri.fromFile(source), CompressionPreset.BALANCED, File(dir, "plain-out.pdf"), customTargetBytes = source.length() / 2
        )

        assertTrue(FakePdfRenderer.openedFiles.isNotEmpty())
        assertEquals(emptyList<String>(), FakePdfRenderer.openedFiles.filter { it.contains("_flat_") })
    }
}
