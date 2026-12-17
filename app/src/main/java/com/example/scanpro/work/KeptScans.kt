package com.example.scanpro.work

import com.example.scanpro.core.text.AppStrings
import android.content.Context
import androidx.work.WorkManager
import com.example.scanpro.model.ScanMode
import com.example.scanpro.scanner.SESSION_IMPORT_FAILED
import com.example.scanpro.scanner.SESSION_ROOT
import com.example.scanpro.scanner.SESSION_IMPORT_REQUEST
import com.example.scanpro.scanner.SESSION_PENDING_IMPORT
import com.example.scanpro.scanner.ScanSessionClaims
import com.example.scanpro.scanner.scannerSessionRoot
import com.example.scanpro.scanner.sessionPhotos
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * A camera scan that was handed to [ImportScanWorker] but never became a document: the import failed on every
 * try, or the app was updated from a version that kept no record of the request. Its photos exist nowhere else.
 */
data class KeptScan(
    val id: String,
    val photos: List<File>,
    val mode: ScanMode,
    /** When the session last changed; [CacheCleaner] removes it [KEPT_SCAN_MAX_AGE_MS] after this. */
    val keptAt: Long,
    /** The last error, as the worker reported it, or null when none was recorded. */
    val failure: String?,
    /**
     * True for a scan that was never handed to the saving work: the camera or review it was in was closed by Android
     * or a crash (problem 8). It has no request or error; Continue reopens it, Save now saves its photos as they are.
     */
    val notFinished: Boolean = false
) {
    val expiresAt: Long get() = keptAt + KEPT_SCAN_MAX_AGE_MS
}

/** How long a scan waiting for its import is kept. Shared with [CacheCleaner]. */
const val KEPT_SCAN_MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000

/**
 * Finds kept scans and lets the user save them again or discard them. Nothing here deletes photos on its own:
 * only [discard], which the screen calls after the user confirms, and [CacheCleaner] once [KEPT_SCAN_MAX_AGE_MS] has passed.
 */
@Singleton
class KeptScanStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val refresh = MutableStateFlow(0)

    /** Kept scans, newest first. Updates whenever an import starts, finishes or fails, and after [discard]. */
    val scans: Flow<List<KeptScan>> =
        combine(WorkManager.getInstance(context).getWorkInfosByTagFlow(ImportScanWorker.TAG), refresh, ScanSessionClaims.sessions) { infos, _, held ->
            val active = infos.filter { !it.state.isFinished }.flatMap { it.tags }
                .mapNotNull { it.removePrefix(ImportScanWorker.SESSION_TAG_PREFIX).takeIf { id -> id != it } }
                .toSet()
            val root = scannerSessionRoot(context)
            runCatching { adoptLegacySessions(File(context.cacheDir, SESSION_ROOT), root, active) }
            collect(root, active, held)
        }.flowOn(Dispatchers.IO)

    /** Hands the scan to [ImportScanWorker] again, with the edits the user confirmed in the scanner when they are known. */
    suspend fun retry(id: String) = withContext(Dispatchers.IO) {
        val session = File(scannerSessionRoot(context), id)
        val scan = collect(scannerSessionRoot(context), emptySet(), ScanSessionClaims.sessions.value).firstOrNull { it.id == id } ?: return@withContext
        // A fresh attempt restarts the 30 days: the user just showed they still want this scan.
        session.setLastModified(System.currentTimeMillis())
        ImportScanWorker.enqueue(context, retryInput(session, scan.photos))
        refresh.value++
    }

    /** Deletes the scan's photos. Only after the user confirmed: they exist nowhere else. */
    suspend fun discard(id: String) = withContext(Dispatchers.IO) {
        val root = scannerSessionRoot(context)
        val session = File(root, id)
        // Never follow an id outside the session folder.
        // Canonical first: an id of ".." or "." would otherwise pass (its parent is the root) and delete far too much.
        val real = session.canonicalFile
        if (real.name == id && real.parentFile?.canonicalPath == root.canonicalPath) real.deleteRecursively()
        refresh.value++
    }

    companion object {
        /**
         * The kept sessions under [root], skipping those whose import is queued or running ([activeSessions]) and those a
         * screen holds ([heldSessions]). A session with photos and no import marker that nobody holds was never saved:
         * it is listed as [KeptScan.notFinished].
         */
        internal fun collect(root: File, activeSessions: Set<String>, heldSessions: Set<String> = emptySet()): List<KeptScan> =
            root.listFiles().orEmpty()
                .filter { it.isDirectory && it.name !in activeSessions && it.name !in heldSessions }
                .filter { File(it, SESSION_PENDING_IMPORT).exists() || sessionPhotos(it).isNotEmpty() }
                .mapNotNull { session ->
                    val request = readRequest(session)
                    val photos = photosOf(session, request)
                    if (photos.isEmpty()) return@mapNotNull null
                    KeptScan(
                        id = session.name,
                        photos = photos,
                        mode = request?.getString(ImportScanWorker.KEY_MODE)
                            ?.let { runCatching { ScanMode.valueOf(it) }.getOrNull() } ?: ScanMode.DOCUMENT,
                        keptAt = session.lastModified(),
                        failure = File(session, SESSION_IMPORT_FAILED).takeIf { it.isFile }
                            ?.let { runCatching { AppStrings.fromStorable(it.readText().trim()) }.getOrNull() }?.trim()?.takeIf { it.isNotEmpty() },
                        notFinished = !File(session, SESSION_PENDING_IMPORT).exists()
                    )
                }
                .sortedByDescending { it.keptAt }

        /**
         * The request to send again: the recorded one, limited to the photos still on disk (with each photo's own
         * outline and filter), or, with no record, every photo in the session for the importer to outline itself.
         */
        internal fun retryInput(session: File, photos: List<File>): ImportRequest {
            val request = readRequest(session)
            val recorded = request?.getNullableStringArray(ImportScanWorker.KEY_URIS)?.toList()
            // A recorded photo is found where it was, or by name in the session folder (moved from the old cache location),
            // and only ever inside that folder.
            val resolved = recorded?.map { uri ->
                uri?.let(::fileOf)?.let { f -> f.takeIf { isPhotoIn(session, it) } ?: File(session, f.name).takeIf { isPhotoIn(session, it) } }
            }
            val keep = resolved?.indices?.filter { resolved[it] != null }.orEmpty()
            if (request == null || recorded == null || keep.isEmpty()) {
                // Nothing usable recorded: save the photos that are there, in the recorded mode if known.
                return ImportRequest.Builder()
                    .apply {
                        // The recorded outlines and filters belong to photos that aren't there any more.
                        if (request != null) putAll(request)
                            .putStringArray(ImportScanWorker.KEY_CROPS, arrayOf())
                            .putStringArray(ImportScanWorker.KEY_FILTERS, arrayOf())
                            .putStringArray(ImportScanWorker.KEY_ADJUSTMENTS, arrayOf())
                    }
                    .putStringArray(ImportScanWorker.KEY_URIS, photos.map<File, String?> { "file://${it.absolutePath}" }.toTypedArray())
                    .putString(ImportScanWorker.KEY_MODE, request?.getString(ImportScanWorker.KEY_MODE) ?: ScanMode.DOCUMENT.name)
                    // No outlines were recorded, so the importer outlines each page (the camera's own pages are not whole photos).
                    .putString(ImportScanWorker.KEY_DETECT_CROPS, "1")
                    .build()
            }
            val crops = request.getNullableStringArray(ImportScanWorker.KEY_CROPS)?.toList().orEmpty()
            val filters = request.getNullableStringArray(ImportScanWorker.KEY_FILTERS)?.toList().orEmpty()
            val adjustments = request.getNullableStringArray(ImportScanWorker.KEY_ADJUSTMENTS)?.toList().orEmpty()
            fun List<String?>.pick(): Array<String?> = if (size == recorded.size) keep.map { this[it] }.toTypedArray() else arrayOf()
            return ImportRequest.Builder()
                .putAll(request)
                .putStringArray(ImportScanWorker.KEY_URIS, keep.map<Int, String?> { "file://${resolved.orEmpty()[it]!!.absolutePath}" }.toTypedArray())
                .putStringArray(ImportScanWorker.KEY_CROPS, crops.pick())
                .putStringArray(ImportScanWorker.KEY_FILTERS, filters.pick())
                .putStringArray(ImportScanWorker.KEY_ADJUSTMENTS, adjustments.pick())
                .build()
        }

        /**
         * Moves kept scans left in the cache by older versions into [root], so they show under "Unsaved scans"
         * instead of only being deleted when they expire. Their age is kept; one whose import is running is left alone.
         */
        internal fun adoptLegacySessions(legacyRoot: File, root: File, activeSessions: Set<String>) {
            legacyRoot.listFiles().orEmpty()
                .filter { it.isDirectory && it.name !in activeSessions && File(it, SESSION_PENDING_IMPORT).exists() }
                .forEach { session ->
                    val target = File(root, session.name)
                    if (target.exists()) return@forEach
                    val age = session.lastModified()
                    root.mkdirs()
                    if (session.renameTo(target)) target.setLastModified(age)
                }
        }

        private fun readRequest(session: File): ImportRequest? =
            File(session, SESSION_IMPORT_REQUEST).takeIf { it.isFile }
                ?.let { runCatching { ImportRequest.readFile(it) }.getOrNull() }

        /**
         * Only photos inside the session's own folder count: they can be shared and imported again, so a recorded
         * path must never lead anywhere else in the app's storage.
         */
        private fun isPhotoIn(session: File, file: File): Boolean =
            file.isFile && file.canonicalPath.startsWith(session.canonicalPath + File.separator)

        private fun photosOf(session: File, request: ImportRequest?): List<File> {
            val recorded = request?.getNullableStringArray(ImportScanWorker.KEY_URIS)
                ?.mapNotNull { it?.let(::fileOf) }
                ?.filter { isPhotoIn(session, it) }
            if (!recorded.isNullOrEmpty()) return recorded
            return sessionPhotos(session)
        }

        // Plain parsing rather than android.net.Uri, so this works in JVM tests too. Session paths are never escaped.
        private fun fileOf(uri: String): File? =
            uri.takeIf { it.startsWith("file:") }?.removePrefix("file:")?.trimStart('/')?.let { File("/$it") }
    }
}
