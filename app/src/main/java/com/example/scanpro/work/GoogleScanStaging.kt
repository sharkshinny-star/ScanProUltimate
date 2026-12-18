package com.example.scanpro.work

import android.net.Uri
import com.example.scanpro.core.util.StorageSpace
import com.example.scanpro.data.copyStreamCapped
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException

/**
 * The Google AI Scanner's pages are saved the way camera scans are (after-scan audit, 2026-12-16): first copied into a
 * scanner session folder of the app's own, then imported by [ImportScanWorker], so a failed save keeps them under
 * "Unsaved scans" with its reason and Retry instead of losing them. Before, they were imported straight from the scanner's
 * files in the operation queue, and an error there left nothing to retry.
 */
internal object GoogleScanStaging {
    const val GOOGLE_PREFIX = "google_"
    const val GALLERY_PREFIX = "gallery_"

    /**
     * Copies one picked photo to [file] (capped in size, see [copyStreamCapped]) and then checks that the phone still has
     * room for the document made from it: the copy again and its PDF page, as the other imports ask for (R170). A full phone
     * throws the plain "not enough free space" error; the pages copied before stay and are kept under "Unsaved scans".
     */
    fun copyWithRoomCheck(input: java.io.InputStream?, file: File) {
        StorageSpace.requireFree(file.parentFile, 0L)
        copyStreamCapped(input, file)
        StorageSpace.requireFree(file.parentFile, StorageSpace.importNeed(file.length()))
    }

    /** What [stage] did: the request for the pages it copied, and the first error when a page could not be copied. */
    data class Staged(val sessionDir: File, val request: ImportRequest?, val copied: Int, val failure: Throwable?)

    /**
     * Copies [pages] into a new folder under [sessionRoot] and builds the import request for them: each page with
     * [filter] and [adjustments] (the same starting look camera pages get), saved into [folder] (null or blank: none).
     * A page that cannot be copied stops the copying; the pages copied so far are kept in the request.
     */
    fun stage(
        sessionRoot: File,
        pages: List<Uri>,
        filter: PageFilter,
        adjustments: PageAdjustments,
        folder: String?,
        /** Names the session folder ([GOOGLE_PREFIX] or [GALLERY_PREFIX]), so a folder says where its pages came from. */
        prefix: String = GOOGLE_PREFIX,
        copy: (Uri, File) -> Unit,
    ): Staged {
        val session = File(sessionRoot, prefix + UUID.randomUUID())
        if (!session.mkdirs()) return Staged(session, null, 0, IllegalStateException("Could not create ${session.name}"))
        val copied = mutableListOf<Uri>()
        var failure: Throwable? = null
        for ((index, page) in pages.withIndex()) {
            val file = File(session, "page_%03d.jpg".format(java.util.Locale.ROOT, index))
            try {
                copy(page, file)
                copied += Uri.fromFile(file)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                file.delete()
                failure = error
                break
            }
        }
        if (copied.isEmpty()) {
            // Nothing of the scan is in the folder: nothing to keep.
            session.deleteRecursively()
            return Staged(session, null, 0, failure)
        }
        val request = ImportScanWorker.inputFor(
            copied, ScanMode.DOCUMENT, crops = emptyList(),
            filters = List(copied.size) { filter },
            adjustments = List(copied.size) { adjustments },
            folder = folder
        )
        return Staged(session, request, copied.size, failure)
    }

    /**
     * Hands [staged] on: all pages copied, to [enqueue] (the worker); some missing, kept under "Unsaved scans" with the
     * reason, so the person decides whether to save the pages that came through. False when nothing could be kept.
     */
    fun handOn(staged: Staged, enqueue: (ImportRequest) -> Unit): Boolean {
        val request = staged.request ?: return false
        if (staged.failure == null) enqueue(request) else ImportScanWorker.keepUnsaved(request, staged.failure)
        return true
    }
}
