package com.example.scanpro.imaging

import android.app.Application
import android.net.Uri
import android.print.PrintAttributes
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.model.PdfPageSize
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageXYZDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Merge's page size: every page on one paper, scaled to fit and centred, the text, links and bookmarks moved with it;
 * and "Keep", which changes nothing. Also the paper Office to PDF asks the print engine for.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MergePageSizeTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val dir = File(context.cacheDir, "merge_size_${System.nanoTime()}").apply { mkdirs() }

    @Before fun setUp() { PDFBoxResourceLoader.init(context); com.example.scanpro.core.text.AppStrings.init(context) }
    @After fun tearDown() { dir.deleteRecursively() }

    /** A page with a word near two opposite corners of its visible box. */
    private class Sheet(val box: PDRectangle, val rotation: Int = 0, val prefix: String = "", val crop: PDRectangle? = null)

    private val upright = Sheet(PDRectangle.LETTER)
    private val wide = Sheet(PDRectangle(1000f, 500f))
    private val turned = Sheet(PDRectangle(500f, 1000f), rotation = 90)
    private val cropped = Sheet(PDRectangle(600f, 800f), crop = PDRectangle(50f, 100f, 400f, 600f))
    private val strayRestores = Sheet(PDRectangle(300f, 300f), prefix = "Q Q q\n")
    private val sheets = listOf(upright, wide, turned, cropped, strayRestores)

    private fun Sheet.seen() = (crop ?: box)
    private fun Sheet.near() = seen().let { it.lowerLeftX + 20f to it.lowerLeftY + 20f }
    private fun Sheet.far() = seen().let { it.upperRightX - 80f to it.upperRightY - 30f }

    private fun pdf(name: String, sheets: List<Sheet>, decorate: (PDDocument) -> Unit = {}): Uri {
        val file = File(dir, name)
        PDDocument().use { doc ->
            sheets.forEachIndexed { i, sheet ->
                val page = PDPage(sheet.box).apply { rotation = sheet.rotation; sheet.crop?.let { cropBox = it } }
                doc.addPage(page)
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.OVERWRITE, false).use { cs ->
                    if (sheet.prefix.isNotEmpty()) @Suppress("DEPRECATION") cs.appendRawCommands(sheet.prefix)
                    listOf("Near$i" to sheet.near(), "Far$i" to sheet.far()).forEach { (word, at) ->
                        cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(at.first, at.second); cs.showText(word); cs.endText()
                    }
                }
            }
            decorate(doc)
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    private fun merge(size: PdfPageSize, first: Uri = pdf("a.pdf", sheets), second: Uri = pdf("b.pdf", listOf(Sheet(PDRectangle.A4)))): Pair<File, PdfToolResult> = runBlocking {
        val out = File(dir, "out_$size.pdf")
        out to PdfToolsEngine.mergePdfs(context, listOf(first, second), out, options = MergeOptions(pageSize = size))
    }

    /** Where each word starts, in the page's own (unrotated) points, and its size there. */
    private fun words(doc: PDDocument, page: Int): Map<String, Triple<Float, Float, Float>> {
        val text = StringBuilder()
        val places = ArrayList<TextPosition>()
        object : PDFTextStripper() {
            // Collected across calls: on a turned page the stripper hands a word over in pieces.
            override fun writeString(string: String, positions: MutableList<TextPosition>) {
                positions.forEach { at -> text.append(at.unicode); repeat(at.unicode.length) { places += at } }
            }
        }.apply { startPage = page + 1; endPage = page + 1; sortByPosition = false }.getText(doc)
        return Regex("(Near|Far)\\d").findAll(text).associate { word -> places[word.range.first].textMatrix.let { word.value to Triple(it.translateX, it.translateY, it.scalingFactorX) } }
    }

    private fun check(size: PdfPageSize, short: Float, long: Float) {
        val (out, result) = merge(size)
        assertEquals(sheets.size + 1, result.pageCount)
        PDDocument.load(out).use { doc ->
            sheets.forEachIndexed { i, sheet ->
                val page = doc.getPage(i)
                val old = sheet.seen()
                val w = if (old.width > old.height) long else short
                val h = if (old.width > old.height) short else long
                assertEquals("page $i width", w, page.cropBox.width, 0.5f)
                assertEquals("page $i height", h, page.cropBox.height, 0.5f)
                assertEquals("the page's rotation stays", sheet.rotation, page.rotation)
                assertEquals(page.cropBox.width, page.mediaBox.width, 0.01f)
                // One scale both ways (not stretched), in the middle, and wholly on the paper (not cropped).
                val scale = minOf(w / old.width, h / old.height)
                val left = (w - old.width * scale) / 2f
                val bottom = (h - old.height * scale) / 2f
                val words = words(doc, i)
                listOf("Near$i" to sheet.near(), "Far$i" to sheet.far()).forEach { (word, was) ->
                    val at = requireNotNull(words[word]) { "$word can no longer be read on page $i: $words" }
                    assertEquals("$word x", left + (was.first - old.lowerLeftX) * scale, at.first, 0.6f)
                    assertEquals("$word y", bottom + (was.second - old.lowerLeftY) * scale, at.second, 0.6f)
                    assertTrue("$word on the paper", at.first in 0f..w && at.second in 0f..h)
                }
            }
        }
    }

    @Test fun everyPageOnA4() = check(PdfPageSize.A4, PDRectangle.A4.width, PDRectangle.A4.height)
    @Test fun everyPageOnLetter() = check(PdfPageSize.LETTER, 612f, 792f)
    @Test fun everyPageOnLegal() = check(PdfPageSize.LEGAL, 612f, 1008f)

    @Test fun keepIsTheDefaultAndChangesNothing() {
        assertEquals(PdfPageSize.AUTO, MergeOptions().pageSize)
        val first = pdf("k.pdf", sheets)
        val (out, result) = merge(PdfPageSize.AUTO, first)
        PDDocument.load(File(requireNotNull(first.path))).use { before ->
            PDDocument.load(out).use { after ->
                sheets.indices.forEach { i ->
                    val was = before.getPage(i)
                    val now = after.getPage(i)
                    assertEquals(was.cropBox.toString(), now.cropBox.toString())
                    assertEquals(was.mediaBox.toString(), now.mediaBox.toString())
                    assertArrayEquals("page $i's instructions", was.contents.readBytes(), now.contents.readBytes())
                }
            }
        }
        assertEquals("Merged 2 PDFs (6 pages in total)", result.message)
    }

    @Test fun linksAndBookmarksMoveWithTheirPage() {
        val first = pdf("links.pdf", listOf(wide)) { doc ->
            val page = doc.getPage(0)
            page.annotations = listOf(PDAnnotationLink().apply {
                rectangle = PDRectangle(100f, 200f, 300f, 50f)
                action = PDActionURI().apply { uri = "https://example.com/" }
            })
            doc.documentCatalog.documentOutline = PDDocumentOutline().apply {
                addLast(PDOutlineItem().apply { title = "Start"; destination = PDPageXYZDestination().apply { this.page = page; left = 100; top = 400 } })
            }
        }
        val (out, _) = merge(PdfPageSize.A4, first)
        PDDocument.load(out).use { doc ->
            val s = PDRectangle.A4.height / 1000f
            val bottom = (PDRectangle.A4.width - 500f * s) / 2f
            val link = doc.getPage(0).annotations.single() as PDAnnotationLink
            assertEquals(100f * s, link.rectangle.lowerLeftX, 0.1f)
            assertEquals(bottom + 200f * s, link.rectangle.lowerLeftY, 0.1f)
            assertEquals(400f * s, link.rectangle.upperRightX, 0.1f)
            assertEquals("https://example.com/", (link.action as PDActionURI).uri)
            val place = doc.documentCatalog.documentOutline.firstChild.destination as PDPageXYZDestination
            assertEquals(100f * s, place.left.toFloat(), 1f)
            assertEquals(bottom + 400f * s, place.top.toFloat(), 1f)
        }
    }

    @Test fun aPagesOwnPatternsKeepTheirPlace() {
        val name = COSName.getPDFName("P0")
        val first = pdf("pattern.pdf", listOf(wide)) { doc ->
            val pattern = COSDictionary().apply {
                setInt(COSName.getPDFName("PatternType"), 2)
                setItem(COSName.MATRIX, COSArray().apply { listOf(1f, 0f, 0f, 1f, 50f, 60f).forEach { add(COSFloat(it)) } })
            }
            doc.getPage(0).resources.cosObject.setItem(COSName.PATTERN, COSDictionary().apply { setItem(name, pattern) })
        }
        val (out, _) = merge(PdfPageSize.A4, first)
        PDDocument.load(out).use { doc ->
            val patterns = doc.getPage(0).resources.cosObject.getDictionaryObject(COSName.PATTERN) as COSDictionary
            val matrix = (patterns.getDictionaryObject(name) as COSDictionary).getDictionaryObject(COSName.MATRIX) as COSArray
            val s = PDRectangle.A4.height / 1000f
            assertEquals(s, (matrix.getObject(0) as COSNumber).floatValue(), 0.001f)
            assertEquals(50f * s, (matrix.getObject(4) as COSNumber).floatValue(), 0.1f)
            assertEquals((PDRectangle.A4.width - 500f * s) / 2f + 60f * s, (matrix.getObject(5) as COSNumber).floatValue(), 0.1f)
        }
    }

    /** A page whose instructions cannot be read is left alone and counted, and the merge still works. */
    @Test fun aPageThatCannotBeChangedSafelyKeepsItsSizeAndIsNamed() {
        val doc = PDDocument()
        doc.use {
            val page = PDPage(PDRectangle(300f, 300f))
            it.addPage(page)
            page.setContents(PDStream(it, "q 1 0 0 1 0 0 cm".toByteArray().inputStream()))
            // Says it is compressed and is not.
            (page.cosObject.getDictionaryObject(COSName.CONTENTS) as COSDictionary).setItem(COSName.FILTER, COSName.getPDFName("NoSuchFilter"))
            assertEquals(1, PdfPageFit.apply(it, PdfPageSize.A4))
            assertEquals(300f, page.cropBox.width, 0f)
        }
    }

    @Test fun placementIsTheSameForThePreviewsPixels() {
        val points = requireNotNull(PdfPageFit.placement(PdfPageSize.LEGAL, 1000f, 500f))
        val pixels = requireNotNull(PdfPageFit.placement(PdfPageSize.LEGAL, 640f, 320f))
        assertEquals(points.paperWidth, pixels.paperWidth, 0f)
        assertEquals(points.left, pixels.left, 0.01f)
        assertEquals(points.bottom, pixels.bottom, 0.01f)
        assertEquals(1000f * points.scale, 640f * pixels.scale, 0.01f)
        assertNull(PdfPageFit.placement(PdfPageSize.AUTO, 10f, 10f))
    }

    @Test fun officePaperInPoints() {
        fun points(size: PdfPageSize, landscape: Boolean): Pair<Int, Int> {
            val media = requireNotNull(HtmlToPdf.paper(size, landscape).mediaSize)
            return Math.round(media.widthMils * 72f / 1000f) to Math.round(media.heightMils * 72f / 1000f)
        }
        assertEquals(595 to 842, points(PdfPageSize.A4, false))
        assertEquals(842 to 595, points(PdfPageSize.A4, true))
        assertEquals(612 to 792, points(PdfPageSize.LETTER, false))
        assertEquals(792 to 612, points(PdfPageSize.LETTER, true))
        assertEquals(612 to 1008, points(PdfPageSize.LEGAL, false))
        assertEquals(1008 to 612, points(PdfPageSize.LEGAL, true))
        // What it was before there was a choice.
        assertEquals(PrintAttributes.MediaSize.ISO_A4, HtmlToPdf.A4.mediaSize)
    }

    /** A note a crop hid must not come into view in the new page's margin; one on the page stays shown. */
    @Test fun aNoteInACroppedOffStripStaysHiddenOnTheNewPage() = com.tom_roush.pdfbox.pdmodel.PDDocument().use { doc ->
        val page = com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle(600f, 600f)).also(doc::addPage)
        page.cropBox = com.tom_roush.pdfbox.pdmodel.common.PDRectangle(100f, 100f, 400f, 400f)
        fun note(x: Float, y: Float) = com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationRubberStamp().apply {
            rectangle = com.tom_roush.pdfbox.pdmodel.common.PDRectangle(x, y, 40f, 40f)
        }
        page.annotations = listOf(note(200f, 20f), note(200f, 200f))
        org.junit.Assert.assertEquals(0, PdfPageFit.apply(doc, com.example.scanpro.model.PdfPageSize.A4))
        org.junit.Assert.assertEquals(listOf(true, false), doc.getPage(0).annotations.map { it.isHidden })
    }
}
