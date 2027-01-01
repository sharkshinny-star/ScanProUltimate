package com.example.scanpro.feature.tools.pages

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The full-screen page viewer: every control has its name, "Delete page" is a real button, and a delete can be undone there. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class OrganizerViewerControlsTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private val pages = mutableStateListOf(ThumbnailPageModel(0), ThumbnailPageModel(1), ThumbnailPageModel(2))

    private fun show(mode: String, fontScale: Float = 1f) {
        var taken: Pair<Int, ThumbnailPageModel>? = null
        val edits = PageEdits(
            previewCapabilitiesFor(mode), { _, _ -> }, { _, _ -> },
            onRemove = { index -> val at = pages.indexOfFirst { it.index == index }; taken = at to pages.removeAt(at) },
            onUndoRemove = { taken?.let { (at, page) -> pages.add(at, page) } }
        )
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    OrganizerPageViewer(pages.toList(), 0, { _, _ -> null }, edits, onDismiss = {})
                }
            }
        }
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(500)
    }

    private fun checkLayout(mode: String, fontScale: Float, controls: Int) {
        show(mode, fontScale)
        val delete = rule.onNodeWithTag(VIEWER_DELETE_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("delete is ${delete.bottom - delete.top} tall", delete.bottom - delete.top >= 48.dp)
        assertTrue("delete is inside the screen: $delete", delete.left >= 0.dp && delete.right <= 360.5.dp && delete.bottom <= 640.5.dp)
        val shown = rule.onAllNodesWithTag(VIEWER_CONTROL_TAG)
        assertEquals(controls, shown.fetchSemanticsNodes().size)
        for (i in 0 until controls) {
            val b = shown[i].getUnclippedBoundsInRoot()
            assertTrue("control $i is $b", b.right - b.left >= 48.dp && b.bottom - b.top >= 48.dp && b.left >= 0.dp && b.right <= 360.5.dp)
            assertTrue("control $i overlaps delete", b.bottom <= delete.top + 0.5.dp)
        }
    }

    @Test fun organise() = checkLayout("organize", 1f, 4)
    @Test fun organiseAtTwiceTheTextSize() = checkLayout("organize", 2f, 4)
    @Test fun deleteTool() = checkLayout("delete", 1f, 0)

    @Test
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi")
    fun organiseInTamilAtTwiceTheTextSize() = checkLayout("organize", 2f, 4)

    @Test
    fun aDeletedPageCanBePutBackFromTheViewer() {
        show("delete")
        rule.onNodeWithText("Delete page", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag(VIEWER_DELETE_TAG).performClick()
        rule.mainClock.advanceTimeBy(500)
        assertEquals(listOf(1, 2), pages.map { it.index })
        rule.onNodeWithTag(VIEWER_UNDO_TAG).assertIsDisplayed()
        rule.onNodeWithText("Undo").performClick()
        rule.mainClock.advanceTimeBy(500)
        assertEquals(listOf(0, 1, 2), pages.map { it.index })
        // The clock stands still in this test: let the change reach the screen, then give it frames.
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithTag(VIEWER_UNDO_TAG).fetchSemanticsNodes().size)
    }

    @Test
    fun theUndoMessageGoesAwayByItself() {
        show("delete")
        rule.onNodeWithTag(VIEWER_DELETE_TAG).performClick()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithTag(VIEWER_UNDO_TAG).assertIsDisplayed()
        rule.mainClock.advanceTimeBy(9_000)
        assertEquals(0, rule.onAllNodesWithTag(VIEWER_UNDO_TAG).fetchSemanticsNodes().size)
    }
}
