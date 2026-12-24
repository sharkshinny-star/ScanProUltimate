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

    // Side by side: the owner's sample pages (2026-12-22). One geometry for one row and for two, so the first row is in the
    // same place on both. The margins are the first sample's narrow ones, which print the cards larger than real size.
    /** Between the page's side edges and the cards. */
    const val PAIR_MARGIN_MM = PAGE_WIDTH_MM * 0.03f
    /** Between the front and the back. */
    const val PAIR_GAP_MM = PAGE_WIDTH_MM * 0.02f
    /** The top of the first row, and the least space left under the last. */
    const val ROW_TOP_MM = PAGE_HEIGHT_MM * 0.04f
    /** The top of the second row, when the pair is on the page twice. */
    const val SECOND_ROW_TOP_MM = PAGE_HEIGHT_MM * 0.58f
    /** Side by side a card is about half as wide as a filled one, so its page is drawn finer to keep small print readable. */
    const val SIDE_BY_SIDE_DPI = 300f

    /** [ONE_PAGE] is front above back; [SIDE_BY_SIDE] is front left, back right, and needs exactly two sides. */
    enum class Layout { ONE_PAGE, SEPARATE, SIDE_BY_SIDE }
    enum class Size { REAL, FILL }

    /** A rectangle in millimetres on an A4 page, from its top left corner. */
    data class MmRect(val left: Float, val top: Float, val width: Float, val height: Float) {
        val right get() = left + width
        val bottom get() = top + height
    }

    /** Side [side] goes on page [page] at [rect]; [copy] is 1 for the second row of a two-copies page. */
    data class Placed(val side: Int, val page: Int, val rect: MmRect, val copy: Int = 0)

    /** The user's choices; [moved] holds the top left corner (mm) of each side the user dragged (in the first row). */
    data class Sheet(
        val layout: Layout = Layout.ONE_PAGE,
        val size: Size = Size.REAL,
        val moved: Map<Int, Pair<Float, Float>> = emptyMap(),
        /** The long edge "Real size" gives a side: 85.6 mm for an ID card, 125 mm for a passport page. */
        val realLongMm: Float = ID1_LONG_MM,
        /** 2 puts the pair on the page twice, the second row the same as the first; side by side only. */
        val copies: Int = 1,
        /** A hairline round each side, so a white card reads as a card; never drawn side by side ([drawsEdges]). */
        val edges: Boolean = true,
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

    /** The layout used for [sides] sides: side by side is for a front and a back; anything else goes on one page as before. */
    fun layoutFor(sheet: Sheet, sides: Int): Layout =
        if (sheet.layout == Layout.SIDE_BY_SIDE && sides != 2) Layout.ONE_PAGE else sheet.layout

    /** How many rows [sheet] has: 2 only side by side. */
    private fun rows(sheet: Sheet, sides: Int) =
        if (layoutFor(sheet, sides) == Layout.SIDE_BY_SIDE && sheet.copies >= 2) 2 else 1

    /** Whether the sides get their hairline: never side by side, where the page holds the card pictures and nothing else. */
    fun drawsEdges(sheet: Sheet, sides: Int) = sheet.edges && layoutFor(sheet, sides) != Layout.SIDE_BY_SIDE

    /** What a scan's page is drawn at. */
    fun scanDpi(sheet: Sheet, sides: Int) = if (layoutFor(sheet, sides) == Layout.SIDE_BY_SIDE) SIDE_BY_SIDE_DPI else SAVE_DPI

    fun pageCount(sheet: Sheet, sides: Int) = if (layoutFor(sheet, sides) == Layout.SEPARATE) sides.coerceAtLeast(1) else 1

    private fun safeAspect(aspect: Float) = aspect.takeIf { it > 0f && it.isFinite() } ?: (ID1_LONG_MM / ID1_SHORT_MM)
    private fun realWidth(aspect: Float, sheet: Sheet) = if (aspect >= 1f) sheet.realLongMm else sheet.realLongMm * aspect

    /** A side's size in mm for a picture of [aspect] (width / height). */
    fun sideSizeMm(aspect: Float, sheet: Sheet, sides: Int): Pair<Float, Float> {
        val a = safeAspect(aspect)
        if (layoutFor(sheet, sides) == Layout.SIDE_BY_SIDE) return pairWidthMm(sheet, listOf(a, a)).let { it to it / a }
        return when (sheet.size) {
            Size.REAL -> realWidth(a, sheet).let { it to it / a }
            Size.FILL -> {
                val boxW = PAGE_WIDTH_MM - 2 * MARGIN_MM
                val perPage = if (layoutFor(sheet, sides) == Layout.ONE_PAGE) sides.coerceAtLeast(1) else 1
                val boxH = (PAGE_HEIGHT_MM - 2 * MARGIN_MM - GAP_MM * (perPage - 1)) / perPage
                val w = minOf(boxW, boxH * a)
                w to w / a
            }
        }
    }

    /**
     * The width both cards get side by side: as wide as fits (or real size, the narrower card deciding when one is
     * upright), and less when the taller card would then not fit its row; every row shrinks together, so nothing overlaps
     * or leaves the page.
     */
    private fun pairWidthMm(sheet: Sheet, aspects: List<Float>): Float {
        val fill = (PAGE_WIDTH_MM - 2 * PAIR_MARGIN_MM - PAIR_GAP_MM) / 2f
        val wanted = if (sheet.size == Size.FILL) fill else aspects.minOf { realWidth(it, sheet) }.coerceAtMost(fill)
        val lastRowTop = if (sheet.copies >= 2) SECOND_ROW_TOP_MM else ROW_TOP_MM
        return minOf(wanted, (PAGE_HEIGHT_MM - lastRowTop - ROW_TOP_MM) * aspects.min())
    }

    /** Front left and back right: the same width, the shorter one centred against the taller, the pair centred on the page. */
    private fun placePair(sheet: Sheet, aspects: List<Float>): List<Placed> {
        val safe = aspects.map(::safeAspect)
        val w = pairWidthMm(sheet, safe)
        val rowHeight = w / safe.min()
        val left = (PAGE_WIDTH_MM - 2 * w - PAIR_GAP_MM) / 2f
        return safe.mapIndexed { i, a ->
            Placed(i, 0, MmRect(left + i * (w + PAIR_GAP_MM), ROW_TOP_MM + (rowHeight - w / a) / 2f, w, w / a))
        }
    }

    /**
     * Where every side goes: side by side at the top of the page, centred (one above the other, or one per page), or where
     * the user dragged it. With two copies the second row follows the first exactly.
     */
    fun place(sheet: Sheet, aspects: List<Float>): List<Placed> {
        val layout = layoutFor(sheet, aspects.size)
        val sizes = aspects.map { sideSizeMm(it, sheet, aspects.size) }
        val defaults = when (layout) {
            Layout.SIDE_BY_SIDE -> placePair(sheet, aspects)
            Layout.ONE_PAGE -> {
                val total = sizes.sumOf { it.second.toDouble() }.toFloat() + GAP_MM * (sizes.size - 1)
                var top = (PAGE_HEIGHT_MM - total) / 2f
                sizes.mapIndexed { i, (w, h) ->
                    Placed(i, 0, MmRect((PAGE_WIDTH_MM - w) / 2f, top, w, h)).also { top += h + GAP_MM }
                }
            }
            Layout.SEPARATE ->
                sizes.mapIndexed { i, (w, h) -> Placed(i, i, MmRect((PAGE_WIDTH_MM - w) / 2f, (PAGE_HEIGHT_MM - h) / 2f, w, h)) }
        }
        val below = (rows(sheet, aspects.size) - 1) * ROW_STEP_MM
        val firstRow = defaults.map { placed ->
            val at = sheet.moved[placed.side] ?: return@map placed
            val r = placed.rect
            placed.copy(rect = r.copy(left = clampLeft(at.first, r.width), top = clampTop(at.second, r.height, below)))
        }
        if (below == 0f) return firstRow
        return firstRow + firstRow.map { it.copy(rect = it.rect.copy(top = it.rect.top + below), copy = 1) }
    }

    /** [sheet] with side [side] (in every row) moved by [dxMm], [dyMm], kept on the page. */
    fun drag(sheet: Sheet, aspects: List<Float>, side: Int, dxMm: Float, dyMm: Float): Sheet {
        val r = place(sheet, aspects).firstOrNull { it.side == side }?.rect ?: return sheet
        val below = (rows(sheet, aspects.size) - 1) * ROW_STEP_MM
        val at = clampLeft(r.left + dxMm, r.width) to clampTop(r.top + dyMm, r.height, below)
        return sheet.copy(moved = sheet.moved + (side to at))
    }

    private const val ROW_STEP_MM = SECOND_ROW_TOP_MM - ROW_TOP_MM
    private fun clampLeft(left: Float, width: Float) = left.coerceIn(0f, (PAGE_WIDTH_MM - width).coerceAtLeast(0f))
    /** [below] is how far down the side is drawn again, which must stay on the page too. */
    private fun clampTop(top: Float, height: Float, below: Float) = top.coerceIn(0f, (PAGE_HEIGHT_MM - height - below).coerceAtLeast(0f))

    fun pxPerMm(dpi: Float) = dpi / 25.4f
    fun pagePixels(dpi: Float) = (PAGE_WIDTH_MM * pxPerMm(dpi)).roundToInt() to (PAGE_HEIGHT_MM * pxPerMm(dpi)).roundToInt()

    /**
     * [rect] in the pixels of a page drawn at [pxPerMm]. The size is rounded on its own, not from the edges, so sides of
     * the same size in mm are the same size in pixels wherever they stand on the page.
     */
    fun toPx(rect: MmRect, pxPerMm: Float): Rect {
        val left = (rect.left * pxPerMm).roundToInt()
        val top = (rect.top * pxPerMm).roundToInt()
        return Rect(left, top, left + (rect.width * pxPerMm).roundToInt(), top + (rect.height * pxPerMm).roundToInt())
    }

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
     * The pages: white A4 at [dpi], each side drawn where [place] puts it (with a hairline edge where [drawsEdges]), then
     * the [watermark] across the page, then the [masks] as solid black over the side's own pixels (last, so nothing shows
     * through them). Without a watermark and masks a side-by-side page holds the card pictures on white and nothing else.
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
        val edges = drawsEdges(sheet, sides.size)
        val solid = Paint().apply { color = Color.BLACK; style = Paint.Style.FILL }
        return (0 until pageCount(sheet, sides.size)).map { pageIndex ->
            val page = createBitmap(w, h)
            val canvas = Canvas(page)
            canvas.drawColor(Color.WHITE)
            val onPage = placed.filter { it.page == pageIndex }
            onPage.forEach { p ->
                val rect = toPx(p.rect, scale)
                canvas.drawBitmap(sides[p.side], null, rect, pictures)
                if (edges) canvas.drawRect(RectF(rect), edge)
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
                    creator = "ScanAnyTime"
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
            val dpi = if (layoutFor(request.sheet, sides.size) == Layout.SIDE_BY_SIDE) SIDE_BY_SIDE_DPI else SHARE_DPI
            val pages = renderPages(sides, request.sheet, dpi, request.masks, request.watermark)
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

    /**
     * The scanner's page(s) of the straightened [sides], one of [destinations] each. False when they cannot be drawn or
     * written; the caller then deletes what was started. A phone short of memory gets the page every other ID layout uses.
     */
    fun writeScanPages(sides: List<Bitmap>, sheet: Sheet, destinations: List<File>): Boolean {
        fun draw(dpi: Float) = runCatching {
            val made = renderPages(sides, sheet, dpi)
            try { writeJpegs(made, destinations) } finally { made.forEach { it.recycle() } }
        }.isSuccess
        val dpi = scanDpi(sheet, sides.size)
        return draw(dpi) || (dpi > SAVE_DPI && draw(SAVE_DPI))
    }

    /** A scanned side is read at this long edge at most: a filled A4 page (180 mm) at 250 dpi is 1772 px; side by side needs less. */
    const val SCAN_SIDE_MAX = 2400
    private const val WATERMARK_ALPHA = 70
    /** A filled side is about 180 mm wide: 1600 px is 225 dpi there. */
    private const val SHARE_SIDE_MAX = 1600
}
