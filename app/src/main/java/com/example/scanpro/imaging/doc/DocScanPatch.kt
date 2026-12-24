package com.example.scanpro.imaging.doc

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Path
import android.graphics.PointF
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.PdfTextEditor.Edit
import com.example.scanpro.imaging.PdfTextEditor.StyledRange
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Document mode on scanned pages (plan §5, R6). A [PageKind.SCANNED] page is a photo of paper with the words found by
 * OCR laid over it as hidden text ([BlockKind.OCR] blocks). Saving an edited OCR block:
 *
 * 1. paints the photo's pixels under each of the block's lines with the paper colour around that line (the median of
 *    the pixels just outside it, not pure white) and stores the photo again, so the old ink is gone from the file, not
 *    covered: JPEG at about the original quality ([jpegQuality]), anything else losslessly in the same colour space and
 *    depth; the size in pixels is kept (never upscaled);
 * 2. cuts the block's hidden OCR words out of the content ([Edit.cutHidden]);
 * 3. writes the new words on the cleaned lines, visibly, in the carried font closest to the print they replace (sans or
 *    serif, regular or bold, upright or italic: [DocScanStyle]) in the ink colour of the scan, so they are the page's
 *    text layer for search and copy.
 *
 * Nothing reflows on a scan: the text wraps within the block's own lines, shrinks to [MIN_SCALE] of its size at most,
 * and takes more room only over blank paper ([fit]); text that still does not fit leaves the block as it was and the
 * save says so. Pixel work is plain Kotlin on samples ([Raster]), so it is tested on the JVM; only JPEG decoding and
 * encoding go through a [Codec].
 */
internal object DocScanPatch {
    /** A scan is one image over this share of the page. */
    const val SCAN_COVER = 0.85f
    /** Text is set down to this share of its size to fit its lines, no smaller. */
    const val MIN_SCALE = 0.7f
    /** Lines of blank paper below a block that longer text may take. */
    private const val EXTRA_LINES = 2

    /** True when [page] is a scan with OCR words document mode can edit. */
    fun editable(page: DocPage): Boolean = page.kind == PageKind.SCANNED && page.textBlocks.any { it.kind == BlockKind.OCR }

    /** True when [page] is a scan with no words at all: nothing to edit until it is made searchable. */
    fun scanWithoutText(page: DocPage): Boolean = page.kind == PageKind.SCANNED && page.textBlocks.isEmpty()

    // ---- samples --------------------------------------------------------------------------------------------------

    /**
     * An image's samples as the PDF stores them: [width] × [height] pixels of [comps] components, [bpc] 8 (one byte each)
     * or 1 (one component, rows padded to a byte), top row first.
     */
    class Raster(val width: Int, val height: Int, val comps: Int, val bpc: Int, val data: ByteArray) {
        init { require(bpc == 8 || (bpc == 1 && comps == 1)) }
        val rowBytes: Int = if (bpc == 8) width * comps else (width + 7) / 8

        fun get(x: Int, y: Int, c: Int = 0): Int =
            if (bpc == 8) data[y * rowBytes + x * comps + c].toInt() and 0xFF
            else (data[y * rowBytes + x / 8].toInt() shr (7 - x % 8)) and 1

        fun set(x: Int, y: Int, c: Int, v: Int) {
            if (bpc == 8) { data[y * rowBytes + x * comps + c] = v.toByte(); return }
            val i = y * rowBytes + x / 8
            val bit = 1 shl (7 - x % 8)
            data[i] = (if (v != 0) data[i].toInt() or bit else data[i].toInt() and bit.inv()).toByte()
        }

        fun pixel(x: Int, y: Int): IntArray = IntArray(comps) { get(x, y, it) }
    }

    /** Pixels [left] until [right], [top] until [bottom]. */
    data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val empty: Boolean get() = right <= left || bottom <= top
        fun clamp(r: Raster) = Box(left.coerceIn(0, r.width), top.coerceIn(0, r.height), right.coerceIn(0, r.width), bottom.coerceIn(0, r.height))
        fun grow(dx: Int, dy: Int) = Box(left - dx, top - dy, right + dx, bottom + dy)
        fun contains(x: Int, y: Int) = x in left until right && y in top until bottom
    }

    /** JPEG decoding and encoding; on the phone [AndroidCodec]. */
    interface Codec {
        /** [bytes] as samples of [comps] components (1 or 3), or null when it can't. */
        fun decodeJpeg(bytes: ByteArray, comps: Int): Raster?
        /** [raster] as a JPEG at [quality] (1 to 100) with the same components, or null when it can't. */
        fun encodeJpeg(raster: Raster, quality: Int): ByteArray?
    }

    /** The phone's codec. It writes colour JPEGs only: a grey scan is stored losslessly in grey instead. */
    object AndroidCodec : Codec {
        override fun decodeJpeg(bytes: ByteArray, comps: Int): Raster? {
            if (comps != 1 && comps != 3) return null
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }) ?: return null
            try {
                val w = bitmap.width
                val h = bitmap.height
                val row = IntArray(w)
                val data = ByteArray(w * h * comps)
                for (y in 0 until h) {
                    bitmap.getPixels(row, 0, w, 0, y, w, 1)
                    var o = y * w * comps
                    for (x in 0 until w) {
                        val p = row[x]
                        if (comps == 1) data[o++] = (p shr 16).toByte()
                        else { data[o++] = (p shr 16).toByte(); data[o++] = (p shr 8).toByte(); data[o++] = p.toByte() }
                    }
                }
                return Raster(w, h, comps, 8, data)
            } finally { bitmap.recycle() }
        }

        override fun encodeJpeg(raster: Raster, quality: Int): ByteArray? {
            if (raster.comps != 3 || raster.bpc != 8) return null
            val bitmap = Bitmap.createBitmap(raster.width, raster.height, Bitmap.Config.ARGB_8888)
            try {
                val row = IntArray(raster.width)
                for (y in 0 until raster.height) {
                    var i = y * raster.rowBytes
                    for (x in 0 until raster.width) {
                        val r = raster.data[i++].toInt() and 0xFF; val g = raster.data[i++].toInt() and 0xFF; val b = raster.data[i++].toInt() and 0xFF
                        row[x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                    bitmap.setPixels(row, 0, raster.width, 0, y, raster.width, 1)
                }
                return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
            } finally { bitmap.recycle() }
        }
    }

    /**
     * The colour of the paper around [box]: per component, the median of the pixels in a ring [ring] pixels wide around
     * it (the most common value for a one-bit or palette image, where a median means nothing).
     */
    fun paperColour(r: Raster, box: Box, ring: Int, palette: Boolean = false): IntArray {
        val outer = box.grow(ring, ring).clamp(r)
        val counts = Array(r.comps) { IntArray(256) }
        var n = 0
        for (y in outer.top until outer.bottom) for (x in outer.left until outer.right) {
            if (box.contains(x, y)) continue
            for (c in 0 until r.comps) counts[c][r.get(x, y, c)]++
            n++
        }
        if (n == 0) return IntArray(r.comps) { if (r.bpc == 1) 1 else 255 }
        return IntArray(r.comps) { c ->
            val h = counts[c]
            if (palette || r.bpc == 1) h.indices.maxByOrNull { h[it] } ?: 0
            else { var seen = 0; var v = 0; while (v < 255) { seen += h[v]; if (seen * 2 >= n) break; v++ }; v }
        }
    }

    /** The ink in [box]: the median of the tenth of its pixels least like [paper]; null when the box is blank. */
    fun inkColour(r: Raster, box: Box, paper: IntArray): IntArray? {
        val b = box.clamp(r)
        if (b.empty) return null
        val far = ArrayList<Pair<Int, IntArray>>()
        for (y in b.top until b.bottom) for (x in b.left until b.right) {
            val p = r.pixel(x, y)
            val d = distance(p, paper)
            if (d > 0) far += d to p
        }
        if (far.isEmpty()) return null
        far.sortByDescending { it.first }
        val top = far.subList(0, max(1, far.size / 10))
        return IntArray(r.comps) { c -> top.map { it.second[c] }.sorted()[top.size / 2] }
    }

    private fun distance(a: IntArray, b: IntArray): Int { var d = 0; for (i in a.indices) d = max(d, abs(a[i] - b[i])); return d }

    /** Paints [box] with [colour]. */
    fun paint(r: Raster, box: Box, colour: IntArray) {
        val b = box.clamp(r)
        for (y in b.top until b.bottom) for (x in b.left until b.right) for (c in 0 until r.comps) r.set(x, y, c, colour[c])
    }

    /** True when [box] is plain paper: under 0.5 % of its pixels differ from [paper] by more than [tolerance]. */
    fun blank(r: Raster, box: Box, paper: IntArray, tolerance: Int = 48): Boolean {
        val b = box.clamp(r)
        if (b.empty) return false
        var off = 0
        val tol = if (r.bpc == 1) 0 else tolerance
        for (y in b.top until b.bottom) for (x in b.left until b.right) if (distance(r.pixel(x, y), paper) > tol) off++
        return off * 200 < (b.right - b.left) * (b.bottom - b.top)
    }

    // ---- JPEG quality ------------------------------------------------------------------------------------------------

    private val STD_LUMA = intArrayOf(
        16, 11, 10, 16, 24, 40, 51, 61, 12, 12, 14, 19, 26, 58, 60, 55, 14, 13, 16, 24, 40, 57, 69, 56, 14, 17, 22, 29, 51, 87, 80, 62,
        18, 22, 37, 56, 68, 109, 103, 77, 24, 35, 55, 64, 81, 104, 113, 92, 49, 64, 78, 87, 103, 121, 120, 101, 72, 92, 95, 98, 112, 100, 103, 99
    )

    /**
     * The quality (IJG scale, 1 to 100) [jpeg] was written at, from its first quantisation table against the standard
     * one; null when it has none. Re-encoding at this quality keeps the file about the size and look it had.
     */
    fun jpegQuality(jpeg: ByteArray): Int? {
        var i = 2
        while (i + 4 < jpeg.size) {
            if (jpeg[i].toInt() and 0xFF != 0xFF) return null
            val marker = jpeg[i + 1].toInt() and 0xFF
            val length = ((jpeg[i + 2].toInt() and 0xFF) shl 8) or (jpeg[i + 3].toInt() and 0xFF)
            if (marker == 0xDB) {
                val info = jpeg[i + 4].toInt() and 0xFF
                val wide = info shr 4 != 0
                var sum = 0L
                for (k in 0 until 64) {
                    val at = i + 5 + if (wide) k * 2 else k
                    if (at + (if (wide) 1 else 0) >= jpeg.size) return null
                    sum += if (wide) ((jpeg[at].toInt() and 0xFF) shl 8) or (jpeg[at + 1].toInt() and 0xFF) else jpeg[at].toInt() and 0xFF
                }
                val scale = sum * 100.0 / STD_LUMA.sum()
                val q = if (scale <= 100.0) (200.0 - scale) / 2.0 else 5000.0 / scale
                return q.roundToInt().coerceIn(1, 100)
            }
            if (marker == 0xDA) return null
            i += 2 + length
        }
        return null
    }

    // ---- fitting -----------------------------------------------------------------------------------------------------

    /** One line of a block on the page, in display points. */
    data class Slot(val left: Float, val right: Float, val baseline: Float, val top: Float, val bottom: Float) {
        val width: Float get() = right - left
    }

    /** The new text set in [lines] (slot and its words), at [scale] of its size; [fits] false: it could not be set. */
    data class Fit(val lines: List<Pair<Slot, String>>, val scale: Float, val fits: Boolean, val grown: Boolean = false)

    /**
     * Sets [paragraphs] into [slots] (the block's lines, top first): words wrap from line to line, a paragraph starts a
     * line. At full size first, then smaller in steps down to [MIN_SCALE]; then the same over [grown] (the lines made
     * longer, and more of them, over blank paper). [width] measures text at a scale.
     */
    fun fit(paragraphs: List<String>, slots: List<Slot>, grown: List<Slot>, width: (String, Float) -> Float): Fit {
        if (paragraphs.all { it.isBlank() }) return Fit(emptyList(), 1f, true)
        val scales = generateSequence(1f) { it - 0.05f }.takeWhile { it >= MIN_SCALE - 0.001f }.toList()
        for ((k, lines) in listOf(slots, grown).withIndex()) {
            if (k == 1 && grown == slots) break
            for (s in scales) pack(paragraphs, lines) { width(it, s) }?.let { return Fit(it, s, true, grown = k == 1) }
        }
        return Fit(emptyList(), MIN_SCALE, false)
    }

    private fun pack(paragraphs: List<String>, slots: List<Slot>, width: (String) -> Float): List<Pair<Slot, String>>? {
        val out = ArrayList<Pair<Slot, String>>()
        var at = 0
        for (para in paragraphs) {
            var line = ""
            for (word in para.split(' ').filter { it.isNotEmpty() }) {
                val slot = slots.getOrNull(at) ?: return null
                val next = if (line.isEmpty()) word else "$line $word"
                if (width(next) <= slot.width + 0.5f) { line = next; continue }
                if (line.isEmpty()) return null
                out += slot to line
                at++
                val following = slots.getOrNull(at) ?: return null
                if (width(word) > following.width + 0.5f) return null
                line = word
            }
            val slot = slots.getOrNull(at) ?: return null
            if (line.isNotEmpty()) out += slot to line
            at++
        }
        return out
    }

    // ---- the page ----------------------------------------------------------------------------------------------------

    /** The scan on a page: its image, its name in the page's resources, and the image's pixel grid to display points. */
    class Scan(val name: COSName, val image: PDImageXObject, private val toDisplay: FloatArray) {
        /** Display point of pixel corner ([px], [py]). */
        fun display(px: Float, py: Float) = (toDisplay[0] * px + toDisplay[1] * py + toDisplay[2]) to (toDisplay[3] * px + toDisplay[4] * py + toDisplay[5])

        /** Pixels covering display rectangle [d]. */
        fun pixels(d: DocRect): Box {
            val a = toDisplay
            val det = a[0] * a[4] - a[1] * a[3]
            if (abs(det) < 1e-9f) return Box(0, 0, 0, 0)
            fun inv(x: Float, y: Float): Pair<Float, Float> {
                val dx = x - a[2]; val dy = y - a[5]
                return ((a[4] * dx - a[1] * dy) / det) to ((-a[3] * dx + a[0] * dy) / det)
            }
            val pts = listOf(inv(d.left, d.top), inv(d.right, d.top), inv(d.left, d.bottom), inv(d.right, d.bottom))
            return Box(
                kotlin.math.floor(pts.minOf { it.first }).toInt(), kotlin.math.floor(pts.minOf { it.second }).toInt(),
                kotlin.math.ceil(pts.maxOf { it.first }).toInt(), kotlin.math.ceil(pts.maxOf { it.second }).toInt()
            )
        }

        /** True when the image stands as it is read: rows across the page, top row first, pixels square (within a tenth). */
        val upright: Boolean get() {
            val a = toDisplay
            return a[0] > 0f && a[4] > 0f && abs(a[1]) < 0.02f * a[0] && abs(a[3]) < 0.02f * a[4] && a[0] / a[4] in 0.9f..1.1f
        }

        /** The display rectangle the whole image covers. */
        val rect: DocRect get() {
            val w = image.width.toFloat(); val h = image.height.toFloat()
            val c = listOf(display(0f, 0f), display(w, 0f), display(0f, h), display(w, h))
            return DocRect(c.minOf { it.first }, c.minOf { it.second }, c.maxOf { it.first }, c.maxOf { it.second })
        }
    }

    private fun displayPoint(page: PDPage, x: Float, y: Float): Pair<Float, Float> {
        val box = page.cropBox
        val rx = x - box.lowerLeftX
        val ry = y - box.lowerLeftY
        return when (((page.rotation % 360) + 360) % 360) {
            90 -> ry to rx
            180 -> (box.width - rx) to ry
            270 -> (box.height - ry) to (box.width - rx)
            else -> rx to (box.height - ry)
        }
    }

    private fun pagePoint(page: PDPage, dx: Float, dy: Float): Pair<Float, Float> {
        val box = page.cropBox
        val (rx, ry) = when (((page.rotation % 360) + 360) % 360) {
            90 -> dy to dx
            180 -> (box.width - dx) to dy
            270 -> (box.width - dy) to (box.height - dx)
            else -> dx to (box.height - dy)
        }
        return (box.lowerLeftX + rx) to (box.lowerLeftY + ry)
    }

    /** The image drawn by the page's own content over [SCAN_COVER] of it (the largest), or null. */
    fun findScan(doc: PDDocument, pageIndex: Int): Scan? {
        val page = doc.getPage(pageIndex)
        val xobjects = page.resources?.cosObject?.getCOSDictionary(COSName.XOBJECT) ?: return null
        val found = ArrayList<Pair<PDImageXObject, Matrix>>()
        runCatching { ImageFinder(page, found).processPage(page) }
        val box = page.cropBox
        var best: Scan? = null
        var bestArea = 0f
        for ((image, m) in found) {
            val name = xobjects.keySet().firstOrNull { xobjects.getDictionaryObject(it) === image.cosObject } ?: continue
            val w = image.width.toFloat(); val h = image.height.toFloat()
            if (w < 1f || h < 1f) continue
            // Pixel (px, py), top row first, is the image's unit point (px / w, 1 - py / h).
            fun at(px: Float, py: Float): Pair<Float, Float> {
                val u = px / w; val v = 1f - py / h
                return displayPoint(page, m.scaleX * u + m.shearX * v + m.translateX, m.shearY * u + m.scaleY * v + m.translateY)
            }
            val o = at(0f, 0f); val ex = at(1f, 0f); val ey = at(0f, 1f)
            val scan = Scan(name, image, floatArrayOf(ex.first - o.first, ey.first - o.first, o.first, ex.second - o.second, ey.second - o.second, o.second))
            val r = scan.rect
            val area = r.width * r.height
            if (area >= box.width * box.height * SCAN_COVER && area > bestArea) { best = scan; bestArea = area }
        }
        return best
    }

    private class ImageFinder(page: PDPage, val out: MutableList<Pair<PDImageXObject, Matrix>>) : PDFGraphicsStreamEngine(page) {
        private var current = PointF(0f, 0f)
        override fun drawImage(pdImage: PDImage) {
            if (pdImage is PDImageXObject && !pdImage.isStencil) out += pdImage to graphicsState.currentTransformationMatrix.clone()
        }
        override fun appendRectangle(p0: PointF, p1: PointF, p2: PointF, p3: PointF) = Unit
        override fun clip(windingRule: Path.FillType) = Unit
        override fun moveTo(x: Float, y: Float) { current = PointF(x, y) }
        override fun lineTo(x: Float, y: Float) { current = PointF(x, y) }
        override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) { current = PointF(x3, y3) }
        override fun getCurrentPoint(): PointF = current
        override fun closePath() = Unit
        override fun endPath() = Unit
        override fun strokePath() = Unit
        override fun fillPath(windingRule: Path.FillType) = Unit
        override fun fillAndStrokePath(windingRule: Path.FillType) = Unit
        override fun shadingFill(shadingName: COSName?) = Unit
    }

    /** How the image is stored: JPEG (its bytes), or samples from its filters. */
    private class Read(val raster: Raster, val jpeg: ByteArray?, val palette: Boolean)

    private fun read(image: PDImageXObject, codec: Codec?): Read? {
        val stream = image.cosObject
        val filters = image.stream.filters.orEmpty()
        if (filters.any { it == COSName.JPX_DECODE || it == COSName.JBIG2_DECODE }) return null
        val space = runCatching { image.colorSpace }.getOrNull() ?: return null
        val comps = space.numberOfComponents
        val palette = space.name == "Indexed"
        if (filters.lastOrNull() == COSName.DCT_DECODE) {
            if (comps != 1 && comps != 3) return null
            val jpeg = image.stream.createInputStream(listOf(COSName.DCT_DECODE.name)).use { it.readBytes() }
            val raster = codec?.decodeJpeg(jpeg, comps) ?: return null
            if (raster.width != image.width || raster.height != image.height) return null
            return Read(raster, jpeg, false)
        }
        if (filters.any { it == COSName.DCT_DECODE }) return null
        val bpc = stream.getInt(COSName.BITS_PER_COMPONENT, if (filters.any { it == COSName.CCITTFAX_DECODE }) 1 else 8)
        if (bpc != 8 && !(bpc == 1 && comps == 1)) return null
        val data = stream.createInputStream().use { it.readBytes() }
        val raster = Raster(image.width, image.height, comps, bpc, ByteArray(((if (bpc == 8) image.width * comps else (image.width + 7) / 8)) * image.height))
        if (data.size < raster.data.size) return null
        data.copyInto(raster.data, 0, 0, raster.data.size)
        return Read(raster, null, palette)
    }

    private val KEPT = listOf(
        COSName.TYPE, COSName.SUBTYPE, COSName.WIDTH, COSName.HEIGHT, COSName.BITS_PER_COMPONENT, COSName.COLORSPACE, COSName.DECODE,
        COSName.SMASK, COSName.MASK, COSName.INTERPOLATE, COSName.INTENT
    )

    /** A new image stream for [old] holding [read]'s (changed) samples, in the same colour space, size and depth. */
    private fun write(doc: PDDocument, old: PDImageXObject, read: Read, codec: Codec?): COSStream? {
        val stream = doc.document.createCOSStream()
        for (key in KEPT) old.cosObject.getItem(key)?.let { stream.setItem(key, it) }
        val r = read.raster
        val jpeg = read.jpeg?.let { original -> codec?.encodeJpeg(r, (jpegQuality(original) ?: 85).coerceIn(60, 95)) }
        if (jpeg != null) {
            stream.createRawOutputStream().use { it.write(jpeg) }
            stream.setItem(COSName.FILTER, COSName.DCT_DECODE)
        } else {
            stream.createOutputStream(COSName.FLATE_DECODE).use { it.write(r.data) }
            stream.setInt(COSName.BITS_PER_COMPONENT, r.bpc)
        }
        return stream
    }

    // ---- saving -----------------------------------------------------------------------------------------------------

    data class Result(
        val edited: List<Int>,
        /** Blocks whose new text did not fit their lines, even smaller or over blank paper: left as they were. */
        val tooLong: List<Int>,
        /** Blocks that could not be changed (no scan found, an image kind that can't be read back, words not cut). */
        val failed: List<Int>,
        /** The text taken out, for the scrub of alternative texts. */
        val cutTexts: List<String>
    )

    /**
     * Saves [blocks] (the edited OCR blocks of page [pageIndex] in [doc]; [original] is the page as extracted, for where
     * each block was) as the class comment says. [rich] measures and draws the new words; [carried] is the family they
     * are drawn in unless the print they replace is serif ([DocScanStyle]): then the serif the app carries (Gelasio), or
     * the standard one when [carried] is a standard family. Bold and italic follow the print too.
     */
    fun patch(
        doc: PDDocument, pageIndex: Int, blocks: List<TextBlock>, original: DocPage?, rich: PdfTextEditor.RichFonts,
        options: DocSaver.Options, carried: PdfTextEditor.Family
    ): Result {
        val ids = blocks.map { it.id }
        val scan = runCatching { findScan(doc, pageIndex) }.getOrNull() ?: return Result(emptyList(), emptyList(), ids, emptyList())
        val read = runCatching { read(scan.image, options.scanCodec) }.getOrNull() ?: return Result(emptyList(), emptyList(), ids, emptyList())
        val r = read.raster
        val page = doc.getPage(pageIndex)
        val lines = runCatching { PdfTextEditor.lines(doc, pageIndex) }.getOrDefault(emptyList())
        val pageWidth = original?.width ?: displayPoint(page, page.cropBox.upperRightX, 0f).first

        class Work(val block: TextBlock, val runs: List<PdfTextEditor.LineRun>, val slots: List<Slot>, val fit: Fit, val style: RunStyle)
        val works = ArrayList<Work>()
        val tooLong = ArrayList<Int>()
        val failed = ArrayList<Int>()
        val taken = HashSet<PdfTextEditor.LineRun>()
        for (b in blocks) {
            val orig = original?.blocks?.firstOrNull { it.id == b.id } as? TextBlock
            if (orig == null) { failed += b.id; continue }
            val region = orig.region
            // Only the paragraphs that changed are retyped: those before and after them stay on the scan as they are.
            val (changedOld, changedNew) = changed(orig.paragraphs, b.paragraphs)
            if (changedOld.isEmpty() && changedNew.isEmpty()) continue
            if (changedOld.isEmpty()) { tooLong += b.id; continue }
            val from = changedOld.first().baseline.takeIf { !it.isNaN() } ?: changedOld.first().region.top
            val to = changedOld.last().lastBaseline.takeIf { !it.isNaN() } ?: changedOld.last().region.bottom
            val inBlock = lines.filter { it.baseline >= from - 0.5f && it.baseline <= to + 0.5f }.mapNotNull { line ->
                val runs = line.runs.filter { it.span.invisible && it !in taken && region.contains((it.left + it.right) / 2f, (it.top + it.bottom) / 2f, 1f) }
                if (runs.isEmpty()) null else line to runs
            }
            if (inBlock.isEmpty()) { failed += b.id; continue }
            val slots = inBlock.map { (line, runs) -> Slot(runs.minOf { it.left }, runs.maxOf { it.right }, line.baseline, runs.minOf { it.top }, runs.maxOf { it.bottom }) }
                .sortedBy { it.baseline }
            val first = inBlock.first().second.first().span
            // The ink of the scan, read before anything is painted.
            val firstBox = scan.pixels(DocRect(slots[0].left, slots[0].top, slots[0].right, slots[0].bottom))
            val paper0 = paperColour(r, firstBox, ring(firstBox), read.palette)
            val ink = inkColour(r, firstBox, paper0)?.let { rgbOf(scan.image, r, it) } ?: 0x000000
            // The print being replaced, read from its pixels: serif or sans, bold, italic; where it can't tell, as before.
            val look = if (read.palette || !scan.upright) null else runCatching {
                DocScanStyle.judge(inBlock.mapNotNull { (_, runs) ->
                    val letters = DocScanStyle.letters(runs.joinToString(" ") { it.text }) ?: return@mapNotNull null
                    val top = runs.minOf { it.top }; val bottom = runs.maxOf { it.bottom }
                    val pad = (bottom - top) * 0.2f
                    val box = scan.pixels(DocRect(runs.minOf { it.left } - pad, top - pad, runs.maxOf { it.right } + pad, bottom + pad)).clamp(r)
                    if (box.empty) return@mapNotNull null
                    val paper = paperColour(r, box, ring(box))
                    DocScanStyle.measure(r, box, paper, inkColour(r, box, paper) ?: return@mapNotNull null, letters)
                })
            }.getOrNull()
            val family = if (look?.face != DocScanStyle.Face.SERIF) carried
            else if (carried.carried) PdfTextEditor.Family.GELASIO else PdfTextEditor.Family.SERIF
            val style = RunStyle("", family, first.fontSize.coerceIn(4f, 72f), look?.bold ?: first.bold, look?.italic ?: first.italic, ink)
            val paragraphs = changedNew.map { it.text }
            paragraphs.forEach { if (it.isNotBlank()) rich.prepare(pageIndex, style, it) }
            val measure = rich.measure(pageIndex)
            // Longer lines and more of them, over paper only.
            val step = if (slots.size > 1) (slots.last().baseline - slots.first().baseline) / (slots.size - 1) else (slots[0].bottom - slots[0].top) * 1.2f
            val limit = minOf(scan.rect.right, pageWidth) - 18f
            val right = maxOf(slots.maxOf { it.right }, minOf(limit, region.right + region.width * 0.25f))
            fun blankAt(d: DocRect): Boolean {
                val px = scan.pixels(d).clamp(r)
                if (px.empty) return false
                return blank(r, px, paperColour(r, px, ring(px), read.palette)) && lines.none { l -> l.runs.none { it in inBlock.flatMap { p -> p.second } } && DocRect(l.left, l.top, l.right, l.bottom).intersects(d) }
            }
            val longer = slots.map { s -> if (right > s.right + 1f && blankAt(DocRect(s.right + 1f, s.top, right, s.bottom))) s.copy(right = right) else s }
            val more = ArrayList<Slot>()
            var last = longer.last()
            repeat(EXTRA_LINES) {
                val next = Slot(slots.minOf { it.left }, longer.maxOf { it.right }, last.baseline + step, last.top + step, last.bottom + step)
                if (next.bottom > scan.rect.bottom - 18f || !blankAt(DocRect(next.left, next.top, next.right, next.bottom))) return@repeat
                more += next; last = next
            }
            val fit = fit(paragraphs, slots, longer + more) { text, s -> measure.width(text, style.copy(size = style.size * s)) }
            if (!fit.fits) { tooLong += b.id; continue }
            works += Work(b, inBlock.flatMap { it.second }, slots, fit, style)
            taken += inBlock.flatMap { it.second }
        }
        if (works.isEmpty()) return Result(emptyList(), tooLong, failed, emptyList())

        val cutRuns = works.flatMap { it.runs }.toSet()
        // 1. The old ink painted out with the paper around each line and the image made again (put in once the words are cut).
        for (w in works) for (s in w.slots) {
            val padY = ((s.bottom - s.top) * 0.2f)
            val padX = (s.bottom - s.top) * 0.3f
            val others = lines.filter { l -> l.runs.none { it in cutRuns } }.map { DocRect(it.left, it.top, it.right, it.bottom) }
            var area = DocRect(s.left - padX, s.top - padY, s.right + padX, s.bottom + padY)
            if (others.any { it.intersects(area) }) area = DocRect(s.left - padX, s.top, s.right + padX, s.bottom)
            val box = scan.pixels(area).clamp(r)
            if (box.empty) continue
            paint(r, box, paperColour(r, box, ring(box), read.palette))
        }
        val stream = write(doc, scan.image, read, options.scanCodec) ?: return Result(emptyList(), tooLong, failed + works.map { it.block.id }, emptyList())

        // 2. The hidden words out of the content; those of other blocks that share a show-text instruction are written back.
        if (!cutHidden(doc, HiddenCut(pageIndex, lines, cutRuns), options.unicodeFont)) return Result(emptyList(), tooLong, failed + works.map { it.block.id }, emptyList())
        page.resources.cosObject.getCOSDictionary(COSName.XOBJECT).setItem(scan.name, stream)

        // 3. The new words, visible, where the old lines were.
        val edits = ArrayList<Edit>()
        for (w in works) for ((slot, text) in w.fit.lines) {
            val style = w.style.copy(size = w.style.size * w.fit.scale)
            edits += if (rich.shaped(pageIndex, style, text)) Edit(
                pageIndex, PdfTextEditor.NEW, text, family = style.family, bold = style.bold, italic = style.italic, size = style.size,
                colour = style.colour, x = slot.left, y = slot.baseline, pushBelow = false
            ) else Edit(
                pageIndex, PdfTextEditor.NEW, text, bold = style.bold, italic = style.italic, size = style.size, colour = style.colour,
                x = slot.left, y = slot.baseline, runs = listOf(StyledRange(0, text.length, style)), pushBelow = false
            )
        }
        if (edits.isNotEmpty()) PdfTextEditor.apply(doc, edits, options.unicodeFont, options.shaper, options.fonts, null, emptyList(), rich)
        return Result(works.map { it.block.id }, tooLong, failed, works.flatMap { w -> w.runs.map { it.text } })
    }

    /**
     * Hidden words to be cut out of a page: [runs] of its [lines]. [edit] cuts them; [keep], the other words that share
     * a show-text instruction with them (each with its baseline), are then to be written back ([writeHidden]).
     */
    class HiddenCut(page: Int, lines: List<PdfTextEditor.TextLine>, val runs: Set<PdfTextEditor.LineRun>) {
        private val spans = runs.map { it.span.index }.distinct().sorted()
        val keep = lines.flatMap { it.runs.map { r -> r to it.baseline } }.filter { (run, _) -> run.span.index in spans && run !in runs }
        val edit = Edit(page, spans.first(), "", bold = false, italic = false, size = 10f, pushBelow = false, joined = spans, cutHidden = true)
    }

    /** Cuts [cut] out of [doc] and writes back the words it keeps; false when the words could not be cut. */
    fun cutHidden(doc: PDDocument, cut: HiddenCut, unicodeFont: (PDDocument) -> PDFont?): Boolean {
        val outcome = PdfTextEditor.apply(doc, listOf(cut.edit), unicodeFont, null, null, null)
        if (outcome.coveredEdits.isNotEmpty() || outcome.applied == 0) return false
        if (cut.keep.isNotEmpty()) runCatching { writeHidden(doc, doc.getPage(cut.edit.page), cut.keep, unicodeFont) }
        return true
    }

    /** The paragraphs of [old] that changed into those of [new]: what is between their common start and common end. */
    fun changed(old: List<DocParagraph>, new: List<DocParagraph>): Pair<List<DocParagraph>, List<DocParagraph>> {
        var start = 0
        while (start < old.size && start < new.size && old[start] == new[start]) start++
        var end = 0
        while (end < old.size - start && end < new.size - start && old[old.size - 1 - end] == new[new.size - 1 - end]) end++
        return old.subList(start, old.size - end) to new.subList(start, new.size - end)
    }

    private fun ring(b: Box) = max(4, (b.bottom - b.top) / 2)

    /** [sample] (in the image's own colour space) as 0xRRGGBB for drawing text; black where it can't tell. */
    private fun rgbOf(image: PDImageXObject, r: Raster, sample: IntArray): Int {
        if (r.bpc == 1 || runCatching { image.colorSpace }.getOrNull()?.name == "Indexed") return 0
        val decode = image.cosObject.getDictionaryObject(COSName.DECODE) as? COSArray
        val inverted = decode != null && decode.size() >= 2 && (decode.toFloatArray()[0] > decode.toFloatArray()[1])
        fun v(c: Int) = if (inverted) 255 - sample[c] else sample[c]
        val rgb = if (r.comps == 3) (v(0) shl 16) or (v(1) shl 8) or v(2) else (v(0) shl 16) or (v(0) shl 8) or v(0)
        // A light "ink" means the sample missed the letters: black reads better than a guess.
        val lum = (((rgb shr 16) and 0xFF) * 299 + ((rgb shr 8) and 0xFF) * 587 + (rgb and 0xFF) * 114) / 1000
        return if (lum > 150) 0 else rgb
    }

    /** Words of other blocks cut with a shared show-text instruction: written back hidden, stretched to where they were. */
    fun writeHidden(doc: PDDocument, page: PDPage, runs: List<Pair<PdfTextEditor.LineRun, Float>>, unicodeFont: (PDDocument) -> PDFont?) {
        var unicode: PDFont? = null
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
            cs.beginText()
            cs.setRenderingMode(RenderingMode.NEITHER)
            for ((run, baseline) in runs) {
                val text = run.text.trim()
                if (text.isEmpty()) continue
                val font: PDFont = if (runCatching { PDType1Font.HELVETICA.encode(text) }.isSuccess) PDType1Font.HELVETICA
                else (unicode ?: runCatching { unicodeFont(doc) }.getOrNull()?.also { unicode = it }) ?: continue
                val size = run.span.fontSize.coerceIn(1f, 200f)
                val natural = runCatching { font.getStringWidth(text) / 1000f * size }.getOrNull()?.takeIf { it > 0f } ?: continue
                val (ox, oy) = pagePoint(page, run.left, baseline)
                val (ax, ay) = pagePoint(page, run.left + 1f, baseline)
                val (bx, by) = pagePoint(page, run.left, baseline - 1f)
                val stretch = ((run.right - run.left) / natural).coerceIn(0.2f, 5f)
                cs.setFont(font, size)
                cs.setTextMatrix(Matrix((ax - ox) * stretch, (ay - oy) * stretch, bx - ox, by - oy, ox, oy))
                cs.showText(text)
            }
            cs.endText()
        }
    }
}
