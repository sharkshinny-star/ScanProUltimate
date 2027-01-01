package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.tools.edit.SCRUB_SWITCH_TAG
import com.example.scanpro.feature.tools.edit.ScrubMentionsSwitch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** R3: the save step says that bookmarks or details still mention removed words, and its switch (on by default) turns the removal off and on. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class DocScrubSwitchTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test fun theLineAndTheSwitchAreShownAndTheSwitchToggles() {
        val vm = DocEditViewModel()
        assertEquals(true, vm.scrubMentions)
        rule.setContent { ScanProTheme { Column { ScrubMentionsSwitch(vm.scrubMentions) { vm.scrubMentions = it } } } }
        rule.onNodeWithText(context.getString(R.string.doc_save_scrub_line)).assertExists()
        rule.onNodeWithText(context.getString(R.string.doc_save_scrub_switch)).assertExists()
        rule.onNodeWithTag(SCRUB_SWITCH_TAG).assertIsOn()
        rule.onNodeWithTag(SCRUB_SWITCH_TAG).performClick()
        rule.waitForIdle()
        assertEquals(false, vm.scrubMentions)
    }
}
