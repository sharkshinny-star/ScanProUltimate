package com.example.scanpro.feature.trash

import android.content.Context
import android.net.Uri
import com.example.scanpro.data.FileRecycleBin
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.data.TrashClock
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.scanpro.R
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.operations.OperationSkipped
import com.example.scanpro.data.DEFAULT_TRASH_RETENTION_DAYS
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.DocumentRepository
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.work.DateReminders
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import com.example.scanpro.core.security.FolderLock
import kotlinx.coroutines.flow.combine

@HiltViewModel
class TrashViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: DocumentRepository,
    private val operations: OperationRunner,
    private val library: DocumentLibrary,
    private val folderLock: FolderLock,
    settings: SettingsStore,
    private val fileBin: FileRecycleBin,
    private val toolResults: ToolResultsStore
) : ViewModel() {
    /** Earlier versions of files, kept when a save replaced the original (plan A3); [loaded] as in [Listing]. */
    data class FileListing(val entries: List<FileRecycleBin.Entry> = emptyList(), val loaded: Boolean = false)

    val files: StateFlow<FileListing> = combine(fileBin.loaded, fileBin.entries) { loaded, _ ->
        // Read here for the same reason as in [listing]: set before the flag.
        FileListing(fileBin.entries.value, loaded)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, FileListing(fileBin.entries.value, fileBin.loaded.value))

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val days = settings.trashRetentionDays.first()
            if (!TrashClock.jumpedAhead(context)) fileBin.purgeExpired(days) else fileBin.refresh()
        }
    }

    val retentionDays: StateFlow<Int> = settings.trashRetentionDays
        .stateIn(viewModelScope, SharingStarted.Eagerly, DEFAULT_TRASH_RETENTION_DAYS)
    /**
     * Trashed documents, without those from closed locked folders (they show again once the folder is opened). [loaded] is
     * false until the bin and the folder locks have been read: a document may then be missing only because of that, so a
     * dialog restored with the screen waits for it (R379).
     */
    data class Listing(val documents: List<DocumentSummary> = emptyList(), val loaded: Boolean = false)

    val listing: StateFlow<Listing> = combine(library.trashLoaded, library.trash, folderLock.hidden) { loaded, _, hidden ->
        // The list is read here, not taken from the combine: it is set before the flag, so it can never be the older one.
        Listing(library.trash.value.filterNot { FolderLock.hides(hidden, it.folderName) }, loaded && FolderLock.isKnown(hidden))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Listing())
    private fun visibleDocuments(): List<DocumentSummary> = listing.value.documents
    val busy: StateFlow<Boolean> = operations.busy
    // A document deleted for ever takes its date reminders with it (created on first use: WorkManager is not touched before).
    private val reminders by lazy { DateReminders(context) }

    // Like Empty and Restore all below, one document is acted on only while the user can see it: a folder re-locked while
    // a dialog stayed open hides the document, and it is then skipped instead of being restored or deleted unseen.
    private fun requireVisible(id: String) { if (visibleDocuments().none { it.id == id }) throw OperationSkipped(null) }
    fun restore(id: String) = operations.run(null, context.getString(R.string.msg_file_restored)) {
        requireVisible(id)
        repository.restore(id)
    }
    fun deleteForever(id: String) = operations.run(null, context.getString(R.string.msg_document_permanently_deleted)) {
        requireVisible(id)
        repository.deleteForever(id)
        reminders.cancelAll(id)
    }
    // Empty and Restore all act on what the user can see: hidden documents of locked folders are never deleted unseen.
    fun emptyTrash() = operations.run(context.getString(R.string.msg_emptying_recycle_bin), context.getString(R.string.msg_recycle_bin_emptied)) {
        withContext(Dispatchers.IO) { fileBin.clear() }
        val visible = visibleDocuments()
        val gone = if (visible.size == library.trash.value.size) library.trash.value.map { it.id }.also { repository.emptyTrash() }
        else visible.map { it.id }.also { ids -> ids.forEach { repository.deleteForever(it) } }
        reminders.cancelAll(gone)
    }
    fun restoreAll() = operations.run(context.getString(R.string.trash_msg_restoring_all), context.getString(R.string.trash_msg_all_restored)) {
        visibleDocuments().forEach { repository.restore(it.id) }
    }

    /**
     * Writes the earlier version back over the file it came from; the version the file has now goes into the bin, so
     * nothing is lost. A file that cannot be written to any more (an outside file whose permission ended) gets the
     * earlier version as a new file in Made with tools instead.
     */
    fun restoreFile(entry: FileRecycleBin.Entry) = operations.run(null, null) {
        val message = withContext(Dispatchers.IO) {
            val uri = Uri.parse(entry.originalUri)
            val ownFile = uri.scheme == "file" && uri.path?.let { insideAppFiles(File(it)) } == true
            val writable = uri.scheme == "content" || ownFile
            val outcome = if (!writable) FileRecycleBin.Restore.NOT_WRITABLE else fileBin.restore(
                entry,
                readCurrent = { runCatching { context.contentResolver.openInputStream(uri) }.getOrNull() },
                writeOriginal = { context.contentResolver.openOutputStream(uri, "wt") }
            )
            when (outcome) {
                FileRecycleBin.Restore.RESTORED -> context.getString(R.string.trash_file_restored)
                FileRecycleBin.Restore.FAILED -> context.getString(R.string.trash_file_restore_failed)
                FileRecycleBin.Restore.NOT_WRITABLE -> {
                    val staged = File(context.cacheDir, "restored_${entry.id}").apply { mkdirs() }
                    val copy = File(staged, entry.name.ifBlank { "PDF.pdf" })
                    try {
                        entry.file.copyTo(copy, overwrite = true)
                        val kept = toolResults.keep(copy)
                        if (kept == copy) context.getString(R.string.trash_file_restore_failed)
                        else { fileBin.delete(entry); context.getString(R.string.trash_file_restored_copy, kept.name) }
                    } finally {
                        staged.deleteRecursively()
                    }
                }
            }
        }
        operations.showMessage(message)
    }

    fun deleteFileForever(entry: FileRecycleBin.Entry) = operations.run(null, context.getString(R.string.trash_file_deleted)) {
        withContext(Dispatchers.IO) { fileBin.delete(entry) }
    }

    private fun insideAppFiles(file: File): Boolean = runCatching {
        file.canonicalPath.startsWith(context.filesDir.canonicalPath + File.separator) && file.isFile
    }.getOrDefault(false)
}
