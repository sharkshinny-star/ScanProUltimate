package com.example.scanpro.imaging

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentNameDictionary
import com.tom_roush.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification
import com.tom_roush.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R94: Merge and Extract keep the bookmarks and the form of the files they copy pages from, hidden layers stay hidden and attached files are kept. */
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

    /**
     * One page with a form that asks readers to draw its answers, and whose text style and font (/F9) are set on the
     * form only. Field "First" holds a Hindi answer, which /F9 cannot draw: with [drawn] it has a look showing it.
     */
    private fun askingToDraw(name: String, drawn: Boolean): File {
        val file = folder.newFile(name)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            val form = PDAcroForm(doc)
            doc.documentCatalog.acroForm = form
            form.defaultResources = PDResources().apply { put(COSName.getPDFName("F9"), PDType1Font.TIMES_ROMAN) }
            form.defaultAppearance = "/F9 11 Tf 0 g"
            form.needAppearances = true
            val field = PDTextField(form).apply { partialName = "First" }
            val widget = field.widgets.first().apply { rectangle = PDRectangle(50f, 50f, 200f, 20f); this.page = page }
            page.annotations = listOf(widget)
            field.cosObject.setString(COSName.V, HINDI)
            if (drawn) {
                val look = PDAppearanceStream(doc).apply { bBox = PDRectangle(200f, 20f); resources = PDResources() }
                look.contentStream.createOutputStream().use { it.write("/Tx BMC /Im0 Do EMC".toByteArray()) }
                widget.appearance = PDAppearanceDictionary().also { it.setNormalAppearance(look) }
            }
            form.fields = listOf(field)
            doc.save(file)
        }
        return file
    }

    @Test fun mergeKeepsTheSecondFormsLookSettings() = runBlocking {
        val out = File(folder.root, "forms.pdf")
        // The third file asks for nothing, and must not undo what the second one needs.
        val files = listOf(source("f1.pdf", "A", 1), askingToDraw("f2.pdf", drawn = false), source("f3.pdf", "C", 1))
        PdfToolsEngine.mergePdfs(context, files.map(Uri::fromFile), out)
        PDDocument.load(out).use { doc ->
            val form = doc.documentCatalog.getAcroForm(null)
            assertTrue("the undrawn answer must still ask to be drawn", form.needAppearances)
            assertEquals("Times-Roman", form.defaultResources.getFont(COSName.getPDFName("F9"))?.name)
            assertEquals("Helvetica", form.defaultResources.getFont(COSName.getPDFName("Helv"))?.name)
            assertEquals("/Helv 0 Tf 0 g", form.defaultAppearance)
            val field = form.getField("First") as PDTextField
            assertEquals(HINDI, field.value)
            assertEquals("/F9 11 Tf 0 g", field.defaultAppearance)
        }
    }

    @Test fun mergeDoesNotAskForRedrawingWhenTheSecondFormsAnswersAreDrawn() = runBlocking {
        val out = File(folder.root, "drawn.pdf")
        val files = listOf(source("d1.pdf", "A", 1), askingToDraw("d2.pdf", drawn = true))
        PdfToolsEngine.mergePdfs(context, files.map(Uri::fromFile), out)
        PDDocument.load(out).use { doc ->
            val form = doc.documentCatalog.getAcroForm(null)
            assertFalse(form.needAppearances)
            assertEquals("/F9 11 Tf 0 g", (form.getField("First") as PDTextField).defaultAppearance)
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

    /**
     * Two pages; page 1 draws inside a layer called [layer], which is off when the file opens. With [startsOff] the
     * file says so by "all layers off" plus a second layer that is on, instead of listing the hidden one.
     */
    private fun layered(name: String, layer: String, startsOff: Boolean = false): File {
        val file = folder.newFile(name)
        PDDocument().use { doc ->
            fun group(title: String) = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.OCG)
                setString(COSName.NAME, title)
            }
            val hidden = group(layer)
            val shown = group("$layer shown")
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            doc.addPage(PDPage(PDRectangle.A4))
            page.resources = PDResources().apply {
                cosObject.setItem(COSName.PROPERTIES, COSDictionary().apply {
                    setItem(COSName.getPDFName("MC0"), hidden)
                    setItem(COSName.getPDFName("MC1"), shown)
                })
            }
            page.setContents(PDStream(doc, "/OC /MC0 BDC 0 0 100 100 re f EMC".byteInputStream()))
            fun list(vararg items: COSDictionary) = COSArray().apply { items.forEach(::add) }
            doc.documentCatalog.cosObject.setItem(COSName.OCPROPERTIES, COSDictionary().apply {
                setItem(COSName.OCGS, list(hidden, shown))
                setItem(COSName.D, COSDictionary().apply {
                    setItem(COSName.ORDER, list(hidden, shown))
                    if (startsOff) {
                        setItem(COSName.BASE_STATE, COSName.OFF)
                        setItem(COSName.ON, list(shown))
                    } else {
                        setItem(COSName.OFF, list(hidden))
                    }
                })
            })
            doc.save(file)
        }
        return file
    }

    /** The layers' states in [doc] agree with [layered] for the page at [index]: its MC0 is off and its MC1 is on. */
    private fun assertLayerStillHidden(doc: PDDocument, index: Int) {
        val properties = doc.documentCatalog.cosObject.getCOSDictionary(COSName.OCPROPERTIES)
        assertNotNull("the layer list is gone", properties)
        val config = properties.getCOSDictionary(COSName.D)
        val used = doc.getPage(index).resources.cosObject.getCOSDictionary(COSName.PROPERTIES)
        fun count(list: COSArray?, name: String) =
            (0 until (list?.size() ?: 0)).count { list!!.getObject(it) === used.getDictionaryObject(COSName.getPDFName(name)) }
        for (name in listOf("MC0", "MC1")) {
            assertEquals(1, count(properties.getCOSArray(COSName.OCGS), name))
            assertEquals(1, count(config.getCOSArray(COSName.ORDER), name))
        }
        val startsOff = config.getCOSName(COSName.BASE_STATE) == COSName.OFF
        fun isOff(name: String) = if (startsOff) count(config.getCOSArray(COSName.ON), name) == 0 else count(config.getCOSArray(COSName.OFF), name) == 1
        assertTrue("the hidden layer is shown", isOff("MC0"))
        assertFalse("the shown layer is hidden", isOff("MC1"))
    }

    @Test fun organiseExtractAndSplitKeepAHiddenLayerHidden() = runBlocking {
        val src = Uri.fromFile(layered("plan.pdf", "Prices"))
        val organised = File(folder.root, "organised.pdf")
        PdfToolsEngine.organizePages(context, src, listOf(PageSpec(0)), organised)
        PDDocument.load(organised).use { assertLayerStillHidden(it, 0) }
        val extracted = File(folder.root, "extracted.pdf")
        PdfToolsEngine.extractPages(context, src, listOf(0), extracted)
        PDDocument.load(extracted).use { assertLayerStillHidden(it, 0) }
        val splits = listOf(
            PdfToolsEngine.splitPdf(context, src, SplitMode.SINGLE_PAGES, outputDir = folder.newFolder("single")),
            PdfToolsEngine.splitPdf(context, src, SplitMode.EVERY_N_PAGES, everyNPages = 1, outputDir = folder.newFolder("every")),
            PdfToolsEngine.splitPdf(context, src, SplitMode.PAGE_RANGES, customRangesText = "1, 1-2", outputDir = folder.newFolder("ranges")),
            PdfToolsEngine.splitPdf(context, src, SplitMode.BY_SIZE, outputDir = folder.newFolder("size"), maxPartBytes = 100_000L)
        )
        splits.forEach { parts -> PDDocument.load(parts.first()).use { assertLayerStillHidden(it, 0) } }
        PDDocument.load(splits[2][1]).use { assertLayerStillHidden(it, 0) }
    }

    /** F910: a part of a PDF named the layers of the pages left out, which can say what was on them. */
    @Test fun aPartDoesNotNameTheLayersOfPagesLeftOut() = runBlocking {
        val both = File(folder.root, "both.pdf")
        PdfToolsEngine.mergePdfs(context, listOf(layered("one.pdf", "Prices"), layered("two.pdf", "Drafts")).map(Uri::fromFile), both)
        val src = Uri.fromFile(both)
        fun names(doc: PDDocument): String {
            val properties = doc.documentCatalog.cosObject.getCOSDictionary(COSName.OCPROPERTIES)
            fun of(list: COSArray?) = (0 until (list?.size() ?: 0)).map { (list!!.getObject(it) as COSDictionary).getString(COSName.NAME) }
            return "${of(properties.getCOSArray(COSName.OCGS))} ${of(properties.getCOSDictionary(COSName.D).getCOSArray(COSName.ORDER))}"
        }
        val extracted = File(folder.root, "part.pdf")
        PdfToolsEngine.extractPages(context, src, listOf(0), extracted)
        val organised = File(folder.root, "organised-part.pdf")
        PdfToolsEngine.organizePages(context, src, listOf(PageSpec(0)), organised)
        val split = PdfToolsEngine.splitPdf(context, src, SplitMode.SINGLE_PAGES, outputDir = folder.newFolder("parts"))
        for (part in listOf(extracted, organised, split.first())) PDDocument.load(part).use { doc ->
            assertEquals("[Prices, Prices shown] [Prices, Prices shown]", names(doc))
            assertLayerStillHidden(doc, 0)
        }
        assertFalse("a page without layers names none", split[1].readBytes().decodeToString().contains("OCProperties"))
    }

    @Test fun mergeKeepsEachFilesHiddenLayerHidden() = runBlocking {
        // Each pair: does the file say "all layers off" instead of naming the hidden one?
        for ((first, second) in listOf(false to false, false to true, true to false, true to true)) {
            val a = layered("a-$first-$second.pdf", "A", first)
            val b = layered("b-$first-$second.pdf", "B", second)
            val out = File(folder.root, "merged-$first-$second.pdf")
            PdfToolsEngine.mergePdfs(context, listOf(Uri.fromFile(a), Uri.fromFile(b)), out)
            PDDocument.load(out).use { doc ->
                assertLayerStillHidden(doc, 0)
                assertLayerStillHidden(doc, 2)
            }
        }
        // The first file has no layers at all.
        val out = File(folder.root, "merged-plain.pdf")
        val files = listOf(source("plain.pdf", "P", 1), layered("only.pdf", "Only"))
        PdfToolsEngine.mergePdfs(context, files.map(Uri::fromFile), out)
        PDDocument.load(out).use { assertLayerStillHidden(it, 1) }
    }

    /**
     * Two pages with "invoice.xml" ([text]) attached. With [nested] the list of attached files is a branch that holds the
     * file's leaf and itself (a loop), and the leaf also has a damaged entry. The catalogue marks the file as an e-invoice
     * does (/AF), once more than needed and, with [nested], after damaged entries.
     */
    private fun attached(name: String, text: String, nested: Boolean = false): File {
        val file = folder.newFile(name)
        PDDocument().use { doc ->
            repeat(2) { doc.addPage(PDPage(PDRectangle.A4)) }
            val invoice = PDComplexFileSpecification().apply {
                this.file = "invoice.xml"
                embeddedFile = PDEmbeddedFile(doc, text.byteInputStream())
                cosObject.setName("AFRelationship", "Alternative")
            }
            doc.documentCatalog.cosObject.setItem(AF, COSArray().apply {
                if (nested) { add(COSName.D); add(COSDictionary()) }
                add(invoice.cosObject); add(invoice.cosObject)
            })
            val tree = PDEmbeddedFilesNameTreeNode()
            if (nested) {
                val leaf = COSDictionary().apply {
                    setItem(COSName.NAMES, COSArray().apply {
                        add(COSString("broken")); add(COSName.D)
                        add(COSString("invoice.xml")); add(invoice.cosObject)
                    })
                }
                tree.cosObject.setItem(COSName.KIDS, COSArray().apply { add(leaf); add(tree.cosObject) })
            } else {
                tree.names = mapOf("invoice.xml" to invoice)
            }
            doc.documentCatalog.names = PDDocumentNameDictionary(doc.documentCatalog).apply { embeddedFiles = tree }
            doc.save(file)
        }
        return file
    }

    /** The attached files' names in [file]'s list, with their text. */
    private fun attachmentsOf(file: File): Map<String, String> = PDDocument.load(file).use { doc ->
        doc.documentCatalog.names?.embeddedFiles?.names.orEmpty().mapValues { it.value.embeddedFile.toByteArray().decodeToString() }
    }

    /** The names in [file]'s list of attached files that its catalogue's /AF marks, in /AF's order: each the same object as in the list. */
    private fun markedIn(file: File): List<String?> = PDDocument.load(file).use { doc ->
        val listed = doc.documentCatalog.names.embeddedFiles.names
        val marks = doc.documentCatalog.cosObject.getCOSArray(AF) ?: COSArray()
        (0 until marks.size()).map { i ->
            val mark = marks.getObject(i) as COSDictionary
            assertEquals("Alternative", mark.getNameAsString("AFRelationship"))
            listed.entries.firstOrNull { it.value.cosObject === mark }?.key
        }
    }

    @Test fun attachedInvoiceKeepsItsAssociatedFileMark() = runBlocking {
        val a = Uri.fromFile(attached("one.pdf", "<a/>"))
        val b = Uri.fromFile(attached("two.pdf", "<b/>", nested = true))
        val out = File(folder.root, "out.pdf")
        PdfToolsEngine.organizePages(context, a, listOf(PageSpec(0)), out)
        assertEquals(listOf("invoice.xml"), markedIn(out))
        PdfToolsEngine.organizePages(context, b, listOf(PageSpec(1)), out)
        assertEquals(listOf("invoice.xml"), markedIn(out))
        PdfToolsEngine.mergePdfs(context, listOf(a, b), out)
        assertEquals(listOf("invoice.xml", "invoice.xml_2"), markedIn(out))
        assertEquals(mapOf("invoice.xml" to "<a/>", "invoice.xml_2" to "<b/>"), attachmentsOf(out))
    }

    @Test fun organiseAndMergeKeepAttachedFiles() = runBlocking {
        val a = Uri.fromFile(attached("one.pdf", "<a/>"))
        val b = Uri.fromFile(attached("two.pdf", "<b/>", nested = true))
        val organised = File(folder.root, "organised.pdf")
        PdfToolsEngine.organizePages(context, a, listOf(PageSpec(0)), organised)
        assertEquals(mapOf("invoice.xml" to "<a/>"), attachmentsOf(organised))
        PdfToolsEngine.organizePages(context, b, listOf(PageSpec(0)), organised)
        assertEquals(mapOf("invoice.xml" to "<b/>"), attachmentsOf(organised))
        val merged = File(folder.root, "merged.pdf")
        PdfToolsEngine.mergePdfs(context, listOf(a, b), merged)
        assertEquals(mapOf("invoice.xml" to "<a/>", "invoice.xml_2" to "<b/>"), attachmentsOf(merged))
    }

    @Test fun insertPagesAndAddScanKeepAttachedFiles() = runBlocking {
        val base = Uri.fromFile(attached("base.pdf", "<a/>"))
        val inserted = File(folder.root, "inserted.pdf")
        val insertion = PageInsertion(Uri.fromFile(attached("extra.pdf", "<b/>")), rangeText = null, afterPosition = 2)
        InsertPagesEngine.insertPages(context, base, listOf(PageSpec(0), PageSpec(1)), insertion, inserted)
        assertEquals(mapOf("invoice.xml" to "<a/>", "invoice.xml_2" to "<b/>"), attachmentsOf(inserted))
        val scanned = File(folder.root, "scanned.pdf")
        addScan(base, scanned)
        assertEquals(mapOf("invoice.xml" to "<a/>"), attachmentsOf(scanned))
    }

    @Test fun insertPagesAndAddScanKeepHiddenLayersHidden() = runBlocking {
        val base = Uri.fromFile(layered("base.pdf", "Base"))
        val inserted = File(folder.root, "inserted.pdf")
        val insertion = PageInsertion(Uri.fromFile(layered("extra.pdf", "Extra")), rangeText = null, afterPosition = 2)
        InsertPagesEngine.insertPages(context, base, listOf(PageSpec(0), PageSpec(1)), insertion, inserted)
        PDDocument.load(inserted).use { doc ->
            assertLayerStillHidden(doc, 0)
            assertLayerStillHidden(doc, 2)
        }
        val scanned = File(folder.root, "scanned.pdf")
        addScan(base, scanned)
        PDDocument.load(scanned).use { assertLayerStillHidden(it, 0) }
    }

    /** Adds one scanned page to [base] and saves the result as [out]. */
    private suspend fun addScan(base: Uri, out: File) {
        val picture = folder.newFile("scan.png")
        picture.outputStream().use { Bitmap.createBitmap(40, 60, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Robolectric cannot run android.graphics.pdf: PDFBox writes the scan's page instead (as in AddScanEngineTest).
        val writer = PdfExporter.writeStep
        PdfExporter.writeStep = { _, destination, _, _, _, _, _, _, _, _, _ ->
            PDDocument().use { it.addPage(PDPage(PDRectangle.A4)); it.save(destination) }
            emptyList()
        }
        try {
            AddScanEngine.appendImages(context, base, listOf(Uri.fromFile(picture)), out)
        } finally {
            PdfExporter.writeStep = writer
        }
    }

    private companion object {
        val AF: COSName = COSName.getPDFName("AF")
        const val HINDI = "\u0928\u092E\u0938\u094D\u0924\u0947"
    }
}
