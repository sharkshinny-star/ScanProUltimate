package com.example.scanpro.feature.qr

import org.junit.Assert.assertTrue
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** R44: the QR generator screen offers its outputs only once the preview is ready, and a wrong EAN-13 offers none. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class QrGeneratorScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private var left = 0
    private var outputWorks = true
    private val outputs = ArrayList<Pair<QrOutput, GeneratedCode>>()

    private fun show(kind: QrKind, values: Map<String, String> = emptyMap()) {
        rule.setContent {
            MaterialTheme {
                BackHandler { left++ } // stands for the navigation: a Back that reaches it leaves the screen
                QrGeneratorScreen(
                    onBack = { left++ },
                    render = { content, format, style -> QrEncoder.encode(content, format, style)?.toBitmap() },
                    canSaveToGallery = true,
                    onOutput = { output, code, onDone ->
                        outputs += output to code
                        if (outputWorks) onDone()
                    },
                    initialKind = kind,
                    initialValues = values
                )
            }
        }
    }

    private val labels = listOf("Share as image", "Save to gallery", "Save as document", "Copy text")

    private fun button(label: String) = rule.onNodeWithText(label).performScrollTo()

    @Test fun typedLinkEnablesEveryOutputAndCopyReportsIt() {
        show(QrKind.LINK)
        rule.onNode(hasSetTextAction()).performTextInput("example.com/menu")
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitUntil(10_000) { runCatching { rule.onNodeWithText("Share as image").assertIsEnabled() }.isSuccess }
        for (label in labels) button(label).assertIsEnabled()
        button("Copy text").performClick()
        assertEquals(1, outputs.size)
        assertEquals(QrOutput.COPY, outputs[0].first)
        assertEquals("https://example.com/menu", outputs[0].second.content)
        assertEquals(QrKind.LINK, outputs[0].second.kind)
    }

    private fun systemBack() {
        rule.waitForIdle() // the typing is on the screen first, as it is on a phone
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun arrow() {
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitForIdle()
    }

    /** Back used to throw a half-typed contact away without a word (firstuse-3). */
    @Test fun aFilledInFormAsksBeforeBackThrowsItAway() {
        show(QrKind.CONTACT)
        rule.onNode(hasSetTextAction() and hasText("Name", substring = true)).performTextInput("Asha Rao")
        for (leave in listOf(::systemBack, ::arrow)) {
            leave()
            assertEquals(0, left)
            rule.onNodeWithTag("decision_discard").assertExists()
            rule.onNodeWithTag("decision_keep").performClick()
            rule.waitForIdle()
            rule.onNodeWithTag("decision_discard").assertDoesNotExist()
        }
        rule.onNode(hasText("Asha Rao")).assertExists()
        arrow()
        rule.onNodeWithTag("decision_discard").performClick()
        rule.waitForIdle()
        assertEquals(1, left)
    }

    @Test fun anUntouchedFormLeavesAtOnce() {
        show(QrKind.WHATSAPP) // its country is prefilled, which is not the person's work
        arrow()
        systemBack()
        assertEquals(2, left)
    }

    @Test fun aCopiedFormLeavesAtOnceUntilItIsChangedAgain() {
        show(QrKind.LINK)
        rule.onNode(hasSetTextAction()).performTextInput("example.com/menu")
        button("Copy text").performClick()
        arrow()
        systemBack()
        assertEquals(2, left)
        rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("s")
        systemBack()
        assertEquals(2, left)
        rule.onNodeWithTag("decision_discard").assertExists()
    }

    /** A save that failed keeps the question: the form was marked as saved the moment the button was tapped. */
    @Test fun aFormWhoseSaveFailedStillAsks() {
        outputWorks = false
        show(QrKind.LINK)
        rule.onNode(hasSetTextAction()).performTextInput("example.com/menu")
        button("Copy text").performClick()
        assertEquals(1, outputs.size)
        systemBack()
        assertEquals(0, left)
        rule.onNodeWithTag("decision_discard").assertExists()
    }

    /** The owner's screenshot of 2026-12-25: a white box in the dark theme before anything was typed. */
    @Test fun theEmptyPreviewIsDarkInTheDarkTheme() {
        rule.setContent {
            com.example.scanpro.core.designsystem.ScanProTheme(themeMode = com.example.scanpro.model.ThemeMode.DARK) {
                QrGeneratorScreen(
                    onBack = {}, render = { content, format, style -> QrEncoder.encode(content, format, style)?.toBitmap() },
                    canSaveToGallery = true, onOutput = { _, _, _ -> }, initialKind = QrKind.LINK, initialValues = emptyMap()
                )
            }
        }
        fun level(): Int {
            val picture = rule.onNodeWithTag(QR_PREVIEW_TAG).captureToImage().asAndroidBitmap()
            return android.graphics.Color.green(picture.getPixel(picture.width / 2, 12))
        }
        rule.waitForIdle()
        assertTrue("empty: ${level()}", level() < 80)
        rule.onNode(hasSetTextAction()).performTextInput("example.com/menu")
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitUntil(10_000) { runCatching { rule.onNodeWithText("Share as image").assertIsEnabled() }.isSuccess }
        rule.waitForIdle()
        assertTrue("with a code: ${level()}", level() > 230)
    }

    @Test fun wrongEanCheckDigitDisablesEveryOutputAndAsksToFixTheField() {
        show(QrKind.EAN_13, mapOf(QrForm.EAN to "4006381333932"))
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        rule.onNodeWithText("Check the highlighted field to see the code").assertExists()
        // The buttons stay on screen but disabled; Copy text is disabled too because an invalid EAN has no payload.
        for (label in labels) button(label).assertIsNotEnabled()
        assertEquals(emptyList<Any>(), outputs)
    }
}
