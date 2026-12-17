package com.example.scanpro.ui

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * U22 (UX round 3, W2-G): the first run asks for the camera only, with one Skip on the intro and the welcome pages kept
 * (R193); notifications are asked after the first save, with a line of context first.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class FirstRunFlowTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun text(@StringRes id: Int) = compose.activity.getString(id)

    private fun save(name: String, dialog: Boolean = false) {
        compose.waitForIdle()
        val node = if (dialog) compose.onNode(isDialog()) else compose.onRoot()
        val dir = File("build/screenshots/first-run").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { node.captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun theFirstRunSystemAskIsTheCameraOnly() {
        assertEquals(listOf(Manifest.permission.CAMERA), firstRunPermissions())
        assertFalse(Manifest.permission.POST_NOTIFICATIONS in firstRunPermissions())
    }

    /** Intro (Skip) to Allow access (camera only): nothing is requested from the system on the way. */
    @Test fun skipOnTheIntroThenAllowAccessShowsOnlyTheCamera() {
        var screen by mutableStateOf("intro")
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                if (screen == "intro") IntroPagerScreen(onDone = { screen = "permissions" }) else PermissionsIntroScreen(onDone = { screen = "app" })
            }
        }
        compose.onNodeWithText(text(R.string.intro_welcome_scan_title)).assertExists()
        // One Skip, not one per control.
        assertEquals(1, compose.onAllNodesWithTextCount(text(R.string.hint_skip)))
        compose.onNodeWithText(text(R.string.hint_skip)).assertHeightIsAtLeast(48.dp).performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithText(text(R.string.ui_permission_camera_title)).assertExists()
        compose.onNodeWithText(text(R.string.ui_permission_notifications_title)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.ux3_permissions_body)).assertExists()
        assertNull("nothing is asked until Allow is tapped", shadowOf(compose.activity).lastRequestedPermission)
        save("u22-allow-access-camera-only")
        compose.onNodeWithText(text(R.string.ui_permissions_not_now)).performClick()
        assertEquals("app", screen)
        assertNull(shadowOf(compose.activity).lastRequestedPermission)
    }

    @Test fun theWelcomePagesAreKeptAndOnlyTheLastHasNoSkip() {
        var done = 0
        compose.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { IntroPagerScreen(onDone = { done++ }) } }
        compose.onNodeWithText(text(R.string.intro_welcome_scan_title)).assertExists()
        assertEquals(1, compose.onAllNodesWithTextCount(text(R.string.hint_skip)))
        compose.onNodeWithText(text(R.string.hint_next)).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText(text(R.string.intro_welcome_files_title)).assertExists()
        assertEquals(1, compose.onAllNodesWithTextCount(text(R.string.hint_skip)))
        compose.onNodeWithText(text(R.string.hint_next)).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText(text(R.string.intro_welcome_tools_title)).assertExists()
        assertEquals("no Skip on the last page", 0, compose.onAllNodesWithTextCount(text(R.string.hint_skip)))
        compose.onNodeWithText(text(R.string.ui_welcome_get_started)).performClick()
        assertEquals(1, done)
    }

    @Test fun notificationsAreAskedOnlyAfterTheFirstSaveAndOnlyOnce() {
        val t = Build.VERSION_CODES.TIRAMISU
        fun due(saw: Boolean = true, open: Boolean = false, asked: Boolean = false, sdk: Int = t, hint: Boolean = true, granted: Boolean = false) =
            notificationsAskDue(saw, open, asked, sdk, hint, granted)
        assertTrue(due())
        assertFalse("before any scan was saved", due(saw = false))
        assertFalse("while the Scan saved sheet is still open", due(open = true))
        assertFalse("another ask already came this session", due(asked = true))
        assertFalse("below Android 13 there is no permission to ask", due(sdk = t - 1))
        assertFalse("already asked once", due(hint = false))
        assertFalse("already allowed", due(granted = true))
    }

    @Test fun theNotificationAskSaysWhyAndFitsAt360dpWithDoubleText() {
        var allowed = 0
        var notNow = 0
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) { NotificationsAskDialog(onAllow = { allowed++ }, onNotNow = { notNow++ }) }
            }
        }
        compose.onNodeWithText(text(R.string.ux3_notify_title)).assertExists()
        compose.onNodeWithText(text(R.string.ui_permission_notifications_body)).assertExists()
        for (id in listOf(R.string.ui_permissions_allow, R.string.ui_permissions_not_now, R.string.ux3_notify_title, R.string.ui_permission_notifications_body)) {
            val b = compose.onNodeWithText(text(id)).getBoundsInRoot()
            assertTrue("${text(id)} inside the screen: $b", b.left >= 0.dp && b.right <= 360.dp && b.bottom <= 800.dp)
        }
        compose.onNodeWithText(text(R.string.ui_permissions_allow)).assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText(text(R.string.ui_permissions_not_now)).assertHeightIsAtLeast(48.dp)
        save("u22-notifications-ask", dialog = true)
        compose.onNodeWithText(text(R.string.ui_permissions_allow)).performClick()
        assertEquals(1, allowed)
        assertEquals(0, notNow)
    }

    /** Drives [NotificationsAskHost] the way ScanProApp does: a first save, the sheet closing, the clock running on. */
    private fun driveNotificationAsk(sdk: Int, advanceMs: Long = 600): Pair<() -> Boolean, () -> Boolean> {
        com.example.scanpro.data.FirstRunHints.arm(compose.activity)
        // Robolectric grants the manifest's permissions; someone who has not allowed notifications has not.
        shadowOf(compose.activity.application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        var saw by mutableStateOf(false)
        var sheetOpen by mutableStateOf(true)
        var asked by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                NotificationsAskHost(sawScanSaved = saw, scanSavedOpen = sheetOpen, askedThisSession = asked, onAsked = { asked = true }, sdk = sdk)
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle { saw = true } // the Scan saved sheet came ...
        compose.mainClock.advanceTimeBy(100)
        compose.runOnIdle { sheetOpen = false } // ... and went
        compose.mainClock.advanceTimeBy(advanceMs)
        compose.waitForIdle()
        return { asked } to { compose.onAllNodes(androidx.compose.ui.test.hasText(text(R.string.ux3_notify_title))).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun afterTheFirstSaveTheNotificationAskReallyOpensAndOnlyOnce() {
        val (asked, dialogShown) = driveNotificationAsk(Build.VERSION_CODES.TIRAMISU)
        assertTrue("the ask dialog opens after the beat (N1) asked=${asked()} due=${com.example.scanpro.data.FirstRunHints.isDue(compose.activity, com.example.scanpro.data.FirstRunHints.NOTIFICATIONS_AFTER_FIRST_SAVE)} granted=${androidx.core.content.ContextCompat.checkSelfPermission(compose.activity, Manifest.permission.POST_NOTIFICATIONS)}", dialogShown())
        assertTrue(asked())
        assertFalse("recorded as done", com.example.scanpro.data.FirstRunHints.isDue(compose.activity, com.example.scanpro.data.FirstRunHints.NOTIFICATIONS_AFTER_FIRST_SAVE))
        // Not now closes it, and it never comes back by itself.
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText(text(R.string.ui_permissions_not_now)).performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
        assertFalse("asked only once", dialogShown())
        assertNull("Not now asks the system for nothing", shadowOf(compose.activity).lastRequestedPermission)
    }

    @Test fun theNotificationAskWaitsForTheBeatAndAllowOpensTheSystemPrompt() {
        val (_, dialogShown) = driveNotificationAsk(Build.VERSION_CODES.TIRAMISU, advanceMs = 200)
        assertFalse("not before the beat has passed", dialogShown())
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        assertTrue(dialogShown())
        compose.onNodeWithText(text(R.string.ui_permissions_allow)).performClick()
        compose.waitForIdle()
        assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS).toString(), shadowOf(compose.activity).lastRequestedPermission?.requestedPermissions?.toList().toString())
    }

    @Test fun belowAndroid13TheNotificationAskNeverOpens() {
        val (asked, dialogShown) = driveNotificationAsk(Build.VERSION_CODES.TIRAMISU - 1, advanceMs = 3_000)
        assertFalse(dialogShown())
        assertFalse(asked())
        assertTrue("nothing was recorded either", com.example.scanpro.data.FirstRunHints.isDue(compose.activity, com.example.scanpro.data.FirstRunHints.NOTIFICATIONS_AFTER_FIRST_SAVE))
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onAllNodesWithTextCount(text: String) =
        onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size
}
