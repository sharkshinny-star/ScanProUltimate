package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.PdfTextEditor
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** BUG-ui-3: Edit PDF colour swatches are at least 48 dp on a 360 dp phone and say which one is chosen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class EditPdfSwatchLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private fun text(id: Int) = ApplicationProvider.getApplicationContext<Application>().getString(id)
    private fun hex(colour: Int) = String.format(Locale.ROOT, "#%06X", colour and 0xFFFFFF)

    private fun show(sheet: EditorSheet) {
        val edit = PdfTextEditor.Edit(0, 6, "Line", bold = false, italic = false, size = 11f)
        val target = EditTarget(0, 6, 0)
        compose.setContent {
            ScanProTheme {
                EditPdfWorkspace(
                    EditorState(
                        fileName = "a.pdf", edits = listOf(edit), canUndo = false, canRedo = false, pageIndex = 0, pageCount = 1,
                        page = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888), pageSize = 595f to 842f,
                        boxes = listOf(PageBox(target, 48f, 100f, 300f, 120f, changed = false)),
                        selected = target, current = edit, originalColour = 0x1E2A4A, sheet = sheet,
                        before = mapOf(target to "Line"), suggestedName = "a edited"
                    ),
                    EditorCalls()
                )
            }
        }
        compose.waitForIdle()
    }

    private fun assertTarget(node: SemanticsNodeInteraction, name: String) {
        val n = node.fetchSemanticsNode()
        val density = n.layoutInfo.density
        val w = with(density) { n.size.width.toDp() }
        val h = with(density) { n.size.height.toDp() }
        assertTrue("$name is $w x $h", w >= 48.dp && h >= 48.dp)
        assertTrue("$name reports no selected state", n.config.getOrNull(SemanticsProperties.Selected) != null)
    }

    private fun themeNodes() = listOf(text(R.string.tools_edit_colour_same)) + THEME_COLOURS.drop(1).map(::hex)

    @Test
    fun stylesSheetSwatchesAreWideAndReportTheChoice() {
        show(EditorSheet.STYLES)
        val theme = themeNodes()
        theme.forEach { assertTarget(compose.onNodeWithContentDescription(it), it) }
        val highlight = HIGHLIGHT_COLOURS.map(::hex) + text(R.string.tools_edit_none)
        highlight.forEach { assertTarget(compose.onNodeWithContentDescription(it), it) }

        fun selectedCount(names: List<String>) = names.count {
            compose.onNodeWithContentDescription(it).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true
        }
        assertEquals(1, selectedCount(theme))
        assertEquals(1, selectedCount(highlight))
        compose.onNodeWithContentDescription(theme[0]).assertIsSelected()
        compose.onNodeWithContentDescription(text(R.string.tools_edit_none)).assertIsSelected()

        val red = hex(0xE5484D)
        compose.onNodeWithContentDescription(red).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(red).assertIsSelected()
        compose.onNodeWithContentDescription(theme[0]).assertIsNotSelected()
        assertEquals(1, selectedCount(theme))

        val yellow = hex(HIGHLIGHT_COLOURS[0])
        compose.onNodeWithContentDescription(yellow).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(yellow).assertIsSelected()
        compose.onNodeWithContentDescription(text(R.string.tools_edit_none)).assertIsNotSelected()
        assertEquals(1, selectedCount(highlight))
    }

    @Test
    fun colourSheetSwatchesAreWide() {
        show(EditorSheet.COLOUR)
        themeNodes().forEach { assertTarget(compose.onNodeWithContentDescription(it), it) }
        compose.onNodeWithContentDescription(text(R.string.tools_edit_colour_same)).assertIsSelected()
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xxhdpi", fontScale = 2f)
    fun stylesSheetSwatchesStayWideAtLargeText() {
        show(EditorSheet.STYLES)
        (themeNodes() + HIGHLIGHT_COLOURS.map(::hex) + text(R.string.tools_edit_none)).forEach {
            assertTarget(compose.onNodeWithContentDescription(it), it)
        }
    }
}
