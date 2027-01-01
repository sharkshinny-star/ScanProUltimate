package com.example.scanpro.imaging

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix as AndroidMatrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.userRequire
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.documentinterchange.markedcontent.PDPropertyList
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Add image or stamp (N4): a picture (a logo, a photo, a scanned signature) or a ready-made stamp ("PAID",
 * "APPROVED" and so on, with an optional date line, a colour, a rounded outline and a slight tilt), drawn on chosen pages
 * at the place and size the person set by dragging on a preview.
 *
 * The placement is in normalised display coordinates (0..1 across and down the page as it is shown: its crop box,
 * turned by /Rotate), the frame the preview uses, so it lands in the same place on turned pages and on pages whose crop
 * box does not start at 0,0. Its width is a share of each page's shown width; the height follows the mark's own shape.
 *
 * It is drawn as page content inside `/Artifact <</Type /Layout /Subtype /Stamp>>` marked content, so readers and
 * screen readers treat it as decoration, and the Watermark tool's remover (which looks for `/Subtype /Watermark`) does
 * not take a stamp or a logo away with a watermark.
 */
object PdfAddImageTools {

    /** Longest side a picture is kept at: sharp on a printed page, small in the file. */
    const val MAX_PICTURE_EDGE = 2400

    /** Where the mark goes: its centre and its width as shares of the shown page, and its turn in degrees clockwise (as seen). */
    data class Placement(val centreX: Float, val centreY: Float, val width: Float, val rotationDegrees: Float = 0f)

    sealed class Mark {
        /** A picture, read from [uri] when the tool runs (downscaled, turned upright by its EXIF tag). */
        data class Picture(val uri: Uri) : Mark()

        /** A stamp: [text] in capitals, an optional smaller [dateLine] under it, [colour] (ARGB), an outline, a tilt. */
        data class Stamp(
            val text: String,
            val dateLine: String? = null,
            val colour: Int = 0xFFC62828.toInt(),
            val outline: Boolean = true,
            val tiltDegrees: Float = 0f
        ) : Mark()

        /** A line, or two, round the whole page; its placement is not used. Thickness and distance from the edge are for A4. */
        data class Border(
            val colour: Int = 0xFF000000.toInt(),
            val thicknessPt: Float = 2.5f,
            val insetPt: Float = 10f / 25.4f * 72f,
            val double: Boolean = false
        ) : Mark()
    }

    /** One line of a border: the middle of the line is [inset] points inside the page's edge, all round. */
    internal class BorderLine(val inset: Float, val width: Float)

    /** The farthest a border stands from the page's edge, in points on an A4 page (20 mm). */
    const val MAX_BORDER_INSET = 20f / 25.4f * 72f

    /** The lines of [border] on a page shown [width] x [height] points; the page is drawn and previewed from these. */
    internal fun borderLines(border: Mark.Border, width: Float, height: Float): List<BorderLine> {
        // Chosen for A4; a smaller or larger page gets them in proportion, as headers and footers do.
        val k = minOf(width, height) / 595f
        val line = border.thicknessPt * k
        val first = border.insetPt * k + line / 2f
        return if (border.double) listOf(BorderLine(first, line), BorderLine(first + 3f * line, line)) else listOf(BorderLine(first, line))
    }

    data class Options(
        val mark: Mark,
        val placement: Placement,
        /** Zero-based pages; null for every page. */
        val pages: Set<Int>? = null,
        /** 0.1 to 1. */
        val opacity: Float = 1f,
        /** Draw the mark under the page's own content instead of over it. */
        val behind: Boolean = false,
        /** The Watermark tool's picture: labelled as a watermark, so it can be removed or replaced later as its words can (F899). */
        val watermark: Boolean = false,
        /** Takes the watermarks labelled as such off each page first. */
        val replaceExisting: Boolean = false
    )

    // ---- The stamp's shape ------------------------------------------------------------------------------------------

    private val STAMP_FONT get() = PDType1Font.HELVETICA_BOLD

    /** Main text size the layout is worked out at; the stamp is scaled to its placement from there. */
    private const val UNIT = 100f
    private const val DATE_SHARE = 0.38f
    private const val CAP_HEIGHT = 0.72f

    /**
     * A stamp laid out at a main text size of 100: its box ([width] x [height]), the baselines of its lines measured
     * from the top, and whether the built-in font can write it (otherwise each line is a picture of the text drawn with
     * the phone's fonts, as the Watermark tool does for Indian scripts).
     */
    class StampLayout(
        val width: Float,
        val height: Float,
        val textWidth: Float,
        val dateWidth: Float,
        val textBaseline: Float,
        val dateBaseline: Float,
        val vector: Boolean
    ) {
        val aspect: Float get() = height / width
        val textSize: Float get() = UNIT
        val dateSize: Float get() = UNIT * DATE_SHARE
        val padding: Float get() = UNIT * 0.32f
    }

    fun layoutStamp(text: String, dateLine: String?): StampLayout {
        val date = dateLine?.takeIf { it.isNotBlank() }
        val vector = PdfTextImage.canEncode(STAMP_FONT, text) && (date == null || PdfTextImage.canEncode(STAMP_FONT, date))
        fun width(line: String, size: Float) =
            if (vector) STAMP_FONT.getStringWidth(line) / 1000f * size else PdfTextImage.widthPt(line, size)
        val pad = UNIT * 0.32f
        val textWidth = width(text, UNIT)
        val dateWidth = date?.let { width(it, UNIT * DATE_SHARE) } ?: 0f
        val textBaseline = pad + UNIT * CAP_HEIGHT
        val dateBaseline = if (date == null) textBaseline else textBaseline + UNIT * 0.3f + UNIT * DATE_SHARE * CAP_HEIGHT
        return StampLayout(
            width = max(textWidth, dateWidth) + 2 * pad,
            height = dateBaseline + pad,
            textWidth = textWidth,
            dateWidth = dateWidth,
            textBaseline = textBaseline,
            dateBaseline = dateBaseline,
            vector = vector
        )
    }

    // ---- Pictures --------------------------------------------------------------------------------------------------

    /**
     * Reads the picture at [uri], no longer than [maxEdge] on its long side and turned upright by its EXIF tag.
     * Transparency is kept (a PNG logo stays see-through). Null when it cannot be read as a picture.
     */
    fun loadPicture(context: Context, uri: Uri, maxEdge: Int = MAX_PICTURE_EDGE): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // Decoding only the bounds returns null by design: the answer is in [bounds].
        (resolver.openInputStream(uri) ?: return null).use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val exif = runCatching { resolver.openInputStream(uri)?.use { ExifInterface(it) } }.getOrNull()
        val turn = exif?.rotationDegrees ?: 0
        // Mirrored orientations (2, 4, 5, 7, often front-camera photos) are flipped first, then turned, as the scanner
        // does (F275); only the turn was applied, so a selfie of a signature was stamped mirrored (review of F301).
        val flipped = exif?.isFlipped == true
        val scale = minOf(1f, maxEdge.toFloat() / max(decoded.width, decoded.height))
        if (turn == 0 && !flipped && scale >= 1f) return decoded
        val matrix = AndroidMatrix().apply {
            if (flipped) postScale(-1f, 1f)
            postScale(scale, scale)
            postRotate(turn.toFloat())
        }
        val upright = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (upright !== decoded) decoded.recycle()
        return upright
    }

    /** True when some pixel of [bitmap] is see-through (then it is stored losslessly with its mask, not as a JPEG). */
    internal fun hasSeeThroughPixels(bitmap: Bitmap): Boolean {
        if (!bitmap.hasAlpha()) return false
        val row = IntArray(bitmap.width)
        val step = maxOf(1, bitmap.height / 400)
        for (y in 0 until bitmap.height step step) {
            bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
            if (row.any { (it ushr 24) < 0xFF }) return true
        }
        return false
    }

    private fun pictureImage(doc: PDDocument, bitmap: Bitmap): PDImageXObject {
        if (hasSeeThroughPixels(bitmap)) return LosslessFactory.createFromImage(doc, bitmap)
        if (!bitmap.hasAlpha()) return JPEGFactory.createFromImage(doc, bitmap, 0.9f)
        // Every pixel is solid but the bitmap says it has alpha: without this the JPEG would carry a needless mask.
        val solid = bitmap.copy(Bitmap.Config.ARGB_8888, true) ?: return LosslessFactory.createFromImage(doc, bitmap)
        return try {
            solid.setHasAlpha(false)
            JPEGFactory.createFromImage(doc, solid, 0.9f)
        } finally {
            solid.recycle()
        }
    }

    // ---- Drawing ---------------------------------------------------------------------------------------------------

    /**
     * The matrix from the shown page, measured in points from its lower-left corner with y upwards, to the page's own
     * coordinates: text drawn through it reads upright however the page is turned or cropped.
     */
    internal fun displayToUser(page: PDPage): Matrix {
        val shape = PdfAnnotateTools.Shape.of(page)
        val (x0, y0) = shape.toUser(0f, 1f)
        val (xr, yr) = shape.toUser(1f, 1f)
        val (xt, yt) = shape.toUser(0f, 0f)
        val w = shape.displayWidth
        val h = shape.displayHeight
        return Matrix((xr - x0) / w, (yr - y0) / w, (xt - x0) / h, (yt - y0) / h, x0, y0)
    }

    private class Prepared(val width: Float, val height: Float, val draw: PDPageContentStream.() -> Unit)

    private fun prepare(doc: PDDocument, mark: Mark, picture: Bitmap?): Prepared = when (mark) {
        is Mark.Picture -> {
            val bitmap = picture ?: userError(R.string.add_image_err_picture)
            val image = pictureImage(doc, bitmap)
            val w = bitmap.width.toFloat()
            val h = bitmap.height.toFloat()
            // Drawn into a w x h box centred on the origin.
            Prepared(w, h) { drawImage(image, -w / 2f, -h / 2f, w, h) }
        }
        is Mark.Border -> error("drawn on its own")
        is Mark.Stamp -> {
            val layout = layoutStamp(mark.text, mark.dateLine)
            val date = mark.dateLine?.takeIf { it.isNotBlank() }
            val r = ((mark.colour shr 16) and 0xFF) / 255f
            val g = ((mark.colour shr 8) and 0xFF) / 255f
            val b = (mark.colour and 0xFF) / 255f
            val textPicture = if (layout.vector) null else PdfTextImage.create(doc, mark.text, layout.textSize, mark.colour)
            val datePicture = if (layout.vector || date == null) null else PdfTextImage.create(doc, date, layout.dateSize, mark.colour)
            val w = layout.width
            val h = layout.height
            Prepared(w, h) {
                val left = -w / 2f
                val top = h / 2f
                if (mark.outline) {
                    val inset = UNIT * 0.06f
                    setStrokingColor(r, g, b)
                    setLineWidth(UNIT * 0.08f)
                    roundedRect(left + inset, -top + inset, w - 2 * inset, h - 2 * inset, UNIT * 0.16f)
                    stroke()
                }
                fun line(text: String, size: Float, textWidth: Float, baseline: Float, picture: PdfTextImage.Stamp?) {
                    val x = -textWidth / 2f
                    val y = top - baseline
                    if (picture != null) {
                        // The picture's box holds the line from above its capitals to below its descenders.
                        val ph = picture.height
                        drawImage(picture.image, -picture.width / 2f, y - ph * 0.25f, picture.width, ph)
                    } else {
                        beginText()
                        setNonStrokingColor(r, g, b)
                        setFont(STAMP_FONT, size)
                        newLineAtOffset(x, y)
                        showText(text)
                        endText()
                    }
                }
                line(mark.text, layout.textSize, layout.textWidth, layout.textBaseline, textPicture)
                if (date != null) line(date, layout.dateSize, layout.dateWidth, layout.dateBaseline, datePicture)
            }
        }
    }

    private fun PDPageContentStream.roundedRect(x: Float, y: Float, w: Float, h: Float, radius: Float) {
        val k = 0.5523f * radius
        moveTo(x + radius, y)
        lineTo(x + w - radius, y)
        curveTo(x + w - radius + k, y, x + w, y + radius - k, x + w, y + radius)
        lineTo(x + w, y + h - radius)
        curveTo(x + w, y + h - radius + k, x + w - radius + k, y + h, x + w - radius, y + h)
        lineTo(x + radius, y + h)
        curveTo(x + radius - k, y + h, x, y + h - radius + k, x, y + h - radius)
        lineTo(x, y + radius)
        curveTo(x, y + radius - k, x + radius - k, y, x + radius, y)
        closePath()
    }

    /** Draws [options] on its pages of [doc]; [picture] is the already-read picture for a picture mark. Returns pages marked. */
    internal fun addToDocument(doc: PDDocument, options: Options, picture: Bitmap? = null): Int {
        val border = options.mark as? Mark.Border
        val prepared = if (border == null) prepare(doc, options.mark, picture) else Prepared(1f, 1f) {}
        val tilt = (options.mark as? Mark.Stamp)?.tiltDegrees ?: 0f
        // The stamp's own tilt is anticlockwise; the person's turn is clockwise as seen. PDF angles are anticlockwise.
        val turn = tilt - options.placement.rotationDegrees
        val opacity = options.opacity.coerceIn(0.05f, 1f)
        var marked = 0
        for (index in 0 until doc.numberOfPages) {
            if (options.pages != null && index !in options.pages) continue
            val page = doc.getPage(index)
            val shape = PdfAnnotateTools.Shape.of(page)
            // Fitted to this page (B02): the screen fits the mark to the first page only, and a page of another shape
            // (landscape after portrait) cut off a mark that was sized for the first.
            val placement = placementOn(options.placement, prepared.height / prepared.width, shape.displayWidth, shape.displayHeight)
            val targetWidth = placement.width * shape.displayWidth
            val scale = targetWidth / prepared.width
            val cx = placement.centreX * shape.displayWidth
            val cy = (1f - placement.centreY) * shape.displayHeight
            if (options.replaceExisting) PdfStampTools.removeLabelledWatermarks(doc, page)
            PdfStampTools.markStream(doc, page, options.behind).use { cs ->
                cs.saveGraphicsState()
                if (options.watermark) with(PdfStampTools) { cs.beginStamp(watermark = true) }
                else cs.beginMarkedContent(COSName.ARTIFACT, PDPropertyList.create(COSDictionary().apply {
                    setItem(COSName.TYPE, LAYOUT)
                    setItem(COSName.SUBTYPE, STAMP)
                }))
                if (opacity < 1f) {
                    cs.setGraphicsStateParameters(PDExtendedGraphicsState().apply {
                        nonStrokingAlphaConstant = opacity
                        strokingAlphaConstant = opacity
                    })
                }
                cs.transform(displayToUser(page))
                if (border != null) {
                    cs.setStrokingColor(((border.colour shr 16) and 0xFF) / 255f, ((border.colour shr 8) and 0xFF) / 255f, (border.colour and 0xFF) / 255f)
                    borderLines(border, shape.displayWidth, shape.displayHeight).forEach { l ->
                        cs.setLineWidth(l.width)
                        cs.addRect(l.inset, l.inset, shape.displayWidth - 2 * l.inset, shape.displayHeight - 2 * l.inset)
                        cs.stroke()
                    }
                } else {
                    cs.transform(Matrix.getTranslateInstance(cx, cy))
                    if (turn != 0f) cs.transform(Matrix.getRotateInstance(Math.toRadians(turn.toDouble()), 0f, 0f))
                    cs.transform(Matrix.getScaleInstance(scale, scale))
                    prepared.draw(cs)
                }
                cs.endMarkedContent()
                cs.restoreGraphicsState()
            }
            marked++
        }
        return marked
    }

    private val LAYOUT = COSName.getPDFName("Layout")
    private val STAMP = COSName.getPDFName("Stamp")

    suspend fun addImage(
        context: Context,
        uri: Uri,
        options: Options,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val label = AppStrings.get(R.string.add_image_progress)
        val stamp = options.mark as? Mark.Stamp
        if (stamp != null) userRequire(stamp.text.isNotBlank(), R.string.add_image_err_no_text)
        val picture = (options.mark as? Mark.Picture)?.let { mark ->
            runCatching { loadPicture(context, mark.uri) }.getOrNull() ?: userError(R.string.add_image_err_picture)
        }
        outputFile.parentFile?.mkdirs()
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "add_image_in_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = temp.length()
            val (pages, marked) = PdfToolsEngine.loadPdf(temp).use { doc ->
                userRequire(doc.numberOfPages > 0, R.string.tools_err_no_pages)
                onProgress(1, 3, label)
                val marked = addToDocument(doc, options, picture)
                userRequire(marked > 0, R.string.add_image_err_no_pages)
                currentCoroutineContext().ensureActive()
                onProgress(2, 3, label)
                outputFile.deleteIfFails { doc.save(outputFile) }
                onProgress(3, 3, label)
                doc.numberOfPages to marked
            }
            PdfToolResult(
                outputFile = outputFile,
                pageCount = pages,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = AppStrings.plural(R.plurals.add_image_done, marked, marked)
            )
        } finally {
            temp.delete()
            picture?.recycle()
        }
    }

    /** Share of the page width a new mark starts at, and the widest it may be. */
    const val DEFAULT_WIDTH = 0.36f
    const val MIN_WIDTH = 0.08f
    const val MAX_WIDTH = 0.95f

    /** [placement] kept whole on a page shown [pageWidth] x [pageHeight] points, for a mark shaped [markAspect] (h / w). */
    internal fun placementOn(placement: Placement, markAspect: Float, pageWidth: Float, pageHeight: Float): Placement =
        if (pageWidth <= 0f || pageHeight <= 0f || !markAspect.isFinite()) placement else clamp(placement, markAspect, pageHeight / pageWidth)

    /** Keeps a [placement] of a mark shaped [aspect] (height / width, in points) on a page of [pageAspect] (h / w). */
    fun clamp(placement: Placement, aspect: Float, pageAspect: Float): Placement {
        val maxByHeight = if (aspect > 0f) pageAspect / aspect else MAX_WIDTH
        val width = placement.width.coerceIn(MIN_WIDTH, minOf(MAX_WIDTH, maxByHeight).coerceAtLeast(MIN_WIDTH))
        val halfW = width / 2f
        val halfH = width * aspect / pageAspect / 2f
        return Placement(
            centreX = placement.centreX.coerceIn(halfW, (1f - halfW).coerceAtLeast(halfW)),
            centreY = placement.centreY.coerceIn(halfH.coerceAtMost(0.5f), (1f - halfH).coerceAtLeast(0.5f)),
            width = width,
            rotationDegrees = placement.rotationDegrees
        )
    }
}
