package com.example.scanpro.scanner

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assert
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.ui.PermissionPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * first-run-permissions-4: the camera permission panel's title is a heading for TalkBack, and at normal and double
 * text size every button keeps a touch target at least 48 dp tall and can be scrolled fully into a 360 x 640 dp window.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
class PermissionPanelLayoutTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    private fun render(fontScale: Float, askable: Boolean, fallback: Boolean) {
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    PermissionPanel(askable = askable, onRequest = {}, onFallback = if (fallback) ({}) else null, onClose = {})
                }
            }
        }
        compose.waitForIdle()
    }

    private fun check(fontScale: Float, askable: Boolean, fallback: Boolean) {
        render(fontScale, askable, fallback)
        val label = "font $fontScale askable $askable fallback $fallback"
        val headings = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).fetchSemanticsNodes()
        assertEquals("$label: one heading", 1, headings.size)
        compose.onNodeWithText(app.getString(R.string.scan_permission_title)).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))

        val buttons = buildList {
            add(R.string.scan_permission_allow)
            add(R.string.scan_permission_open_settings)
            if (fallback) add(R.string.scan_permission_use_compat)
            add(R.string.common_cancel)
        }.map { app.getString(it) }
        val clickables = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertEquals("$label: clickables", buttons.size, clickables.size)

        val d = compose.density.density
        val window = compose.onRoot().fetchSemanticsNode().boundsInRoot
        buttons.forEach { text ->
            val node = compose.onNodeWithText(text).performScrollTo()
            compose.waitForIdle()
            val b = node.fetchSemanticsNode().boundsInRoot
            val touch = node.fetchSemanticsNode().touchBoundsInRoot
            assertTrue("$label: '$text' touch target is ${touch.height / d} dp tall", touch.height / d >= 47.5f)
            assertTrue("$label: '$text' $b lies within window $window",
                b.top >= window.top - 0.5f && b.bottom <= window.bottom + 0.5f && b.left >= window.left - 0.5f && b.right <= window.right + 0.5f)
        }
        assertEquals("$label: each label once", buttons.size, buttons.sumOf { compose.onAllNodesWithText(it).fetchSemanticsNodes().size })
    }

    @Test fun askableWithFallbackAtNormalText() = check(1f, askable = true, fallback = true)
    @Test fun askableWithFallbackAtDoubleText() = check(2f, askable = true, fallback = true)
    @Test fun askableNoFallbackAtDoubleText() = check(2f, askable = true, fallback = false)
    @Test fun refusedWithFallbackAtNormalText() = check(1f, askable = false, fallback = true)
    @Test fun refusedWithFallbackAtDoubleText() = check(2f, askable = false, fallback = true)
    @Test fun refusedNoFallbackAtNormalText() = check(1f, askable = false, fallback = false)
}
