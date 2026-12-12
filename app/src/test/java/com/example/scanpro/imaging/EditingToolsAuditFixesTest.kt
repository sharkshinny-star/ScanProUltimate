package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.UserFacingException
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
import com.tom_roush.pdfbox.text.PDFTextStripper
import android.net.Uri
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Fixes from the tools audit, part B (T41): each test failed before its fix. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class EditingToolsAuditFixesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "audit-b-fixes").apply { deleteRecursively(); mkdirs() }
    }

    // ---- B05: a form value must never be flattened in empty ----

    /** A one-field form as another app leaves it: the value stored, NeedAppearances set, no appearance drawn. */
    private fun formWithStoredValue(doc: PDDocument, value: String): PDPage {
        val page = PDPage(PDRectangle.A4).also { doc.addPage(it) }
        val form = PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }
        form.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }
        form.defaultAppearance = "/Helv 0 Tf 0 g"
        val field = PDTextField(form).apply { partialName = "name"; defaultAppearance = "/Helv 12 Tf 0 g" }
        val widget = field.widgets.first().apply { rectangle = PDRectangle(50f, 700f, 200f, 20f); this.page = page }
        form.fields.add(field)
        page.annotations = listOf<PDAnnotation>(widget)
        field.cosObject.setString(COSName.V, value)
        form.needAppearances = true
        return page
    }

    @Test
    fun flattenRefusesAValueItCannotDrawInsteadOfLosingIt() {
        PDDocument().use { doc ->
            val page = formWithStoredValue(doc, "नमस्ते")
            try {
                PdfCleanupTools.flattenDocument(doc)
                fail("a value Helvetica cannot draw was flattened (it would have been lost)")
            } catch (expected: UserFacingException) {
            }
            // Nothing was changed: the field and its value are still there for a viewer to show.
            val form = assertNotNull(doc.documentCatalog.acroForm).let { doc.documentCatalog.acroForm!! }
            assertEquals("नमस्ते", form.getField("name").valueAsString)
            assertEquals(1, page.annotations.size)
        }
    }

    @Test
    fun flattenDrawsAStoredValueThatHasNoAppearanceYet() {
        PDDocument().use { doc ->
            formWithStoredValue(doc, "Ada Lovelace")
            val count = PdfCleanupTools.flattenDocument(doc)
            assertEquals(1, count.fields)
            val saved = File(dir, "flat.pdf").also { doc.save(it) }
            PDDocument.load(saved).use { assertTrue(PDFTextStripper().getText(it).contains("Ada Lovelace")) }
        }
    }

    @Test
    fun fillFormsWithFlattenRefusesAStoredValueItCannotDraw() = runBlocking {
        val source = File(dir, "filled-elsewhere.pdf")
        PDDocument().use { doc -> formWithStoredValue(doc, "नमस्ते"); doc.save(source) }
        val out = File(dir, "out.pdf")
        try {
            PdfFormEngine.fill(context, Uri.fromFile(source), emptyMap(), flatten = true, outputFile = out)
            fail("the stored Hindi answer was flattened away")
        } catch (expected: UserFacingException) {
        }
        assertTrue(!out.exists() || out.length() == 0L)
    }

    // ---- B01: text redaction matches whole words ----

    private fun onePage(doc: PDDocument, text: String) {
        val page = PDPage(PDRectangle.A4).also { doc.addPage(it) }
        PDPageContentStream(doc, page).use {
            it.beginText(); it.setFont(PDType1Font.HELVETICA, 12f); it.newLineAtOffset(50f, 700f); it.showText(text); it.endText()
        }
    }

    @Test
    fun redactMatchesWholeWordsByDefault() {
        PDDocument().use { doc ->
            onePage(doc, "Ann sent the Annual planning report to ann")
            assertEquals(2, PdfRedactTools.findMatches(doc, listOf("Ann"), matchCase = false).size)
            assertEquals(1, PdfRedactTools.findMatches(doc, listOf("Ann"), matchCase = true).size)
            // The old behaviour stays available when asked for.
            assertEquals(4, PdfRedactTools.findMatches(doc, listOf("Ann"), matchCase = false, wholeWords = false).size)
        }
    }

    @Test
    fun wordBoundariesFollowTheNeedlesOwnEdges() {
        assertEquals(listOf(0), PdfRedactTools.occurrences("ann annual", "ann", wholeWords = true))
        assertEquals(listOf(3), PdfRedactTools.occurrences("a1 #12 #123", "#12", wholeWords = true))
        assertEquals(listOf(2), PdfRedactTools.occurrences("x (ann) y", "(ann)", wholeWords = true))
        // A Hindi vowel sign belongs to the word before it: "राम" is not found inside "रामा".
        assertEquals(emptyList<Int>(), PdfRedactTools.occurrences("रामा", "राम", wholeWords = true))
        assertEquals(listOf(0), PdfRedactTools.occurrences("राम जी", "राम", wholeWords = true))
    }

    @Test
    fun theWrittenFileCheckUsesTheSameWordRule() {
        val file = File(dir, "annual.pdf")
        PDDocument().use { doc -> onePage(doc, "The Annual report"); doc.save(file) }
        // A copied page that only says "Annual" is not a leak of the name "Ann"...
        PdfRedactTools.verifyRedacted(file, listOf("Ann"), wholeWords = true)
        // ...but a page that still says "Ann" on its own is.
        val leaked = File(dir, "ann.pdf")
        PDDocument().use { doc -> onePage(doc, "Signed: Ann"); doc.save(leaked) }
        try {
            PdfRedactTools.verifyRedacted(leaked, listOf("Ann"), wholeWords = true)
            fail("a whole-word leak passed the check")
        } catch (expected: UserFacingException) {
        }
    }

    // ---- B02: Add image fits the mark to every page, not only the first ----

    @Test
    fun addImageFitsEachPageItsOwnWay() {
        val portrait = PdfAddImageTools.Placement(0.5f, 0.5f, 0.9f)
        // A square mark sized on an A4 portrait page...
        val onPortrait = PdfAddImageTools.placementOn(portrait, 1f, 595f, 842f)
        assertEquals(0.9f, onPortrait.width, 1e-4f)
        // ...is made smaller on a landscape page so its height fits (before: 127% of the page height).
        val onLandscape = PdfAddImageTools.placementOn(portrait, 1f, 842f, 595f)
        val heightShare = onLandscape.width * 842f * 1f / 595f
        assertTrue("height share $heightShare", heightShare <= 1.0001f)
    }

    @Test
    fun addImageWritesAMixedPortraitAndLandscapeFile() {
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            doc.addPage(PDPage(PDRectangle(842f, 595f)))
            val marked = PdfAddImageTools.addToDocument(
                doc,
                PdfAddImageTools.Options(PdfAddImageTools.Mark.Stamp("APPROVED"), PdfAddImageTools.Placement(0.5f, 0.5f, 0.95f))
            )
            assertEquals(2, marked)
        }
    }

    // ---- B06, B07: Fill scanned forms reports overflow and never drops characters silently ----

    private val helveticaOnly = PdfFillScanTools.FontSource { listOf(PDType1Font.HELVETICA) }

    @Test
    fun placementSaysWhenTextStillDoesNotFit() {
        val box = PdfFillScanTools.FillEntry(0, 0.1f, 0.2f, 0.2f, 0.225f, "Jane")
        assertTrue(!PdfFillScanTools.placement(box, 595f, 842f) { it.length * 0.5f }.overflow)
        assertTrue(PdfFillScanTools.placement(box.copy(text = "12 Long Street, Big Town, Somewhere"), 595f, 842f) { it.length * 0.5f }.overflow)
    }

    @Test
    fun fillReportsAnswersThatRunPastTheirBoxAndLeftOutCharacters() {
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            val entries = listOf(
                PdfFillScanTools.FillEntry(0, 0.1f, 0.2f, 0.2f, 0.225f, "12 Long Street, Big Town, Somewhere"),
                PdfFillScanTools.FillEntry(0, 0.1f, 0.4f, 0.9f, 0.425f, "Paid ✓ 500")
            )
            val report = PdfFillScanTools.writeEntriesReport(doc, entries, helveticaOnly, shaper = null)
            assertEquals(2, report.written)
            assertEquals(1, report.overflowing)
            assertEquals(1, report.droppedChars)
        }
    }

    @Test
    fun textTheFontsCannotWriteIsDrawnFromThePhoneFontsFirst() {
        val outlines = object : PdfTextEditor.Shaper {
            var asked = ""
            override fun width(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean) = text.length * 0.5f
            override fun outline(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean): List<FloatArray> {
                asked = text; return listOf(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f))
            }
        }
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            val report = PdfFillScanTools.writeEntriesReport(
                doc, listOf(PdfFillScanTools.FillEntry(0, 0.1f, 0.4f, 0.9f, 0.425f, "Paid ✓ 500")), helveticaOnly, outlines
            )
            assertEquals(1, report.written)
            assertEquals(0, report.droppedChars)
            assertEquals("Paid ✓ 500", outlines.asked)
        }
    }

    // ---- A05: removing a page drops its bookmark (or points it at a kept child) ----

    @Test
    fun removingABlankPageDropsItsBookmark() = runBlocking {
        val source = File(dir, "chapters.pdf")
        PDDocument().use { doc ->
            repeat(3) { doc.addPage(PDPage(PDRectangle.A4)) }
            val outline = com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline()
            doc.documentCatalog.documentOutline = outline
            fun item(title: String, page: Int) = com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem().apply {
                this.title = title
                destination = com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination().apply { this.page = doc.getPage(page) }
            }
            outline.addLast(item("Chapter 1", 0))
            outline.addLast(item("Chapter 2", 1))
            // A part heading on the removed page with a section on a kept one: it now opens the section.
            outline.addLast(item("Part B", 1).also { it.addLast(item("Section B.1", 2)) })
            doc.save(source)
        }
        val out = File(dir, "kept.pdf")
        PdfCleanupTools.removePages(context, Uri.fromFile(source), setOf(1), out)
        PDDocument.load(out).use { doc ->
            val items = doc.documentCatalog.documentOutline!!.children().toList()
            assertEquals(listOf("Chapter 1", "Part B"), items.map { it.title })
            for (item in items) assertNotNull("${item.title} points at a page", item.findDestinationPage(doc))
            assertEquals(1, doc.pages.indexOf(items[1].findDestinationPage(doc)))
        }
    }
}

