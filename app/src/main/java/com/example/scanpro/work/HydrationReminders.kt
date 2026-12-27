package com.example.scanpro.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.notifications.HydrationSchedule
import com.example.scanpro.data.SettingsStore
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.migration.OptionalInject
import dagger.hilt.android.migration.OptionalInjectCheck
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Schedules the drink-water reminders ([HydrationSchedule]). One piece of delayed work waits for the next reminder;
 * when it runs it shows the notice and queues the one after. WorkManager keeps the queue across restarts, so no
 * boot permission or exact-alarm permission is needed; a reminder may arrive a few minutes late, never early.
 */
@Singleton
class HydrationReminders @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsStore,
    private val notifications: AppNotifications
) {
    /** At app start: keeps the queue alive while the reminders are on, and empties it while they are off. */
    suspend fun sync() {
        if (settings.hydrationReminders.first()) schedule(ExistingWorkPolicy.KEEP) else cancel()
    }

    /** The switch in Settings. */
    suspend fun setEnabled(enabled: Boolean) {
        settings.setHydrationReminders(enabled)
        if (enabled) schedule(ExistingWorkPolicy.REPLACE) else cancel()
    }

    /** The timings in Settings: the queued reminder moves to the new times at once. */
    suspend fun setTiming(timing: HydrationSchedule.Timing) {
        settings.setHydrationTiming(timing)
        if (settings.hydrationReminders.first()) schedule(ExistingWorkPolicy.REPLACE)
    }

    internal suspend fun schedule(policy: ExistingWorkPolicy, nowMs: Long = System.currentTimeMillis()) {
        val next = HydrationSchedule.next(nowMs, settings.hydrationTiming.first())
        val request = OneTimeWorkRequestBuilder<HydrationWorker>()
            .setInitialDelay((next.atMs - nowMs).coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(HydrationWorker.KEY_DUE_AT to next.atMs))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_NAME, policy, request)
    }

    /** "In 30 min": the notice comes back once after [HydrationSchedule.SNOOZE_MS], outside the day's timetable. */
    fun snooze(nowMs: Long = System.currentTimeMillis()) {
        val request = OneTimeWorkRequestBuilder<HydrationWorker>()
            .setInitialDelay(HydrationSchedule.SNOOZE_MS, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(HydrationWorker.KEY_DUE_AT to nowMs + HydrationSchedule.SNOOZE_MS, HydrationWorker.KEY_SNOOZE to true))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(SNOOZE_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    private fun cancel() {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME)
        WorkManager.getInstance(context).cancelUniqueWork(SNOOZE_NAME)
        notifications.clearDrinkWater()
    }

    private companion object {
        const val UNIQUE_NAME = "scanpro-drink-water"
        const val SNOOZE_NAME = "scanpro-drink-water-snooze"
    }
}

@HiltWorker
class HydrationWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val settings: SettingsStore,
    private val notifications: AppNotifications,
    private val reminders: HydrationReminders
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        // Switched off since this was queued: nothing is shown and nothing more is queued.
        if (!settings.hydrationReminders.first()) return Result.success()
        val now = System.currentTimeMillis()
        val dueAt = inputData.getLong(KEY_DUE_AT, 0L)
        val snoozed = inputData.getBoolean(KEY_SNOOZE, false)
        val timing = settings.hydrationTiming.first()
        // Not shown when late, nor when queued for a time that is no longer one of the day's reminders (a snoozed
        // notice is outside the timetable by design).
        if (HydrationSchedule.isDue(dueAt, now) && (snoozed || HydrationSchedule.isSlot(dueAt, timing))) {
            runCatching { notifications.drinkWater(HydrationSchedule.wording(HydrationSchedule.minuteOfDay(dueAt), timing), HydrationSchedule.turn(dueAt)) }
        }
        // A snoozed notice is a one-off: the day's timetable runs on in its own queue.
        if (snoozed) return Result.success()
        // Appended, not replaced: replacing work of the same name would cancel this very run.
        reminders.schedule(ExistingWorkPolicy.APPEND_OR_REPLACE, now)
        return Result.success()
    }

    companion object {
        const val KEY_DUE_AT = "dueAt"
        const val KEY_SNOOZE = "snooze"
    }
}

/**
 * The buttons on a drink-water notice. "I drank" and "Skip" only put the notice away; neither answer is kept anywhere,
 * so the app holds no record of what the user drinks (see `PLAY_STORE_CHECKLIST.md` section 3). "In 30 min" brings
 * it back once, half an hour later. None of them opens the app.
 *
 * OptionalInject: without it, a button tapped while Android backs up or transfers the app crashes it (see [onReceive]).
 */
@OptionalInject
@AndroidEntryPoint
class HydrationActionReceiver : BroadcastReceiver() {
    @Inject lateinit var notifications: AppNotifications
    @Inject lateinit var reminders: HydrationReminders

    override fun onReceive(context: Context, intent: Intent) {
        // While Android backs up the app, its process runs with a plain Application, so nothing is injected and WorkManager
        // cannot be used (as in MainActivity.onCreate). "I drank" and "Skip" still put the notice away; "In 30 min" cannot
        // be queued, so its notice stays and can be tapped again.
        if (!OptionalInjectCheck.wasInjectedByHilt(this)) {
            if (intent.action == ACTION_DRANK || intent.action == ACTION_SKIP) {
                NotificationManagerCompat.from(context).cancel(AppNotifications.ID_WATER)
            }
            return
        }
        when (intent.action) {
            ACTION_DRANK, ACTION_SKIP -> notifications.clearDrinkWater()
            ACTION_SNOOZE -> {
                notifications.clearDrinkWater()
                reminders.snooze()
            }
        }
    }

    companion object {
        const val ACTION_DRANK = "com.example.scanpro.action.DRINK_WATER_DRANK"
        const val ACTION_SKIP = "com.example.scanpro.action.DRINK_WATER_SKIP"
        const val ACTION_SNOOZE = "com.example.scanpro.action.DRINK_WATER_SNOOZE"
    }
}
