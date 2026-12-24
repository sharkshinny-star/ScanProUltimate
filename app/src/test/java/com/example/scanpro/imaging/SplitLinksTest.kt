package com.example.scanpro.imaging

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDNamedDestination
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

    /**
     * pdfout-1: page 1 of three links to page 3 by the name "sec2", once with /Dest and once with a GoTo action. The
     * page widths (from [width] up) tell the pages apart in an output.
     */
    private fun namedLinksFile(dir: File, name: String, width: Float, oldStyle: Boolean = false, byNumber: Boolean = false): File {
        val file = File(dir, name)
        PDDocument().use { doc ->
            val pages = List(3) { PDPage(PDRectangle(width + it, 800f)).also(doc::addPage) }
            val place = COSArray().apply {
                if (byNumber) add(COSInteger.get(2)) else add(pages[2])
                add(COSName.getPDFName("Fit"))
            }
            if (oldStyle) {
                doc.documentCatalog.cosObject.setItem(COSName.DESTS, COSDictionary().apply { setItem(COSName.getPDFName("sec2"), place) })
            } else {
                val leaf = COSDictionary().apply { setItem(COSName.NAMES, COSArray().apply { add(COSString("sec2")); add(place) }) }
                doc.documentCatalog.cosObject.setItem(COSName.NAMES, COSDictionary().apply { setItem(COSName.DESTS, leaf) })
            }
            fun named(target: String) = if (oldStyle) COSName.getPDFName(target) else COSString(target)
            val direct = PDAnnotationLink().apply { cosObject.setItem(COSName.DEST, named("sec2")) }
            val byAction = PDAnnotationLink().apply { action = PDActionGoTo().apply { cosObject.setItem(COSName.D, named("sec2")) } }
            val unknown = PDAnnotationLink().apply { cosObject.setItem(COSName.DEST, named("nowhere")) }
            pages[0].annotations = listOf(direct, byAction, unknown)
            doc.save(file)
        }
        return file
    }

    /** The widths of the pages the two named links on page [index] lead to; null for a link that leads nowhere. */
    private fun linkedWidths(doc: PDDocument, index: Int): List<Float?> {
        val links = doc.getPage(index).annotations.map { it as PDAnnotationLink }
        assertEquals(3, links.size)
        assertTrue("an unknown name is left as it is", links[2].destination is PDNamedDestination)
        val inFile = doc.pages.map { it.cosObject }
        return listOf(links[0].destination, (links[1].action as PDActionGoTo).destination).map { destination ->
            assertTrue("still a name: $destination", destination is PDPageDestination)
            (destination as PDPageDestination).page?.also { assertTrue("a page of the file", it.cosObject in inFile) }?.mediaBox?.width
        }
    }

    private fun namedDir(name: String) = File(context.cacheDir, name).apply { deleteRecursively(); mkdirs() }

    @Test
    fun `links to a named place work after a page is deleted`() = runBlocking {
        val dir = namedDir("named-organise")
        val sources = listOf(
            namedLinksFile(dir, "tree.pdf", 500f),
            namedLinksFile(dir, "old.pdf", 500f, oldStyle = true),
            namedLinksFile(dir, "number.pdf", 500f, byNumber = true)
        )
        for (src in sources) {
            val out = File(dir, "out-${src.name}")
            PdfToolsEngine.organizePages(context, Uri.fromFile(src), listOf(PageSpec(0), PageSpec(2)), out)
            PDDocument.load(out).use { assertEquals(src.name, listOf<Float?>(502f, 502f), linkedWidths(it, 0)) }
        }
        val extracted = File(dir, "extracted.pdf")
        PdfToolsEngine.extractPages(context, Uri.fromFile(sources[0]), listOf(0, 2), extracted)
        PDDocument.load(extracted).use { assertEquals(listOf<Float?>(502f, 502f), linkedWidths(it, 0)) }
    }

    @Test
    fun `merged and inserted files that use the same name each keep their own place`() = runBlocking {
        val dir = namedDir("named-merge")
        val first = Uri.fromFile(namedLinksFile(dir, "a.pdf", 500f))
        val second = Uri.fromFile(namedLinksFile(dir, "b.pdf", 600f))
        val merged = File(dir, "merged.pdf")
        PdfToolsEngine.mergePdfs(context, listOf(first, second), merged)
        val inserted = File(dir, "inserted.pdf")
        InsertPagesEngine.insertPages(context, first, List(3) { PageSpec(it) }, PageInsertion(second, null, 3), inserted)
        for (file in listOf(merged, inserted)) PDDocument.load(file).use {
            assertEquals(file.name, listOf<Float?>(502f, 502f), linkedWidths(it, 0))
            assertEquals(file.name, listOf<Float?>(602f, 602f), linkedWidths(it, 3))
        }
    }

    @Test
    fun `splitting cuts a named link to a page of another part and keeps one inside the part`() = runBlocking {
        val dir = namedDir("named-split")
        val src = Uri.fromFile(namedLinksFile(dir, "src.pdf", 500f))
        val singles = PdfToolsEngine.splitPdf(context, src, SplitMode.SINGLE_PAGES, outputDir = File(dir, "singles"))
        PDDocument.load(singles[0]).use {
            assertEquals(1, it.numberOfPages)
            assertEquals(listOf<Float?>(null, null), linkedWidths(it, 0))
        }
        // The second range is cut from a fresh load of the file (R104).
        val ranges = PdfToolsEngine.splitPdf(context, src, SplitMode.PAGE_RANGES, customRangesText = "1-2, 1-3", outputDir = File(dir, "ranges"))
        PDDocument.load(ranges[0]).use { assertEquals(listOf<Float?>(null, null), linkedWidths(it, 0)) }
        PDDocument.load(ranges[1]).use { assertEquals(listOf<Float?>(502f, 502f), linkedWidths(it, 0)) }
    }
}
