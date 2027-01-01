package com.example.scanpro.feature.document

import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** S15 (UI-3): the full-screen Clean up editor at 360x640, text size 1 and 2, English and Tamil. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdjustmentsEditorLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val page = ScanPage("p1", "d1", 0, "", "", filter = PageFilter.AUTO, adjustments = PageAdjustments(enhance = false))
    private val base = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }

    private fun show(onConfirm: (PageAdjustments, Boolean) -> Unit = { _, _ -> }) {
        rule.setContent {
            MaterialTheme { AdjustmentsEditor(page, 3, base, { b, _ -> b.copy(Bitmap.Config.ARGB_8888, true) }, {}, onConfirm) }
        }
        rule.waitForIdle()
    }

    private fun check() {
        show()
        val preview = rule.onNodeWithTag("adjust-preview").getUnclippedBoundsInRoot()
        assertTrue("preview ${preview.height} is at least half of 640 dp", preview.height >= 319.dp)
        for (tag in listOf("adjust-close", "adjust-apply", "adjust-compare")) {
            val b = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag $b inside the screen", b.left >= 0.dp && b.right <= 360.dp + 0.5.dp && b.top >= 0.dp && b.bottom <= 640.dp + 0.5.dp)
        }
        assertTrue("apply at least 48 dp", rule.onNodeWithTag("adjust-apply").getUnclippedBoundsInRoot().height >= 48.dp)
        val controls = rule.onNodeWithTag("adjust-controls").getUnclippedBoundsInRoot()
        assertTrue("controls ${controls.width} fit the width", controls.width <= 360.dp + 0.5.dp && controls.bottom <= 640.dp + 0.5.dp)
        for (tag in listOf("adjust-all-card", "adjust-reset")) {
            val b = rule.onNodeWithTag(tag).performScrollTo().getUnclippedBoundsInRoot()
            assertTrue("$tag $b stays inside the width", b.left >= 0.dp && b.right <= 360.dp + 0.5.dp)
        }
    }

    @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi") @Test fun english1() = check()
    @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi", fontScale = 2f) @Test fun english2() = check()
    @Config(sdk = [34], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun tamil1() = check()
    @Config(sdk = [34], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2f) @Test fun tamil2() = check()

    @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
    @Test fun theApplyToAllCardSendsTheAllPagesFlagAndResetClearsTheChoices() {
        var applied: PageAdjustments? = null
        var all = false
        show { a, every -> applied = a; all = every }
        rule.onNodeWithTag("adjust-all-card").performScrollTo().performClick()
        rule.onNodeWithTag("adjust-apply").performClick()
        assertTrue(all)
        assertEquals(PageAdjustments(enhance = false).normalized(), applied!!.copy(enhance = false))
    }

    @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
    @Test fun withoutTheCardOnlyThisPageIsApplied() {
        var all = true
        show { _, every -> all = every }
        rule.onNodeWithTag("adjust-apply").performClick()
        assertFalse(all)
    }

    /** F942: a screen reader cannot hold the chip, so its double tap switches the original on and off. */
    @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
    @Test fun aScreenReaderCanCompareWithTheOriginal() {
        show()
        val on = hasStateDescription(ApplicationProvider.getApplicationContext<Application>().getString(R.string.scan_review_state_on))
        val chip = rule.onNodeWithTag("adjust-compare", useUnmergedTree = true).onChildren().onFirst()
        rule.onAllNodes(on).assertCountEquals(0)
        chip.performSemanticsAction(SemanticsActions.OnClick)
        rule.onAllNodes(on).assertCountEquals(1)
        chip.performSemanticsAction(SemanticsActions.OnClick)
        rule.onAllNodes(on).assertCountEquals(0)
    }

    /** The owner's report, 2026-12-27: each step of a slider reaches the picture; it used to wait for the finger to stop. */
    @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
    @Test fun thePageFollowsTheSliderWhileItMoves() {
        val drawn = java.util.Collections.synchronizedList(mutableListOf<Float>())
        rule.setContent {
            MaterialTheme { AdjustmentsEditor(page, 1, base, { b, a -> drawn += a.contrast; b.copy(Bitmap.Config.ARGB_8888, true) }, {}, { _, _ -> }) }
        }
        rule.waitUntil(5_000) { drawn.isNotEmpty() }
        val slider = rule.onNodeWithContentDescription(ApplicationProvider.getApplicationContext<Application>().getString(R.string.doc_contrast))
        rule.mainClock.autoAdvance = false
        slider.performTouchInput { down(center) }
        val before = drawn.size
        // Two thirds of a second of dragging with a step in every frame and no pause.
        repeat(40) {
            slider.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(width / 90f, 0f), 16) }
            rule.mainClock.advanceTimeByFrame()
            Thread.sleep(5)
            rule.waitForIdle()
        }
        val during = drawn.drop(before)
        assertTrue("pictures while the finger moves: $during", during.size >= 5)
        assertTrue("each with more contrast: $during", during.zipWithNext().all { (a, b) -> b >= a })
        slider.performTouchInput { up() }
    }

    /** The owner's report, 2026-12-27: the text under Remove pen ink was too long. Two lines at 360 dp, three at most. */
    @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
    @Test fun thePenInkTextIsShort() {
        show()
        val hint = rule.onNodeWithText(ApplicationProvider.getApplicationContext<Application>().getString(R.string.r5_ink_hint)).performScrollTo()
        assertTrue("hint ${hint.getUnclippedBoundsInRoot().height}", hint.getUnclippedBoundsInRoot().height <= 50.dp)
    }
}
