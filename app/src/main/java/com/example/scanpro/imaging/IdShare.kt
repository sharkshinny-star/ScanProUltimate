package com.example.scanpro.imaging

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withRotation
import com.example.scanpro.intelligence.CalendarDate
import com.example.scanpro.intelligence.TextDates
import com.example.scanpro.model.OcrWord
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * S18 and D4: an ID card's sides laid out on A4 pages (the same maths for the preview and the saved page, so what is
 * saved is what was shown), and the privacy-safe share: long numbers covered with solid boxes burned into the pixels, a
 * diagonal "For X only" watermark, and a PDF with no hidden details. Everything runs on the phone; the PDF holds only
 * the page pictures, never a text layer.
 */
object IdShare {
    const val PAGE_WIDTH_MM = 210f
    const val PAGE_HEIGHT_MM = 297f
    /** ID-1 (bank cards, most national ID cards): 85.6 x 54 mm. "Real size" puts a side's long edge at 85.6 mm. */
    const val ID1_LONG_MM = 85.6f
    const val ID1_SHORT_MM = 54f
    /** ID-3 (passport data page): 125 x 88 mm. */
    const val ID3_LONG_MM = 125f
    const val ID3_SHORT_MM = 88f
    const val MARGIN_MM = 15f
    const val GAP_MM = 15f
    /** The scanner's saved page: 250 dpi keeps a real-size card sharp and the page under 25 megapixels of memory. */
    const val SAVE_DPI = 250f
    /** A shared copy: 200 dpi prints well and stays small enough to send. */
    const val SHARE_DPI = 200f
    /** The characters a covered number keeps at its end. */
    const val KEEP_LAST = 4

    enum class Layout { ONE_PAGE, SEPARATE }
    enum class Size { REAL, FILL }

    /** A rectangle in millimetres on an A4 page, from its top left corner. */
    data class MmRect(val left: Float, val top: Float, val width: Float, val height: Float) {
        val right get() = left + width
        val bottom get() = top + height
    }

    /** Side [side] goes on page [page] at [rect]. */
    data class Placed(val side: Int, val page: Int, val rect: MmRect)

    /** The user's choices; [moved] holds the top left corner (mm) of each side the user dragged. */
    data class Sheet(
        val layout: Layout = Layout.ONE_PAGE,
        val size: Size = Size.REAL,
        val moved: Map<Int, Pair<Float, Float>> = emptyMap(),
        /** The long edge "Real size" gives a side: 85.6 mm for an ID card, 125 mm for a passport page. */
        val realLongMm: Float = ID1_LONG_MM,
    )

    /** A box on a side picture, each edge from 0 to 1 of the picture's width or height. */
    data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        fun contains(x: Float, y: Float) = x in left..right && y in top..bottom
    }

    /** What the shared copy has: the layout, the boxes per side, the watermark text, and whether hidden details go. */
    data class Request(
        val sheet: Sheet,
        val masks: List<List<Box>> = emptyList(),
        val watermark: String? = null,
        val stripDetails: Boolean = true,
    )

    fun pageCount(sheet: Sheet, sides: Int) = if (sheet.layout == Layout.ONE_PAGE) 1 else sides.coerceAtLeast(1)

    /** A side's size in mm for a picture of [aspect] (width / height). */
    fun sideSizeMm(aspect: Float, sheet: Sheet, sides: Int): Pair<Float, Float> {
        val a = aspect.takeIf { it > 0f && it.isFinite() } ?: (ID1_LONG_MM / ID1_SHORT_MM)
        return when (sheet.size) {
            Size.REAL -> if (a >= 1f) sheet.realLongMm to sheet.realLongMm / a else sheet.realLongMm * a to sheet.realLongMm
            Size.FILL -> {
                val boxW = PAGE_WIDTH_MM - 2 * MARGIN_MM
                val perPage = if (sheet.layout == Layout.ONE_PAGE) sides.coerceAtLeast(1) else 1
                val boxH = (PAGE_HEIGHT_MM - 2 * MARGIN_MM - GAP_MM * (perPage - 1)) / perPage
                val w = minOf(boxW, boxH * a)
                w to w / a
            }
        }
    }

    /** Where every side goes: centred (stacked on one page, or one per page), or where the user dragged it. */
    fun place(sheet: Sheet, aspects: List<Float>): List<Placed> {
        val sizes = aspects.map { sideSizeMm(it, sheet, aspects.size) }
        val defaults = if (sheet.layout == Layout.ONE_PAGE) {
            val total = sizes.sumOf { it.second.toDouble() }.toFloat() + GAP_MM * (sizes.size - 1)
            var top = (PAGE_HEIGHT_MM - total) / 2f
            sizes.mapIndexed { i, (w, h) ->
                Placed(i, 0, MmRect((PAGE_WIDTH_MM - w) / 2f, top, w, h)).also { top += h + GAP_MM }
            }
        } else {
            sizes.mapIndexed { i, (w, h) -> Placed(i, i, MmRect((PAGE_WIDTH_MM - w) / 2f, (PAGE_HEIGHT_MM - h) / 2f, w, h)) }
        }
        return defaults.map { placed ->
            val at = sheet.moved[placed.side] ?: return@map placed
            val r = placed.rect
            placed.copy(rect = r.copy(left = clampLeft(at.first, r.width), top = clampTop(at.second, r.height)))
        }
    }

    /** [sheet] with side [side] moved by [dxMm], [dyMm], kept on the page. */
    fun drag(sheet: Sheet, aspects: List<Float>, side: Int, dxMm: Float, dyMm: Float): Sheet {
        val r = place(sheet, aspects).firstOrNull { it.side == side }?.rect ?: return sheet
        val at = clampLeft(r.left + dxMm, r.width) to clampTop(r.top + dyMm, r.height)
        return sheet.copy(moved = sheet.moved + (side to at))
    }

    private fun clampLeft(left: Float, width: Float) = left.coerceIn(0f, (PAGE_WIDTH_MM - width).coerceAtLeast(0f))
    private fun clampTop(top: Float, height: Float) = top.coerceIn(0f, (PAGE_HEIGHT_MM - height).coerceAtLeast(0f))

    fun pxPerMm(dpi: Float) = dpi / 25.4f
    fun pagePixels(dpi: Float) = (PAGE_WIDTH_MM * pxPerMm(dpi)).roundToInt() to (PAGE_HEIGHT_MM * pxPerMm(dpi)).roundToInt()

    /** [rect] in the pixels of a page drawn at [pxPerMm]. */
    fun toPx(rect: MmRect, pxPerMm: Float) = Rect(
        (rect.left * pxPerMm).roundToInt(), (rect.top * pxPerMm).roundToInt(),
        (rect.right * pxPerMm).roundToInt(), (rect.bottom * pxPerMm).roundToInt(),
    )

    /** [box] on a side drawn at [side] (pixels), grown to whole pixels so no edge of the covered area shows through. */
    fun maskPx(box: Box, side: Rect): Rect = Rect(
        floor(side.left + box.left * side.width()).toInt() - 1, floor(side.top + box.top * side.height()).toInt() - 1,
        ceil(side.left + box.right * side.width()).toInt() + 1, ceil(side.top + box.bottom * side.height()).toInt() + 1,
    ).apply { if (!intersect(side)) setEmpty() }

    /**
     * Long numbers on a side, from its OCR [words] (positions 0 to 1): a run of letter-and-digit words on one line with at
     * least 8 characters and 4 digits (Aadhaar "1234 5678 9012", PAN "ABCDE1234F", passport "K1234567"). Each box covers
     * the run except its last [KEEP_LAST] characters; dates ("18/12/2026") and words without digits are left alone.
     * Review m5 (2026-12-19): a hyphen or slash inside a word ("DL-0420110149646", "1234-5678-9012") no longer hides it;
     * the separators do not count towards the 8 characters and 4 digits, and a word that reads as a date stays visible.
     */
    fun findNumberMasks(words: List<OcrWord>): List<Box> {
        val boxes = ArrayList<Box>()
        lines(words).forEach { line ->
            var run = ArrayList<Pair<OcrWord, String>>()
            fun flush() {
                val chars = run.sumOf { (_, t) -> t.count(Char::isLetterOrDigit) }
                val digits = run.sumOf { (_, t) -> t.count(Char::isDigit) }
                if (chars >= 8 && digits >= 4) boxes += cover(run, chars - KEEP_LAST)
                run = ArrayList()
            }
            line.forEach { word ->
                val token = word.text.trim(',', '.', ':', ';')
                if (isNumberish(token)) run += word to token else flush()
            }
            flush()
        }
        return boxes
    }

    /**
     * What "Hide numbers and dates" covers on a side: every date ([findDateMasks], whole) and every long number
     * ([findNumberMasks], all but its last [KEEP_LAST] characters). A number box that lies inside a date box is left out
     * ("18 12 1990" reads as both), so one tap on the page removes the cover.
     */
    fun findSensitiveMasks(words: List<OcrWord>): List<Box> {
        val dates = findDateMasks(words)
        val numbers = findNumberMasks(words).filterNot { n ->
            dates.any { d -> n.left >= d.left - EDGE && n.right <= d.right + EDGE && n.top >= d.top - EDGE && n.bottom <= d.bottom + EDGE }
        }
        return dates + numbers
    }

    /**
     * Dates on a side (birth, issue, expiry), from its OCR [words]: day, month and year in digits with slashes, hyphens
     * or dots ("18/12/1990", "18-12-90", "1990.12.18"), or with spaces ("18 12 1990"); a day with an English month name
     * and a year ("18 Dec 1990", "December 18, 1990"); and a card's month and year ("12/2031"). Digits in Devanagari,
     * Telugu, Kannada, Tamil and Malayalam numerals are read as well. Only real calendar dates count, so ordinary
     * words and other numbers are left alone. Each date is covered whole: one box per word it touches, cut to the date's
     * own characters.
     */
    fun findDateMasks(words: List<OcrWord>): List<Box> {
        val boxes = ArrayList<Box>()
        lines(words).forEach { line ->
            // The line as text, one space between words, and where each word starts in it.
            val starts = IntArray(line.size)
            val text = StringBuilder()
            line.forEachIndexed { i, word ->
                if (i > 0) text.append(' ')
                starts[i] = text.length
                text.append(word.text)
            }
            dateRanges(text.toString()).forEach { range ->
                line.forEachIndexed { i, word ->
                    val length = word.text.length
                    val from = maxOf(range.first, starts[i]) - starts[i]
                    val to = minOf(range.last + 1, starts[i] + length) - starts[i]
                    if (length > 0 && to > from) {
                        val width = word.right - word.left
                        // A word's own edges are used as they are, so a box over a whole word is exactly that word.
                        val left = if (from == 0) word.left else word.left + width * from / length
                        val right = if (to == length) word.right else word.left + width * to / length
                        boxes += Box(left, word.top, right, word.bottom)
                    }
                }
            }
        }
        return boxes
    }

    /** Where the dates are in [line], as character ranges that do not overlap. */
    internal fun dateRanges(line: String): List<IntRange> {
        val text = TextDates.asciiDigits(line)
        val found = ArrayList<IntRange>()
        TextDates.find(text).forEach { found += it.start until it.end }
        fun year(raw: String) = raw.toInt().let { if (raw.length == 2) 2000 + it else it }
        fun dayAndMonth(a: Int, b: Int, year: Int) = CalendarDate.of(year, b, a) != null || CalendarDate.of(year, a, b) != null
        SPACED_SEPARATORS.findAll(text).forEach { m ->
            if (dayAndMonth(m.groupValues[1].toInt(), m.groupValues[2].toInt(), year(m.groupValues[3]))) found += m.range
        }
        YEAR_FIRST.findAll(text).forEach { m ->
            if (CalendarDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) != null) found += m.range
        }
        SPACES_ONLY.findAll(text).forEach { m ->
            val year = m.groupValues[3].toInt()
            if (year in YEARS && dayAndMonth(m.groupValues[1].toInt(), m.groupValues[2].toInt(), year)) found += m.range
        }
        MONTH_AND_YEAR.findAll(text).forEach { m ->
            if (m.groupValues[1].toInt() in 1..12 && m.groupValues[2].toInt() in YEARS) found += m.range
        }
        val merged = ArrayList<IntRange>()
        found.sortedBy { it.first }.forEach { range ->
            val last = merged.lastOrNull()
            if (last != null && range.first <= last.last) merged[merged.size - 1] = last.first..maxOf(last.last, range.last)
            else merged += range
        }
        return merged
    }

    /** "18 / 12 / 1990", "18-12-90", "18.12.1990": as OCR often splits them, a space may sit beside a separator. */
    private val SPACED_SEPARATORS = Regex("(?<![\\d./\\-])(\\d{1,2}) ?[/.\\-] ?(\\d{1,2}) ?[/.\\-] ?(\\d{4}|\\d{2})(?!\\d)")
    /** "1990.12.18", "1990/12/18", "1990-12-18". */
    private val YEAR_FIRST = Regex("(?<![\\d./\\-])(\\d{4}) ?[/.\\-] ?(\\d{1,2}) ?[/.\\-] ?(\\d{1,2})(?!\\d)")
    /** "18 12 1990": never part of a longer run of digit groups (an Aadhaar number is "1234 5678 9012"). */
    private val SPACES_ONLY = Regex("(?<![\\p{L}\\d./\\-])(?<!\\d )(\\d{1,2}) (\\d{1,2}) (\\d{4})(?![\\p{L}\\d./\\-])(?! \\d)")
    /** A card's "valid thru": "12/2031", "12-2031". */
    private val MONTH_AND_YEAR = Regex("(?<![\\p{L}\\d./\\-])(\\d{1,2}) ?[/\\-] ?(\\d{4})(?![\\p{L}\\d/\\-])")
    private val YEARS = 1900..2100
    private const val EDGE = 0.0005f

    /**
     * A word that can be part of an ID number: letters and digits with at least one digit, and inside it (never at
     * either end) hyphens or slashes, unless the word reads as a date.
     */
    internal fun isNumberish(token: String): Boolean {
        if (token.isEmpty() || !token.first().isLetterOrDigit() || !token.last().isLetterOrDigit()) return false
        if (!token.all { it.isLetterOrDigit() || it == '-' || it == '/' } || token.none(Char::isDigit)) return false
        if (token.none { it == '-' || it == '/' }) return true
        return TextDates.find(token).none { it.start == 0 && it.end == token.length }
    }

    /**
     * Boxes over the first [count] letters and digits of [run], a word at a time, the last one cut where the kept part
     * starts (separators before that point are covered with it).
     */
    private fun cover(run: List<Pair<OcrWord, String>>, count: Int): List<Box> {
        var left = count
        return run.mapNotNull { (word, token) ->
            if (left <= 0) return@mapNotNull null
            val alnum = token.count(Char::isLetterOrDigit)
            val share = if (left >= alnum) 1f else {
                var seen = 0
                val end = token.indexOfFirst { c -> c.isLetterOrDigit() && ++seen == left } + 1
                end.toFloat() / token.length
            }
            left -= alnum
            Box(word.left, word.top, word.left + (word.right - word.left) * share, word.bottom)
        }
    }

    /** Words grouped into lines (centres within half a word height), each line left to right. */
    private fun lines(words: List<OcrWord>): List<List<OcrWord>> {
        val result = ArrayList<MutableList<OcrWord>>()
        words.sortedBy { (it.top + it.bottom) / 2f }.forEach { word ->
            val centre = (word.top + word.bottom) / 2f
            val line = result.lastOrNull()?.takeIf { l ->
                val h = l.map { it.bottom - it.top }.average().toFloat()
                abs(l.map { (it.top + it.bottom) / 2f }.average().toFloat() - centre) <= h / 2f
            }
            if (line != null) line += word else result += mutableListOf(word)
        }
        return result.map { line -> line.sortedBy { it.left } }
    }

    /**
     * The pages: white A4 at [dpi], each side drawn where [place] puts it with a hairline edge, then the [watermark]
     * across the page, then the [masks] as solid black over the side's own pixels (last, so nothing shows through them).
     */
    fun renderPages(
        sides: List<Bitmap>,
        sheet: Sheet,
        dpi: Float,
        masks: List<List<Box>> = emptyList(),
        watermark: String? = null,
    ): List<Bitmap> {
        val scale = pxPerMm(dpi)
        val (w, h) = pagePixels(dpi)
        val placed = place(sheet, sides.map { it.width.toFloat() / it.height.coerceAtLeast(1) })
        val pictures = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = 0xFFD8DCE6.toInt()
            strokeWidth = (w / 600f).coerceAtLeast(1f)
        }
        val solid = Paint().apply { color = Color.BLACK; style = Paint.Style.FILL }
        return (0 until pageCount(sheet, sides.size)).map { pageIndex ->
            val page = createBitmap(w, h)
            val canvas = Canvas(page)
            canvas.drawColor(Color.WHITE)
            val onPage = placed.filter { it.page == pageIndex }
            onPage.forEach { p ->
                val rect = toPx(p.rect, scale)
                canvas.drawBitmap(sides[p.side], null, rect, pictures)
                canvas.drawRect(RectF(rect), edge)
            }
            watermark?.takeIf { it.isNotBlank() }?.let { drawWatermark(canvas, w, h, it) }
            onPage.forEach { p ->
                val rect = toPx(p.rect, scale)
                masks.getOrNull(p.side).orEmpty().forEach { canvas.drawRect(maskPx(it, rect), solid) }
            }
            page
        }
    }

    /** Grey see-through text in diagonal rows over the whole page, so it cannot be cropped off. */
    internal fun drawWatermark(canvas: Canvas, width: Int, height: Int, text: String) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(WATERMARK_ALPHA, 90, 90, 90)
            textSize = width / 24f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val diagonal = hypot(width.toFloat(), height.toFloat())
        canvas.withRotation(-35f, width / 2f, height / 2f) {
            val step = paint.textSize * 5f
            var y = height / 2f - diagonal / 2f
            var row = 0
            while (y < height / 2f + diagonal / 2f) {
                val shift = if (row % 2 == 0) 0f else paint.measureText(text) / 2f
                var x = width / 2f - diagonal / 2f + shift
                while (x < width / 2f + diagonal / 2f) {
                    canvas.drawText(text, x, y, paint)
                    x += paint.measureText(text) + paint.textSize * 2f
                }
                y += step
                row++
            }
        }
    }

    /**
     * Writes [pages] as an A4 PDF of pictures only (JPEG, no text layer). With [stripDetails] the document information
     * and XMP are left empty; without it only the creator and date go in. The title is never written: a document's
     * name can hold the very number that was covered.
     */
    fun writePdf(pages: List<Bitmap>, destination: File, stripDetails: Boolean, jpegQuality: Int = 90) {
        PDDocument().use { doc ->
            pages.forEach { bitmap ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, it) }.toByteArray()
                val image = JPEGFactory.createFromStream(doc, ByteArrayInputStream(bytes))
                PDPageContentStream(doc, page).use { it.drawImage(image, 0f, 0f, PDRectangle.A4.width, PDRectangle.A4.height) }
            }
            doc.documentInformation = PDDocumentInformation().apply {
                if (!stripDetails) {
                    creator = "ScanPro"
                    creationDate = Calendar.getInstance()
                }
            }
            doc.documentCatalog.metadata = null
            destination.parentFile?.mkdirs()
            doc.save(destination)
        }
    }

    /** The shared copy of the sides at [paths] (front first): read, laid out, covered, watermarked and written. */
    fun export(paths: List<String>, request: Request, destination: File) {
        val sides = paths.map { path ->
            ImageProcessor.decodeScaled(path, SHARE_SIDE_MAX) ?: throw IllegalStateException("Unreadable ID side")
        }
        try {
            val pages = renderPages(sides, request.sheet, SHARE_DPI, request.masks, request.watermark)
            try {
                writePdf(pages, destination, request.stripDetails)
            } finally {
                pages.forEach { it.recycle() }
            }
        } finally {
            sides.forEach { it.recycle() }
        }
    }

    /** Saves the scanner's composed page(s) as JPEG, one file per page, and returns them. */
    fun writeJpegs(pages: List<Bitmap>, destinations: List<File>) {
        pages.forEachIndexed { i, page ->
            destinations[i].parentFile?.mkdirs()
            destinations[i].outputStream().use { check(page.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
        }
    }

    private const val WATERMARK_ALPHA = 70
    /** A filled side is about 180 mm wide: 1600 px is 225 dpi there. */
    private const val SHARE_SIDE_MAX = 1600
}
