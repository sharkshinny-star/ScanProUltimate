package com.example.scanpro.feature.settings

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.NotificationsPaused
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.app.ActivityCompat
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.TileTone
import com.example.scanpro.core.notifications.HydrationSchedule
import com.example.scanpro.core.util.findActivity
import java.util.Calendar
import android.text.format.DateFormat

/** The Notifications page's state and actions, gathered so the screen's signature stays readable. */
data class NotificationSettings(
    val canPost: Boolean = true,
    val finished: Boolean = true,
    val failures: Boolean = true,
    val trash: Boolean = false,
    val backup: Boolean = false,
    val water: Boolean = true,
    val waterTiming: HydrationSchedule.Timing = HydrationSchedule.Timing(),
    val onFinishedChange: (Boolean) -> Unit = {},
    val onFailuresChange: (Boolean) -> Unit = {},
    val onTrashChange: (Boolean) -> Unit = {},
    val onBackupChange: (Boolean) -> Unit = {},
    val onWaterChange: (Boolean) -> Unit = {},
    val onWaterTimingChange: (HydrationSchedule.Timing) -> Unit = {},
    val onPermissionResult: () -> Unit = {},
    val systemSettingsIntent: (() -> Intent)? = null
)

@Composable
internal fun NotificationsPage(state: NotificationSettings) = SettingsPageColumn {
    val context = LocalContext.current
    val openSystemSettings: () -> Unit = {
        state.systemSettingsIntent?.let { runCatching { context.startActivity(it()) } }
    }
    // Asked once after the welcome on first launch (StartupPermissions); if refused there, asked again here when
    // the user turns a notice on, without automatically opening Android System Settings.
    // Only a tap on the "Notifications are off" row, refused with no dialog left to show (a permanent refusal),
    // goes on to System Settings: otherwise that row, which says "Tap to allow them", would do nothing.
    var fromRow by remember { mutableStateOf(false) }
    // R259: read before the request too. A second "Don't allow" in a dialog that was shown also leaves no rationale,
    // so only "no rationale before and after" means Android refused without showing a dialog.
    var rationaleBefore by remember { mutableStateOf(false) }
    val rationaleNow: () -> Boolean = {
        val activity = context.findActivity()
        Build.VERSION.SDK_INT < 33 || activity == null ||
            ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        state.onPermissionResult()
        if (fromRow && shouldOpenSettingsAfterDenial(rationaleBefore, rationaleNow(), granted)) openSystemSettings()
        fromRow = false
    }
    val requestRuntimePermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33) {
            rationaleBefore = rationaleNow()
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    // Turning a notice on asks for the runtime notification permission on Android 13+ when needed,
    // never automatically launching Android Settings.
    fun enabling(change: (Boolean) -> Unit): (Boolean) -> Unit = { on ->
        change(on)
        if (on && !state.canPost) {
            fromRow = false
            requestRuntimePermission()
        }
    }
    if (!state.canPost) {
        // On its own card above the switches: tapping asks for permission on Android 13+, or opens System Settings on older versions.
        SettingsGroup {
            SettingsRow(
                title = stringResource(R.string.settings_notifications_off_title),
                icon = Icons.Rounded.NotificationsOff,
                tone = TileTone.Rose,
                summary = stringResource(R.string.settings_notifications_off_body),
                onClick = {
                    if (Build.VERSION.SDK_INT >= 33) {
                        fromRow = true
                        requestRuntimePermission()
                    } else openSystemSettings()
                }
            )
        }
    }
    SettingsGroup(header = stringResource(R.string.settings_group_notify_about)) {
        SettingsSwitchRow(
            title = stringResource(R.string.settings_notify_finished_title),
            icon = Icons.Rounded.TaskAlt,
            summary = stringResource(R.string.settings_notify_finished_body),
            checked = state.finished,
            onCheckedChange = enabling(state.onFinishedChange)
        )
        SettingsSwitchRow(
            title = stringResource(R.string.settings_notify_failures_title),
            icon = Icons.Rounded.ErrorOutline,
            summary = stringResource(R.string.settings_notify_failures_body),
            checked = state.failures,
            onCheckedChange = enabling(state.onFailuresChange)
        )
        SettingsSwitchRow(
            title = stringResource(R.string.settings_notify_trash_title),
            icon = Icons.Rounded.AutoDelete,
            summary = stringResource(R.string.settings_notify_trash_body),
            checked = state.trash,
            onCheckedChange = enabling(state.onTrashChange)
        )
        SettingsSwitchRow(
            title = stringResource(R.string.settings_notify_backup_title),
            icon = Icons.Rounded.Backup,
            summary = stringResource(R.string.settings_notify_backup_body),
            checked = state.backup,
            onCheckedChange = enabling(state.onBackupChange)
        )
        // Through the day at the times set in the group below: HydrationSchedule.
        SettingsSwitchRow(
            title = stringResource(R.string.settings_notify_water_title),
            icon = Icons.Rounded.WaterDrop,
            summary = stringResource(R.string.settings_notify_water_body),
            checked = state.water,
            onCheckedChange = enabling(state.onWaterChange)
        )
    }
    if (state.water) WaterTimingGroup(state.waterTiming, state.onWaterTimingChange)
    if (state.systemSettingsIntent != null) {
        SettingsGroup {
            SettingsRow(
                title = stringResource(R.string.settings_notifications_system_title),
                icon = Icons.Rounded.Notifications,
                summary = stringResource(R.string.settings_notifications_system_body),
                onClick = openSystemSettings
            )
        }
    }
}

/**
 * Whether a refused notification permission request should go on to Android System Settings (the caller also
 * requires a tap on the "Notifications are off" row; a switch never opens System Settings by itself). Only when
 * there was no rationale before the request and none after it: Android refused without showing a dialog (a permanent
 * refusal). Rationale true before and false after means the user has just said "Don't allow" a second time in a
 * dialog that was shown, so the app stays where it is (R259).
 */
internal fun shouldOpenSettingsAfterDenial(rationaleBefore: Boolean, rationaleAfter: Boolean, granted: Boolean): Boolean =
    !granted && !rationaleBefore && !rationaleAfter

// Whole hours only: a reminder is a nudge, not an alarm, and WorkManager may run it a few minutes late anyway.
private val FIRST_REMINDER_HOURS = (5..12).toList()
private val LAST_REMINDER_HOURS = (12..23).toList()
private val REMINDER_GAP_HOURS = listOf(1, 2, 3, 4)

/** When the drink-water reminders fall. The first is never after noon and the cut-off never before it. */
@Composable
private fun WaterTimingGroup(timing: HydrationSchedule.Timing, onChange: (HydrationSchedule.Timing) -> Unit) =
    SettingsGroup(header = stringResource(R.string.settings_group_water_times)) {
        SettingsChoiceDialogRow(
            title = stringResource(R.string.settings_notify_water_first_title),
            icon = Icons.Rounded.Schedule,
            options = FIRST_REMINDER_HOURS,
            selected = timing.firstMinute / 60,
            onSelect = { onChange(timing.copy(firstMinute = it * 60)) },
            label = { hourLabel(it) }
        )
        SettingsChoiceDialogRow(
            title = stringResource(R.string.settings_notify_water_every_title),
            icon = Icons.Rounded.Repeat,
            options = REMINDER_GAP_HOURS,
            selected = timing.everyMinutes / 60,
            onSelect = { onChange(timing.copy(everyMinutes = it * 60)) },
            label = { pluralStringResource(R.plurals.settings_notify_water_every_value, it, it) }
        )
        SettingsChoiceDialogRow(
            title = stringResource(R.string.settings_notify_water_last_title),
            icon = Icons.Rounded.NotificationsPaused,
            options = LAST_REMINDER_HOURS,
            selected = timing.lastMinute / 60,
            onSelect = { onChange(timing.copy(lastMinute = it * 60)) },
            label = { hourLabel(it) }
        )
    }

/** A whole hour as the phone writes times: "09:00" or "9:00 am", by the system's 12 or 24 hour setting. */
@Composable
private fun hourLabel(hour: Int): String {
    val context = LocalContext.current
    return remember(hour, context) {
        val time = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
        }.time
        DateFormat.getTimeFormat(context).format(time)
    }
}
