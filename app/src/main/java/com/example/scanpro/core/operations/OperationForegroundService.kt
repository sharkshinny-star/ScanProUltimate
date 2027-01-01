package com.example.scanpro.core.operations

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.scanpro.R
import android.app.ActivityManager
import android.content.pm.PackageManager
import androidx.annotation.VisibleForTesting
import androidx.core.app.NotificationManagerCompat
import androidx.work.ForegroundInfo
import java.util.concurrent.atomic.AtomicInteger

/**
 * Runs while [OperationRunner] has work in flight. Without it, Android may kill the process a few
 * seconds after the user switches apps during a long OCR or export, and the work silently vanishes.
 * The service does none of the work itself: its foreground notification keeps the process alive, and its wake lock keeps
 * the processor running once the screen goes off (a foreground service alone does not stop the phone suspending).
 *
 * Every start goes through [onStartCommand], which always calls startForeground before anything else,
 * including for the stop request: stopping with stopService() right after startForegroundService()
 * would otherwise crash on Android 8+ ("did not then call startForeground").
 */
class OperationForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        pendingStarts.updateAndGet { (it - 1).coerceAtLeast(0) }
        val label = intent?.getStringExtra(EXTRA_LABEL)
        ensureChannel()
        // Refused when Android 15+'s daily data-sync budget is used up (or the app is not allowed to start one now):
        // the work carries on in its own scope without the notification, rather than the app crashing (F210).
        // [show] no longer starts the service where Android 12+ refuses background starts (R109), so this is left for
        // the daily budget: Android documents that refusal as this exception from startForeground, after which
        // stopping is the expected handling (whether a phone maker's build still reports "did not call startForeground"
        // then needs a device: R109).
        val started = runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(label),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
            )
        }.isSuccess
        if (!started) {
            inForeground = false
            releaseWakeLock()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        inForeground = true
        // Only a plain "show" request means work is running: Cancel's button can start the service with none.
        if (intent != null && intent.action == null) acquireWakeLock()
        // The notification's Cancel button (F215): stops the running work the way the in-app Stop does; the work's
        // own finish then takes the notification down.
        if (intent?.action == ACTION_CANCEL) cancelHandler?.invoke()
        if (intent?.action == ACTION_STOP) {
            inForeground = false
            releaseWakeLock()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            // With the start id, a newer "show" request that is already queued keeps the service alive.
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        inForeground = false
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15 limits data-sync services to a few hours a day; the work itself continues on its scope.
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /**
     * One lock however many starts arrive, so one release lets it go; each start renews the time limit, which is there
     * only in case the stop never comes. A phone that refuses the lock behaves as it would without one.
     */
    private fun acquireWakeLock() {
        runCatching {
            val lock = wakeLock ?: getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
                .apply { setReferenceCounted(false) }
                .also { wakeLock = it }
            lock.acquire(WAKE_LOCK_LIMIT_MS)
        }
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
    }

    private fun buildNotification(label: String?): Notification = notification(this, label)

    private fun ensureChannel() = ensureChannel(this)

    companion object {
        /** The ongoing notice, shared by this service and long WorkManager jobs ([workerForeground]). */
        internal fun notification(context: Context, label: String?, cancellable: Boolean = true, percent: Int? = null): Notification =
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .apply {
                    val doing = label ?: context.getString(R.string.operation_notification_working)
                    if (percent == null) setContentTitle(context.getString(R.string.app_name)).setContentText(doing)
                    // How far it is, with a bar (F1046). Never the file's name: a notification can be read on the lock screen.
                    else setContentTitle(doing).setContentText(context.getString(R.string.operation_notification_percent, percent)).setProgress(100, percent, false)
                }
                .setOngoing(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .apply {
                    if (cancellable) addAction(
                        0,
                        context.getString(R.string.common_cancel),
                        PendingIntent.getService(
                            context, 1, intent(context).setAction(ACTION_CANCEL), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                        )
                    )
                }
                .build()

        internal fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, context.getString(R.string.operation_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
                    description = context.getString(R.string.operation_channel_description)
                    setShowBadge(false)
                }
            )
        }

        /**
         * Makes a WorkManager job a foreground job with the same notice (R95): a long scan import waiting behind a
         * backup could pass the job time limit and be stopped and started again from the beginning.
         */
        internal fun workerForeground(context: Context, label: String?, percent: Int? = null): ForegroundInfo {
            ensureChannel(context)
            // No Cancel: saving a scan can't be stopped, and the button only started a second "Working…" notice.
            val notice = notification(context, label, cancellable = false, percent = percent)
            return if (Build.VERSION.SDK_INT >= 29) {
                ForegroundInfo(WORKER_NOTIFICATION_ID, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else ForegroundInfo(WORKER_NOTIFICATION_ID, notice)
        }

        private const val WORKER_NOTIFICATION_ID = 0x5CA8
        private const val WAKE_LOCK_TAG = "ScanPro:operation"
        private const val WAKE_LOCK_LIMIT_MS = 55 * 60 * 1000L
        private const val CHANNEL_ID = "operations"
        private const val NOTIFICATION_ID = 0x5CA7
        private const val EXTRA_LABEL = "label"
        private const val ACTION_STOP = "com.example.scanpro.action.STOP_OPERATION_SERVICE"
        private const val ACTION_CANCEL = "com.example.scanpro.action.CANCEL_OPERATION"

        /**
         * What the notification's Cancel button does; set by [OperationRunner], which owns the running work. Null
         * (nothing happens) if the process was restarted and no work is running.
         */
        @Volatile
        var cancelHandler: (() -> Unit)? = null

        /** Starts handed to Android that the service has not yet received; stopService before they arrive would crash. */
        private val pendingStarts = AtomicInteger()

        @VisibleForTesting
        internal fun resetForTest() {
            pendingStarts.set(0)
            inForeground = false
            appVisible = { _ ->
                val info = ActivityManager.RunningAppProcessInfo()
                ActivityManager.getMyMemoryState(info)
                info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
            }
        }

        /** Whether the service is running in the foreground now. */
        @Volatile
        internal var inForeground = false

        /**
         * Whether ScanPro has a screen the user can see. Android 12+ refuses a foreground-service start from an app without
         * one; a test replaces it.
         */
        @VisibleForTesting
        internal var appVisible: (Context) -> Boolean = { _ ->
            val info = ActivityManager.RunningAppProcessInfo()
            ActivityManager.getMyMemoryState(info)
            info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
        }

        /**
         * Shows (or updates) the "working" notification (R109). The service is started only when Android allows it, so it
         * is never started as a foreground service that then cannot call startForeground:
         * - already in the foreground: only the notification's text changes, with no new start;
         * - Android 12+ with no visible screen: not started (Android would refuse); the work carries on in its own scope
         *   without the notification, as it did when the start was refused;
         * - otherwise started; onStartCommand then calls startForeground first.
         */
        fun show(context: Context, label: String?, percent: Int? = null) {
            if (inForeground) {
                // Without the notification permission (Android 13+) the notice isn't shown anyway: nothing to update.
                val allowed = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
                    context, android.Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (allowed) runCatching {
                    NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification(context, label, percent = percent))
                }
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !appVisible(context)) return
            pendingStarts.incrementAndGet()
            val started = runCatching {
                ContextCompat.startForegroundService(context, intent(context).putExtra(EXTRA_LABEL, label))
            }.isSuccess
            if (!started) pendingStarts.decrementAndGet()
        }

        /**
         * Takes the notification down. Asked through a start, so it is safe right after [show]. Android 12+ refuses that
         * start while ScanPro is in the background (work that ends after the user left), which used to leave "Working…"
         * up until Android's own time limit (R109): the service, already in the foreground with nothing on its way to it,
         * is then stopped directly, which cannot hit the "did not then call startForeground" crash.
         */
        fun stop(context: Context) {
            pendingStarts.incrementAndGet()
            val asked = runCatching { ContextCompat.startForegroundService(context, intent(context).setAction(ACTION_STOP)) }.isSuccess
            if (asked) return
            pendingStarts.decrementAndGet()
            if (inForeground && pendingStarts.get() == 0) {
                runCatching { context.stopService(intent(context)) }
                inForeground = false
            }
        }

        private fun intent(context: Context) = Intent(context, OperationForegroundService::class.java)
    }
}
