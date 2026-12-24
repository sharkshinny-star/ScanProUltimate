package com.example.scanpro.scanner

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.scanpro.core.util.fileSafeName
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** One scanned page as the review has it: the photo with its confirmed crop, look and sliders. */
internal class ScanImagePage(val photo: File, val crop: CropQuad, val filter: PageFilter, val adjustments: PageAdjustments)

/**
 * The file name of picture [index] (0-based) of [total] for a scan called [title]: "Title.jpg" for one page, otherwise
 * "Title_1.jpg", "Title_2.jpg" and so on, numbered with leading zeros so they sort in page order.
 */
internal fun scanImageFileName(title: String, index: Int, total: Int): String {
    val base = fileSafeName(title)
    if (total <= 1) return "$base.jpg"
    val width = total.toString().length
    return "${base}_${(index + 1).toString().padStart(width, '0')}.jpg"
}

/**
 * The name of the folder the pictures went to, from the picked tree's document id ("primary:Pictures/Scans" is "Scans");
 * blank for a storage root, which has no name of its own in the id. The Scan saved sheet shows it ("Images · in Scans").
 */
internal fun scanImagesFolderName(treeDocumentId: String): String =
    treeDocumentId.substringAfterLast(':').trimEnd('/').substringAfterLast('/').trim()

/**
 * The Save step's "Images (JPG)": draws every page exactly as the PDF page is drawn (same crop, look and sliders, same
 * renderer) and writes the pictures into the folder [tree] the user picked. Returns how many were written: all of [pages],
 * or 0 when one failed, which the caller treats as a failure and keeps the scan unsaved. The pictures this call had already
 * written are then removed again, so a second try does not leave two copies of them; nothing else in the folder is touched.
 * The scan goes into the library as usual afterwards.
 * Cancelling (the scan was discarded, the screen closed) stops it before the next page or picture: nothing more is written.
 */
internal suspend fun exportScanJpegs(
    context: Context,
    pages: List<ScanImagePage>,
    title: String,
    tree: Uri,
    // The UI layer's copier (core.ui), passed in so the scanner package does not depend on it (architecture rules). It
    // always makes a new document and returns it, or null when the file could not be written.
    copyToTree: (Context, File, Uri) -> Uri?,
    // Replaced in tests, which cannot load OpenCV.
    render: (ScanImagePage, File) -> Unit = { page, out -> ImageProcessor.renderPage(page.photo, out, page.filter, 0, page.crop, page.adjustments) },
    delete: (Context, Uri) -> Unit = { c, document -> DocumentsContract.deleteDocument(c.contentResolver, document) }
): Int {
    val work = File(context.cacheDir, "scan_jpg_${UUID.randomUUID()}").apply { mkdirs() }
    val written = mutableListOf<Uri>()
    fun removeWritten() = written.forEach { runCatching { delete(context, it) } }
    return try {
        val files = pages.mapIndexed { i, page ->
            currentCoroutineContext().ensureActive()
            File(work, scanImageFileName(title, i, pages.size)).also { render(page, it) }
        }
        for (file in files) {
            currentCoroutineContext().ensureActive()
            val document = copyToTree(context, file, tree)
            if (document == null) {
                removeWritten()
                return 0
            }
            written += document
        }
        written.size
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        removeWritten()
        throw e
    } finally {
        work.deleteRecursively()
    }
}
