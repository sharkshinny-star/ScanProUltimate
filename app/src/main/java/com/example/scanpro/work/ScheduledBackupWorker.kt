package com.example.scanpro.work

import android.content.Context
import android.provider.DocumentsContract
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.scanpro.backup.ScheduledBackupFolders
import com.example.scanpro.backup.ScheduledBackupStatus
import com.example.scanpro.backup.ScheduledBackupStore
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.data.DocumentRepository
import com.example.scanpro.data.SettingsStore
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import android.net.Uri

/**
 * R152: the encrypted backup on a schedule, into the folder the user chose with the system picker. On-device only:
 * no network, no account. Each run goes into a new dated folder; the oldest of this app's own folders are removed
 * beyond [ScheduledBackupFolders.KEEP] (after a partial run the last complete run's folder is kept too). Not measured on a phone (PHONE_PASS).
 */
@HiltWorker
class ScheduledBackupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: DocumentRepository,
    private val settings: SettingsStore,
    private val notifications: AppNotifications
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val store = ScheduledBackupStore(applicationContext)
        val state = store.state()
        val folder = state.folder
        if (!state.enabled || folder == null) return Result.success()
        val granted = applicationContext.contentResolver.persistedUriPermissions.any { it.uri == folder && it.isWritePermission }
        if (!granted) { store.record(ScheduledBackupStatus.FOLDER_LOST); tell(AppNotifications.BackupProblem.FOLDER_LOST); return Result.success() }
        val password = try {
            store.password()
        } catch (_: Exception) {
            // The Keystore did not answer; the password may still be readable in a few minutes. Not for ever, though:
            // after the last attempt it is reported as lost.
            if (runAttemptCount < MAX_KEYSTORE_RETRIES) return Result.retry()
            null
        }
        if (password == null) { store.record(ScheduledBackupStatus.PASSWORD_LOST); tell(AppNotifications.BackupProblem.PASSWORD_LOST); return Result.success() }
        if (!repository.hasAnythingToBackUp()) return Result.success()
        // A foreground job (as ImportScanWorker, R95), so a large library is not stopped at the ten-minute job limit.
        // Refused when the system allows no foreground start now (Android 12 and later, app in the background): it then
        // runs as ordinary background work, as before, and a stopped run is recorded as failed below.
        runCatching {
            setForeground(
                com.example.scanpro.core.operations.OperationForegroundService.workerForeground(
                    applicationContext, applicationContext.getString(com.example.scanpro.R.string.settings_backup_running)
                )
            )
        }
        return try {
            // F632: a run the system stopped goes on in its folder; the folder and the time recorded are those of the
            // run's start, so the name kept as "last complete" matches the folder.
            val run = store.run()
            val now = run.startedAt
            val outcome = repository.backupAll(folder, password, subfolder = ScheduledBackupFolders.nameFor(now), resume = run, listedFolders = settings.listedFolders.first().toList())
            val withoutOriginals = run.withoutOriginals
            store.clearRun()
            // Skipped documents: keep the last complete run's folder, it may hold the only good copy (BUG-data-1),
            // but still prune the rest so a document that never reads does not grow the folder without limit.
            runCatching { prune(folder, protect = ScheduledBackupFolders.toProtect(outcome, state), current = ScheduledBackupFolders.nameFor(now)) }
            if (ScheduledBackupFolders.shouldPrune(outcome)) {
                store.record(ScheduledBackupStatus.OK, now, withDocuments = outcome.written > 0, withoutOriginals = withoutOriginals)
                notifications.clearScheduledBackupProblem()
            } else {
                store.record(ScheduledBackupStatus.PARTIAL, now, withoutOriginals = withoutOriginals)
            }
            if (outcome.items > 0) settings.recordBackup(now)
            Result.success()
        } catch (cancelled: CancellationException) {
            // The system stopped the run (a long library can pass the ten-minute limit): do not keep showing the old OK.
            // F633: with a run on record it will go on where it stopped, and the status says so.
            store.record(if (store.run().folder != null) ScheduledBackupStatus.PAUSED else ScheduledBackupStatus.FAILED)
            throw cancelled
        } catch (error: Exception) {
            // A failed run is not gone on with: the next one starts in a new folder.
            store.clearRun()
            store.record(ScheduledBackupStatus.FAILED)
            tell(AppNotifications.BackupProblem.FAILED)
            // A full folder or a revoked grant will not fix itself within minutes: wait for the next period.
            Result.success()
        }
    }

    /** Says so outside the app too (S7); a notice that cannot be posted never changes the run's result. */
    private suspend fun tell(problem: AppNotifications.BackupProblem) {
        try {
            notifications.scheduledBackupProblem(problem)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
    }

    private fun prune(tree: Uri, protect: String?, current: String) {
        val resolver = applicationContext.contentResolver
        val parentId = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val found = mutableMapOf<String, String>()
        resolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) found[c.getString(1)] = c.getString(0)
            }
        }
        ScheduledBackupFolders.toPrune(found.keys.toList(), protect = protect, current = current).forEach { name ->
            // The name alone is not proof the folder is ours: one that holds anything but backup files is the
            // person's own and is left alone. If it cannot be read, it is left alone too.
            val id = found.getValue(name)
            val ours = runCatching {
                var onlyBackups = true
                resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        if (c.getString(1) == DocumentsContract.Document.MIME_TYPE_DIR || !c.getString(0).orEmpty().contains(".scanpro")) onlyBackups = false
                    }
                } ?: run { onlyBackups = false }
                onlyBackups
            }.getOrDefault(false)
            if (ours) runCatching { DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, id)) }
        }
    }

    internal companion object { const val MAX_KEYSTORE_RETRIES = 3 }
}
