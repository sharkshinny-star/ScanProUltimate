package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * U11 and U18 (UX round 3, W2-C): the Tools tab at 360 dp in English and the five Indian languages. Every tile's short
 * label must fit its two-line slot whole: no ellipsis, no third line, no word broken in the middle. Also: no group
 * folds over one or two tiles, the fixed "Most used" row is gone, and the personal Recent tools row stays hidden until
 * a tool has been used. The window is tall so every tile is composed without scrolling.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h3400dp-xxhdpi")
class ToolsLandingLanguagesTest {
    @get:Rule val rule = createComposeRule()
    private val launched = mutableListOf<String>()

    @Before fun firstVisit() {
        ToolsMemory.forgetForTests()
        ApplicationProvider.getApplicationContext<Application>().getSharedPreferences("tools_ui", 0).edit().clear().commit()
    }

    private fun show() = rule.setContent {
        ScanProTheme(themeMode = ThemeMode.LIGHT) { MaterialTheme { PdfToolsScreen(onLaunchTool = { launched += it.id }) } }
    }

    private fun labelLayout(tag: String): TextLayoutResult {
        val node = rule.onNode(hasTestTag(TOOL_LABEL_TAG) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).fetchSemanticsNode()
        val out = ArrayList<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(out)
        return out.first()
    }

    /** Every tile of both tabs: its label is whole, in at most two lines, with no word split across lines. */
    private fun assertNoClippedLabels(language: String) {
        val problems = ArrayList<String>()
        fun check(tag: String) {
            val layout = labelLayout(tag)
            val text = layout.layoutInput.text.text
            val ellipsised = (0 until layout.lineCount).any { layout.isLineEllipsized(it) }
            if (ellipsised || layout.lineCount > 2) problems += "$language $tag \"$text\" is cut off (${layout.lineCount} lines)"
            for (line in 0 until layout.lineCount - 1) {
                val end = layout.getLineEnd(line)
                if (end in 1 until text.length && !text[end - 1].isWhitespace() && !text[end].isWhitespace() && text[end - 1] !in "/-") {
                    problems += "$language $tag \"$text\" breaks a word at line ${line + 1}"
                }
            }
        }
        TOOL_SECTIONS.filter { it.id != IMAGE_SECTION_ID }.flatMap { it.tiles }.forEach { check("tile-${it.id}") }
        rule.onNodeWithTag("tools-tab-images").performClick()
        rule.waitForIdle()
        TOOL_SECTIONS.first { it.id == IMAGE_SECTION_ID }.tiles.forEach { check("image-${it.id}") }
        assertTrue("clipped labels:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    private fun save(name: String) {
        // Written for review; not asserted on.
        val dir = File(System.getProperty("user.dir"), "build/screenshots").apply { mkdirs() }
        val image = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Config(qualifiers = "w360dp-h3400dp-xxhdpi") @Test fun english() { show(); save("tools-en-360"); assertNoClippedLabels("en") }
    @Config(qualifiers = "hi-w360dp-h3400dp-xxhdpi") @Test fun hindi() { show(); save("tools-hi-360"); assertNoClippedLabels("hi") }
    @Config(qualifiers = "ta-w360dp-h3400dp-xxhdpi") @Test fun tamil() { show(); save("tools-ta-360"); assertNoClippedLabels("ta") }
    @Config(qualifiers = "te-w360dp-h3400dp-xxhdpi") @Test fun telugu() { show(); save("tools-te-360"); assertNoClippedLabels("te") }
    @Config(qualifiers = "kn-w360dp-h3400dp-xxhdpi") @Test fun kannada() { show(); save("tools-kn-360"); assertNoClippedLabels("kn") }
    @Config(qualifiers = "ml-w360dp-h3400dp-xxhdpi") @Test fun malayalam() { show(); save("tools-ml-360"); assertNoClippedLabels("ml") }

    @Test fun noGroupFoldsOverOneOrTwoTiles() {
        show()
        // No "Show all" row at all on the PDF tab today, and none is ever drawn for a group of up to eight tiles.
        val limit = 3 * PANEL_ROWS
        TOOL_SECTIONS.filter { it.id != IMAGE_SECTION_ID }.forEach { section ->
            val hidden = section.tiles.size - limit
            if (hidden in 1 until FOLD_MIN_HIDDEN) {
                // Shown whole: the last tile of the group is on screen.
                rule.onNodeWithTag("tile-${section.tiles.last().id}").assertExists()
            }
        }
        assertTrue("a fold hides at least $FOLD_MIN_HIDDEN tiles", FOLD_MIN_HIDDEN >= 3)
    }

    @Test fun mostUsedRowIsGoneAndRecentToolsAppearOnlyAfterUse() {
        show()
        assertEquals("no fixed Most used row", 0, rule.onAllNodes(hasTestTag("most-used-merge")).fetchSemanticsNodes().size)
        assertEquals("no Recent tools row before any use", 0, rule.onAllNodes(hasTestTag("recent-merge")).fetchSemanticsNodes().size)
        // Each tool has one tile on the PDF tab.
        assertEquals(1, rule.onAllNodes(hasTestTag("tile-merge")).fetchSemanticsNodes().size)
        rule.onNodeWithTag("tile-merge").performClick()
        rule.waitForIdle()
        assertEquals(listOf("merge"), launched)
        rule.onNodeWithTag("recent-merge").assertExists()
        assertEquals("the tile stays in its own group, not repeated", 1, rule.onAllNodes(hasTestTag("tile-merge")).fetchSemanticsNodes().size)
    }

    @Test fun everyTileLabelSlotHasTheSameHeightInARow() {
        show()
        val heights = listOf("merge", "split", "organize").map { rule.onNodeWithTag("tile-$it").fetchSemanticsNode().size.height }
        assertEquals("tiles in a row are equally tall: $heights", 1, heights.toSet().size)
    }
}
