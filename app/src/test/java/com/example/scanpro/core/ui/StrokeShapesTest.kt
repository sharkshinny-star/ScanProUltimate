package com.example.scanpro.core.ui

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F887: a finished pen stroke is put together once, not again for every movement of the pen after it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class StrokeShapesTest {
    private var traced = 0
    private val shapes = StrokeShapes()
    private fun shape(points: List<Float>, width: Float = 100f, height: Float = 200f) = shapes.of(points, width, height) {
        traced++
        moveTo(points[0] * width, points[1] * height)
        lineTo(points[2] * width, points[3] * height)
    }

    @Test fun aStrokeIsPutTogetherOnce() {
        val a = listOf(0f, 0f, 0.5f, 0.5f)
        val first = shape(a)
        assertSame(first, shape(a))
        assertEquals(1, traced)
        assertEquals(50f, first.getBounds().right, 0.01f)
        assertEquals(100f, first.getBounds().bottom, 0.01f)
    }

    /** Two strokes over the same points are two strokes; the list itself tells them apart, without comparing every point. */
    @Test fun aStrokeIsItsOwnListOfPoints() {
        val a = mutableListOf(0f, 0f, 0.5f, 0.5f)
        val b = mutableListOf(0f, 0f, 0.5f, 0.5f)
        assertNotSame(shape(a), shape(b))
        assertEquals(2, traced)
    }

    @Test fun anotherPageSizeMakesThemAgain() {
        val a = listOf(0f, 0f, 0.5f, 0.5f)
        shape(a)
        assertEquals(100f, shape(a, width = 200f).getBounds().right, 0.01f)
        assertEquals(2, traced)
    }
}
