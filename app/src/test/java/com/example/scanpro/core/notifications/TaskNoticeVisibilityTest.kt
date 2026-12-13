package com.example.scanpro.core.notifications

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.SettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TaskNoticeVisibilityTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun staleNoticeIsDroppedWhenAppIsVisibleAtPostTime() {
        assertFalse(mayPostTaskNotice(onlyWhileHidden = true, appVisible = true))
        assertTrue(mayPostTaskNotice(onlyWhileHidden = true, appVisible = false))
        assertTrue("reminders post regardless", mayPostTaskNotice(onlyWhileHidden = false, appVisible = true))
    }

    @Test fun finishedNoticePostsOnlyWhileHidden() = runBlocking {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifications = AppNotifications(context, SettingsStore(context))
        val manager = context.getSystemService(NotificationManager::class.java)
        notifications.appVisible = true
        notifications.taskFinished("x")
        assertEquals(0, shadowOf(manager).allNotifications.size)
        notifications.appVisible = false
        notifications.taskFinished("x")
        assertEquals(1, shadowOf(manager).allNotifications.size)
    }
}
