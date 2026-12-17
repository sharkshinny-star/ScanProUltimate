package com.example.scanpro.core.notifications

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.MainActivity
import com.example.scanpro.R
import com.example.scanpro.data.SettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** S7 (#14): a scheduled backup that could not run says so outside Settings too, and opens the Backup page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ScheduledBackupNoticeTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val settings = SettingsStore(context)
    private val notifications = AppNotifications(context, settings)
    private val manager get() = shadowOf(context.getSystemService(NotificationManager::class.java))

    @Before fun allow() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifications.appVisible = false
        // The settings store is shared by the tests of a run: start from the default (on).
        runBlocking { settings.setNotifyFailures(true) }
    }

    @Test fun aFailedRunPostsANoticeThatOpensTheBackupPage() = runBlocking {
        notifications.scheduledBackupProblem(AppNotifications.BackupProblem.FOLDER_LOST)
        val posted = manager.allNotifications.single()
        assertEquals(context.getString(R.string.notify_backup_failed_title), posted.extras.getString("android.title"))
        assertEquals(context.getString(R.string.notify_backup_folder_lost_body), posted.extras.getCharSequence("android.text")?.toString())
        assertEquals("failures channel", "failures", posted.channelId)
        val tap = shadowOf(posted.contentIntent).savedIntent
        assertEquals(MainActivity.ACTION_OPEN_BACKUP, tap.action)
    }

    @Test fun eachProblemHasItsOwnText() {
        val texts = AppNotifications.BackupProblem.entries.map { backupProblemText(it) }
        assertEquals(3, texts.toSet().size)
    }

    @Test fun theFailedTasksSwitchTurnsItOff() = runBlocking {
        settings.setNotifyFailures(false)
        notifications.scheduledBackupProblem(AppNotifications.BackupProblem.FAILED)
        assertEquals(0, manager.allNotifications.size)
    }

    @Test fun noNoticeWhileTheAppIsOnScreen() = runBlocking {
        notifications.appVisible = true
        notifications.scheduledBackupProblem(AppNotifications.BackupProblem.PASSWORD_LOST)
        assertEquals(0, manager.allNotifications.size)
    }

    @Test fun aLaterGoodRunClearsTheNotice() = runBlocking {
        notifications.scheduledBackupProblem(AppNotifications.BackupProblem.FAILED)
        assertNotNull(manager.allNotifications.firstOrNull())
        notifications.clearScheduledBackupProblem()
        assertTrue(manager.allNotifications.isEmpty())
    }
}
