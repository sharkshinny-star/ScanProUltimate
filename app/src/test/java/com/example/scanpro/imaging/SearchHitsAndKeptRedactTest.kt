package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * E17: the viewer's search counts places, not pages, with boxes where the words are and the words around them, and
 * finds hidden OCR text. E21: a place kept in Redact text stays readable in the picture while the others are black,
 * and no searched word is left anywhere in the file (every stream inflated).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class SearchHitsAndKeptRedactTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private val font get() = PDType1Font.HELVETICA
    private val grey = Color.rgb(128, 128, 128)

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "search-hits").apply { deleteRecursively(); mkdirs() }
    }

    private fun line(stream: PDPageContentStream, x: Float, y: Float, text: String, hidden: Boolean = false) {
        stream.beginText()
        stream.setFont(font, 12f)
        if (hidden) stream.setRenderingMode(RenderingMode.NEITHER)
        stream.newLineAtOffset(x, y)
        stream.showText(text)
        stream.endText()
    }

    /** Page 1 (400 x 300): two lines of visible text. Page 2: only an invisible OCR layer, as Make searchable writes. */
    private fun fixture(): PDDocument {
        val doc = PDDocument()
        val one = PDPage(PDRectangle(400f, 300f)).also { doc.addPage(it) }
        PDPageContentStream(doc, one).use {
            line(it, 50f, 250f, "The invoice number is 4471. Pay the invoice by March.")
            line(it, 50f, 200f, "Invoices are due.")
        }
        val two = PDPage(PDRectangle(400f, 300f)).also { doc.addPage(it) }
        PDPageContentStream(doc, two).use { line(it, 50f, 100f, "scanned invoice copy", hidden = true) }
        return doc
    }

    @Test
    fun searchCountsEveryPlaceWithItsBoxAndOcrText() {
        fixture().use { doc ->
            val index = PdfRedactTools.buildIndex(doc)
            val hits = PdfRedactTools.findHits(index, "INVOICE")
            // Two on line one, one inside "Invoices", one in the hidden OCR text on page 2: four places, not two pages.
            assertEquals(listOf(0, 0, 0, 1), hits.map { it.page })
            val first = hits[0].boxes.single()
            val expectedLeft = 50f + font.getStringWidth("The ") / 1000f * 12f
            assertEquals(expectedLeft, first.left + 1.5f, 1.5f)
            assertEquals(expectedLeft + font.getStringWidth("invoice") / 1000f * 12f, first.right - 1.5f, 1.5f)
            // Baseline at y 250 from the bottom is 50 points from the top: the box reaches above and below it.
            assertTrue("box $first", first.top < 50f && first.bottom > 50f && first.bottom < 56f)
            assertTrue("second box is to the right", hits[1].boxes.single().left > first.right + 100f)
            assertTrue("line two is lower", hits[2].boxes.single().top > first.bottom + 30f)
            assertTrue("OCR text has a box", hits[3].boxes.single().width() > 20f)
        }
    }

    @Test
    fun snippetsShowTheWordsAround() {
        fixture().use { doc ->
            val hits = PdfRedactTools.findHits(PdfRedactTools.buildIndex(doc), "invoice", contextChars = 12)
            assertEquals("invoice", hits[0].match)
            assertEquals("The ", hits[0].before)
            assertEquals(" number is…", hits[0].after)
            assertEquals("…Pay the ", hits[1].before)
            assertEquals("Invoice", hits[2].match)
            assertEquals("s are due.", hits[2].after)
            assertEquals("scanned invoice copy", hits[3].before + hits[3].match + hits[3].after)
        }
    }

    @Test
    fun aSearchStopsAtTheNextPageWhenItIsCancelled() {
        val page = PdfRedactTools.PageText(
            floatArrayOf(0f, 0f, 5f, 10f), intArrayOf(0), "e", intArrayOf(0), "e", intArrayOf(0), emptyList()
        )
        val index = PdfRedactTools.TextIndex(listOf(page, page, page))
        assertEquals(3, PdfRedactTools.findHits(index, "e").size)
        var calls = 0
        assertThrows(CancellationException::class.java) {
            PdfRedactTools.findHits(index, "e") { if (++calls == 2) throw CancellationException("typed on") }
        }
        assertEquals("page 3 is not searched", 2, calls)
    }

    @Test
    fun placesAndSnippetsAreTheSameAsWithTheOldSearch() {
        val doc = PDDocument()
        repeat(2) {
            val page = PDPage(PDRectangle(400f, 300f)).also { p -> doc.addPage(p) }
            PDPageContentStream(doc, page).use {
                line(it, 50f, 250f, "Every well-known letter e here, tee-hee, wellknown caf\u00e9.")
                line(it, 50f, 235f, "The green tree is not confiden-")
                line(it, 50f, 220f, "tial, nor is the sheet of well-")
                line(it, 50f, 205f, "known trees that the bees need at the finale")
            }
        }
        // A glyph without text (2), a ligature (3) and a glyph only the folded text lacks (5), as odd fonts give.
        val gaps = PdfRedactTools.PageText(
            FloatArray(7 * 4) { it.toFloat() }, IntArray(7), "e ffi\u0301e", intArrayOf(0, -1, 3, 3, 4, 5, 6),
            "e ffie", intArrayOf(0, -1, 3, 3, 4, 6), emptyList()
        )
        val index = doc.use { PdfRedactTools.TextIndex(PdfRedactTools.buildIndex(it).pages + gaps) }
        val least = mapOf(
            "e" to 40, "ee" to 10, "well-known" to 6, "tee-hee" to 2, "confidential" to 2, "e h" to 2,
            "every" to 2, "finale" to 2, "ffie" to 1, "cafe" to 2, "missing" to 0
        )
        for ((query, count) in least) for (context in listOf(0, 7, 32)) {
            val old = oldFindHits(index, query, context)
            assertTrue("'$query': ${old.size} places", if (count == 0) old.isEmpty() else old.size >= count)
            val new = PdfRedactTools.findHits(index, query, context).map { Found(it.page, it.boxes, it.before, it.match, it.after) }
            assertEquals("'$query', $context characters around", old, new)
        }
    }

    private data class Found(val page: Int, val boxes: List<RectF>, val before: String, val match: String, val after: String)

    /** The search as it was before each page's places were worked out once (it compared every place with all others). */
    private fun oldFindHits(index: PdfRedactTools.TextIndex, query: String, context: Int): List<Found> {
        val needles = listOf(query, query.replace("-", "")).distinct()
        val hits = ArrayList<Found>()
        index.pages.forEachIndexed { pageIndex, page ->
            val found = java.util.TreeMap<Int, Int>()
            for (needle in needles) for (from in PdfRedactTools.occurrences(page.folded, needle, wholeWords = false)) {
                if (found.keys.none { it < from + needle.length && from < it + found.getValue(it) }) found[from] = needle.length
            }
            for ((from, length) in found) {
                val glyphs = (from until from + length).map { page.foldedMap[it] }.filter { it >= 0 }
                if (glyphs.isEmpty()) continue
                val first = glyphs.min()
                val last = glyphs.max()
                val boxes = (first..last).groupBy { page.lines[it] }.values.map { line ->
                    line.map { g -> RectF(page.boxes[g * 4], page.boxes[g * 4 + 1], page.boxes[g * 4 + 2], page.boxes[g * 4 + 3]) }
                        .reduce { a, b -> a.apply { union(b) } }.apply { inset(-1.5f, -1.5f) }
                }
                val start = page.exactMap.indexOfFirst { it >= first }
                val end = (page.exactMap.indexOfLast { it in 0..last } + 1).coerceAtLeast(start)
                val text = page.exact
                var a = (start - context).coerceAtLeast(0)
                var b = (end + context).coerceAtMost(text.length)
                if (a > 0) text.indexOf(' ', a).takeIf { it in a until start }?.let { a = it + 1 }
                if (b < text.length) text.lastIndexOf(' ', b).takeIf { it >= end }?.let { b = it }
                hits += Found(
                    pageIndex, boxes, (if (a > 0) "…" else "") + text.substring(a, start), text.substring(start, end),
                    text.substring(end, b) + (if (b < text.length) "…" else "")
                )
            }
        }
        return hits
    }

    @Test
    fun aKeptPlaceStaysReadableAndNoSearchedWordIsLeftInTheFile() = runBlocking {
        val out = File(dir, "kept.pdf")
        val doc = PDDocument()
        val page = PDPage(PDRectangle(400f, 300f)).also { doc.addPage(it) }
        PDPageContentStream(doc, page).use {
            line(it, 50f, 250f, "secret one")
            line(it, 50f, 200f, "secret two")
            line(it, 50f, 150f, "secret three")
        }
        val other = PDPage(PDRectangle(400f, 300f)).also { doc.addPage(it) }
        PDPageContentStream(doc, other).use { line(it, 50f, 250f, "Nothing to hide") }
        val kept = setOf(1)
        val found = doc.use { source ->
            val search = PdfRedactTools.search(PdfRedactTools.buildIndex(source), listOf("secret"), matchCase = false)
            assertEquals(3, search.occurrences)
            assertEquals(2, search.boxesOn(0, kept).size)
            assertEquals(setOf(0, 1, 2), search.occurrencesOn(0).keys)
            PdfRedactTools.writeRedacted(
                source = source,
                matches = search.matches,
                pageSize = { 400f to 300f },
                draw = { _, target: Bitmap -> target.eraseColor(grey) },
                outputFile = out,
                terms = listOf("secret"),
                kept = kept
            )
            search
        }
        assertFalse("raw file", String(out.readBytes(), Charsets.ISO_8859_1).contains("secret"))
        PDDocument.load(out).use { result ->
            val all = everything(result)
            assertTrue("the walk reads inflated streams", all.any { it.contains("Nothing to hide") })
            for (word in listOf("secret", "Secret")) assertFalse("'$word' left in the file", all.any { it.contains(word) })

            val res = result.getPage(0).resources
            val image = res.getXObject(res.xObjectNames.single()) as PDImageXObject
            val bitmap = image.image
            val k = bitmap.width / 400f
            fun centre(occurrence: Int): Int {
                val r = found.occurrencesOn(0).getValue(occurrence).single()
                return bitmap.getPixel((r.centerX() * k).toInt(), (r.centerY() * k).toInt())
            }
            fun dark(c: Int) = Color.red(c) < 40 && Color.green(c) < 40 && Color.blue(c) < 40
            assertTrue("first place blacked out", dark(centre(0)))
            assertFalse("kept place readable (drawn grey)", dark(centre(1)))
            assertTrue("kept place is as drawn", Math.abs(Color.red(centre(1)) - 128) < 24)
            assertTrue("third place blacked out", dark(centre(2)))
        }
    }

    /** Every string and every stream's decoded bytes (pictures as stored) in [doc], walked from every object. */
    private fun everything(doc: PDDocument): List<String> {
        val found = ArrayList<String>()
        val seen: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
        fun walk(value: COSBase?) {
            val v = if (value is COSObject) value.getObject() else value
            if (v == null || !seen.add(v)) return
            when (v) {
                is COSString -> found += v.string
                is COSStream -> {
                    val filters = v.filters
                    val dct = filters == COSName.DCT_DECODE || (filters as? COSArray)?.contains(COSName.DCT_DECODE) == true
                    val bytes = (if (dct) v.createRawInputStream() else v.createInputStream()).use { it.readBytes() }
                    found += String(bytes, Charsets.ISO_8859_1)
                    found += String(bytes, Charsets.UTF_16BE)
                    v.entrySet().forEach { walk(it.value) }
                }
                is COSDictionary -> v.entrySet().forEach { walk(it.value) }
                is COSArray -> v.forEach { walk(it) }
                else -> Unit
            }
        }
        doc.document.objects.forEach { walk(it) }
        walk(doc.document.trailer)
        return found
    }
}
