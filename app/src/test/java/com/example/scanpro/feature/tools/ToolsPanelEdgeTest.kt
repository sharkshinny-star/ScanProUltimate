package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.scanpro.core.designsystem.paletteScheme
import com.example.scanpro.model.AccentPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F1049 (was D2's hairline): a panel is told from the page by its fill alone in every theme, and its parts join without corners between them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ToolsPanelEdgeTest {
    private fun ratio(a: Color, b: Color) = (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)

    @Test fun aCardStandsOffThePageInEveryTheme() {
        for (palette in AccentPalette.entries) for (dark in listOf(false, true)) {
            val s = paletteScheme(palette, dark)
            val seen = ratio(s.surfaceContainerLow, s.surface)
            assertTrue("$palette dark=$dark $seen", seen >= if (dark) 1.10f else 1.07f)
        }
    }

    @Test fun onlyTheTopAndTheFootHaveRoundCorners() {
        fun corners(part: PanelPart) = when (val o = panelShape(part).createOutline(Size(300f, 120f), LayoutDirection.Ltr, Density(3f))) {
            is Outline.Rounded -> o.roundRect.run { listOf(topLeftCornerRadius.x, topRightCornerRadius.x, bottomLeftCornerRadius.x, bottomRightCornerRadius.x) }
            else -> listOf(0f, 0f, 0f, 0f)
        }
        assertEquals(listOf(72f, 72f, 0f, 0f), corners(PanelPart.TOP))
        assertEquals(listOf(0f, 0f, 0f, 0f), corners(PanelPart.MIDDLE))
        assertEquals(listOf(0f, 0f, 72f, 72f), corners(PanelPart.BOTTOM))
    }
}
