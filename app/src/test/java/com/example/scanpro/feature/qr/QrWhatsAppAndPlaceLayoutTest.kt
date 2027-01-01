package com.example.scanpro.feature.qr

import android.app.Application
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.ScanProTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The WhatsApp chat's fields on a small phone, and "Use my current location". */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class QrWhatsAppAndPlaceLayoutTest {
    @get:Rule val rule = createComposeRule()

    private fun show(fontScale: Float, kind: QrKind, values: Map<String, String>, also: @Composable () -> Unit = {}) = rule.setContent {
        also()
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
            ScanProTheme {
                QrGeneratorScreen(
                    onBack = {}, render = { content, format, style -> QrEncoder.encode(content, format, style)?.toBitmap() },
                    canSaveToGallery = true, onOutput = { _, _, _ -> }, initialKind = kind, initialValues = values
                )
            }
        }
    }

    private fun fits(tag: String) {
        val b = rule.onNodeWithTag(tag).performScrollTo().getUnclippedBoundsInRoot()
        assertTrue("$tag leaves the screen: $b", b.left >= 0.dp && b.right <= 360.dp && b.right > b.left)
    }

    private fun chat(fontScale: Float) {
        show(fontScale, QrKind.WHATSAPP, mapOf(QrForm.WA_COUNTRY to "IN"))
        rule.onNodeWithTag("whatsapp_number").performTextInput("+447911123456")
        rule.waitForIdle()
        rule.onNodeWithTag("whatsapp_message").performScrollTo().performTextInput("Hello & welcome")
        rule.waitForIdle()
        rule.onNode(hasText("https://wa.me/447911123456?text=Hello%20%26%20welcome")).assertExists()
        listOf("whatsapp_country", "whatsapp_number", "whatsapp_message", "whatsapp_link").forEach(::fits)
        rule.onNodeWithTag("whatsapp_country").performScrollTo().assertHeightIsAtLeast(48.dp)
    }

    /** The list by itself: a dialog that holds a text field never goes idle in Robolectric (BUILD_AND_TEST.md). */
    private fun countries(fontScale: Float) {
        val picked = mutableListOf<String>()
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                ScanProTheme { CountryList { picked += it.region } }
            }
        }
        rule.onNodeWithTag("country_search").performTextInput("+971")
        rule.waitForIdle()
        rule.onNodeWithTag("country_AE").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("AE"), picked)
    }

    @Test fun countriesNormalText() = countries(1f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun countriesTamilLargeText() = countries(2f)
    @Test fun chatNormalText() = chat(1f)
    @Test fun chatLargeText() = chat(2f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun chatTamil() = chat(1f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun chatTamilLargeText() = chat(2f)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun placeTamilLargeText() {
        show(2f, QrKind.LOCATION, emptyMap())
        rule.onNodeWithTag("use_my_location").performScrollTo().assertHeightIsAtLeast(48.dp)
        fits("use_my_location")
        fits("my_location_message")
    }

    /** The longitude's sign button on a small phone: 48 dp, on screen, and the whole signed number shows beside it. */
    private fun signButton(fontScale: Float, sideBySide: Boolean = false) {
        lateinit var view: View
        show(fontScale, QrKind.LOCATION, mapOf(QrForm.LATITUDE to "40.7128", QrForm.LONGITUDE to "122.419416")) { view = LocalView.current }
        val field = rule.onNode(hasSetTextAction() and hasText("Longitude"))
        field.performScrollTo().performClick()
        rule.waitForIdle()
        field.performTextInputSelection(TextRange(10))
        val info = EditorInfo()
        rule.runOnIdle { view.onCreateInputConnection(info) }
        val signed = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or InputType.TYPE_NUMBER_FLAG_DECIMAL
        assertEquals("input type ${info.inputType}", signed, info.inputType and signed)

        val button = rule.onNode(hasContentDescription("Longitude: switch between plus and minus"))
        val b = button.performScrollTo().getUnclippedBoundsInRoot()
        assertEquals(48f, (b.right - b.left).value, 0.5f)
        assertEquals(48f, (b.bottom - b.top).value, 0.5f)
        button.performClick()
        rule.waitForIdle()
        val node = field.fetchSemanticsNode()
        assertEquals("-122.419416", node.config[SemanticsProperties.EditableText].text)
        // The cursor is still at the end, so the next digit is added there.
        assertEquals(TextRange(11), node.config[SemanticsProperties.TextSelectionRange])
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        val f = field.getUnclippedBoundsInRoot()
        val text = with(node.layoutInfo.density) { layouts.single().multiParagraph.maxIntrinsicWidth.toDp() }
        assertTrue("the number needs $text beside the button in $f", f.right - f.left >= text + 16.dp + 48.dp)
        assertTrue("$b is not inside $f", b.left >= f.left && b.right <= f.right && f.left >= 0.dp && f.right <= (if (sideBySide) 411.dp else 360.dp))
        val latitude = rule.onNode(hasSetTextAction() and hasText("Latitude")).getUnclippedBoundsInRoot()
        assertEquals(sideBySide, latitude.top == f.top)
    }

    @Test fun signButtonNormalText() = signButton(1f)
    @Test fun signButtonLargeText() = signButton(2f)
    @Test @Config(qualifiers = "w411dp-h800dp-xxhdpi") fun signButtonSideBySide() = signButton(1f, sideBySide = true)

    @Test fun anEmptyCoordinateHasNoSignToSwitch() {
        show(1f, QrKind.LOCATION, emptyMap())
        rule.onNode(hasContentDescription("Latitude: switch between plus and minus")).assertIsNotEnabled()
    }

    private class FakePlace(val on: Boolean = true) : PlaceSource {
        val answer = CompletableDeferred<PlaceReading?>()
        override fun isOn() = on
        override suspend fun read() = answer.await()
    }

    @Test fun oneReadingFillsBothFieldsAndItCanBeStopped() {
        val found = mutableListOf<Pair<String, String>>()
        val place = FakePlace()
        rule.setContent { ScanProTheme { CurrentLocationButton({ a, b -> found += a to b }, place, permitted = { true }) } }
        rule.onNodeWithTag("use_my_location").performClick()
        rule.waitForIdle()
        rule.onNode(hasText("Finding your location…")).assertExists()
        rule.onNodeWithTag("use_my_location").performClick()
        rule.waitForIdle()
        rule.onNode(hasText("Use my current location")).assertExists()
        rule.onNodeWithTag("use_my_location").performClick()
        place.answer.complete(PlaceReading(12.9715987, 77.5945627, 18f))
        rule.waitUntil(5_000) { found.isNotEmpty() }
        rule.waitForIdle()
        assertEquals(listOf("12.971599" to "77.594563"), found)
        rule.onNode(hasText("Added. Accurate to about 20 m.")).assertExists()
    }

    @Test fun aSwitchedOffLocationSaysSo() {
        rule.setContent { ScanProTheme { CurrentLocationButton({ _, _ -> }, FakePlace(on = false), permitted = { true }) } }
        rule.onNodeWithTag("use_my_location").performClick()
        rule.waitForIdle()
        rule.onNode(hasText("Turn on location")).assertExists()
        assertEquals(1, rule.onAllNodes(hasTestTag("my_location_message")).fetchSemanticsNodes().size)
    }
}
