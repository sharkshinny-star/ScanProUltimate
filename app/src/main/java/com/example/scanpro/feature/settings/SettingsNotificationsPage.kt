package com.example.scanpro.feature.settings

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoDelete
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.app.ActivityCompat
import com.example.scanpro.R
import com.example.scanpro.core.notifications.HydrationSchedule
import com.example.scanpro.core.util.findActivity
import com.example.scanpro.data.DEFAULT_HYDRATION_REMINDERS
import com.example.scanpro.data.DEFAULT_NOTIFY_BACKUP
import com.example.scanpro.data.DEFAULT_NOTIFY_FAILURES
import com.example.scanpro.data.DEFAULT_NOTIFY_FINISHED
import com.example.scanpro.data.DEFAULT_NOTIFY_TRASH
import java.util.Calendar
import android.text.format.DateFormat

/** The Notifications page's state and actions, gathered so the screen's signature stays readable. */
data class NotificationSettings(
    val canPost: Boolean = true,
    val finished: Boolean = DEFAULT_NOTIFY_FINISHED,
    val failures: Boolean = DEFAULT_NOTIFY_FAILURES,
    val trash: Boolean = DEFAULT_NOTIFY_TRASH,
    val backup: Boolean = DEFAULT_NOTIFY_BACKUP,
    val water: Boolean = DEFAULT_HYDRATION_REMINDERS,
    val waterTiming: HydrationSchedule.Timing = HydrationSchedule.Timing(),
    val onFinishedChange: (Boolean) -> Unit = {},
    val onFailuresChange: (Boolean) -> Unit = {},
    val onTrashChange: (Boolean) -> Unit = {},
    val onBackupChange: (Boolean) -> Unit = {},
    val onWaterChange: (Boolean) -> Unit = {},
    val onWaterTimingChange: (HydrationSchedule.Timing) -> Unit = {},
    val onPermissionResult: () -> Unit = {},
    val systemSettingsIntent: (() -> Intent)? = null
) {
    /** Whether any notice on the Notifications page is switched on (the backup reminder is on the Backup page). */
    val anyOn: Boolean get() = finished || failures || trash || water

    /** How many of those [KINDS] notices are switched on, for the main page's "3 of 4 on". */
    val onCount: Int get() = listOf(finished, failures, trash, water).count { it }

    companion object {
        const val KINDS = 4
    }
}

/** What the permission flow gives a page with a notification switch: [enabling] wraps a switch's change, [askFromRow] is the "off" row's tap. */
internal class NotificationAsker(val enabling: (((Boolean) -> Unit)) -> ((Boolean) -> Unit), val askFromRow: () -> Unit, val openSystemSettings: () -> Unit)

/**
 * The runtime notification permission (Android 13+) as the Notifications page and the Backup page's reminder use it:
 * turning a notice on asks when needed and never opens Android System Settings by itself; only a tap on the
 * "Notifications are off" row, refused with no dialog left to show (a permanent refusal), goes on to System Settings.
 * A dialog closed with Back or a tap outside, without a choice, leaves the user on the page.
 */
@Composable
internal fun rememberNotificationAsker(state: NotificationSettings): NotificationAsker {
    val context = LocalContext.current
    val openSystemSettings: () -> Unit = {
        state.systemSettingsIntent?.let { runCatching { context.startActivity(it()) } }
    }
    var fromRow by remember { mutableStateOf(false) }
    // R259: read before the request too. A second "Don't allow" in a dialog that was shown also leaves no rationale,
    // so only "no rationale before and after" can mean Android refused without showing a dialog. A first dialog closed
    // without a choice gives the same values, so how long the answer took tells the two apart.
    var rationaleBefore by remember { mutableStateOf(false) }
    var askedAtMillis by remember { mutableLongStateOf(0L) }
    val rationaleNow: () -> Boolean = {
        val activity = context.findActivity()
        Build.VERSION.SDK_INT < 33 || activity == null ||
            ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        state.onPermissionResult()
        val tookMillis = SystemClock.elapsedRealtime() - askedAtMillis
        if (fromRow && shouldOpenSettingsAfterDenial(rationaleBefore, rationaleNow(), granted, tookMillis)) openSystemSettings()
        fromRow = false
    }
    val requestRuntimePermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33) {
            rationaleBefore = rationaleNow()
            askedAtMillis = SystemClock.elapsedRealtime()
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    return NotificationAsker(
        enabling = { change ->
            { on ->
                change(on)
                if (on && !state.canPost) {
                    fromRow = false
                    requestRuntimePermission()
                }
            }
        },
        askFromRow = {
            if (Build.VERSION.SDK_INT >= 33) {
                fromRow = true
                requestRuntimePermission()
            } else openSystemSettings()
        },
        openSystemSettings = openSystemSettings
    )
}

@Composable
internal fun NotificationsPage(state: NotificationSettings) = SettingsPageColumn {
    val asker = rememberNotificationAsker(state)
    val enabling = asker.enabling
    val openSystemSettings = asker.openSystemSettings
    // The switches show what will really happen: with notifications blocked in Android, nothing is delivered, so no
    // switch reads "on" under the "Notifications are off" card (it used to show the stored choice).
    val live = state.canPost
    if (!state.canPost) {
        // Its own status card above the switches (D6): Allow asks for permission on Android 13+, or opens System Settings
        // on older versions. A switch turned on while blocked asks too (the enabling wrapper below).
        NotificationsOffBanner(asker)
    }
    SettingsGroup(header = stringResource(R.string.settings_group_notify_about)) {
        SettingsSwitchRow(
            title = stringResource(R.string.settings_notify_finished_title),
            icon = Icons.Rounded.TaskAlt,
            summary = stringResource(R.string.settings_notify_finished_body),
            checked = live && state.finished,
            onCheckedChange = enabling(state.onFinishedChange)
        )
        SettingsSwitchRow(
            title = stringResource(R.string.settings_notify_failures_title),
            icon = Icons.Rounded.ErrorOutline,
            summary = stringResource(R.string.settings_notify_failures_body),
            checked = live && state.failures,
            onCheckedChange = enabling(state.onFailuresChange)
        )
        SettingsSwitchRow(
            title = stringResource(R.string.settings_notify_trash_title),
            icon = Icons.Rounded.AutoDelete,
            summary = stringResource(R.string.settings_notify_trash_body),
            checked = live && state.trash,
            onCheckedChange = enabling(state.onTrashChange)
        )
        // Through the day at the times set in the group below: HydrationSchedule.
        SettingsSwitchRow(
            title = stringResource(R.string.settings_notify_water_title),
            icon = Icons.Rounded.WaterDrop,
            summary = stringResource(R.string.settings_notify_water_body),
            checked = live && state.water,
            onCheckedChange = enabling(state.onWaterChange)
        )
    }
    if (live && state.water) WaterTimingGroup(state.waterTiming, state.onWaterTimingChange)
    if (state.systemSettingsIntent != null) {
        SettingsGroup {
            SettingsRow(
                title = stringResource(R.string.settings_notifications_system_title),
                icon = Icons.Rounded.Notifications,
                summary = stringResource(R.string.settings_notifications_system_body),
                trailing = { OpensOutside() },
                onClick = openSystemSettings
            )
        }
    }
}

/** "Notifications are off" as a status card with an Allow button; shared by the Notifications and Backup pages. */
@Composable
internal fun NotificationsOffBanner(asker: NotificationAsker) {
    SettingsStatusBanner(
        icon = Icons.Rounded.NotificationsOff,
        title = stringResource(R.string.settings_notifications_off_title),
        body = stringResource(R.string.settings_ux3_notifications_off_body),
        actionLabel = stringResource(R.string.settings_ux3_allow),
        onAction = asker.askFromRow
    )
}

/**
 * An answer that comes back faster than this came from Android itself, with no dialog shown: a person needs longer to
 * see the dialog and close it. An estimate, not measured on a device.
 */
internal const val SILENT_REFUSAL_MILLIS = 1_000L

/**
 * Whether a refused notification permission request should go on to Android System Settings (the caller also
 * requires a tap on the "Notifications are off" row; a switch never opens System Settings by itself). Only when
 * there was no rationale before the request and none after it, and the answer came within [SILENT_REFUSAL_MILLIS]:
 * Android refused without showing a dialog (a permanent refusal). A slower answer ([tookMillis]) means a first dialog
 * was closed without a choice, so the app stays where it is. Rationale true before and false after means the user has
 * just said "Don't allow" a second time in a dialog that was shown, so the app stays where it is (R259).
 */
internal fun shouldOpenSettingsAfterDenial(
    rationaleBefore: Boolean,
    rationaleAfter: Boolean,
    granted: Boolean,
    tookMillis: Long
): Boolean = !granted && !rationaleBefore && !rationaleAfter && tookMillis < SILENT_REFUSAL_MILLIS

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
