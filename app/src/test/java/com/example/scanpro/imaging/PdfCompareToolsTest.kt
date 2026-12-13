package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.UserFacingException
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup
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

/** Compare PDFs (F296): the word matching, the marked PDF and its summary, on PDFs written here. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class PdfCompareToolsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        dir = File(context.cacheDir, "compare-test").apply { deleteRecursively(); mkdirs() }
    }

    /** A PDF with one page per entry of [pages], each line of text written as its own line. */
    private fun pdf(name: String, pages: List<List<String>>): File {
        val file = File(dir, name)
        PDDocument().use { doc ->
            for (lines in pages) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                if (lines.isEmpty()) continue
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.setLeading(16f)
                    cs.newLineAtOffset(72f, 760f)
                    lines.forEach { cs.showText(it); cs.newLine() }
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    private fun page(n: Int) = (1..12).map { "Page $n line $it of the agreement between both parties." }

    private fun run(original: File, changed: File, ignoreCase: Boolean = false): Pair<PdfToolResult, File> {
        val out = File(dir, "out_${System.nanoTime()}.pdf")
        val result = runBlocking {
            PdfCompareTools.compare(context, Uri.fromFile(original), Uri.fromFile(changed), ignoreCase, out, original.nameWithoutExtension, changed.nameWithoutExtension)
        }
        return result to out
    }

    @Test
    fun identicalDocumentsHaveNoChangesAndSaySo() {
        val a = pdf("a.pdf", listOf(page(1), page(2)))
        val b = pdf("b.pdf", listOf(page(1), page(2)))
        val (result, out) = run(a, b)
        assertEquals(context.getString(R.string.tools_compare_same), result.message)
        PDDocument.load(out).use { doc ->
            // One summary page in front of the two pages, and no marks on them.
            assertEquals(3, doc.numberOfPages)
            assertTrue((1 until doc.numberOfPages).all { doc.getPage(it).annotations.isEmpty() })
        }
    }

    @Test
    fun oneChangedWordOnPageTwoIsHighlightedWithTheRemovedWordInANote() {
        val changedPage = page(2).toMutableList().also { it[4] = it[4].replace("agreement", "contract") }
        val a = pdf("old.pdf", listOf(page(1), page(2), page(3)))
        val b = pdf("new.pdf", listOf(page(1), changedPage, page(3)))
        PDDocument.load(a).use { da ->
            PDDocument.load(b).use { db ->
                val comparison = PdfCompareTools.compareDocuments(da, db, ignoreCase = false)
                assertEquals(1, comparison.hunks.size)
                assertEquals(1, comparison.wordsAdded)
                assertEquals(1, comparison.wordsRemoved)
                assertEquals(listOf(1), comparison.changedPages)
                assertTrue(!comparison.coarse)
            }
        }
        val (result, out) = run(a, b)
        assertTrue(result.message, result.message.contains("1 change") && result.message.contains("1 page"))
        PDDocument.load(out).use { doc ->
            val summaryPages = doc.numberOfPages - 3
            assertTrue(summaryPages >= 1)
            val target = doc.getPage(summaryPages + 1)
            val highlight = target.annotations.filterIsInstance<PDAnnotationTextMarkup>().single()
            assertEquals(PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT, highlight.subtype)
            assertNotNull("highlight has an appearance", highlight.normalAppearanceStream)
            // The highlight sits over line 5 (baseline 760 - 4 * 16 = 696) and to the right of the margin.
            val rect = highlight.rectangle
            assertTrue("highlight at $rect", rect.lowerLeftY < 696f && rect.upperRightY > 696f && rect.lowerLeftX > 72f)
            val note = target.annotations.filterIsInstance<PDAnnotationText>().single()
            assertTrue(note.contents, note.contents.contains("agreement"))
            assertNotNull("note has an appearance", note.normalAppearanceStream)
            // The other pages carry no marks.
            listOf(summaryPages, summaryPages + 2).forEach { assertTrue(doc.getPage(it).annotations.isEmpty()) }
            val summary = com.tom_roush.pdfbox.text.PDFTextStripper().apply { startPage = 1; endPage = summaryPages }.getText(doc)
            assertTrue(summary, summary.contains("Page 2: removed") && summary.contains("contract"))
        }
    }

    @Test
    fun ignoreCaseLeavesCaseOnlyChangesOut() {
        val upper = page(1).toMutableList().also { it[0] = it[0].uppercase() }
        val a = pdf("case_a.pdf", listOf(page(1)))
        val b = pdf("case_b.pdf", listOf(upper))
        PDDocument.load(a).use { da ->
            PDDocument.load(b).use { db ->
                assertTrue(PdfCompareTools.compareDocuments(da, db, ignoreCase = false).hunks.isNotEmpty())
                assertTrue(PdfCompareTools.compareDocuments(da, db, ignoreCase = true).hunks.isEmpty())
            }
        }
    }

    @Test
    fun anInsertedPageIsAddedAsAWhole() {
        val inserted = (1..6).map { "Brand new clause $it about delivery dates." }
        val a = pdf("ins_a.pdf", listOf(page(1), page(2)))
        val b = pdf("ins_b.pdf", listOf(page(1), inserted, page(2)))
        PDDocument.load(a).use { da ->
            PDDocument.load(b).use { db ->
                val comparison = PdfCompareTools.compareDocuments(da, db, ignoreCase = false)
                assertEquals(0, comparison.wordsRemoved)
                assertEquals(inserted.sumOf { it.split(' ').size }, comparison.wordsAdded)
                assertEquals(listOf(1), comparison.changedPages)
            }
        }
        val (_, out) = run(a, b)
        PDDocument.load(out).use { doc ->
            val summaryPages = doc.numberOfPages - 3
            val marks = doc.getPage(summaryPages + 1).annotations
            assertTrue(marks.isNotEmpty() && marks.all { it is PDAnnotationTextMarkup })
            assertTrue(doc.getPage(summaryPages).annotations.isEmpty())
            assertTrue(doc.getPage(summaryPages + 2).annotations.isEmpty())
        }
    }

    @Test
    fun aScanWithoutTextIsRefusedWithAHintToRunOcr() {
        val a = pdf("text.pdf", listOf(page(1)))
        val scan = pdf("scan.pdf", listOf(emptyList()))
        val out = File(dir, "refused.pdf")
        try {
            runBlocking { PdfCompareTools.compare(context, Uri.fromFile(a), Uri.fromFile(scan), false, out, "text", "scan") }
            fail("a PDF without text must be refused")
        } catch (refused: UserFacingException) {
            assertEquals(R.string.tools_compare_err_no_text, refused.messageRes)
            assertTrue(refused.message.contains("scan") && refused.message.contains(context.getString(R.string.tools_card_ocr)))
        }
        assertTrue(!out.exists())
    }

    @Test
    fun aLargeDocumentWithAFewChangesIsComparedQuickly() {
        val pages = (1..200).map { page(it) }
        val changed = pages.map { it.toMutableList() }.toMutableList()
        changed[10][3] = changed[10][3].replace("agreement", "arrangement")
        changed[120][7] = changed[120][7] + " Extra words here."
        changed[199].removeAt(0)
        val a = pdf("big_a.pdf", pages)
        val b = pdf("big_b.pdf", changed)
        val started = System.nanoTime()
        val (result, out) = run(a, b)
        val seconds = (System.nanoTime() - started) / 1e9
        assertTrue("took $seconds s", seconds < 30)
        assertTrue(result.message, result.message.startsWith("3 changes on 3 pages"))
        PDDocument.load(out).use { doc -> assertTrue(doc.numberOfPages > 200) }
    }

    @Test
    fun documentsTooDifferentForLinesAreComparedPageByPage() {
        val a = pdf("far_a.pdf", (1..100).map { p -> (1..12).map { "Alpha $p.$it" } })
        val b = pdf("far_b.pdf", (1..100).map { p -> (1..12).map { "Beta $p.$it" } })
        val started = System.nanoTime()
        PDDocument.load(a).use { da ->
            PDDocument.load(b).use { db ->
                val comparison = PdfCompareTools.compareDocuments(da, db, ignoreCase = false)
                assertTrue(comparison.coarse)
                assertEquals(100, comparison.changedPages.size)
                assertEquals(1200, comparison.wordsAdded)
            }
        }
        assertTrue((System.nanoTime() - started) / 1e9 < 30)
        val (result, out) = run(a, b)
        assertTrue(result.message, result.message.contains("on 100 pages"))
        PDDocument.load(out).use { doc ->
            val summary = com.tom_roush.pdfbox.text.PDFTextStripper().apply { startPage = 1; endPage = doc.numberOfPages - 100 }.getText(doc)
            assertTrue(summary.contains(context.getString(R.string.tools_compare_report_coarse).take(30)))
        }
    }

    @Test
    fun myersMatchesTheLongestCommonRunAndGivesUpPastItsCap() {
        val a = intArrayOf(1, 2, 3, 4, 5, 6)
        val b = intArrayOf(1, 9, 3, 4, 6, 7)
        val m = PdfCompareTools.Myers.matches(a, 0, a.size, b, 0, b.size, 100)!!
        assertEquals(listOf(0, 2, 3, 5), m.a.toList())
        assertEquals(listOf(0, 2, 3, 4), m.b.toList())
        val x = IntArray(200) { it }
        val y = IntArray(200) { it + 1000 }
        assertEquals(null, PdfCompareTools.Myers.matches(x, 0, x.size, y, 0, y.size, 50))
    }

    @Test
    fun wrapKeepsLinesWithinTheWidth() {
        val lines = PdfCompareTools.wrap("one two three four five six seven", 30f) { it.length.toFloat() * 2f }
        assertTrue(lines.all { it.length * 2f <= 30f })
        assertEquals("one two three four five six seven", lines.joinToString(" "))
    }
}
