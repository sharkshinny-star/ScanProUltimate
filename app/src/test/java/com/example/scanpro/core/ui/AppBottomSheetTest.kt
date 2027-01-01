package com.example.scanpro.core.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The app's bottom sheet ([AppBottomSheet]) at 360 x 640 dp, text scale 1 and 2, English and Tamil: the handle is a
 * 48 dp target with a name; a sheet taller than half the screen opens at half height and a tap on the handle, or a drag
 * up, takes it to full height, where its last row can be scrolled to; a short sheet opens whole, as it did; a sheet
 * that must stay whole opens at full height.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
class AppBottomSheetTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()
    private val dp get() = rule.density.density
    private var dismissed = false
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun show(rows: Int, fontScale: Float, fullHeightOnly: Boolean = false) {
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    AppBottomSheet(onDismissRequest = { dismissed = true }, fullHeightOnly = fullHeightOnly) {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            repeat(rows) { Box(Modifier.fillMaxWidth().requiredHeight(56.dp).testTag("row$it")) { Text("Row $it") } }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    // The handle merges into Material's own click area round it, which TalkBack reads as one control.
    private fun handleNode() = rule.onNodeWithTag(SHEET_HANDLE_TAG, useUnmergedTree = true)
    private fun handle(): Rect = handleNode().fetchSemanticsNode().boundsInRoot
    /** What TalkBack gets: the merged control named "Drag handle". */
    private fun spokenHandle() = rule.onAllNodes(hasContentDescription(app.getString(R.string.sheet_drag_handle))).fetchSemanticsNodes().single()

    private fun tall(fontScale: Float) {
        show(rows = 30, fontScale = fontScale)
        // The handle: 48 dp tall, as wide as the sheet; one named control that can be tapped and expanded.
        assertEquals(48f, handle().height / dp, 0.5f)
        assertEquals(360f, handle().width / dp, 1f)
        assertNotNull(spokenHandle().config.getOrNull(SemanticsActions.OnClick))
        assertNotNull(spokenHandle().config.getOrNull(SemanticsActions.Expand))
        // Half height first.
        assertEquals("opens at half the screen", 320f, handle().top / dp, 24f)
        rule.onNodeWithTag("row0").assertIsDisplayed()
        // A tap on the handle: full height, and the content scrolls to its last row there.
        handleNode().performClick()
        rule.waitForIdle()
        assertTrue("full height: handle at ${handle().top / dp} dp", handle().top / dp < 80f)
        assertNotNull(spokenHandle().config.getOrNull(SemanticsActions.Collapse))
        rule.onNodeWithTag("row29").performScrollTo().assertIsDisplayed()
        assertFalse("still open", dismissed)
    }

    @Test fun `a tall sheet is dragged by its handle from half to full height`() {
        show(rows = 30, fontScale = 1f)
        assertEquals(320f, handle().top / dp, 24f)
        handleNode().performTouchInput { swipeUp(startY = centerY, endY = centerY - 280 * density, durationMillis = 400) }
        rule.waitForIdle()
        assertTrue("full height: handle at ${handle().top / dp} dp", handle().top / dp < 80f)
        assertFalse(dismissed)
    }

    private fun short(fontScale: Float) {
        show(rows = 3, fontScale = fontScale)
        assertEquals(48f, handle().height / dp, 0.5f)
        // Whole, at the bottom: the handle, three 56 dp rows and nothing else above the bottom edge.
        val top = handle().top / dp
        assertTrue("a short sheet is as tall as its content: handle at $top dp", top > 340f && top <= 640f - 48f - 3 * 56f + 1f)
        rule.onNodeWithTag("row2").assertIsDisplayed()
        // One height only: nothing to expand to.
        assertNull(spokenHandle().config.getOrNull(SemanticsActions.Expand))
        assertNull(spokenHandle().config.getOrNull(SemanticsActions.Collapse))
    }

    @Test fun `tall - english scale 1`() = tall(1f)
    @Test fun `tall - english scale 2`() = tall(2f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun `tall - tamil scale 1`() = tall(1f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun `tall - tamil scale 2`() = tall(2f)
    @Test fun `short - english scale 1`() = short(1f)
    @Test fun `short - english scale 2`() = short(2f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun `short - tamil scale 1`() = short(1f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun `short - tamil scale 2`() = short(2f)

    @Test fun `a tall sheet that must stay whole opens at full height`() {
        show(rows = 30, fontScale = 1f, fullHeightOnly = true)
        assertTrue("full height: handle at ${handle().top / dp} dp", handle().top / dp < 80f)
        assertNull(spokenHandle().config.getOrNull(SemanticsActions.Collapse))
    }
}
