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
 * a page that cannot be read is tried again after a wait, and after the last try the document stays as saved.
 */
@HiltWorker
class ScanTextWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: DocumentRepository,
    private val operations: OperationRunner
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_DOCUMENT_ID) ?: return Result.success()
        if (!repository.hasPendingText(id)) return Result.success()
        operations.setTextReading(id, true)
        try {
            val failed = try {
                repository.finishScanText(id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Out of memory, a busy disk, a model still downloading: nothing about the saved document changes.
                -1
            }
            operations.libraryChanged()
            if (failed == 0) return Result.success()
            if (runAttemptCount < MAX_ATTEMPTS - 1) return Result.retry()
            repository.giveUpPendingText(id)
            return Result.success()
        } finally {
            operations.setTextReading(id, false)
        }
    }

    companion object {
        internal const val KEY_DOCUMENT_ID = "document_id"
        const val TAG = "scan-text"
        /** Runs in all, then the document stays as saved (the owner can still use Run OCR again). */
        internal const val MAX_ATTEMPTS = 4
        internal const val RETRY_BACKOFF_MS = 20_000L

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
                .setBackoffCriteria(BackoffPolicy.LINEAR, RETRY_BACKOFF_MS, TimeUnit.MILLISECONDS)
                .addTag(TAG)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("scan-text-$documentId", ExistingWorkPolicy.KEEP, request)
        }
    }
}
