package com.example.scanpro.feature.tools

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val LONG = "RESUME KALYANI new signed merged scan of the very long agreement for the flat in Bengaluru 2026.pdf"

/** The "Choose a file" rows of a several-file tool at 360 dp: wrapped names, order badges, the tooltip, no overlap. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ToolPickRowsLayoutTest {
    @get:Rule val compose = createComposeRule()

    private fun files() = listOf(LONG, "b.pdf", "c.pdf").mapIndexed { i, n ->
        PickFile(Uri.fromFile(File("/nonexistent/$n")), n, 1_000L * i, 2048L, null)
    }

    private fun show(scale: Float) {
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    Box(Modifier.width(360.dp).height(760.dp)) {
                        ToolPickSheetContent(files(), true, 6, {}, {}, {}, {}, orderMatters = true)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun orders() = compose.onAllNodesWithTag("tool-pick-order", useUnmergedTree = true).fetchSemanticsNodes().map {
        it.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("")
    }

    private fun checkAll() {
        val rows = compose.onAllNodesWithTag("tool-pick-row")
        val n = rows.fetchSemanticsNodes().size
        assertEquals(3, n)
        var prevBottom = 0.dp
        (0 until n).forEach { i ->
            val b = rows[i].getUnclippedBoundsInRoot()
            assertTrue("row $i leaves the width", b.left >= 0.dp && b.right <= 360.dp)
            assertTrue("rows overlap at $i", b.top >= prevBottom - 0.5.dp)
            prevBottom = b.bottom
        }
        val name = compose.onAllNodesWithTag("tool-pick-name", useUnmergedTree = true)[0]
        val node = name.fetchSemanticsNode()
        val text = node.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("")
        assertTrue("extension visible: $text", text.endsWith(".pdf"))
        val layoutResults = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(layoutResults)
        assertTrue("name wraps to at most 2 lines", layoutResults.first().lineCount <= 2)
    }

    private fun badgeTest() {
        val rows = compose.onAllNodesWithTag("tool-pick-row")
        rows[2].performClick(); rows[0].performClick(); rows[1].performClick()
        compose.waitForIdle()
        assertEquals(listOf("2", "3", "1"), orders())
        rows[2].performClick()
        compose.waitForIdle()
        assertEquals(listOf("1", "2"), orders())
        assertEquals(1, compose.onAllNodesWithTag("tool-pick-order-note").fetchSemanticsNodes().size)
        checkAll()
    }

    @Test fun normalText() { show(1f); checkAll(); badgeTest() }

    @Test fun doubleText() { show(2f); checkAll(); badgeTest() }

    @Test fun longPressShowsTheFullName() {
        show(1f)
        compose.onAllNodesWithTag("tool-pick-name", useUnmergedTree = true)[0].performTouchInput { longClick() }
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("tool-pick-name-tip"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        val tip = compose.onAllNodes(hasTestTag("tool-pick-name-tip"), useUnmergedTree = true)[0].fetchSemanticsNode()
        assertEquals(LONG, tip.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString(""))
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ta-w360dp-h800dp-xxhdpi", application = Application::class)
class ToolPickRowsTamilLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun tamilNoteAndRowsFit() {
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                Box(Modifier.width(360.dp).height(760.dp)) {
                    ToolPickSheetContent(
                        listOf(PickFile(Uri.parse("file:///x/$LONG"), LONG, 1L, 2048L, null)),
                        true, 6, {}, {}, {}, {}, orderMatters = true
                    )
                }
            }
        }
        compose.onAllNodesWithTag("tool-pick-row")[0].performClick()
        compose.waitForIdle()
        val note = compose.onAllNodesWithTag("tool-pick-order-note")[0].getUnclippedBoundsInRoot()
        val row = compose.onAllNodesWithTag("tool-pick-row")[0].getUnclippedBoundsInRoot()
        assertTrue(note.top >= row.bottom - 0.5.dp && note.right <= 360.dp)
    }
}
