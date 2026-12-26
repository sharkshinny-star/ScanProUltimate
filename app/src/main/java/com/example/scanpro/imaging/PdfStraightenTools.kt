package com.example.scanpro.imaging

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.userRequire
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.withContext

/**
 * Straighten pages (N9): measures how far each scanned page is tilted and turns it straight.
 *
 * The tilt is found with a projection profile: the bottom edges of the dark marks (where the ink meets the paper
 * below it, which on a page of text is mostly the baselines) are projected sideways at a range of angles, and the
 * angle at which they pile up into the sharpest lines is the tilt. Only edges count, so a black scan border or a
 * photo adds a single line, not a block. The measuring works on plain luminance values, so tests can build pages
 * without rendering; the screen renders pages through an injected renderer.
 *
 * Saving is lossless: the page's own content is wrapped in a rotation (`q … cm … Q`) about the centre of its crop
 * box, so a scan is not re-compressed and any invisible OCR text turns with the picture. The page size is unchanged,
 * so the corners of a turned scan are cut by a few points and blank wedges appear on the other sides.
 */
object PdfStraightenTools {
    /** Largest tilt looked for, in degrees either way. */
    const val MAX_ANGLE = 15f
    /** Pages tilted by more than this (degrees) are straightened by default. */
    const val DEFAULT_THRESHOLD = 0.3f
    /** A page with more visible text characters than this has vector text, which is already straight. */
    const val TEXT_CHARS_LIMIT = 40
    /** The width pages are rendered at for measuring. */
    const val MEASURE_WIDTH = 1000
    /** Fewer edge points than this and the page has too little on it to measure. */
    private const val MIN_POINTS = 300
    private const val MAX_POINTS = 80_000

    /** What was found on page [page]: [angle] in degrees (positive when lines fall to the right), null when not measured. */
    data class PageSkew(val page: Int, val angle: Float?, val hasText: Boolean)

    // ------------------------------------------------------------------ measuring

    /** The tilt of [bitmap] in degrees, positive when its lines fall to the right; null when there is too little to measure. */
    fun estimateSkew(bitmap: Bitmap): Float? {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 8 || h < 8) return null
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val luma = IntArray(w * h) { i ->
            val p = pixels[i]
            val a = (p ushr 24) and 0xFF
            val l = (((p shr 16) and 0xFF) * 77 + ((p shr 8) and 0xFF) * 150 + (p and 0xFF) * 29) shr 8
            // Transparent pixels are paper.
            (l * a + 255 * (255 - a)) / 255
        }
        return estimateSkew(luma, w, h)
    }

    /**
     * The tilt of a page given as [luma] (0 black .. 255 white, row by row, [width] x [height]) in degrees,
     * positive when its lines fall to the right (clockwise as seen); null when there is too little ink to measure.
     */
    fun estimateSkew(luma: IntArray, width: Int, height: Int): Float? {
        require(luma.size >= width * height)
        val threshold = otsu(luma, width * height)
        // A page of one tone (blank) has no edges, and too few edge points below means nothing to measure.
        // Leave out a thin border, where scanner edges and shadows are.
        val mx = width / 50
        val my = height / 50
        // Two passes: count the edge points, then keep an even spread of at most MAX_POINTS of them.
        fun isEdge(x: Int, y: Int) = luma[y * width + x] < threshold && luma[(y + 1) * width + x] >= threshold
        var total = 0
        for (y in my until height - my - 1) for (x in mx until width - mx) if (isEdge(x, y)) total++
        if (total < MIN_POINTS) return null
        val stride = (total + MAX_POINTS - 1) / MAX_POINTS
        val xs = IntArray(total / stride + 1)
        val ys = IntArray(xs.size)
        var count = 0
        var seen = 0
        for (y in my until height - my - 1) for (x in mx until width - mx) {
            if (!isEdge(x, y)) continue
            if (seen++ % stride == 0 && count < xs.size) { xs[count] = x; ys[count] = y; count++ }
        }
        if (count < MIN_POINTS) return null
        val diag = width + height
        val bins = IntArray(2 * diag + 4)
        fun score(deg: Double): Long {
            val r = Math.toRadians(deg)
            val s = sin(r)
            val c = cos(r)
            bins.fill(0)
            for (i in 0 until count) {
                val p = (ys[i] * c - xs[i] * s).roundToInt() + diag
                bins[p.coerceIn(0, bins.size - 1)]++
            }
            var sum = 0L
            for (b in bins) sum += b.toLong() * b
            return sum
        }
        // Coarse search, then a finer one around the best coarse angle.
        var best = 0.0
        var bestScore = Long.MIN_VALUE
        var a = -MAX_ANGLE.toDouble()
        while (a <= MAX_ANGLE + 1e-6) {
            val s = score(a)
            if (s > bestScore || (s == bestScore && abs(a) < abs(best))) { bestScore = s; best = a }
            a += 0.5
        }
        val centre = best
        var step = -0.5
        while (step <= 0.5 + 1e-6) {
            val cand = centre + step
            if (abs(cand) <= MAX_ANGLE) {
                val s = score(cand)
                if (s > bestScore || (s == bestScore && abs(cand) < abs(best))) { bestScore = s; best = cand }
            }
            step += 0.05
        }
        return ((best * 100.0).roundToInt() / 100.0).toFloat()
    }

    /** The grey level that best splits [luma] into ink and paper (Otsu's method). */
    internal fun otsu(luma: IntArray, n: Int): Int {
        val hist = IntArray(256)
        for (i in 0 until n) hist[luma[i].coerceIn(0, 255)]++
        var sumAll = 0.0
        for (i in 0..255) sumAll += i.toDouble() * hist[i]
        var sumB = 0.0
        var wB = 0
        var best = 0.0
        var threshold = 128
        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0) continue
            val wF = n - wB
            if (wF == 0) break
            sumB += t.toDouble() * hist[t]
            val mB = sumB / wB
            val mF = (sumAll - sumB) / wF
            val between = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (between > best) { best = between; threshold = t + 1 }
        }
        return threshold
    }

    // ------------------------------------------------------------------ pages with text

    /** For each page of [doc], whether it has vector text (visible characters) and so is already straight. */
    internal fun pagesWithText(doc: PDDocument): List<Boolean> = (0 until doc.numberOfPages).map { visibleChars(doc, it) > TEXT_CHARS_LIMIT }

    /** Reads [uri] and says, for each page, whether it has vector text. */
    suspend fun pagesWithText(context: Context, uri: Uri): List<Boolean> = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "straighten_scan_${UUID.randomUUID()}.pdf")
        try {
            PdfToolsEngine.openPdf(temp).use { pagesWithText(it) }
        } finally {
            temp.delete()
        }
    }

    /** Visible (not invisible OCR) text characters on page [index]; stops counting past the limit. */
    private fun visibleChars(doc: PDDocument, index: Int): Int {
        var visible = 0
        val stripper = object : PDFTextStripper() {
            override fun processTextPosition(text: TextPosition) {
                if (visible > TEXT_CHARS_LIMIT) return
                val mode = graphicsState.textState.renderingMode
                if (mode != RenderingMode.NEITHER && text.unicode?.isNotBlank() == true) visible++
            }
        }
        stripper.startPage = index + 1
        stripper.endPage = index + 1
        runCatching { stripper.getText(doc) }
        return visible
    }

    // ------------------------------------------------------------------ writing

    /**
     * Turns page [index] of [doc] by -[angle] degrees as seen (so a page tilted [angle] comes out straight), about the
     * centre of its crop box, by wrapping its content in `q <rotation> cm <clip> … Q`. The clip is the old page's edge,
     * turned with it: what a crop hid must not come into view in the corner wedges. An
     * unmatched q or Q in the page's own content does not end the turn early.
     */
    internal fun straightenPage(doc: PDDocument, index: Int, angle: Float) {
        val page = doc.getPage(index)
        val box = page.cropBox
        val cx = box.lowerLeftX + box.width / 2.0
        val cy = box.lowerLeftY + box.height / 2.0
        // Clockwise as seen is clockwise in the page's own coordinates too (/Rotate only turns the whole page), and
        // user space runs upwards, so undoing a clockwise tilt is an anticlockwise (positive) turn.
        val r = Math.toRadians(angle.toDouble())
        val c = cos(r)
        val s = sin(r)
        val e = cx - (c * cx - s * cy)
        val f = cy - (s * cx + c * cy)
        fun n(v: Double) = String.format(Locale.US, "%.6f", v)
        val edge = listOf(box.lowerLeftX, box.lowerLeftY, box.width, box.height).joinToString(" ") { n(it.toDouble()) }
        val (unopened, open) = PdfPageFit.stackBalanceOrNone(page)
        val before = stream(doc, "q ${n(c)} ${n(s)} ${n(-s)} ${n(c)} ${n(e)} ${n(f)} cm\n$edge re W n\n" + "q\n".repeat(unopened))
        val after = stream(doc, "\n" + "Q\n".repeat(open + 1))
        val contents = page.cosObject.getDictionaryObject(COSName.CONTENTS)
        val array = COSArray()
        array.add(before)
        when (contents) {
            is COSArray -> for (i in 0 until contents.size()) array.add(contents.get(i))
            is COSStream -> array.add(page.cosObject.getItem(COSName.CONTENTS))
            else -> Unit
        }
        array.add(after)
        page.cosObject.setItem(COSName.CONTENTS, array)
    }

    private fun stream(doc: PDDocument, text: String): COSStream {
        val stream = doc.document.createCOSStream()
        stream.createOutputStream().use { it.write(text.toByteArray(Charsets.US_ASCII)) }
        return stream
    }

    /** Straightens the pages in [angles] (page index to measured tilt); returns how many were turned. */
    internal fun straighten(doc: PDDocument, angles: Map<Int, Float>): Int {
        var done = 0
        for ((index, angle) in angles) {
            if (index !in 0 until doc.numberOfPages || abs(angle) < 0.01f || abs(angle) > MAX_ANGLE) continue
            straightenPage(doc, index, angle)
            done++
        }
        return done
    }

    /** Writes a copy of the PDF at [uri] with the pages in [angles] straightened. */
    suspend fun straightenPdf(
        context: Context,
        uri: Uri,
        angles: Map<Int, Float>,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        userRequire(angles.isNotEmpty(), R.string.straighten_err_none)
        outputFile.parentFile?.mkdirs()
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "straighten_in_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = temp.length()
            val (pages, done) = PdfToolsEngine.loadPdf(temp).use { doc ->
                userRequire(doc.numberOfPages > 0, R.string.tools_err_no_pages)
                onProgress(1, 2, AppStrings.get(R.string.straighten_progress))
                val done = straighten(doc, angles)
                onProgress(2, 2, AppStrings.get(R.string.straighten_progress))
                outputFile.deleteIfFails { doc.save(outputFile) }
                doc.numberOfPages to done
            }
            PdfToolResult(
                outputFile = outputFile,
                pageCount = pages,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = AppStrings.plural(R.plurals.straighten_done, done, done)
            )
        } finally {
            temp.delete()
        }
    }

    /** Whether [skew] is straightened when the user has not chosen: measured, no vector text, tilted over [threshold]. */
    fun straightenByDefault(skew: PageSkew, threshold: Float = DEFAULT_THRESHOLD): Boolean =
        !skew.hasText && skew.angle != null && abs(skew.angle) > threshold
}
