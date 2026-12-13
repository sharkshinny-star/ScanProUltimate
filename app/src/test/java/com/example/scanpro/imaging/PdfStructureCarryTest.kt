package com.example.scanpro.imaging

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R94: Merge and Extract keep the bookmarks and the form of the files they copy pages from. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfStructureCarryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @get:Rule val folder = TemporaryFolder()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    /** [pages] pages, a bookmark per page ("<label> n"), and one text field "Name" on the first page. */
    private fun source(name: String, label: String, pages: Int): File {
        val file = folder.newFile(name)
        PDDocument().use { doc ->
            val list = List(pages) { PDPage(PDRectangle.A4).also(doc::addPage) }
            val outline = PDDocumentOutline()
            doc.documentCatalog.documentOutline = outline
            list.forEachIndexed { i, page ->
                outline.addLast(PDOutlineItem().apply { title = "$label ${i + 1}"; destination = PDPageFitDestination().apply { this.page = page } })
            }
            val form = PDAcroForm(doc)
            doc.documentCatalog.acroForm = form
            form.defaultResources = com.tom_roush.pdfbox.pdmodel.PDResources().apply {
                put(com.tom_roush.pdfbox.cos.COSName.getPDFName("Helv"), com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA)
            }
            form.defaultAppearance = "/Helv 0 Tf 0 g"
            val field = PDTextField(form).apply { partialName = "Name" }
            val widget = PDAnnotationWidget().apply { rectangle = PDRectangle(50f, 50f, 200f, 20f); page = list[0] }
            list[0].annotations = listOf(widget)
            field.widgets = listOf(widget)
            form.fields = listOf(field)
            field.value = label
            doc.save(file)
        }
        return file
    }

    @Test fun mergeKeepsEachFilesBookmarksAndBothFormsFields() = runBlocking {
        val a = source("a.pdf", "A", 2)
        val b = source("b.pdf", "B", 1)
        val out = File(folder.root, "merged.pdf")
        PdfToolsEngine.mergePdfs(context, listOf(Uri.fromFile(a), Uri.fromFile(b)), out)
        PDDocument.load(out).use { doc ->
            val items = doc.documentCatalog.documentOutline.children().toList()
            assertEquals(listOf("A 1", "A 2", "B 1"), items.map { it.title })
            assertEquals(listOf(0, 1, 2), items.map { doc.pages.indexOf(it.findDestinationPage(doc)) })
            val fields = doc.documentCatalog.acroForm.fields
            assertEquals(listOf("Name", "Name_2"), fields.map { it.partialName })
            assertEquals(listOf("A", "B"), fields.map { it.valueAsString })
        }
    }

    @Test fun extractKeepsOnlyBookmarksToTheChosenPages() = runBlocking {
        val src = source("c.pdf", "C", 3)
        val out = File(folder.root, "extracted.pdf")
        PdfToolsEngine.extractPages(context, Uri.fromFile(src), listOf(1, 2), out)
        PDDocument.load(out).use { doc ->
            val items = doc.documentCatalog.documentOutline.children().toList()
            assertEquals(listOf("C 2", "C 3"), items.map { it.title })
            assertEquals(listOf(0, 1), items.map { doc.pages.indexOf(it.findDestinationPage(doc)) })
            // The field sits on page 1, which was left out: no form comes along.
            assertEquals(null, doc.documentCatalog.acroForm)
        }
    }
}
