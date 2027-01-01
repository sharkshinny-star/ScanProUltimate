package com.example.scanpro.feature.viewer

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.scanpro.core.util.FileLimits
import com.example.scanpro.data.MAX_IMPORT_BYTES
import com.example.scanpro.imaging.PdfRedactTools
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The text of the one PDF the viewer shows, read once in [scope] by [read] and shared by every search of it. The reading
 * belongs to the file, not to the query that started it: another letter, or closing the search, leaves it running, so a
 * long PDF is not started again from page 1. Make a new one for each file and [cancel] the old one. Call it from one
 * thread (the main one); [read] moves itself off it.
 */
internal class ViewerSearchIndex(
    private val scope: CoroutineScope,
    private val read: suspend () -> PdfRedactTools.TextIndex
) {
    /** The text once every page has been read; null until then. */
    var loaded: PdfRedactTools.TextIndex? by mutableStateOf(null)
        private set
    private var reading: Deferred<Result<PdfRedactTools.TextIndex>>? = null

    /** Waits for the text, starting the reading if none is under way. Throws what [read] threw; the next call tries again. */
    suspend fun get(): PdfRedactTools.TextIndex {
        loaded?.let { return it }
        // Lazy, so that [reading] is set before the reading can finish and clear it.
        val current = reading ?: scope.async(start = CoroutineStart.LAZY) {
            try {
                Result.success(read().also { loaded = it })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                // Out of memory included. Handed over as a value: a failed async would cancel the screen's scope.
                Result.failure(failure)
            } finally {
                reading = null
            }
        }.also { reading = it }
        return current.await().getOrThrow()
    }

    /** Stops the reading: the viewer shows another file or has closed. */
    fun cancel() {
        reading?.cancel()
    }
}

/** Reads the text of [openedFile], the file on screen; null when [pdfUri] is read in place, which is copied for this. */
internal suspend fun readViewerText(context: Context, pdfUri: Uri, openedFile: File?): PdfRedactTools.TextIndex =
    withContext(Dispatchers.IO) {
        val tempPdf = File(context.cacheDir, "search_temp_${System.currentTimeMillis()}.pdf")
        try {
            // Search the file being shown; for a protected PDF that is the unlocked copy, not the original.
            val stream = openedFile ?: if (pdfUri.scheme == "file" && pdfUri.path != null) {
                File(pdfUri.path.orEmpty())
            } else {
                FileLimits.stoppable { FileLimits.copy(context, pdfUri, tempPdf, MAX_IMPORT_BYTES) }
                tempPdf
            }
            // Glyph positions as Redact text reads them (hidden OCR text included), so every place found has
            // boxes to highlight; line breaks and runs of spaces are one space, and hyphenated words join.
            if (!stream.exists()) PdfRedactTools.TextIndex(emptyList())
            else PDDocument.load(stream, MemoryUsageSetting.setupTempFileOnly()).use { pdDoc ->
                // Stop between pages once the viewer shows another file or has closed.
                PdfRedactTools.buildIndex(pdDoc) { ensureActive() }
            }
        } finally {
            // The copy is read once; never leave it behind.
            tempPdf.delete()
        }
    }
