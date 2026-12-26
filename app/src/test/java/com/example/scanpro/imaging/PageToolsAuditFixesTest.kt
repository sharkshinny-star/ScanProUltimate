package com.example.scanpro.imaging

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Fixes from audit A (T40): Insert pages keeps bookmarks and fields (A02); Extract keeps the chosen turns (A01). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PageToolsAuditFixesTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "page-tools-audit").apply { deleteRecursively(); mkdirs() }
    }

    /** Three pages; a bookmark to page 2; a text field on page 1. */
    private fun formWithBookmark(): File = File(dir, "base.pdf").also { f ->
        PDDocument().use { doc ->
            val pages = List(3) { PDPage(PDRectangle.A4).also(doc::addPage) }
            val form = PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }
            form.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }
            form.defaultAppearance = "/Helv 0 Tf 0 g"
            val field = PDTextField(form).apply { partialName = "name"; defaultAppearance = "/Helv 12 Tf 0 g" }
            val widget = field.widgets.first().apply { rectangle = PDRectangle(50f, 700f, 200f, 20f); page = pages[0] }
            form.fields.add(field)
            pages[0].annotations = listOf(widget)
            val outline = PDDocumentOutline()
            outline.addLast(PDOutlineItem().apply { title = "Chapter 2"; destination = PDPageFitDestination().apply { page = pages[1] } })
            doc.documentCatalog.documentOutline = outline
            doc.save(f)
        }
    }

    @Test
    fun insertingPagesKeepsBookmarksAndFormFields() = runBlocking {
        val base = formWithBookmark()
        val extra = File(dir, "extra.pdf").also { f -> PDDocument().use { it.addPage(PDPage()); it.save(f) } }
        val out = File(dir, "inserted.pdf")
        val specs = listOf(PageSpec(0), PageSpec(1), PageSpec(2))
        InsertPagesEngine.insertPages(context, Uri.fromFile(base), specs, PageInsertion(Uri.fromFile(extra), null, 3), out)
        PDDocument.load(out).use { doc ->
            assertEquals(4, doc.numberOfPages)
            val item = doc.documentCatalog.documentOutline?.firstChild
            assertEquals("Chapter 2", item?.title)
            assertEquals(1, doc.pages.indexOf(item!!.findDestinationPage(doc)))
            val fields = doc.documentCatalog.acroForm?.fields.orEmpty()
            assertEquals(listOf("name"), fields.map { it.partialName })
            // The widget on page 1 is still the field's widget, so the form can be filled.
            val widget = doc.getPage(0).annotations.single()
            assertNotNull(widget.cosObject.getDictionaryObject(COSName.PARENT) ?: widget.cosObject.getDictionaryObject(COSName.T))
        }
    }

    @Test
    fun extractKeepsTheTurnsChosenOnScreen() = runBlocking {
        val src = File(dir, "plain.pdf").also { f ->
            PDDocument().use { doc ->
                repeat(3) { doc.addPage(PDPage(PDRectangle.A4)) }
                doc.getPage(2).rotation = 270
                doc.save(f)
            }
        }
        val out = File(dir, "extracted.pdf")
        PdfToolsEngine.extractPages(context, Uri.fromFile(src), listOf(1, 2), out, rotations = mapOf(0 to 90, 1 to 90, 2 to 180))
        PDDocument.load(out).use { doc ->
            assertEquals(listOf(90, 90), doc.pages.map { it.rotation }) // 0 + 90, and 270 + 180 = 450 → 90
        }
    }

    @Test
    fun rotateRefusesNothingTurnedAndAnglesOffAQuarterTurn() = runBlocking {
        val src = File(dir, "rotate.pdf").also { f -> PDDocument().use { doc -> repeat(2) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(f) } }
        fun refused(rotations: Map<Int, Int>, expected: Int) {
            val out = File(dir, "rotated.pdf").apply { delete() }
            try {
                runBlocking { PdfToolsEngine.rotatePages(context, Uri.fromFile(src), rotations, out) }
                org.junit.Assert.fail("Rotate saved a copy for $rotations")
            } catch (e: com.example.scanpro.core.text.UserFacingException) {
                assertEquals(expected, e.messageRes)
            }
            org.junit.Assert.assertFalse(out.exists())
        }
        refused(emptyMap(), com.example.scanpro.R.string.pages_org_turn_one)
        refused(mapOf(0 to 0, 1 to 360), com.example.scanpro.R.string.pages_org_turn_one)
        refused(mapOf(0 to 45), com.example.scanpro.R.string.tools_err_rotate_quarter_turns)
        val out = File(dir, "rotated.pdf")
        PdfToolsEngine.rotatePages(context, Uri.fromFile(src), mapOf(0 to 0, 1 to -90), out)
        PDDocument.load(out).use { doc -> assertEquals(listOf(0, 270), doc.pages.map { it.rotation }) }
    }

    /** Two pages; a Helvetica text field on page 1 holding [value], drawn by the viewer (no appearance stream). */
    private fun formHolding(value: String): File = File(dir, "form_${value.hashCode()}.pdf").also { f ->
        PDDocument().use { doc ->
            val pages = List(2) { PDPage(PDRectangle.A4).also(doc::addPage) }
            val form = PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }
            form.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }
            form.defaultAppearance = "/Helv 0 Tf 0 g"
            val field = PDTextField(form).apply { partialName = "name"; defaultAppearance = "/Helv 12 Tf 0 g" }
            val widget = field.widgets.first().apply { rectangle = PDRectangle(50f, 700f, 200f, 20f); page = pages[0] }
            form.fields.add(field)
            pages[0].annotations = listOf(widget)
            field.cosObject.setString(COSName.V, value)
            form.needAppearances = true
            doc.save(f)
        }
    }

    @Test
    fun nUpRefusesAnAnswerItCannotDrawInsteadOfLosingIt() = runBlocking {
        com.example.scanpro.core.text.AppStrings.init(context)
        val out = File(dir, "nup.pdf")
        try {
            PdfNupTools.nup(context, Uri.fromFile(formHolding("नमस्ते")), 2, out)
            org.junit.Assert.fail("N-up saved a sheet without the answer")
        } catch (expected: com.example.scanpro.core.text.UserFacingException) {
        }
        org.junit.Assert.assertFalse(out.exists())
        // A Latin answer is drawn into the sheet as before.
        PdfNupTools.nup(context, Uri.fromFile(formHolding("Ada")), 2, out)
        PDDocument.load(out).use { doc ->
            org.junit.Assert.assertTrue(com.tom_roush.pdfbox.text.PDFTextStripper().getText(doc).contains("Ada"))
        }
    }

    @Test
    fun headerFooterRunAgainReplacesItsOwnLine() = runBlocking {
        val src = File(dir, "body.pdf").also { f ->
            PDDocument().use { doc ->
                val page = PDPage(PDRectangle.A4).also(doc::addPage)
                com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page).use { cs ->
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 400f); cs.showText("Body text"); cs.endText()
                }
                doc.save(f)
            }
        }
        fun text(file: File) = PDDocument.load(file).use { com.tom_roush.pdfbox.text.PDFTextStripper().getText(it) }
        val first = File(dir, "hf1.pdf")
        PdfHeaderFooterTools.headerFooter(context, Uri.fromFile(src), PdfHeaderFooterTools.HeaderFooterConfig(headerText = "Draft one"), first)
        val second = File(dir, "hf2.pdf")
        PdfHeaderFooterTools.headerFooter(context, Uri.fromFile(first), PdfHeaderFooterTools.HeaderFooterConfig(headerText = "Final"), second)
        val replaced = text(second)
        org.junit.Assert.assertTrue(replaced, replaced.contains("Final") && !replaced.contains("Draft one") && replaced.contains("Body text"))
        // Adding only a footer later keeps the header.
        val third = File(dir, "hf3.pdf")
        PdfHeaderFooterTools.headerFooter(context, Uri.fromFile(second), PdfHeaderFooterTools.HeaderFooterConfig(footerText = "Footer line"), third)
        val both = text(third)
        org.junit.Assert.assertTrue(both, both.contains("Final") && both.contains("Footer line") && both.contains("Body text"))
    }

    /** tools-pdf-pages-3: running Watermark again with replace swaps the earlier mark on the chosen pages only. */
    @Test
    fun watermarkRunAgainReplacesItsOwnMarkOnTheChosenPages() = runBlocking {
        val src = File(dir, "wm_body.pdf").also { f ->
            PDDocument().use { doc ->
                repeat(2) {
                    val page = PDPage(PDRectangle.A4).also(doc::addPage)
                    com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page).use { cs ->
                        cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f); cs.showText("Body text"); cs.endText()
                    }
                }
                doc.save(f)
            }
        }
        fun pageText(file: File, page: Int) = PDDocument.load(file).use {
            com.tom_roush.pdfbox.text.PDFTextStripper().apply { startPage = page; endPage = page }.getText(it)
        }
        // Level marks, so the text stripper reads each word whole.
        fun mark(text: String, range: String = "", replace: Boolean = false) =
            WatermarkConfig(text, angleDegrees = 0f, centerY = 0.3f, pageRange = range, replaceExisting = replace)
        val draft = File(dir, "wm_draft.pdf")
        PdfToolsEngine.watermarkPdf(context, Uri.fromFile(src), mark("DRAFT"), draft)
        assertEquals(2, PDDocument.load(draft).use { PdfStampTools.scanWatermarks(it)?.labelledPages })

        val replaced = File(dir, "wm_final.pdf")
        PdfToolsEngine.watermarkPdf(context, Uri.fromFile(draft), mark("FINAL", replace = true), replaced)
        for (p in 1..2) {
            val t = pageText(replaced, p)
            org.junit.Assert.assertTrue(t, t.contains("FINAL") && !t.contains("DRAFT") && t.contains("Body text"))
        }

        // A page range replaces only on those pages; the other page keeps its earlier mark.
        val ranged = File(dir, "wm_ranged.pdf")
        PdfToolsEngine.watermarkPdf(context, Uri.fromFile(draft), mark("FINAL", range = "2", replace = true), ranged)
        val first = pageText(ranged, 1)
        val second = pageText(ranged, 2)
        org.junit.Assert.assertTrue(first, first.contains("DRAFT") && !first.contains("FINAL") && first.contains("Body text"))
        org.junit.Assert.assertTrue(second, second.contains("FINAL") && !second.contains("DRAFT") && second.contains("Body text"))

        // Without replace, both marks stay, as before.
        val stacked = File(dir, "wm_stacked.pdf")
        PdfToolsEngine.watermarkPdf(context, Uri.fromFile(draft), mark("FINAL"), stacked)
        val both = pageText(stacked, 1)
        org.junit.Assert.assertTrue(both, both.contains("FINAL") && both.contains("DRAFT"))
    }

    /** A [pages]-page PDF with ScanPro's own labelled watermark on every page. */
    private fun watermarked(pages: Int): File {
        val src = File(dir, "wm_long_src.pdf").also { f ->
            PDDocument().use { doc ->
                repeat(pages) {
                    val page = PDPage(PDRectangle.A4).also(doc::addPage)
                    com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page).use { cs ->
                        cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f); cs.showText("Body text"); cs.endText()
                    }
                }
                doc.save(f)
            }
        }
        val out = File(dir, "wm_long.pdf")
        runBlocking { PdfToolsEngine.watermarkPdf(context, Uri.fromFile(src), WatermarkConfig("DRAFT"), out) }
        return out
    }

    /** tools-pdf-pages-4: Remove watermark reports each page it reads, in order, instead of only 1 of 2 and 2 of 2. */
    @Test
    fun removeWatermarkReportsEveryPageInOrder() = runBlocking {
        val src = watermarked(12)
        val steps = ArrayList<Pair<Int, Int>>()
        val out = File(dir, "wm_long_clean.pdf")
        PdfStampTools.removeWatermarkFile(context, Uri.fromFile(src), out, onProgress = { current, total, _ -> steps += current to total })
        assertEquals((1..12).map { it to 12 }, steps)
        org.junit.Assert.assertTrue(out.exists())
    }

    /** tools-pdf-pages-4: Cancel stops Remove watermark between pages and leaves no output file. */
    @Test
    fun removeWatermarkStopsWhenCancelledMidScan() = runBlocking {
        val src = watermarked(12)
        val out = File(dir, "wm_long_cancelled.pdf")
        var calls = 0
        var thrown: Throwable? = null
        lateinit var job: kotlinx.coroutines.Job
        // Started only once [job] is set: the work cancels it from another thread.
        job = launch(kotlinx.coroutines.Dispatchers.Default, kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                PdfStampTools.removeWatermarkFile(context, Uri.fromFile(src), out, onProgress = { _, _, _ ->
                    if (++calls == 3) job.cancel()
                })
            } catch (t: Throwable) {
                thrown = t
            }
        }
        job.join()
        org.junit.Assert.assertTrue("ended with $thrown", thrown is kotlinx.coroutines.CancellationException || thrown is InterruptedException)
        assertEquals(3, calls)
        org.junit.Assert.assertFalse(out.exists())
    }

    @Test fun singlePageSplitPadsToTheCountsWidth() {
        assertEquals(3, PdfToolsEngine.pageNumberWidth(12))
        assertEquals(3, PdfToolsEngine.pageNumberWidth(999))
        assertEquals(4, PdfToolsEngine.pageNumberWidth(1000))
        assertEquals(4, PdfToolsEngine.pageNumberWidth(1200))
    }

    @Test fun singlePageSplitNamesSortInPageOrder() = runBlocking {
        val src = File(dir, "twelve.pdf")
        PDDocument().use { doc -> repeat(12) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(src) }
        val out = File(dir, "split-out").apply { mkdirs() }
        val files = PdfToolsEngine.splitPdf(context, Uri.fromFile(src), SplitMode.SINGLE_PAGES, outputDir = out)
        assertEquals(12, files.size)
        assertEquals(files.map { it.name }, files.map { it.name }.sorted())
    }
}
