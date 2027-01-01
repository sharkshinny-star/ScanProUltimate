package com.example.scanpro.imaging

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.userRequire
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The sizes of one photo, in millimetres as it is printed. */
enum class PassportPhotoSize(val widthMm: Float, val heightMm: Float) {
    MM_35_45(35f, 45f),
    INCH_2_2(50.8f, 50.8f),
    MM_25_35(25f, 35f);

    val ratio: Float get() = widthMm / heightMm
}

/** The paper, upright, in millimetres; [marginMm] is what a printer usually cannot reach. [photo]: a photo lab prints it to the edge. */
enum class PassportPaper(val widthMm: Float, val heightMm: Float, val marginMm: Float, val photo: Boolean) {
    A4(210f, 297f, 5f, false),
    INCH_4_6(101.6f, 152.4f, 3f, true),
    INCH_5_7(127f, 177.8f, 3f, true);
}

/** A frame printed round each photo, inside its size, so the photo stays the size asked for. */
enum class PassportBorder(val widthMm: Float) { NONE(0f), THIN(0.4f), MEDIUM(0.8f), THICK(1.6f) }

/** One photo for an online form (F1047): exactly [widthPx] x [heightPx], as a JPG of at most [maxKb] kilobytes of 1,000 bytes. */
data class PassportForm(val widthPx: Int, val heightPx: Int, val maxKb: Int) {
    val ratio: Float get() = widthPx.toFloat() / heightPx

    companion object {
        /** Kilobytes forms usually allow. */
        val SIZES_KB = listOf(20, 50, 100, 200)
        val SIDE_PX = 80..2000
        val MAX_KB = 5..5000

        /** The pixels [size] has at 300 dots per inch, as forms give them (35 x 45 mm is 413 x 531). */
        fun pixelsOf(size: PassportPhotoSize): Pair<Int, Int> =
            if (size == PassportPhotoSize.INCH_2_2) 600 to 600 else (size.widthMm / 25.4f * 300).roundToInt() to (size.heightMm / 25.4f * 300).roundToInt()

        /** A form's own size, when it is one a photo can have; null while it is half typed or out of range. */
        fun of(width: Int?, height: Int?, kb: Int?): PassportForm? =
            if (width != null && height != null && kb != null && width in SIDE_PX && height in SIDE_PX && kb in MAX_KB && width <= 3 * height && height <= 3 * width)
                PassportForm(width, height, kb) else null
    }
}

/** What the Passport photos tool makes: one photo, cut and coloured, [count] times on a sheet at its true size. */
data class PassportSheetConfig(
    val size: PassportPhotoSize = PassportPhotoSize.MM_35_45,
    val count: Int = PassportSheet.COUNTS.first(),
    val paper: PassportPaper = PassportPaper.A4,
    /** The look, turn, mirror, brightness and contrast, as in Enhance photo. */
    val look: ImageEnhanceConfig = ImageEnhanceConfig(look = ImageLook.ORIGINAL),
    /** The part kept, as fractions of the turned picture. */
    val crop: ImageCropSpec = ImageCropSpec(),
    val cutLines: Boolean = true,
    val border: PassportBorder = PassportBorder.NONE,
    val borderColour: Int = Color.BLACK,
    /** A PDF prints at the true size anywhere; a JPG is what a photo shop takes. */
    val asPdf: Boolean = true,
    /** Set: no sheet, but this one photo; [count], [paper], [cutLines] and [asPdf] are not used then. */
    val form: PassportForm? = null,
)

/** Where the photos stand on the sheet, in millimetres from its top left corner. */
class PassportLayout(val sheetWidthMm: Float, val sheetHeightMm: Float, val photos: List<RectF>)

object PassportSheet {
    /** How many photos one sheet can have (owner's request, 2027-01-01). */
    val COUNTS = listOf(6, 9, 12, 24)

    /** Below this a face is no longer fit for a form. */
    private const val FORM_MIN_QUALITY = 20
    private const val GAP_MM = 2f
    /** On a large sheet the photos start at the top, so what is left of the paper can be used again. */
    private const val TOP_MM = 10f
    private const val SHEET_DPI = 300
    /** A photo is kept no finer than this: more only makes the file bigger. */
    private const val PHOTO_DPI = 600
    /** Below this a printed photo looks soft. */
    private const val SOFT_DPI = 200

    private fun px(mm: Float, dpi: Int) = (mm / 25.4f * dpi).roundToInt()

    /** The places of [count] photos of [size] on [paper], turned whichever way holds them; null when they do not fit. */
    fun layout(size: PassportPhotoSize, count: Int, paper: PassportPaper): PassportLayout? =
        fit(size, count, paper, GAP_MM, paper.marginMm)
            // A photo lab prints to the edge: six 2 x 2 inch photos fill a 4 x 6 inch sheet exactly.
            ?: if (paper.photo) fit(size, count, paper, 0f, 0f) else null

    private fun fit(size: PassportPhotoSize, count: Int, paper: PassportPaper, gap: Float, margin: Float): PassportLayout? {
        val slack = 0.05f
        for ((w, h) in listOf(paper.widthMm to paper.heightMm, paper.heightMm to paper.widthMm)) {
            fun wide(n: Int) = n * size.widthMm + (n - 1) * gap
            fun high(n: Int) = n * size.heightMm + (n - 1) * gap
            fun rows(cols: Int) = (count + cols - 1) / cols
            val cols = (1..count).filter { wide(it) <= w - 2 * margin + slack && high(rows(it)) <= h - 2 * margin + slack }
                // Full rows first, then the widest: that leaves the most paper in one piece.
                .maxWithOrNull(compareBy({ count % it == 0 }, { it })) ?: continue
            val left = (w - wide(cols)) / 2f
            val top = min(max(TOP_MM, margin), (h - high(rows(cols))) / 2f).coerceAtLeast(0f)
            return PassportLayout(w, h, List(count) { i ->
                val x = left + (i % cols) * (size.widthMm + gap)
                val y = top + (i / cols) * (size.heightMm + gap)
                RectF(x, y, x + size.widthMm, y + size.heightMm)
            })
        }
        return null
    }

    /** [count] when that many fit, else the most that do. Six always fit. */
    fun fittingCount(size: PassportPhotoSize, count: Int, paper: PassportPaper): Int =
        if (layout(size, count, paper) != null) count else COUNTS.last { it <= count && layout(size, it, paper) != null }

    /**
     * The part of a picture [width] x [height] shown in a frame of [ratio] (width over height): as much as fits at [zoom] 1,
     * less when zoomed in, round the middle [centreX], [centreY] (fractions) as far as the picture's edges let it.
     */
    fun cropFor(width: Int, height: Int, ratio: Float, zoom: Float, centreX: Float, centreY: Float): ImageCropSpec {
        val picture = width.toFloat() / height
        val scale = zoom.coerceAtLeast(1f)
        val w = (if (picture > ratio) ratio / picture else 1f) / scale
        val h = (if (picture > ratio) 1f else picture / ratio) / scale
        val x = centreX.coerceIn(w / 2f, 1f - w / 2f)
        val y = centreY.coerceIn(h / 2f, 1f - h / 2f)
        return ImageCropSpec(left = x - w / 2f, top = y - h / 2f, right = x + w / 2f, bottom = y + h / 2f)
    }

    /** True when [crop] of a picture [width] x [height] has too few pixels to print [size] sharply. */
    fun looksSoft(width: Int, height: Int, crop: ImageCropSpec, size: PassportPhotoSize): Boolean =
        (crop.right - crop.left) * width < px(size.widthMm, SOFT_DPI) || (crop.bottom - crop.top) * height < px(size.heightMm, SOFT_DPI)

    /** [source] as it is printed: looked, turned and cut, on white, no finer than [PHOTO_DPI]. The caller recycles both. */
    internal fun photo(
        source: Bitmap,
        config: PassportSheetConfig,
        look: (Bitmap, com.example.scanpro.model.PageFilter, com.example.scanpro.model.PageAdjustments, Int) -> Bitmap = ImageProcessor::filterPhoto,
        lookMaxSide: Int? = null,
    ): Bitmap {
        val looked = ImageToolsEngine.applyEnhance(source, config.look, look, lookMaxSide)
        val c = config.crop
        val from = android.graphics.Rect(
            (c.left * looked.width).roundToInt().coerceIn(0, looked.width - 1), (c.top * looked.height).roundToInt().coerceIn(0, looked.height - 1),
            (c.right * looked.width).roundToInt(), (c.bottom * looked.height).roundToInt()
        )
        from.right = from.right.coerceIn(from.left + 1, looked.width)
        from.bottom = from.bottom.coerceIn(from.top + 1, looked.height)
        val limit = px(config.size.widthMm, PHOTO_DPI)
        // Its exact shape, whatever a rounded pixel made of the cut.
        val w = config.form?.widthPx ?: min(from.width(), limit).coerceAtLeast(1)
        val h = config.form?.heightPx ?: (w / config.size.ratio).roundToInt().coerceAtLeast(1)
        val cut = if (from.width() == looked.width && from.height() == looked.height) looked else Bitmap.createBitmap(looked, from.left, from.top, from.width(), from.height())
        if (cut !== looked && looked !== source) looked.recycle()
        val small = ImageToolsEngine.smoothScale(cut, w, h)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(Color.WHITE)
            drawBitmap(small, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
            if (config.border != PassportBorder.NONE) {
                val line = max(1f, config.border.widthMm / config.size.widthMm * w)
                drawRect(RectF(line / 2f, line / 2f, w - line / 2f, h - line / 2f), Paint().apply { style = Paint.Style.STROKE; strokeWidth = line; color = config.borderColour })
            }
        }
        if (small !== cut && small !== source) small.recycle()
        if (cut !== source) cut.recycle()
        return out
    }

    /** Passport photos: [inputUri] as [config] says, as a PDF page or a JPG of one sheet. The picked picture stays as it is. */
    suspend fun make(
        context: Context,
        inputUri: Uri,
        config: PassportSheetConfig,
        outputDir: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val form = config.form
        val layout = if (form != null) null else layout(config.size, config.count, config.paper) ?: userError(R.string.tools_passport_error)
        val label = AppStrings.get(if (form != null) R.string.photo_form_progress else R.string.tools_passport_progress)
        val tempFile = PdfToolsEngine.copyUriToTemp(context, inputUri, "passport_in_${UUID.randomUUID()}.tmp")
        try {
            userRequire(tempFile.length() > 0, R.string.tools_err_image_unreadable, 1)
            onProgress(0, 2, label)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempFile.absolutePath, bounds)
            val lookSide = if (!config.look.changesLook) null
            else ImageProcessor.renderLimit(max(bounds.outWidth, bounds.outHeight)).coerceAtMost(ImageToolsEngine.MAX_IMAGE_SIDE)
            val bitmap = ImageProcessor.decodeOrientedScaled(tempFile.absolutePath, lookSide ?: ImageToolsEngine.MAX_IMAGE_SIDE)
                ?: userError(R.string.tools_err_image_undecodable, 1)
            val photo = try { photo(bitmap, config, lookMaxSide = lookSide) } finally { bitmap.recycle() }
            val base = PdfToolsEngine.sourceBaseName(context, inputUri, "image")
            val output = PdfToolsEngine.uniqueFile(outputDir.also { it.mkdirs() },
                if (form != null) "${base}_${form.widthPx}x${form.heightPx}.jpg" else "${base}_${config.count}_photos.${if (config.asPdf) "pdf" else "jpg"}")
            try {
                ensureActive()
                onProgress(1, 2, label)
                // A failed or cut-short write leaves no half file behind.
                output.deleteIfFails { if (layout == null) writeForm(photo, form!!, output) else if (config.asPdf) writePdf(photo, layout, config.cutLines, output) else writeJpg(photo, layout, config.cutLines, output) }
            } finally {
                photo.recycle()
            }
            onProgress(2, 2, label)
            PdfToolResult(
                outputFile = output,
                pageCount = 1,
                // Zero: a sheet is not a smaller copy of the picture, so no size comparison.
                originalSizeBytes = 0,
                outputSizeBytes = output.length(),
                message = if (form != null) AppStrings.get(R.string.photo_form_done, form.widthPx, form.heightPx, ((output.length() + 999) / 1000).toInt())
                else AppStrings.get(R.string.tools_passport_done, config.count),
            )
        } finally {
            tempFile.delete()
        }
    }

    /** As good as the form's limit allows; a size too small for the pixels is said, never passed over. */
    private fun writeForm(photo: Bitmap, form: PassportForm, output: File) {
        val (_, bytes) = ImageToolsEngine.bestQualityWithin(photo, ImageExportFormat.JPEG, form.maxKb * 1000L, FORM_MIN_QUALITY)
            ?: userError(R.string.photo_form_too_small, form.maxKb)
        output.writeBytes(bytes)
    }

    private fun writePdf(photo: Bitmap, layout: PassportLayout, cutLines: Boolean, output: File) {
        fun pt(mm: Float) = mm / 25.4f * 72f
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle(pt(layout.sheetWidthMm), pt(layout.sheetHeightMm))).also(doc::addPage)
            val bytes = ByteArrayOutputStream().also { photo.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
            // In the file once, drawn as often as it is wanted.
            val image = JPEGFactory.createFromStream(doc, ByteArrayInputStream(bytes))
            PDPageContentStream(doc, page).use { cs ->
                layout.photos.forEach { p -> cs.drawImage(image, pt(p.left), pt(layout.sheetHeightMm - p.bottom), pt(p.width()), pt(p.height())) }
                if (cutLines) {
                    cs.setStrokingColor(0.6f, 0.6f, 0.6f)
                    cs.setLineWidth(0.4f)
                    layout.photos.forEach { p -> cs.addRect(pt(p.left), pt(layout.sheetHeightMm - p.bottom), pt(p.width()), pt(p.height())) }
                    cs.stroke()
                }
            }
            doc.save(output)
        }
    }

    private fun writeJpg(photo: Bitmap, layout: PassportLayout, cutLines: Boolean, output: File) {
        fun at(mm: Float) = mm / 25.4f * SHEET_DPI
        val sheet = Bitmap.createBitmap(px(layout.sheetWidthMm, SHEET_DPI), px(layout.sheetHeightMm, SHEET_DPI), Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(sheet).apply { drawColor(Color.WHITE) }
            val w = px(layout.photos[0].width(), SHEET_DPI)
            val h = px(layout.photos[0].height(), SHEET_DPI)
            val small = ImageToolsEngine.smoothScale(photo, w, h)
            val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
            val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; color = Color.rgb(153, 153, 153) }
            layout.photos.forEach { p ->
                val place = RectF(at(p.left), at(p.top), at(p.right), at(p.bottom))
                canvas.drawBitmap(small, null, place, smooth)
                if (cutLines) canvas.drawRect(place, line)
            }
            if (small !== photo) small.recycle()
            output.outputStream().buffered().use { sheet.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        } finally {
            sheet.recycle()
        }
        // Says how large it is meant to be printed; a printer that does not ask would fill the page with it.
        ExifInterface(output).apply {
            setAttribute(ExifInterface.TAG_X_RESOLUTION, "$SHEET_DPI/1")
            setAttribute(ExifInterface.TAG_Y_RESOLUTION, "$SHEET_DPI/1")
            setAttribute(ExifInterface.TAG_RESOLUTION_UNIT, "2")
            saveAttributes()
        }
    }
}
