package com.example.scanpro.feature.tools.sign

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import com.example.scanpro.imaging.BlankAreaFinder
import com.example.scanpro.imaging.PdfFillScanTools
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.PdfTextLayerMath
import com.example.scanpro.imaging.PdfToolsEngine
import com.example.scanpro.imaging.SignGeometry
import com.example.scanpro.imaging.SignPlacement
import com.example.scanpro.imaging.SignSpots
import com.example.scanpro.imaging.StampGesture
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException

/**
 * The sizes, pictures and page facts every signature stamp shares (Edit PDF's Sign mode, which the Sign PDF tool opens
 * since E7): how wide a stamp starts and may grow, the picture of a typed stamp, keeping a stamp whole on its page, the
 * look of the PDF's own text for Match PDF, and what is on a page (words, ink, lines) for E23.
 */
internal object SignStamps {
    const val MIN_WIDTH = 0.05f
    const val MAX_WIDTH = 0.9f
    const val SIGNATURE_WIDTH = 0.35f
    const val TEXT_WIDTH = 0.3f
    private const val TEXT_SIZE = SignGeometry.TEXT_STAMP_SIZE
    private const val TEXT_PADDING = 16

    /** [text] drawn on a transparent picture in [colorArgb] and [tf]: a typed signature, a date or initials stamp. */
    fun textStampBitmap(text: String, colorArgb: Int, tf: Typeface?): Bitmap {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorArgb
            textSize = TEXT_SIZE
            typeface = tf ?: Typeface.DEFAULT
        }
        val metrics = paint.fontMetrics
        val width = ceil(paint.measureText(text)).toInt() + TEXT_PADDING * 2
        val height = ceil(metrics.descent - metrics.ascent).toInt() + TEXT_PADDING * 2
        val bitmap = createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1))
        Canvas(bitmap).drawText(text, TEXT_PADDING.toFloat(), TEXT_PADDING - metrics.ascent, paint)
        return bitmap
    }

    /**
     * [p] kept whole on its page (B09): no wider than the page and no taller than it for a stamp shaped [stampAspect]
     * (height / width) on a page shaped [pageAspect], and its centre far enough in that no edge hangs off.
     */
    fun fitStamp(p: SignPlacement, stampAspect: Float, pageAspect: Float): SignPlacement {
        if (stampAspect <= 0f || pageAspect <= 0f) return p
        val width = p.widthFraction.coerceIn(MIN_WIDTH, minOf(MAX_WIDTH, pageAspect / stampAspect).coerceAtLeast(MIN_WIDTH))
        val halfW = width / 2f
        val halfH = width * stampAspect / pageAspect / 2f
        return p.copy(
            widthFraction = width,
            centerX = p.centerX.coerceIn(halfW.coerceAtMost(0.5f), (1f - halfW).coerceAtLeast(0.5f)),
            centerY = p.centerY.coerceIn(halfH.coerceAtMost(0.5f), (1f - halfH).coerceAtLeast(0.5f))
        )
    }

    /** [degrees] snapped to -180, -90, 0, 90 or 180 when within a few degrees of one, otherwise unchanged. */
    fun snapRotation(degrees: Float): Float =
        floatArrayOf(-180f, -90f, 0f, 90f, 180f).firstOrNull { abs(degrees - it) <= StampGesture.SNAP_DEGREES } ?: degrees

    /**
     * The look of the PDF's own text nearest ([x], [y]) on [page] of [file]: a screen font of its family and its weight,
     * so the Match PDF preview looks roughly like what is saved. Plain sans when the page has no text or cannot be read.
     */
    fun matchedLook(file: File, page: Int, x: Float = 0.5f, y: Float = 0.8f): Pair<Typeface, Boolean> = try {
        PdfToolsEngine.loadPdf(file).use { doc ->
            val index = page.coerceIn(0, doc.numberOfPages - 1)
            val p = doc.getPage(index)
            val (w, h) = PdfTextLayerMath.shownSize(p.cropBox.width, p.cropBox.height, p.rotation)
            val near = PdfTextEditor.spans(doc, index).filter { !it.invisible }
                .minByOrNull { val dx = (it.left + it.right) / 2f - x * w; val dy = (it.top + it.bottom) / 2f - y * h; dx * dx + dy * dy }
                ?: return@use Typeface.DEFAULT to false
            val face = when (PdfTextEditor.familyOfName(near.fontName)) {
                PdfTextEditor.Family.SERIF -> Typeface.SERIF
                PdfTextEditor.Family.MONO -> Typeface.MONOSPACE
                else -> Typeface.DEFAULT
            }
            Typeface.create(face, if (near.bold) Typeface.BOLD else Typeface.NORMAL) to near.bold
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        Typeface.DEFAULT to false
    }

    /** What is on one page for E23: its words (OCR layer included) and the lines and ink seen on its picture. */
    class PageFacts(val words: List<SignSpots.Word>, val lines: List<BlankAreaFinder.Area>, val ink: BooleanArray?) {
        val wordAreas: List<BlankAreaFinder.Area> get() = words.map { it.area }
        val spots: List<SignSpots.Spot> by lazy { SignSpots.suggest(words, lines) }

        companion object {
            val EMPTY = PageFacts(emptyList(), emptyList(), null)
        }
    }

    /** The words on [page] of [file] as shares of the page, the invisible OCR layer included; empty when unreadable. */
    fun pageWords(file: File?, page: Int): List<SignSpots.Word> = if (file == null) emptyList() else try {
        PdfToolsEngine.loadPdf(file).use { doc ->
            if (page !in 0 until doc.numberOfPages) return@use emptyList()
            val p = doc.getPage(page)
            val (w, h) = PdfTextLayerMath.shownSize(p.cropBox.width, p.cropBox.height, p.rotation)
            if (w <= 0f || h <= 0f) return@use emptyList()
            PdfTextEditor.spans(doc, page).filter { it.text.isNotBlank() }.map {
                SignSpots.Word(it.text, BlankAreaFinder.Area(it.left / w, it.top / h, it.right / w, it.bottom / h))
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        emptyList()
    }

    /**
     * The facts of a page: [words] from the text index, and from its [picture] the lines to write on (the Fill-scan
     * field finder) and the ink grid with those lines taken out, so a signature on its line does not count as over ink.
     */
    fun pageFacts(words: List<SignSpots.Word>, picture: Bitmap?): PageFacts {
        if (picture == null || picture.width <= 0 || picture.height <= 0) return PageFacts(words, emptyList(), null)
        val small = if (picture.width > FACT_WIDTH) {
            Bitmap.createScaledBitmap(picture, FACT_WIDTH, (picture.height * FACT_WIDTH / picture.width).coerceAtLeast(1), true)
        } else picture
        try {
            val lines = runCatching { PdfFillScanTools.detectFields(small) }.getOrDefault(emptyList())
                .filter { it.kind == PdfFillScanTools.FieldKind.LINE }
                .map { BlankAreaFinder.Area(it.left, it.top, it.right, it.bottom) }
            val pixels = IntArray(small.width * small.height)
            small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
            val ink = BlankAreaFinder.inkCells(BlankAreaFinder.luma(pixels), small.width, small.height)
            val g = BlankAreaFinder.GRID
            for (line in lines) {
                val r = (line.bottom * g).toInt().coerceIn(0, g - 1)
                for (row in (r - 1).coerceAtLeast(0)..(r + 1).coerceAtMost(g - 1)) {
                    for (c in (line.left * g).toInt().coerceIn(0, g - 1)..(line.right * g).toInt().coerceIn(0, g - 1)) ink[row * g + c] = false
                }
            }
            return PageFacts(words, lines, ink)
        } finally {
            if (small !== picture) small.recycle()
        }
    }

    private const val FACT_WIDTH = 600
}
