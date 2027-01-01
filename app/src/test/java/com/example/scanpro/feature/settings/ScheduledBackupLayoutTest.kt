package com.example.scanpro.feature.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.example.scanpro.backup.ScheduledBackupState
import com.example.scanpro.backup.ScheduledBackupStatus
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** R152: the Automatic backup rows stay inside the Backup page on a phone, off and on, with the longest status text. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ScheduledBackupLayoutTest {
    @get:Rule val rule = createComposeRule()

    private fun render(state: ScheduledBackupState): Pair<Int, Int> {
        var w = 0; var h = 0
        rule.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Column(Modifier.onGloballyPositioned { w = it.size.width; h = it.size.height }) {
                        ScheduledBackupGroup(state, onTurnOn = {}, onTurnOff = {}, onEveryDays = {})
                    }
                }
            }
        }
        rule.waitForIdle()
        return w to h
    }

    @Test fun offRowIsBounded() {
        val (w, h) = render(ScheduledBackupState())
        val d = rule.density.density
        rule.onNodeWithText("Automatic backup").assertExists()
        assertTrue("width $w", w / d <= 411f)
        assertTrue("height ${h / d}", h / d in 40f..140f)
    }

    @Test fun onRowsAreBoundedWithTheLongestStatus() {
        val (w, h) = render(ScheduledBackupState(enabled = true, everyDays = 7, status = ScheduledBackupStatus.PASSWORD_LOST))
        val d = rule.density.density
        rule.onNodeWithText("How often").assertExists()
        assertTrue("width $w", w / d <= 411f)
        assertTrue("height ${h / d}", h / d in 80f..320f)
    }

    @Test fun documentsWithoutTheirOriginalPhotosAreNamedUnderTheStatus() {
        val (w, h) = render(ScheduledBackupState(enabled = true, lastRunAt = 1L, status = ScheduledBackupStatus.OK, withoutOriginals = 2))
        val d = rule.density.density
        rule.onNodeWithText("2 documents were backed up without their original photos", substring = true).assertExists()
        assertTrue("width $w", w / d <= 411f)
        assertTrue("height ${h / d}", h / d in 80f..360f)
    }
}
