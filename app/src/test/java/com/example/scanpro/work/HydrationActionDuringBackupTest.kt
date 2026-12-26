package com.example.scanpro.work

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.notifications.AppNotifications
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * While Android backs up the app, its process runs with a plain [Application] and Hilt cannot inject. A button on a
 * drink-water notice tapped then must not crash the app (and stop the backup).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [24, 35])
class HydrationActionDuringBackupTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    /** How many notices are left after [action] was tapped on a drink-water notice. */
    private fun noticesAfter(action: String): Int {
        @Suppress("DEPRECATION")
        manager.notify(AppNotifications.ID_WATER, Notification.Builder(context).setSmallIcon(android.R.drawable.ic_dialog_info).build())
        assertEquals(1, shadowOf(manager).size())
        HydrationActionReceiver().onReceive(context, Intent(context, HydrationActionReceiver::class.java).setAction(action))
        return shadowOf(manager).size()
    }

    @Test fun drankPutsTheNoticeAway() = assertEquals(0, noticesAfter(HydrationActionReceiver.ACTION_DRANK))

    @Test fun skipPutsTheNoticeAway() = assertEquals(0, noticesAfter(HydrationActionReceiver.ACTION_SKIP))

    /** It cannot be queued here, so the notice stays for another tap instead of being lost. */
    @Test fun inThirtyMinutesKeepsTheNotice() = assertEquals(1, noticesAfter(HydrationActionReceiver.ACTION_SNOOZE))
}
