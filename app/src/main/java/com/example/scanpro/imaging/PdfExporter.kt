package com.example.scanpro.imaging

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanPage
import com.example.scanpro.core.util.StorageSpace
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import com.example.scanpro.R
import com.example.scanpro.core.text.isOutOfSpace
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.userRequire
import com.example.scanpro.core.util.COPY_BUFFER
import android.util.Log
import com.example.scanpro.model.PageFilter

object PdfExporter {
    private const val AUTO_MIN_SIDE = 36
    private const val A4_WIDTH = 595
    private const val A4_HEIGHT = 842
    private const val LETTER_WIDTH = 612
    private const val LETTER_HEIGHT = 792
    private const val LEGAL_WIDTH = 612
    private const val LEGAL_HEIGHT = 1008
    internal const val MARGIN = 18f

    /**
     * A page picture waiting to be placed under the page's text layer, as a JPEG file ([file] is null when the picture is
     * already in the PDF and only [text] is to be added). [text] is the page's invisible text; [pageWidth] is 0 when unknown.
     */
    internal class PageImage(
        val index: Int,
        val file: File?,
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float,
        val pageHeight: Int,
        val text: PdfPageText? = null,
        val pageWidth: Float = 0f,
    )

    /**
     * JPEG quality for the page pictures. Android's PdfDocument stores a drawn bitmap as lossless pixels, which made
     * one scanned page 15 MB; as JPEG it is a few hundred kilobytes and looks the same at these levels.
     */
    /** The largest stored size of a black-and-white page ([ImageProcessor.renderLimit] for an HD photo). */
    private const val BILEVEL_DIMENSION = 3200

    /**
     * Single JPEG generation at High (2026-12-16): a stored scan page is already a JPEG (quality 96), and decoding it and
     * saving it again at 92 cost 2.4-3.7 dB PSNR (4.4 dB on edges) for a smaller file. At High an untouched stored JPEG
     * that needs no scaling now goes into the PDF byte for byte ([reusableJpegSize]); the trade-off is a larger file,
     * about +36-39 % at High (measured on a synthetic dense text page and 15 real photos). Off until the owner decides
     * whether High PDFs may grow that much (High is the default PDF quality); tests turn it on.
     */
    @Volatile internal var reuseStoredJpegAtHigh = false

    /**
     * Reads a scan page's stored picture for the PDF, at most `maxDimension` long ([ImageProcessor.decodePageScaled]: a
     * receipt over 2:1 keeps its short side), or at most [fixedSide] long, whatever it is asked for, when that is set (a
     * Share PDF shrink step). It only ever scales the stored picture down, so a page it would read at its own size can be
     * put in the PDF as the stored JPEG itself ([keepsFullSize]).
     */
    internal class StoredPageReader(private val fixedSide: Int = 0) : (String, Int) -> Bitmap? {
        private fun side(maxDimension: Int) = if (fixedSide > 0) fixedSide else maxDimension
        private fun budget(side: Int) = if (fixedSide > 0) 0L else ImageProcessor.stripPixelBudget(side)

        /** True when a stored picture of [width] x [height] is read at its own size for [maxDimension], not scaled. */
        fun keepsFullSize(width: Int, height: Int, maxDimension: Int): Boolean {
            val side = side(maxDimension)
            return width.toLong() * height <= ImageProcessor.MAX_DECODE_PIXELS &&
                max(width, height) <= ImageProcessor.longestSideAllowed(width, height, side, budget(side))
        }

        override fun invoke(path: String, maxDimension: Int): Bitmap? {
            val side = side(maxDimension)
            return ImageProcessor.decodeScaled(path, side, budget(side))
        }

        companion object {
            val DEFAULT = StoredPageReader()
        }
    }

    /**
     * The width and height of [jpeg] when it can go into a PDF exactly as it is, or null when it must be decoded and saved
     * again: a complete baseline or progressive 8-bit JPEG with three colour components (PDFBox declares every JPEG as
     * DeviceRGB), and no EXIF or XMP (which can turn or locate the picture), Photoshop, comment or Adobe colour-transform
     * segment. A page the app saved itself is such a JPEG; a picture from elsewhere often is not, and is re-encoded.
     */
    internal fun reusableJpegSize(jpeg: ByteArray): Pair<Int, Int>? {
        fun u(i: Int) = jpeg[i].toInt() and 0xFF
        val n = jpeg.size
        if (n < 8 || u(0) != 0xFF || u(1) != 0xD8 || u(n - 2) != 0xFF || u(n - 1) != 0xD9) return null
        var size: Pair<Int, Int>? = null
        var i = 2
        while (i + 4 <= n) {
            if (u(i) != 0xFF) return null
            val marker = u(i + 1)
            if (marker == 0xFF) { i++; continue }
            if (marker == 0xDA) return size
            val length = (u(i + 2) shl 8) or u(i + 3)
            if (length < 2 || i + 2 + length > n) return null
            when (marker) {
                0xC0, 0xC1, 0xC2 -> {
                    if (length < 8) return null
                    val height = (u(i + 5) shl 8) or u(i + 6)
                    val width = (u(i + 7) shl 8) or u(i + 8)
                    if (u(i + 4) != 8 || u(i + 9) != 3 || width <= 0 || height <= 0 || size != null) return null
                    size = width to height
                }
                // Lossless, hierarchical and arithmetic-coded JPEGs; EXIF/XMP, Photoshop, comments; Adobe colour transform.
                0xC3, 0xC5, 0xC6, 0xC7, 0xC9, 0xCA, 0xCB, 0xCC, 0xCD, 0xCE, 0xCF, 0xE1, 0xED, 0xFE, 0xEE -> return null
            }
            i += 2 + length
        }
        return null
    }

    /**
     * The stored JPEG of [page] copied to [target] when it can stand in the PDF for the page's picture unchanged (High
     * quality, read by a [StoredPageReader] at its own size, no annotations, [reusableJpegSize]); its width and height, or
     * null when the page must be decoded and saved again. Any doubt (an unreadable file, a failed copy) means null.
     */
    internal fun storedJpegFor(
        page: ScanPage, quality: PdfQuality, decode: (String, Int) -> Bitmap?, target: File,
    ): Pair<Int, Int>? {
        if (!reuseStoredJpegAtHigh || quality != PdfQuality.HIGH) return null
        // Marks are baked into the stored picture, but a page carrying them always takes the re-render path (owner rule:
        // only an untouched page is passed through).
        if (page.annotations.isNotEmpty()) return null
        val reader = decode as? StoredPageReader ?: return null
        return runCatching {
            val bytes = File(page.imagePath).readBytes()
            val size = reusableJpegSize(bytes) ?: return@runCatching null
            if (!reader.keepsFullSize(size.first, size.second, quality.maxImageDimension)) return@runCatching null
            target.writeBytes(bytes)
            size
        }.getOrNull()
    }

    internal fun jpegQualityFor(quality: PdfQuality): Int = when (quality) {
        // Raised 2026-11-18 from 90 and 80 with the page sizes (see PdfQuality): at 80 the edges of small print showed
        // JPEG ringing.
        PdfQuality.HIGH -> 92
        PdfQuality.BALANCED -> 85
        PdfQuality.SMALL -> 65
    }

    /**
     * Writes [pages] as a PDF. [decode] reads each page image at most `maxDimension` pixels on its longer side (a scan
     * page over 2:1, a receipt, keeps its short side instead: [ImageProcessor.decodePageScaled], S4): scan
     * pages are already upright and opaque, while pictures picked for Images to PDF pass [decodePicture]. [beforePage]
     * runs before each page (1-based) is read, for progress, and may throw to stop a cancelled job between pages.
     * [pointSizes], one width-and-height pair in points per page, keeps each page at that size with no margin (Compress
     * PDF rebuilding a PDF's own pages); otherwise [pageSize] decides and the image sits inside a margin.
     */
    fun export(
        pages: List<ScanPage>,
        destination: File,
        quality: PdfQuality,
        pageSize: PdfPageSize,
        searchable: Boolean,
        pageNumbers: Boolean,
        decode: (path: String, maxDimension: Int) -> Bitmap? = StoredPageReader.DEFAULT,
        beforePage: (number: Int, total: Int) -> Unit = { _, _ -> },
        pointSizes: List<Pair<Int, Int>>? = null,
        /** The white border around each picture, in points (Images to PDF lets the person choose it). */
        margin: Float = MARGIN,
    ) {
        userRequire(pages.isNotEmpty(), R.string.err_document_has_no_pages)
        val folder = destination.absoluteFile.parentFile
        folder?.mkdirs()
        // Refuse up front when the pictures, the PDF and its rewrite cannot all fit (R170).
        StorageSpace.requireFree(folder, StorageSpace.exportNeed(pages))

        // Everything is built beside [destination] and renamed over it at the end, so a full disk or a crash part-way
        // never leaves a half-written PDF and never touches a file that is already there (R170).
        val work = File(folder, ".${destination.name}.${UUID.randomUUID()}.part")
        // The page pictures go in as JPEG under the text layer. If that step fails for any reason, the PDF is
        // written the old way (larger, but complete): a scan is never lost to a size optimisation.
        val scratch = File(folder, ".pdf_jpeg_${UUID.randomUUID()}")
        try {
            scratch.mkdirs()
            val images = writeStep(
                pages,
                work,
                quality,
                pageSize,
                searchable,
                pageNumbers,
                decode,
                beforePage,
                scratch,
                pointSizes,
                margin,
            )
            runCatching { embedJpegs(work, images, saveStep) }.getOrElse { failure ->
                // A full disk will not get better with a larger retry: stop and let the caller report it.
                if (isOutOfSpace(failure)) throw failure
                Log.w("PdfExporter", "JPEG embedding failed; wrote the larger lossless PDF instead", failure)
                val lossless = writeStep(
                    pages,
                    work,
                    quality,
                    pageSize,
                    searchable,
                    pageNumbers,
                    decode,
                    beforePage,
                    null,
                    pointSizes,
                    margin,
                )
                // The text layer is added to the finished picture-only PDF exactly once. It never falls back to a lossy
                // layout: if it cannot be written the export fails and nothing is shared (F418).
                if (lossless.any { it.text != null }) embedJpegs(work, lossless, saveStep)
            }
            // A rename in the same folder replaces the file without writing it a second time; copy only if it fails.
            if (!work.renameTo(destination)) {
                work.copyTo(destination, overwrite = true)
            }
        } finally {
            work.delete()
            scratch.deleteRecursively()
        }
    }

    /** Saves the rewritten PDF; a property so tests can make the disk fill part-way through. */
    internal var saveStep: (PDDocument, File) -> Unit = { doc, file -> doc.save(file) }

    /** Lays out the pages into a file; a property so tests can stand in for android.graphics.pdf, which Robolectric cannot run. */
    internal var writeStep: (
        pages: List<ScanPage>, destination: File, quality: PdfQuality, pageSize: PdfPageSize, searchable: Boolean, pageNumbers: Boolean,
        decode: (String, Int) -> Bitmap?, beforePage: (Int, Int) -> Unit, jpegDir: File?, pointSizes: List<Pair<Int, Int>>?, margin: Float,
    ) -> List<PageImage> = ::write

    /** Places [images] under each page's text, as JPEG, and rewrites [pdf] in place. */
    internal fun embedJpegs(pdf: File, images: List<PageImage>, save: (PDDocument, File) -> Unit = { doc, file -> doc.save(file) }) {
        val staged = File(pdf.parentFile, "${pdf.name}.staged")
        try {
            PDDocument.load(pdf, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                images.forEach { item ->
                    val page = doc.getPage(item.index)
                    item.file?.let { file ->
                        // A two-tone page arrives packed as a 1-bit picture (F604); every other page as a JPEG.
                        val image = if (file.extension == BilevelPdfImage.EXTENSION) BilevelPdfImage.load(doc, file)
                        else file.inputStream().use { JPEGFactory.createFromStream(doc, it) }
                        // PREPEND keeps the page picture behind the invisible text; the PDF's y axis runs upwards.
                        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.PREPEND, true, true).use { stream ->
                            stream.drawImage(image, item.left, item.pageHeight - item.top - item.height, item.width, item.height)
                        }
                    }
                    item.text?.let { text ->
                        val shownWidth = if (item.pageWidth > 0f) item.pageWidth else page.cropBox.width
                        InvisiblePdfTextLayer.append(
                            doc, page, PdfImagePlacement(item.left, item.top, item.width, item.height, shownWidth, item.pageHeight.toFloat()), text,
                        )
                    }
                }
                save(doc, staged)
            }
            // A rename in the same folder replaces the file without writing it a second time; copy only if it fails.
            if (!staged.renameTo(pdf)) staged.copyTo(pdf, overwrite = true)
        } finally {
            staged.delete()
        }
    }

    /**
     * A page's picture for the PDF, [width] x [height] pixels: with a picture folder, [file] in it (the stored JPEG itself,
     * a 1-bit picture or a newly saved JPEG); without one, the decoded [bitmap] to draw (the caller recycles it).
     */
    internal class PagePicture(val width: Int, val height: Int, val file: File?, val bitmap: Bitmap?)

    /**
     * Reads [pageModel]'s stored picture and, with [jpegDir], saves what goes into the PDF there as `page_[index]`. Fails
     * loudly when the page cannot be read: silently skipping a page would make a short PDF with wrong page numbers.
     */
    internal fun pagePicture(
        pageModel: ScanPage, index: Int, quality: PdfQuality, decode: (path: String, maxDimension: Int) -> Bitmap?, jpegDir: File?,
    ): PagePicture {
        // A black-and-white page is tried at its full size first (F604): as a 1-bit picture it is smaller at
        // full size than a JPEG at any quality's size, so Small no longer costs it resolution. If it turns out
        // not to be two-tone (a coloured signature on it, say) it is read again at the quality's own size.
        var bilevel: ByteArray? = null
        var atFullSize: Bitmap? = null
        if (jpegDir != null && pageModel.filter == PageFilter.BW) {
            val full = decode(pageModel.imagePath, max(quality.maxImageDimension, BILEVEL_DIMENSION))
            bilevel = full?.let { runCatching { BilevelPdfImage.pack(it) }.getOrNull() }
            if (bilevel != null || quality.maxImageDimension >= BILEVEL_DIMENSION) atFullSize = full else full?.recycle()
        }
        // At High an untouched stored JPEG goes in as it is: one JPEG generation instead of two.
        if (jpegDir != null && bilevel == null) {
            val file = File(jpegDir, "page_$index.jpg")
            storedJpegFor(pageModel, quality, decode, file)?.let { (width, height) ->
                atFullSize?.recycle()
                return PagePicture(width, height, file, null)
            }
        }
        val bitmap: Bitmap = atFullSize
            ?: decode(pageModel.imagePath, quality.maxImageDimension)
            ?: userError(R.string.err_could_not_read_pdf_page, index + 1)
        val width = bitmap.width
        val height = bitmap.height
        return when {
            jpegDir == null -> PagePicture(width, height, null, bitmap)
            bilevel != null -> {
                val file = File(jpegDir, "page_$index.${BilevelPdfImage.EXTENSION}")
                BilevelPdfImage.save(file, width, height, bilevel)
                bitmap.recycle()
                PagePicture(width, height, file, null)
            }
            else -> {
                // JPEG has no alpha: anything transparent is laid on white first, as the drawn page would show it.
                val flat = onWhite(bitmap)
                val file = File(jpegDir, "page_$index.jpg")
                ImageProcessor.saveBitmapJpeg(flat, file, jpegQualityFor(quality))
                flat.recycle()
                PagePicture(width, height, file, null)
            }
        }
    }

    /**
     * Lays out every page. With [jpegDir] the page pictures are saved there as JPEG and returned for [embedJpegs]; without
     * it they are drawn straight into the PDF (lossless and large) and the result is empty.
     */
    private fun write(
        pages: List<ScanPage>,
        destination: File,
        quality: PdfQuality,
        pageSize: PdfPageSize,
        searchable: Boolean,
        pageNumbers: Boolean,
        decode: (path: String, maxDimension: Int) -> Bitmap?,
        beforePage: (number: Int, total: Int) -> Unit,
        jpegDir: File?,
        pointSizes: List<Pair<Int, Int>>?,
        margin: Float = MARGIN,
    ): List<PageImage> = buildList {
        val pdf = PdfDocument()
        try {
            pages.sortedBy(ScanPage::position).forEachIndexed { index, pageModel ->
                beforePage(index + 1, pages.size)
                val picture = pagePicture(pageModel, index, quality, decode, jpegDir)
                val layout = layoutPage(pageSize, pointSizes?.getOrNull(index), picture.width, picture.height, pageNumbers, margin)
                val pageWidth = layout.pageWidth
                val pageHeight = layout.pageHeight
                val info = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, index + 1).create()
                val page = pdf.startPage(info)
                val canvas = page.canvas
                // With JPEG pictures placed afterwards the page stays unpainted, so they are not covered; viewers show it white.
                if (jpegDir == null) canvas.drawColor(Color.WHITE)

                // The page's text goes in afterwards as invisible, positioned text (render mode 3), never as drawn text (F418).
                val text = if (searchable) PdfPageText.from(pageModel) else null
                val drawWidth = layout.width
                val drawHeight = layout.height
                val left = layout.left
                val top = layout.top

                val bitmap = picture.bitmap
                if (bitmap != null) {
                    canvas.drawBitmap(
                        bitmap,
                        null,
                        RectF(left, top, left + drawWidth, top + drawHeight),
                        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
                    )
                    // The page is drawn; free the decoded bitmap now instead of holding every page until GC.
                    bitmap.recycle()
                    text?.let { add(PageImage(index, null, left, top, drawWidth, drawHeight, pageHeight, it, pageWidth.toFloat())) }
                } else {
                    add(PageImage(index, picture.file, left, top, drawWidth, drawHeight, pageHeight, text, pageWidth.toFloat()))
                }

                if (pageNumbers) {
                    val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.DKGRAY
                        textSize = 9f
                        textAlign = Paint.Align.CENTER
                    }
                    canvas.drawText(
                        "${index + 1} / ${pages.size}",
                        pageWidth / 2f,
                        pageHeight - 7f,
                        numberPaint,
                    )
                }
                pdf.finishPage(page)
            }
            destination.deleteIfFails { FileOutputStream(destination).buffered(COPY_BUFFER).use { output -> pdf.writeTo(output) } }
        } finally {
            pdf.close()
        }
    }

    /**
     * A picture picked for Images to PDF, read once and straight from the picked file: scaled, turned upright from its
     * EXIF rotation, and laid on white. Saving it as a JPEG first cost a second round of compression and turned
     * transparency (a PNG logo, signature or screenshot) black, because JPEG has no alpha channel.
     */
    fun decodePicture(path: String, maxDimension: Int): Bitmap? =
        // A tall or wide picture may keep its short side: the budget is 1.5 times the pixels of a square at the cap (C02).
        ImageProcessor.decodeOrientedScaled(path, maxDimension, pixelBudget = (maxDimension.toLong() * maxDimension * 3) / 2)?.let(::onWhite)

    /**
     * [bitmap] composited onto white and marked opaque, as it looks on a white page, so the PDF holds a plain picture
     * rather than one with a separate transparency mask. A bitmap without alpha is returned as it is; otherwise the
     * result is [bitmap] itself when it can be drawn on, or a copy (and [bitmap] is recycled).
     */
    internal fun onWhite(bitmap: Bitmap): Bitmap {
        if (!bitmap.hasAlpha()) return bitmap
        val target = if (bitmap.isMutable) bitmap
        else bitmap.copy(Bitmap.Config.ARGB_8888, true)?.also { bitmap.recycle() } ?: return bitmap
        // DST_OVER paints the white behind what is already there: transparent pixels turn white, half-transparent
        // ones blend with it, opaque ones keep their colour.
        Canvas(target).drawColor(Color.WHITE, PorterDuff.Mode.DST_OVER)
        target.setHasAlpha(false)
        return target
    }

    /** Backwards-compatible image-only export used by special tools. */
    fun export(pageFiles: List<File>, destination: File, quality: PdfQuality) {
        val pages = pageFiles.mapIndexed { index, file ->
            ScanPage(
                id = "export-$index",
                documentId = "export",
                position = index,
                sourcePath = file.absolutePath,
                imagePath = file.absolutePath,
            )
        }
        export(pages, destination, quality, PdfPageSize.A4, searchable = false, pageNumbers = false)
    }

    /** A page's size in points and where its picture goes on it (top-left origin, as the Canvas draws). */
    internal class PageLayout(val pageWidth: Int, val pageHeight: Int, val left: Float, val top: Float, val width: Float, val height: Float)

    /**
     * The page for one picture: [pointSize] keeps that size with the picture edge to edge (Compress PDF rebuilding a
     * PDF's own pages); otherwise [pageSize] decides and the picture is centred inside the margin.
     */
    internal fun layoutPage(pageSize: PdfPageSize, pointSize: Pair<Int, Int>?, imageWidth: Int, imageHeight: Int, pageNumbers: Boolean, border: Float = MARGIN): PageLayout {
        val dims = pointSize ?: pageDimensions(pageSize, imageWidth, imageHeight)
        val pageWidth = dims.component1()
        val pageHeight = dims.component2()
        val margin = if (pointSize != null) 0f else border.coerceIn(0f, 72f)
        val bottomReserve = if (pageNumbers) 18f else 0f
        val scale = min(
            (pageWidth - (margin * 2)) / imageWidth.toFloat(),
            (pageHeight - (margin * 2) - bottomReserve) / imageHeight.toFloat(),
        )
        val drawWidth = imageWidth * scale
        val drawHeight = imageHeight * scale
        return PageLayout(pageWidth, pageHeight, (pageWidth - drawWidth) / 2f, (pageHeight - bottomReserve - drawHeight) / 2f, drawWidth, drawHeight)
    }

    private fun pageDimensions(pageSize: PdfPageSize, imageWidth: Int, imageHeight: Int): Pair<Int, Int> {
        return when (pageSize) {
            PdfPageSize.A4 -> if (imageWidth > imageHeight) A4_HEIGHT to A4_WIDTH else A4_WIDTH to A4_HEIGHT
            PdfPageSize.LETTER -> if (imageWidth > imageHeight) LETTER_HEIGHT to LETTER_WIDTH else LETTER_WIDTH to LETTER_HEIGHT
            PdfPageSize.LEGAL -> if (imageWidth > imageHeight) LEGAL_HEIGHT to LEGAL_WIDTH else LEGAL_WIDTH to LEGAL_HEIGHT
            PdfPageSize.AUTO -> {
                val longSide = 842
                val aspect = imageWidth.toFloat() / imageHeight.toFloat()
                // A narrow strip (a till receipt) keeps its shape; only a hairline is held at a minimum (C10, D03).
                if (aspect >= 1f) longSide to max(AUTO_MIN_SIDE, (longSide / aspect).toInt())
                else max(AUTO_MIN_SIDE, (longSide * aspect).toInt()) to longSide
            }
        }
    }
}
