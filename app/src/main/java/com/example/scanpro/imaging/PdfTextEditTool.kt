package com.example.scanpro.imaging

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import com.example.scanpro.R
import com.example.scanpro.core.text.AppStrings
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.Closeable
import java.io.File
import java.util.UUID
import com.example.scanpro.core.concurrent.BackgroundWork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import android.graphics.PathMeasure
import android.graphics.Typeface
import android.os.Build
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream
import kotlin.math.sqrt
import kotlinx.coroutines.sync.Mutex

/**
 * Edit PDF text (F193) on the phone: the editor's working session and the final save. The engine is [PdfTextEditor].
 *
 * The session keeps a private copy of the PDF open for reading its text, and shows each page as Android draws it. A
 * page with edits is shown from a one-page preview made with the same engine that saves, so what the editor shows is
 * what the saved PDF will look like, font substitutions included.
 */
internal class PdfTextEditSession private constructor(private val source: File, private val document: PDDocument) : Closeable {
    val pageCount: Int get() = document.numberOfPages
    private val spans = HashMap<Int, List<PdfTextEditor.Span>>()
    private var closed = false

    /**
     * Held while a preview is made. Each one applies the edits to a copy of its page and draws a large bitmap, and blocking PDF work
     * cannot be cancelled once started: without this, quick edits (the Move arrows) left many of them running at once.
     * A caller waiting here can still be cancelled, so only the newest request goes on to run.
     */
    val renderLock = Mutex()

    /** The text runs on [page] (0-based), read once. */
    @Synchronized
    fun spans(page: Int): List<PdfTextEditor.Span> {
        // A call queued behind the lock can outlive the screen; an empty answer is better than a crash.
        if (closed) return emptyList()
        return spans.getOrPut(page) { runCatching { PdfTextEditor.spans(document, page) }.getOrDefault(emptyList()) }
    }

    /** Every line in the PDF that holds [query], page by page, for Find and replace. */
    fun find(query: String, matchCase: Boolean): List<PdfTextEditor.Span> {
        if (query.isEmpty()) return emptyList()
        return (0 until pageCount).flatMap { page -> spans(page).filter { it.text.contains(query, ignoreCase = !matchCase) } }
    }

    /**
     * [page] at [width] pixels wide, with [edits] (those for this page) applied when there are any; also the page's
     * size in points as shown, which the editor maps the spans with, where each edit's words now are and which lines
     * moved down to make room. Null if it can't be drawn.
     */
    fun render(context: Context, page: Int, width: Int, edits: List<PdfTextEditor.Edit>): PagePreview? {
        val mine = edits.filter { it.page == page }
        fun plain() = renderPage(source, page, width)?.let { (bitmap, size) -> PagePreview(page, bitmap, size.first, size.second) }
        if (mine.isEmpty()) return plain()
        val preview = File(context.cacheDir, "pdfedit_preview_${UUID.randomUUID()}.pdf")
        return try {
            var outcome: PdfTextEditor.Outcome? = null
            // A fresh one-page document for each preview, so the session's copy is never changed and a preview
            // costs one page however long the PDF is. The page itself is cut out of the file once (see [pageCopy]).
            PDDocument.load(pageCopy(page)).use { single ->
                outcome = PdfTextEditor.apply(single, mine.map { it.copy(page = 0) }, ::phoneUnicodeFont, PhoneTextShaper, CarriedFonts(context), RenderedBackground)
                single.save(preview)
            }
            renderPage(preview, 0, width)?.let { (bitmap, size) ->
                PagePreview(
                    page, bitmap, size.first, size.second,
                    placed = outcome?.placed.orEmpty().map { it.copy(edit = it.edit.copy(page = page)) },
                    moved = outcome?.moved.orEmpty().mapKeys { it.key.second },
                    covered = outcome?.coveredEdits.orEmpty().map { it.copy(page = page) },
                    clipped = outcome?.clipped ?: 0,
                    sharedWith = outcome?.drawnIn?.get(0)?.let { pagesSharing(page, it) }.orEmpty(),
                )
            } ?: plain()
        } catch (_: Exception) {
            plain()
        } finally {
            preview.delete()
        }
    }

    /** Each page's drawings (forms), read once, for [pagesSharing]. */
    private val formsOfPage = HashMap<Int, Set<com.tom_roush.pdfbox.cos.COSStream>>()

    /**
     * Other pages (0-based) that draw a drawing with words in it that the drawings called [names] on [page] hold: the
     * preview is made from the page alone, so it can't see them (M2). Said before Save: the old words stay there.
     */
    @Synchronized
    fun pagesSharing(page: Int, names: Set<String>): Set<Int> {
        if (closed || names.isEmpty()) return emptySet()
        return runCatching { PdfFormInliner.pagesSharing(document, page, names, formsOfPage) }.getOrDefault(emptySet())
    }

    /** How many times a preview has read the whole source file; for tests (PLAN-perf-1). */
    @Volatile
    internal var sourceLoads = 0
        private set

    /** Unedited one-page copies of recently previewed pages, newest last; a few, as each can hold a page's photos. */
    private val pageCopies = object : LinkedHashMap<Int, ByteArray>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ByteArray>?) = size > MAX_PAGE_COPIES
    }

    /**
     * Page [page] alone as a saved PDF. Made from a fresh read of the file the first time the page is previewed, then
     * kept: before, every preview (one each 150 ms of typing) read the whole source PDF again (PLAN-perf-1). The
     * source never changes while the session is open, so a kept copy never goes stale.
     */
    internal fun pageCopy(page: Int): ByteArray {
        synchronized(pageCopies) { pageCopies[page] }?.let { return it }
        sourceLoads++
        val bytes = PDDocument.load(source, MemoryUsageSetting.setupTempFileOnly()).use { copy ->
            PDDocument().use { single ->
                val original = copy.getPage(page)
                val imported = single.importPage(original)
                // Inherited from the page tree in the source; the imported page has to carry them itself.
                imported.resources = original.resources
                imported.mediaBox = original.mediaBox
                imported.cropBox = original.cropBox
                imported.rotation = original.rotation
                // Which layers are off is in the source's catalogue: without it the preview showed hidden ones.
                PdfStructureCarry.appendLayers(single, copy)
                ByteArrayOutputStream().also { single.save(it) }.toByteArray()
            }
        }
        synchronized(pageCopies) { pageCopies[page] = bytes }
        return bytes
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        synchronized(pageCopies) { pageCopies.clear() }
        runCatching { document.close() }
        source.delete()
    }

    companion object {
        suspend fun open(context: Context, uri: Uri): PdfTextEditSession = withContext(Dispatchers.IO) {
            val copy = PdfToolsEngine.copyUriToTemp(context, uri, "pdfedit_src_${UUID.randomUUID()}.pdf")
            try {
                PdfTextEditSession(copy, PDDocument.load(copy, MemoryUsageSetting.setupTempFileOnly()))
            } catch (error: Throwable) {
                copy.delete()
                throw error
            }
        }

        /** Page [index] of [file] drawn on white at [width] pixels, and its shown size in points. */
        private fun renderPage(file: File, index: Int, width: Int): Pair<Bitmap, Pair<Float, Float>>? = runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    renderer.openPage(index).use { page ->
                        val (pixelsWide, pixelsHigh) = previewSize(page.width, page.height, width)
                        val bitmap = createBitmap(pixelsWide, pixelsHigh)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap to (page.width.toFloat() to page.height.toFloat())
                    }
                }
            }
        }.getOrNull()
    }
}

/** How many one-page copies an Edit PDF session keeps for its previews. */
private const val MAX_PAGE_COPIES = 3

/** The most pixels a page preview may have (about 40 MB as a picture), and its longest side. */
private const val MAX_PREVIEW_PIXELS = 10_000_000.0
private const val MAX_PREVIEW_SIDE = 8192.0

/**
 * The picture size for a page of [pageWidth] x [pageHeight] points drawn [width] pixels wide. A very long page (a
 * till receipt, a web page saved as one sheet) is drawn smaller: at full width its picture ran to hundreds of
 * megabytes, could not be made, and the editor showed its spinner for ever.
 */
internal fun previewSize(pageWidth: Int, pageHeight: Int, width: Int): Pair<Int, Int> {
    val wide = width.coerceAtLeast(1).toDouble()
    val high = (wide * pageHeight.coerceAtLeast(1) / pageWidth.coerceAtLeast(1)).coerceAtLeast(1.0)
    val shrink = minOf(1.0, sqrt(MAX_PREVIEW_PIXELS / (wide * high)), MAX_PREVIEW_SIDE / maxOf(wide, high))
    return (wide * shrink).toInt().coerceAtLeast(1) to (high * shrink).toInt().coerceAtLeast(1)
}

/**
 * A page as the editor shows it: [bitmap] of page [page], its size in points as shown, the box of each edit's words
 * ([placed]) and the lines that moved down to make room (span index to points, [moved]).
 */
internal class PagePreview(
    val page: Int,
    val bitmap: Bitmap,
    val width: Float,
    val height: Float,
    val placed: List<PdfTextEditor.Placed> = emptyList(),
    val moved: Map<Int, Float> = emptyMap(),
    /** Edits whose old words can't be cut out (inside a drawing that can't be opened up): they will only be covered. */
    val covered: List<PdfTextEditor.Edit> = emptyList(),
    /** How many edits are too long for their column even at half size and are cut off at its edge. */
    val clipped: Int = 0,
    /** Other pages (0-based) that draw a drawing whose words the edits cut here: the old words stay in the file there (M2). */
    val sharedWith: Set<Int> = emptySet(),
)

/**
 * The colour behind lines on a page, read from the page drawn by PDFBox (W2-A): the box over words that can't be cut
 * out then matches a coloured header instead of showing as a white patch. Null for a box it can't read.
 */
internal object RenderedBackground : PdfTextEditor.Background {
    /** The page is drawn no larger than this many pixels on its longest side. */
    private const val SIDE_PX = 1200f

    override fun colours(doc: PDDocument, pageIndex: Int, boxes: List<FloatArray>): List<Int?> {
        if (boxes.isEmpty()) return emptyList()
        val crop = doc.getPage(pageIndex).cropBox
        val scale = (SIDE_PX / maxOf(crop.width, crop.height, 1f)).coerceAtMost(2f)
        val bitmap = PdfPageDrawer(doc).renderImage(pageIndex, scale)
        return try { boxes.map { backgroundAround(bitmap, it, scale) } } finally { bitmap.recycle() }
    }
}

/**
 * The commonest colour (0xRRGGBB) in a thin ring just outside [box] (display points: left, top, right, bottom) on
 * [bitmap], drawn at [scale] pixels a point: the background the line sits on, not its letters. Null when the ring is off
 * the picture.
 */
internal fun backgroundAround(bitmap: Bitmap, box: FloatArray, scale: Float): Int? {
    val gap = 1.5f * scale
    val ring = 3f * scale
    val l0 = ((box[0] * scale) - gap - ring).toInt().coerceAtLeast(0)
    val t0 = ((box[1] * scale) - gap - ring).toInt().coerceAtLeast(0)
    val r0 = ((box[2] * scale) + gap + ring).toInt().coerceAtMost(bitmap.width - 1)
    val b0 = ((box[3] * scale) + gap + ring).toInt().coerceAtMost(bitmap.height - 1)
    if (r0 <= l0 || b0 <= t0) return null
    val li = box[0] * scale - gap
    val ti = box[1] * scale - gap
    val ri = box[2] * scale + gap
    val bi = box[3] * scale + gap
    // Colours counted in buckets of 16 levels a channel; the winning bucket's pixels are averaged.
    val buckets = HashMap<Int, LongArray>()
    val row = IntArray(r0 - l0 + 1)
    for (y in t0..b0) {
        bitmap.getPixels(row, 0, row.size, l0, y, row.size, 1)
        for (i in row.indices) {
            val x = l0 + i
            if (x > li && x < ri && y > ti && y < bi) continue
            val p = row[i]
            val rgb = if ((p ushr 24) == 0) 0xFFFFFF else p and 0xFFFFFF
            val key = ((rgb shr 20) and 0xF shl 8) or ((rgb shr 12) and 0xF shl 4) or ((rgb shr 4) and 0xF)
            val sum = buckets.getOrPut(key) { LongArray(4) }
            sum[0]++; sum[1] += (rgb shr 16) and 0xFF; sum[2] += (rgb shr 8) and 0xFF; sum[3] += rgb and 0xFF
        }
    }
    val best = buckets.values.maxByOrNull { it[0] } ?: return null
    val n = best[0].coerceAtLeast(1)
    return ((best[1] / n).toInt() shl 16) or ((best[2] / n).toInt() shl 8) or (best[3] / n).toInt()
}

/**
 * Hindi, Kannada, Malayalam, Tamil, Telugu and other scripts whose letters join: Android sets the words (it knows how
 * the letters combine) and gives their outlines, which the editor draws on the page as shapes. PDFBox writing the same
 * letters one by one leaves them apart and out of order.
 */
internal object PhoneTextShaper : PdfTextEditor.Shaper {
    /** Outlines are taken at this size and scaled down, so curves keep their shape. */
    private const val EM = 200f

    /** Emoji are pictures this many pixels to their size: sharp in print at the sizes words are written in. */
    private const val PICTURE_EM = 128f

    private fun paint(family: PdfTextEditor.Family, bold: Boolean, italic: Boolean, em: Float = EM) = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textSize = em
        val base = when (family) {
            PdfTextEditor.Family.SERIF, PdfTextEditor.Family.GELASIO, PdfTextEditor.Family.TINOS, PdfTextEditor.Family.CALADEA -> Typeface.SERIF
            PdfTextEditor.Family.MONO -> Typeface.MONOSPACE
            else -> Typeface.SANS_SERIF
        }
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        typeface = Typeface.create(base, style)
    }

    override fun width(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean): Float =
        paint(family, bold, italic).measureText(text) / EM

    override fun outline(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean): List<FloatArray> {
        val path = android.graphics.Path()
        paint(family, bold, italic).getTextPath(text, 0, text.length, 0f, 0f, path)
        val contours = ArrayList<FloatArray>()
        val measure = PathMeasure(path, false)
        val point = FloatArray(2)
        do {
            val length = measure.length
            if (length <= 0f) continue
            val points = if (Build.VERSION.SDK_INT >= 26) {
                // The contour on its own, as straight pieces that stay within a quarter of a unit of the curve.
                val contour = android.graphics.Path()
                measure.getSegment(0f, length, contour, true)
                val approximate = contour.approximate(0.25f)
                FloatArray((approximate.size / 3) * 2) { i -> approximate[i / 2 * 3 + 1 + i % 2] }
            } else {
                val steps = (length / 1.5f).toInt().coerceIn(8, 2000)
                FloatArray(steps * 2).also { out ->
                    for (step in 0 until steps) {
                        measure.getPosTan(length * step / steps, point, null)
                        out[step * 2] = point[0]
                        out[step * 2 + 1] = point[1]
                    }
                }
            }
            // Android draws downwards; the page's text goes upwards.
            for (i in points.indices) points[i] = if (i % 2 == 0) points[i] / EM else -points[i] / EM
            if (points.size >= 6) contours += points
        } while (measure.nextContour())
        return contours
    }

    override fun picture(letter: String): PdfTextEditor.Picture? {
        val paint = paint(PdfTextEditor.Family.SANS, bold = false, italic = false, em = PICTURE_EM)
        val m = paint.fontMetrics
        val wide = kotlin.math.ceil(paint.measureText(letter)).toInt()
        val high = kotlin.math.ceil(m.descent - m.ascent).toInt()
        if (wide <= 0 || high <= 0) return null
        val bitmap = createBitmap(wide, high)
        android.graphics.Canvas(bitmap).drawText(letter, 0f, -m.ascent, paint)
        val pixels = IntArray(wide * high).also { bitmap.getPixels(it, 0, wide, 0, 0, wide, high) }
        if (pixels.all { it ushr 24 == 0 }) { bitmap.recycle(); return null }
        return PdfTextEditor.Picture(bitmap, left = 0f, bottom = -(high + m.ascent) / PICTURE_EM, width = wide / PICTURE_EM, height = high / PICTURE_EM)
    }
}

/**
 * The fonts the app carries for Edit PDF (F207): Roboto, Inter, Montserrat and Gelasio (a free serif drawn to the
 * measure of Georgia, which is not free to ship), each in regular, bold, italic and bold italic. The files in
 * `res/font` hold Latin letters, punctuation and money signs only (about 70 KB each); text they can't show falls back
 * to a standard font. PDFBox embeds just the letters used.
 */
internal class CarriedFonts(private val context: Context) : PdfTextEditor.FontSource {
    override fun load(doc: PDDocument, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean): PDFont? {
        val resource = resourceOf(family, bold, italic) ?: return null
        return context.resources.openRawResource(resource).use { PDType0Font.load(doc, it, true) }
    }

    companion object {
        /** The font file for [family] in the weight and slant asked for; null for a family the app carries no file for. */
        fun resourceOf(family: PdfTextEditor.Family, bold: Boolean, italic: Boolean): Int? = when (family) {
            PdfTextEditor.Family.ROBOTO -> pick(bold, italic, R.font.roboto_regular, R.font.roboto_bold, R.font.roboto_italic, R.font.roboto_bold_italic)
            PdfTextEditor.Family.INTER -> pick(bold, italic, R.font.inter_regular, R.font.inter_bold, R.font.inter_italic, R.font.inter_bold_italic)
            PdfTextEditor.Family.GELASIO -> pick(bold, italic, R.font.gelasio_regular, R.font.gelasio_bold, R.font.gelasio_italic, R.font.gelasio_bold_italic)
            PdfTextEditor.Family.MONTSERRAT -> pick(bold, italic, R.font.montserrat_regular, R.font.montserrat_bold, R.font.montserrat_italic, R.font.montserrat_bold_italic)
            PdfTextEditor.Family.ARIMO -> pick(bold, italic, R.font.arimo_regular, R.font.arimo_bold, R.font.arimo_italic, R.font.arimo_bold_italic)
            PdfTextEditor.Family.TINOS -> pick(bold, italic, R.font.tinos_regular, R.font.tinos_bold, R.font.tinos_italic, R.font.tinos_bold_italic)
            PdfTextEditor.Family.CARLITO -> pick(bold, italic, R.font.carlito_regular, R.font.carlito_bold, R.font.carlito_italic, R.font.carlito_bold_italic)
            PdfTextEditor.Family.CALADEA -> pick(bold, italic, R.font.caladea_regular, R.font.caladea_bold, R.font.caladea_italic, R.font.caladea_bold_italic)
            PdfTextEditor.Family.OPEN_SANS -> pick(bold, italic, R.font.open_sans_regular, R.font.open_sans_bold, R.font.open_sans_italic, R.font.open_sans_bold_italic)
            PdfTextEditor.Family.POPPINS -> pick(bold, italic, R.font.poppins_regular, R.font.poppins_bold, R.font.poppins_italic, R.font.poppins_bold_italic)
            PdfTextEditor.Family.DANCING_SCRIPT -> pick(bold, italic, R.font.signature_dancing_script, R.font.dancing_script_bold, R.font.signature_dancing_script, R.font.dancing_script_bold)
            else -> null
        }

        private fun pick(bold: Boolean, italic: Boolean, regular: Int, boldFont: Int, italicFont: Int, boldItalic: Int): Int = when {
            bold && italic -> boldItalic
            bold -> boldFont
            italic -> italicFont
            else -> regular
        }
    }
}

internal object PdfTextEditTool {
    /** Writes [outputFile]: the PDF at [uri] with [edits] applied. */
    suspend fun save(context: Context, uri: Uri, edits: List<PdfTextEditor.Edit>, outputFile: File): PdfToolResult =
        withContext(BackgroundWork.tools) {
            val temp = PdfToolsEngine.copyUriToTemp(context, uri, "pdfedit_in_${UUID.randomUUID()}.pdf")
            val parent = outputFile.parentFile ?: context.cacheDir
            parent.mkdirs()
            val staging = File(parent, "${outputFile.name}.tmp_${UUID.randomUUID()}")
            try {
                val (pages, outcome) = PDDocument.load(temp, MemoryUsageSetting.setupTempFileOnly()).use { document ->
                    if (document.isEncrypted) document.isAllSecurityToBeRemoved = true
                    val outcome = PdfTextEditor.apply(document, edits, ::phoneUnicodeFont, PhoneTextShaper, CarriedFonts(context), RenderedBackground)
                    // Words drawn as shapes (Indian scripts, Arabic) get their text back as an invisible layer over them (W1-B),
                    // so the saved PDF can be searched and copied. A failure here must not lose the edit itself.
                    if (outcome.shaped > 0) runCatching { ShapedTextLayer.append(document, outcome.placed, PhoneTextShaper) }
                    FileOutputStream(staging).use { fos ->
                        document.save(fos)
                        fos.flush()
                        runCatching { fos.fd.sync() }
                    }
                    document.numberOfPages to outcome
                }
                val warnings = buildList {
                    if (outcome.shaped > 0) add(AppStrings.plural(R.plurals.tools_edit_shaped, outcome.shaped, outcome.shaped))
                    val similar = outcome.similarFont - outcome.shaped
                    if (similar > 0) add(AppStrings.plural(R.plurals.tools_edit_similar_font, similar, similar))
                    if (outcome.skipped > 0) add(AppStrings.plural(R.plurals.tools_edit_skipped, outcome.skipped, outcome.skipped))
                    if (outcome.covered > 0) add(AppStrings.plural(R.plurals.ep2_covered, outcome.covered, outcome.covered))
                    // Words cut from a drawing another page also draws stay in the file there (M2).
                    if (outcome.sharedPages.isNotEmpty()) {
                        val list = outcome.sharedPages.sorted().joinToString(", ") { (it + 1).toString() }
                        add(AppStrings.get(R.string.ep2_fix_shared_drawing, list))
                    } else if (outcome.sharedElsewhere) add(AppStrings.get(R.string.ep2_fix_shared_drawing_elsewhere))
                    if (outcome.clipped > 0) add(AppStrings.plural(R.plurals.ep2_clipped, outcome.clipped, outcome.clipped))
                }
                val notes = listOf(AppStrings.plural(R.plurals.tools_edit_done, outcome.applied, outcome.applied)) + warnings
                // Cancelled while saving: leave no finished-looking file behind (the catch below removes it).
                ensureActive()
                // The finished PDF goes into place in one step (F448: it used to be deleted here, so no file came out).
                if (!staging.renameTo(outputFile)) outputFile.deleteIfFails { staging.copyTo(outputFile, overwrite = true) }
                PdfToolResult(
                    outputFile = outputFile,
                    pageCount = pages,
                    originalSizeBytes = temp.length(),
                    outputSizeBytes = outputFile.length(),
                    message = notes.joinToString(" "),
                    warnings = warnings.joinToString(" ")
                )
            } catch (error: Throwable) {
                staging.delete()
                throw error
            } finally {
                staging.delete()
                temp.delete()
            }
        }
}
