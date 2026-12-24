package com.example.scanpro.feature.qr

import org.junit.Assert.assertTrue
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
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
    @get:Rule val rule = createComposeRule()

    private val outputs = ArrayList<Pair<QrOutput, GeneratedCode>>()

    private fun show(kind: QrKind, values: Map<String, String> = emptyMap()) {
        rule.setContent {
            MaterialTheme {
                QrGeneratorScreen(
                    onBack = {},
                    render = { content, format, style -> QrEncoder.encode(content, format, style)?.toBitmap() },
                    canSaveToGallery = true,
                    onOutput = { output, code -> outputs += output to code },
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

    /** The owner's screenshot of 2026-12-25: a white box in the dark theme before anything was typed. */
    @Test fun theEmptyPreviewIsDarkInTheDarkTheme() {
        rule.setContent {
            com.example.scanpro.core.designsystem.ScanProTheme(themeMode = com.example.scanpro.model.ThemeMode.DARK) {
                QrGeneratorScreen(
                    onBack = {}, render = { content, format, style -> QrEncoder.encode(content, format, style)?.toBitmap() },
                    canSaveToGallery = true, onOutput = { _, _ -> }, initialKind = QrKind.LINK, initialValues = emptyMap()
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
