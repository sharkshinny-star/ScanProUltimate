package com.example.scanpro.feature.document

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.notifications.AppNotifications
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** m9: a reminder is not "set" while its own "Document reminders" channel is switched off in the system's settings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReminderChannelTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val manager get() = app.getSystemService(NotificationManager::class.java)

    @Test
    fun `a channel switched off counts as notifications off`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val actions = AndroidReminderActions(app)
        // No channel yet (the app creates it on first use): nothing says it is off.
        assertTrue(actions.canNotify())
        manager.createNotificationChannel(NotificationChannel(AppNotifications.CHANNEL_DOC_REMINDERS, "Document reminders", NotificationManager.IMPORTANCE_DEFAULT))
        assertTrue(actions.canNotify())
        manager.createNotificationChannel(NotificationChannel(AppNotifications.CHANNEL_DOC_REMINDERS, "Document reminders", NotificationManager.IMPORTANCE_NONE))
        assertTrue(AppNotifications.documentRemindersChannelOff(app))
        assertFalse(actions.canNotify())
    }
}
