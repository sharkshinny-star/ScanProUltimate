package com.example.scanpro.imaging

import com.example.scanpro.core.concurrent.BackgroundWork
import android.content.Context
import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.userRequire
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * One signature (or text stamp) to put on a page. Positions are fractions of the page as it is shown, as
 * PdfRenderer draws it (origin top-left, y down): [centerX] and [centerY] are the middle of the stamp, [widthFraction]
 * its width as a fraction of the shown page width (its height follows the picture's own proportions), and
 * [rotationDegrees] turns it clockwise about its middle.
 */
data class SignPlacement(
    val pageIndex: Int,
    val imageFile: File,
    val centerX: Float,
    val centerY: Float,
    val widthFraction: Float,
    val rotationDegrees: Float = 0f,
    /**
     * Set for text written in the PDF's own font ("Match PDF"): the words, their colour (ARGB) and weight. The
     * picture in [imageFile] is then only the screen preview and the fallback, and the saved copy gets real text.
     */
    val text: String? = null,
    val textArgb: Int = 0xFF111111.toInt(),
    val textBold: Boolean = false
)

/** A copy of the picked PDF in app cache, with any password or restriction removed so it can be rendered and stamped. */
class SignWorkingCopy(val file: File, val wasProtected: Boolean)

/** Pure geometry for stamping: from the shown page to PDF user space. */
internal object SignGeometry {
    /** Text size, in pixels, a text stamp's picture is drawn at: its width in the picture says how big the real text is. */
    const val TEXT_STAMP_SIZE = 96f

    /**
     * The six numbers of the `cm` matrix (a, b, c, d, e, f) that draws a 1 x 1 image so it lands where a [SignPlacement]
     * says on a page with the given [pageRotation] and crop box ([x0], [y0], [boxWidth], [boxHeight]) in user space.
     * [imageAspect] is the picture's height divided by its width.
     */
    fun imageMatrix(
        centerX: Float,
        centerY: Float,
        widthFraction: Float,
        rotationDegrees: Float,
        imageAspect: Float,
        pageRotation: Int,
        x0: Float,
        y0: Float,
        boxWidth: Float,
        boxHeight: Float
    ): FloatArray {
        val shown = PdfTextLayerMath.shownSize(boxWidth, boxHeight, pageRotation)
        val shownWidth = shown.first
        val shownHeight = shown.second
        val width = widthFraction * shownWidth
        val height = width * imageAspect
        val angle = Math.toRadians(rotationDegrees.toDouble())
        val cosA = cos(angle).toFloat()
        val sinA = sin(angle).toFloat()

        // A point of the picture: s across (0..1) and t up (0..1), as PDF draws an image, mapped to user space.
        fun point(s: Float, t: Float): PagePoint {
            val localX = (s - 0.5f) * width
            val localY = -(t - 0.5f) * height
            val shownX = centerX * shownWidth + localX * cosA - localY * sinA
            val shownY = centerY * shownHeight + localX * sinA + localY * cosA
            return PdfTextLayerMath.toPageSpace(shownX / shownWidth, shownY / shownHeight, pageRotation, x0, y0, boxWidth, boxHeight)
        }

        val origin = point(0f, 0f)
        val right = point(1f, 0f)
        val up = point(0f, 1f)
        return floatArrayOf(right.x - origin.x, right.y - origin.y, up.x - origin.x, up.y - origin.y, origin.x, origin.y)
    }
}

/** Sign PDF: stamps signature pictures and text pictures onto pages of a copy of a PDF. The original is never touched. */
object SignPdfEngine {
    /**
     * True when [file] (an unlocked working copy) carries a digital signature (F215). Stamping a picture of a
     * signature rewrites the file, which makes such a signature invalid in the saved copy, so the screen says so first.
     * False when the file cannot be read: the tool then fails later with its own message.
     */
    fun hasDigitalSignature(file: File): Boolean =
        runCatching { PdfToolsEngine.openPdf(file).use { it.signatureDictionaries.isNotEmpty() } }.getOrDefault(false)

    /**
     * Copies [uri] into app cache for editing. Returns null when the file needs a password and none was given; a wrong
     * one throws InvalidPasswordException. Protected files (password or restrictions) are written out unprotected,
     * which is why the signed copy is unprotected too; the screen says so.
     */
    suspend fun prepare(context: Context, uri: Uri, password: String?): SignWorkingCopy? = withContext(BackgroundWork.tools) {
        val copy = PdfToolsEngine.copyUriToTemp(context, uri, "sign_src_${UUID.randomUUID()}.pdf")
        try {
            val protection = PdfSecurity.protection(copy)
            if (protection == PdfProtection.NONE) {
                SignWorkingCopy(copy, wasProtected = false)
            } else if (protection == PdfProtection.PASSWORD_REQUIRED && password == null) {
                copy.delete()
                null
            } else {
                val unlocked = File(context.cacheDir, "sign_work_${UUID.randomUUID()}.pdf")
                try {
                    PdfSecurity.unlock(copy, unlocked, password.orEmpty())
                } catch (error: Throwable) {
                    unlocked.delete()
                    throw error
                }
                copy.delete()
                SignWorkingCopy(unlocked, wasProtected = true)
            }
        } catch (error: Throwable) {
            copy.delete()
            throw error
        }
    }

    /** Writes [source] with every placement stamped on to [output] and returns the usual tool result. */
    suspend fun stamp(
        source: File,
        placements: List<SignPlacement>,
        output: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        /** With it, Match PDF text can use the phone's wider fonts and shaping; without, only the standard fonts. */
        context: Context? = null
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        userRequire(placements.isNotEmpty(), R.string.sign_err_nothing_placed)
        output.parentFile?.mkdirs()
        val originalSize = source.length()
        var pageCount = 0
        try {
            PdfToolsEngine.loadPdf(source).use { document ->
                pageCount = document.numberOfPages
                val images = HashMap<String, PDImageXObject>()
                val byPage = placements.groupBy { it.pageIndex }
                var done = 0
                for (pageIndex in byPage.keys.sorted()) {
                    ensureActive()
                    userRequire(pageIndex in 0 until pageCount, R.string.sign_err_page_missing)
                    done += 1
                    onProgress(done, byPage.size, "")
                    val page = document.getPage(pageIndex)
                    val box = page.cropBox
                    // Appended after the page's own content, with its graphics state reset so nothing it left behind
                    // (a scale, a clip) moves or hides the stamp.
                    val written = byPage.getValue(pageIndex).filter { writeMatchedText(document, pageIndex, it, context) }
                    PDPageContentStream(document, page, PDPageContentStream.AppendMode.APPEND, true, true).use { stream ->
                        for (placement in byPage.getValue(pageIndex)) {
                            if (written.any { it === placement }) continue
                            val key = placement.imageFile.absolutePath
                            val image = images.getOrPut(key) { loadImage(document, placement.imageFile) }
                            val m = SignGeometry.imageMatrix(
                                placement.centerX, placement.centerY, placement.widthFraction, placement.rotationDegrees,
                                image.height.toFloat() / image.width.toFloat(),
                                page.rotation, box.lowerLeftX, box.lowerLeftY, box.width, box.height
                            )
                            stream.drawImage(image, Matrix(m[0], m[1], m[2], m[3], m[4], m[5]))
                        }
                    }
                }
                document.save(output)
            }
        } catch (error: Throwable) {
            // A failed or cancelled run leaves no half-written file behind.
            output.delete()
            throw error
        }
        PdfToolResult(
            outputFile = output,
            pageCount = pageCount,
            originalSizeBytes = originalSize,
            outputSizeBytes = output.length(),
            message = ""
        )
    }

    /**
     * Writes a Match PDF text stamp as real text in the PDF's own font (the nearest line's, as Edit PDF's new text
     * does). False when the stamp is a picture, is turned (text here is drawn upright), or no font can show it: the
     * caller then draws the stamp's picture, so there are never missing-glyph boxes.
     */
    private fun writeMatchedText(document: PDDocument, pageIndex: Int, p: SignPlacement, context: Context?): Boolean {
        val text = p.text?.takeIf { it.isNotBlank() } ?: return false
        if (p.rotationDegrees != 0f) return false
        return try {
            val page = document.getPage(pageIndex)
            val box = page.cropBox
            val (shownW, shownH) = PdfTextLayerMath.shownSize(box.width, box.height, page.rotation)
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(p.imageFile.absolutePath, bounds)
            if (bounds.outWidth <= 0) return false
            val size = SignGeometry.TEXT_STAMP_SIZE * p.widthFraction * shownW / bounds.outWidth
            val edit = PdfTextEditor.Edit(
                page = pageIndex, index = PdfTextEditor.NEW, text = text, family = PdfTextEditor.Family.ORIGINAL,
                bold = p.textBold, italic = false, size = size, colour = p.textArgb and 0xFFFFFF,
                x = p.centerX * shownW, y = p.centerY * shownH + 0.35f * size, align = PdfTextEditor.Align.CENTRE
            )
            val outcome = if (context != null) {
                PdfTextEditor.apply(document, listOf(edit), ::phoneUnicodeFont, PhoneTextShaper, CarriedFonts(context))
            } else PdfTextEditor.apply(document, listOf(edit))
            outcome.applied == 1 && outcome.skipped == 0
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }

    /** The picture as a PDF image with its transparency kept (a signature has none of the page's white around it). */
    private fun loadImage(document: PDDocument, file: File): PDImageXObject {
        val bitmap = ImageProcessor.decodeScaled(file.absolutePath, MAX_STAMP_PIXELS) ?: userError(R.string.sign_err_image)
        try {
            return LosslessFactory.createFromImage(document, bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    private const val MAX_STAMP_PIXELS = 1600
}
