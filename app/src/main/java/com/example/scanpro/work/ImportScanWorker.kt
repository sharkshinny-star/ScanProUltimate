package com.example.scanpro.work

import com.example.scanpro.core.text.outOfSpaceMessageRes
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.UserFacingException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OutOfQuotaPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import java.util.concurrent.TimeUnit
import com.example.scanpro.core.text.isOutOfSpace
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.scanpro.MainActivity
import com.example.scanpro.R
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.operations.UiMessage
import com.example.scanpro.model.CropQuad
import com.example.scanpro.data.DocumentRepository
import com.example.scanpro.data.JsonCodec
import com.example.scanpro.data.TextFailure
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanMode
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.scanner.SESSION_IMPORT_FAILED
import com.example.scanpro.scanner.SESSION_IMPORT_REQUEST
import com.example.scanpro.scanner.SESSION_PENDING_IMPORT
import com.example.scanpro.scanner.SESSION_ROOT
import com.example.scanpro.scanner.ScanSessionClaims
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import androidx.core.net.toUri
import com.example.scanpro.core.notifications.AppNotifications
import android.content.ClipDescription
import android.os.Build
import android.os.Looper
import android.os.PersistableBundle
import com.example.scanpro.core.operations.OperationForegroundService
import com.example.scanpro.data.FeedbackPrompts

/**
 * Turns a finished camera session into a document. It runs as WorkManager work rather than in the app's
 * own scope, so a scan whose import was under way when the process died is finished the next time the
 * app runs instead of being lost in the cache.
 */
@HiltWorker
class ImportScanWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: DocumentRepository,
    private val settings: SettingsStore,
    private val operations: OperationRunner,
    private val notifications: AppNotifications
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        // W6-A: an import held back for a long time, or a battery notice still waiting from an earlier stop, is said
        // once (BackgroundStopNotice); neither changes how the scan is saved.
        runCatching {
            val queuedAt = inputData.getLong(KEY_QUEUED_AT_ELAPSED, 0L)
            val queuedBoot = inputData.getInt(KEY_QUEUED_ON_BOOT, -1)
            val context = applicationContext
            if (BackgroundStopNotice.wasDelayed(queuedAt, queuedBoot, BackgroundStopNotice.elapsedNow(), BackgroundStopNotice.bootCount(context), runAttemptCount)) {
                BackgroundStopNotice.note(context, BackgroundStopNotice.Cause.DELAYED)
            }
            BackgroundStopNotice.deliver(context, operations, notifications)
        }
        return try {
            importScan()
        } catch (stopped: CancellationException) {
            // Stopped by the system (Android 12+ says why): a battery reason is remembered for the one-time notice.
            runCatching { BackgroundStopNotice.noteStop(applicationContext, this, notifications) }
            throw stopped
        }
    }

    /**
     * Expedited work runs as a foreground job below Android 12 and needs this notice; it is the same "Saving scan" notice
     * [doWork] shows (OperationForegroundService.workerForeground, a dataSync job as the manifest declares for
     * WorkManager's SystemForegroundService).
     */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val mode = runCatching { ScanMode.valueOf(inputData.getString(KEY_MODE).orEmpty()) }.getOrDefault(ScanMode.DOCUMENT)
        return OperationForegroundService.workerForeground(applicationContext, startLabel(applicationContext, mode))
    }

    private suspend fun importScan(): Result {
        // Large batches keep their page lists in the scan's folder (see enqueue); read them back from there.
        val inputData = expand(inputData)
        val uris = inputData.getNullableStringArray(KEY_URIS)?.filterNotNull()?.map(Uri::parse).orEmpty()
        if (uris.isEmpty()) {
            // A request file that could not be read leaves nothing to import: say so (the photos are still in their
            // session folder) instead of ending as if the scan had been saved.
            inputData.getString(KEY_REQUEST_FILE)?.let { requestFile ->
                // Listed under "Unsaved scans" with the reason, where Retry saves the photos as they were taken.
                recordUnreadableRequest(File(requestFile))
                runCatching { notifications.taskFailed(applicationContext.getString(R.string.notify_scan_failed), MainActivity.ACTION_OPEN_KEPT_SCANS) }
            }
            return Result.success()
        }
        val mode = runCatching { ScanMode.valueOf(inputData.getString(KEY_MODE).orEmpty()) }.getOrDefault(ScanMode.DOCUMENT)
        val detectCrops = inputData.getString(KEY_DETECT_CROPS) == "1"
        // With outline detection on, a blank entry keeps its place and means "find this page's outline" (Save now of a
        // scan whose review outlined only some pages, R332); otherwise entries are read as before.
        val crops = cropsOf(inputData.getNullableStringArray(KEY_CROPS), detectCrops)
        val filters = inputData.getNullableStringArray(KEY_FILTERS)?.filterNotNull()?.map { runCatching { PageFilter.valueOf(it) }.getOrDefault(PageFilter.ORIGINAL) }.orEmpty()
        // One entry per photo; an empty entry means the review sliders were left alone for that page.
        val adjustments: List<PageAdjustments?> = inputData.getNullableStringArray(KEY_ADJUSTMENTS)
            ?.map { raw -> raw?.takeIf { it.isNotBlank() }?.let(JsonCodec::decodeAdjustments) }.orEmpty()
        // The scan was already saved and the process ended before the clean-up: finish that instead of importing again.
        val sessionDirs = uris.asSequence()
            .filter { it.scheme == "file" }
            .mapNotNull { uri -> uri.path?.let { File(it).parentFile } }
            .filter { it.parentFile?.name == SESSION_ROOT }
            .distinct()
            .toList()
        alreadySavedOutput(sessionDirs)?.let { output ->
            sessionDirs.forEach { it.deleteRecursively() }
            return Result.success(output)
        }
        // Photos the scanner already discarded (for instance after a long time in the background) can't be imported.
        if (uris.any { it.scheme == "file" && !File(it.path.orEmpty()).isFile }) {
            operations.showMessage(applicationContext.getString(R.string.msg_scan_photos_unavailable))
            // The photos that are still there stay under "Unsaved scans" with this reason, instead of a folder left
            // behind with no word about it.
            if (recordMissingPhotos(sessionDirs)) {
                runCatching { notifications.taskFailed(applicationContext.getString(R.string.notify_scan_failed), MainActivity.ACTION_OPEN_KEPT_SCANS) }
            }
            return Result.success()
        }

        // A foreground job, so a long import (or one waiting behind a backup) is not stopped at the job time limit
        // and restarted (R95). Refused when the system allows no foreground start now: it then runs as before.
        val startLabel = startLabel(applicationContext, mode)
        runCatching { setForeground(OperationForegroundService.workerForeground(applicationContext, startLabel)) }
        var skippedPhotos = 0
        var textFailure: TextFailure? = null
        val document = try {
            operations.perform(startLabel) {
                repository.importImages(
                    uris, settings.pdfQuality.first(), settings.autoTitle.first(), mode, crops, filters, adjustments,
                    title = inputData.getString(KEY_TITLE),
                    folder = inputData.getString(KEY_FOLDER),
                    detectCrops = detectCrops,
                    onPagesSkipped = { skippedPhotos = it },
                    onTextFailure = { textFailure = it },
                    // The sheet comes as soon as the pages and PDF are on disk; the text is read afterwards by [ScanTextWorker].
                    // Text scans need the words at once (they go to the clipboard), so those read first, as before.
                    deferText = mode != ScanMode.TEXT,
                    // A long scan says which page it is on, on the screen and in the notification, instead of one line
                    // that never changes; a single page keeps the opening line.
                    onPage = { page, of ->
                        // For the saving screen, on this run's own record: the shared busy label may be another job's.
                        runCatching { setProgress(workDataOf(KEY_PROGRESS_PAGE to page, KEY_PROGRESS_OF to of)) }
                        savingPageLabel(page, of) { id, a, b -> applicationContext.getString(id, a, b) }?.let { label ->
                            operations.updateBusyLabel(label)
                            runCatching { setForeground(OperationForegroundService.workerForeground(applicationContext, label)) }
                        }
                    }
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            // Out of memory too (T3): before, it ended the job with no message and no "Unsaved scans" reason.
            // Keep the photos: they exist nowhere else. A passing failure (low memory, a busy disk) gets
            // two more automatic tries, and says so while it waits; after that the message offers Retry, which runs
            // the same work again. A full phone does not pass by itself: that is said at once.
            if (retriesAutomatically(error, runAttemptCount)) {
                operations.showMessage(applicationContext.getString(R.string.msg_scan_save_retrying))
                return Result.retry()
            }
            val context = applicationContext
            val input = inputData
            // The scan now shows under "Unsaved scans", with this reason, until it is saved or discarded.
            sessionDirOf(input)?.let { session ->
                runCatching { File(session, SESSION_IMPORT_FAILED).writeText(AppStrings.storable(error)) }
            }
            notifications.taskFailed(context.getString(R.string.notify_scan_failed), MainActivity.ACTION_OPEN_KEPT_SCANS)
            operations.showMessage(
                UiMessage(
                    context.getString(R.string.msg_could_not_save_scan, outOfSpaceMessageRes(error)?.let { context.getString(it) } ?: error.message ?: context.getString(R.string.msg_unknown_error)),
                    actionLabel = context.getString(R.string.common_retry),
                    onAction = { enqueue(context, input) }
                )
            )
            return Result.success()
        }

        // Durable before anything else is announced: the text is read by work of its own that outlives this one.
        if (repository.hasPendingText(document.id)) ScanTextWorker.enqueue(applicationContext, document.id)
        sessionDirs.forEach { ImportDoneMarker.write(it, document.id) }
        // The document now holds its own copies; drop the scanner session's temporary captures at once. Done after the
        // notification, clipboard and messages, a failure or the process ending there left the saved scan also under
        // Unsaved scans (or ran the import again), so it could be saved twice (F293).
        sessionDirs.forEach { it.deleteRecursively() }
        FeedbackPrompts.recordCompletedScan(applicationContext)
        // Text scans copy their text instead; every other scan offers share/save straight away.
        if (mode == ScanMode.TEXT) copyRecognizedText(document, textFailure) else operations.offerScanSaved(document.id, inputData.getString(KEY_IMAGES_FOLDER))
        // Opens the document only if the user is still on a tab, or on the saving screen of this very scan; see ScanProApp.
        operations.requestOpenWhenIdle(document.id, sessionOf(tags))
        // Photos that could not be read were left out: say how many, so a shorter scan is never a surprise (S2).
        if (skippedPhotos > 0) operations.showMessage(skippedPhotosMessage(applicationContext, skippedPhotos))
        notifications.taskFinished(applicationContext.getString(R.string.notify_scan_saved), document.id)
        return Result.success(savedOutput(document.id))
    }

    /** "Extract text" scans put the recognised text on the clipboard so it can be pasted straight away; with none, the true reason is said. */
    private fun copyRecognizedText(document: ScanDocument, failure: TextFailure?) {
        val text = document.pages.sortedBy { it.position }.joinToString("\n\n") { it.ocrText.trim() }.trim()
        if (text.isBlank()) {
            // The script's name is used only by the message about its model.
            operations.showMessage(applicationContext.getString(noTextMessageRes(failure), applicationContext.getString(document.ocrScript.labelRes)))
            return
        }
        val clipboard = applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText(applicationContext.getString(R.string.msg_clip_extracted_text), text).apply {
            // Scans often hold IDs and account numbers; keep them out of the clipboard preview on Android 13+.
            description.extras = PersistableBundle().apply {
                putBoolean(
                    if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE",
                    true
                )
            }
        }
        clipboard.setPrimaryClip(clip)
        operations.showMessage(applicationContext.getString(R.string.msg_text_copied_to_clipboard))
    }

    companion object {
        internal const val KEY_URIS = "uris"
        /** Output of a run that saved the scan (or found it already saved): the document's id. Absent when nothing was saved. */
        internal const val KEY_DOCUMENT_ID = "document_id"

        /** The output of a run that saved the scan as document [id]. */
        internal fun savedOutput(id: String): Data = workDataOf(KEY_DOCUMENT_ID to id)

        /**
         * The output for a scan that was already saved by an earlier run (its session folder holds the marker with the
         * document's id), or null when none is: "Saving your scan" then still finds the document when it only sees this
         * run (the app was restarted, or the first run ended before WorkManager recorded it).
         */
        internal fun alreadySavedOutput(sessionDirs: List<File>): Data? =
            sessionDirs.firstNotNullOfOrNull { ImportDoneMarker.read(it) }?.let(::savedOutput)
        /**
         * The outlines in a request. With [detectCrops], a blank entry keeps its place as null ("find this page's
         * outline"); without it, entries are read as before (a blank one is the whole photo, a missing one is skipped).
         */
        internal fun cropsOf(raw: Array<String?>?, detectCrops: Boolean): List<CropQuad?> = when {
            raw == null -> emptyList()
            detectCrops -> raw.map { it?.takeIf(String::isNotBlank)?.let(JsonCodec::decodeCrop) }
            else -> raw.filterNotNull().map(JsonCodec::decodeCrop)
        }
        internal const val KEY_MODE = "mode"

        /** The run's progress: the page it is on and how many there are; see [SavingProgress]. */
        internal const val KEY_PROGRESS_PAGE = "progress_page"
        internal const val KEY_PROGRESS_OF = "progress_of"
        internal fun progressOf(progress: Data): SavingProgress? {
            val of = progress.getInt(KEY_PROGRESS_OF, 0)
            return if (of > 0) SavingProgress(progress.getInt(KEY_PROGRESS_PAGE, 1), of) else null
        }

        internal const val KEY_CROPS = "crops"
        internal const val KEY_FILTERS = "filters"
        /** Parallel to [KEY_URIS]: each page's review-slider adjustments as JSON, or an empty string for none. */
        internal const val KEY_ADJUSTMENTS = "adjustments"
        /** The document name typed on the review screen; absent when it is left to the automatic title. */
        internal const val KEY_TITLE = "title"
        /**
         * "1" when no outline was recorded for the photos (Save now of a scan kept with no record): the importer then
         * finds each page's outline itself, as the camera would have, instead of saving the whole photo.
         */
        internal const val KEY_DETECT_CROPS = "detect_crops"
        /** The folder chosen on the review screen; absent for none. */
        internal const val KEY_FOLDER = "folder"
        /**
         * Present when the Save step's "Images (JPG)" also wrote the pages as pictures: the name of the device folder they
         * went to (blank when it has none). Part of the request, so the Scan saved sheet says "Images" even when the
         * import runs after the app was restarted.
         */
        internal const val KEY_IMAGES_FOLDER = "images_folder"
        private const val MAX_AUTOMATIC_ATTEMPTS = 3
        /** The wait before an automatic retry, growing by the same amount each time (10 s, then 20 s): WorkManager's shortest. */
        internal const val RETRY_BACKOFF_MS = WorkRequest.MIN_BACKOFF_MILLIS

        /**
         * Whether a failed save is tried again by itself: up to [MAX_AUTOMATIC_ATTEMPTS] runs in all, and never for a
         * full phone, which the same work would only hit again after the wait ([attempt] counts from 0).
         */
        internal fun retriesAutomatically(error: Throwable, attempt: Int): Boolean =
            attempt < MAX_AUTOMATIC_ATTEMPTS - 1 && !isOutOfSpace(error)

        /**
         * What a Text scan saved without any text says: "No text found" only when every page was really read
         * ([failure] is null), otherwise why it could not be read.
         */
        internal fun noTextMessageRes(failure: TextFailure?): Int = when (failure) {
            null -> R.string.msg_no_text_found_in_scan
            TextFailure.MODEL_NOT_READY -> R.string.msg_ocr_model_downloading
            TextFailure.NO_PLAY_SERVICES -> R.string.msg_ocr_needs_play_services
            TextFailure.PLAY_SERVICES_OFF -> R.string.msg_ocr_play_services_off
            TextFailure.OTHER -> R.string.msg_scan_text_gave_up
        }

        /** "Saved. 2 pages could not be read and were left out." */
        internal fun skippedPhotosMessage(context: Context, count: Int): String =
            context.resources.getQuantityString(R.plurals.msg_scan_pages_skipped, count, count)

        /** "Saving scan: page 3 of 12…" for a scan of several pages; null for a single page, which keeps the opening line. */
        internal fun savingPageLabel(page: Int, of: Int, text: (Int, Int, Int) -> String): String? =
            if (of > 1 && page in 1..of) text(R.string.msg_saving_scan_page, page, of) else null

        /** "Finishing document scan…": the opening line of the import's notice and busy label. */
        internal fun startLabel(context: Context, mode: ScanMode): String =
            context.getString(R.string.msg_finishing_scan_progress, context.getString(mode.labelRes).lowercase())

        /** When the work was queued (elapsed real time) and on which boot, so a long hold-up can be told apart (W6-A). */
        internal const val KEY_QUEUED_AT_ELAPSED = "queued_at_elapsed"
        internal const val KEY_QUEUED_ON_BOOT = "queued_on_boot"

        /** [workInput] with the time it was queued, unless that would take it over WorkManager's size limit. */
        internal fun withQueuedTime(workInput: Data, elapsed: Long, boot: Int): Data = runCatching {
            Data.Builder().putAll(workInput).putLong(KEY_QUEUED_AT_ELAPSED, elapsed).putInt(KEY_QUEUED_ON_BOOT, boot).build()
                .also { it.toByteArray() }
        }.getOrDefault(workInput)

        /**
         * The work for one scan. Expedited (W6-A), so phones that hold back ordinary background work start it at once;
         * when the app's expedited quota is used up it runs as ordinary work instead of being refused. The retry wait is
         * short and even: the default (30 s, then 60 s) left a failing save silent for a minute and a half.
         */
        internal fun workRequest(workInput: Data, sessionKey: String, queuedAtElapsed: Long = 0L, queuedOnBoot: Int = -1) = OneTimeWorkRequestBuilder<ImportScanWorker>()
            .setInputData(if (queuedAtElapsed > 0) withQueuedTime(workInput, queuedAtElapsed, queuedOnBoot) else workInput)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setBackoffCriteria(BackoffPolicy.LINEAR, RETRY_BACKOFF_MS, TimeUnit.MILLISECONDS)
            .addTag(TAG)
            .addTag(SESSION_TAG_PREFIX + sessionKey)
            .build()
        /** Every import carries this tag, plus [SESSION_TAG_PREFIX] and its session folder's name. */
        const val TAG = "import-scan"
        const val SESSION_TAG_PREFIX = "import-scan-session:"

        /** The session key in a run's [tags] (see [workRequest]), or null when it has none. */
        internal fun sessionOf(tags: Set<String>): String? =
            tags.firstOrNull { it.startsWith(SESSION_TAG_PREFIX) }?.removePrefix(SESSION_TAG_PREFIX)

        private fun sessionDirOf(input: ImportRequest): File? =
            input.getString(KEY_REQUEST_FILE)?.let { File(it).parentFile }
                ?: input.getNullableStringArray(KEY_URIS)?.firstOrNull()?.let { File(it.toUri().path.orEmpty()).parentFile }

        /** Set instead of the page lists when they were too large for WorkManager: the file that holds them. */
        internal const val KEY_REQUEST_FILE = "request_file"

        /** The full request: the work's input itself, or the one saved at its [KEY_REQUEST_FILE]. */
        internal fun expand(input: Data): ImportRequest {
            val path = input.getString(KEY_REQUEST_FILE) ?: return ImportRequest.fromData(input)
            return runCatching { ImportRequest.readFile(File(path)) }.getOrNull() ?: ImportRequest.fromData(input)
        }

        fun inputFor(
            uris: List<Uri>,
            mode: ScanMode,
            crops: List<CropQuad>,
            filters: List<PageFilter>,
            adjustments: List<PageAdjustments?> = emptyList(),
            /** The name typed on the review screen; null or blank names the document automatically. */
            title: String? = null,
            /** The folder chosen on the review screen; null or blank saves it outside any folder. */
            folder: String? = null,
            /** The device folder the pages were also saved to as pictures (blank: no name of its own); null when they were not. */
            imagesFolder: String? = null
        ): ImportRequest = ImportRequest.Builder()
            .putStringArray(KEY_URIS, uris.map { it.toString() }.toTypedArray())
            .putString(KEY_MODE, mode.name)
            .putStringArray(KEY_CROPS, crops.map { JsonCodec.encodeCrop(it) }.toTypedArray())
            .putStringArray(KEY_FILTERS, filters.map { it.name }.toTypedArray())
            .putStringArray(KEY_ADJUSTMENTS, adjustments.map { it?.let(JsonCodec::encodeAdjustments) ?: "" }.toTypedArray())
            .apply { title?.trim()?.takeIf { it.isNotEmpty() }?.let { putString(KEY_TITLE, it) } }
            .apply { folder?.trim()?.takeIf { it.isNotEmpty() }?.let { putString(KEY_FOLDER, it) } }
            .apply { imagesFolder?.let { putString(KEY_IMAGES_FOLDER, it.trim()) } }
            .build()

        /**
         * Keeps a camera session whose photos could not be added to an existing document (Add page, Retake) under
         * "Unsaved scans", so they can still be saved as a scan, shared or discarded instead of being lost.
         * [error] is the reason shown there; null when the user stopped the job.
         * [letGo] when nothing uses the photos any more: the camera screen leaves its hold on them for the job that took
         * them (Add page, Retake, a tool), and a session still held is not listed.
         */
        fun keepUnsaved(input: ImportRequest, error: Throwable?, letGo: Boolean = false) {
            val sessionDir = sessionDirOf(input)?.takeIf { it.parentFile?.name == SESSION_ROOT && it.isDirectory } ?: return
            runCatching {
                File(sessionDir, SESSION_IMPORT_REQUEST).writeText(input.toJson())
                if (error != null) File(sessionDir, SESSION_IMPORT_FAILED).writeText(AppStrings.storable(error))
                // Last, so "Unsaved scans" never lists a session without its request.
                File(sessionDir, SESSION_PENDING_IMPORT).createNewFile()
            }
            if (letGo) letGoOfSession(input)
        }

        /** Ends the camera screen's hold on the session of [input], so "Unsaved scans" can list it. */
        fun letGoOfSession(input: ImportRequest) {
            sessionDirOf(input)?.takeIf { it.parentFile?.name == SESSION_ROOT }
                ?.let { ScanSessionClaims.release(it.name, ScanSessionClaims.SCREEN) }
        }

        /**
         * The scan's saved request at [requestFile] could not be read: its session folder gets the reason, so "Unsaved
         * scans" lists it with that reason (Retry there saves the photos as they were taken).
         */
        internal fun recordUnreadableRequest(requestFile: File) {
            val session = requestFile.parentFile?.takeIf { it.parentFile?.name == SESSION_ROOT && it.isDirectory } ?: return
            recordFailure(session, UserFacingException(R.string.msg_scan_request_unreadable))
        }

        /**
         * Some of the scan's photos are gone: each of [sessionDirs] that still holds a photo gets the reason, so the rest
         * show under "Unsaved scans" with it. True when any photo is left there.
         */
        internal fun recordMissingPhotos(sessionDirs: List<File>): Boolean {
            var left = false
            sessionDirs.filter { it.isDirectory }.forEach { session ->
                recordFailure(session, UserFacingException(R.string.msg_scan_photos_unavailable))
                if (session.listFiles().orEmpty().any { it.isFile && it.extension.equals("jpg", ignoreCase = true) }) left = true
            }
            return left
        }

        private fun recordFailure(session: File, reason: Throwable) {
            runCatching {
                File(session, SESSION_IMPORT_FAILED).writeText(AppStrings.storable(reason))
                // Last, so "Unsaved scans" never lists a session without its reason.
                File(session, SESSION_PENDING_IMPORT).createNewFile()
            }
        }

        /** Hand-overs run here, one at a time, so a tap on the main thread never waits for the disk (problem 16). */
        private val handOverExecutor: java.util.concurrent.Executor by lazy {
            java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "scan-hand-over").apply { isDaemon = true } }
        }

        /** One piece of work per session folder, so a repeated request for the same scan never imports it twice. */
        fun enqueue(context: Context, input: ImportRequest) {
            val manager = WorkManager.getInstance(context)
            val boot = BackgroundStopNotice.bootCount(context)
            enqueue(input, queuedOnBoot = boot) { key, request -> manager.enqueueUniqueWork("import-scan-$key", ExistingWorkPolicy.KEEP, request) }
        }

        /**
         * The same, with the two small files written (the pending marker and the request) and the work scheduled off the
         * main thread, in that order: [schedule] runs after the files exist. Until then the session is held, so "Unsaved
         * scans" does not list it as not finished.
         */
        internal fun enqueue(
            input: ImportRequest,
            executor: java.util.concurrent.Executor = handOverExecutor,
            queuedOnBoot: Int = -1,
            schedule: (sessionKey: String, work: androidx.work.OneTimeWorkRequest) -> Unit
        ) {
            val sessionDir = sessionDirOf(input)
            val sessionKey = sessionDir?.name ?: "scan"
            val inSession = sessionDir?.parentFile?.name == SESSION_ROOT
            // WorkManager refuses input over 10 KB, which a batch of about 60 pages passes (a path, crop, filter and
            // sliders per page). Then the work gets only the path of the request saved below.
            val workInput = input.toWorkData()
                ?: if (inSession) workDataOf(KEY_REQUEST_FILE to File(sessionDir, SESSION_IMPORT_REQUEST).absolutePath)
                else error("Scan import request too large and not in a scanner session")
            val request = workRequest(workInput, sessionKey, BackgroundStopNotice.elapsedNow(), queuedOnBoot)
            if (inSession) ScanSessionClaims.claim(sessionKey, ScanSessionClaims.HAND_OVER)
            val task = Runnable {
                try {
                    if (inSession) runCatching {
                        // Cleanup leaves a session with this marker alone until its import is done, and the request
                        // itself is kept beside the photos so the scan can be saved again from "Unsaved scans".
                        File(sessionDir, SESSION_PENDING_IMPORT).createNewFile()
                        File(sessionDir, SESSION_IMPORT_REQUEST).writeText(input.toJson())
                        // A new attempt: the scan leaves "Unsaved scans" until this one fails too.
                        File(sessionDir, SESSION_IMPORT_FAILED).delete()
                    }
                    schedule(sessionKey, request)
                } finally {
                    if (inSession) ScanSessionClaims.release(sessionKey, ScanSessionClaims.HAND_OVER)
                }
            }
            if (Looper.getMainLooper().thread == Thread.currentThread()) executor.execute(task) else task.run()
        }
    }
}
