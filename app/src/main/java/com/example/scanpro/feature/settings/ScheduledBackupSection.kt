package com.example.scanpro.feature.settings

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ScheduleSend
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import com.example.scanpro.backup.EncryptedDocumentPackage
import com.example.scanpro.backup.ScheduledBackupScheduler
import com.example.scanpro.backup.ScheduledBackupState
import com.example.scanpro.backup.ScheduledBackupStatus
import com.example.scanpro.backup.ScheduledBackupStore
import com.example.scanpro.core.designsystem.PasswordInputDialog
import com.example.scanpro.core.ui.launchOrExplain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** R152: the "Automatic backup" rows of the Backup page. Owns the folder picker, password dialog and WorkManager schedule. */
@Composable
internal fun ScheduledBackupSection() {
    val context = LocalContext.current
    val store = remember { ScheduledBackupStore(context) }
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(store.state()) }
    var pickedFolder by rememberSaveable { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let {
            runCatching { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            pickedFolder = it
        }
    }
    pickedFolder?.let { folder ->
        PasswordInputDialog(
            title = stringResource(R.string.settings_backup_auto_title),
            message = stringResource(R.string.settings_backup_auto_password_message),
            minimumLength = EncryptedDocumentPackage.MIN_NEW_PASSWORD_LENGTH,
            confirmLabel = stringResource(R.string.settings_backup_auto_start),
            onDismiss = { pickedFolder = null },
            warning = stringResource(R.string.backup_warning_unredacted_all),
            confirmTwice = true
        ) { password ->
            pickedFolder = null
            scope.launch {
                // Finished even if the page is left, so the backup is never on without its job.
                withContext(NonCancellable) {
                    val on = turnOnScheduledBackup(store, folder, password) { days -> ScheduledBackupScheduler.schedule(context, days) }
                    if (!on) Toast.makeText(context, R.string.settings_backup_auto_not_turned_on, Toast.LENGTH_LONG).show()
                    state = store.state()
                }
            }
        }
    }
    ScheduledBackupGroup(
        state = state,
        header = stringResource(R.string.settings_ux3_group_automatic),
        onTurnOn = { picker.launchOrExplain(context, documentsFolderUri()) },
        onTurnOff = {
            ScheduledBackupScheduler.cancel(context)
            store.disable()
            state = store.state()
        },
        onEveryDays = { days ->
            store.setEveryDays(days)
            if (state.enabled) ScheduledBackupScheduler.schedule(context, days)
            state = store.state()
        }
    )
}

/** Off the main thread: the Keystore can be slow or need a second try. False when it could not keep the password; no job is set then. */
internal suspend fun turnOnScheduledBackup(store: ScheduledBackupStore, folder: Uri, password: String, schedule: (everyDays: Int) -> Unit): Boolean =
    withContext(Dispatchers.IO) {
        store.enable(folder, password).also { on -> if (on) schedule(store.state().everyDays) }
    }

/** Stateless rows, so a layout test can render them without WorkManager or the Keystore. */
@Composable
internal fun ScheduledBackupGroup(
    state: ScheduledBackupState,
    /** The card's heading on the Backup page ("Automatic", D9). */
    header: String? = null,
    onTurnOn: () -> Unit,
    onTurnOff: () -> Unit,
    onEveryDays: (Int) -> Unit
) {
    val context = LocalContext.current
    SettingsGroup(header = header) {
        if (!state.enabled) {
            SettingsRow(
                title = stringResource(R.string.settings_backup_auto_title),
                icon = Icons.Rounded.Schedule,
                summary = stringResource(R.string.settings_backup_auto_off),
                onClick = onTurnOn
            )
        } else {
            val every = everyLabel(state.everyDays)
            SettingsMenuRow(
                title = stringResource(R.string.settings_backup_auto_every),
                icon = Icons.Rounded.ScheduleSend,
                options = ScheduledBackupState.CHOICES,
                selected = state.everyDays,
                onSelect = onEveryDays,
                summary = stringResource(R.string.settings_backup_auto_on, every)
            ) { days -> everyLabel(days) }
            SettingsRow(
                title = stringResource(R.string.settings_backup_auto_turn_off),
                icon = Icons.Rounded.Schedule,
                summary = when (state.status) {
                    ScheduledBackupStatus.NEVER -> stringResource(R.string.settings_backup_auto_status_never)
                    ScheduledBackupStatus.OK -> stringResource(
                        R.string.settings_backup_auto_status_ok,
                        DateUtils.formatDateTime(context, state.lastRunAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_TIME)
                    )
                    ScheduledBackupStatus.FOLDER_LOST -> stringResource(R.string.settings_backup_auto_status_folder)
                    ScheduledBackupStatus.PASSWORD_LOST -> stringResource(R.string.settings_backup_auto_status_password)
                    ScheduledBackupStatus.FAILED -> stringResource(R.string.settings_backup_auto_status_failed)
                    ScheduledBackupStatus.PARTIAL -> stringResource(R.string.settings_backup_auto_status_partial)
                    ScheduledBackupStatus.PAUSED -> stringResource(R.string.settings_backup_auto_status_paused)
                } + if (state.withoutOriginals > 0) "\n" + pluralStringResource(R.plurals.settings_backup_without_originals, state.withoutOriginals, state.withoutOriginals) else "",
                onClick = onTurnOff
            )
        }
    }
}

@Composable
private fun everyLabel(days: Int): String = stringResource(
    when (days) { 1 -> R.string.settings_backup_auto_day; 30 -> R.string.settings_backup_auto_month; else -> R.string.settings_backup_auto_week }
)
