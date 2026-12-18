package com.example.scanpro.scanner

import android.graphics.Bitmap
import com.example.scanpro.model.CropQuad
import com.example.scanpro.imaging.BlankPage
import com.example.scanpro.imaging.ImageProcessor
import java.io.File
import com.example.scanpro.model.ScanMode

object OpenCvScanProcessor {
    data class Result(
        val output: File,
        val detection: DocumentDetection?,
        val perspectiveCorrected: Boolean
    )

    /**
     * Multi-scale page detection: runs primary detection at 1600px, and if confidence is marginal or null,
     * performs a secondary pyramid pass at 1000px where fine noise is filtered out and macro page edges stand out.
     */
    private fun detectMultiScale(source: File, minArea: Float = DocumentDetection.MIN_PAGE_AREA, mode: ScanMode = ScanMode.DOCUMENT): Pair<DocumentDetection?, Bitmap?> {
        val primary = ImageProcessor.decodeOrientedScaled(source.absolutePath, 1600) ?: return null to null
        val primaryDetection = runCatching { DocumentMlRuntime.detect(primary, mode) }.getOrNull()
        if (primaryDetection != null && primaryDetection.quad != null &&
            primaryDetection.isUsableOutline(minArea) && primaryDetection.confidence >= 0.45f
        ) {
            return primaryDetection to primary
        }
        val secondary = ImageProcessor.decodeOrientedScaled(source.absolutePath, 1000)
        if (secondary != null) {
            val secondaryDetection = runCatching { DocumentMlRuntime.detect(secondary, mode) }.getOrNull()
            val pickSecondary = secondaryDetection != null && secondaryDetection.quad != null && (
                (primaryDetection == null || !primaryDetection.isUsableOutline(minArea)) && secondaryDetection.isUsableOutline(minArea) ||
                    (secondaryDetection.isUsableOutline(minArea) == (primaryDetection?.isUsableOutline(minArea) == true) &&
                        secondaryDetection.confidence > (primaryDetection?.confidence ?: -1f))
                )
            if (pickSecondary) {
                secondary.recycle()
                return secondaryDetection to primary
            }
            secondary.recycle()
        }
        return primaryDetection to primary
    }

    /**
     * Detects the document again on a much larger image after capture. This avoids using
     * low-resolution preview coordinates for the final PDF.
     */
    fun correctCapturedPage(source: File, destination: File, minArea: Float = DocumentDetection.MIN_PAGE_AREA, mode: ScanMode = ScanMode.DOCUMENT): Result {
        destination.parentFile?.mkdirs()
        val (detection, bitmap) = detectMultiScale(source, minArea, mode)
        try {
            val crop = detection?.quad

            val corrected = detection != null && crop != null && detection.isUsableOutline(minArea) && runCatching {
                ImageProcessor.cropSourceToNewFile(source, destination, crop)
                true
            }.getOrDefault(false)

            if (!corrected) source.copyTo(destination, overwrite = true)
            return Result(destination, detection, corrected)
        } finally {
            if (bitmap != null && !bitmap.isRecycled) bitmap.recycle()
        }
    }

    /**
     * What to point out about a captured page before it is saved: blurred, glare or too dark ([PageQuality]), judged
     * on the photo the way the live camera judges its frames. [PageIssue.NOT_CHECKED] when the photo can't be read
     * (R177): an unread page is not a clean one.
     */
    fun assessQuality(source: File): Set<PageIssue> {
        val (detection, bitmap) = detectMultiScale(source, 0f)
        if (bitmap == null) return setOf(PageIssue.NOT_CHECKED)
        return try {
            val issues = if (detection != null) PageQuality.issues(detection, strokesCrisp(detection, bitmap)) else emptySet()
            issues + blankIssue(bitmap, detection?.takeIf { it.isUsableOutline(0f) }?.quad)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    /** [detectCrop] and [assessQuality] from one decode and one detection, for when both are still missing. */
    fun inspect(source: File, minArea: Float = DocumentDetection.MIN_PAGE_AREA, mode: ScanMode = ScanMode.DOCUMENT): Pair<CropQuad, Set<PageIssue>> {
        val (detection, bitmap) = detectMultiScale(source, minArea, mode)
        if (bitmap == null) return CropQuad.DEFAULT to setOf(PageIssue.NOT_CHECKED)
        return try {
            val quad = detection?.quad
            // T107: a guess is not cut silently; the frame stays whole and the page is flagged for its edges to be checked.
            val decision = CropConfidence.decide(detection, minArea)
            val usableQuad = decision.quad
            val issues = if (detection != null) PageQuality.issues(detection, strokesCrisp(detection, bitmap)) else emptySet()
            val edges = if (decision.uncertain) setOf(PageIssue.CHECK_EDGES) else emptySet()
            usableQuad to (issues + edges + blankIssue(bitmap, quad.takeIf { decision.uncertain } ?: usableQuad))
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    /**
     * [PageIssue.BLANK] when the page area of [bitmap] holds (almost) nothing. The area is the detected outline's
     * bounding box, or the middle of the photo when no page was found, pulled in by a margin so the page edge and
     * the table beside it are not mistaken for ink. Sampled at about 640 px, enough to keep thin pen strokes.
     */
    private fun blankIssue(bitmap: Bitmap, quad: CropQuad?): Set<PageIssue> {
        val xs = quad?.let { listOf(it.topLeft.x, it.topRight.x, it.bottomRight.x, it.bottomLeft.x) } ?: listOf(0f, 1f)
        val ys = quad?.let { listOf(it.topLeft.y, it.topRight.y, it.bottomRight.y, it.bottomLeft.y) } ?: listOf(0f, 1f)
        val insetX = (xs.max() - xs.min()) * 0.08f
        val insetY = (ys.max() - ys.min()) * 0.08f
        val left = ((xs.min() + insetX) * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
        val top = ((ys.min() + insetY) * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
        val width = (((xs.max() - insetX) * bitmap.width).toInt() - left).coerceIn(1, bitmap.width - left)
        val height = (((ys.max() - insetY) * bitmap.height).toInt() - top).coerceIn(1, bitmap.height - top)
        var area: Bitmap? = null
        var small: Bitmap? = null
        return try {
            area = Bitmap.createBitmap(bitmap, left, top, width, height)
            val scale = minOf(1f, SAMPLE_LONG_SIDE.toFloat() / maxOf(width, height))
            small = if (scale < 1f) {
                Bitmap.createScaledBitmap(area, maxOf(1, (width * scale).toInt()), maxOf(1, (height * scale).toInt()), true)
            } else area
            val pixels = IntArray(small.width * small.height)
            small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
            val luma = ByteArray(pixels.size) { i ->
                val p = pixels[i]
                ((((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000).toByte()
            }
            if (BlankPage.isBlank(luma)) setOf(PageIssue.BLANK) else emptySet()
        } catch (_: Exception) {
            emptySet()
        } finally {
            if (small != null && small !== area && !small.isRecycled) small.recycle()
            if (area != null && area !== bitmap && !area.isRecycled) area.recycle()
        }
    }

    private const val SAMPLE_LONG_SIDE = 640

    /**
     * Whether the page's strokes are crisp ([PageQuality.photoStrokesCrisp]) on the decoded [bitmap]; only worked out
     * when the Laplacian alone would call the page blurred, so a sharp page costs nothing more. False when it cannot
     * be read: the page is then judged as before.
     */
    private fun strokesCrisp(detection: DocumentDetection, bitmap: Bitmap): Boolean {
        if (detection.quad == null || detection.blurScore >= PageQuality.BLUR_LIMIT) return false
        val rgba = org.opencv.core.Mat()
        val gray = org.opencv.core.Mat()
        return try {
            org.opencv.android.Utils.bitmapToMat(bitmap, rgba)
            org.opencv.imgproc.Imgproc.cvtColor(rgba, gray, org.opencv.imgproc.Imgproc.COLOR_RGBA2GRAY)
            PageQuality.photoStrokesCrisp(gray, detection.quad)
        } catch (_: Exception) {
            false
        } finally {
            rgba.release(); gray.release()
        }
    }

    /** The smallest outline used as a crop in [mode]: an ID card is small by nature, every other subject is a page. */
    fun minAreaFor(mode: ScanMode): Float =
        if (mode == ScanMode.ID_CARD) 0f else DocumentDetection.MIN_PAGE_AREA

    /** The page outline of a photo, or the whole frame when none is usable (see [DocumentDetection.isUsableOutline]). */
    fun detectCrop(source: File, minArea: Float = DocumentDetection.MIN_PAGE_AREA, mode: ScanMode = ScanMode.DOCUMENT): CropQuad {
        val (detection, bitmap) = detectMultiScale(source, minArea, mode)
        try {
            val quad = detection?.quad
            return if (detection != null && quad != null && detection.isUsableOutline(minArea)) quad else CropQuad.DEFAULT
        } finally {
            if (bitmap != null && !bitmap.isRecycled) bitmap.recycle()
        }
    }
}
