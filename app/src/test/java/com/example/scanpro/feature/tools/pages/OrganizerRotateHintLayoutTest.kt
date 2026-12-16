package com.example.scanpro.feature.tools.pages

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Design review 2026-12-16: Rotate pages says how it works, each page's preview button is named for TalkBack and is a
 * 48 dp target, and the organiser's bar title uses the larger title type of the other screens.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class OrganizerRotateHintLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun rotateModeSaysToTapAPage() {
        rule.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { OrganizerHint("rotate", extractsEverything = false) } }
        rule.onNodeWithText(app.getString(R.string.tools_organizer_rotate_hint)).assertIsDisplayed()
    }

    @Test
    fun rotateCardPreviewButtonIsNamedAndTakesTapsOn48dp() {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                Box(Modifier.width(170.dp)) {
                    OrganizerPageCard(
                        item = ThumbnailPageModel(index = 2, selected = true), position = 3, thumbnail = null,
                        mode = "rotate", isDragging = false, onClick = {}, onPreview = {}, onMore = {}
                    )
                }
            }
        }
        val preview = rule.onNode(hasContentDescription(app.getString(R.string.tools_organizer_preview_page, 3)) and hasClickAction())
        preview.assertIsDisplayed()
        val b = preview.getUnclippedBoundsInRoot()
        assertTrue("preview button ${b.right - b.left} x ${b.bottom - b.top}", b.bottom - b.top >= 47.5.dp && b.right - b.left >= 47.5.dp)
    }

    // On a 360 dp phone the bar's Undo, menu and Save leave the title about 100 dp, so it steps down to fit there;
    // with room (411 dp) it is drawn at the full titleLarge size, as on the Recycle bin's bar.
    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun barTitleUsesTheTitleLargeSizeWhenThereIsRoom() {
        assertTitle(full = true)
    }

    @Test
    fun barTitleIsWholeOnA360dpPhone() {
        assertTitle(full = false)
    }

    private fun assertTitle(full: Boolean) {
        var large = 0f
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                large = MaterialTheme.typography.titleLarge.fontSize.value
                OrganizerTopBar(
                    title = "Rotate pages", onClose = {}, canUndo = true, onUndo = {}, menuEnabled = true, menuOpen = false,
                    onMenuOpenChange = {}, menu = {}, saveLabel = "Save PDF", saveEnabled = true, onSave = {}
                )
            }
        }
        val title = rule.onNode(hasText("Rotate pages"), useUnmergedTree = true)
        val layouts = mutableListOf<TextLayoutResult>()
        title.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        val l = layouts.first()
        assertFalse("title cut short", l.isLineEllipsized(0) || l.hasVisualOverflow)
        val size = l.layoutInput.style.fontSize.value
        if (full) assertEquals("title $size sp, titleLarge $large sp", large, size, 0.01f)
        // A bar title, not a stretched slot.
        val b = title.getUnclippedBoundsInRoot()
        assertTrue("title height ${b.bottom - b.top}", b.bottom - b.top <= 40.dp)
    }
}
