package com.example.scanpro.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.scanpro.R
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.data.DocumentRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/**
 * The second half of saving a scan: the scan is already a document (pages and PDF on disk, the "Scan saved" sheet shown),
 * and this reads its text, then updates the document in place (searchable text, the PDF's text layer, and the name when the
 * text gives a better one and the user has not changed it). It is WorkManager work, so it survives the app closing or the
 * process ending (the note in the document's folder stays until the text is saved). It never marks the document as failed:
 * a page that cannot be read is tried again after a wait, and after the last try the document stays as saved with a
 * message. A model still downloading is waited for much longer than an ordinary failure ([ScanTextRetry]); missing Play
 * services is reported at once. The text read so far is saved every few pages, so a stop loses at most a few of them.
 */
@HiltWorker
class ScanTextWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: DocumentRepository,
    private val operations: OperationRunner,
    private val notifications: AppNotifications
) : CoroutineWorker(appContext, params) {

    /**
     * Stays ordinary (not expedited) work: the scan is already saved, and the expedited quota is kept for imports. A
     * stop by the system for a battery reason (Android 12+) is remembered for the one-time notice (W6-A).
     */
    override suspend fun doWork(): Result {
        runCatching { BackgroundStopNotice.deliver(applicationContext, operations, notifications) }
        return try {
            readText()
        } catch (stopped: CancellationException) {
            runCatching { BackgroundStopNotice.noteStop(applicationContext, this, notifications, expedited = false) }
            throw stopped
        }
    }

    private suspend fun readText(): Result {
        val id = inputData.getString(KEY_DOCUMENT_ID) ?: return Result.success()
        if (!repository.hasPendingText(id)) return Result.success()
        operations.setTextReading(id, true)
        try {
            val outcome = try {
                ScanTextRetry.outcomeOf(repository.readScanText(id))
            } catch (cancelled: CancellationException) {
                // A stop keeps the pages read so far (saved every few pages); the next run carries on after them.
                throw cancelled
            } catch (_: Throwable) {
                // Out of memory, a busy disk: nothing about the saved document changes.
                ScanTextRetry.Outcome.PAGES_FAILED
            }
            operations.libraryChanged()
            if (com.example.scanpro.data.PhoneCopySetting.isOn(applicationContext)) PhoneCopies.of(applicationContext).copyWaiting(id)
            return when (ScanTextRetry.decide(outcome, runAttemptCount)) {
                ScanTextRetry.Action.FINISH -> Result.success()
                ScanTextRetry.Action.RETRY -> Result.retry()
                ScanTextRetry.Action.GIVE_UP -> {
                    repository.giveUpPendingText(id)
                    // Said once, so the document is not left looking as if its text were still coming.
                    runCatching {
                        operations.showMessage(applicationContext.getString(ScanTextRetry.gaveUpMessageRes(outcome)))
                    }
                    Result.success()
                }
            }
        } finally {
            operations.setTextReading(id, false)
        }
    }

    companion object {
        internal const val KEY_DOCUMENT_ID = "document_id"
        const val TAG = "scan-text"
        /** The wait before the first retry; it doubles each time (30 s, 1 min, 2 min ... up to hours for a model still downloading). */
        internal const val RETRY_BACKOFF_MS = 30_000L

        /**
         * Documents saved with their text still to read (a [com.example.scanpro.data.TextPending] note in the folder) but
         * whose reading was never queued, because the app was closed between the save and the enqueue: queued again at
         * app start. [enqueue] keeps any work already queued, so a document is never read twice at once.
         */
        fun resumePending(context: Context) {
            pendingDocumentIds(java.io.File(context.filesDir, "documents")).forEach { enqueue(context, it) }
        }

        /** The documents under [root] whose folder holds the text-pending note. */
        internal fun pendingDocumentIds(root: java.io.File): List<String> =
            root.listFiles()?.filter { it.isDirectory && java.io.File(it, com.example.scanpro.data.TextPending.NAME).isFile }
                ?.map { it.name }?.sorted().orEmpty()

        /** One piece of work per document, so a repeated request never reads the same scan twice at once. */
        fun enqueue(context: Context, documentId: String) {
            val request = OneTimeWorkRequestBuilder<ScanTextWorker>()
                .setInputData(workDataOf(KEY_DOCUMENT_ID to documentId))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, RETRY_BACKOFF_MS, TimeUnit.MILLISECONDS)
                .addTag(TAG)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("scan-text-$documentId", ExistingWorkPolicy.KEEP, request)
        }
    }
}

/** What a run of [ScanTextWorker] found and what to do about it: kept apart from WorkManager so it can be tested on its own. */
internal object ScanTextRetry {
    enum class Outcome { DONE, PAGES_FAILED, MODEL_NOT_READY, NO_PLAY_SERVICES, PLAY_SERVICES_OFF }
    enum class Action { FINISH, RETRY, GIVE_UP }

    /** Runs in all for ordinary failures (a busy disk, out of memory), then the document stays as saved. */
    const val PAGE_ATTEMPTS = 4

    /** Runs in all while a recognition model downloads: with the doubling wait that is about four hours. */
    const val MODEL_ATTEMPTS = 10

    fun outcomeOf(result: com.example.scanpro.data.TextReadResult): Outcome = when {
        result.needsPlayServices -> Outcome.NO_PLAY_SERVICES
        result.playServicesOff -> Outcome.PLAY_SERVICES_OFF
        result.modelNotReady -> Outcome.MODEL_NOT_READY
        result.failed > 0 -> Outcome.PAGES_FAILED
        else -> Outcome.DONE
    }

    /** [attempt] is WorkManager's run attempt count, from 0 for the first run. */
    fun decide(outcome: Outcome, attempt: Int): Action = when (outcome) {
        Outcome.DONE -> Action.FINISH
        Outcome.NO_PLAY_SERVICES, Outcome.PLAY_SERVICES_OFF -> Action.GIVE_UP
        Outcome.PAGES_FAILED -> if (attempt < PAGE_ATTEMPTS - 1) Action.RETRY else Action.GIVE_UP
        Outcome.MODEL_NOT_READY -> if (attempt < MODEL_ATTEMPTS - 1) Action.RETRY else Action.GIVE_UP
    }

    /** What the user is told when the text is given up, naming the cause when they can do something about it. */
    fun gaveUpMessageRes(outcome: Outcome): Int = when (outcome) {
        Outcome.NO_PLAY_SERVICES -> R.string.msg_ocr_needs_play_services
        Outcome.PLAY_SERVICES_OFF -> R.string.msg_ocr_play_services_off
        else -> R.string.msg_scan_text_gave_up
    }
}
