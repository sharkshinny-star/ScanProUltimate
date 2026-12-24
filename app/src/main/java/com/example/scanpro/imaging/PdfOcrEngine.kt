package com.example.scanpro.imaging

import com.example.scanpro.core.concurrent.BackgroundWork
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import com.example.scanpro.model.OcrScript
import kotlinx.coroutines.isActive
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.coroutines.coroutineContext
import com.example.scanpro.R
import com.example.scanpro.core.util.COPY_BUFFER
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.text.outOfSpaceMessageRes
import com.example.scanpro.core.text.userRequire
import kotlinx.coroutines.CancellationException

/** What "Make searchable" did, page by page. */
data class PdfOcrOutcome(
    /** Null when no page needed text, so there was nothing to save. */
    val outputFile: File?,
    val pageCount: Int,
    val madeSearchable: Int,
    val alreadyHadText: Int,
    val noTextFound: Int,
    val originalSizeBytes: Long,
    /** Pages that could not be drawn or read; they are saved as they were. */
    val notRead: Int = 0
)

/**
 * Makes a PDF searchable: pages that already carry text are left alone; every other page is drawn, read with
 * the on-device OCR, and given an invisible text layer on top of its original content, so it looks the same.
 */
object PdfOcrEngine {
    /**
     * About 300 dpi, the usual scanning resolution, but never more than this many pixels on the long side: the size
     * [OcrEngine] reads a page at (its OCR_MAX_DIMENSION). Drawn at up to 3000 pixels, every page was saved, decoded in
     * full and scaled down again before it was read.
     */
    private const val RENDER_DPI = 300f
    private const val MAX_RENDER_SIDE = 2400f

    /** Time-outs in a row after which the recogniser is taken as stuck: each one costs a minute and a half. */
    private const val MAX_TIMEOUTS_IN_A_ROW = 3

    suspend fun makeSearchable(
        context: Context,
        inputUri: Uri,
        script: OcrScript,
        ocr: OcrEngine,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        /** 0-based pages to read; null is every page. The counts in the outcome are then about those pages only. */
        pages: Set<Int>? = null
    ): PdfOcrOutcome = withContext(BackgroundWork.tools) {
        val input = PdfToolsEngine.copyUriToTemp(context, inputUri, "ocr_in_${UUID.randomUUID()}.pdf")
        val pageImage = File(context.cacheDir, "ocr_page_${UUID.randomUUID()}.jpg")
        try {
            PdfToolsEngine.loadPdf(input).use { document ->
                val total = document.numberOfPages
                userRequire(total > 0, R.string.err_pdf_has_no_pages)
                // One pass over the text layer; a page with only a stray line over a picture (a scanning app's stamp)
                // is read as well, the same rule the tool page counts with before it runs.
                val chars = PageTextRules.visibleCharsPerPage(document)
                coroutineContext.ensureActive()
                val scope = (0 until total).filter { pages == null || it in pages }
                userRequire(scope.isNotEmpty(), R.string.err_pdf_has_no_pages)
                val needsText = scope.filter { index ->
                    val visible = chars.getOrElse(index) { 0 }
                    PageTextRules.needsOcr(visible, visible in 1 until PageTextRules.SPARSE_TEXT_CHARS && PageTextRules.pageHasImage(document.getPage(index)))
                }
                if (needsText.isEmpty()) {
                    return@withContext PdfOcrOutcome(null, scope.size, 0, scope.size, 0, input.length())
                }
                // Fetch the text model first (once), so a missing download is one clear error, not one per page.
                ocr.prepare(script)

                val font = PdfTextLayer.loadFont(document)
                var searchable = 0
                var empty = 0
                var notRead = 0
                var timeoutsInARow = 0
                var lastError: Exception? = null
                ParcelFileDescriptor.open(input, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    // The shared opener names a protected or broken file in the app's words, not the renderer's.
                    PdfToolsEngine.openRenderer(pfd, input).use { renderer ->
                        needsText.forEachIndexed { step, index ->
                            if (!coroutineContext.isActive) throw InterruptedException("OCR cancelled")
                            if (timeoutsInARow >= MAX_TIMEOUTS_IN_A_ROW) {
                                notRead++
                                return@forEachIndexed
                            }
                            onProgress(step + 1, needsText.size, AppStrings.get(R.string.tools_progress_processing_page, index + 1, total))
                            // PDFBox can count more pages than the system renderer draws (a damaged page tree);
                            // such a page cannot be read, so it is counted as one with no text found.
                            if (index >= renderer.pageCount) {
                                empty++
                                return@forEachIndexed
                            }
                            // One bad page does not throw away the pages already read: it is counted and left as it was.
                            val result = try {
                                renderPage(renderer, index, pageImage)
                                ocr.recognizeDetailed(pageImage, script)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                // A full phone or a lack of memory is not about this page.
                                if (outOfSpaceMessageRes(error) != null) throw error
                                val timedOut = error is UserFacingException && error.messageRes == R.string.msg_ocr_timed_out
                                timeoutsInARow = if (timedOut) timeoutsInARow + 1 else 0
                                lastError = error
                                notRead++
                                return@forEachIndexed
                            }
                            timeoutsInARow = 0
                            val written = PdfTextLayer.addInvisibleWords(document, document.getPage(index), result.words, font)
                            if (written > 0) searchable++ else empty++
                        }
                    }
                }
                if (searchable == 0) {
                    // Nothing to save, and not because the pages are blank: say why.
                    lastError?.let { throw it }
                    return@withContext PdfOcrOutcome(null, scope.size, 0, scope.size - needsText.size, empty, input.length())
                }
                onProgress(needsText.size, needsText.size, AppStrings.get(R.string.tools_progress_creating_pdf))
                outputFile.parentFile?.mkdirs()
                outputFile.deleteIfFails { document.save(outputFile) }
                PdfOcrOutcome(outputFile, scope.size, searchable, scope.size - needsText.size, empty, input.length(), notRead)
            }
        } finally {
            input.delete()
            pageImage.delete()
        }
    }

    /** Draws one page as it is shown (rotation applied) onto a white background and saves it for OCR. */
    internal fun renderPage(renderer: PdfRenderer, index: Int, target: File) {
        renderer.openPage(index).use { page ->
            val scale = minOf(RENDER_DPI / 72f, MAX_RENDER_SIDE / maxOf(page.width, page.height))
            val bitmap = createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1))
            try {
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                FileOutputStream(target).buffered(COPY_BUFFER).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            } finally {
                bitmap.recycle()
            }
        }
    }
}
