package com.example.scanpro.feature.settings

import android.app.Application
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.data.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Notifications page shows what will really happen (no switch reads "on" under "Notifications are off"), the
 * switches start on the store's own defaults, and the Backup reminder switch lives on the Backup page.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class NotificationsRealStateTest {
    @get:Rule val rule = createComposeRule()
    private val context: Application = ApplicationProvider.getApplicationContext()
    /** The pages are drawn inside the screen's own scrolling column; a test supplies one. */
    @androidx.compose.runtime.Composable
    private fun Scrolling(content: @androidx.compose.runtime.Composable () -> Unit) {
        androidx.compose.foundation.layout.Column(
            androidx.compose.ui.Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())
        ) { content() }
    }
    private fun text(id: Int) = context.getString(id)

    @Test fun firstFrameDefaultsMatchTheStore() = runBlocking {
        val store = SettingsStore(context)
        val start = NotificationSettings()
        assertEquals(store.notifyFinished.first(), start.finished)
        assertEquals(store.notifyFailures.first(), start.failures)
        assertEquals(store.notifyTrash.first(), start.trash)
        assertEquals(store.notifyBackup.first(), start.backup)
        assertEquals(store.hydrationReminders.first(), start.water)
    }

    @Test fun blockedNotificationsShowEverySwitchOff() {
        rule.setContent { MaterialTheme { Scrolling { NotificationsPage(NotificationSettings(canPost = false, finished = true, failures = true, trash = true, water = true)) } } }
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.settings_notifications_off_title)).assertExists()
        listOf(R.string.settings_notify_finished_title, R.string.settings_notify_failures_title, R.string.settings_notify_trash_title, R.string.settings_notify_water_title)
            .forEach { rule.onNodeWithText(text(it)).performScrollTo().assertIsOff() }
    }

    @Test fun allowedNotificationsShowTheirChoicesAndNoBackupReminder() {
        rule.setContent { MaterialTheme { Scrolling { NotificationsPage(NotificationSettings(canPost = true, finished = true, failures = false)) } } }
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithText(text(R.string.settings_notifications_off_title)).fetchSemanticsNodes().size)
        rule.onNodeWithText(text(R.string.settings_notify_finished_title)).assertIsOn()
        rule.onNodeWithText(text(R.string.settings_notify_failures_title)).assertIsOff()
        assertEquals(0, rule.onAllNodesWithText(text(R.string.settings_notify_backup_title)).fetchSemanticsNodes().size)
    }

    @Test fun theBackupPageHoldsTheBackupReminder() {
        var changed: Boolean? = null
        rule.setContent {
            MaterialTheme { Scrolling {
                BackupPage(
                    busy = false, lastBackupAt = 0L, documentCount = 0, snackbarHostState = remember { SnackbarHostState() },
                    onBackupAll = { _, _ -> }, onRestoreBackup = { _, _ -> }, onRecoverLibrary = {},
                    notifications = NotificationSettings(canPost = true, backup = true, onBackupChange = { changed = it })
                )
            } }
        }
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.settings_notify_backup_title)).performScrollTo().assertIsOn()
    }
}
