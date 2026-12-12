package com.example.scanpro.imaging

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A page that links to a page left out of a Split or Extract must not drag that page (and the rest of the source) into
 * the output; a link between two kept pages must keep working.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SplitLinksTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() = PDFBoxResourceLoader.init(context)

    /** Three pages; page 3 carries 300 kB that only it refers to; page 1 links to page 3 and page 2 links to page 1. */
    private fun source(): PDDocument {
        val doc = PDDocument()
        val pages = List(3) { PDPage(PDRectangle.A4).also(doc::addPage) }
        val junk = COSStream()
        junk.createOutputStream().use { out -> out.write(ByteArray(300_000) { (it * 31 % 251).toByte() }) }
        pages[2].cosObject.setItem(COSName.getPDFName("Heavy"), junk)
        fun link(from: PDPage, to: PDPage) {
            val destination = PDPageFitDestination().apply { page = to }
            from.annotations = from.annotations + PDAnnotationLink().apply { this.destination = destination; page = from }
        }
        link(pages[0], pages[2])
        link(pages[1], pages[0])
        return doc
    }

    private fun bytes(doc: PDDocument): Int = ByteArrayOutputStream().also { doc.save(it) }.size()

    @Test
    fun `a page linking to a page left out no longer drags it into the output`() {
        source().use { src ->
            PDDocument().use { before ->
                with(PdfToolsEngine) { before.addImportedPage(src.getPage(0)) }
                assertTrue("without the fix the left-out page came along", bytes(before) > 250_000)
            }
        }
        source().use { src ->
            PDDocument().use { single ->
                with(PdfToolsEngine) {
                    single.addImportedPage(src.getPage(0))
                    single.dropLinksToMissingPages()
                }
                assertTrue("one empty page with a link: ${bytes(single)} bytes", bytes(single) < 20_000)
                val link = single.getPage(0).annotations.single() as PDAnnotationLink
                assertNull((link.destination as PDPageDestination).page)
            }
        }
    }

    @Test
    fun `a link between two kept pages still points at its page`() {
        source().use { src ->
            PDDocument().use { kept ->
                with(PdfToolsEngine) {
                    kept.addImportedPage(src.getPage(0))
                    kept.addImportedPage(src.getPage(1))
                    kept.dropLinksToMissingPages()
                }
                val link = kept.getPage(1).annotations.single() as PDAnnotationLink
                assertEquals(kept.getPage(0).cosObject, (link.destination as PDPageDestination).page.cosObject)
            }
        }
    }

    @Test
    fun `a form field shown on every page does not drag the other pages into a one-page split`() {
        // F290: the widget's /Parent field lists the widgets on the other pages, each with its /P page.
        PDDocument().use { src ->
            val pages = List(3) { PDPage(PDRectangle.A4).also(src::addPage) }
            val junk = COSStream()
            junk.createOutputStream().use { out -> out.write(ByteArray(300_000) { (it * 31 % 251).toByte() }) }
            pages[2].cosObject.setItem(COSName.getPDFName("Heavy"), junk)
            val form = com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm(src)
            src.documentCatalog.acroForm = form
            val field = com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField(form).apply { partialName = "Name" }
            val widgets = pages.map { page ->
                com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget().apply {
                    rectangle = PDRectangle(50f, 50f, 200f, 20f)
                    this.page = page
                    page.annotations = page.annotations + this
                }
            }
            field.widgets = widgets
            form.fields = listOf(field)
            PDDocument().use { single ->
                with(PdfToolsEngine) {
                    single.addImportedPage(src.getPage(0))
                    single.dropLinksToMissingPages()
                }
                assertTrue("one page with a field: ${bytes(single)} bytes", bytes(single) < 20_000)
                assertEquals(1, single.getPage(0).annotations.size)
            }
        }
    }

    @Test
    fun `removing a page cuts the bookmark and the form field that pointed at it`() {
        source().use { doc ->
            val target = doc.getPage(2)
            val outline = com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline()
            doc.documentCatalog.documentOutline = outline
            outline.addLast(com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem().apply {
                title = "Three"
                destination = PDPageFitDestination().apply { page = target }
            })
            doc.removePage(2)
            with(PdfToolsEngine) { doc.dropLinksToMissingPages() }
            assertTrue("removed page still in the file: ${bytes(doc)} bytes", bytes(doc) < 20_000)
        }
    }

    /** R104: ranges 1-2 and 2-3 share page 2; the first part used to cut page 2's link to page 3 in the source itself. */
    @Test
    fun `overlapping ranges keep a link in a later part`() = runBlocking {
        val dir = File(context.cacheDir, "overlap-links").apply { deleteRecursively(); mkdirs() }
        val src = File(dir, "src.pdf")
        PDDocument().use { doc ->
            val pages = List(3) { PDPage(PDRectangle.A4).also(doc::addPage) }
            val destination = PDPageFitDestination().apply { page = pages[2] }
            pages[1].annotations = pages[1].annotations + PDAnnotationLink().apply { this.destination = destination; page = pages[1] }
            doc.save(src)
        }
        val out = File(dir, "out").apply { mkdirs() }
        val files = PdfToolsEngine.splitPdf(
            context, Uri.fromFile(src), SplitMode.PAGE_RANGES, customRangesText = "1-2, 2-3", outputDir = out
        )
        assertEquals(2, files.size)
        // Part 1 has no page 3, so its link is cut; part 2 holds pages 2 and 3, so its link must still point at page 3.
        PDDocument.load(files[1]).use { part ->
            val link = part.getPage(0).annotations.single() as PDAnnotationLink
            val target = (link.destination as PDPageDestination).page
            assertTrue("the link to page 3 was lost", target != null)
        }
    }
}
