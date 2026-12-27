package com.example.scanpro.imaging

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.userRequire
import com.tom_roush.pdfbox.contentstream.PDContentStream
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.Normalizer
import java.util.Collections
import java.util.IdentityHashMap
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Crop PDF pages (F172). Each page's crop box is tightened, either to its content (auto-trim, with a little padding)
 * or by margins the user gives. Only the crop box changes: the page's content, text layer and size on disk are kept,
 * and any viewer shows the cropped page. A page is measured as it is displayed (after its /Rotate), so "top" means the
 * top the user sees; [displayRectToUserSpace] turns that back into the page's own coordinates.
 */
object PdfCropTools {
    enum class Mode { AUTO, MARGINS }

    /** Padding is for AUTO (around the content found); the four margins are for MARGINS. All in millimetres. */
    data class CropOptions(
        val mode: Mode = Mode.AUTO,
        val paddingMm: Float = 3f,
        val topMm: Float = 0f,
        val bottomMm: Float = 0f,
        val leftMm: Float = 0f,
        val rightMm: Float = 0f
    )

    /** What a page is before cropping: its crop box in its own coordinates, and how it is turned for display. */
    internal class PageShape(val cropBox: PDRectangle, val rotation: Int) {
        val displayWidth: Float get() = if (rotation % 180 == 0) cropBox.width else cropBox.height
        val displayHeight: Float get() = if (rotation % 180 == 0) cropBox.height else cropBox.width
    }

    const val PT_PER_MM = 72f / 25.4f
    /** Pages are drawn this big (long side, pixels) to find their content: enough for a 1 mm margin at A4. */
    internal const val AUTO_RENDER_SIDE = 600
    /** A pixel darker than this (0..255 luma) counts as content. Paper photographed a little grey still passes. */
    internal const val CONTENT_LUMA = 225
    /** A crop box narrower or shorter than this (points) would be a mistake; the page is then left as it is. */
    internal const val MIN_SIDE_PT = 36f

    /**
     * A rectangle given on the displayed page ([left], [top], [right], [bottom] in points from the display's top-left
     * corner) as a rectangle in the page's own coordinate space, inside [shape]'s crop box. The display is the page
     * turned clockwise by [PageShape.rotation] degrees: with 90, the page's left edge runs along the display's top.
     */
    internal fun displayRectToUserSpace(shape: PageShape, left: Float, top: Float, right: Float, bottom: Float): PDRectangle {
        val box = shape.cropBox
        val x0 = box.lowerLeftX
        val y0 = box.lowerLeftY
        val w = box.width
        val h = box.height
        fun user(dx: Float, dy: Float): Pair<Float, Float> = when (((shape.rotation % 360) + 360) % 360) {
            90 -> (x0 + dy) to (y0 + dx)
            180 -> (x0 + w - dx) to (y0 + dy)
            270 -> (x0 + w - dy) to (y0 + h - dx)
            else -> (x0 + dx) to (y0 + h - dy)
        }
        val corners = listOf(user(left, top), user(right, top), user(right, bottom), user(left, bottom))
        val minX = corners.minOf { it.first }
        val maxX = corners.maxOf { it.first }
        val minY = corners.minOf { it.second }
        val maxY = corners.maxOf { it.second }
        return PDRectangle(minX, minY, maxX - minX, maxY - minY)
    }

    /**
     * A rectangle in page coordinates relative to the crop box's lower-left corner ([x0], [y0], [x1], [y1]; y up) as
     * display points from the top-left corner of the page shown turned by [rotation]: the inverse of
     * [displayRectToUserSpace]. [width] and [height] are the crop box's own (unturned) size.
     */
    internal fun userRectToDisplay(x0: Float, y0: Float, x1: Float, y1: Float, rotation: Int, width: Float, height: Float): RectF {
        val turn = ((rotation % 360) + 360) % 360
        fun dx(ux: Float, uy: Float): Float = when (turn) { 90 -> uy; 180 -> width - ux; 270 -> height - uy; else -> ux }
        fun dy(ux: Float, uy: Float): Float = when (turn) { 90 -> ux; 180 -> uy; 270 -> width - ux; else -> height - uy }
        val xs = floatArrayOf(dx(x0, y0), dx(x1, y0), dx(x1, y1), dx(x0, y1))
        val ys = floatArrayOf(dy(x0, y0), dy(x1, y0), dy(x1, y1), dy(x0, y1))
        return RectF(xs.min(), ys.min(), xs.max(), ys.max())
    }

    /**
     * A rectangle given in a turned frame (top-left origin, the page turned by [frameRotation], as PDFBox measures text
     * in its own writing direction) as display points on the page shown turned by [pageRotation].
     */
    internal fun frameRectToDisplay(
        left: Float, top: Float, right: Float, bottom: Float,
        frameRotation: Int, pageRotation: Int, width: Float, height: Float
    ): RectF {
        val user = displayRectToUserSpace(PageShape(PDRectangle(0f, 0f, width, height), frameRotation), left, top, right, bottom)
        return userRectToDisplay(user.lowerLeftX, user.lowerLeftY, user.upperRightX, user.upperRightY, pageRotation, width, height)
    }

    /**
     * The smallest rectangle (display points, top-left origin) holding every pixel of [bitmap] darker than
     * [CONTENT_LUMA], grown by [paddingPt] and clamped to the page; null for a blank page.
     */
    internal fun contentBounds(bitmap: Bitmap, displayWidth: Float, displayHeight: Float, paddingPt: Float): RectF? {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val p = pixels[row + x]
                val luma = (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000
                if (luma < CONTENT_LUMA) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < 0) return null
        val sx = displayWidth / w
        val sy = displayHeight / h
        return RectF(
            (minX * sx - paddingPt).coerceAtLeast(0f),
            (minY * sy - paddingPt).coerceAtLeast(0f),
            ((maxX + 1) * sx + paddingPt).coerceAtMost(displayWidth),
            ((maxY + 1) * sy + paddingPt).coerceAtMost(displayHeight)
        )
    }

    /**
     * The new crop box of every page, or null where the page is left alone (blank, or the result would be too small).
     * [draw] renders page [i] as displayed into the bitmap given, white background; it is only called in AUTO mode.
     */
    internal suspend fun cropBoxes(
        pageCount: Int,
        shape: (Int) -> PageShape,
        draw: (index: Int, target: Bitmap) -> Unit,
        options: CropOptions,
        onPage: (Int) -> Unit = {}
    ): List<PDRectangle?> {
        var bitmap: Bitmap? = null
        try {
            return List(pageCount) { i ->
                if (!coroutineContext.isActive) throw InterruptedException("Crop cancelled")
                onPage(i)
                val page = shape(i)
                val dw = page.displayWidth
                val dh = page.displayHeight
                val display: RectF? = when (options.mode) {
                    Mode.MARGINS -> RectF(
                        options.leftMm * PT_PER_MM,
                        options.topMm * PT_PER_MM,
                        dw - options.rightMm * PT_PER_MM,
                        dh - options.bottomMm * PT_PER_MM
                    )
                    Mode.AUTO -> {
                        val scale = AUTO_RENDER_SIDE / max(dw, dh).coerceAtLeast(1f)
                        val w = (dw * scale).toInt().coerceAtLeast(1)
                        val h = (dh * scale).toInt().coerceAtLeast(1)
                        val canvas = bitmap?.takeIf { it.width == w && it.height == h }
                            ?: createBitmap(w, h).also { bitmap?.recycle(); bitmap = it }
                        canvas.eraseColor(Color.WHITE)
                        draw(i, canvas)
                        contentBounds(canvas, dw, dh, options.paddingMm * PT_PER_MM)
                    }
                }
                if (display == null || display.width() < MIN_SIDE_PT || display.height() < MIN_SIDE_PT) return@List null
                val box = displayRectToUserSpace(page, display.left, display.top, display.right, display.bottom)
                // Unchanged within a point: not worth marking the page as cropped.
                val old = page.cropBox
                val same = abs(box.lowerLeftX - old.lowerLeftX) < 1f && abs(box.lowerLeftY - old.lowerLeftY) < 1f &&
                    abs(box.width - old.width) < 1f && abs(box.height - old.height) < 1f
                if (same) null else box
            }
        } finally {
            bitmap?.recycle()
        }
    }

    /**
     * [boxes] grown to hold every stamp, comment and form field on their page (cut to the page's own crop box). Android's
     * renderer draws none of them, so the content it measures can end above a signature or stamp, which the crop then hid.
     */
    internal fun widenToAnnotations(doc: PDDocument, boxes: List<PDRectangle?>): List<PDRectangle?> = boxes.mapIndexed { i, box ->
        if (box == null || i >= doc.numberOfPages) return@mapIndexed box
        val page = doc.getPage(i)
        val whole = page.cropBox
        var llx = box.lowerLeftX; var lly = box.lowerLeftY; var urx = box.upperRightX; var ury = box.upperRightY
        for (r in annotationBoxes(page)) {
            llx = min(llx, r.lowerLeftX); lly = min(lly, r.lowerLeftY); urx = max(urx, r.upperRightX); ury = max(ury, r.upperRightY)
        }
        val same = abs(llx - whole.lowerLeftX) < 1f && abs(lly - whole.lowerLeftY) < 1f &&
            abs(urx - whole.upperRightX) < 1f && abs(ury - whole.upperRightY) < 1f
        if (same) null else PDRectangle(llx, lly, urx - llx, ury - lly)
    }

    /** Where the stamps, comments and form fields of [page] are, each cut to the page's crop box. */
    private fun annotationBoxes(page: PDPage): List<PDRectangle> {
        val whole = page.cropBox
        return PdfToolsEngine.shownAnnotations(page).mapNotNull { annotation ->
            val r = runCatching { annotation.rectangle }.getOrNull() ?: return@mapNotNull null
            val x0 = max(r.lowerLeftX, whole.lowerLeftX); val y0 = max(r.lowerLeftY, whole.lowerLeftY)
            val x1 = min(r.upperRightX, whole.upperRightX); val y1 = min(r.upperRightY, whole.upperRightY)
            if (x1 <= x0 || y1 <= y0) null else PDRectangle(x0, y0, x1 - x0, y1 - y0)
        }
    }

    /** The same places on the first page of the PDF at [uri], as display points, for the Auto preview; empty when it cannot be read. */
    internal suspend fun firstPageAnnotations(context: Context, uri: Uri): List<RectF> = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "crop_marks_${UUID.randomUUID()}.pdf")
        try {
            PdfToolsEngine.loadPdf(temp).use { doc ->
                val page = doc.getPage(0)
                val crop = page.cropBox
                annotationBoxes(page).map {
                    userRectToDisplay(
                        it.lowerLeftX - crop.lowerLeftX, it.lowerLeftY - crop.lowerLeftY, it.upperRightX - crop.lowerLeftX, it.upperRightY - crop.lowerLeftY,
                        page.rotation, crop.width, crop.height
                    )
                }
            }
        } finally {
            temp.delete()
        }
    }

    /**
     * What Auto keeps of a page [width] x [height] points as shown, for the preview: the [content] with [paddingPt] around
     * it, grown to the [annotations] as [widenToAnnotations] grows the saved crop.
     */
    internal fun autoFrame(content: RectF, paddingPt: Float, annotations: List<RectF>, width: Float, height: Float): RectF {
        val frame = RectF(
            (content.left - paddingPt).coerceAtLeast(0f), (content.top - paddingPt).coerceAtLeast(0f),
            (content.right + paddingPt).coerceAtMost(width), (content.bottom + paddingPt).coerceAtMost(height)
        )
        annotations.forEach { frame.union(it) }
        return frame
    }

    /** Sets each page's crop box from [boxes] (null leaves the page as it is) and returns how many changed. */
    internal fun applyCropBoxes(doc: PDDocument, boxes: List<PDRectangle?>): Int {
        var changed = 0
        boxes.forEachIndexed { i, box ->
            if (box != null && i < doc.numberOfPages) {
                val page = doc.getPage(i)
                page.cropBox = box
                // The trim, bleed and art boxes must lie inside the crop box; left larger, a print shop or a viewer
                // that honours them showed or printed the cut-away margins again (F290). Clipped, or dropped when
                // they no longer overlap (they then default to the crop box).
                for (key in listOf("TrimBox", "BleedBox", "ArtBox")) {
                    val name = COSName.getPDFName(key)
                    val arr = page.cosObject.getDictionaryObject(name) as? COSArray ?: continue
                    val old = PDRectangle(arr)
                    val llx = maxOf(old.lowerLeftX, box.lowerLeftX); val lly = maxOf(old.lowerLeftY, box.lowerLeftY)
                    val urx = minOf(old.upperRightX, box.upperRightX); val ury = minOf(old.upperRightY, box.upperRightY)
                    if (urx - llx < 1f || ury - lly < 1f) page.cosObject.removeItem(name)
                    else page.cosObject.setItem(name, PDRectangle(llx, lly, urx - llx, ury - lly).cosArray)
                }
                changed++
            }
        }
        return changed
    }

    /**
     * The new crop box of every page under [plan] (crop chosen by hand, F241), or null where the page is left alone:
     * kept whole, or a crop narrower or shorter than [MIN_SIDE_PT] (the editor never makes one, a damaged page might).
     */
    internal fun planBoxes(shapes: List<PageShape>, plan: CropPlan): List<PDRectangle?> = shapes.mapIndexed { i, page ->
        val crop = plan.forPage(i)
        if (crop.isWhole) return@mapIndexed null
        val dw = page.displayWidth
        val dh = page.displayHeight
        val left = crop.left.coerceIn(0f, 1f) * dw
        val top = crop.top.coerceIn(0f, 1f) * dh
        val right = crop.right.coerceIn(0f, 1f) * dw
        val bottom = crop.bottom.coerceIn(0f, 1f) * dh
        if (right - left < MIN_SIDE_PT || bottom - top < MIN_SIDE_PT) return@mapIndexed null
        displayRectToUserSpace(page, left, top, right, bottom)
    }

    /** Crops each page as [plan] says (the same crop on all pages, or one of its own on some). */
    suspend fun cropPdfPlan(
        context: Context,
        inputUri: Uri,
        plan: CropPlan,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, inputUri, "crop_in_${UUID.randomUUID()}.pdf")
        try {
            PdfToolsEngine.loadPdf(temp).use { doc ->
                val total = doc.numberOfPages
                userRequire(total > 0, R.string.tools_err_no_pages)
                onProgress(1, 2, AppStrings.get(R.string.tools_crop_pdf_progress))
                val shapes = List(total) { i -> doc.getPage(i).let { PageShape(it.cropBox, it.rotation) } }
                val changed = applyCropBoxes(doc, planBoxes(shapes, plan))
                userRequire(changed > 0, R.string.tools_crop_pdf_err_nothing)
                outputFile.parentFile?.mkdirs()
                doc.save(outputFile)
                onProgress(2, 2, AppStrings.get(R.string.tools_crop_pdf_progress))
                PdfToolResult(
                    outputFile = outputFile,
                    pageCount = total,
                    originalSizeBytes = temp.length(),
                    outputSizeBytes = outputFile.length(),
                    message = AppStrings.plural(R.plurals.tools_crop_pdf_done, changed, changed)
                )
            }
        } catch (error: Throwable) {
            outputFile.delete()
            throw error
        } finally {
            temp.delete()
        }
    }

    suspend fun cropPdf(
        context: Context,
        inputUri: Uri,
        options: CropOptions,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, inputUri, "crop_in_${UUID.randomUUID()}.pdf")
        try {
            PdfToolsEngine.loadPdf(temp).use { doc ->
                val total = doc.numberOfPages
                userRequire(total > 0, R.string.tools_err_no_pages)
                val shapes = List(total) { i -> doc.getPage(i).let { PageShape(it.cropBox, it.rotation) } }
                val boxes = if (options.mode == Mode.MARGINS) {
                    cropBoxes(total, { shapes[it] }, { _, _ -> }, options) { onProgress(it + 1, total, AppStrings.get(R.string.tools_new_progress_page, it + 1, total)) }
                } else {
                    ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfToolsEngine.openRenderer(pfd, temp).use { renderer ->
                            var open: PdfRenderer.Page? = null
                            fun page(i: Int): PdfRenderer.Page = open?.takeIf { it.index == i } ?: run { open?.close(); open = null; renderer.openPage(i).also { open = it } }
                            try {
                                cropBoxes(
                                    pageCount = min(total, renderer.pageCount),
                                    shape = { shapes[it] },
                                    draw = { i, target -> page(i).render(target, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) },
                                    options = options
                                ) { onProgress(it + 1, total, AppStrings.get(R.string.tools_new_progress_page, it + 1, total)) }
                            } finally {
                                open?.close()
                            }
                        }
                    }
                }
                val changed = applyCropBoxes(doc, if (options.mode == Mode.AUTO) widenToAnnotations(doc, boxes) else boxes)
                userRequire(changed > 0, R.string.tools_crop_pdf_err_nothing)
                outputFile.parentFile?.mkdirs()
                doc.save(outputFile)
                PdfToolResult(
                    outputFile = outputFile,
                    pageCount = total,
                    originalSizeBytes = temp.length(),
                    outputSizeBytes = outputFile.length(),
                    message = AppStrings.plural(R.plurals.tools_crop_pdf_done, changed, changed)
                )
            }
        } catch (error: Throwable) {
            outputFile.delete()
            throw error
        } finally {
            temp.delete()
        }
    }
}

/**
 * Redact text (F172, rebuilt F212): every occurrence of the given words is blacked out, and each page with a match is
 * redrawn as a picture, so the words are gone from the file rather than hidden under a box. Pages without a match keep
 * their text layer, but are copied without anything that could still lead back to a redacted page: references to the
 * original pages (links, comment and form-field parents) point at the new pages, and pictures or forms a page lists but
 * never draws (a shared resource list) are left out. The document's title, author, bookmarks and form data are not
 * carried over at all. Make searchable can give a redacted page its text back, without the redacted words.
 *
 * The search ignores case and accents unless "match case" is on, finds words broken over two lines (with or without a
 * hyphen), treats ligatures, curly quotes and dashes like their plain forms, and also looks in comments and form fields:
 * a comment or field that contains a word is blacked out where it sits, and its page becomes a picture too.
 */
object PdfRedactTools {
    /** Rectangles are in display points from the page's top-left corner (the page as it is shown, after /Rotate). */
    /** [occurrence] numbers the place found (one place over two lines has two boxes with the same number); -1 for drawn boxes. */
    internal class Match(val page: Int, val rect: RectF, val occurrence: Int = -1)

    /** What a search found: the boxes to black out, how many places matched, and on how many pages. */
    class RedactSearch internal constructor(
        internal val matches: List<Match>,
        val occurrences: Int,
        val pages: Int,
        /** Matches for each term, in the order the terms were given (after trimming and removing repeats). */
        val perTerm: List<Int>,
    ) {
        /** The boxes on page [page] (0-based), in display points from its top-left corner. */
        fun boxesOn(page: Int): List<RectF> = matches.filter { it.page == page }.map { it.rect }

        /** The pages (0-based) holding at least one match, in order: each is previewed before the tool runs (B01). */
        val matchedPages: List<Int> get() = matches.map { it.page }.distinct().sorted()

        /** E21: each place found on [page] (0-based), by its number, with its boxes, so one can be kept. */
        fun occurrencesOn(page: Int): Map<Int, List<RectF>> =
            matches.filter { it.page == page }.groupBy({ it.occurrence }, { it.rect })

        /** The boxes on [page] that will be blacked out: those of the places in [kept] stay readable. */
        fun boxesOn(page: Int, kept: Set<Int>): List<RectF> =
            matches.filter { it.page == page && it.occurrence !in kept }.map { it.rect }
    }

    /** One page's searchable text: glyph boxes, their lines, and the text as searched (exact and folded). */
    internal class PageText(
        /** Four floats per glyph: left, top, right, bottom in display points. */
        val boxes: FloatArray,
        /** The line each glyph is on, so a match over two lines gets two boxes rather than one big one. */
        val lines: IntArray,
        val exact: String,
        val exactMap: IntArray,
        val folded: String,
        val foldedMap: IntArray,
        val annotations: List<AnnotationText>,
        /** The page's size as shown (after /Rotate), in points. */
        val widthPt: Float = 0f,
        val heightPt: Float = 0f,
        /** F924: the page is a picture (or holds unreadable codes), so words on it cannot be found by a search. */
        val unread: Boolean = false,
    )

    /** The words in one comment or form field, and where it sits on the page (display points). */
    internal class AnnotationText(val exact: String, val folded: String, val rect: RectF)

    /** The whole document's text, read once; searching it again as the words are typed is then instant. */
    class TextIndex internal constructor(internal val pages: List<PageText>) {
        val pageCount: Int get() = pages.size

        /** False for a scan without a text layer: nothing can be found until Make searchable has run. */
        val hasText: Boolean get() = pages.any { it.exact.isNotBlank() || it.annotations.isNotEmpty() }

        /** F924: the pages (counted from 1) whose words cannot be searched, such as scanned pages in a typed PDF. */
        val unreadPages: List<Int> get() = pages.indices.filter { pages[it].unread }.map { it + 1 }

        /** Page [page]'s size as shown (after /Rotate), in points; A4 when it could not be read. */
        fun pageSize(page: Int): Pair<Float, Float> = pages.getOrNull(page)
            ?.takeIf { it.widthPt > 0f && it.heightPt > 0f }?.let { it.widthPt to it.heightPt } ?: (595f to 842f)
    }

    /**
     * E17: one place where a search was found, for the viewer: its page, its boxes (display points from the page's
     * top-left corner, one per line) and the words around it, so a list of results can show it in context.
     */
    class TextHit internal constructor(val page: Int, val boxes: List<RectF>, val before: String, val match: String, val after: String)

    internal const val REDACT_DPI = 200
    internal const val REDACT_MAX_SIDE = 3500
    internal const val REDACT_JPEG_QUALITY = 85
    /** Boxes grow by this much (points) on every side, so the glyphs' anti-aliased fringe goes too. */
    private const val BOX_PADDING_PT = 1.5f
    private const val WORD_BREAK = -1
    private const val LINE_BREAK = -2

    /** Comment and form-field entries whose text is searched (PDF 32000-1, 12.5.2, 12.7.3). */
    private val ANNOTATION_TEXT_KEYS = listOf("Contents", "RC", "T", "Subj", "V", "DV", "TU").map { COSName.getPDFName(it) }

    // ---- Reading the text -----------------------------------------------------------------------------------------

    /** Reads every page's text and glyph positions. [checkCancelled] is called between pages. */
    internal fun buildIndex(doc: PDDocument, checkCancelled: () -> Unit = {}): TextIndex {
        val pages = ArrayList<PageText>(doc.numberOfPages)
        for (index in 0 until doc.numberOfPages) {
            checkCancelled()
            pages += indexPage(doc, index)
        }
        return TextIndex(pages)
    }

    /** Copies [uri] aside, reads its text into a [TextIndex] and removes the copy again (for the tool page's count). */
    suspend fun loadIndex(context: Context, uri: Uri): TextIndex = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "redact_find_${UUID.randomUUID()}.pdf")
        try {
            val job = coroutineContext[Job]
            PdfToolsEngine.loadPdf(temp).use { doc -> buildIndex(doc) { job?.ensureActive() } }
        } finally {
            temp.delete()
        }
    }

    private fun indexPage(doc: PDDocument, index: Int): PageText {
        val page = doc.getPage(index)
        val rotation = page.rotation
        val glyphText = ArrayList<String>()
        val rects = ArrayList<RectF>()
        val lineOf = ArrayList<Int>()
        val units = ArrayList<Int>()
        var line = 0
        val stripper = object : PDFTextStripper() {
            override fun writeString(string: String, textPositions: List<TextPosition>) {
                // One unit per glyph, with the glyph's own text: a ligature ("ﬁ") stays one glyph with two letters.
                for (p in textPositions) {
                    val unicode: String = p.unicode ?: continue
                    units += glyphText.size
                    glyphText += unicode
                    rects += glyphBox(p, rotation)
                    lineOf += line
                }
            }

            override fun writeWordSeparator() { units += WORD_BREAK }
            override fun writeLineSeparator() { units += LINE_BREAK; line++ }
            override fun writeParagraphSeparator() { units += LINE_BREAK; line++ }
        }
        stripper.sortByPosition = true
        stripper.startPage = index + 1
        stripper.endPage = index + 1
        stripper.getText(doc)

        val boxes = FloatArray(rects.size * 4)
        rects.forEachIndexed { i, r ->
            boxes[i * 4] = r.left; boxes[i * 4 + 1] = r.top; boxes[i * 4 + 2] = r.right; boxes[i * 4 + 3] = r.bottom
        }
        val (exact, exactMap) = haystack(units, glyphText, fold = false)
        val (folded, foldedMap) = haystack(units, glyphText, fold = true)
        val crop = runCatching { page.cropBox }.getOrNull()
        val turned = ((rotation % 360) + 360) % 360 == 90 || ((rotation % 360) + 360) % 360 == 270
        val w = crop?.width ?: 0f
        val h = crop?.height ?: 0f
        return PageText(
            boxes, lineOf.toIntArray(), exact, exactMap, folded, foldedMap, annotationTexts(page),
            widthPt = if (turned) h else w, heightPt = if (turned) w else h,
            // A blank page is not flagged: it has neither letters nor a picture.
            unread = PageTextRules.usableVisible(exact).let { visible ->
                if (visible == 0 && exact.isNotBlank()) true else PageTextRules.needsOcr(visible, hasImage = true) && PageTextRules.pageHasImage(page)
            }
        )
    }

    /**
     * A glyph's box in display points. PDFBox gives positions in the frame of the text's own direction; the box is
     * taken back to the page and then turned as the page is shown, so vertical text and rotated pages land right. It
     * reaches from the ascent to below the baseline, so descenders (g, p, y) and accents are covered too.
     */
    private fun glyphBox(p: TextPosition, pageRotation: Int): RectF {
        val size = p.textMatrix.scalingFactorY.takeIf { it > 0f } ?: (p.heightDir * 1.4f)
        val ascent = max(p.heightDir, size * 0.8f)
        val descent = size * 0.25f
        val left = p.xDirAdj
        val right = p.xDirAdj + max(p.widthDirAdj, 0.1f)
        val baseline = p.yDirAdj
        val box = PdfCropTools.frameRectToDisplay(left, baseline - ascent, right, baseline + descent, p.dir.toInt(), pageRotation, p.pageWidth, p.pageHeight)
        slantedGlyphBox(p, ascent, descent, pageRotation)?.let(box::union)
        return box
    }

    /**
     * F787: PDFBox knows only four writing directions. A glyph written at another angle (a stamp across the page) leans out
     * of the box above, so this is the box round its own four corners; null for level or upright text.
     */
    private fun slantedGlyphBox(p: TextPosition, ascent: Float, descent: Float, pageRotation: Int): RectF? {
        val m = p.textMatrix
        val along = hypot(m.scaleX, m.shearY)
        val up = hypot(m.shearX, m.scaleY)
        if (along <= 0f || up <= 0f) return null
        val ax = m.scaleX / along
        val ay = m.shearY / along
        val ux = m.shearX / up
        val uy = m.scaleY / up
        if (min(abs(ax), abs(ay)) < SLANT_MIN && min(abs(ux), abs(uy)) < SLANT_MIN) return null
        val length = hypot(p.endX - m.translateX, p.endY - m.translateY)
        val xs = ArrayList<Float>(4)
        val ys = ArrayList<Float>(4)
        for (t in floatArrayOf(0f, length)) for (h in floatArrayOf(ascent, -descent)) {
            xs += m.translateX + ax * t + ux * h
            ys += m.translateY + ay * t + uy * h
        }
        return PdfCropTools.userRectToDisplay(xs.min(), ys.min(), xs.max(), ys.max(), pageRotation, p.pageWidth, p.pageHeight)
    }

    /** Sine of the angle (about one degree) from which text counts as slanted. */
    private const val SLANT_MIN = 0.02f

    /**
     * The text as searched, with each character's glyph (-1 for a space). Spaces and line breaks become one space; a
     * word hyphenated at the end of a line is joined again ("confiden-" + "tial" reads "confidential").
     */
    private fun haystack(units: List<Int>, glyphText: List<String>, fold: Boolean): Pair<String, IntArray> {
        val normalised = glyphText.map { normaliseForSearch(it, fold) }
        val text = StringBuilder()
        val map = ArrayList<Int>()
        var space = false
        var swallow = false
        var softHyphen = false
        for ((k, unit) in units.withIndex()) {
            if (unit < 0) {
                if (swallow) continue
                val joinable = unit == LINE_BREAK && nextStartsWithLetter(units, k, normalised) && (
                    softHyphen || (text.length >= 2 && text[text.length - 1] == '-' && text[text.length - 2].isLetter())
                )
                if (joinable) {
                    if (!softHyphen) {
                        text.setLength(text.length - 1)
                        map.removeAt(map.size - 1)
                    }
                    swallow = true
                    space = false
                } else {
                    space = true
                }
                softHyphen = false
                continue
            }
            swallow = false
            for (ch in normalised[unit]) {
                if (ch == '­') { softHyphen = true; continue }
                softHyphen = false
                if (ch.isWhitespace()) { space = true; continue }
                if (space && text.isNotEmpty()) { text.append(' '); map.add(-1) }
                space = false
                text.append(ch)
                map.add(unit)
            }
        }
        return text.toString() to map.toIntArray()
    }

    private fun nextStartsWithLetter(units: List<Int>, from: Int, normalised: List<String>): Boolean {
        for (k in from + 1 until units.size) {
            val unit = units[k]
            if (unit < 0) continue
            return normalised[unit].firstOrNull()?.isLetter() == true
        }
        return false
    }

    /**
     * Text as it is compared: compatibility forms unfolded (ligatures, full-width letters), curly quotes and dashes as
     * plain ones; with [fold], also lower case and without accents (é → e). Hindi, Tamil and other scripts keep their
     * vowel signs: only the Latin combining accents are dropped.
     */
    internal fun normaliseForSearch(text: String, fold: Boolean): String {
        val compat = Normalizer.normalize(text, Normalizer.Form.NFKC)
        val source = if (fold) Normalizer.normalize(compat, Normalizer.Form.NFD) else compat
        val out = StringBuilder(source.length)
        for (ch in source) {
            if (fold && ch in '̀'..'ͯ') continue
            val plain = when (ch) {
                '‘', '’', '‛', '′' -> '\''
                '“', '”', '„', '″' -> '"'
                '‐', '‑', '‒', '–', '—', '−' -> '-'
                else -> ch
            }
            out.append(if (fold) plain.lowercaseChar() else plain)
        }
        return out.toString()
    }

    /** A typed term as searched, and the same without hyphens (it then also finds "well-" + "known" over two lines). */
    private fun needles(term: String, fold: Boolean): List<String> {
        val base = normaliseForSearch(term, fold).replace("­", "").split(WHITESPACE).filter { it.isNotEmpty() }.joinToString(" ")
        if (base.isEmpty()) return emptyList()
        val unhyphenated = base.replace("-", "")
        return if (unhyphenated != base && unhyphenated.isNotBlank()) listOf(base, unhyphenated) else listOf(base)
    }

    private val WHITESPACE = Regex("\\s+")

    /** The text of each comment and form field on [page] (not popups, which only show their note's text). */
    private fun annotationTexts(page: PDPage): List<AnnotationText> {
        val annotations = runCatching { page.annotations }.getOrNull() ?: return emptyList()
        if (annotations.isEmpty()) return emptyList()
        val crop = page.cropBox
        val out = ArrayList<AnnotationText>()
        for (annotation in annotations) {
            if (annotation is PDAnnotationPopup) continue
            val text = annotationText(annotation.cosObject)
            if (text.isBlank()) continue
            val r = annotation.rectangle ?: continue
            val rect = PdfCropTools.userRectToDisplay(
                r.lowerLeftX - crop.lowerLeftX, r.lowerLeftY - crop.lowerLeftY,
                r.upperRightX - crop.lowerLeftX, r.upperRightY - crop.lowerLeftY,
                page.rotation, crop.width, crop.height
            )
            val exact = normaliseForSearch(text, fold = false).split(WHITESPACE).joinToString(" ")
            val folded = normaliseForSearch(text, fold = true).split(WHITESPACE).joinToString(" ")
            out += AnnotationText(exact, folded, rect)
        }
        return out
    }

    /** The searchable strings of an annotation and, for a form field, of the fields above it (value, name, tooltip). */
    private fun annotationText(dict: COSDictionary): String {
        val parts = ArrayList<String>()
        var node: COSDictionary? = dict
        var depth = 0
        while (node != null && depth < 16) {
            for (key in ANNOTATION_TEXT_KEYS) cosText(node.getDictionaryObject(key))?.let { parts += it }
            node = node.getDictionaryObject(COSName.PARENT) as? COSDictionary
            depth++
        }
        // A link's web address can hold a name too (mailto:, a profile page).
        (dict.getDictionaryObject(COSName.A) as? COSDictionary)?.getDictionaryObject(COSName.URI)?.let { cosText(it)?.let { uri -> parts += uri } }
        return parts.joinToString("\n")
    }

    private fun cosText(value: COSBase?): String? = when (value) {
        is COSString -> value.string
        is COSName -> value.name
        is COSStream -> runCatching { value.toTextString() }.getOrNull()
        is COSArray -> (0 until value.size()).mapNotNull { cosText(value.getObject(it)) }.joinToString(" ")
        else -> null
    }

    // ---- Searching ------------------------------------------------------------------------------------------------

    /** Every occurrence of every term in [index]. Terms are trimmed; empty ones and repeats are ignored. */
    fun search(index: TextIndex, terms: List<String>, matchCase: Boolean, wholeWords: Boolean = true): RedactSearch {
        val wanted = terms.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val fold = !matchCase
        val variants = wanted.map { needles(it, fold) }
        val matches = ArrayList<Match>()
        val perTerm = IntArray(wanted.size)
        val pagesHit = HashSet<Int>()
        var occurrence = 0
        index.pages.forEachIndexed { pageIndex, page ->
            val hay = if (fold) page.folded else page.exact
            val map = if (fold) page.foldedMap else page.exactMap
            variants.forEachIndexed { t, needles ->
                for (needle in needles) {
                    for (from in occurrences(hay, needle, wholeWords)) {
                        val boxes = boxesFor(page, map, from, from + needle.length)
                        if (boxes.isNotEmpty()) {
                            val number = occurrence++
                            boxes.forEach { matches += Match(pageIndex, it, number) }
                            perTerm[t]++
                            pagesHit += pageIndex
                        }
                    }
                }
                for (annotation in page.annotations) {
                    val text = if (fold) annotation.folded else annotation.exact
                    if (needles.any { occurrences(text, it, wholeWords).isNotEmpty() }) {
                        matches += Match(pageIndex, RectF(annotation.rect), occurrence++)
                        perTerm[t]++
                        pagesHit += pageIndex
                    }
                }
            }
        }
        return RedactSearch(matches, perTerm.sum(), pagesHit.size, perTerm.toList())
    }

    /**
     * E17: every place [query] is found in the pages' text (case and accents ignored, inside longer words too, as the
     * viewer has always searched), in page order, with boxes and context. Hidden OCR text counts: it is page text.
     * [checkCancelled] is called before each page, so typing on stops a search for one common letter in a long PDF.
     */
    fun findHits(
        index: TextIndex,
        query: String,
        contextChars: Int = SNIPPET_CONTEXT,
        checkCancelled: () -> Unit = {},
    ): List<TextHit> {
        val variants = needles(query, fold = true)
        if (variants.isEmpty()) return emptyList()
        val hits = ArrayList<TextHit>()
        index.pages.forEachIndexed { pageIndex, page ->
            checkCancelled()
            // Each place once, even when the hyphen-free form of the words finds it again.
            val found = java.util.TreeMap<Int, Int>()
            for (needle in variants) {
                for (from in occurrences(page.folded, needle, wholeWords = false)) {
                    // The places kept so far never overlap, so only the nearest one on each side can overlap this one.
                    val previous = found.floorEntry(from)
                    val next = found.ceilingKey(from)
                    if ((previous == null || previous.key + previous.value <= from) && (next == null || next >= from + needle.length)) {
                        found[from] = needle.length
                    }
                }
            }
            if (found.isEmpty()) return@forEachIndexed
            val places = ExactPlaces(page)
            for ((from, length) in found) {
                val boxes = boxesFor(page, page.foldedMap, from, from + length)
                if (boxes.isEmpty()) continue
                val (before, match, after) = snippet(page, places, from, from + length, contextChars)
                hits += TextHit(pageIndex, boxes, before, match, after)
            }
        }
        return hits
    }

    /** Where each glyph's text is in [PageText.exact], worked out once per page rather than for every place found on it. */
    private class ExactPlaces(page: PageText) {
        /** For glyph g: the first character of g or a later glyph; Int.MAX_VALUE when there is none. */
        val start = IntArray(page.lines.size) { Int.MAX_VALUE }
        /** For glyph g: just after the last character of g or an earlier glyph; 0 when there is none. */
        val end = IntArray(page.lines.size)

        init {
            page.exactMap.forEachIndexed { at, glyph ->
                if (glyph >= 0) { start[glyph] = min(start[glyph], at); end[glyph] = at + 1 }
            }
            // A glyph without text of its own takes its neighbour's place.
            for (g in start.size - 2 downTo 0) start[g] = min(start[g], start[g + 1])
            for (g in 1 until end.size) end[g] = max(end[g], end[g - 1])
        }
    }

    /** The words around folded characters [from] until [to], taken from the page's own (unfolded) text. */
    private fun snippet(page: PageText, places: ExactPlaces, from: Int, to: Int, context: Int): Triple<String, String, String> {
        var first = Int.MAX_VALUE
        var last = -1
        for (k in from until min(to, page.foldedMap.size)) {
            val g = page.foldedMap[k]
            if (g >= 0) { first = min(first, g); last = max(last, g) }
        }
        val start = places.start.getOrNull(first)?.takeIf { it != Int.MAX_VALUE } ?: return Triple("", "", "")
        val end = places.end[last].coerceAtLeast(start)
        val text = page.exact
        var a = (start - context).coerceAtLeast(0)
        var b = (end + context).coerceAtMost(text.length)
        // Whole words at the edges: cut back to a space when there is one near.
        if (a > 0) text.indexOf(' ', a).takeIf { it in a until start }?.let { a = it + 1 }
        if (b < text.length) text.lastIndexOf(' ', b).takeIf { it >= end }?.let { b = it }
        val before = (if (a > 0) "…" else "") + text.substring(a, start)
        val after = text.substring(end, b) + (if (b < text.length) "…" else "")
        return Triple(before, text.substring(start, end), after)
    }

    private const val SNIPPET_CONTEXT = 32

    /** Every occurrence of every term, page by page. Terms are trimmed; empty ones are ignored. */
    internal fun findMatches(doc: PDDocument, terms: List<String>, matchCase: Boolean, wholeWords: Boolean = true): List<Match> =
        search(buildIndex(doc), terms, matchCase, wholeWords).matches

    /**
     * Where [needle] starts in [hay], left to right without overlaps. With [wholeWords] (B01) a match must not run on
     * into a letter, digit or vowel sign on a side where the needle itself starts or ends with one: "Ann" no longer
     * blacks out the "Ann" of "Annual" or the "ann" of "planning", while "#12" still matches in "#123"'s "#12" only
     * when a non-word character follows.
     */
    internal fun occurrences(hay: String, needle: String, wholeWords: Boolean): List<Int> {
        if (needle.isEmpty()) return emptyList()
        val out = ArrayList<Int>()
        var from = hay.indexOf(needle)
        while (from >= 0) {
            val end = from + needle.length
            val startOk = !wholeWords || from == 0 || !isWordChar(needle.first()) || !isWordChar(hay[from - 1])
            val endOk = !wholeWords || end == hay.length || !isWordChar(needle.last()) || !isWordChar(hay[end])
            if (startOk && endOk) {
                out += from
                from = hay.indexOf(needle, end)
            } else {
                from = hay.indexOf(needle, from + 1)
            }
        }
        return out
    }

    /** Part of a word: a letter or digit, or a combining mark (Hindi and Tamil vowel signs belong to their letter). */
    private fun isWordChar(ch: Char): Boolean = ch.isLetterOrDigit() || when (Character.getType(ch).toByte()) {
        Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
        else -> false
    }

    /** The boxes of the glyphs behind characters [from] until [to], one box per line they are on. */
    private fun boxesFor(page: PageText, map: IntArray, from: Int, to: Int): List<RectF> {
        var first = Int.MAX_VALUE
        var last = -1
        for (k in from until min(to, map.size)) {
            val glyph = map[k]
            if (glyph >= 0) {
                first = min(first, glyph)
                last = max(last, glyph)
            }
        }
        if (last < 0) return emptyList()
        val byLine = LinkedHashMap<Int, RectF>()
        for (g in first..last) {
            val o = g * 4
            val glyph = RectF(page.boxes[o], page.boxes[o + 1], page.boxes[o + 2], page.boxes[o + 3])
            val lineBox = byLine[page.lines[g]]
            if (lineBox == null) byLine[page.lines[g]] = glyph else lineBox.union(glyph)
        }
        return byLine.values.map { it.apply { inset(-BOX_PADDING_PT, -BOX_PADDING_PT) } }
    }

    // ---- Writing --------------------------------------------------------------------------------------------------

    /**
     * Writes [outputFile]: pages in [matches] are drawn by [draw] (as displayed, white background), the match boxes
     * painted black, and stored as pictures; every other page is copied from [source] with its text, cleaned of
     * anything that leads back to a redacted page (see the object's notes). A page whose drawing instructions cannot
     * be read for that check is made a picture too, rather than copied unchecked. Returns the pages with matches.
     */
    internal suspend fun writeRedacted(
        source: PDDocument,
        matches: List<Match>,
        pageSize: (Int) -> Pair<Float, Float>,
        draw: (index: Int, target: Bitmap) -> Unit,
        outputFile: File,
        onPage: (Int) -> Unit = {},
        /** The searched words, for the check of the written file; empty for drawn boxes. */
        terms: List<String> = emptyList(),
        /** Whether [terms] were searched as whole words, so the check of the written file looks for them the same way. */
        wholeWords: Boolean = true,
        /** Whether [terms] were searched with their exact capitals: the same word in other capitals may then stay (F787). */
        matchCase: Boolean = false,
        /**
         * E21: places (by [Match.occurrence]) the person chose to keep. Their page is still made a picture, so no
         * searched word stays in the file as text, but their boxes are not painted and the words stay readable.
         */
        kept: Set<Int> = emptySet(),
        /** Called with each page that is written as a picture, whatever the reason: its stamps and answers may be lost. */
        onPicture: (Int) -> Unit = {}
    ): Int {
        val byPage = matches.groupBy { it.page }
        var bitmap: Bitmap? = null
        val paint = Paint().apply { color = Color.BLACK; style = Paint.Style.FILL }
        try {
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { out ->
                val buffer = ByteArrayOutputStream()
                // The source's pages and the pages that replace them, so every link or parent that pointed at an old
                // page points at its new one; and the comments of redacted pages, which must not be reachable at all.
                val pageMap = IdentityHashMap<COSBase, COSDictionary>()
                val banned: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
                for (i in 0 until source.numberOfPages) {
                    if (!coroutineContext.isActive) throw InterruptedException("Redact cancelled")
                    onPage(i)
                    val sourcePage = source.getPage(i)
                    val boxes = byPage[i]
                    if (boxes == null) {
                        val copied = importClean(out, sourcePage)
                        if (copied != null) {
                            pageMap[sourcePage.cosObject] = copied.cosObject
                            continue
                        }
                    }
                    onPicture(i)
                    runCatching { sourcePage.annotations }.getOrNull()?.forEach { banned += it.cosObject }
                    val (widthPt, heightPt) = pageSize(i)
                    val scale = min(REDACT_DPI / 72f, REDACT_MAX_SIDE / max(widthPt, heightPt).coerceAtLeast(1f))
                    val w = (widthPt * scale).toInt().coerceAtLeast(1)
                    val h = (heightPt * scale).toInt().coerceAtLeast(1)
                    val canvas = bitmap?.takeIf { it.width == w && it.height == h }
                        ?: createBitmap(w, h).also { bitmap?.recycle(); bitmap = it }
                    canvas.eraseColor(Color.WHITE)
                    draw(i, canvas)
                    val painter = Canvas(canvas)
                    boxes?.forEach { m ->
                        if (m.occurrence >= 0 && m.occurrence in kept) return@forEach
                        painter.drawRect(m.rect.left * scale, m.rect.top * scale, m.rect.right * scale, m.rect.bottom * scale, paint)
                    }
                    buffer.reset()
                    canvas.compress(Bitmap.CompressFormat.JPEG, REDACT_JPEG_QUALITY, buffer)
                    val image = JPEGFactory.createFromByteArray(out, buffer.toByteArray())
                    val page = PDPage(PDRectangle(widthPt, heightPt))
                    out.addPage(page)
                    PDPageContentStream(out, page).use { it.drawImage(image, 0f, 0f, widthPt, heightPt) }
                    pageMap[sourcePage.cosObject] = page.cosObject
                }
                scrubReferences(out.documentCatalog.cosObject, pageMap, banned)
                // Stated, not left to chance: the copy has no document information, XMP, bookmarks, names, attached
                // files, form, JavaScript or open action; its catalogue holds the page tree and, when a copied page has
                // layers, which of those are off: without it a hidden layer was shown (pdfout-12).
                val catalog = out.documentCatalog.cosObject
                for (key in ArrayList(catalog.keySet())) if (key != COSName.TYPE && key != COSName.PAGES) catalog.removeItem(key)
                PdfStructureCarry.carryUsedLayers(out, source)
                out.document.trailer.removeItem(COSName.INFO)
                outputFile.parentFile?.mkdirs()
                out.save(outputFile)
            }
            // Fail closed: the written file is read back and refused if anything in it leads past its own pages or
            // still holds a searched word.
            verifyRedacted(outputFile, terms, wholeWords, matchCase)
            return byPage.size
        } catch (error: Throwable) {
            outputFile.delete()
            throw error
        } finally {
            bitmap?.recycle()
        }
    }

    /**
     * [page] copied into [out] with its text, or null when its drawing instructions cannot be read (the caller then
     * makes it a picture). Its resources are set on the page itself (inherited ones do not travel with an imported
     * page) and keep only the pictures and forms the page really draws; form fields lose their link to the form, whose
     * other widgets may sit on redacted pages; beads, private application data and page metadata are dropped.
     */
    private fun importClean(out: PDDocument, page: PDPage): PDPage? {
        val resources = try {
            cleanResources(page.resources, page, Collections.newSetFromMap(IdentityHashMap()))
        } catch (_: Exception) {
            return null
        }
        val copied = out.importPage(page)
        copied.resources = resources
        val dict = copied.cosObject
        dict.removeItem(COSName.getPDFName("B"))
        dict.removeItem(COSName.getPDFName("PieceInfo"))
        dict.removeItem(COSName.METADATA)
        dict.removeItem(COSName.getPDFName("Thumb"))
        val annotations = dict.getDictionaryObject(COSName.ANNOTS) as? COSArray
        if (annotations != null) {
            for (k in 0 until annotations.size()) {
                val annotation = annotations.getObject(k) as? COSDictionary ?: continue
                if (annotation.getCOSName(COSName.SUBTYPE) == WIDGET) annotation.removeItem(COSName.PARENT)
            }
        }
        return copied
    }

    private val WIDGET = COSName.getPDFName("Widget")

    /**
     * A copy of [resources] whose /XObject list holds only what [content] draws (the `Do` operator), applied to the
     * forms it draws in turn. A shared resource list can name a picture or form that only a redacted page shows;
     * copied as it is, that form's text would still be in the file. Throws when [content] cannot be parsed.
     */
    internal fun cleanResources(resources: PDResources?, content: PDContentStream, seen: MutableSet<COSBase>): PDResources? {
        if (resources == null) return null
        val dict = COSDictionary(resources.cosObject)
        val xobjects = resources.cosObject.getDictionaryObject(COSName.XOBJECT) as? COSDictionary
        val used = HashSet(usedXObjects(content))
        // F787: a form without resources of its own draws from this list, so what it draws stays in it too.
        val waiting = ArrayDeque(used)
        while (xobjects != null && waiting.isNotEmpty()) {
            val stream = xobjects.getDictionaryObject(COSName.getPDFName(waiting.removeLast())) as? COSStream ?: continue
            if (stream.getCOSName(COSName.SUBTYPE) != COSName.FORM || stream.containsKey(COSName.RESOURCES)) continue
            usedXObjects(PDFormXObject(PDStream(stream))).forEach { if (used.add(it)) waiting.addLast(it) }
        }
        if (xobjects != null) {
            val kept = COSDictionary()
            for (name in xobjects.keySet()) {
                if (name.name !in used) continue
                kept.setItem(name, xobjects.getItem(name))
                val stream = xobjects.getDictionaryObject(name) as? COSStream ?: continue
                if (stream.getCOSName(COSName.SUBTYPE) == COSName.FORM && seen.add(stream)) {
                    val form = PDFormXObject(PDStream(stream))
                    form.resources = cleanResources(form.resources, form, seen)
                }
            }
            dict.setItem(COSName.XOBJECT, kept)
        }
        return PDResources(dict)
    }

    /** The names [content] draws with `Do`. */
    internal fun usedXObjects(content: PDContentStream): Set<String> {
        val names = HashSet<String>()
        val parser = PDFStreamParser(content)
        var lastName: String? = null
        while (true) {
            val token = parser.parseNextToken() ?: break
            when (token) {
                is COSName -> lastName = token.name
                is Operator -> {
                    if (token.name == "Do") lastName?.let { names += it }
                    lastName = null
                }
                else -> lastName = null
            }
        }
        return names
    }

    /**
     * Walks everything reachable from [root]: a reference to an old page is pointed at the page that replaced it (a
     * link to a redacted page then opens its picture), and a reference to anything in [banned] (the comments of
     * redacted pages) is removed, so neither the old pages nor their words are written out.
     */
    internal fun scrubReferences(root: COSBase, pages: IdentityHashMap<COSBase, COSDictionary>, banned: Set<COSBase>) {
        val seen: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
        val stack = ArrayDeque<COSBase>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            if (!seen.add(node)) continue
            if (node is COSDictionary) {
                for (key in ArrayList(node.keySet())) {
                    val value = deref(node.getItem(key)) ?: continue
                    when {
                        value in banned -> node.removeItem(key)
                        pages.containsKey(value) -> node.setItem(key, pages.getValue(value))
                        value is COSDictionary || value is COSArray -> stack.addLast(value)
                    }
                }
            } else if (node is COSArray) {
                for (k in node.size() - 1 downTo 0) {
                    val value = deref(node.get(k)) ?: continue
                    when {
                        value in banned -> node.remove(k)
                        pages.containsKey(value) -> node.set(k, pages.getValue(value))
                        value is COSDictionary || value is COSArray -> stack.addLast(value)
                    }
                }
            }
        }
    }

    private fun deref(value: COSBase?): COSBase? = if (value is COSObject) value.getObject() else value

    /** Stream dictionaries of embedded font programs: their bytes are glyph outlines, not the document's words. */
    private val FONT_PROGRAM_KEYS = listOf("Length1", "Length2", "Length3").map { COSName.getPDFName(it) }
    private val FONT_PROGRAM_SUBTYPES = setOf("Type1C", "CIDFontType0C", "OpenType")

    /**
     * Reads [file] back and throws (the caller then deletes it) when an object reachable from it is a page that is not
     * one of its own pages, or when a string or a decoded content stream still holds one of [terms] (ignoring case unless [matchCase]: plain
     * ASCII words of three letters or more, and, in Unicode form, words with other letters of two or more; a word in a
     * font's own encoding is covered by extracting the text, the page-tree check and the rasterising).
     */
    internal fun verifyRedacted(file: File, terms: List<String>, wholeWords: Boolean = true, matchCase: Boolean = false) {
        fun plain(text: String) = if (matchCase) text else text.lowercase()
        fun fold(text: String) = foldForCheck(text, matchCase)
        val trimmed = terms.map { it.trim() }
        val needles = trimmed.map(::plain).filter { t -> t.length >= 3 && t.all { it.code in 32..126 } }
        // Terms with a letter outside ASCII (Hindi, Tamil, accents, Devanagari digits) are compared in Unicode form (NFKC,
        // lower case) so a decomposed spelling matches a composed one (#30). Two letters are enough: a term this short
        // that is still in a rebuilt, picture-only file is a leak, and refusing it is the safe side.
        val unicodeNeedles = trimmed.map(::fold).filter { t -> t.length >= 2 && t.any { it.code > 126 } }.distinct()
        PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            val seen: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
            val stack = ArrayDeque<COSBase>()
            stack.addLast(doc.document.trailer)
            var pageDictionaries = 0
            var leaked = false
            while (stack.isNotEmpty() && !leaked) {
                val node = deref(stack.removeLast()) ?: continue
                if (!seen.add(node)) continue
                when (node) {
                    is COSString -> {
                        leaked = needles.any { occurrences(plain(node.string), it, wholeWords).isNotEmpty() }
                        if (!leaked && unicodeNeedles.isNotEmpty()) {
                            val folded = fold(node.string)
                            leaked = unicodeNeedles.any { occurrences(folded, it, wholeWords).isNotEmpty() }
                        }
                    }
                    is COSDictionary -> {
                        if (node.getCOSName(COSName.TYPE) == COSName.PAGE) pageDictionaries++
                        if (node is COSStream && (needles.isNotEmpty() || unicodeNeedles.isNotEmpty())) {
                            val subtype = node.getCOSName(COSName.SUBTYPE)?.name
                            val fontProgram = FONT_PROGRAM_KEYS.any { node.containsKey(it) } || subtype in FONT_PROGRAM_SUBTYPES
                            if (subtype != "Image" && !fontProgram) {
                                val bytes = node.createInputStream().use { it.readBytes() }
                                val text = plain(String(bytes, Charsets.ISO_8859_1))
                                leaked = needles.any { occurrences(text, it, wholeWords).isNotEmpty() }
                                if (!leaked && unicodeNeedles.isNotEmpty()) leaked = streamHoldsUnicode(bytes, unicodeNeedles, wholeWords, matchCase)
                            }
                        }
                        for (key in node.keySet()) node.getItem(key)?.let { stack.addLast(it) }
                    }
                    is COSArray -> for (k in 0 until node.size()) node.get(k)?.let { stack.addLast(it) }
                    else -> Unit
                }
            }
            // A word in a font's own encoding cannot be found by looking at bytes; what a reader could extract can be
            // checked, so for Unicode terms the written file's text is extracted and searched as well. Fail closed: if
            // extraction itself fails, the file is refused.
            if (!leaked && unicodeNeedles.isNotEmpty()) {
                leaked = try {
                    val extracted = fold(PDFTextStripper().getText(doc))
                    unicodeNeedles.any { occurrences(extracted, it, wholeWords).isNotEmpty() }
                } catch (error: Exception) {
                    true
                }
            }
            if (leaked || pageDictionaries != doc.numberOfPages) userError(R.string.tools_redact_err_failed)
        }
    }

    /** Unicode compatibility form, lower case unless [matchCase]: the shape in which a searched word and the written file's text are compared. */
    private fun foldForCheck(text: String, matchCase: Boolean): String =
        Normalizer.normalize(text, Normalizer.Form.NFKC).let { if (matchCase) it else it.lowercase() }

    /** True when [bytes] hold one of [needles] as UTF-8 or UTF-16 (either byte order, either alignment) text. */
    private fun streamHoldsUnicode(bytes: ByteArray, needles: List<String>, wholeWords: Boolean, matchCase: Boolean): Boolean {
        val views = ArrayList<String>(5)
        views += String(bytes, Charsets.UTF_8)
        views += String(bytes, Charsets.UTF_16BE)
        views += String(bytes, Charsets.UTF_16LE)
        if (bytes.size > 1) {
            views += String(bytes, 1, bytes.size - 1, Charsets.UTF_16BE)
            views += String(bytes, 1, bytes.size - 1, Charsets.UTF_16LE)
        }
        return views.any { view ->
            val folded = foldForCheck(view, matchCase)
            needles.any { occurrences(folded, it, wholeWords).isNotEmpty() }
        }
    }

    /** A box drawn by hand on page [page] (0-based): edges as shares (0..1) of the page as displayed, top-left origin. */
    class DrawnBox(val page: Int, val left: Float, val top: Float, val right: Float, val bottom: Float)

    /** A drawn box narrower or shorter than this share of the page is a slip of the finger, not a redaction. */
    internal const val MIN_BOX_SHARE = 0.005f

    /**
     * The drawn boxes as page matches in display points. Boxes too small to mean anything (slips of the finger, which
     * the editor never keeps) are dropped; edges are clamped to the page and put in order, so an upward drag still
     * works. Fails closed (TOOLS-E2E-1): a real box on a page the PDF does not have stops the whole redaction with an
     * error naming those pages, rather than writing a copy with that area left uncovered.
     */
    internal fun boxesToMatches(boxes: List<DrawnBox>, pageCount: Int, pageSize: (Int) -> Pair<Float, Float>): List<Match> {
        val missing = sortedSetOf<Int>()
        val matches = boxes.mapNotNull { box ->
            val left = minOf(box.left, box.right).coerceIn(0f, 1f)
            val right = maxOf(box.left, box.right).coerceIn(0f, 1f)
            val top = minOf(box.top, box.bottom).coerceIn(0f, 1f)
            val bottom = maxOf(box.top, box.bottom).coerceIn(0f, 1f)
            if (right - left < MIN_BOX_SHARE || bottom - top < MIN_BOX_SHARE) return@mapNotNull null
            if (box.page !in 0 until pageCount) {
                missing += box.page + 1
                return@mapNotNull null
            }
            val (width, height) = pageSize(box.page)
            Match(box.page, RectF(left * width, top * height, right * width, bottom * height))
        }
        if (missing.isNotEmpty()) userError(R.string.tools_redact_box_err_missing_pages, missing.joinToString(", "), pageCount)
        return matches
    }

    /**
     * The sentence for the result when the pages turned into [pictures] had answers, stamps or comments and no copy with
     * them drawn in could be made ([flatCopy] null): the pictures are without them. Empty when nothing was lost.
     */
    internal fun lostMarksNote(doc: PDDocument, flatCopy: File?, pictures: Set<Int>): String {
        if (flatCopy != null) return ""
        val lost = pictures.any { it < doc.numberOfPages && PdfToolsEngine.shownAnnotations(doc.getPage(it)).isNotEmpty() }
        return if (lost) ". " + AppStrings.get(R.string.tools_redact_marks_lost) else ""
    }

    /** F924: the sentence naming the pages the words could not be looked for on; empty when every page was read. */
    internal fun unreadPagesNote(unread: List<Int>): String =
        if (unread.isEmpty()) "" else ". " + AppStrings.plural(R.plurals.tools_redact_unread_done, unread.size, PdfToTextEngine.pageList(unread))

    /** Redact by drawn boxes (F174): the same black-out-and-rasterise as [redact], with hand-drawn areas. */
    suspend fun redactBoxes(
        context: Context,
        inputUri: Uri,
        boxes: List<DrawnBox>,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, inputUri, "redactb_in_${UUID.randomUUID()}.pdf")
        var flatCopy: File? = null
        val pictures = HashSet<Int>()
        try {
            PdfToolsEngine.loadPdf(temp).use { doc ->
                val total = doc.numberOfPages
                userRequire(total > 0, R.string.tools_err_no_pages)
                // Android's renderer draws no form values or annotations, and a redacted page keeps none of them: its
                // picture is drawn from a copy with them flattened in.
                flatCopy = if (PdfToolsEngine.needsFlatten(doc)) PdfToolsEngine.renderableCopy(temp) else null
                val drawFrom = flatCopy ?: temp
                val (matches, pages) = ParcelFileDescriptor.open(drawFrom, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfToolsEngine.openRenderer(pfd, drawFrom).use { renderer ->
                        var open: PdfRenderer.Page? = null
                        fun page(i: Int): PdfRenderer.Page = open?.takeIf { it.index == i } ?: run { open?.close(); open = null; renderer.openPage(i).also { open = it } }
                        try {
                            // R230 (a): a page PDFBox counts but the renderer lacks is reported as missing, not left to throw in openPage.
                            val matches = boxesToMatches(boxes, min(total, renderer.pageCount)) { i ->
                                page(i).let { it.width.toFloat() to it.height.toFloat() }
                            }
                            userRequire(matches.isNotEmpty(), R.string.tools_redact_box_err_none)
                            matches to writeRedacted(
                                source = doc,
                                matches = matches,
                                onPicture = { pictures += it },
                                pageSize = { i -> page(i).let { it.width.toFloat() to it.height.toFloat() } },
                                draw = { i, target -> page(i).render(target, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT) },
                                outputFile = outputFile,
                                onPage = { onProgress(it + 1, total, AppStrings.get(R.string.tools_new_progress_page, it + 1, total)) }
                            )
                        } finally {
                            open?.close()
                        }
                    }
                }
                PdfToolResult(
                    outputFile = outputFile,
                    pageCount = total,
                    originalSizeBytes = temp.length(),
                    outputSizeBytes = outputFile.length(),
                    message = AppStrings.get(
                        R.string.tools_redact_box_done,
                        AppStrings.plural(R.plurals.tools_redact_areas, matches.size, matches.size),
                        AppStrings.plural(R.plurals.tools_redact_pages, pages, pages)
                    ) + lostMarksNote(doc, flatCopy, pictures)
                )
            }
        } finally {
            temp.delete()
            flatCopy?.delete()
        }
    }

    suspend fun redact(
        context: Context,
        inputUri: Uri,
        terms: List<String>,
        matchCase: Boolean,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        /** B01: match whole words only (the default), so a short name does not black out parts of longer words. */
        wholeWords: Boolean = true,
        /** E21: places found (numbered in search order) to leave readable; the rest are blacked out. */
        kept: Set<Int> = emptySet()
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, inputUri, "redact_in_${UUID.randomUUID()}.pdf")
        var flatCopy: File? = null
        val pictures = HashSet<Int>()
        try {
            PdfToolsEngine.loadPdf(temp).use { doc ->
                val total = doc.numberOfPages
                userRequire(total > 0, R.string.tools_err_no_pages)
                onProgress(0, total, AppStrings.get(R.string.tools_redact_progress_searching))
                val job = coroutineContext[Job]
                val index = buildIndex(doc) { job?.ensureActive() }
                val found = search(index, terms, matchCase, wholeWords)
                if (found.matches.isEmpty()) userError(R.string.tools_redact_err_no_matches)
                val keptHere = kept.filter { it in 0 until found.occurrences }.toSet()
                if (keptHere.size >= found.occurrences) userError(R.string.tools_redact_err_no_matches)
                // Android's renderer draws no form values or annotations, so a changed page would lose its stamps,
                // highlights and filled fields: its picture is drawn from a copy with them flattened in, as in
                // [redactBoxes]. The words are still searched, and the matched ones blacked out, on the original.
                flatCopy = if (PdfToolsEngine.needsFlatten(doc)) PdfToolsEngine.renderableCopy(temp) else null
                val drawFrom = flatCopy ?: temp
                val pages = ParcelFileDescriptor.open(drawFrom, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfToolsEngine.openRenderer(pfd, drawFrom).use { renderer ->
                        var open: PdfRenderer.Page? = null
                        fun page(i: Int): PdfRenderer.Page = open?.takeIf { it.index == i } ?: run { open?.close(); open = null; renderer.openPage(i).also { open = it } }
                        try {
                            writeRedacted(
                                source = doc,
                                matches = found.matches,
                                terms = terms,
                                wholeWords = wholeWords,
                                matchCase = matchCase,
                                kept = keptHere,
                                onPicture = { pictures += it },
                                pageSize = { i -> page(i).let { it.width.toFloat() to it.height.toFloat() } },
                                draw = { i, target -> page(i).render(target, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT) },
                                outputFile = outputFile,
                                onPage = { onProgress(it + 1, total, AppStrings.get(R.string.tools_new_progress_page, it + 1, total)) }
                            )
                        } finally {
                            open?.close()
                        }
                    }
                }
                PdfToolResult(
                    outputFile = outputFile,
                    pageCount = total,
                    originalSizeBytes = temp.length(),
                    outputSizeBytes = outputFile.length(),
                    message = AppStrings.get(
                        R.string.tools_redact_done,
                        AppStrings.plural(R.plurals.tools_redact_matches, found.occurrences - keptHere.size, found.occurrences - keptHere.size),
                        AppStrings.plural(R.plurals.tools_redact_pages, pages, pages)
                    ) + unreadPagesNote(index.unreadPages) + lostMarksNote(doc, flatCopy, pictures)
                )
            }
        } finally {
            temp.delete()
            flatCopy?.delete()
        }
    }
}
