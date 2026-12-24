package com.example.scanpro.work

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import com.example.scanpro.MainActivity
import com.example.scanpro.R
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.operations.UiMessage

/**
 * W6-A (round 3, C1): some phones stop or hold back the app's background work to save battery (Xiaomi/HyperOS,
 * Oppo/Realme/ColorOS, Vivo, OnePlus, Samsung, Huawei/Honor are the usual ones). When WorkManager says the system
 * stopped a scan's work for such a reason (its stop reason, Android 12+), or an import or a date reminder waited far longer
 * than it should have, the user is told once, ever, with that maker's battery steps and a button to the app's battery
 * settings. Nothing is fetched (the steps are static text), no permission is asked for (in particular not
 * REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, which the app does not declare), and the notice never comes back after it has
 * been shown once.
 */
object BackgroundStopNotice {

    /** Why the notice is shown; each has its own opening sentence. [aboutScan]: a scan was waiting, so the text says it is safe. */
    enum class Cause(val messageRes: Int, val aboutScan: Boolean = true) {
        /** Android 12+: the app's battery use is set to Restricted (or the maker's equivalent). */
        RESTRICTED(R.string.bg_stop_cause_restricted),
        /** Android 12+: Doze, App Standby or the job quota stopped the work. */
        BATTERY_SAVER(R.string.bg_stop_cause_saver),
        /** Any version: an import that should have started at once started much later (or only when the app reopened). */
        DELAYED(R.string.bg_stop_cause_delayed),
        /** Any version: a date reminder ran more than a day late on a phone that was on ([DateReminders.heldBack]). */
        REMINDER_LATE(R.string.bg_stop_cause_reminder, aboutScan = false)
    }

    /** Phone makers whose battery settings get their own steps; everything else gets [GENERIC]. */
    enum class Maker(val stepsRes: Int) {
        XIAOMI(R.string.bg_stop_steps_xiaomi),
        OPPO(R.string.bg_stop_steps_oppo),
        VIVO(R.string.bg_stop_steps_vivo),
        ONEPLUS(R.string.bg_stop_steps_oneplus),
        SAMSUNG(R.string.bg_stop_steps_samsung),
        HUAWEI(R.string.bg_stop_steps_huawei),
        TECNO(R.string.bg_stop_steps_tecno),
        GENERIC(R.string.bg_stop_steps_generic)
    }

    /**
     * The stop reasons that mean the phone, not the app or the user, ended the work to save battery. A stop the app
     * asked for, a user's force stop, a time-out or a pre-emption (the work is rescheduled at once) says nothing about
     * battery settings, so it gets no notice. Below Android 12 WorkManager reports no reason ([WorkInfo.STOP_REASON_UNKNOWN]).
     */
    fun causeFor(stopReason: Int, expedited: Boolean = true): Cause? = when (stopReason) {
        WorkInfo.STOP_REASON_BACKGROUND_RESTRICTION -> Cause.RESTRICTED
        WorkInfo.STOP_REASON_APP_STANDBY,
        WorkInfo.STOP_REASON_DEVICE_STATE -> Cause.BATTERY_SAVER
        // An expedited job that ran out of its quota (or was refused a foreground start) is stopped for quota, which
        // says nothing about the phone's battery settings (R3-m5); only an ordinary job's quota stop counts.
        WorkInfo.STOP_REASON_QUOTA -> if (expedited) null else Cause.BATTERY_SAVER
        else -> null
    }

    /**
     * The worker was stopped: on Android 12+ its stop reason says whether the phone ended it for battery; a battery
     * reason is remembered and, when the app may post notifications, shown at once. Below Android 12 there is no reason.
     * [expedited]: the scan import is always queued as expedited work, so a quota stop is not blamed on battery settings.
     */
    fun noteStop(context: Context, worker: ListenableWorker, notifications: AppNotifications?, expedited: Boolean = true) {
        if (!worker.isStopped) return
        val reason = if (Build.VERSION.SDK_INT >= 31) worker.stopReason else WorkInfo.STOP_REASON_UNKNOWN
        note(context, causeFor(reason, expedited))
        deliver(context, null, notifications)
    }

    /** Xiaomi, Redmi and POCO share HyperOS/MIUI; Oppo and Realme share ColorOS; iQOO is Vivo; Honor kept Huawei's settings. */
    fun makerOf(manufacturer: String?, brand: String?): Maker {
        val names = listOfNotNull(manufacturer, brand).map { it.trim().lowercase(java.util.Locale.ROOT) }
        fun any(vararg keys: String) = names.any { name -> keys.any { name == it || name.startsWith("$it ") } }
        return when {
            any("xiaomi", "redmi", "poco") -> Maker.XIAOMI
            any("oneplus") -> Maker.ONEPLUS
            any("oppo", "realme") -> Maker.OPPO
            any("vivo", "iqoo") -> Maker.VIVO
            any("samsung") -> Maker.SAMSUNG
            any("huawei", "honor") -> Maker.HUAWEI
            any("tecno") -> Maker.TECNO
            else -> Maker.GENERIC
        }
    }

    /** An import that starts this long after it was queued, on the same boot, was held back. */
    const val DELAYED_AFTER_MS = 15L * 60 * 1000

    /**
     * Whether an import was held back: its first run started [DELAYED_AFTER_MS] or more after it was queued, on the same
     * boot (a restart in between explains the wait by itself). Retries wait on purpose, so only the first run counts;
     * a request queued before this check existed carries no time and is never counted.
     */
    fun wasDelayed(queuedAtElapsed: Long, queuedOnBoot: Int, nowElapsed: Long, nowBoot: Int, attempt: Int): Boolean =
        attempt == 0 && queuedAtElapsed > 0 && queuedOnBoot >= 0 && queuedOnBoot == nowBoot &&
            nowElapsed - queuedAtElapsed >= DELAYED_AFTER_MS

    /** The device's boot count (Android 7+), or -1 when it cannot be read. */
    fun bootCount(context: Context): Int =
        runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1) }.getOrDefault(-1)

    fun elapsedNow(): Long = SystemClock.elapsedRealtime()

    /**
     * The settings pages to try, best first: the app's own page (Battery is one tap away there on every maker named
     * above), the system list of battery optimisation (no permission needed to open it), then Settings itself.
     */
    fun batterySettingsIntents(packageName: String): List<Intent> = buildList {
        add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        add(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        add(Intent(Settings.ACTION_SETTINGS))
    }.map { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    /** The first of [intents] that something on the phone can open, or null. */
    fun firstOpenable(intents: List<Intent>, canOpen: (Intent) -> Boolean): Intent? = intents.firstOrNull(canOpen)

    private fun canOpen(context: Context, intent: Intent): Boolean =
        runCatching { context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null }.getOrDefault(false)

    /** Opens the app's battery settings, falling back as [batterySettingsIntents] says. False when nothing opened. */
    fun openBatterySettings(context: Context): Boolean {
        for (intent in batterySettingsIntents(context.packageName)) {
            if (!canOpen(context, intent)) continue
            try {
                context.startActivity(intent)
                return true
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        return false
    }

    // ---- The once-only rule ----

    private const val PREFS = "background_stop_notice"
    private const val KEY_SHOWN = "shown"
    private const val KEY_PENDING = "pending"

    private fun prefs(context: Context) = (context.applicationContext ?: context).getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Remembers [cause] to be shown, unless the notice was already shown once or another cause is already waiting. */
    fun note(context: Context, cause: Cause?) {
        cause ?: return
        val prefs = prefs(context)
        if (prefs.getBoolean(KEY_SHOWN, false) || prefs.contains(KEY_PENDING)) return
        prefs.edit().putString(KEY_PENDING, cause.name).apply()
    }

    /** The cause waiting to be shown; null once the notice has been shown or when there is none. */
    fun pending(context: Context): Cause? {
        val prefs = prefs(context)
        if (prefs.getBoolean(KEY_SHOWN, false)) return null
        return prefs.getString(KEY_PENDING, null)?.let { name -> Cause.entries.firstOrNull { it.name == name } }
    }

    /** From now on the notice is never shown again. */
    fun markShown(context: Context) {
        prefs(context).edit().putBoolean(KEY_SHOWN, true).remove(KEY_PENDING).commit()
    }

    fun wasShown(context: Context): Boolean = prefs(context).getBoolean(KEY_SHOWN, false)

    /** The notice's text for [cause] on [maker]: the reason, that maker's steps, and (after a scan's hold-up) that nothing was lost. */
    fun text(context: Context, cause: Cause, maker: Maker): String = listOfNotNull(
        context.getString(cause.messageRes),
        context.getString(maker.stepsRes),
        if (cause.aboutScan) context.getString(R.string.bg_stop_nothing_lost) else null
    ).joinToString(" ")

    fun currentMaker(): Maker = makerOf(Build.MANUFACTURER, Build.BRAND)

    /** Set once the notice has been offered in the app in this process, so two workers never show it twice at once. */
    @Volatile private var offeredInApp = false

    /**
     * Shows the waiting notice, if any. As a notification when the app may post one (it stays in the shade, so the
     * steps can be read at leisure; counted as shown once posted); otherwise in the app while one of its screens is
     * open, as a message with a Battery settings button, counted as shown once it is tapped or goes away. When neither
     * is possible (permission or the "failures" channel off, and no screen open) it keeps waiting for the next run.
     */
    fun deliver(context: Context, operations: OperationRunner?, notifications: AppNotifications?) {
        val cause = pending(context) ?: return
        val app = context.applicationContext ?: context
        val text = text(app, cause, currentMaker())
        // Counted as shown only when it was really posted: a switched-off notice channel or a refused post falls through
        // to the in-app message below (R3-m4).
        if (notifications != null && canPostNotice(app, notifications) && postNotification(app, text, notifications)) {
            markShown(app)
            return
        }
        when {
            operations != null && notifications?.appVisible == true && !offeredInApp -> {
                offeredInApp = true
                operations.showMessage(
                    UiMessage(
                        text = app.getString(R.string.bg_stop_title) + "\n" + text,
                        actionLabel = app.getString(R.string.bg_stop_open_settings),
                        onAction = {
                            markShown(app)
                            openBatterySettings(app)
                        },
                        onDismiss = { markShown(app) },
                        isError = true
                    )
                )
            }
        }
    }

    /** Whether a notice can be shown: the app may post at all and the "failures" channel it uses is not switched off. */
    internal fun canPostNotice(context: Context, notifications: AppNotifications): Boolean {
        if (!notifications.canPost()) return false
        val channel = runCatching { NotificationManagerCompat.from(context).getNotificationChannelCompat(CHANNEL_ID) }.getOrNull()
        return channel == null || channel.importance != NotificationManagerCompat.IMPORTANCE_NONE
    }

    private fun postNotification(context: Context, text: String, notifications: AppNotifications): Boolean = runCatching {
        notifications.ensureChannels()
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(
            context, NOTIFICATION_ID, Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN), flags
        )
        val settings = firstOpenable(batterySettingsIntents(context.packageName)) { canOpen(context, it) }
            ?.let { PendingIntent.getActivity(context, NOTIFICATION_ID + 1, it, flags) }
        val notice = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(context.getString(R.string.bg_stop_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            // The text names no document, so it may show on the lock screen as it is.
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .apply { settings?.let { addAction(0, context.getString(R.string.bg_stop_open_settings), it) } }
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notice)
            true
        } catch (_: SecurityException) {
            false // Permission withdrawn between the check and the post: it waits for the next run.
        }
    }.getOrDefault(false)

    /** AppNotifications' "Failed tasks" channel ([AppNotifications.ensureChannels]): no new channel for a notice shown once. */
    private const val CHANNEL_ID = "failures"
    private const val NOTIFICATION_ID = 0x5CC0
}
