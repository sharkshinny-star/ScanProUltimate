package com.example.scanpro.core.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.scanpro.MainActivity
import com.example.scanpro.R
import com.example.scanpro.data.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.scanpro.work.HydrationActionReceiver

/**
 * Local notifications: a finished or failed job while the app is out of sight, and the optional reminders.
 * Nothing is sent from a server; every notice is posted on the device by the app itself.
 *
 * Privacy: a notice never names a document. On the lock screen only a neutral line shows, and while app lock is on
 * the notice itself stays neutral too, since the lock is meant to keep what is in the library private.
 * Each kind has one fixed id, so a newer notice replaces the older one instead of piling up.
 */
@Singleton
class AppNotifications @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsStore
) {
    /** True while one of the app's screens is showing; finished and failed jobs then speak through the snackbar. */
    @Volatile var appVisible: Boolean = false

    /** Whether the app may post at all: the Android 13+ permission and the app-wide switch in system settings. */
    fun canPost(): Boolean {
        val permitted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return permitted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** A job the user started finished while they were elsewhere. [documentId] makes the tap open that document. */
    suspend fun taskFinished(detail: String?, documentId: String? = null) {
        if (appVisible || !settings.notifyFinished.first()) return
        post(
            id = ID_FINISHED,
            channel = CHANNEL_RESULTS,
            title = context.getString(R.string.notify_finished_title),
            detail = detail,
            tap = documentId?.let { openDocumentIntent(it) } ?: openAppIntent(),
            onlyWhileHidden = true
        )
    }

    /**
     * A job the user started could not finish while they were elsewhere; opening the app shows the reason again.
     * [action] is one of the `MainActivity.ACTION_OPEN_*` screens to open on tap, or null for the app itself.
     */
    suspend fun taskFailed(detail: String?, action: String? = null) {
        if (appVisible || !settings.notifyFailures.first()) return
        post(
            id = ID_FAILED,
            channel = CHANNEL_FAILURES,
            title = context.getString(R.string.notify_failed_title),
            detail = detail,
            tap = openAppIntent(action),
            onlyWhileHidden = true
        )
    }

    /** [count] documents leave the recycle bin for good within a day. */
    suspend fun trashExpiring(count: Int) {
        if (count <= 0 || !settings.notifyTrash.first()) return
        post(
            id = ID_TRASH,
            channel = CHANNEL_REMINDERS,
            title = context.getString(R.string.notify_trash_title),
            detail = context.resources.getQuantityString(R.plurals.notify_trash_body, count, count),
            tap = openAppIntent(MainActivity.ACTION_OPEN_TRASH)
        )
    }

    /** Why a scheduled backup did not run, from the status the worker recorded. */
    enum class BackupProblem { FAILED, FOLDER_LOST, PASSWORD_LOST }

    /**
     * A scheduled backup could not run (S7). It said so only in Settings before, and the 30-day reminder is the next
     * word otherwise. Follows the Failed tasks switch and channel; a tap opens Settings on the Backup page. The text
     * names no document, so it stays as it is on the lock screen too.
     */
    suspend fun scheduledBackupProblem(problem: BackupProblem) {
        if (!settings.notifyFailures.first()) return
        post(
            id = ID_BACKUP_FAILED,
            channel = CHANNEL_FAILURES,
            title = context.getString(R.string.notify_backup_failed_title),
            detail = context.getString(backupProblemText(problem)),
            tap = openAppIntent(MainActivity.ACTION_OPEN_BACKUP),
            neutralWhenLocked = false,
            onlyWhileHidden = true
        )
    }

    /**
     * W8-D: the reminder the user asked for on a date in one of their documents ([dateLabel], already formatted). It names no
     * document, only the date, and a tap opens the document. [dayBefore] says "tomorrow" instead of "today", and
     * [passed] that the date is over (the phone ran the reminder late; it uses the tag of the day's own notice). Each document
     * and kind has its own id, so two reminders never replace each other. Not behind a settings switch: it exists only
     * because the user tapped "Remind me"; the system's channel switch and the notification permission still apply.
     */
    suspend fun documentDateReminder(documentId: String, dateLabel: String, dayBefore: Boolean, passed: Boolean = false) {
        val body = when {
            passed -> R.string.r4_remind_body_passed
            dayBefore -> R.string.r4_remind_body_tomorrow
            else -> R.string.r4_remind_body_today
        }
        // One notification per document and kind, told apart by a tag (a string: two documents can never share one), and a tap
        // intent of its own (a data URI, so Android never merges two documents' intents into one).
        post(
            id = ID_DOC_REMINDER_BASE,
            tag = documentReminderTag(documentId, dayBefore),
            channel = CHANNEL_DOC_REMINDERS,
            title = context.getString(R.string.r4_remind_notice_title),
            detail = context.getString(body, dateLabel),
            tap = openDocumentIntent(documentId, requestCode = ID_DOC_REMINDER_BASE, unique = documentReminderTag(documentId, dayBefore))
        )
    }

    /** The scheduled backup works again: the notice about a problem is out of date. */
    fun clearScheduledBackupProblem() = NotificationManagerCompat.from(context).cancel(ID_BACKUP_FAILED)

    /** No backup was made for a long time. */
    suspend fun backupDue() {
        if (!settings.notifyBackup.first()) return
        post(
            id = ID_BACKUP,
            channel = CHANNEL_REMINDERS,
            title = context.getString(R.string.notify_backup_title),
            detail = context.getString(R.string.notify_backup_body),
            tap = openAppIntent(MainActivity.ACTION_OPEN_SETTINGS),
            neutralWhenLocked = false
        )
    }

    /**
     * One of the day's drink-water reminders ([HydrationSchedule]); [wording] picks the texts and the photo of a glass of
     * water for the time of day, [turn] which of the texts, so two days running do not read the same. Nothing private in it, so it reads the same on the lock screen. "I drank" and "Skip"
     * both only put it away and neither answer is kept (a plain reminder, not a tracker: see `PLAY_STORE_CHECKLIST.md`
     * section 3); "In 30 min" brings it back once, half an hour later.
     */
    suspend fun drinkWater(wording: HydrationSchedule.Wording, turn: Int = 0) {
        if (!settings.hydrationReminders.first()) return
        val (title, texts) = when (wording) {
            HydrationSchedule.Wording.FIRST -> R.string.notify_water_title_first to R.array.notify_water_first
            HydrationSchedule.Wording.MORNING -> R.string.notify_water_title_morning to R.array.notify_water_morning
            HydrationSchedule.Wording.MIDDAY -> R.string.notify_water_title_midday to R.array.notify_water_midday
            HydrationSchedule.Wording.LATER -> R.string.notify_water_title_later to R.array.notify_water_later
            HydrationSchedule.Wording.LAST -> R.string.notify_water_title_last to R.array.notify_water_last
        }
        val body = context.resources.getStringArray(texts).let { it[turn.mod(it.size)] }
        val (icon, banner) = when (wording) {
            HydrationSchedule.Wording.FIRST, HydrationSchedule.Wording.MORNING -> R.drawable.notify_water_morning to R.drawable.notify_water_banner_morning
            HydrationSchedule.Wording.MIDDAY -> R.drawable.notify_water_midday to R.drawable.notify_water_banner_midday
            HydrationSchedule.Wording.LATER -> R.drawable.notify_water_later to R.drawable.notify_water_banner_later
            HydrationSchedule.Wording.LAST -> R.drawable.notify_water_last to R.drawable.notify_water_banner_last
        }
        post(
            id = ID_WATER,
            channel = CHANNEL_WATER,
            title = context.getString(title),
            detail = body,
            tap = openAppIntent(),
            neutralWhenLocked = false,
            actions = listOf(
                waterButton(R.string.notify_water_drank, HydrationActionReceiver.ACTION_DRANK),
                waterButton(R.string.notify_water_snooze, HydrationActionReceiver.ACTION_SNOOZE),
                waterButton(R.string.notify_water_skip, HydrationActionReceiver.ACTION_SKIP)
            ),
            timeoutMs = WATER_TIMEOUT_MS,
            look = Look(largeIcon = icon, picture = banner)
        )
    }

    private fun waterButton(label: Int, action: String) = NotificationCompat.Action(
        0,
        context.getString(label),
        PendingIntent.getBroadcast(
            context,
            // One request code per button: with one shared code the system would hand every button the same intent.
            ID_WATER + action.hashCode(),
            Intent(context, HydrationActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    )

    /** Pictures on a notice (the drink-water ones); resources, decoded only when the notice is posted. */
    private class Look(val largeIcon: Int?, val picture: Int?)

    private fun bitmap(res: Int): Bitmap? = runCatching {
        BitmapFactory.decodeResource(context.resources, res)
    }.getOrNull()

    fun clearDrinkWater() = NotificationManagerCompat.from(context).cancel(ID_WATER)

    /** Clears finished and failed notices once the user is back in the app, where the snackbar already said it. */
    fun clearTaskNotices() {
        val manager = NotificationManagerCompat.from(context)
        manager.cancel(ID_FINISHED)
        manager.cancel(ID_FAILED)
    }

    /** Android's own notification settings for this app, where channels can be tuned or switched off. */
    fun systemSettingsIntent(): Intent =
        if (Build.VERSION.SDK_INT >= 26) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_RESULTS, context.getString(R.string.notify_channel_results), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = context.getString(R.string.notify_channel_results_description)
                    setShowBadge(false)
                },
                NotificationChannel(CHANNEL_FAILURES, context.getString(R.string.notify_channel_failures), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = context.getString(R.string.notify_channel_failures_description)
                },
                NotificationChannel(CHANNEL_REMINDERS, context.getString(R.string.notify_channel_reminders), NotificationManager.IMPORTANCE_LOW).apply {
                    description = context.getString(R.string.notify_channel_reminders_description)
                    setShowBadge(false)
                },
                NotificationChannel(CHANNEL_DOC_REMINDERS, context.getString(R.string.r4_remind_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = context.getString(R.string.r4_remind_channel_description)
                    setShowBadge(false)
                },
                NotificationChannel(CHANNEL_WATER, context.getString(R.string.notify_channel_water), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = context.getString(R.string.notify_channel_water_description)
                    setShowBadge(false)
                }
            )
        )
    }

    private suspend fun post(
        id: Int,
        tag: String? = null,
        channel: String,
        title: String,
        detail: String?,
        tap: PendingIntent,
        neutralWhenLocked: Boolean = true,
        actions: List<NotificationCompat.Action> = emptyList(),
        /** The notice removes itself after this long; 0 keeps it until dismissed. */
        timeoutMs: Long = 0,
        look: Look? = null,
        /** Finished/failed notices: the settings reads above suspend, so the app may have come back to the front since. */
        onlyWhileHidden: Boolean = false
    ) {
        if (!canPost()) return
        ensureChannels()
        // With app lock on, the notice itself must not say what the library holds or what was done to it.
        val body = noticeBody(detail, context.getString(R.string.notify_open_to_see), neutralWhenLocked, settings.appLock.first())
        val publicVersion = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(R.string.notify_public_text))
            .build()
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .apply { if (!body.isNullOrBlank()) setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body)) }
            .apply {
                if (look == null) return@apply
                setColor(WATER_ACCENT)
                val icon = look.largeIcon?.let(::bitmap)
                icon?.let { setLargeIcon(it) }
                // Expanded: the photo, with the text under it; the small picture is hidden then, as the photo shows it.
                look.picture?.let(::bitmap)?.let { picture ->
                    setStyle(
                        NotificationCompat.BigPictureStyle()
                            .bigPicture(picture)
                            .bigLargeIcon(null as Bitmap?)
                            .setSummaryText(body)
                    )
                }
            }
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setCategory(if (channel == CHANNEL_REMINDERS || channel == CHANNEL_WATER || channel == CHANNEL_DOC_REMINDERS) NotificationCompat.CATEGORY_REMINDER else NotificationCompat.CATEGORY_STATUS)
            .apply {
                actions.forEach { addAction(it) }
                if (timeoutMs > 0) setTimeoutAfter(timeoutMs)
            }
            .build()
        if (!mayPostTaskNotice(onlyWhileHidden, appVisible)) return
        try {
            NotificationManagerCompat.from(context).notify(tag, id, notification)
        } catch (denied: SecurityException) {
            // Permission withdrawn between the check and the post: nothing to show.
        }
    }

    private fun openAppIntent(action: String? = null): PendingIntent =
        pending(Intent(context, MainActivity::class.java).setAction(action ?: Intent.ACTION_MAIN), requestCode = action.hashCode())

    // The id travels to the app's own activity only; the lock gate still applies before anything opens.
    private fun openDocumentIntent(documentId: String, requestCode: Int = ID_FINISHED, unique: String? = null): PendingIntent =
        pending(
            Intent(context, MainActivity::class.java)
                .setAction(MainActivity.ACTION_OPEN_DOCUMENT)
                .putExtra(MainActivity.EXTRA_DOCUMENT_ID, documentId)
                .apply { if (unique != null) data = Uri.fromParts("scanpro-reminder", unique, null) },
            requestCode = requestCode
        )

    private fun pending(intent: Intent, requestCode: Int): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode,
            intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    companion object {
        const val CHANNEL_RESULTS = "results"
        const val CHANNEL_FAILURES = "failures"
        const val CHANNEL_REMINDERS = "reminders"
        const val ID_FINISHED = 0x5CB0
        const val ID_FAILED = 0x5CB1
        const val ID_TRASH = 0x5CB2
        const val ID_BACKUP = 0x5CB3
        const val ID_BACKUP_FAILED = 0x5CB5
        const val CHANNEL_DOC_REMINDERS = "document_reminders"
        const val ID_DOC_REMINDER_BASE = 0x5CD0

        /** True when the user switched the "Document reminders" channel off in the system's settings (it never shows then). */
        fun documentRemindersChannelOff(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < 26) return false
            val channel = NotificationManagerCompat.from(context).getNotificationChannel(CHANNEL_DOC_REMINDERS)
            return channel != null && channel.importance == NotificationManagerCompat.IMPORTANCE_NONE
        }

        /** The notification tag of a document's reminder: unique per document and kind, so reminders never replace each other. */
        fun documentReminderTag(documentId: String, dayBefore: Boolean) = "doc-reminder-$documentId-${if (dayBefore) 1 else 0}"
        const val CHANNEL_WATER = "drink_water"
        const val ID_WATER = 0x5CB4
        /** A reminder nobody looked at goes away after an hour, so the three never read as a backlog. */
        const val WATER_TIMEOUT_MS = 60L * 60 * 1000
        /** Water blue for the drink-water notices' accent (app name, buttons). */
        private const val WATER_ACCENT = 0xFF0288D1.toInt()
    }
}

internal fun backupProblemText(problem: AppNotifications.BackupProblem): Int = when (problem) {
    AppNotifications.BackupProblem.FAILED -> R.string.notify_backup_failed_body
    AppNotifications.BackupProblem.FOLDER_LOST -> R.string.notify_backup_folder_lost_body
    AppNotifications.BackupProblem.PASSWORD_LOST -> R.string.notify_backup_password_lost_body
}

/** Last check before a finished/failed notice is posted: one for a task is stale once the app is visible again. */
internal fun mayPostTaskNotice(onlyWhileHidden: Boolean, appVisible: Boolean): Boolean = !(onlyWhileHidden && appVisible)

/** With app lock on, a notice that says what the library holds (a count of deleted documents, a name) shows [neutral] instead (G5). */
internal fun noticeBody(detail: String?, neutral: String, neutralWhenLocked: Boolean, appLockOn: Boolean): String? =
    if (neutralWhenLocked && appLockOn) neutral else detail
