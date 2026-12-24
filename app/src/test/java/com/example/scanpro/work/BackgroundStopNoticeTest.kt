package com.example.scanpro.work

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.workDataOf
import com.example.scanpro.R
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationForegroundService
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.model.ScanMode
import com.example.scanpro.work.BackgroundStopNotice.Cause
import com.example.scanpro.work.BackgroundStopNotice.Maker
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** W6-A: background survival on phones that stop the app's work to save battery. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BackgroundStopNoticeTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun clean() {
        context.getSharedPreferences("background_stop_notice", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun onlyBatteryStopsGetANotice() {
        assertEquals(Cause.RESTRICTED, BackgroundStopNotice.causeFor(WorkInfo.STOP_REASON_BACKGROUND_RESTRICTION))
        assertEquals(Cause.BATTERY_SAVER, BackgroundStopNotice.causeFor(WorkInfo.STOP_REASON_APP_STANDBY))
        // R3-m5: a quota stop of an expedited job is not a battery stop; an ordinary job's still is.
        assertNull(BackgroundStopNotice.causeFor(WorkInfo.STOP_REASON_QUOTA))
        assertNull(BackgroundStopNotice.causeFor(WorkInfo.STOP_REASON_QUOTA, expedited = true))
        assertEquals(Cause.BATTERY_SAVER, BackgroundStopNotice.causeFor(WorkInfo.STOP_REASON_QUOTA, expedited = false))
        assertEquals(Cause.BATTERY_SAVER, BackgroundStopNotice.causeFor(WorkInfo.STOP_REASON_DEVICE_STATE))
        listOf(
            WorkInfo.STOP_REASON_UNKNOWN, WorkInfo.STOP_REASON_NOT_STOPPED, WorkInfo.STOP_REASON_CANCELLED_BY_APP,
            WorkInfo.STOP_REASON_PREEMPT, WorkInfo.STOP_REASON_TIMEOUT, WorkInfo.STOP_REASON_USER,
            WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT, WorkInfo.STOP_REASON_SYSTEM_PROCESSING,
            WorkInfo.STOP_REASON_ESTIMATED_APP_LAUNCH_TIME_CHANGED, WorkInfo.STOP_REASON_CONSTRAINT_CHARGING
        ).forEach { assertNull("reason $it", BackgroundStopNotice.causeFor(it)) }
    }

    @Test fun eachMakerGetsItsOwnSteps() {
        assertEquals(Maker.XIAOMI, BackgroundStopNotice.makerOf("Xiaomi", "Redmi"))
        assertEquals(Maker.XIAOMI, BackgroundStopNotice.makerOf("Xiaomi", "POCO"))
        assertEquals(Maker.OPPO, BackgroundStopNotice.makerOf("OPPO", "OPPO"))
        assertEquals(Maker.OPPO, BackgroundStopNotice.makerOf("realme", "realme"))
        assertEquals(Maker.VIVO, BackgroundStopNotice.makerOf("vivo", "iQOO"))
        assertEquals(Maker.ONEPLUS, BackgroundStopNotice.makerOf("OnePlus", "OnePlus"))
        assertEquals(Maker.SAMSUNG, BackgroundStopNotice.makerOf("samsung", "samsung"))
        assertEquals(Maker.HUAWEI, BackgroundStopNotice.makerOf("HUAWEI", "HUAWEI"))
        assertEquals(Maker.HUAWEI, BackgroundStopNotice.makerOf("HONOR", "HONOR"))
        assertEquals(Maker.TECNO, BackgroundStopNotice.makerOf("TECNO", "TECNO"))
        assertEquals(Maker.TECNO, BackgroundStopNotice.makerOf("TECNO MOBILE LIMITED", "TECNO"))
        assertEquals(Maker.TECNO, BackgroundStopNotice.makerOf("TECNO MOBILE LIMITED", null))
        assertEquals(Maker.GENERIC, BackgroundStopNotice.makerOf("Google", "google"))
        assertEquals(Maker.GENERIC, BackgroundStopNotice.makerOf(null, null))
        // Not fooled by a name that merely contains another maker's.
        assertEquals(Maker.GENERIC, BackgroundStopNotice.makerOf("Vivobook Labs", "generic"))
        assertEquals(Maker.GENERIC, BackgroundStopNotice.makerOf("Tecnologia", "generic"))
        // Every cause and maker has text.
        Cause.entries.forEach { cause ->
            Maker.entries.forEach { maker ->
                val text = BackgroundStopNotice.text(context, cause, maker)
                assertTrue(text.contains(context.getString(maker.stepsRes)))
                assertTrue(text.startsWith(context.getString(cause.messageRes)))
            }
        }
    }

    @Test fun tecnoAndVivoStepsNameAutoStartInEveryLanguage() {
        val autoStart = mapOf(
            "en" to ("Auto-start" to "Autostart"), "hi" to ("ऑटो-स्टार्ट" to "ऑटोस्टार्ट"),
            "kn" to ("ಆಟೋ-ಸ್ಟಾರ್ಟ್" to "ಆಟೋಸ್ಟಾರ್ಟ್"), "ml" to ("ഓട്ടോ-സ്റ്റാർട്ട്" to "ഓട്ടോസ്റ്റാർട്ട്"),
            "ta" to ("ஆட்டோ-ஸ்டார்ட்" to "ஆட்டோஸ்டார்ட்"), "te" to ("ఆటో-స్టార్ట్" to "ఆటోస్టార్ట్")
        )
        autoStart.forEach { (language, names) ->
            val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
            val local = context.createConfigurationContext(config)
            val tecno = local.getString(Maker.TECNO.stepsRes)
            assertTrue("$language: $tecno", tecno.startsWith(local.getString(Maker.GENERIC.stepsRes)))
            assertTrue("$language: $tecno", tecno.contains("Phone Master") && tecno.contains(names.first))
            val vivo = local.getString(Maker.VIVO.stepsRes)
            assertTrue("$language: $vivo", vivo.contains(names.second))
        }
    }

    @Test fun onlyALongHoldUpOnTheSameBootOnItsFirstRunCounts() {
        val queued = 1_000L
        val late = queued + BackgroundStopNotice.DELAYED_AFTER_MS
        assertTrue(BackgroundStopNotice.wasDelayed(queued, 7, late, 7, attempt = 0))
        assertFalse(BackgroundStopNotice.wasDelayed(queued, 7, late - 1, 7, attempt = 0))
        assertFalse("a restart explains the wait", BackgroundStopNotice.wasDelayed(queued, 7, late, 8, attempt = 0))
        assertFalse("retries wait on purpose", BackgroundStopNotice.wasDelayed(queued, 7, late, 7, attempt = 1))
        assertFalse("no recorded time", BackgroundStopNotice.wasDelayed(0L, 7, late, 7, attempt = 0))
        assertFalse("boot count unknown", BackgroundStopNotice.wasDelayed(queued, -1, late, -1, attempt = 0))
    }

    @Test fun theNoticeIsShownOnceEver() {
        assertNull(BackgroundStopNotice.pending(context))
        BackgroundStopNotice.note(context, null)
        assertNull(BackgroundStopNotice.pending(context))
        BackgroundStopNotice.note(context, Cause.RESTRICTED)
        BackgroundStopNotice.note(context, Cause.DELAYED)
        assertEquals("the first cause waits; a second does not replace it", Cause.RESTRICTED, BackgroundStopNotice.pending(context))
        BackgroundStopNotice.markShown(context)
        assertTrue(BackgroundStopNotice.wasShown(context))
        assertNull(BackgroundStopNotice.pending(context))
        BackgroundStopNotice.note(context, Cause.BATTERY_SAVER)
        assertNull("never again after it was shown", BackgroundStopNotice.pending(context))
    }

    @Test fun aWaitingNoticeIsPostedOnceAsANotification() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifications = AppNotifications(context, SettingsStore(context))
        val manager = context.getSystemService(NotificationManager::class.java)
        BackgroundStopNotice.note(context, Cause.BATTERY_SAVER)
        BackgroundStopNotice.deliver(context, null, notifications)
        assertEquals(1, shadowOf(manager).allNotifications.size)
        val posted = shadowOf(manager).allNotifications.single()
        assertEquals(context.getString(R.string.bg_stop_title), shadowOf(posted).contentTitle.toString())
        assertTrue(BackgroundStopNotice.wasShown(context))
        manager.cancelAll()
        BackgroundStopNotice.note(context, Cause.RESTRICTED)
        BackgroundStopNotice.deliver(context, null, notifications)
        assertEquals("not posted a second time", 0, shadowOf(manager).allNotifications.size)
    }

    @Test fun aLateReminderGetsTheMakersStepsOnceAndNothingAboutScans() {
        val text = BackgroundStopNotice.text(context, Cause.REMINDER_LATE, Maker.SAMSUNG)
        assertTrue(text, text.startsWith(context.getString(R.string.bg_stop_cause_reminder)))
        assertTrue(text, text.endsWith(context.getString(R.string.bg_stop_steps_samsung)))
        val lost = context.getString(R.string.bg_stop_nothing_lost)
        Cause.entries.filter { it != Cause.REMINDER_LATE }
            .forEach { assertTrue(it.name, BackgroundStopNotice.text(context, it, Maker.SAMSUNG).endsWith(lost)) }

        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifications = AppNotifications(context, SettingsStore(context))
        val manager = context.getSystemService(NotificationManager::class.java)
        repeat(2) { round ->
            BackgroundStopNotice.note(context, Cause.REMINDER_LATE)
            BackgroundStopNotice.deliver(context, null, notifications)
            assertEquals("round $round", if (round == 0) 1 else 0, shadowOf(manager).allNotifications.size)
            manager.cancelAll()
        }
    }

    // Both kinds of a document's reminder can run after the day: the passed notice always uses the day's own tag.
    @Test fun aPassedDateIsPostedUnderTheDaysOwnTag() = runBlocking {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifications = AppNotifications(context, SettingsStore(context))
        val manager = context.getSystemService(NotificationManager::class.java)
        repeat(2) { notifications.documentDateReminder("doc", "12 Jan 2027", dayBefore = false, passed = true) }
        val posted = manager.activeNotifications.single()
        assertEquals(AppNotifications.documentReminderTag("doc", dayBefore = false), posted.tag)
        assertEquals(context.getString(R.string.r4_remind_body_passed, "12 Jan 2027"), shadowOf(posted.notification).contentText.toString())
    }

    @Test fun withNowhereToShowItTheNoticeKeepsWaiting() {
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifications = AppNotifications(context, SettingsStore(context))
        BackgroundStopNotice.note(context, Cause.DELAYED)
        BackgroundStopNotice.deliver(context, null, notifications)
        assertFalse(BackgroundStopNotice.wasShown(context))
        assertEquals(Cause.DELAYED, BackgroundStopNotice.pending(context))
    }

    // R3-m4: with the "failures" channel switched off the post is dropped by Android; the notice must not count as shown.
    @Test fun aSwitchedOffChannelIsNotShownAndTheNoticeKeepsWaiting() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifications = AppNotifications(context, SettingsStore(context))
        notifications.ensureChannels()
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.getNotificationChannel("failures").importance = NotificationManager.IMPORTANCE_NONE
        BackgroundStopNotice.note(context, Cause.BATTERY_SAVER)
        BackgroundStopNotice.deliver(context, null, notifications)
        assertEquals(0, shadowOf(manager).allNotifications.size)
        assertFalse(BackgroundStopNotice.wasShown(context))
        assertEquals(Cause.BATTERY_SAVER, BackgroundStopNotice.pending(context))
        assertFalse("so the in-app message is the way to show it", BackgroundStopNotice.canPostNotice(context, notifications))
        manager.getNotificationChannel("failures").importance = NotificationManager.IMPORTANCE_DEFAULT
        assertTrue(BackgroundStopNotice.canPostNotice(context, notifications))
    }

    @Test fun batterySettingsFallBackSafely() {
        val intents = BackgroundStopNotice.batterySettingsIntents("com.example")
        assertEquals(
            listOf(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, Settings.ACTION_SETTINGS),
            intents.map(Intent::getAction)
        )
        assertEquals("package:com.example", intents.first().dataString)
        assertTrue(intents.all { it.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0 })
        // The app's page missing (some ROMs): the battery list; nothing at all: null, never a crash.
        assertEquals(
            Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
            BackgroundStopNotice.firstOpenable(intents) { it.action != Settings.ACTION_APPLICATION_DETAILS_SETTINGS }?.action
        )
        assertNull(BackgroundStopNotice.firstOpenable(intents) { false })
        // No permission is needed for any of them (REQUEST_IGNORE_BATTERY_OPTIMIZATIONS is not declared).
        assertTrue(intents.none { it.action == Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS })
    }

    @Test fun theImportIsExpeditedWithTheOrdinaryFallback() {
        val request = ImportScanWorker.workRequest(workDataOf(ImportScanWorker.KEY_MODE to "DOCUMENT"), "s1", queuedAtElapsed = 5_000L, queuedOnBoot = 3)
        assertTrue(request.workSpec.expedited)
        assertEquals(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST, request.workSpec.outOfQuotaPolicy)
        assertEquals(5_000L, request.workSpec.input.getLong(ImportScanWorker.KEY_QUEUED_AT_ELAPSED, 0L))
        assertEquals(3, request.workSpec.input.getInt(ImportScanWorker.KEY_QUEUED_ON_BOOT, -1))
        assertEquals("DOCUMENT", request.workSpec.input.getString(ImportScanWorker.KEY_MODE))
    }

    @Test fun aFullInputKeepsItsPagesAndDropsOnlyTheTime() {
        // The largest input WorkManager accepts: adding the time would take it over the 10 KB limit.
        fun fits(n: Int) = runCatching { workDataOf("pad" to "x".repeat(n)).toByteArray() }.isSuccess
        var n = 10_240
        while (!fits(n)) n--
        val input = workDataOf("pad" to "x".repeat(n))
        val withTime = ImportScanWorker.withQueuedTime(input, 5_000L, 3)
        assertEquals(input.getString("pad"), withTime.getString("pad"))
        assertEquals(0L, withTime.getLong(ImportScanWorker.KEY_QUEUED_AT_ELAPSED, 0L))
        // A normal input gets it.
        assertEquals(5_000L, ImportScanWorker.withQueuedTime(workDataOf("a" to "b"), 5_000L, 3).getLong(ImportScanWorker.KEY_QUEUED_AT_ELAPSED, 0L))
    }

    @Test fun theForegroundNoticeIsTheSharedDataSyncOne() {
        val info = OperationForegroundService.workerForeground(context, ImportScanWorker.startLabel(context, ScanMode.DOCUMENT))
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC, info.foregroundServiceType)
        val again = OperationForegroundService.workerForeground(context, "x")
        assertEquals("one shared notice id", info.notificationId, again.notificationId)
    }
}
