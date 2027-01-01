package com.example.scanpro.work

import com.example.scanpro.core.text.AppStrings
import android.content.Context
import android.graphics.Bitmap
import androidx.work.WorkManager
import com.example.scanpro.model.ScanMode
import com.example.scanpro.scanner.SESSION_ID_KIND_BOTH_SIDES
import com.example.scanpro.scanner.SESSION_IMPORT_FAILED
import com.example.scanpro.scanner.SESSION_ROOT
import com.example.scanpro.scanner.SESSION_IMPORT_REQUEST
import com.example.scanpro.scanner.SESSION_PENDING_IMPORT
import com.example.scanpro.scanner.ScanSessionClaims
import com.example.scanpro.scanner.scannerSessionRoot
import com.example.scanpro.scanner.sessionPhotos
import com.example.scanpro.scanner.SessionReviewState
import com.example.scanpro.scanner.readSessionReviewState
import com.example.scanpro.scanner.OpenCvScanProcessor
import com.example.scanpro.scanner.SessionPageReview
import com.example.scanpro.scanner.encodeIdSheet
import com.example.scanpro.scanner.stashIdSides
import com.example.scanpro.scanner.writeIdSideCrops
import com.example.scanpro.scanner.writeSessionPageOrder
import com.example.scanpro.scanner.writeSessionReviewState
import com.example.scanpro.imaging.IdShare
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.data.JsonCodec
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.defaultFilter
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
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
        // Drawing an ID card's page takes seconds: a second tap meanwhile must not draw or queue it again.
        if (!retrying.add(id)) return@withContext
        try {
            val session = File(scannerSessionRoot(context), id)
            val scan = collect(scannerSessionRoot(context), emptySet(), ScanSessionClaims.sessions.value).firstOrNull { it.id == id } ?: return@withContext
            // Held, so the list does not offer Continue or Discard while the photos are being moved.
            ScanSessionClaims.claim(id, ScanSessionClaims.SAVE_NOW)
            // A fresh attempt restarts the 30 days: the user just showed they still want this scan.
            session.setLastModified(System.currentTimeMillis())
            ImportScanWorker.enqueue(context, retryInput(session, idCardOnOnePage(session, scan.photos)))
        } finally {
            ScanSessionClaims.release(id, ScanSessionClaims.SAVE_NOW)
            retrying.remove(id)
        }
        refresh.value++
    }

    /** The scans [retry] is working on right now. */
    private val retrying: MutableSet<String> = ConcurrentHashMap.newKeySet()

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
                            ?.let { runCatching { ScanMode.valueOf(it) }.getOrNull() }
                            ?: (if (request == null) readSessionReviewState(session)?.mode else null) ?: ScanMode.DOCUMENT,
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
            if (request == null) {
                // Never handed to the saving work (Not finished): the review edits kept beside the photos, when there are any.
                readSessionReviewState(session)?.let { return reviewedInput(it, photos) }
            }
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
         * Save now of a scan that was never handed to the saving work, from the review edits kept in its session folder
         * (R332): each photo's outline, look and adjustments, the typed name and folder and the scan mode. A photo with
         * no outline recorded is outlined by the importer, as with no record at all, except pages that are cut out
         * already (a composed ID card, the halves of a book spread), which are kept whole.
         */
        internal fun reviewedInput(review: SessionReviewState, photos: List<File>): ImportRequest {
            val mode = review.mode ?: ScanMode.DOCUMENT
            val pages = photos.map { review.pages[it.name] }
            val cutOut = setOfNotNull(review.idComposite) + review.bookHalves
            val crops = photos.mapIndexed { i, photo ->
                (pages[i]?.quad ?: CropQuad.DEFAULT.takeIf { photo.name in cutOut })?.let(JsonCodec::encodeCrop) ?: ""
            }
            val filters = pages.map { (it?.filter ?: review.sessionFilter ?: review.fallbackFilter ?: mode.defaultFilter).name }
            val adjustments = pages.map { page -> (page?.adjustments ?: review.fallbackAdjustments)?.let(JsonCodec::encodeAdjustments) ?: "" }
            return ImportRequest.Builder()
                .putStringArray(ImportScanWorker.KEY_URIS, photos.map<File, String?> { "file://${it.absolutePath}" }.toTypedArray())
                .putString(ImportScanWorker.KEY_MODE, mode.name)
                .putStringArray(ImportScanWorker.KEY_CROPS, crops.toTypedArray<String?>())
                .putStringArray(ImportScanWorker.KEY_FILTERS, filters.toTypedArray<String?>())
                .putStringArray(ImportScanWorker.KEY_ADJUSTMENTS, adjustments.toTypedArray<String?>())
                .apply { review.name?.trim()?.takeIf { it.isNotEmpty() }?.let { putString(ImportScanWorker.KEY_TITLE, it) } }
                .apply { review.folder?.trim()?.takeIf { it.isNotEmpty() }?.let { putString(ImportScanWorker.KEY_FOLDER, it) } }
                // A blank outline is "not recorded": the importer finds that page's outline itself.
                .apply { if (crops.any { it.isEmpty() }) putString(ImportScanWorker.KEY_DETECT_CROPS, "1") }
                .build()
        }

        /**
         * The photos Save now sends for a scan that was never handed to the saving work (R366): the front and back of an
         * ID card shot as "Both sides" are put side by side on one page, once, as finishing in the camera does, and that
         * page is returned. Any other scan, and a card whose page cannot be made, gives [photos] unchanged.
         *
         * The order survives the app being killed: the page is complete before it gets its photo name, the session lists
         * it before the sides move out of the way, so the session never holds only photos nobody lists.
         */
        internal fun idCardOnOnePage(session: File, photos: List<File>): List<File> {
            if (photos.size != 2 || readRequest(session) != null) return photos
            val review = readSessionReviewState(session) ?: return photos
            if (review.mode != ScanMode.ID_CARD || review.idKind != SESSION_ID_KIND_BOTH_SIDES || review.idComposite != null) return photos
            // A page the camera composed just before it was killed, not recorded yet, is not a side.
            if (photos.any { it.name.startsWith("id_") }) return photos
            val sides = mutableListOf<Bitmap>()
            val name = "id_${UUID.randomUUID()}.jpg"
            val page = File(session, name)
            val unfinished = File(session, "$name.tmp")
            var listed = false
            try {
                val crops = photos.map { photo ->
                    review.pages[photo.name]?.quad
                        ?: runCatching { OpenCvScanProcessor.inspect(photo, 0f, ScanMode.ID_CARD).first }.getOrDefault(CropQuad.DEFAULT)
                }
                photos.forEachIndexed { i, photo -> sides += ImageProcessor.cropSourceToBitmap(photo, crops[i], IdShare.SCAN_SIDE_MAX) }
                val sheet = IdShare.Sheet(IdShare.Layout.SIDE_BY_SIDE, IdShare.Size.FILL, copies = 1, edges = false)
                if (!IdShare.writeScanPages(sides, sheet, listOf(unfinished)) || !unfinished.renameTo(page)) return photos
                // A look or sliders set on both sides stay on the page.
                val edits = photos.map { review.pages[it.name] }
                val entry = SessionPageReview(
                    quad = CropQuad.DEFAULT,
                    filter = edits.map { it?.filter }.distinct().singleOrNull(),
                    adjustments = edits.map { it?.adjustments }.distinct().singleOrNull()
                )
                listed = writeSessionPageOrder(session, listOf(name)) && writeSessionReviewState(
                    session, review.copy(pages = review.pages + (name to entry), idComposite = name, idSheet = encodeIdSheet(sheet))
                )
                if (!listed) return photos
                stashIdSides(session, *photos.toTypedArray())
                writeIdSideCrops(session, crops)
                return listOf(page)
            } catch (_: Throwable) {
                // An unreadable photo or too little memory: the two sides are saved as two pages rather than not at all.
                return if (listed) listOf(page) else photos
            } finally {
                sides.forEach { it.recycle() }
                unfinished.delete()
                if (!listed && page.delete()) writeSessionPageOrder(session, photos.map { it.name })
            }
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

        /**
         * What the camera starts from when it picks up the scan in [session] again (Continue): the review edits kept there or,
         * for photos whose copying was cut short before any review, the looks, name and folder of the import that waited for
         * them. Null when there is neither.
         */
        internal fun reviewToResume(session: File): SessionReviewState? =
            readSessionReviewState(session) ?: readRequest(session)?.let { reviewOf(session, it) }

        /**
         * The camera has the scan in [session] now, so what it shows is what Save now saves later: the waiting import is
         * dropped, after its looks are kept as [review] when there is no review yet. It used to win over everything done since
         * Continue: pages added or taken again were not saved, and then deleted with the session (F886).
         */
        internal fun takeOver(session: File, review: SessionReviewState?) {
            val request = File(session, SESSION_IMPORT_REQUEST)
            // With the marker the saving work has it, or it failed: that request is the scan.
            if (!request.isFile || File(session, SESSION_PENDING_IMPORT).exists()) return
            if (review != null && readSessionReviewState(session) == null) writeSessionReviewState(session, review)
            request.delete()
        }

        /** A [request] as review edits. Google's pages are cut out and cleaned already; other photos are outlined in the review. */
        private fun reviewOf(session: File, request: ImportRequest): SessionReviewState {
            val photos = request.getNullableStringArray(ImportScanWorker.KEY_URIS).orEmpty().map { uri -> uri?.let(::fileOf)?.name }
            fun values(key: String) = request.getNullableStringArray(key).orEmpty().takeIf { it.size == photos.size }
            val crops = values(ImportScanWorker.KEY_CROPS)
            val filters = values(ImportScanWorker.KEY_FILTERS)
            val adjustments = values(ImportScanWorker.KEY_ADJUSTMENTS)
            val google = session.name.startsWith(GoogleScanStaging.GOOGLE_PREFIX)
            val pages = LinkedHashMap<String, SessionPageReview>()
            photos.forEachIndexed { i, name ->
                if (name != null) pages[name] = SessionPageReview(
                    quad = crops?.get(i)?.takeIf { it.isNotBlank() }?.let(JsonCodec::decodeCrop) ?: CropQuad.DEFAULT.takeIf { google },
                    filter = filters?.get(i)?.let { look -> PageFilter.entries.firstOrNull { it.name == look } },
                    adjustments = adjustments?.get(i)?.takeIf { it.isNotBlank() }?.let(JsonCodec::decodeAdjustments)
                )
            }
            return SessionReviewState(
                pages = pages,
                mode = ScanMode.entries.firstOrNull { it.name == request.getString(ImportScanWorker.KEY_MODE) },
                name = request.getString(ImportScanWorker.KEY_TITLE), folder = request.getString(ImportScanWorker.KEY_FOLDER),
                googlePages = if (google) pages.keys.toList() else emptyList()
            )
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
