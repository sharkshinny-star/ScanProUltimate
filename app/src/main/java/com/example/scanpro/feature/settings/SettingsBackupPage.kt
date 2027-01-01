package com.example.scanpro.feature.settings

import com.example.scanpro.core.ui.launchOrExplain
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.FolderDelete
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.data.UnfinishedImports
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import com.example.scanpro.backup.EncryptedDocumentPackage
import com.example.scanpro.core.designsystem.PasswordInputDialog
import com.example.scanpro.data.TRASH_RETENTION_CHOICES
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Immutable
import com.example.scanpro.core.ui.DecisionAction
import com.example.scanpro.core.ui.DecisionSheet
import com.example.scanpro.core.ui.DecisionStyle
import com.example.scanpro.data.BackupPreview
import com.example.scanpro.data.DuplicateChoice
import com.example.scanpro.feature.tools.ChoiceCards
import com.example.scanpro.feature.tools.ChoiceOption
import com.example.scanpro.feature.tools.choiceUsesCards
import androidx.compose.ui.platform.LocalDensity
import java.text.DateFormat
import java.util.Date

/**
 * Backup: every document as its own encrypted file in a folder the user picks (a cloud drive works too); restore reads
 * one such file back. Documents never leave the device otherwise. Recover, rarely needed, sits under Advanced.
 */
@Composable
internal fun BackupPage(
    busy: Boolean,
    lastBackupAt: Long,
    documentCount: Int,
    snackbarHostState: SnackbarHostState,
    onBackupAll: (Uri, String) -> Unit,
    onRestoreBackup: (Uri, String) -> Unit,
    onRecoverLibrary: () -> Unit,
    /** O15: half-finished imports found in the library folder, or null when there are none. */
    unfinishedImports: UnfinishedImports? = null,
    /** Deletes them; only ever called from the confirmation dialog. */
    onDeleteUnfinishedImports: () -> Unit = {},
    /** The Backup reminder switch lives here (it was on the Notifications page); the permission flow is shared with that page. */
    notifications: NotificationSettings = NotificationSettings(),
    /** H12: restoring a whole backup folder, with its summary first, and the size line before a backup. */
    folderRestore: FolderRestoreUi = FolderRestoreUi(),
    /** Files the tools made: part of the backup too, so they alone are enough for one. */
    toolResultCount: Int = 0
) = SettingsPageColumn {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val asker = rememberNotificationAsker(notifications)
    var backupFolder by rememberSaveable { mutableStateOf<Uri?>(null) }
    var backupIntroOpen by rememberSaveable { mutableStateOf(false) }
    var backupToRestore by rememberSaveable { mutableStateOf<Uri?>(null) }
    var folderToRestore by rememberSaveable { mutableStateOf<Uri?>(null) }
    var restoreChoiceOpen by rememberSaveable { mutableStateOf(false) }
    val pickRestoreFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) folderToRestore = uri
    }
    val pickBackupFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let {
            runCatching { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            backupFolder = it
        }
    }
    val backupPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) backupToRestore = uri
    }
    if (backupIntroOpen) {
        BackupIntroDialog(
            onChoose = { backupIntroOpen = false; pickBackupFolder.launchOrExplain(context, documentsFolderUri()) },
            onDismiss = { backupIntroOpen = false }
        )
    }
    backupFolder?.let { folder ->
        PasswordInputDialog(
            title = stringResource(R.string.settings_backup_all),
            // H12: what is about to be written, before anything is ("42 documents, about 180 MB").
            message = stringResource(R.string.settings_backup_password_message) +
                // Left out with only tool results to back up: it would read "0 documents".
                if (documentCount > 0) "\n\n" + backupSizeLine(documentCount, folderRestore.libraryBytes) else "",
            minimumLength = EncryptedDocumentPackage.MIN_NEW_PASSWORD_LENGTH,
            confirmLabel = stringResource(R.string.settings_backup_start),
            onDismiss = { backupFolder = null },
            warning = stringResource(R.string.backup_warning_unredacted_all),
            confirmTwice = true
        ) { password ->
            backupFolder = null
            onBackupAll(folder, password)
        }
    }
    backupToRestore?.let { uri ->
        PasswordInputDialog(
            title = stringResource(R.string.settings_restore_backup),
            message = stringResource(R.string.settings_restore_password_message),
            minimumLength = EncryptedDocumentPackage.MIN_RESTORE_PASSWORD_LENGTH,
            confirmLabel = stringResource(R.string.settings_restore_start),
            onDismiss = { backupToRestore = null }
        ) { password ->
            backupToRestore = null
            onRestoreBackup(uri, password)
        }
    }
    folderToRestore?.let { folder ->
        PasswordInputDialog(
            title = stringResource(R.string.settings_restore_backup),
            message = stringResource(R.string.r7_restore_folder_password_message),
            minimumLength = EncryptedDocumentPackage.MIN_RESTORE_PASSWORD_LENGTH,
            confirmLabel = stringResource(R.string.settings_restore_open_backup),
            onDismiss = { folderToRestore = null }
        ) { password ->
            folderToRestore = null
            folderRestore.onPreview(folder, password)
        }
    }
    if (restoreChoiceOpen) {
        // H12: a whole backup folder (with its summary) is the usual case; one file stays for a shared single document.
        DecisionSheet(
            title = stringResource(R.string.r7_restore_what_title),
            actions = listOf(
                DecisionAction(stringResource(R.string.r7_restore_what_folder), DecisionStyle.PRIMARY, RESTORE_FOLDER_ACTION_TAG) {
                    restoreChoiceOpen = false
                    pickRestoreFolder.launchOrExplain(context, documentsFolderUri())
                },
                DecisionAction(stringResource(R.string.r7_restore_what_file)) {
                    restoreChoiceOpen = false
                    backupPicker.launchOrExplain(context, arrayOf("*/*"))
                }
            ),
            onDismiss = { restoreChoiceOpen = false }
        )
    }
    folderRestore.pending?.let { pending ->
        FolderRestoreSheet(pending.preview, onConfirm = folderRestore.onConfirm, onDismiss = folderRestore.onCancel)
    }
    val nothingToBackUp = stringResource(R.string.settings_backup_nothing)

    // A heading on every card (D9): Back up and restore, Automatic, Reminder, Advanced.
    SettingsGroup(header = stringResource(R.string.settings_ux3_group_backup_restore)) {
        // The summary is the backup's state; a nudge only makes sense when there is something to lose.
        val warn = lastBackupAt <= 0L && documentCount > 0
        SettingsRow(
            title = stringResource(R.string.settings_backup_all),
            icon = Icons.Rounded.Backup,
            summary = backupStatusText(lastBackupAt),
            enabled = !busy,
            trailing = if (warn) {
                { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) }
            } else null,
            onClick = {
                if (documentCount == 0 && toolResultCount == 0) scope.launch { snackbarHostState.showSnackbar(nothingToBackUp) }
                else backupIntroOpen = true
            }
        )
        SettingsRow(
            title = stringResource(R.string.settings_restore_backup),
            icon = Icons.Rounded.Restore,
            // Plain words, no file extension (D10).
            summary = stringResource(R.string.settings_ux3_restore_subtitle),
            enabled = !busy,
            onClick = { restoreChoiceOpen = true }
        )
    }

    ScheduledBackupSection()

    // Its own status card above the reminder's card, never a row inside it (D6).
    if (!notifications.canPost) NotificationsOffBanner(asker)
    SettingsGroup(header = stringResource(R.string.settings_ux3_group_reminder)) {
        SettingsSwitchRow(
            title = stringResource(R.string.settings_notify_backup_title),
            icon = Icons.Rounded.Notifications,
            summary = stringResource(R.string.settings_notify_backup_body),
            checked = notifications.canPost && notifications.backup,
            onCheckedChange = asker.enabling(notifications.onBackupChange)
        )
    }

    SettingsGroup(header = stringResource(R.string.settings_group_advanced)) {
        SettingsRow(
            title = stringResource(R.string.settings_recover_library),
            // A find icon (D9): the restore arrow looked like Restore's history arrow.
            icon = Icons.Rounded.FindInPage,
            summary = stringResource(R.string.settings_recover_library_subtitle),
            enabled = !busy,
            onClick = onRecoverLibrary
        )
        if (unfinishedImports != null) UnfinishedImportsRow(unfinishedImports, busy, onDeleteUnfinishedImports)
    }
}

internal const val RESTORE_FOLDER_ACTION_TAG = "restore-folder-action"
internal const val RESTORE_CONFIRM_TAG = "restore-folder-confirm"

/** H12: what the Backup page needs for a folder restore; defaults do nothing (previews and tests). */
@Immutable
data class FolderRestoreUi(
    /** About how much a backup of the library writes, for the size line before it starts. */
    val libraryBytes: Long = 0L,
    val pending: PendingFolderRestore? = null,
    val onPreview: (Uri, String) -> Unit = { _, _ -> },
    val onConfirm: (DuplicateChoice) -> Unit = {},
    val onCancel: () -> Unit = {}
)

/** "42 documents, about 180 MB": shown before a backup writes anything. */
@Composable
internal fun backupSizeLine(documents: Int, bytes: Long): String =
    pluralStringResource(R.plurals.r7_backup_size_line, documents, documents, formatBytes(LocalContext.current, bytes))

/**
 * H12: the backup folder, read, before anything is restored: "Restore 42 documents (180 MB) from 12 Dec 2026", how
 * many are already in the library, and what to do with those (skip them, the default, or replace them; replaced ones
 * go to the Recycle bin). A backup made before summaries existed shows its file count and size, and says the counts
 * come after the restore.
 */
@Composable
internal fun FolderRestoreSheet(preview: BackupPreview, onConfirm: (DuplicateChoice) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var choice by rememberSaveable { mutableStateOf(DuplicateChoice.SKIP) }
    val size = formatBytes(context, preview.bytes)
    val title = if (preview.hasSummary) {
        val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(preview.createdAt))
        pluralStringResource(R.plurals.r7_restore_summary_title, preview.documents, preview.documents, size, date)
    } else {
        pluralStringResource(R.plurals.r7_restore_summary_title_old, preview.files.size, preview.files.size, size)
    }
    val body = when {
        !preview.hasSummary -> stringResource(R.string.r7_restore_summary_old_body)
        preview.duplicates == 0 -> stringResource(R.string.r7_restore_summary_no_duplicates)
        else -> pluralStringResource(R.plurals.r7_restore_summary_duplicates, preview.duplicates, preview.duplicates)
    }
    // The choice only matters when some are, or may be, here already.
    val askDuplicates = !preview.hasSummary || preview.duplicates > 0
    DecisionSheet(
        title = title,
        body = body,
        header = if (!askDuplicates) null else ({
            ChoiceCards(
                options = listOf(
                    ChoiceOption(DuplicateChoice.SKIP, stringResource(R.string.r7_restore_skip), stringResource(R.string.r7_restore_skip_example)),
                    ChoiceOption(DuplicateChoice.REPLACE, stringResource(R.string.r7_restore_replace), stringResource(R.string.r7_restore_replace_example))
                ),
                selected = choice,
                onSelect = { choice = it }
            )
            // Side-by-side pills show no example: the chosen one's is said under them.
            if (!choiceUsesCards(2, LocalDensity.current.fontScale)) {
                Text(
                    stringResource(if (choice == DuplicateChoice.REPLACE) R.string.r7_restore_replace_example else R.string.r7_restore_skip_example),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }),
        actions = listOf(
            DecisionAction(stringResource(R.string.settings_restore_start), DecisionStyle.PRIMARY, RESTORE_CONFIRM_TAG) { onConfirm(choice) },
            DecisionAction(stringResource(R.string.common_cancel)) { onDismiss() }
        ),
        onDismiss = onDismiss
    )
}

/**
 * O15: imports cut short leave their pages in the library folder, where Recover can bring them back. This row says how
 * many there are and how much room they take, and deletes them only after the user confirms (never by itself).
 */
@Composable
private fun UnfinishedImportsRow(leftovers: UnfinishedImports, busy: Boolean, onDelete: () -> Unit) {
    val context = LocalContext.current
    var confirm by rememberSaveable { mutableStateOf(false) }
    val size = formatBytes(context, leftovers.bytes)
    SettingsRow(
        title = stringResource(R.string.settings_ux3_leftovers_title),
        icon = Icons.Rounded.FolderDelete,
        summary = pluralStringResource(R.plurals.settings_ux3_leftovers_summary, leftovers.count, leftovers.count, size),
        enabled = !busy,
        trailing = {
            TextButton(onClick = { confirm = true }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.settings_ux3_leftovers_delete))
            }
        }
    )
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            icon = { Icon(Icons.Rounded.FolderDelete, contentDescription = null) },
            title = { Text(stringResource(R.string.settings_ux3_leftovers_confirm_title)) },
            text = { Text(stringResource(R.string.settings_ux3_leftovers_confirm_body, size)) },
            confirmButton = {
                TextButton(
                    onClick = { confirm = false; onDelete() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.settings_ux3_leftovers_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}

/** Recycle bin: open it, and how long it keeps deleted documents. */
@Composable
internal fun RecycleBinPage(
    trashCount: Int,
    trashRetentionDays: Int,
    onTrashRetentionChange: (Int) -> Unit,
    onOpenRecycleBin: () -> Unit
) = SettingsPageColumn {
    SettingsGroup {
        SettingsRow(
            title = stringResource(R.string.settings_recycle_bin_open),
            icon = Icons.Rounded.DeleteOutline,
            summary = recycleBinCountText(trashCount),
            onClick = onOpenRecycleBin
        )
        SettingsMenuRow(
            title = stringResource(R.string.settings_trash_retention_title),
            icon = Icons.Rounded.AutoDelete,
            options = TRASH_RETENTION_CHOICES,
            selected = trashRetentionDays,
            onSelect = onTrashRetentionChange,
            summary = pluralStringResource(R.plurals.settings_trash_retention_days, trashRetentionDays, trashRetentionDays) +
                " · " + stringResource(R.string.settings_trash_retention_subtitle)
        ) { days -> pluralStringResource(R.plurals.settings_trash_retention_days, days, days) }
    }
}

@Composable
internal fun recycleBinCountText(trashCount: Int): String =
    if (trashCount == 0) stringResource(R.string.settings_recycle_bin_empty)
    else pluralStringResource(R.plurals.settings_recycle_bin_count, trashCount, trashCount)
