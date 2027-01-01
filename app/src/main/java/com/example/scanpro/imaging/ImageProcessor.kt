package com.example.scanpro.imaging

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.graphics.withRotation
import androidx.exifinterface.media.ExifInterface
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.PageFilter
import java.io.File
import java.io.FileOutputStream
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point as CvPoint
import org.opencv.core.Size as CvSize
import org.opencv.imgproc.Imgproc
import com.example.scanpro.R
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.util.COPY_BUFFER
import com.example.scanpro.core.text.userRequire
import android.graphics.BitmapRegionDecoder
import android.graphics.BitmapShader
import android.graphics.Shader
import android.os.Build
import com.example.scanpro.core.util.DeviceMemory
import java.util.UUID
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write
import kotlin.math.abs
import kotlin.math.sqrt
import org.opencv.core.CvException
import org.opencv.core.Scalar

object ImageProcessor {
    init { OpenCvRuntime.ensureLoaded() }

    internal const val MAX_DECODE_PIXELS = 24_000_000L
    private const val MAX_LONG_SIDE = 16_000

    /** A photo longer than this on its long side is an HD capture: a 12 MP page is about 4000 px, a 48 or 50 MP one about 8000. */
    private const val HD_SOURCE_LONG_SIDE = 4500

    /**
     * The longest side, in pixels, a rendered page keeps (of the page itself since 2026-11-18, see processPage; it
     * used to be of the whole photo the page was cut from). A standard photo keeps 3400; an HD photo keeps more, so the
     * extra detail the sensor captured is not thrown away on the way to the saved page. Black and white keeps the same
     * size since 2026-12-17: at 2200 (HD 3200) its pure black edges were visibly stepped at 100 % and in the PDF's 1-bit
     * picture (about 190 dpi on A4), and the page was shrunk before the cut-out, which costs sharpness. Its filter's
     * sizes follow the page, so the look is the same at either size. Taken from the photo itself, so HD photos imported from the gallery benefit too.
     * On a low-memory phone ([DeviceMemory.isLow], OEM row 8) an HD photo keeps the standard size: a 4600 px page is
     * about 16 MP, 64 MB for each working copy, enough to get the app killed on a 2 or 3 GB phone.
     */
    internal fun renderLimit(sourceLongSide: Int): Int {
        val hd = sourceLongSide > HD_SOURCE_LONG_SIDE && !DeviceMemory.isLow
        return if (hd) 4600 else 3400
    }

    /**
     * S4: the pixel budget that lets a long, narrow page (a receipt over 2:1) keep its short side under a long-side cap of
     * [maxDimension] ([longestSideAllowed]), instead of shrinking with its long side: a 4000 x 650 receipt read at 2400 on
     * its long side kept about 9 px per character, where ML Kit advises 16. The budget is the pixel count of a 4:3 page at
     * the same cap, so a strip never needs more memory than an ordinary photo page already does (and on a low-memory phone
     * [renderLimit] has already lowered the cap). Pages up to 2:1 are not affected: they keep [maxDimension] exactly.
     */
    internal fun stripPixelBudget(maxDimension: Int): Long = maxDimension.toLong() * maxDimension * 3 / 4

    /** [decodeScaled] for a stored page: at most [maxDimension] on its long side, but a strip keeps its short side (S4). */
    fun decodePageScaled(path: String, maxDimension: Int): Bitmap? = decodeScaled(path, maxDimension, stripPixelBudget(maxDimension))

    private fun longSide(path: String): Int {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        return max(bounds.outWidth, bounds.outHeight)
    }

    fun renderPage(
        source: File,
        destination: File,
        filter: PageFilter,
        manualRotationDegrees: Int,
        crop: CropQuad = CropQuad.DEFAULT,
        adjustments: PageAdjustments = PageAdjustments.DEFAULT,
        annotations: List<PageAnnotation> = emptyList()
    ) {
        val maxDimension = renderLimit(longSide(source.absolutePath))
        val draw = { limit: Int -> renderPageAt(source, destination, filter, manualRotationDegrees, crop, adjustments, annotations, limit) }
        withRoom({ draw(maxDimension) }, { draw(maxDimension / 2) })
    }

    /** True for a photo drawn at the larger HD size, which needs about twice the memory of an ordinary page. */
    fun isHdPhoto(photo: File): Boolean = longSide(photo.absolutePath) > HD_SOURCE_LONG_SIDE

    private val drawing = ReentrantReadWriteLock()

    /**
     * A page the device can't hold at full size is still saved, at half the resolution, rather than lost. Pages can be drawn two at
     * a time (F1040), so a page that ran out of memory beside another is first drawn again at [full] size with nothing else being
     * drawn: only a page too large on its own is halved. A native OpenCV allocation that fails throws CvException, not
     * OutOfMemoryError, and needs the same retry.
     */
    internal fun withRoom(full: () -> Unit, half: () -> Unit) {
        fun ranOut(error: Throwable) = error is OutOfMemoryError || error is CvException
        var beside = false
        try {
            return drawing.read { try { full() } finally { beside = drawing.readLockCount > 1 } }
        } catch (error: Throwable) {
            if (!ranOut(error)) throw error
        }
        if (beside) {
            try {
                return drawing.write { full() }
            } catch (error: Throwable) {
                if (!ranOut(error)) throw error
            }
        }
        half()
    }

    /**
     * Turns a finished page a quarter clockwise as it is (F1016): a turn needs no new cut, filter or clean-up, which took seconds.
     * False when the picture cannot be turned here (unreadable, or too large for the memory left); the page is then drawn afresh.
     */
    fun turnPage(page: File): Boolean {
        var whole: Bitmap? = null
        var turned: Bitmap? = null
        return try {
            whole = BitmapFactory.decodeFile(page.absolutePath) ?: return false
            turned = Bitmap.createBitmap(whole, 0, 0, whole.width, whole.height, Matrix().apply { postRotate(90f) }, false)
            saveJpeg(turned, page, 96)
            true
        } catch (_: OutOfMemoryError) {
            false
        } finally {
            if (turned !== whole) turned?.recycle()
            whole?.recycle()
        }
    }

    private fun renderPageAt(
        source: File,
        destination: File,
        filter: PageFilter,
        manualRotationDegrees: Int,
        crop: CropQuad,
        adjustments: PageAdjustments,
        annotations: List<PageAnnotation>,
        maxDimension: Int
    ) {
        val bitmap = processPage(source, filter, manualRotationDegrees, crop, adjustments, annotations, maxDimension, finest = true)
        try {
            saveJpeg(bitmap, destination, 96)
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Lower-resolution non-destructive preview used by adjustment/filter UIs. The same
     * perspective/filter/tonal pipeline is used as final rendering, but on a bounded bitmap.
     */
    fun renderPreview(
        source: File,
        filter: PageFilter,
        manualRotationDegrees: Int,
        crop: CropQuad = CropQuad.DEFAULT,
        adjustments: PageAdjustments = PageAdjustments.DEFAULT,
        annotations: List<PageAnnotation> = emptyList(),
        maxDimension: Int = 960
    ): Bitmap = processPage(source, filter, manualRotationDegrees, crop, adjustments, annotations, maxDimension, preview = true)

    /**
     * Decodes, turns upright, and cuts out the page once without applying filters or adjustments.
     * Callers keep the returned bitmap and feed copies of it to [renderLookPreview] when sliders or filters change.
     */
    fun preparePreviewBase(
        source: File,
        manualRotationDegrees: Int,
        crop: CropQuad = CropQuad.DEFAULT,
        maxDimension: Int = 960
    ): Bitmap = processPage(source, PageFilter.ORIGINAL, manualRotationDegrees, crop, PageAdjustments.DEFAULT, emptyList(), maxDimension)

    /**
     * Prepares an upright, perspective-cropped preview base from an already-decoded [source] bitmap.
     * Leaves [source] untouched and returns a fresh, opaque bitmap ready for [renderLookPreview].
     */
    fun prepareWarpedPreviewBase(
        source: Bitmap,
        crop: CropQuad = CropQuad.DEFAULT,
        rotationDegrees: Int = 0,
        maxDimension: Int = 1400
    ): Bitmap {
        var page = if (crop.isIdentity()) {
            val fit = min(1f, maxDimension.toFloat() / max(source.width, source.height))
            if (fit < 1f) {
                source.scale((source.width * fit).toInt().coerceAtLeast(1), (source.height * fit).toInt().coerceAtLeast(1))
            } else {
                source.copy(Bitmap.Config.ARGB_8888, false)
            }
        } else {
            val preScale = min(1f, maxDimension * 2f / max(source.width, source.height))
            val pre = if (preScale < 1f) {
                source.scale((source.width * preScale).toInt().coerceAtLeast(1), (source.height * preScale).toInt().coerceAtLeast(1))
            } else {
                source.copy(Bitmap.Config.ARGB_8888, false)
            }
            pre.then { cropPage(it, crop, PageFit(PageShape.stretch(crop, source.width, source.height))) }
        }
        val fit = min(1f, maxDimension.toFloat() / max(page.width, page.height))
        if (fit < 1f) page = page.then { it.scale((it.width * fit).toInt().coerceAtLeast(1), (it.height * fit).toInt().coerceAtLeast(1)) }
        val turn = ((rotationDegrees % 360) + 360) % 360
        if (turn != 0) page = page.then { rotate(it, turn) }
        page = PdfExporter.onWhite(page)
        // Ensure the cached base stays independent even if PdfExporter.onWhite returned an existing immutable copy.
        return if (page !== source) page else source.copy(Bitmap.Config.ARGB_8888, false)
    }

    /**
     * Applies [filter], [adjustments], and optional [annotations] in memory on top of an already cropped
     * [warpedBase] bitmap produced by [preparePreviewBase] or [prepareWarpedPreviewBase]. [warpedBase] is never recycled.
     */
    fun renderLookPreview(
        warpedBase: Bitmap,
        filter: PageFilter,
        adjustments: PageAdjustments = PageAdjustments.DEFAULT,
        annotations: List<PageAnnotation> = emptyList()
    ): Bitmap {
        var bitmap = warpedBase.copy(Bitmap.Config.ARGB_8888, true)
        bitmap = applyLook(bitmap, filter, adjustments, preview = true)
        if (annotations.isNotEmpty()) bitmap = bitmap.then { applyAnnotations(it, annotations) }
        return bitmap
    }

    /** Whether Remove fingers would change the cut-out page [warpedBase]: false also when it cannot be read. */
    fun hasFingers(warpedBase: Bitmap): Boolean = runCatching {
        val rgb = warpedBase.toRgb()
        try { PageCleanup.hasFingers(rgb) } finally { rgb.release() }
    }.getOrDefault(false)

    /** Applies [filter] and [adjustments] to [source] (honouring EXIF orientation) and saves a JPEG to [destination]. */
    fun applyFilterToFile(
        source: File,
        destination: File,
        filter: PageFilter,
        adjustments: PageAdjustments = PageAdjustments.DEFAULT,
        maxDimension: Int = 4200
    ) {
        // A tall or wide picture keeps its short side (C02), and a mirrored one is shown the right way round (F290).
        var bitmap = decodePageScaled(source.absolutePath, maxDimension)?.let(PdfExporter::onWhite) ?: noPicture(source)
        uprightMatrix(source.absolutePath)?.let { m -> bitmap = bitmap.then { transform(it, m) } }
        bitmap = applyLook(bitmap, filter, adjustments)
        try {
            saveJpeg(bitmap, destination, 96)
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * The whole page pipeline: decode, turn and cut out the page as a bitmap, then clean it up and apply the
     * look on one 3-channel OpenCV image (a third less memory than a bitmap, and no copy per step), and
     * finally convert back once for the annotations, which are drawn with the Android canvas.
     */
    private fun processPage(
        source: File,
        filter: PageFilter,
        manualRotationDegrees: Int,
        crop: CropQuad,
        adjustments: PageAdjustments,
        annotations: List<PageAnnotation>,
        maxDimension: Int,
        preview: Boolean = false,
        finest: Boolean = false,
    ): Bitmap {
        val exifRotation = runCatching { ExifInterface(source.absolutePath).rotationDegrees }.getOrDefault(0)
        // The page that is kept is cut straight out of the photo's own pixels: shrinking first and straightening after
        // resampled every letter twice. The saved page is still held to [maxDimension], by the cut itself.
        val readUpTo = if (finest && !crop.isIdentity() && !DeviceMemory.isLow) (maxDimension * ONE_CUT_REACH).toInt() else maxDimension
        val fit = PageFit(trueShape(source, crop), maxDimension, stripPixelBudget(maxDimension))
        // Only the page's own area is read from a photo larger than the limit (2026-11-18), so the limit is spent on
        // the page. The whole photo used to be shrunk to the limit first and the page cut out of that: a page filling
        // two thirds of a 12 MP photo was saved about 2200 px long (some 190 dpi for A4) however sharp the photo was.
        val area = if (crop.isIdentity()) null else {
            runCatching { decodePageArea(source.absolutePath, crop, exifRotation, readUpTo, maxDimension, stripPixelBudget(readUpTo)) }.getOrNull()
        }
        var pageCrop = crop
        // Laid on white: a transparent PNG would otherwise turn black in the JPEG and in the OpenCV filters.
        var bitmap = if (area != null) {
            pageCrop = area.second
            PdfExporter.onWhite(area.first)
        } else {
            // A long receipt photographed or imported on its own keeps its short side (S4); a photo up to 2:1 is unchanged.
            val whole = decodeScaled(source.absolutePath, readUpTo, stripPixelBudget(readUpTo))?.let(PdfExporter::onWhite) ?: noPicture(source)
            if (exifRotation != 0) whole.then { rotate(it, exifRotation) } else whole
        }
        try {
            if (!pageCrop.isIdentity()) bitmap = bitmap.then { cropPage(it, pageCrop, fit, free = true) }
            val totalRotation = ((manualRotationDegrees % 360) + 360) % 360
            if (totalRotation != 0) bitmap = bitmap.then { rotate(it, totalRotation) }
            bitmap = applyLook(bitmap, filter, adjustments, preview)
            if (annotations.isNotEmpty()) bitmap = bitmap.then { applyAnnotations(it, annotations) }
            return bitmap
        } catch (error: Throwable) {
            // Freed now, not by the garbage collector: renderPage may try again at half size straight away.
            if (!bitmap.isRecycled) bitmap.recycle()
            throw error
        }
    }

    /** Clean-up, filter and tonal adjustments on one OpenCV image; returns [page] itself when there is nothing to do. */
    private fun applyLook(page: Bitmap, filter: PageFilter, adjustments: PageAdjustments, preview: Boolean = false): Bitmap {
        if (!MatFilters.changesPixels(filter, adjustments)) return page
        val rgb = page.toRgb(recycle = true)
        val styled = rgb.freedOnFailure(Mat::release) { MatFilters.look(it, filter, adjustments, preview) }
        try {
            return styled.toBitmap()
        } finally {
            styled.release()
        }
    }

    /**
     * Small previews of the cropped page under every filter, for the filter strips. [source] (already upright
     * for its EXIF tag) is left as it is; the page is cut out, turned and cleaned up once at preview size, and
     * each filter runs on its own copy of that. [onEach] is told of each preview as it is made (on the calling thread), so a
     * strip can fill in tile by tile and need not wait for all six; throwing from it stops the rest.
     */
    fun filterPreviews(
        source: Bitmap,
        crop: CropQuad,
        rotationDegrees: Int = 0,
        adjustments: PageAdjustments = PageAdjustments.DEFAULT,
        maxDimension: Int = 360,
        onEach: (PageFilter, Bitmap) -> Unit = { _, _ -> }
    ): Map<PageFilter, Bitmap> {
        val scale = min(1f, maxDimension * 2f / max(source.width, source.height))
        var page = if (scale < 1f) {
            source.scale((source.width * scale).toInt().coerceAtLeast(1), (source.height * scale).toInt().coerceAtLeast(1))
        } else {
            source.copy(Bitmap.Config.ARGB_8888, false)
        }
        if (!crop.isIdentity()) page = page.then { cropPage(it, crop, PageFit(PageShape.stretch(crop, source.width, source.height))) }
        val fit = min(1f, maxDimension.toFloat() / max(page.width, page.height))
        if (fit < 1f) page = page.then { it.scale((it.width * fit).toInt().coerceAtLeast(1), (it.height * fit).toInt().coerceAtLeast(1)) }
        val turn = ((rotationDegrees % 360) + 360) % 360
        if (turn != 0) page = page.then { rotate(it, turn) }
        var base = page.toRgb()
        page.recycle()
        try {
            base = MatFilters.cleanUp(base, adjustments)
            return eachLook(base, adjustments, preview = true, onEach = onEach) { it.toBitmap() }
        } finally {
            base.release()
        }
    }

    /**
     * Every filter's look of [base] (already cleaned up), each passed to [convert]; [base] is left as it is. The
     * auto-enhanced base is made once and shared by the named filters (T50), Original uses the plain page: the same
     * pixels as [MatFilters.style] per filter, without running the step five times.
     */
    internal fun <T> eachLook(
        base: Mat, adjustments: PageAdjustments, preview: Boolean = false, onEach: (PageFilter, T) -> Unit = { _, _ -> }, convert: (Mat) -> T
    ): Map<PageFilter, T> {
        // F514: judged on the page before Enhance, so Auto Clean treats a photo as a photo after Enhance brightened it.
        val picture = adjustments.enhance && AutoEnhance.looksLikePicture(base)
        // F639: whether Enhance flattens this page cleanly, judged once on the page before Enhance (as [MatFilters.style] does).
        val flattens = adjustments.enhance && AutoEnhance.flattensCleanly(base)
        val enhanced = if (adjustments.enhance) AutoEnhance.apply(base.clone()) else null
        val plain = adjustments.copy(enhance = false)
        try {
            return PageFilter.entries.associateWith { filter ->
                val photoLook = picture && (filter == PageFilter.AUTO || filter == PageFilter.COLOR || filter == PageFilter.GRAY)
                val start = if (filter == PageFilter.ORIGINAL || enhanced == null || photoLook) base else enhanced
                val styled = MatFilters.style(start.clone(), filter, plain, picture = photoLook, prepared = if (start !== enhanced) MatFilters.Prep.PLAIN else if (flattens) MatFilters.Prep.FLATTENED else MatFilters.Prep.ENHANCED, preview = preview)
                try {
                    convert(styled).also { onEach(filter, it) }
                } finally {
                    styled.release()
                }
            }
        } finally {
            enhanced?.release()
        }
    }

    /**
     * [filter] applied to the whole, uncropped [source], at most [maxDimension] on its long side. For the review
     * screen's crop editor: the outline is drawn in the photo's own coordinates, so the image under it must not be
     * cropped, but it should still look like the page will. The outline is kept in 0..1 page coordinates and the editor
     * lays the picture out by the full photo's shape, so drawing a smaller copy changes no crop maths (T52b).
     */
    fun filterUncropped(
        source: Bitmap,
        filter: PageFilter,
        adjustments: PageAdjustments = PageAdjustments.DEFAULT,
        maxDimension: Int = CROP_VIEW_MAX_SIDE
    ): Bitmap = filterWhole(source, filter, adjustments, maxDimension) { null }

    /** Enhance photo's step: as [filterUncropped], but only a sheet that fills the picture is treated as paper. */
    fun filterPhoto(source: Bitmap, filter: PageFilter, adjustments: PageAdjustments, maxDimension: Int): Bitmap =
        filterWhole(source, filter, adjustments, maxDimension) { !AutoEnhance.sheetFillsFrame(it) }

    private fun filterWhole(source: Bitmap, filter: PageFilter, adjustments: PageAdjustments, maxDimension: Int, isPicture: (Mat) -> Boolean?): Bitmap {
        val (width, height) = fitWithin(source.width, source.height, maxDimension)
        val page = when {
            width != source.width || height != source.height -> source.scale(width, height)
            // Only read, so no copy is needed; it stays the caller's and is never recycled here.
            source.config == Bitmap.Config.ARGB_8888 -> source
            else -> source.copy(Bitmap.Config.ARGB_8888, false)
        }
        val whole = page.toRgb(recycle = page !== source)
        val picture = whole.freedOnFailure(Mat::release) { isPicture(it) }
        val base = whole.freedOnFailure(Mat::release) { MatFilters.cleanUp(it, adjustments, picture) }
        val styled = base.freedOnFailure(Mat::release) { MatFilters.style(it, filter, adjustments, picture) }
        try {
            return styled.toBitmap()
        } finally {
            styled.release()
        }
    }

    /**
     * The long side of the Crop view's filtered photo: the same 1,280 px as the review's other previews (T52b). It was
     * 1,400 px, so each filter or slider step in the Crop view styled about 20 % more pixels than it needed.
     */
    internal const val CROP_VIEW_MAX_SIDE = 1280

    /** [width] × [height] scaled down to at most [maxSide] on the long side, keeping the shape; never scaled up. */
    internal fun fitWithin(width: Int, height: Int, maxSide: Int): Pair<Int, Int> {
        val fit = min(1f, maxSide.toFloat() / max(width, height))
        if (fit >= 1f) return width to height
        return Math.round(width * fit).coerceIn(1, maxSide) to Math.round(height * fit).coerceIn(1, maxSide)
    }

    fun saveSignature(bitmap: Bitmap, destination: File) {
        val parent = destination.parentFile ?: destination.canonicalFile.parentFile
        parent?.mkdirs()
        val tmp = File(parent, "${destination.name}.tmp_${UUID.randomUUID()}")
        try {
            FileOutputStream(tmp).use { fos ->
                val output = fos.buffered(COPY_BUFFER)
                userRequire(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output), R.string.err_could_not_save_signature)
                output.flush()
                runCatching { fos.fd.sync() }
            }
            FileReplace.replace(tmp, destination)
            tmp.delete()
        } catch (error: Throwable) {
            tmp.delete()
            throw error
        }
    }

    fun cropSourceToNewFile(source: File, destination: File, quad: CropQuad) {
        val cropped = cropSourceToBitmap(source, quad, 4200, pixelBudget = stripPixelBudget(4200), trueShape = true)
        try {
            saveJpeg(cropped, destination, 98)
        } finally {
            cropped.recycle()
        }
    }

    /** Rotates an image file by [degrees] clockwise and writes an upright JPEG to [destination]. */
    fun rotateImageFile(source: File, destination: File, degrees: Int) {
        val totalRotation = ((degrees % 360) + 360) % 360
        if (totalRotation == 0 && source.absolutePath == destination.absolutePath) return
        var bitmap = decodePageScaled(source.absolutePath, 4200)?.let(PdfExporter::onWhite) ?: userError(R.string.err_could_not_decode_source)
        uprightMatrix(source.absolutePath, totalRotation)?.let { m -> bitmap = bitmap.then { transform(it, m) } }
        try {
            saveJpeg(bitmap, destination, 98)
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * [source] decoded to at most [maxDimension] px (a tall or wide one to more with a [pixelBudget], see
     * [longestSideAllowed]), turned upright and cut along [quad]; the caller recycles it. [trueShape] gives a page seen at an
     * angle its real proportions back ([PageShape]); off for ID cards, whose sides are laid out as they always were.
     */
    fun cropSourceToBitmap(
        source: File, quad: CropQuad, maxDimension: Int, flattenOnWhite: Boolean = true, pixelBudget: Long = 0L, trueShape: Boolean = false,
    ): Bitmap {
        val fit = if (trueShape) PageFit(trueShape(source, quad), maxDimension, pixelBudget) else PageFit.AS_SEEN
        var bitmap = decodeScaled(source.absolutePath, maxDimension, pixelBudget) ?: userError(R.string.err_could_not_decode_source)
        if (flattenOnWhite) bitmap = bitmap.then(PdfExporter::onWhite)
        uprightMatrix(source.absolutePath)?.let { m -> bitmap = bitmap.then { transform(it, m) } }
        return bitmap.then { cropPage(it, quad, fit) }
    }

    /**
     * F530: whether the page cut from [source] along [quad] looks like a whiteboard ([WhiteboardLook]). False when the
     * photo can't be read: a page left on its usual look is the safe answer.
     */
    fun looksLikeWhiteboard(source: File, quad: CropQuad): Boolean = runCatching {
        val page = cropSourceToBitmap(source, quad, WHITEBOARD_SAMPLE)
        try {
            val rgb = page.toRgb()
            try { WhiteboardLook.isWhiteboard(rgb) } finally { rgb.release() }
        } finally {
            if (!page.isRecycled) page.recycle()
        }
    }.getOrDefault(false)

    private const val WHITEBOARD_SAMPLE = 1600


    /** Width divided by height of the photo as shown (after its EXIF rotation), read without decoding pixels. */
    fun orientedAspect(path: String): Float? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val turned = runCatching { ExifInterface(path).rotationDegrees }.getOrDefault(0) % 180 != 0
        return if (turned) bounds.outHeight.toFloat() / bounds.outWidth else bounds.outWidth.toFloat() / bounds.outHeight
    }

    /** Width and height of the photo as shown (after its EXIF rotation), read without decoding pixels. */
    fun orientedSize(path: String): Pair<Int, Int>? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val turned = runCatching { ExifInterface(path).rotationDegrees }.getOrDefault(0) % 180 != 0
        return if (turned) bounds.outHeight to bounds.outWidth else bounds.outWidth to bounds.outHeight
    }

    /** Width divided by height of an image as stored (rendered pages are already upright), read without decoding pixels. */
    fun imageAspect(path: String): Float? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        return bounds.outWidth.toFloat() / bounds.outHeight
    }

    /**
     * Reads only the page's bounding area of a stored photo [path], mapped by [crop] and EXIF [rotation].
     * Returns the cropped page bitmap and its crop quad within that bitmap, or null if the page covers the whole photo.
     * With a [pixelBudget], an area over 2:1 (a receipt) may keep more than [maxDimension] on its long side
     * ([longestSideAllowed], S4); without one, or for an area up to 2:1, [maxDimension] is the limit as before.
     */
    fun decodePageArea(
        path: String,
        crop: CropQuad,
        rotation: Int,
        maxDimension: Int,
        wholePhotoLimit: Int = maxDimension,
        pixelBudget: Long = 0L
    ): Pair<Bitmap, CropQuad>? {
        if (crop == CropQuad.DEFAULT) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val storedW = bounds.outWidth
        val storedH = bounds.outHeight
        if (storedW <= 0 || storedH <= 0) return null
        if (maxOf(storedW, storedH) <= wholePhotoLimit) return null

        val box = PageArea.rawBox(crop, rotation, storedW, storedH)
        val fullCoverage = box.left <= 0 && box.top <= 0 && box.right >= storedW && box.bottom >= storedH
        if (fullCoverage) return null

        val regionDecoder = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // The decoder takes its own copy of the data, so the stream is closed straight away.
                File(path).inputStream().use { BitmapRegionDecoder.newInstance(it) }
            } else {
                @Suppress("DEPRECATION")
                BitmapRegionDecoder.newInstance(path, false)
            }
        }.getOrNull() ?: return null

        var sample = 1
        val boxWidth = box.width()
        val boxHeight = box.height()
        val limit = longestSideAllowed(boxWidth, boxHeight, maxDimension, pixelBudget)
        // As in decodeScaled: up to twice the target, but never more pixels than the device can be trusted to hold
        // (the page area of a 48 MP photo can itself be 30 MP).
        while (
            max(boxWidth, boxHeight) / sample > limit * 2 ||
            (boxWidth.toLong() / sample) * (boxHeight.toLong() / sample) > MAX_DECODE_PIXELS
        ) {
            sample *= 2
        }

        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val cropped = try {
            regionDecoder.decodeRegion(box, options)
        } finally {
            regionDecoder.recycle()
        } ?: return null

        val innerCrop = PageArea.cropWithin(crop, box, rotation, storedW, storedH)
        val rotated = if (rotation != 0) rotate(cropped, rotation) else cropped
        if (rotated !== cropped && !cropped.isRecycled) cropped.recycle()

        val longSide = maxOf(rotated.width, rotated.height)
        val finalBitmap = if (longSide > limit) {
            val scale = limit.toFloat() / longSide
            val w = (rotated.width * scale).toInt().coerceAtLeast(1)
            val h = (rotated.height * scale).toInt().coerceAtLeast(1)
            val scaled = rotated.scale(w, h)
            if (scaled !== rotated && !rotated.isRecycled) rotated.recycle()
            scaled
        } else rotated

        return finalBitmap to innerCrop
    }

    fun decodeOrientedScaled(path: String, maxDimension: Int, pixelBudget: Long = 0L): Bitmap? {
        return try {
            var bitmap = decodeScaled(path, maxDimension, pixelBudget) ?: return null
            uprightMatrix(path)?.let { m -> bitmap = bitmap.then { transform(it, m) } }
            bitmap
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * The longest side a picture of [width] x [height] may keep: [maxDimension], or more for a tall or wide picture when
     * [pixelBudget] is set, so that a 1080 x 8000 screenshot keeps its width instead of being squeezed to 378 px (C02).
     * The extra length only goes as far as keeping the short side at half of [maxDimension]: a picture up to 2:1 (a 4:3
     * or 16:9 photo) keeps [maxDimension] on its long side as before C02, which had given a 4:3 photo twice the pixels
     * (T55-06). Never above [MAX_LONG_SIDE] and never more pixels than the budget.
     */
    internal fun longestSideAllowed(width: Int, height: Int, maxDimension: Int, pixelBudget: Long): Int {
        if (pixelBudget <= 0L || width <= 0 || height <= 0) return maxDimension
        val long = max(width, height)
        val fit = sqrt(pixelBudget.toDouble() / (width.toDouble() * height)).coerceAtMost(1.0)
        val byArea = (long * fit).toInt()
        val halfShortSide = (long.toLong() * maxDimension / (2L * min(width, height))).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return max(maxDimension, minOf(byArea, halfShortSide, MAX_LONG_SIDE))
    }

    /**
     * Ends a page whose picture [source] gave nothing to work with. When a very small copy of it can be read, the picture is
     * sound and only the memory ran out: thrown as such, so the page is tried again smaller, and failing that the scan stays
     * under "Unsaved scans". It used to count as a photo nobody can read, which is left out of the document (F886).
     */
    private fun noPicture(source: File): Nothing {
        val small = decodeScaled(source.absolutePath, READABLE_CHECK_SIDE) ?: userError(R.string.err_could_not_decode_image, source.name)
        small.recycle()
        throw OutOfMemoryError("No room for the picture ${source.name}")
    }

    fun decodeScaled(path: String, maxDimension: Int, pixelBudget: Long = 0L): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val allowed = longestSideAllowed(bounds.outWidth, bounds.outHeight, maxDimension, pixelBudget)

        var sample = 1
        // Decode up to 2x the target and scale down for quality, but never more than MAX_DECODE_PIXELS:
        // a 48-50 MP capture would otherwise decode at full size (~200 MB) and run out of memory.
        while (
            max(bounds.outWidth, bounds.outHeight) / sample > allowed * 2 ||
            (bounds.outWidth.toLong() / sample) * (bounds.outHeight.toLong() / sample) > MAX_DECODE_PIXELS
        ) sample *= 2
        // Too little memory is an OutOfMemoryError up to Android 7 and a plain null from Android 8 on, where bitmaps live
        // outside the Java heap: both get the second try at half the size (F886).
        fun read(at: Int): Bitmap? = try {
            BitmapFactory.decodeFile(
                path,
                BitmapFactory.Options().apply {
                    inSampleSize = at
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            )
        } catch (_: OutOfMemoryError) {
            null
        }
        val decoded = read(sample) ?: read(sample * 2) ?: return null

        val largest = max(decoded.width, decoded.height)
        if (largest <= allowed) return decoded
        val scale = allowed.toFloat() / largest.toFloat()
        return try {
            val scaled = decoded.scale(
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true
            )
            if (scaled !== decoded && !decoded.isRecycled) decoded.recycle()
            scaled
        } catch (_: OutOfMemoryError) {
            decoded
        }
    }

    /**
     * The picture at [uri] upright, its EXIF turn and mirror applied as ML Kit's InputImage.fromFilePath applies them:
     * at full size, the same picture fromFilePath made, unless it has more than [maxPixels] pixels (24 MP by default);
     * a larger one (a 50-200 MP photo) is decoded at the smallest power-of-two subsample that fits, instead of at full
     * size plus a full-size upright copy. Null when it cannot be read or does not fit in memory.
     */
    fun decodeOrientedSampled(resolver: ContentResolver, uri: Uri, maxPixels: Long = MAX_DECODE_PIXELS): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            // Decoding only the bounds returns null by design: the answer is in [bounds].
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while ((bounds.outWidth.toLong() / sample) * (bounds.outHeight.toLong() / sample) > maxPixels) sample *= 2
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return null
            val exif = runCatching { resolver.openInputStream(uri)?.use { ExifInterface(it) } }.getOrNull()
            val flipped = exif?.isFlipped == true
            val degrees = exif?.rotationDegrees ?: 0
            if (!flipped && degrees == 0) return decoded
            // Mirror first, then turn (as uprightMatrix): the same matrix as ML Kit's table for all eight orientations.
            val matrix = Matrix().apply {
                if (flipped) setScale(-1f, 1f)
                postRotate(degrees.toFloat())
            }
            val upright = transform(decoded, matrix)
            if (upright !== decoded) decoded.recycle()
            upright
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * A photo whose EXIF orientation is mirrored (2, 4, 5 or 7: front-camera pictures and some gallery apps) is rewritten
     * upright, mirroring included. The rest of the pipeline reads only the turn of an orientation, so such a photo used
     * to come out mirrored, with its text backwards. Done once where a picture enters the app; the pixels are turned
     * as the orientation says: mirrored left to right first, then turned by [ExifInterface.getRotationDegrees].
     * The file is kept as it was when it cannot be read or does not fit in memory. Returns true when it was rewritten.
     */
    fun bakeMirroredOrientation(file: File): Boolean {
        val exif = runCatching { ExifInterface(file.absolutePath) }.getOrNull() ?: return false
        if (!exif.isFlipped) return false
        val degrees = exif.rotationDegrees
        return try {
            val decoded = decodeScaled(file.absolutePath, MIRRORED_FIX_MAX_SIDE) ?: return false
            val matrix = Matrix().apply { setScale(-1f, 1f); postRotate(degrees.toFloat()) }
            val upright = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (upright !== decoded) decoded.recycle()
            try {
                val flat = PdfExporter.onWhite(upright)
                try {
                    saveJpeg(flat, file, 97)
                } finally {
                    if (flat !== upright) flat.recycle()
                }
            } finally {
                upright.recycle()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * The EXIF orientation of [path] plus [extraDegrees] clockwise, as one matrix: the mirror of orientations 2, 4, 5
     * and 7 first, then the turn (as [bakeMirroredOrientation] does); null when the picture is already upright.
     * Pictures picked in the image tools are not baked like scans, so a mirrored front-camera photo came out reversed.
     */
    private fun uprightMatrix(path: String, extraDegrees: Int = 0): Matrix? {
        val exif = runCatching { ExifInterface(path) }.getOrNull()
        val flipped = exif?.isFlipped == true
        val degrees = (((exif?.rotationDegrees ?: 0) + extraDegrees) % 360 + 360) % 360
        if (!flipped && degrees == 0) return null
        return Matrix().apply {
            if (flipped) setScale(-1f, 1f)
            postRotate(degrees.toFloat())
        }
    }

    private fun transform(source: Bitmap, matrix: Matrix): Bitmap =
        Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)

    private fun rotate(source: Bitmap, degrees: Int): Bitmap {
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        // A quarter turn puts every pixel exactly on another's place: there is nothing to smooth.
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, degrees % 90 != 0)
    }

    /**
     * The size of a straightened page [width] x [height] pixels long along its edges: the same shape always, made smaller
     * as a whole when a side is over [MAX_LONG_SIDE] or the page would hold more than [sourcePixels], the pixels of the
     * picture it is cut from. The sides used to be capped one by one (5000 and 7000), which squashed a long receipt.
     */
    internal fun warpedSize(width: Float, height: Float, sourcePixels: Long): Pair<Int, Int> {
        val w = width.toDouble().coerceAtLeast(1.0)
        val h = height.toDouble().coerceAtLeast(1.0)
        val scale = minOf(1.0, MAX_LONG_SIDE / max(w, h), sqrt(sourcePixels / (w * h)))
        return (w * scale).toInt().coerceAtLeast(64) to (h * scale).toInt().coerceAtLeast(64)
    }

    /**
     * Straightens the outlined page: a curved outline is flattened, a straight one gets a perspective fix. With [free] the
     * [source] is recycled as soon as OpenCV has its own copy and before the page's own memory is taken. A photo read larger
     * ([ONE_CUT_REACH]) then needs about 3.4 page-sized copies at once, in place of 3; phones low on memory do not read it
     * larger. A cut that fails after the source is gone is thrown, and [renderPage] tries again at half the size.
     */
    private fun cropPage(source: Bitmap, crop: CropQuad, fit: PageFit, free: Boolean = false): Bitmap =
        withoutRim(if (crop.isCurved) curvedCrop(source, crop, fit, free) else perspectiveCrop(source, crop, fit, free))

    /** What the page lay on, where a little of it was cut out with the page (F1018). The page as it is when that cannot be looked for. */
    private fun withoutRim(page: Bitmap): Bitmap = try {
        PageRim.clean(page)
    } catch (_: OutOfMemoryError) {
        page
    }

    /** How far a photo is read beyond the size its page is kept at: up to here the cut's own bicubic reading loses nothing. */
    private const val ONE_CUT_REACH = 1.3f

    /** [PageShape.stretch] for [crop] on the photo [source] as shown; 1 (as seen) when it cannot be read or is not cut. */
    private fun trueShape(source: File, crop: CropQuad): Float {
        if (crop.isIdentity()) return 1f
        val (width, height) = orientedSize(source.absolutePath) ?: return 1f
        return PageShape.stretch(crop, width, height)
    }

    /** The size a cut-out page is given: its real proportions ([PageShape.stretch]) and the most it may measure. */
    internal class PageFit(private val stretch: Float, private val maxDimension: Int = 0, private val pixelBudget: Long = 0L) {
        /** The output size for a page whose sides measure [width] x [height] px in a picture of [sourcePixels]. */
        fun size(width: Float, height: Float, sourcePixels: Long): Pair<Int, Int> {
            val (seenWidth, seenHeight) = warpedSize(width, height, sourcePixels)
            val (w, h) = PageShape.stretched(seenWidth.toFloat(), seenHeight.toFloat(), stretch)
            val long = max(w, h)
            val allowed = if (maxDimension > 0) longestSideAllowed(w.toInt(), h.toInt(), maxDimension, pixelBudget) else MAX_LONG_SIDE
            val scale = min(1f, allowed / long)
            return (w * scale).roundToInt().coerceAtLeast(1) to (h * scale).roundToInt().coerceAtLeast(1)
        }

        companion object {
            /** The mean lengths of the outline's sides, whatever the angle. */
            val AS_SEEN = PageFit(1f)
        }
    }

    /** The corners and bent edges of [crop] on a picture [width] x [height] pixels large. */
    private class CurvedOutline(crop: CropQuad, val width: Int, val height: Int) {
        private fun pt(p: NormalizedPoint) = CurvedPage.Pt(p.x.coerceIn(0f, 1f) * width, p.y.coerceIn(0f, 1f) * height)
        private fun bowed(a: CurvedPage.Pt, b: CurvedPage.Pt, bow: NormalizedPoint?): CurvedPage.Pt {
            val mid = CurvedPage.Pt((a.x + b.x) / 2f + (bow?.x ?: 0f) * width, (a.y + b.y) / 2f + (bow?.y ?: 0f) * height)
            return CurvedPage.control(a, mid, b)
        }

        val tl = pt(crop.topLeft); val tr = pt(crop.topRight); val br = pt(crop.bottomRight); val bl = pt(crop.bottomLeft)
        val top = bowed(tl, tr, crop.topBow)
        val bottom = bowed(bl, br, crop.bottomBow)
        val left = bowed(tl, bl, crop.leftBow)
        val right = bowed(tr, br, crop.rightBow)

        /**
         * The page's own length first, then both sides made smaller together: capped one by one at the photo's sides, a long
         * receipt lying at an angle came out squashed. Never more pixels than the photo: they would hold no detail.
         */
        fun flatSize(fit: PageFit): Pair<Int, Int> {
            val columns = max(CurvedPage.length(tl, top, tr), CurvedPage.length(bl, bottom, br))
            val rows = CurvedPage.outputHeight(
                CurvedPage.evenlySpaced(tl, top, tr, EDGE_SAMPLES), CurvedPage.evenlySpaced(bl, bottom, br, EDGE_SAMPLES),
                CurvedPage.length(tl, left, bl), CurvedPage.length(tr, right, br)
            )
            return fit.size(columns, rows.toFloat(), width.toLong() * height)
        }
    }

    /** The size a page with the curved outline [crop] comes out at, cut from a picture [width] x [height] pixels large. */
    internal fun curvedSize(crop: CropQuad, width: Int, height: Int, fit: PageFit = PageFit.AS_SEEN): Pair<Int, Int> = CurvedOutline(crop, width, height).flatSize(fit)

    /**
     * Flattens a curved page: each row of the output follows a straight blend between the bent top and bottom
     * edges, sampled with OpenCV in strips so the remap tables stay small however large the page is.
     */
    private fun curvedCrop(source: Bitmap, crop: CropQuad, fit: PageFit, free: Boolean): Bitmap {
        val outline = CurvedOutline(crop, source.width, source.height)
        val corners = with(outline) { floatArrayOf(tl.x, tl.y, tr.x, tr.y, br.x, br.y, bl.x, bl.y) }
        if (!isUsableQuad(corners, source.width.toFloat() * source.height)) return source
        val (columns, rows) = outline.flatSize(fit)
        val top = CurvedPage.evenlySpaced(outline.tl, outline.top, outline.tr, columns)
        val bottom = CurvedPage.evenlySpaced(outline.bl, outline.bottom, outline.br, columns)
        val left = CurvedPage.evenlySpaced(outline.tl, outline.left, outline.bl, rows)
        val right = CurvedPage.evenlySpaced(outline.tr, outline.right, outline.br, rows)

        val sourceMat = Mat()
        var outputMat: Mat? = null
        try {
            Utils.bitmapToMat(source, sourceMat)
            if (free) source.recycle()
            val flattened = CurvedPage.remap(sourceMat, top, bottom, left, right)
            outputMat = flattened
            sourceMat.release() // Before the result is converted, so three full-size copies are held, not four.
            val output = createBitmap(columns, rows)
            Utils.matToBitmap(flattened, output)
            return output
        } finally {
            sourceMat.release(); outputMat?.release()
        }
    }

    /**
     * T78: the page outlined by [crop] in [image], with its top and bottom edges bent as its text lines show
     * ([CurveDetector]) when the page is clearly curved; otherwise [crop] exactly as it is (a flat page, or one whose
     * text cannot be read, is never bent). Used without asking, on every camera page; the user can still move the curve.
     */
    fun proposeCurve(image: Bitmap, crop: CropQuad): CropQuad {
        if (crop.isCurved) return crop
        return withGray(image) { gray -> withTextCurve(gray, crop) ?: crop }
    }

    /** [crop] bent as the text lines of the 8-bit [gray] show, or null when they do not show a curved page. */
    internal fun withTextCurve(gray: Mat, crop: CropQuad): CropQuad? {
        val w = gray.cols().toFloat(); val h = gray.rows().toFloat()
        fun pt(p: NormalizedPoint) = CurvedPage.Pt(p.x.coerceIn(0f, 1f) * w, p.y.coerceIn(0f, 1f) * h)
        val corners = arrayOf(pt(crop.topLeft), pt(crop.topRight), pt(crop.bottomRight), pt(crop.bottomLeft))
        val found = runCatching { CurveDetector.detect(gray, corners) }.getOrNull() ?: return null
        if (found.verdict != CurveDetector.Verdict.CURVED) return null
        return crop.copy(
            topBow = NormalizedPoint(found.topBow.x / w, found.topBow.y / h),
            bottomBow = NormalizedPoint(found.bottomBow.x / w, found.bottomBow.y / h)
        )
    }

    /** [block] on an 8-bit grey copy of [image], at most [CURVE_SIDE] px on the long side (enough to read text lines). */
    private fun <T> withGray(image: Bitmap, block: (Mat) -> T): T {
        val scale = min(1f, CURVE_SIDE / max(image.width, image.height))
        val small = if (scale < 1f) image.scale((image.width * scale).toInt().coerceAtLeast(1), (image.height * scale).toInt().coerceAtLeast(1)) else image
        val rgba = Mat()
        val gray = Mat()
        try {
            Utils.bitmapToMat(small, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            return block(gray)
        } finally {
            rgba.release(); gray.release()
            if (small !== image) small.recycle()
        }
    }

    /** Points along the top and bottom edges at which the height of a curved page is measured. */
    private const val EDGE_SAMPLES = 64

    /** Long side of the copy whose text lines show a page's bend (T78): small print still forms separate lines. */
    private const val CURVE_SIDE = 1600f

    /**
     * Estimates how the edges of the page outlined by [crop] bend, for the Curve button. The top and bottom edges
     * follow the page's text lines when they show a curved page (T78), else the page's own edges in [image]; edges that
     * can't be found reliably stay straight.
     */
    fun estimateCurves(image: Bitmap, crop: CropQuad): CropQuad {
        val fromText = runCatching { withGray(image) { gray -> withTextCurve(gray, crop.straightened()) } }.getOrNull()
        val fromEdges = estimateEdgeCurves(image, crop)
        return if (fromText == null) fromEdges else fromEdges.copy(topBow = fromText.topBow, bottomBow = fromText.bottomBow)
    }

    /** The bends of the page's own edges in [image] (dark outside, bright inside); edges not found stay as they were. */
    private fun estimateEdgeCurves(image: Bitmap, crop: CropQuad): CropQuad {
        val scale = min(1f, 900f / max(image.width, image.height))
        val small = if (scale < 1f) image.scale((image.width * scale).toInt().coerceAtLeast(1), (image.height * scale).toInt().coerceAtLeast(1)) else image
        try {
            val sw = small.width; val sh = small.height
            val pixels = IntArray(sw * sh)
            small.getPixels(pixels, 0, sw, 0, 0, sw, sh)
            val gray = FloatArray(pixels.size) { i ->
                val c = pixels[i]
                0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
            }
            // Light 3x3 box blur so paper texture and text near the edge don't look like the edge itself.
            val smooth = FloatArray(gray.size)
            for (y in 0 until sh) for (x in 0 until sw) {
                var sum = 0f; var n = 0
                for (dy in -1..1) for (dx in -1..1) {
                    val yy = y + dy; val xx = x + dx
                    if (yy in 0 until sh && xx in 0 until sw) { sum += gray[yy * sw + xx]; n++ }
                }
                smooth[y * sw + x] = sum / n
            }
            val intensity: (Float, Float) -> Float = { fx, fy ->
                val x = fx.coerceIn(0f, sw - 1f); val y = fy.coerceIn(0f, sh - 1f)
                val x0 = x.toInt(); val y0 = y.toInt()
                val x1 = min(x0 + 1, sw - 1); val y1 = min(y0 + 1, sh - 1)
                val ax = x - x0; val ay = y - y0
                val top = smooth[y0 * sw + x0] * (1 - ax) + smooth[y0 * sw + x1] * ax
                val bottom = smooth[y1 * sw + x0] * (1 - ax) + smooth[y1 * sw + x1] * ax
                top * (1 - ay) + bottom * ay
            }
            fun pt(p: NormalizedPoint) = CurvedPage.Pt(p.x * sw, p.y * sh)
            val tl = pt(crop.topLeft); val tr = pt(crop.topRight); val br = pt(crop.bottomRight); val bl = pt(crop.bottomLeft)
            val topMid = (tl + tr) * 0.5f
            val bottomMid = (bl + br) * 0.5f
            val pageHeight = (bottomMid - topMid).length()
            val search = pageHeight * 0.12f
            fun toBow(p: CurvedPage.Pt?) = p?.let { NormalizedPoint(it.x / sw, it.y / sh) }
            val leftMid = (tl + bl) * 0.5f
            val rightMid = (tr + br) * 0.5f
            val sideSearch = (rightMid - leftMid).length() * 0.12f
            val topBow = CurvedPage.estimateBow(tl, tr, bottomMid - topMid, search, intensity)
            val bottomBow = CurvedPage.estimateBow(bl, br, topMid - bottomMid, search, intensity)
            val leftBow = CurvedPage.estimateBow(tl, bl, rightMid - leftMid, sideSearch, intensity)
            val rightBow = CurvedPage.estimateBow(tr, br, leftMid - rightMid, sideSearch, intensity)
            return crop.copy(
                topBow = toBow(topBow) ?: crop.topBow,
                bottomBow = toBow(bottomBow) ?: crop.bottomBow,
                leftBow = toBow(leftBow) ?: crop.leftBow,
                rightBow = toBow(rightBow) ?: crop.rightBow
            )
        } finally {
            if (small !== image) small.recycle()
        }
    }

    private fun perspectiveCrop(source: Bitmap, crop: CropQuad, fit: PageFit, free: Boolean): Bitmap {
        val tl = crop.topLeft.clamped()
        val tr = crop.topRight.clamped()
        val br = crop.bottomRight.clamped()
        val bl = crop.bottomLeft.clamped()

        fun px(pointX: Float) = pointX * source.width
        fun py(pointY: Float) = pointY * source.height
        fun distance(ax: Float, ay: Float, bx: Float, by: Float) = hypot(bx - ax, by - ay)

        val tlx = px(tl.x); val tly = py(tl.y)
        val trx = px(tr.x); val tryy = py(tr.y)
        val brx = px(br.x); val bry = py(br.y)
        val blx = px(bl.x); val bly = py(bl.y)

        val widthTop = distance(tlx, tly, trx, tryy)
        val widthBottom = distance(blx, bly, brx, bry)
        val heightLeft = distance(tlx, tly, blx, bly)
        val heightRight = distance(trx, tryy, brx, bry)

        // The mean of opposite sides, then the page's real proportions: the mean alone keeps the squash of a tilted camera.
        val (outputWidth, outputHeight) = fit.size(
            (widthTop + widthBottom) / 2f, (heightLeft + heightRight) / 2f, source.width.toLong() * source.height
        )

        val src = floatArrayOf(tlx, tly, trx, tryy, brx, bry, blx, bly)
        val dst = floatArrayOf(
            0f, 0f,
            outputWidth.toFloat(), 0f,
            outputWidth.toFloat(), outputHeight.toFloat(),
            0f, outputHeight.toFloat()
        )
        // A crop with (near) zero area or crossed edges can't be mapped to a rectangle; keep the page
        // uncropped rather than failing the whole edit or producing a mirrored page.
        if (!isUsableQuad(src, source.width.toFloat() * source.height)) return source

        var rescued: Bitmap? = null
        if (OpenCvRuntime.ensureLoaded()) {
            val opencvResult = runCatching {
                val srcMat = MatOfPoint2f(
                    CvPoint(tlx.toDouble(), tly.toDouble()),
                    CvPoint(trx.toDouble(), tryy.toDouble()),
                    CvPoint(brx.toDouble(), bry.toDouble()),
                    CvPoint(blx.toDouble(), bly.toDouble())
                )
                val dstMat = MatOfPoint2f(
                    CvPoint(0.0, 0.0),
                    CvPoint(outputWidth.toDouble(), 0.0),
                    CvPoint(outputWidth.toDouble(), outputHeight.toDouble()),
                    CvPoint(0.0, outputHeight.toDouble())
                )
                val transform = Imgproc.getPerspectiveTransform(srcMat, dstMat)
                val sourceMat = Mat()
                val outputMat = Mat() // Its memory is taken by the cut, after the source is given back.
                try {
                    Utils.bitmapToMat(source, sourceMat)
                    if (free) source.recycle()
                    Imgproc.warpPerspective(
                        sourceMat,
                        outputMat,
                        transform,
                        CvSize(outputWidth.toDouble(), outputHeight.toDouble()),
                        Imgproc.INTER_CUBIC,
                        Core.BORDER_REPLICATE
                    )
                    sourceMat.release() // Before the result is converted, so three full-size copies are held, not four.
                    val output = createBitmap(outputWidth, outputHeight)
                    Utils.matToBitmap(outputMat, output)
                    output
                } catch (error: org.opencv.core.CvException) {
                    // The canvas can still draw it: its pixels come back from OpenCV's copy when that is there.
                    if (source.isRecycled && !sourceMat.empty()) {
                        rescued = createBitmap(sourceMat.cols(), sourceMat.rows()).also { Utils.matToBitmap(sourceMat, it) }
                    }
                    throw error
                } finally {
                    srcMat.release()
                    dstMat.release()
                    transform.release()
                    sourceMat.release()
                    outputMat.release()
                }
            }
            opencvResult.getOrNull()?.let { return it }
            // Its pixels are given back and were not to be had again: nothing left to draw with the canvas instead.
            if (source.isRecycled && rescued == null) throw opencvResult.exceptionOrNull()!!
        }

        val matrix = Matrix()
        val drawn = rescued ?: source
        if (!matrix.setPolyToPoly(src, 0, dst, 0, 4)) return drawn
        try {
            val output = createBitmap(outputWidth, outputHeight)
            Canvas(output).drawBitmap(
                drawn,
                matrix,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
            return output
        } finally {
            rescued?.recycle()
        }
    }

    /** True for a convex, consistently wound quad covering at least 1% of the image. */
    private fun isUsableQuad(points: FloatArray, imageArea: Float): Boolean {
        var area = 0f
        var sign = 0
        for (i in 0 until 4) {
            val ax = points[i * 2]; val ay = points[i * 2 + 1]
            val bx = points[(i + 1) % 4 * 2]; val by = points[(i + 1) % 4 * 2 + 1]
            val cx = points[(i + 2) % 4 * 2]; val cy = points[(i + 2) % 4 * 2 + 1]
            area += ax * by - bx * ay
            val cross = (bx - ax) * (cy - by) - (by - ay) * (cx - bx)
            val turn = if (cross > 0f) 1 else if (cross < 0f) -1 else 0
            if (turn == 0) return false
            if (sign == 0) sign = turn else if (turn != sign) return false
        }
        return abs(area) / 2f >= imageArea * 0.01f
    }

    /** Pen strokes inside [rect] (the mark-up's box, laid out unturned), [pageWidth] px wide page for the pen width. */
    private fun drawInk(canvas: Canvas, item: PageAnnotation, rect: RectF, pageWidth: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(
                (255 * item.opacity.coerceIn(0.05f, 1f)).toInt(),
                Color.red(item.color), Color.green(item.color), Color.blue(item.color)
            )
            style = Paint.Style.STROKE
            strokeWidth = (item.brushSize * pageWidth).coerceAtLeast(1f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        item.strokes.forEach { stroke ->
            if (stroke.isEmpty()) return@forEach
            fun px(p: NormalizedPoint) = rect.left + p.x * rect.width() to rect.top + p.y * rect.height()
            if (stroke.size == 1) {
                val (x, y) = px(stroke[0])
                canvas.drawPoint(x, y, paint)
            } else {
                val path = android.graphics.Path()
                stroke.forEachIndexed { i, p -> val (x, y) = px(p); if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
                canvas.drawPath(path, paint)
            }
        }
    }

    internal fun applyAnnotations(source: Bitmap, annotations: List<PageAnnotation>): Bitmap {
        val output = source.copy(Bitmap.Config.ARGB_8888, true)
        // Erasing comes first: it removes what was printed, never text or signatures added on top.
        annotations.filter { it.type == AnnotationType.ERASE }.forEach { eraseStrokes(output, it) }
        val canvas = Canvas(output)
        annotations.filter { it.type != AnnotationType.ERASE }.forEach { item ->
            // The box is the mark-up's footprint on the page. Content that was turned a quarter (the page was
            // rotated after it was added) is laid out in the box turned back, then rotated into place.
            val box = if (item.hidesContent) {
                // Its box can reach past the page (a crop cut through it): only the part on the page is seen.
                RectF(item.x, item.y, item.x + max(item.width, 0.01f), item.y + max(item.height, 0.01f)).also {
                    if (it.right <= 0f || it.bottom <= 0f || it.left >= 1f || it.top >= 1f) return@forEach
                    it.set(it.left * output.width, it.top * output.height, it.right * output.width, it.bottom * output.height)
                }
            } else {
                val left = item.x.coerceIn(0f, 1f) * output.width
                val top = item.y.coerceIn(0f, 1f) * output.height
                val width = item.width.coerceIn(0.01f, 1f) * output.width
                val height = item.height.coerceIn(0.01f, 1f) * output.height
                RectF(left, top, (left + width).coerceAtMost(output.width.toFloat()), (top + height).coerceAtMost(output.height.toFloat()))
            }
            val turned = quarterTurned(item.rotationDegrees)
            val rect = if (turned) RectF(
                box.centerX() - box.height() / 2f, box.centerY() - box.width() / 2f,
                box.centerX() + box.height() / 2f, box.centerY() + box.width() / 2f
            ) else box
            canvas.withRotation(item.rotationDegrees, box.centerX(), box.centerY()) {
            when (item.type) {
                AnnotationType.REDACT -> canvas.drawRect(rect, Paint().apply { color = Color.BLACK })
                AnnotationType.HIGHLIGHT -> canvas.drawRect(rect, Paint().apply {
                    color = item.highlightArgb
                })
                AnnotationType.ERASE -> Unit
                // Pen width is a fraction of the page's width when it was drawn; a quarter turn since swapped the sides.
                AnnotationType.INK -> drawInk(canvas, item, rect, if (turned) output.height else output.width)
                AnnotationType.TEXT -> if (item.background != null) {
                    drawReplacementText(output, canvas, item, rect, box, turned)
                } else {
                    drawTextAnnotation(canvas, item, rect)
                }
                AnnotationType.SIGNATURE -> {
                    if (item.assetPath.isNotBlank()) {
                        // Downscale: a full-resolution signature is decoded on every re-render.
                        decodeScaled(item.assetPath, 1600)?.let { signature ->
                            try {
                                // Fit inside the box keeping the signature's proportions; stretching it
                                // to the box distorted every signature.
                                val scale = min(rect.width() / signature.width, rect.height() / signature.height)
                                val w = signature.width * scale
                                val h = signature.height * scale
                                val fitted = RectF(rect.centerX() - w / 2f, rect.centerY() - h / 2f, rect.centerX() + w / 2f, rect.centerY() + h / 2f)
                                canvas.drawBitmap(
                                    signature,
                                    null,
                                    fitted,
                                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                                        alpha = (255 * item.opacity.coerceIn(0f, 1f)).toInt()
                                    }
                                )
                            } finally {
                                signature.recycle()
                            }
                        }
                    }
                }
            }
            }
        }
        return output
    }

    /**
     * Replaced words: the old words are filled in from the paper around them (as the eraser does), then the new
     * text is drawn on one line at the height of the words it replaces, narrowed only if it would run past the
     * box. The box carries a margin of 15% of its height on each side (see DocumentRepository.replaceText).
     */
    private fun drawReplacementText(output: Bitmap, canvas: Canvas, item: PageAnnotation, rect: RectF, box: RectF, turned: Boolean) {
        val pad = rect.height() * 0.12f
        // The paper is filled in on the page itself (not through the rotated canvas), so the covered area is the
        // box's footprint, padded above and below the words: sideways when the words run down the page.
        val cover = if (turned) RectF(box.left - pad, box.top, box.right + pad, box.bottom)
        else RectF(box.left, box.top - pad, box.right, box.bottom + pad)
        val filled = runCatching {
            inpaintPatch(output, cover, maskFor = { mask, scale, origin ->
                Imgproc.rectangle(
                    mask,
                    org.opencv.core.Point(((cover.left - origin.x) * scale).toDouble(), ((cover.top - origin.y) * scale).toDouble()),
                    org.opencv.core.Point(((cover.right - origin.x) * scale).toDouble(), ((cover.bottom - origin.y) * scale).toDouble()),
                    Scalar(255.0), -1
                )
            }) { target, paint -> target.drawRect(cover, paint.apply { style = Paint.Style.FILL }) }
        }.isSuccess
        if (!filled) Canvas(output).drawRect(cover, Paint().apply { color = item.background ?: Color.WHITE })

        val text = item.text.take(400).replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty()) return
        val margin = rect.height() * 0.15f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(Color.red(item.color), Color.green(item.color), Color.blue(item.color))
            textSize = 100f
        }
        // OCR boxes run from the tallest letter to the lowest tail, so size "Hgy" to the box: the new words then
        // stand as tall as the ones they replace.
        val reference = android.graphics.Rect().also { paint.getTextBounds("Hgy", 0, 3, it) }
        paint.textSize = 100f * rect.height() / reference.height().coerceAtLeast(1)
        val width = rect.width() - 2 * margin
        val measured = paint.measureText(text)
        if (measured > width && width > 0) paint.textSize = max(6f, paint.textSize * width / measured)
        val tail = android.graphics.Rect().also { paint.getTextBounds("Hgy", 0, 3, it) }.bottom
        canvas.drawText(text, rect.left + margin, rect.bottom - tail, paint)
    }

    /**
     * Paints out an eraser annotation's strokes in place: the area under the brush is filled in from the paper
     * around it, so stains, pen marks and handwriting disappear without leaving a patch.
     */
    private fun eraseStrokes(output: Bitmap, item: PageAnnotation) {
        val w = output.width
        val h = output.height
        val brush = max(2f, item.brushSize * w)
        val strokes = item.strokes.map { stroke ->
            stroke.map { p -> android.graphics.PointF((item.x + p.x * item.width) * w, (item.y + p.y * item.height) * h) }
        }.filter { it.isNotEmpty() }
        if (strokes.isEmpty()) return
        val all = strokes.flatten()
        val area = RectF(all.minOf { it.x } - brush, all.minOf { it.y } - brush, all.maxOf { it.x } + brush, all.maxOf { it.y } + brush)
        inpaintPatch(output, area, maskFor = { mask, scale, origin ->
            // A little wider than the brush so the fill starts from clean paper at the edges.
            val thickness = max(1, (brush * scale * 1.2f).toInt())
            strokes.forEach { stroke ->
                val points = stroke.map { org.opencv.core.Point(((it.x - origin.x) * scale).toDouble(), ((it.y - origin.y) * scale).toDouble()) }
                if (points.size == 1) Imgproc.circle(mask, points[0], max(1, thickness / 2), Scalar(255.0), -1)
                else points.zipWithNext { a, b -> Imgproc.line(mask, a, b, Scalar(255.0), thickness) }
            }
        }) { canvas, paint ->
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = brush
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            strokes.forEach { stroke ->
                if (stroke.size == 1) {
                    canvas.drawPoint(stroke[0].x, stroke[0].y, paint)
                } else {
                    val path = android.graphics.Path().apply {
                        moveTo(stroke[0].x, stroke[0].y)
                        stroke.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    canvas.drawPath(path, paint)
                }
            }
        }
    }

    /**
     * Fills in the pixels [maskFor] marks inside [area] from their surroundings (OpenCV inpainting), then hands
     * [copyBack] a paint holding the filled image so it can copy back just the marked shape with soft edges.
     * Large areas are worked on at a reduced size. The mask is drawn in patch pixels: page point p lands at
     * (p - origin) * scale.
     */
    private fun inpaintPatch(
        output: Bitmap,
        area: RectF,
        maskFor: (mask: Mat, scale: Float, origin: android.graphics.PointF) -> Unit,
        copyBack: (Canvas, Paint) -> Unit
    ) {
        val w = output.width
        val h = output.height
        val margin = max(8f, min(area.width(), area.height()) * 0.5f)
        val left = (area.left - margin).toInt().coerceIn(0, w - 1)
        val top = (area.top - margin).toInt().coerceIn(0, h - 1)
        val right = (area.right + margin).toInt().coerceIn(left + 1, w)
        val bottom = (area.bottom + margin).toInt().coerceIn(top + 1, h)
        val roiW = right - left
        val roiH = bottom - top
        if (roiW < 2 || roiH < 2) return
        val scale = min(1f, 1200f / max(roiW, roiH))
        val sw = max(2, (roiW * scale).toInt())
        val sh = max(2, (roiH * scale).toInt())

        val region = Bitmap.createBitmap(output, left, top, roiW, roiH)
        val small = if (scale < 1f) region.scale(sw, sh) else region
        val rgba = Mat()
        val rgb = Mat()
        val mask = Mat.zeros(sh, sw, CvType.CV_8UC1)
        val filled = Mat()
        val filledRgba = Mat()
        var patch: Bitmap? = null
        var patchFull: Bitmap? = null
        try {
            Utils.bitmapToMat(small, rgba)
            Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
            maskFor(mask, scale, android.graphics.PointF(left.toFloat(), top.toFloat()))
            val radius = max(3.0, min(area.width(), area.height()) * scale / 4.0)
            // R147: flat paper is refilled with paper (no TELEA smear on a big blotch); photos keep inpainting.
            MatFilters.fillMarks(rgb, mask, radius, filled)
            Imgproc.cvtColor(filled, filledRgba, Imgproc.COLOR_RGB2RGBA)
            patch = createBitmap(sw, sh).also { Utils.matToBitmap(filledRgba, it) }
            patchFull = if (scale < 1f) patch.scale(roiW, roiH) else patch
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = BitmapShader(patchFull, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                    .apply { setLocalMatrix(Matrix().apply { setTranslate(left.toFloat(), top.toFloat()) }) }
            }
            copyBack(Canvas(output), paint)
        } finally {
            rgba.release(); rgb.release(); mask.release(); filled.release(); filledRgba.release()
            if (patchFull != null && patchFull !== patch) patchFull.recycle()
            patch?.recycle()
            if (small !== region) small.recycle()
            if (region !== output) region.recycle()
        }
    }

    /** True when [degrees] is nearer a quarter turn than upright or upside down. */
    private fun quarterTurned(degrees: Float): Boolean = MarkupGeometry.quarterTurned(degrees)

    /**
     * Typed text (no paper colour behind it) laid out in [rect], in page pixels. The page renderer and the Add text
     * step's preview (S3) both draw with this, so the text saved is the text that was placed.
     */
    internal fun drawTextAnnotation(canvas: Canvas, item: PageAnnotation, rect: RectF) {
        val paint = textPaint(item, rect)
        fitTextToBox(item.text.take(400), rect, paint)
        drawWrappedText(canvas, item.text.take(400), rect, paint)
    }

    /** The paint typed text starts from in a [rect] (before it is shrunk to fit): its size follows the box's height. */
    internal fun textPaint(item: PageAnnotation, rect: RectF): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(
            (255 * item.opacity.coerceIn(0.05f, 1f)).toInt(),
            Color.red(item.color), Color.green(item.color), Color.blue(item.color)
        )
        textSize = max(MIN_TEXT_SIZE, rect.height() * TEXT_SIZE_SHARE)
        isFakeBoldText = false
    }

    /** Shrinks [paint] until every word fits the box's width and the wrapped lines fit its height. */
    private fun fitTextToBox(text: String, rect: RectF, paint: Paint) {
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return
        val widest = words.maxOf { paint.measureText(it) }
        if (widest > rect.width()) paint.textSize = max(MIN_TEXT_SIZE, paint.textSize * rect.width() / widest)
        repeat(12) {
            if (paint.textSize <= MIN_TEXT_SIZE || wrappedLineCount(words, rect.width(), paint) * paint.fontSpacing <= rect.height()) return
            paint.textSize = max(MIN_TEXT_SIZE, paint.textSize * 0.88f)
        }
    }

    private fun wrappedLineCount(words: List<String>, width: Float, paint: Paint): Int {
        val space = paint.measureText(" ")
        var lines = 1
        var x = 0f
        for (word in words) {
            val measured = paint.measureText(word)
            if (x > 0f && x + measured > width) {
                lines++
                x = 0f
            }
            x += measured + space
        }
        return lines
    }

    private fun drawWrappedText(canvas: Canvas, text: String, rect: RectF, paint: Paint) {
        if (text.isBlank()) return
        val words = text.split(Regex("\\s+"))
        val lineHeight = paint.fontSpacing
        var x = rect.left
        var y = rect.top - paint.ascent()
        val space = paint.measureText(" ")
        for (word in words) {
            val measured = paint.measureText(word)
            if (x + measured > rect.right && x > rect.left) {
                x = rect.left
                y += lineHeight
            }
            if (y > rect.bottom) break
            canvas.drawText(word, x, y, paint)
            x += measured + space
        }
    }

    /**
     * The bitmap's pixels as a 3-channel RGB image (the bitmap is opaque, so alpha carries nothing). With [recycle] the
     * bitmap is freed as soon as it has been read, before the second copy is made.
     */
    private fun Bitmap.toRgb(recycle: Boolean = false): Mat {
        val rgba = Mat()
        val rgb = Mat()
        try {
            Utils.bitmapToMat(this, rgba)
            if (recycle) recycle()
            Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
            return rgb
        } finally {
            rgba.release()
        }
    }

    private fun Mat.toBitmap(): Bitmap {
        val output = createBitmap(cols(), rows())
        Utils.matToBitmap(this, output)
        return output
    }

    /**
     * Runs one pipeline step and frees the input bitmap if the step produced a new one. Pages are
     * up to ~3400px (~45 MB each), so dropping intermediates for GC causes avoidable OOMs.
     */
    private inline fun Bitmap.then(step: (Bitmap) -> Bitmap): Bitmap {
        val result = step(this)
        if (result !== this && !isRecycled) recycle()
        return result
    }

    fun saveBitmapJpeg(bitmap: Bitmap, file: File, quality: Int = 96) {
        saveJpeg(bitmap, file, quality)
    }

    private fun saveJpeg(bitmap: Bitmap, file: File, quality: Int) {
        file.parentFile?.mkdirs()
        // Written beside the target and renamed over it, so a failed write cannot leave a truncated picture behind.
        val tmp = File(file.parentFile, "${file.name}.tmp_${UUID.randomUUID()}")
        try {
            FileOutputStream(tmp).buffered(COPY_BUFFER).use { output ->
                userRequire(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output), R.string.err_could_not_save_image, file.name)
            }
            FileReplace.replace(tmp, file)
            tmp.delete()
        } catch (error: Throwable) {
            tmp.delete()
            throw error
        }
    }
}

/** Longest side kept when a mirrored photo is rewritten upright (the same ceiling as an HD page). */
private const val MIRRORED_FIX_MAX_SIDE = 4600

/** Long side, in pixels, of the copy that tells a sound picture from one that cannot be read ([ImageProcessor.renderPage]). */
private const val READABLE_CHECK_SIDE = 64
private const val MIN_TEXT_SIZE = 22f

/** Typed text starts at this share of its box's height (see ImageProcessor.textPaint). */
internal const val TEXT_SIZE_SHARE = 0.52f
