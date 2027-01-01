package com.example.scanpro.feature.tools.pages

import androidx.compose.ui.test.isRoot
import android.app.Application
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.tools.ToolScanPages
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The owner's report: "Organise pages" stood under its bar on a 360 dp phone, with an empty bar beside the arrow. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi", shadows = [FivePagePdfRenderer::class])
class ToolBarTitleLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val pdf by lazy { Uri.fromFile(File(app.cacheDir, "five.pdf").apply { writeText("%PDF-1.4") }) }

    private fun show(fontScale: Float = 1f, content: @Composable () -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT, content = content)
            }
        }
        rule.waitForIdle()
    }

    private fun organiser(mode: String, fontScale: Float = 1f) = show(fontScale) {
        PdfPageOrganizerSheet(uri = pdf, mode = mode, onModeChange = {}, onClose = {}, onApply = { _, _, _ -> }, onOpenTool = {})
    }

    private fun button(description: Int) = rule.onNode(hasContentDescription(app.getString(description)) and hasClickAction())

    /** The title is whole, on one line, between the way out and Undo, and level with them. */
    private fun assertInTheBar(title: SemanticsNodeInteraction, smallest: Float) {
        val layouts = mutableListOf<TextLayoutResult>()
        // The file is read on another thread meanwhile. Seen once to be missing in a whole run and never alone: say what was there instead.
        runCatching { rule.waitUntil(5_000) { runCatching { title.fetchSemanticsNode() }.isSuccess } }
            .onFailure { throw AssertionError("no title in:\n" + rule.onAllNodes(isRoot()).printToString(), it) }
        title.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        val l = layouts.first()
        assertEquals("one line", 1, l.lineCount)
        assertFalse("the title is cut short", l.isLineEllipsized(0) || l.hasVisualOverflow)
        assertTrue("title at ${l.layoutInput.style.fontSize}", l.layoutInput.style.fontSize.value >= smallest)
        val t = title.getUnclippedBoundsInRoot()
        val back = button(R.string.common_close).getUnclippedBoundsInRoot()
        val undo = button(R.string.common_undo).getUnclippedBoundsInRoot()
        assertTrue("title $t beside the arrow $back and Undo $undo", t.left >= back.right && t.right <= undo.left)
        assertEquals("title level with the arrow", ((back.top + back.bottom) / 2).value, ((t.top + t.bottom) / 2).value, 4f)
    }

    private fun checkOrganiser(mode: String) {
        organiser(mode)
        assertInTheBar(rule.onNode(hasText(app.getString(organizerTitleRes(mode))) and isHeading()), smallest = 16f)
        assertTrue("no title line", rule.onAllNodes(hasTestTag(ORGANIZER_TITLE_LINE_TAG)).fetchSemanticsNodes().isEmpty())
    }

    @Test fun organisePagesStandsInItsBar() = checkOrganiser("organize")
    @Test fun rotatePagesStandsInItsBar() = checkOrganiser("rotate")
    @Test fun extractPagesStandsInItsBar() = checkOrganiser("extract")
    @Test fun deletePagesStandsInItsBar() = checkOrganiser("delete")

    private fun checkAddScan(fontScale: Float) {
        show(fontScale) {
            AddScanPlacementScreen(pdf, ToolScanPages(emptyList(), emptyList(), emptyList(), emptyList()), prepare = { app.cacheDir to emptyList() }, onSave = {}, onCancel = {})
        }
        assertInTheBar(rule.onNode(hasText(app.getString(R.string.orgp_place_title)) and isHeading()), smallest = 14f)
    }

    @Test fun addScanTitleIsWhole() = checkAddScan(1f)

    @Test @Config(qualifiers = "ta-w360dp-h800dp-xxhdpi") fun addScanTitleIsWholeInTamil() = checkAddScan(1f)
}
