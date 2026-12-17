package com.example.scanpro.feature.settings

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import java.io.File
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.LockAfter
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** U21: the real Privacy page shows "Lock after" only with app lock on, with its value, and each choice can be picked. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
class PrivacyLockAfterTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val lock = mutableStateOf(false)
    private val after = mutableStateOf(LockAfter.DEFAULT)

    private fun show() {
        compose.setContent {
            ScanProTheme {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    PrivacyPage(appLock = lock.value, onAppLockChange = { lock.value = it }, lockAfter = after.value, onLockAfterChange = { after.value = it })
                }
            }
        }
        compose.waitForIdle()
    }

    private val title get() = context.getString(R.string.settings_ux3_lock_after_title)

    @Test
    fun hiddenWhileTheLockIsOff() {
        show()
        compose.onNodeWithText(title).assertDoesNotExist()
    }

    @Test
    fun showsTheDefaultAndEveryChoiceCanBePicked() {
        lock.value = true
        show()
        compose.onNodeWithText(title).assertExists()
        compose.onNodeWithText(context.getString(LockAfter.SECONDS_30.labelRes)).assertExists()
        // For a person to look at: build/screenshots/settings_privacy_lock_after.png.
        val shot = compose.onRoot().captureToImage().asAndroidBitmap()
        File(File("build/screenshots").apply { mkdirs() }, "settings_privacy_lock_after.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        LockAfter.entries.forEach { choice ->
            compose.onNodeWithText(title).performClick()
            compose.waitForIdle()
            compose.onNodeWithText(context.getString(choice.labelRes)).performClick()
            compose.waitForIdle()
            assertEquals(choice, after.value)
        }
    }
}
