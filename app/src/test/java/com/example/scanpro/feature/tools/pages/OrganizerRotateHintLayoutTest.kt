package com.example.scanpro.feature.tools.pages

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import com.example.scanpro.core.designsystem.cappedFontScale
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
 * 48 dp target, and the organiser's bar title uses the larger title type of the other screens: at its full size on a
 * 360 dp phone too, on a line of its own when Undo, the menu and Save leave it too little room.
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

    /** Three cards across a 360 dp phone: about 105 dp each. Whatever button is shown is a whole 48 dp target inside the card. */
    @Test
    fun rotateCardButtonsAre48dpOnANarrowCard() {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                Box(Modifier.width(105.dp)) {
                    OrganizerPageCard(
                        item = ThumbnailPageModel(index = 99, selected = true), position = 100, thumbnail = null,
                        mode = "rotate", isDragging = false, onClick = {}, onPreview = {}, onMore = {}, onRotateLeft = {}
                    )
                }
            }
        }
        val left = rule.onNodeWithTag(ORGANIZER_CARD_LEFT_TAG).getUnclippedBoundsInRoot()
        assertTrue("turn left ${left.right - left.left} x ${left.bottom - left.top}", left.right - left.left >= 47.5.dp && left.bottom - left.top >= 47.5.dp)
        assertTrue("turn left inside the card: $left", left.left >= 0.dp && left.right <= 105.5.dp)
        rule.onNodeWithTag(ORGANIZER_CARD_PREVIEW_TAG).assertDoesNotExist()
    }

    @Test
    fun rotateCardKeepsBothButtonsWhereTheyFit() {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                Box(Modifier.width(170.dp)) {
                    OrganizerPageCard(
                        item = ThumbnailPageModel(index = 99, selected = true), position = 100, thumbnail = null,
                        mode = "rotate", isDragging = false, onClick = {}, onPreview = {}, onMore = {}, onRotateLeft = {}
                    )
                }
            }
        }
        listOf(ORGANIZER_CARD_LEFT_TAG, ORGANIZER_CARD_PREVIEW_TAG).forEach { tag ->
            val b = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag ${b.right - b.left}", b.right - b.left >= 47.5.dp && b.right <= 170.5.dp)
        }
    }

    // On a 360 dp phone the bar's Undo, menu and Save leave the title about 100 dp: it used to step down to about
    // 16 sp to fit there. It now moves to a line of its own under the buttons at the full titleLarge size; with room
    // (411 dp) it stays in the bar, as on the Recycle bin's bar. No action is dropped either way.
    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun barTitleUsesTheTitleLargeSizeWhenThereIsRoom() {
        assertTitle("Rotate pages", "Save PDF", ownLine = false)
    }

    @Test
    fun barTitleIsFullSizeOnItsOwnLineOnA360dpPhone() {
        assertTitle("Rotate pages", "Save PDF", ownLine = true)
    }

    @Test
    fun organiseTitleIsFullSizeOnA360dpPhone() {
        assertTitle(app.getString(R.string.tools_card_organize), app.getString(R.string.tools_organizer_save_count, 7), ownLine = true)
    }

    // The longest pair in the app's languages: Tamil "extract pages" with its count button.
    @Test
    @Config(qualifiers = "ta-w360dp-h800dp-xxhdpi")
    fun tamilTitleIsFullSizeOnA360dpPhone() {
        assertTitle(app.getString(R.string.tools_organizer_extract_short_title), app.getString(R.string.tools_organizer_extract_count, 12), ownLine = true)
    }

    @Test
    @Config(qualifiers = "ta-w411dp-h891dp-xxhdpi")
    fun tamilTitleIsFullSizeOnAWiderPhone() {
        assertTitle(app.getString(R.string.tools_organizer_extract_short_title), app.getString(R.string.tools_organizer_extract_count, 12), ownLine = null)
    }

    @Test
    fun titleLineStaysBoundedAtTwiceTheTextSize() {
        assertTitle("Rotate pages", "Save PDF", ownLine = true, fontScale = 2f)
    }

    @Test
    fun titleGoesUnderTheBarOnlyWhenItDoesNotFit() {
        // 360 dp bar, "Save (7)" label about 56 dp: about 104 dp are left for the title.
        assertFalse(organizerTitleNeedsOwnLine(barWidth = 360.dp, titleWidth = 100.dp, saveLabelWidth = 56.dp))
        assertTrue(organizerTitleNeedsOwnLine(barWidth = 360.dp, titleWidth = 139.dp, saveLabelWidth = 56.dp))
        assertFalse(organizerTitleNeedsOwnLine(barWidth = 411.dp, titleWidth = 139.dp, saveLabelWidth = 56.dp))
        // A longer Save label takes the room away again.
        assertTrue(organizerTitleNeedsOwnLine(barWidth = 411.dp, titleWidth = 139.dp, saveLabelWidth = 110.dp))
    }

    /** [ownLine] null: either place is right, as long as the title is whole and at its full size. */
    private fun assertTitle(text: String, save: String, ownLine: Boolean?, fontScale: Float = 1f) {
        var large = 0f
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    large = MaterialTheme.typography.titleLarge.cappedFontScale().fontSize.value
                    OrganizerTopBar(
                        title = text, onClose = {}, canUndo = true, onUndo = {}, menuEnabled = true, menuOpen = false,
                        onMenuOpenChange = {}, menu = {}, saveLabel = save, saveEnabled = true, onSave = {}
                    )
                }
            }
        }
        val title = rule.onNode(hasText(text), useUnmergedTree = true)
        val layouts = mutableListOf<TextLayoutResult>()
        title.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        val l = layouts.first()
        assertFalse("title cut short", l.isLineEllipsized(0) || l.hasVisualOverflow)
        assertEquals("one line", 1, l.lineCount)
        val size = l.layoutInput.style.fontSize.value
        assertEquals("title $size sp, titleLarge $large sp", large, size, 0.01f)
        // A bar title, not a stretched slot.
        val b = title.getUnclippedBoundsInRoot()
        assertTrue("title height ${b.bottom - b.top}", b.bottom - b.top <= 40.dp)
        assertTrue("title inside the screen: ${b.left}..${b.right}", b.left >= 0.dp && b.right <= rule.onRoot().getUnclippedBoundsInRoot().right)

        // Every action is still there, each a 48 dp target, and none under the title.
        val close = rule.onNode(hasContentDescription(app.getString(R.string.common_close)) and hasClickAction())
        val actions = listOf(
            close,
            rule.onNode(hasContentDescription(app.getString(R.string.common_undo)) and hasClickAction()),
            rule.onNode(hasContentDescription(app.getString(R.string.common_more)) and hasClickAction()),
            rule.onNode(hasText(save) and hasClickAction())
        )
        val px = rule.density.density
        actions.forEach { action ->
            action.assertIsDisplayed()
            val t = action.fetchSemanticsNode().touchBoundsInRoot
            assertTrue("tap target ${t.width / px} x ${t.height / px}", t.width / px >= 47.5f && t.height / px >= 47.5f)
        }
        val line = rule.onAllNodes(hasTestTag(ORGANIZER_TITLE_LINE_TAG)).fetchSemanticsNodes()
        if (ownLine != null) assertEquals("title on its own line", ownLine, line.isNotEmpty())
        if (line.isNotEmpty()) {
            val closeBottom = close.fetchSemanticsNode().touchBoundsInRoot.bottom
            assertTrue("title ${b.top} under the buttons ${closeBottom / px}", b.top.value >= closeBottom / px - 0.5f)
            val lineHeight = line.first().size.height / px
            assertTrue("title line $lineHeight dp", lineHeight <= 48.5f)
            // The whole bar: 56 dp of buttons and the title line.
            val barBottom = line.first().boundsInRoot.bottom / px
            assertTrue("bar $barBottom dp", barBottom <= 104.5f)
        }
    }
}
