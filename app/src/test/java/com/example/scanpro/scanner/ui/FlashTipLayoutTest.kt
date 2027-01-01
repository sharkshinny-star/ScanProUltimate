package com.example.scanpro.scanner.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.GESTURE_HINT_LABEL_TAG
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.CropQuad
import com.example.scanpro.scanner.DocumentDetection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F1022: the hand on the flash button the first time a page is scanned in poor light. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class FlashTipLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var flash by mutableStateOf(FlashMode.OFF)
    private var showing = false
    private var detection by mutableStateOf<DocumentDetection?>(seen(120.0))

    private fun seen(light: Double, page: Boolean = true) =
        DocumentDetection(quad = if (page) CropQuad.DEFAULT else null, confidence = 0.9f, blurScore = 500.0, brightness = light, frameWidth = 900, frameHeight = 1200, guidance = com.example.scanpro.scanner.Guidance.READY)

    private fun camera(fontScale: Float = 1f, button: Alignment = Alignment.TopEnd) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, fontScale)) {
                ScanProTheme {
                    var place by androidx.compose.runtime.remember { mutableStateOf<Rect?>(null) }
                    Box(Modifier.fillMaxSize().background(Color.DarkGray)) {
                        Box(Modifier.fillMaxWidth().align(button).padding(end = 64.dp, top = 30.dp, bottom = 30.dp), contentAlignment = Alignment.CenterEnd) {
                            FlashCycleButton(flash, hasFlash = true, onClick = { flash = FlashMode.TORCH }, modifier = Modifier.onGloballyPositioned { place = it.boundsInRoot() })
                        }
                        FlashTipHost(detection, allowed = flash == FlashMode.OFF, button = place, onShowing = { showing = it }, onTurnOn = { flash = FlashMode.TORCH })
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(600)
    }

    private fun checkPlace(name: String) {
        rule.mainClock.advanceTimeBy(1_400)
        assertTrue(showing)
        System.getenv("FLASH_TIP_PICTURES")?.let { dir ->
            java.io.File(dir, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        val label = rule.onNodeWithTag(GESTURE_HINT_LABEL_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
        val button = rule.onNodeWithContentDescription(app.getString(R.string.scan_flash)).getUnclippedBoundsInRoot()
        assertTrue("$label", label.left >= 0.dp && label.right <= 360.dp && label.top >= 0.dp && label.bottom <= 640.dp)
        assertTrue("$label is small", label.bottom - label.top <= 190.dp && label.right - label.left <= 262.dp)
        assertTrue("the words leave the button free", label.top >= button.bottom || label.bottom <= button.top)
    }

    @Test fun theHandIsAtTheButtonWithItsWordsUnderIt() { camera(); checkPlace("flash_tip_en") }
    @Test fun itFitsWithLargeText() { camera(2f); checkPlace("flash_tip_en_2x") }
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi") fun itFitsInTamilWithLargeText() { camera(2f); checkPlace("flash_tip_ta_2x") }
    @Test fun theWordsGoAboveAButtonAtTheBottom() { camera(button = Alignment.BottomEnd); checkPlace("flash_tip_bottom") }

    @Test fun aTapOnTheWordsTurnsTheLightOn() {
        camera(); rule.mainClock.advanceTimeBy(1_400)
        rule.onNodeWithTag(GESTURE_HINT_LABEL_TAG).performClick()
        rule.mainClock.advanceTimeBy(200)
        assertEquals(FlashMode.TORCH, flash)
        assertFalse(showing)
    }

    @Test fun theButtonUnderTheHandStillTakesTheTap() {
        camera(); rule.mainClock.advanceTimeBy(1_400)
        rule.onNodeWithContentDescription(app.getString(R.string.scan_flash)).performClick()
        rule.mainClock.advanceTimeBy(200)
        assertEquals(FlashMode.TORCH, flash)
        assertFalse(showing)
    }

    @Test fun itGoesByItselfAndDoesNotComeBack() {
        camera(); rule.mainClock.advanceTimeBy(1_400)
        assertTrue(showing)
        rule.mainClock.advanceTimeBy(20_000)
        assertFalse(showing)
        detection = seen(200.0); rule.mainClock.advanceTimeBy(500)
        detection = seen(100.0); rule.mainClock.advanceTimeBy(3_000)
        assertFalse(showing)
        assertEquals(FlashMode.OFF, flash)
    }

    @Test fun aBrightPageAndAPassingShadowSayNothing() {
        detection = seen(190.0)
        camera(); rule.mainClock.advanceTimeBy(3_000)
        assertFalse(showing)
        detection = seen(100.0); rule.mainClock.advanceTimeBy(500)
        detection = seen(190.0); rule.mainClock.advanceTimeBy(3_000)
        assertFalse(showing)
    }

    @Test fun aRoomWithNoPageIsOnlyDimWhenItIsNearlyDark() {
        assertFalse(isDimFor(seen(100.0, page = false)))
        assertTrue(isDimFor(seen(50.0, page = false)))
        assertFalse(isDimFor(null))
    }
}
