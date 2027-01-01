package com.example.scanpro.work

import android.net.Uri
import com.example.scanpro.core.text.outOfSpaceMessageRes
import com.example.scanpro.core.util.StorageSpace
import com.example.scanpro.data.copyStreamCapped
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import com.example.scanpro.scanner.SESSION_IMPORT_REQUEST
import com.example.scanpro.scanner.ScanSessionClaims
import com.example.scanpro.scanner.writeSessionPageOrder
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

    /**
     * What [stage] did: the request for the pages it copied, the pages [skipped] because they could not be read (only when
     * `skipUnreadable` was set), and the [failure] that ended the copying (a full phone; or, with nothing copied, the first
     * photo's error). [stage] holds the session (see [ScanSessionClaims]) until [handOn] runs.
     */
    data class Staged(val sessionDir: File, val request: ImportRequest?, val copied: Int, val failure: Throwable?, val skipped: Int = 0)

    /**
     * Copies [pages] into a new folder under [sessionRoot] and builds the import request for them: each page with
     * [filter] and [adjustments] (the same starting look camera pages get), saved into [folder] (null or blank: none).
     * A page that cannot be copied stops the copying (the pages copied so far are kept in the request), unless
     * [skipUnreadable] is set (gallery photos, as before R332): then only a full phone stops it, and a photo that cannot
     * be read (a cloud-only item, a revoked grant, one over the size limit) is left out and counted in [Staged.skipped].
     *
     * The request for all the pages is written into the session before the first copy, so a copy that is interrupted (the
     * app is stopped, the process dies) can be saved again from "Unsaved scans" with the same look and no auto-crop. The
     * session is held ([ScanSessionClaims.STAGING]) from its creation until [handOn], so "Unsaved scans" cannot retry or
     * discard it while it is being copied.
     */
    fun stage(
        sessionRoot: File,
        pages: List<Uri>,
        filter: PageFilter,
        adjustments: PageAdjustments,
        folder: String?,
        /** Names the session folder ([GOOGLE_PREFIX] or [GALLERY_PREFIX]), so a folder says where its pages came from. */
        prefix: String = GOOGLE_PREFIX,
        skipUnreadable: Boolean = false,
        /** Throws once the person pressed Stop: asked before each photo and after the last. */
        checkStopped: () -> Unit = {},
        /** Whether the photos copied before a Stop stay, under "Unsaved scans": yes when these copies are the only ones. */
        keepWhenStopped: Boolean = true,
        copy: (Uri, File) -> Unit,
    ): Staged {
        val session = File(sessionRoot, prefix + UUID.randomUUID())
        if (!session.mkdirs()) return Staged(session, null, 0, IllegalStateException("Could not create ${session.name}"))
        ScanSessionClaims.claim(session.name, ScanSessionClaims.STAGING)
        val copied = mutableListOf<Uri>()
        var failure: Throwable? = null
        var firstError: Throwable? = null
        var skipped = 0
        var file: File? = null
        try {
            fun requestFor(uris: List<Uri>) = ImportScanWorker.inputFor(
                uris, ScanMode.DOCUMENT, crops = emptyList(),
                filters = List(uris.size) { filter },
                adjustments = List(uris.size) { adjustments },
                folder = folder
            )
            val planned = pages.indices.map { Uri.fromFile(File(session, pageName(it))) }
            runCatching { File(session, SESSION_IMPORT_REQUEST).writeText(requestFor(planned).toJson()) }
            // The order too, so pages of an interrupted copy come back as they were picked, not by their files' times (F880).
            runCatching { writeSessionPageOrder(session, pages.indices.map(::pageName)) }
            for ((index, page) in pages.withIndex()) {
                file = File(session, pageName(index))
                checkStopped()
                try {
                    copy(page, file)
                    copied += Uri.fromFile(file)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    file.delete()
                    firstError = firstError ?: error
                    if (skipUnreadable && outOfSpaceMessageRes(error) == null) {
                        skipped++
                        continue
                    }
                    failure = error
                    break
                }
            }
            checkStopped()
            if (copied.isEmpty()) {
                // Nothing of the scan is in the folder: nothing to keep.
                session.deleteRecursively()
                ScanSessionClaims.release(session.name, ScanSessionClaims.STAGING)
                return Staged(session, null, 0, failure ?: firstError, skipped)
            }
            return Staged(session, requestFor(copied), copied.size, failure, skipped)
        } catch (error: Throwable) {
            // Interrupted (cancelled, or an unexpected error): the pages already copied stay for Retry; a half-written one
            // and an empty folder do not.
            file?.takeIf { it !in copied.map { uri -> File(uri.path!!) } }?.delete()
            if (copied.isEmpty() || error is CancellationException && !keepWhenStopped) session.deleteRecursively()
            ScanSessionClaims.release(session.name, ScanSessionClaims.STAGING)
            throw error
        }
    }

    private fun pageName(index: Int) = "page_%03d.jpg".format(java.util.Locale.ROOT, index)

    /**
     * Hands [staged] on: all pages copied, to [enqueue] (the worker); some missing, kept under "Unsaved scans" with the
     * reason, so the person decides whether to save the pages that came through. False when nothing could be kept.
     */
    fun handOn(staged: Staged, enqueue: (ImportRequest) -> Unit): Boolean {
        try {
            val request = staged.request ?: return false
            if (staged.failure == null) enqueue(request) else ImportScanWorker.keepUnsaved(request, staged.failure)
            return true
        } finally {
            // After the enqueue has claimed the session for the hand-over, so there is no gap.
            ScanSessionClaims.release(staged.sessionDir.name, ScanSessionClaims.STAGING)
        }
    }
}
