package com.example.scanpro.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.GESTURE_HINT_LABEL_TAG
import com.example.scanpro.core.designsystem.GESTURE_HINT_TAG
import com.example.scanpro.core.designsystem.GestureHint
import com.example.scanpro.core.designsystem.HandMove
import com.example.scanpro.core.designsystem.LocalMotionEnabled
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.scanner.ui.ModeSwitchSheet
import com.example.scanpro.scanner.ui.SCAN_TIP_GOT_IT_TAG
import com.example.scanpro.scanner.ui.SCAN_TIP_TAG
import com.example.scanpro.scanner.ui.ScanTip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The hands of the first visit (F1005) and the sheet before another kind of scan (F1004): sizes, touches and the way they end. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class GestureHintLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var shown by mutableStateOf(true)
    private var below by mutableIntStateOf(0)

    private fun hint(fontScale: Float = 1f, motion: Boolean = true) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, fontScale), LocalMotionEnabled provides motion) {
                ScanProTheme {
                    Box(Modifier.requiredSize(300.dp, 400.dp).testTag("area")) {
                        Box(Modifier.fillMaxSize().background(Color.White).clickable { below++ })
                        if (shown) GestureHint(HandMove.PINCH, app.getString(R.string.hand_zoom), onEnd = { shown = false })
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
    }

    private fun checkInside(fontScale: Float) {
        hint(fontScale)
        val area = rule.onNodeWithTag("area").getUnclippedBoundsInRoot()
        val label = rule.onNodeWithTag(GESTURE_HINT_LABEL_TAG).getUnclippedBoundsInRoot()
        assertEquals(area, rule.onNodeWithTag(GESTURE_HINT_TAG).getUnclippedBoundsInRoot())
        assertTrue("$label in $area", label.left >= area.left && label.right <= area.right && label.bottom <= area.bottom && label.bottom - label.top >= 48.dp)
    }

    @Test fun theHintStaysInItsPicture() = checkInside(1f)
    @Test fun theHintStaysInItsPictureAtTextSize2() = checkInside(2f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi") fun theHintStaysInItsPictureInTamilAtTextSize2() = checkInside(2f)

    @Test fun theFirstTouchGoesToThePictureAndEndsTheHint() {
        hint()
        rule.onNodeWithTag("area").performTouchInput { click(Offset(40f, 40f)) }
        rule.mainClock.advanceTimeBy(500)
        assertEquals("the tap reached the picture", 1, below)
        assertTrue(!shown)
    }

    @Test fun theHintGoesByItself() {
        hint()
        rule.mainClock.advanceTimeBy(13_000)
        rule.waitForIdle()
        assertTrue(!shown)
    }

    @Test fun withAnimationsOffItEndsByItselfToo() {
        hint(motion = false)
        rule.mainClock.advanceTimeBy(1_000)
        assertTrue(shown)
        rule.mainClock.advanceTimeBy(30_000)
        assertTrue(!shown)
    }

    @Test fun withAnimationsOffATouchEndsIt() {
        hint(motion = false)
        rule.mainClock.advanceTimeBy(1_000)
        assertTrue(shown)
        rule.onNodeWithTag(GESTURE_HINT_LABEL_TAG).performClick()
        rule.mainClock.advanceTimeBy(500)
        assertTrue(!shown)
    }

    private fun checkTip(fontScale: Float) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, fontScale)) {
                ScanProTheme { Box(Modifier.width(300.dp).testTag("area")) { ScanTip(app.getString(R.string.scan_tip_review_reorder), HandMove.HOLD_AND_DRAG, onDismiss = {}) } }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        val area = rule.onNodeWithTag("area").getUnclippedBoundsInRoot()
        val tip = rule.onNodeWithTag(SCAN_TIP_TAG).getUnclippedBoundsInRoot()
        val close = rule.onNodeWithTag(SCAN_TIP_GOT_IT_TAG).getUnclippedBoundsInRoot()
        assertTrue("$tip in $area", tip.right <= area.right + 0.5.dp && tip.bottom - tip.top in 56.dp..140.dp)
        assertTrue("$close in $tip", close.right <= tip.right + 0.5.dp && close.bottom - close.top >= 48.dp && close.right - close.left >= 48.dp)
    }

    @Test fun theTipIsSmall() = checkTip(1f)
    @Test fun theTipIsSmallAtTextSize2() = checkTip(2f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi") fun theTipIsSmallInTamilAtTextSize2() = checkTip(2f)

    private fun checkSheet(fontScale: Float) {
        var saved = 0; var deleted = 0
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, fontScale)) {
                ScanProTheme { ModeSwitchSheet(app.getString(R.string.data_scan_mode_id_card), 2, { saved++ }, { deleted++ }, {}) }
            }
        }
        rule.waitForIdle()
        val save = rule.onNodeWithText(app.resources.getQuantityString(R.plurals.scan_quit_save_pages, 2, 2))
        val delete = rule.onNodeWithText(app.resources.getQuantityString(R.plurals.scan_switch_delete, 2, 2))
        for (b in listOf(save, delete)) { b.assertExists(); assertTrue(b.getUnclippedBoundsInRoot().let { it.left >= 0.dp && it.right <= 360.dp }) }
        save.performClick(); rule.waitForIdle(); assertEquals(1 to 0, saved to deleted)
        delete.performClick(); rule.waitForIdle(); assertEquals(1 to 1, saved to deleted)
    }

    @Test fun theSheetOffersBoth() = checkSheet(1f)
    @Test fun theSheetOffersBothAtTextSize2() = checkSheet(2f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi") fun theSheetOffersBothInTamil() = checkSheet(1f)
}
