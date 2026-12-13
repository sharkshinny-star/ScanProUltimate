package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * D2: the Tools panels get a hairline in a dark theme only, drawn by the three parts of a panel so that together they
 * read as one outlined card (no line where the parts meet, nothing clipped at the edges).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class ToolsPanelEdgeTest {
    private val width = 300f
    private val height = 120f
    private val radius = 72f
    private val stroke = 3f
    private val inset = stroke / 2f

    @Test fun aLightThemeDrawsNoEdge() {
        assertNull(panelEdgeColor(lightColorScheme()))
    }

    @Test fun aDarkThemeUsesTheCardsHairline() {
        val dark = darkColorScheme()
        assertEquals(dark.outlineVariant.copy(alpha = 0.6f), panelEdgeColor(dark))
    }

    @Test fun theTopDrawsItsTopAndSidesDownToTheJoin() {
        val b = panelEdgePath(PanelPart.TOP, width, height, radius, stroke).getBounds()
        assertEquals(inset, b.left, 0.5f)
        assertEquals(width - inset, b.right, 0.5f)
        assertEquals(inset, b.top, 0.5f)
        assertEquals("the sides run to the join with the next part", height, b.bottom, 0.5f)
    }

    @Test fun aMiddleRowDrawsOnlyItsSides() {
        val b = panelEdgePath(PanelPart.MIDDLE, width, height, radius, stroke).getBounds()
        assertEquals(inset, b.left, 0.5f)
        assertEquals(width - inset, b.right, 0.5f)
        assertEquals(0f, b.top, 0.5f)
        assertEquals(height, b.bottom, 0.5f)
    }

    @Test fun theFootDrawsItsBottomAndSidesUpToTheJoin() {
        val b = panelEdgePath(PanelPart.BOTTOM, width, height, radius, stroke).getBounds()
        assertEquals(inset, b.left, 0.5f)
        assertEquals(width - inset, b.right, 0.5f)
        assertEquals("the sides run to the join with the part above", 0f, b.top, 0.5f)
        assertEquals(height - inset, b.bottom, 0.5f)
    }
}
