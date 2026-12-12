package com.example.scanpro.imaging

import com.example.scanpro.core.text.userRequire
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.util.COPY_BUFFER
import com.example.scanpro.R
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanPage
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min
import androidx.core.graphics.createBitmap
import android.util.Log
import java.util.UUID
import kotlin.math.sqrt

object SpecialExporters {
    /**
     * Creates a printable one-page ID copy using the first two pages as front/back. R102: the two pictures go in as
     * JPEG (as [PdfExporter] does for pages), not as the lossless pixels a drawn bitmap becomes; if that step fails the
     * sheet is written the old, larger way rather than lost.
     */
    fun exportIdCopy(pages: List<ScanPage>, destination: File, quality: PdfQuality) {
        userRequire(pages.isNotEmpty(), R.string.export_err_id_copy_no_pages)
        val selected = pages.sortedBy { it.position }.take(2)
        val scratch = File(destination.parentFile ?: File("."), ".id_jpeg_${UUID.randomUUID()}")
        try {
            scratch.mkdirs()
            val images = writeIdCopy(selected, destination, quality, scratch)
            runCatching { PdfExporter.embedJpegs(destination, images) }.getOrElse { failure ->
                Log.w("SpecialExporters", "JPEG embedding failed; wrote the larger lossless ID copy instead", failure)
                writeIdCopy(selected, destination, quality, null)
            }
        } finally {
            scratch.deleteRecursively()
        }
    }

    /** Lays out the sheet. With [jpegDir] the pictures are saved there as JPEG and returned for embedding; else drawn lossless. */
    private fun writeIdCopy(selected: List<ScanPage>, destination: File, quality: PdfQuality, jpegDir: File?): List<PdfExporter.PageImage> {
        val placed = ArrayList<PdfExporter.PageImage>()
        val pdf = PdfDocument()
        try {
            val width = 595
            val height = 842
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(width, height, 1).create())
            page.canvas.drawColor(Color.WHITE)
            val slots = listOf(
                RectF(62f, 120f, 533f, 370f),
                RectF(62f, 430f, 533f, 680f)
            )
            selected.forEachIndexed { index, model ->
                // Read at the size its slot prints at, not the export size: pages read at 2800 or 3400 px made this one
                // sheet many megabytes.
                val bitmap = ImageProcessor.decodeScaled(model.imagePath, min(quality.maxImageDimension, ID_SLOT_MAX_SIDE))
                    ?: userError(R.string.export_err_page_unreadable, index + 1)
                try {
                    val fit = fitRect(bitmap.width, bitmap.height, slots[index])
                    if (jpegDir == null) {
                        page.canvas.drawBitmap(bitmap, null, fit, Paint(Paint.FILTER_BITMAP_FLAG))
                    } else {
                        // JPEG has no alpha: anything transparent is laid on white first, as the drawn page would show it.
                        val flat = PdfExporter.onWhite(bitmap)
                        val file = File(jpegDir, "id_$index.jpg")
                        try {
                            ImageProcessor.saveBitmapJpeg(flat, file, PdfExporter.jpegQualityFor(quality))
                        } finally {
                            if (flat !== bitmap) flat.recycle()
                        }
                        placed += PdfExporter.PageImage(0, file, fit.left, fit.top, fit.width(), fit.height(), height)
                    }
                } finally {
                    bitmap.recycle()
                }
            }
            val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.DKGRAY
                textSize = 10f
                textAlign = Paint.Align.CENTER
            }
            page.canvas.drawText(AppStrings.get(R.string.export_id_copy_footer), width / 2f, 805f, label)
            pdf.finishPage(page)
            destination.parentFile?.mkdirs()
            FileOutputStream(destination).buffered(COPY_BUFFER).use { pdf.writeTo(it) }
            return placed
        } finally {
            pdf.close()
        }
    }

    /**
     * Stacks every page into one tall JPEG. Pages are measured first and then decoded and drawn one at a
     * time, so memory holds the output plus a single page instead of every page twice. The output is
     * 16-bit (fine for a JPEG) and its width shrinks if needed to stay under [MAX_LONG_IMAGE_PIXELS].
     */
    fun exportLongImage(pages: List<ScanPage>, destination: File, maxWidth: Int = 1800) {
        userRequire(pages.isNotEmpty(), R.string.export_err_no_pages)
        val measured: List<Triple<ScanPage, Int, Int>> = pages.sortedBy { it.position }.mapNotNull { page ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(page.imagePath, bounds)
            if (bounds.outWidth > 0 && bounds.outHeight > 0) Triple(page, bounds.outWidth, bounds.outHeight) else null
        }
        userRequire(measured.isNotEmpty(), R.string.export_err_pages_undecodable)
        val gap = 12
        var targetWidth = measured.maxOf { it.second }.coerceAtMost(maxWidth)
        fun heightsAt(width: Int) = measured.map { (_, w, h) -> (h * (width.toFloat() / w)).toInt().coerceAtLeast(1) }
        var heights = heightsAt(targetWidth)
        var totalHeight = heights.sum() + gap * (heights.size - 1)
        if (targetWidth.toLong() * totalHeight > MAX_LONG_IMAGE_PIXELS) {
            val shrink = sqrt(MAX_LONG_IMAGE_PIXELS.toDouble() / (targetWidth.toLong() * totalHeight))
            targetWidth = (targetWidth * shrink).toInt().coerceAtLeast(1)
            heights = heightsAt(targetWidth)
            totalHeight = heights.sum() + gap * (heights.size - 1)
        }
        userRequire(targetWidth >= MIN_LONG_IMAGE_WIDTH && totalHeight <= MAX_JPEG_DIMENSION, R.string.export_err_too_long)

        val output = createBitmap(targetWidth, totalHeight, Bitmap.Config.RGB_565)
        try {
            val canvas = Canvas(output)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            var y = 0f
            measured.forEachIndexed { index, (page, _, _) ->
                val height = heights[index]
                // Measured fine but can't be decoded now (low memory, a damaged file): stop rather than leave a blank gap.
                val bitmap = ImageProcessor.decodeScaled(page.imagePath, maxOf(targetWidth, height))
                    ?: userError(R.string.export_err_page_unreadable, index + 1)
                try {
                    canvas.drawBitmap(bitmap, null, RectF(0f, y, targetWidth.toFloat(), y + height), paint)
                } finally {
                    bitmap.recycle()
                }
                y += height + gap
            }
            destination.parentFile?.mkdirs()
            FileOutputStream(destination).buffered(COPY_BUFFER).use { stream ->
                userRequire(output.compress(Bitmap.CompressFormat.JPEG, 90, stream), R.string.export_err_long_image_encode)
            }
        } finally {
            output.recycle()
        }
    }

    /** An ID copy slot is 471 x 250 pt: this long side is at least 300 dpi there, whatever the shape of the card. */
    private const val ID_SLOT_MAX_SIDE = 2000

    private const val MAX_LONG_IMAGE_PIXELS = 24_000_000L
    private const val MAX_JPEG_DIMENSION = 65_000
    private const val MIN_LONG_IMAGE_WIDTH = 320

    /** The largest rectangle of the picture's shape that fits [slot], centred in it. */
    internal fun fitRect(imageWidth: Int, imageHeight: Int, slot: RectF): RectF {
        val scale = min(slot.width() / imageWidth, slot.height() / imageHeight)
        val w = imageWidth * scale
        val h = imageHeight * scale
        val left = slot.left + (slot.width() - w) / 2f
        val top = slot.top + (slot.height() - h) / 2f
        return RectF(left, top, left + w, top + h)
    }
}
