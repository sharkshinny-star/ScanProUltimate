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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.scanpro.R

/**
 * Runs while [OperationRunner] has work in flight. Without it, Android may kill the process a few
 * seconds after the user switches apps during a long OCR or export, and the work silently vanishes.
 * The service does nothing itself; its foreground notification is what keeps the process alive.
 *
 * Every start goes through [onStartCommand], which always calls startForeground before anything else,
 * including for the stop request: stopping with stopService() right after startForegroundService()
 * would otherwise crash on Android 8+ ("did not then call startForeground").
 */
class OperationForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val label = intent?.getStringExtra(EXTRA_LABEL)
        ensureChannel()
        // Refused when Android 15+'s daily data-sync budget is used up (or the app is not allowed to start one now):
        // the work carries on in its own scope without the notification, rather than the app crashing (F210).
        val started = runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(label),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
            )
        }.isSuccess
        if (!started) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        // The notification's Cancel button (F215): stops the running work the way the in-app Stop does; the work's
        // own finish then takes the notification down.
        if (intent?.action == ACTION_CANCEL) cancelHandler?.invoke()
        if (intent?.action == ACTION_STOP) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            // With the start id, a newer "show" request that is already queued keeps the service alive.
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15 limits data-sync services to a few hours a day; the work itself continues on its scope.
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(label: String?): Notification = notification(this, label)

    private fun ensureChannel() = ensureChannel(this)

    companion object {
        /** The ongoing notice, shared by this service and long WorkManager jobs ([workerForeground]). */
        internal fun notification(context: Context, label: String?, cancellable: Boolean = true): Notification =
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText(label ?: context.getString(R.string.operation_notification_working))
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
        internal fun workerForeground(context: Context, label: String?): androidx.work.ForegroundInfo {
            ensureChannel(context)
            // No Cancel: saving a scan can't be stopped, and the button only started a second "Working…" notice.
            val notice = notification(context, label, cancellable = false)
            return if (Build.VERSION.SDK_INT >= 29) {
                androidx.work.ForegroundInfo(WORKER_NOTIFICATION_ID, notice, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else androidx.work.ForegroundInfo(WORKER_NOTIFICATION_ID, notice)
        }

        private const val WORKER_NOTIFICATION_ID = 0x5CA8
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

        /** Shows (or updates) the "working" notification. A refusal, e.g. from the background on Android 12+, is harmless. */
        fun show(context: Context, label: String?) {
            runCatching {
                ContextCompat.startForegroundService(context, intent(context).putExtra(EXTRA_LABEL, label))
            }
        }

        fun stop(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, intent(context).setAction(ACTION_STOP)) }
        }

        private fun intent(context: Context) = Intent(context, OperationForegroundService::class.java)
    }
}
