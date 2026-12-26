package com.example.scanpro.feature.settings

import com.example.scanpro.core.launchPreferenceWrite
import android.content.Context
import android.content.res.Resources
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.scanpro.R
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.notifications.HydrationSchedule
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.operations.UiMessage
import com.example.scanpro.data.DEFAULT_TRASH_RETENTION_DAYS
import com.example.scanpro.data.DEFAULT_NOTIFY_FINISHED
import com.example.scanpro.data.DEFAULT_NOTIFY_FAILURES
import com.example.scanpro.data.DEFAULT_NOTIFY_TRASH
import com.example.scanpro.data.DEFAULT_NOTIFY_BACKUP
import com.example.scanpro.data.DEFAULT_HYDRATION_REMINDERS
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.DocumentRepository
import com.example.scanpro.data.UnfinishedImports
import com.example.scanpro.data.RestoreOutcome
import com.example.scanpro.data.BackupOutcome
import com.example.scanpro.data.BackupPreview
import com.example.scanpro.data.DuplicateChoice
import com.example.scanpro.data.FolderRestoreOutcome
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.LockAfter
import com.example.scanpro.model.OcrScript
import com.example.scanpro.data.OversizedPdfs
import com.example.scanpro.core.util.formatBytes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.model.AccentPalette
import com.example.scanpro.model.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.DEFAULT_REVIEW_MODE
import com.example.scanpro.model.ReviewMode
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.ScannerEngine
import com.example.scanpro.work.HydrationReminders
import kotlinx.coroutines.flow.combine

/**
 * Whether the "Free up space" card is shown: there is something to free, and the user has not closed it, or has but a
 * clearly larger amount (100 MB and half as much again) could be freed now than when they closed it.
 * [dismissedAt] is the amount the card showed when closed, or negative if it never was.
 */
internal fun freeSpaceOffer(found: OversizedPdfs?, dismissedAt: Long): OversizedPdfs? =
    found?.takeIf { dismissedAt < 0 || it.estimatedBytes > dismissedAt + dismissedAt / 2 + 100_000_000L }

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsStore,
    private val repository: DocumentRepository,
    private val operations: OperationRunner,
    private val notifications: AppNotifications,
    private val hydration: HydrationReminders,
    private val toolResults: ToolResultsStore,
    library: DocumentLibrary
) : ViewModel() {
    val busy: StateFlow<Boolean> = operations.busy

    // PDFs written by older versions are several times larger than needed; null while none are (or before the check ends).
    private val _reclaimable = MutableStateFlow<OversizedPdfs?>(null)
    val reclaimable: StateFlow<OversizedPdfs?> = _reclaimable

    // O15: half-finished imports and the room they take; null while there are none (or before the count ends).
    private val _unfinishedImports = MutableStateFlow<UnfinishedImports?>(null)
    val unfinishedImports: StateFlow<UnfinishedImports?> = _unfinishedImports

    private suspend fun refreshReclaimable() {
        _reclaimable.value = runCatching { repository.oversizedPdfs() }.getOrNull()?.takeIf { it.count > 0 }
    }

    init {
        viewModelScope.launch { refreshReclaimable() }
        viewModelScope.launch { refreshUnfinishedImports() }
    }

    private suspend fun refreshUnfinishedImports() {
        _unfinishedImports.value = runCatching { repository.unfinishedImportUsage() }.getOrNull()?.takeIf { it.count > 0 }
    }

    /** Deletes the half-finished imports; called only from the confirmation dialog (never automatically, O15). */
    fun deleteUnfinishedImports() {
        operations.enqueue(context.getString(R.string.settings_ux3_leftovers_deleting), null) {
            try {
                val count = repository.deleteUnfinishedImports()
                operations.showMessage(context.resources.getQuantityString(R.plurals.settings_ux3_leftovers_deleted, count, count))
            } finally {
                refreshUnfinishedImports()
            }
        }
    }

    /**
     * What to offer: the reclaimable PDFs, unless the user closed the card and not much more has piled up since
     * (it returns when at least 100 MB and half as much again could be freed).
     */
    val freeSpaceOffer: StateFlow<OversizedPdfs?> = combine(_reclaimable, settings.freeSpaceDismissedBytes, ::freeSpaceOffer)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The user closed the card: stay quiet about the amount it showed. */
    fun dismissFreeSpace() {
        val shown = _reclaimable.value?.estimatedBytes ?: return
        viewModelScope.launchPreferenceWrite { settings.setFreeSpaceDismissedBytes(shown) }
    }

    /** Rebuilds the oversized PDFs compactly. Every page and the searchable text stay; a PDF is only replaced by a smaller one. */
    fun freeUpSpace() {
        _freeingUp.value = true
        operations.enqueue(context.getString(R.string.settings_free_space_running), null) {
            try {
                val freed = repository.compactPdfs()
                refreshReclaimable()
                operations.showMessage(context.getString(R.string.settings_free_space_done, formatBytes(context, freed)))
            } finally {
                _freeingUp.value = false
            }
        }
    }

    // True from the tap until the rebuild ends, so the button can say what it is doing (it can take a minute or two).
    private val _freeingUp = MutableStateFlow(false)
    val freeingUp: StateFlow<Boolean> = _freeingUp

    /** Writes every document as an encrypted package into the folder the user picked; see DocumentRepository.backupAll. */
    fun backupAll(folder: Uri, password: String) {
        operations.enqueue(context.getString(R.string.settings_backup_running), null) {
            val outcome = repository.backupAll(folder, password, listedFolders = settings.listedFolders.first().toList())
            // An empty library writes nothing, and a backup that skipped documents is not complete (m6): neither is
            // shown as "last backed up" (the message names how many were skipped).
            if (backupIsComplete(outcome.items, outcome.skipped)) settings.recordBackup()
            operations.showMessage(backupDoneMessage(context.resources, outcome))
        }
    }

    /** Looks for scans stored on the device that have no record, and adds them back to the library. */
    fun recoverLibrary() {
        operations.enqueue(context.getString(R.string.settings_recover_running), null) {
            val count = try { repository.recoverOrphanedDocuments() } finally { refreshUnfinishedImports() }
            operations.showMessage(
                if (count == 0) context.getString(R.string.settings_recover_none)
                else context.resources.getQuantityString(R.plurals.settings_recover_done, count, count)
            )
        }
    }

    /** Restores one encrypted package as a new document, with a snackbar action that opens it. */
    fun restoreBackup(file: Uri, password: String) {
        operations.enqueue(context.getString(R.string.settings_restore_running), null) {
            when (val outcome = repository.restoreBackup(file, password)) {
                is RestoreOutcome.Document -> {
                    val restored = outcome.document
                    operations.showMessage(
                        UiMessage(
                            context.getString(R.string.settings_restore_done, restored.title),
                            actionLabel = context.getString(R.string.lib_card_open),
                            // Named: a trailing lambda would bind to onDismiss, the last parameter.
                            onAction = { operations.requestOpenDocument(restored.id) }
                        )
                    )
                }
                // The names of the empty folders: the new ones are listed again (a name already there is kept as it is).
                is RestoreOutcome.Folders -> {
                    val before = settings.listedFolders.first().map { it.lowercase() }.toSet()
                    val added = outcome.names.count { it.lowercase() !in before }
                    outcome.names.forEach { settings.addListedFolder(it) }
                    operations.showMessage(
                        if (added == 0) context.getString(R.string.r4x_restore_folders_present)
                        else context.resources.getQuantityString(R.plurals.r4x_restore_folders, added, added)
                    )
                }
                // U32: the files the tools had made, back in the tool results list.
                is RestoreOutcome.ToolResults -> {
                    toolResults.refresh()
                    operations.showMessage(
                        if (outcome.added == 0) context.getString(R.string.toolbackup_ux3_all_present)
                        else context.resources.getQuantityString(R.plurals.toolbackup_ux3_restored, outcome.added, outcome.added)
                    )
                }
            }
        }
    }

    /**
     * H12: a backup folder read and waiting for the person's answer ("Restore 42 documents (180 MB) from 12 Dec 2026"),
     * with the password typed for it; null when no restore is being asked about. Cleared when it is answered or closed.
     */
    private val _folderRestore = MutableStateFlow<PendingFolderRestore?>(null)
    val folderRestore: StateFlow<PendingFolderRestore?> = _folderRestore

    /** H12: lists the picked folder and reads its summary; the answer comes back as [folderRestore]. */
    fun previewBackupFolder(folder: Uri, password: String) {
        operations.enqueue(context.getString(R.string.r7_restore_reading), null) {
            val files = repository.listBackupFolder(folder)
            val preview = repository.previewBackupFolder(files, password)
            _folderRestore.value = PendingFolderRestore(preview, password)
        }
    }

    fun cancelFolderRestore() { _folderRestore.value = null }

    /** H12: restores the folder read by [previewBackupFolder], then says what happened, counted. */
    fun restoreBackupFolder(choice: DuplicateChoice) {
        val pending = _folderRestore.value ?: return
        _folderRestore.value = null
        operations.enqueue(context.getString(R.string.settings_restore_running), null) {
            val outcome = repository.restoreBackupFolder(pending.preview.files, pending.password, choice)
            if (outcome.folders.isNotEmpty()) outcome.folders.forEach { settings.addListedFolder(it) }
            if (outcome.toolResults > 0) toolResults.refresh()
            operations.showMessage(folderRestoreMessage(context.resources, outcome))
        }
    }

    /** When the library was last backed up (0 if never), for the line at the top of Backup. */
    val lastBackupAt: StateFlow<Long> = settings.lastBackupAt.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)
    val pdfQuality = settings.pdfQuality.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PdfQuality.HIGH)
    val autoTitle = settings.autoTitle.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    val appLock = settings.appLock.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val themeMode = settings.themeMode.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemeMode.LIGHT)
    val dynamicColor = settings.dynamicColor.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val documentCount: StateFlow<Int> = library.overview.map { it.documentCount }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), library.overview.value.documentCount)
    /** Files the tools made: they are backed up too, so with no documents there can still be something to back up. */
    val toolResultCount: StateFlow<Int> = toolResults.items.map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), toolResults.items.value.size)
    val trashCount: StateFlow<Int> = library.trash.map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), library.trash.value.size)
    val storageBytes: StateFlow<Long> = library.storageBytes

    fun setPdfQuality(value: PdfQuality) { viewModelScope.launchPreferenceWrite { settings.setPdfQuality(value) } }
    fun setAutoTitle(value: Boolean) { viewModelScope.launchPreferenceWrite { settings.setAutoTitle(value) } }
    val appLockAfter = settings.appLockAfter.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LockAfter.DEFAULT)
    fun setAppLockAfter(value: LockAfter) { viewModelScope.launchPreferenceWrite { settings.setAppLockAfter(value) } }
    /** Settings > Privacy > Remember searches (H24); off also clears the stored searches. */
    val rememberSearches = settings.rememberSearches.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    fun setRememberSearches(value: Boolean) { viewModelScope.launchPreferenceWrite { settings.setRememberSearches(value) } }
    fun clearRecentSearches() { viewModelScope.launchPreferenceWrite { settings.clearRecentSearches() } }
    val namePattern = settings.namePattern.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")
    fun setNamePattern(value: String) { viewModelScope.launchPreferenceWrite { settings.setNamePattern(value) } }
    fun setThemeMode(value: ThemeMode) { viewModelScope.launchPreferenceWrite { settings.setThemeMode(value) } }
    fun setDynamicColor(value: Boolean) { viewModelScope.launchPreferenceWrite { settings.setDynamicColor(value) } }
    val accentPalette = settings.accentPalette.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccentPalette.INDIGO)
    fun setAccentPalette(value: AccentPalette) { viewModelScope.launchPreferenceWrite { settings.setAccentPalette(value) } }
    val homeTips = settings.homeTips.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    fun setHomeTips(value: Boolean) { viewModelScope.launchPreferenceWrite { settings.setHomeTips(value) } }
    val trashRetentionDays = settings.trashRetentionDays.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DEFAULT_TRASH_RETENTION_DAYS)
    val defaultOcrScript = settings.defaultOcrScript.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OcrScript.LATIN)
    fun setTrashRetentionDays(value: Int) { viewModelScope.launchPreferenceWrite { settings.setTrashRetentionDays(value) } }
    fun setDefaultOcrScript(value: OcrScript) { viewModelScope.launchPreferenceWrite { settings.setDefaultOcrScript(value) } }

    val defaultScanMode = settings.defaultScanMode.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScanMode.DOCUMENT.name)
    fun setDefaultScanMode(value: String) { viewModelScope.launchPreferenceWrite { settings.setDefaultScanMode(value) } }
    val defaultFilter = settings.defaultFilter.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun setDefaultFilter(value: PageFilter?) { viewModelScope.launchPreferenceWrite { settings.setDefaultFilter(value) } }
    val scannerEngine = settings.scannerEngine.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), com.example.scanpro.data.DEFAULT_SCANNER_ENGINE)
    fun setScannerEngine(value: ScannerEngine) { viewModelScope.launchPreferenceWrite { settings.setScannerEngine(value) } }
    val reviewMode = settings.reviewMode.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DEFAULT_REVIEW_MODE)
    fun setReviewMode(value: ReviewMode) { viewModelScope.launchPreferenceWrite { settings.setReviewMode(value) } }

    val notifyFinished = settings.notifyFinished.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DEFAULT_NOTIFY_FINISHED)
    val notifyFailures = settings.notifyFailures.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DEFAULT_NOTIFY_FAILURES)
    val notifyTrash = settings.notifyTrash.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DEFAULT_NOTIFY_TRASH)
    val notifyBackup = settings.notifyBackup.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DEFAULT_NOTIFY_BACKUP)
    fun setNotifyFinished(value: Boolean) { viewModelScope.launchPreferenceWrite { settings.setNotifyFinished(value) } }
    fun setNotifyFailures(value: Boolean) { viewModelScope.launchPreferenceWrite { settings.setNotifyFailures(value) } }
    fun setNotifyTrash(value: Boolean) { viewModelScope.launchPreferenceWrite { settings.setNotifyTrash(value) } }
    fun setNotifyBackup(value: Boolean) { viewModelScope.launchPreferenceWrite { settings.setNotifyBackup(value) } }
    val notifyWater = settings.hydrationReminders.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DEFAULT_HYDRATION_REMINDERS)
    /** Through [com.example.scanpro.work.HydrationReminders], so the queued reminder starts or stops with the switch. */
    fun setNotifyWater(value: Boolean) { viewModelScope.launchPreferenceWrite { hydration.setEnabled(value) } }
    val waterTiming = settings.hydrationTiming.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HydrationSchedule.Timing())
    fun setWaterTiming(value: HydrationSchedule.Timing) { viewModelScope.launchPreferenceWrite { hydration.setTiming(value) } }
    /** Whether Android lets the app post notifications at all (permission and the app-wide switch). */
    fun canPostNotifications(): Boolean = notifications.canPost()
    fun notificationSettingsIntent() = notifications.systemSettingsIntent()
}

/** H12: a read backup folder and the password typed for it, kept only until the person answers. */
data class PendingFolderRestore(val preview: BackupPreview, val password: String) {
    override fun toString() = "PendingFolderRestore(files=${preview.files.size})"
}

/** H12: what a folder restore did, as one message; ends with the no-space message when a package did not fit. */
internal fun folderRestoreMessage(res: Resources, outcome: FolderRestoreOutcome): String {
    val parts = mutableListOf(res.getQuantityString(R.plurals.r7_restore_done_restored, outcome.restored, outcome.restored))
    if (outcome.replaced > 0) parts += res.getQuantityString(R.plurals.r7_restore_done_replaced, outcome.replaced, outcome.replaced)
    if (outcome.skippedDuplicates > 0) parts += res.getQuantityString(R.plurals.r7_restore_done_skipped, outcome.skippedDuplicates, outcome.skippedDuplicates)
    if (outcome.toolResults > 0) parts += res.getQuantityString(R.plurals.toolbackup_ux3_restored, outcome.toolResults, outcome.toolResults)
    if (outcome.failed > 0) parts += res.getQuantityString(R.plurals.r7_restore_done_failed, outcome.failed, outcome.failed)
    if (outcome.noRoom > 0) parts += res.getString(R.string.err_backup_no_space)
    return parts.joinToString(" ")
}

/** The message names this many items that are too large; the count covers the rest. */
private const val MAX_NAMED_TOO_LARGE = 3

/** What a backup wrote, as one message; tool results without any document are named on their own, not as "0 documents". */
internal fun backupDoneMessage(res: Resources, outcome: BackupOutcome): String {
    val (written, skipped, tools) = outcome
    val parts = mutableListOf<String>()
    if (written == 0 && tools > 0) parts += res.getQuantityString(R.plurals.toolbackup_backed_up_only, tools, tools)
    else {
        parts += res.getQuantityString(R.plurals.settings_backup_done, written, written)
        // U32: the tool results went in too.
        if (tools > 0) parts += res.getQuantityString(R.plurals.toolbackup_ux3_backed_up_too, tools, tools)
    }
    val withoutOriginals = outcome.withoutOriginals
    if (withoutOriginals > 0) parts += res.getQuantityString(R.plurals.settings_backup_without_originals, withoutOriginals, withoutOriginals)
    val tooLarge = outcome.tooLarge
    if (tooLarge.isNotEmpty()) {
        val names = tooLarge.take(MAX_NAMED_TOO_LARGE).joinToString(", ") + if (tooLarge.size > MAX_NAMED_TOO_LARGE) ", …" else ""
        parts += res.getQuantityString(R.plurals.settings_backup_too_large, tooLarge.size, tooLarge.size, names)
    }
    val unreadable = skipped - tooLarge.size
    if (unreadable > 0) parts += res.getQuantityString(R.plurals.settings_backup_skipped, unreadable, unreadable)
    return parts.joinToString(" ")
}

/** m6: a backup counts for "Last backed up" only when it wrote something and skipped nothing. */
internal fun backupIsComplete(written: Int, skipped: Int): Boolean = written > 0 && skipped == 0
