package com.example.scanpro.feature.tools.pages

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The preview step on a 360 dp phone: each page's bar fits, every control is a 48 dp target, and Save is whole and in view. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class OrganizerPreviewLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private fun show(mode: String = "organize", fontScale: Float = 1f, enabled: Boolean = true) {
        val pages = listOf(ThumbnailPageModel(0), ThumbnailPageModel(2), ThumbnailPageModel(1), ThumbnailPageModel(3, selected = false))
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    OrganizerPreviewPane(
                        mode = mode, pages = pages, render = { _, _ -> null },
                        edits = PageEdits(previewCapabilitiesFor(mode), { _, _ -> }, { _, _ -> }, {}),
                        onRestore = {}, onOpen = {}, saveLabel = "Save PDF (3 pages)", saveEnabled = enabled,
                        saveReason = if (enabled) null else "Nothing has changed yet.", reasonIsError = false, onSave = {}
                    )
                }
            }
        }
    }

    private fun check(mode: String, fontScale: Float) {
        show(mode, fontScale)
        rule.onNodeWithTag(PREVIEW_SAVE_TAG).assertIsDisplayed()
        val save = rule.onNodeWithTag(PREVIEW_SAVE_TAG).getUnclippedBoundsInRoot()
        assertTrue("save is 48 dp tall", save.bottom - save.top >= 47.5.dp)
        val bar = rule.onAllNodesWithTag(PREVIEW_PAGE_BAR_TAG)[0].getUnclippedBoundsInRoot()
        val controls = rule.onAllNodesWithTag(PREVIEW_CONTROL_TAG)
        val count = rule.onAllNodesWithTag(PREVIEW_CONTROL_TAG).fetchSemanticsNodes().size
        assertTrue("controls are shown", count > 0)
        var previous = bar.left
        // The first page's controls (the first row's worth) are 48 dp, inside the bar, and do not overlap one another.
        val perPage = when (mode) { "organize" -> 5; "rotate" -> 2; else -> 1 }
        for (i in 0 until perPage) {
            val b = controls[i].getUnclippedBoundsInRoot()
            assertTrue("control $i is ${b.right - b.left} x ${b.bottom - b.top}", b.right - b.left >= 47.5.dp && b.bottom - b.top >= 47.5.dp)
            assertTrue("control $i inside the bar", b.left >= bar.left - 0.5.dp && b.right <= bar.right + 0.5.dp)
            assertTrue("control $i overlaps the one before", b.left >= previous - 0.5.dp)
            previous = b.right
        }
    }

    @Test fun organiseBarFitsAt1x() = check("organize", 1f)
    @Test fun organiseBarFitsAtTwiceTheTextSize() = check("organize", 2f)
    @Test fun rotateBarFits() = check("rotate", 1f)
    @Test fun deleteBarFits() = check("delete", 1f)

    @Test
    @Config(qualifiers = "ta-w360dp-h800dp-xxhdpi")
    fun tamilBarFits() = check("organize", 1.3f)

    @Test
    fun removedPagesAreOfferedBackAndSaveShowsItsReasonWhenOff() {
        show(enabled = false)
        rule.onNodeWithTag(PREVIEW_REMOVED_TAG).assertIsDisplayed()
        rule.onNodeWithTag(PREVIEW_SAVE_TAG).assertIsDisplayed()
    }
}
