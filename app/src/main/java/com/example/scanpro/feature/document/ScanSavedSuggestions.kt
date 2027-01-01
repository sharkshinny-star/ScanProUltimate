package com.example.scanpro.feature.document

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import com.example.scanpro.core.designsystem.AssistChip
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.scanpro.R
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.intelligence.CalendarDate
import com.example.scanpro.work.DateReminders
import java.util.TimeZone

internal const val SCAN_SAVED_NAMES_TAG = "scanSavedNames"
internal fun scanSavedNameChipTag(index: Int) = "scanSavedNameChip$index"
internal const val SCAN_SAVED_REMIND_TAG = "scanSavedRemind"
internal fun scanSavedRemindChipTag(lead: Int) = "scanSavedRemindChip$lead"
internal const val SCAN_SAVED_REMIND_OFF_TAG = "scanSavedRemindOff"

/**
 * W4-D: up to three name suggestions under the Name field. One tap hands the name to [onPick]; the caller decides when to
 * show them (never once the user has typed a name of their own). Each chip is one line, at most [MAX_CHIP_WIDTH] wide,
 * in a single row that scrolls sideways.
 */
@Composable
internal fun NameSuggestionChips(suggestions: List<String>, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    if (suggestions.isEmpty()) return
    val label = stringResource(R.string.r4_names_row_label)
    ChipRow(modifier.testTag(SCAN_SAVED_NAMES_TAG).semantics { contentDescription = label }) {
        suggestions.take(MAX_NAME_SUGGESTIONS).forEachIndexed { index, name ->
            AssistChip(
                onClick = { onPick(name) },
                label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.widthIn(max = MAX_CHIP_WIDTH).testTag(scanSavedNameChipTag(index))
            )
        }
    }
}

/** The widest a chip gets; a longer label is cut with an ellipsis, so one long name never fills the row. */
internal val MAX_CHIP_WIDTH = 320.dp

/**
 * One line of chips that scrolls sideways when they are wider than the sheet, so the chips never push Share as PDF further
 * down (three stacked chips took about 140 dp). The end edge fades while more chips lie beyond it.
 */
@Composable
private fun ChipRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val scroll = rememberScrollState()
    Row(
        modifier.fillMaxWidth().endFade(scroll.canScrollForward).horizontalScroll(scroll),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

internal const val MAX_NAME_SUGGESTIONS = 3

/** What the reminder chips need from the app; a plain interface so tests need no WorkManager or notification service. */
interface ReminderActions {
    /** The reminders still possible for [due] (their time has not passed). */
    fun slots(due: CalendarDate): List<DateReminders.Slot>

    /** True when a notice could be shown now: the notification permission (Android 13+) is granted and the app's notifications are on. */
    fun canNotify(): Boolean

    /** True when only the Android 13+ permission is missing, so asking for it can help. */
    fun canAskPermission(): Boolean

    /** Queues the reminder; false when its time has passed. */
    fun schedule(documentId: String, due: CalendarDate, lead: Int): Boolean

    fun cancel(documentId: String, lead: Int)
}

/** The real thing. [DateReminders] (WorkManager) is created on first use, so showing the chips touches nothing. */
internal class AndroidReminderActions(private val context: Context) : ReminderActions {
    private val reminders by lazy { DateReminders(context) }

    override fun slots(due: CalendarDate) = DateReminders.slots(due, System.currentTimeMillis(), TimeZone.getDefault())

    private fun permissionGranted() = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    // A reminder is "set" only if its notice could show: also not under a "Document reminders" channel switched off.
    override fun canNotify() = permissionGranted() && NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        !AppNotifications.documentRemindersChannelOff(context)

    override fun canAskPermission() = !permissionGranted()

    override fun schedule(documentId: String, due: CalendarDate, lead: Int) = reminders.schedule(documentId, due, lead)

    override fun cancel(documentId: String, lead: Int) = reminders.cancel(documentId, lead)
}

@Composable
internal fun rememberReminderActions(): ReminderActions {
    val context = LocalContext.current
    return remember(context) { AndroidReminderActions(context.applicationContext) }
}

/**
 * W8-D: "Remind me on 12 Jan 2027" and "Remind me the day before (11 Jan 2027)" for a due, expiry or renewal date found in
 * the text. Nothing is queued until a chip is tapped. A tapped chip becomes "Reminder set for ..." and a second tap cancels
 * it. When notifications cannot be shown (permission refused, or switched off for the app) nothing is queued and a line
 * says why; on Android 13+ the first tap asks for the permission, and the reminder is set if it is granted.
 */
@SuppressLint("InlinedApi") // POST_NOTIFICATIONS is only asked for on Android 13+ (see canAskPermission).
@Composable
internal fun ReminderChips(documentId: String, due: CalendarDate, actions: ReminderActions, modifier: Modifier = Modifier) {
    val slots = remember(due, actions) { actions.slots(due) }
    if (slots.isEmpty()) return
    var setToday by rememberSaveable(documentId, due.toIso()) { mutableStateOf(false) }
    var setBefore by rememberSaveable(documentId, due.toIso()) { mutableStateOf(false) }
    var blocked by remember(documentId, due) { mutableStateOf(false) }
    var asking by remember(documentId, due) { mutableStateOf<Int?>(null) }

    fun isSet(lead: Int) = if (lead == 0) setToday else setBefore
    fun mark(lead: Int, value: Boolean) { if (lead == 0) setToday = value else setBefore = value }
    fun apply(lead: Int) {
        blocked = false
        mark(lead, actions.schedule(documentId, due, lead))
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val lead = asking
        asking = null
        if (lead != null) { if (granted && actions.canNotify()) apply(lead) else blocked = true }
    }

    fun tap(lead: Int) {
        if (isSet(lead)) { actions.cancel(documentId, lead); mark(lead, false); return }
        when {
            actions.canNotify() -> apply(lead)
            actions.canAskPermission() -> { asking = lead; launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            else -> blocked = true
        }
    }

    Column(modifier.fillMaxWidth().testTag(SCAN_SAVED_REMIND_TAG)) {
        ChipRow {
            slots.forEach { slot ->
                // The chip names the day the reminder comes on, which for "the day before" is the day before the date.
                val dateLabel = due.format()
                val text = when {
                    isSet(slot.lead) -> stringResource(R.string.r4_remind_set, slot.day.format())
                    slot.lead == 0 -> stringResource(R.string.r4_remind_on, dateLabel)
                    else -> stringResource(R.string.r4_remind_day_before, slot.day.format())
                }
                FilterChip(
                    selected = isSet(slot.lead),
                    onClick = { tap(slot.lead) },
                    label = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = {
                        Icon(
                            if (isSet(slot.lead)) Icons.Default.NotificationsActive else Icons.Default.Notifications,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = Modifier.widthIn(max = MAX_CHIP_WIDTH).testTag(scanSavedRemindChipTag(slot.lead))
                )
            }
        }
        if (blocked) {
            Text(
                stringResource(R.string.r4_remind_notifications_off),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp).testTag(SCAN_SAVED_REMIND_OFF_TAG).semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}
