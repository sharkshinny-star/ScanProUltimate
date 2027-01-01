package com.example.scanpro.ui

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.PhoneCopySetting
import com.example.scanpro.feature.document.PAGE_TEXT_FIELD_TAG
import com.example.scanpro.feature.document.PageTextEditor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F1020: the page's words on a whole screen. F1021: the question where files are kept. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class PhoneCopyAndPageTextLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val answers = mutableListOf<Boolean>()
    private var saved: String? = null

    private fun ask(fontScale: Float) = rule.setContent {
        CompositionLocalProvider(LocalDensity provides Density(2f, fontScale)) { ScanProTheme { PhoneCopyQuestion { answers += it } } }
    }

    private fun checkQuestion() {
        for (tag in listOf(COPY_ON_PHONE_TAG, COPY_APP_ONLY_TAG)) {
            val b = rule.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$tag $b", b.bottom - b.top >= 48.dp && b.left >= 0.dp && b.right <= 360.dp && b.bottom <= 640.dp)
        }
    }

    @Test fun bothAnswersAreInSight() { ask(1f); checkQuestion(); rule.onNodeWithTag(COPY_ON_PHONE_TAG).performClick(); rule.waitForIdle(); assertEquals(listOf(true), answers.take(1)) }
    @Test fun bothAnswersAreInSightWithLargeText() { ask(2f); checkQuestion(); rule.onNodeWithTag(COPY_APP_ONLY_TAG).performClick(); rule.waitForIdle(); assertEquals(listOf(false), answers.take(1)) }
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi") fun bothAnswersAreInSightInTamil() { ask(1f); checkQuestion() }

    private fun edit(fontScale: Float = 1f) = rule.setContent {
        CompositionLocalProvider(LocalDensity provides Density(2f, fontScale)) {
            ScanProTheme { PageTextEditor(1, (1..60).joinToString("\n") { "Line $it of the page" }, onDismiss = {}, onSave = { saved = it }) }
        }
    }

    private fun checkEditor() {
        val b = rule.onNodeWithTag(PAGE_TEXT_FIELD_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("$b", b.bottom - b.top >= 440.dp && b.bottom <= 640.dp && b.right - b.left >= 320.dp)
        rule.onNodeWithText(app.getString(R.string.common_save)).assertIsDisplayed().assertIsNotEnabled()
    }

    @Test fun thePagesWordsHaveTheWholeScreen() {
        edit(); checkEditor()
        rule.onNodeWithTag(PAGE_TEXT_FIELD_TAG).performTextInput("New ")
        rule.onNodeWithText(app.getString(R.string.common_save)).performClick()
        rule.waitForIdle()
        // From the first line, not the last.
        assertTrue(saved!!.startsWith("New Line 1 of"))
    }
    @Test fun thePagesWordsHaveTheWholeScreenWithLargeText() { edit(2f); checkEditor() }
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi") fun thePagesWordsHaveTheWholeScreenInTamil() { edit(2f); checkEditor() }

    @Test fun theQuestionComesOnceAfterTwoScans() {
        assertFalse(PhoneCopySetting.isQuestionDue(app, 1))
        assertTrue(PhoneCopySetting.isQuestionDue(app, 2))
        assertFalse(PhoneCopySetting.isOn(app))
        PhoneCopySetting.set(app, false)
        assertFalse(PhoneCopySetting.isQuestionDue(app, 9))
        PhoneCopySetting.set(app, true)
        assertTrue(PhoneCopySetting.isOn(app))
        PhoneCopySetting.waitFor(app, "a")
        assertTrue(PhoneCopySetting.takeWaiting(app, "a"))
        assertFalse(PhoneCopySetting.takeWaiting(app, "a"))
    }

    @Test @Config(sdk = [28]) fun olderAndroidIsNotAsked() {
        assertFalse(PhoneCopySetting.isQuestionDue(app, 5))
        PhoneCopySetting.set(app, true)
        assertFalse(PhoneCopySetting.isOn(app))
    }
}
