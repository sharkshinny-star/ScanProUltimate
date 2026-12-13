package com.example.scanpro.navigation

import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import com.example.scanpro.feature.tools.PdfToolsScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R61: the Scan button stands [ScanButtonRaise] above the bar, outside the bar's measured height, so a snackbar placed
 * right above the bar was overlapped by the button and its shadow. The real Tools screen shows a message here; the
 * snackbar host's outer node (with M3's 12 dp margin) must end at or above the top of the Scan button.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SnackbarClearsScanButtonLayoutTest {
    @get:Rule val rule = createComposeRule()

    private fun check() {
        val state = SnackbarHostState()
        rule.setContent {
            LaunchedEffect(Unit) { state.showSnackbar("Saved to Downloads") }
            PdfToolsScreen(
                recentPdfs = emptyList(),
                bottomBar = { ScanProBottomBar(ScanProDestinations.TOOLS, {}, {}) },
                snackbarHostState = state
            )
        }
        rule.waitForIdle()
        rule.onNodeWithText("Saved to Downloads").assertExists()
        val scan = rule.onNodeWithContentDescription("Scan").fetchSemanticsNode().boundsInRoot
        val screen = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
        val text = rule.onNodeWithText("Saved to Downloads").fetchSemanticsNode().boundsInRoot
        val around: List<Rect> = rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes()
            .map { it.boundsInRoot }
            .filter { it.left <= text.left && it.right >= text.right && it.top <= text.top && it.bottom >= text.bottom && it.height < 200f }
        val margin = with(androidx.compose.ui.unit.Density(rule.density.density)) { 12.dp.toPx() }
        val snackbarBottom = around.maxOf { it.bottom } + margin
        assertTrue("snackbar bottom $snackbarBottom must be at or above the Scan button top ${scan.top}", snackbarBottom <= scan.top + 0.5f)
        assertTrue("snackbar must stay inside the screen width", around.all { it.left >= 0f && it.right <= screen + 0.5f })
    }

    @Test @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
    fun snackbarClearsScanButtonAtNormalFont() = check()

    @Test @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi", fontScale = 2.0f)
    fun snackbarClearsScanButtonAtDoubleFont() = check()
}
