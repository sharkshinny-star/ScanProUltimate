package com.example.scanpro.core.ui

import androidx.compose.ui.graphics.Path
import java.util.IdentityHashMap

/**
 * The shapes of finished pen strokes, kept from one frame to the next (F887). Every stroke on a page used to be put together
 * again for each movement of the pen, so the pen fell further behind the more there was on the page. A stroke is told by its
 * list of points itself, which never changes once the stroke is made; the stroke still under the pen does not belong here.
 */
internal class StrokeShapes {
    private val shapes = IdentityHashMap<List<*>, Path>()
    private var width = Float.NaN
    private var height = Float.NaN

    /** The shape of the stroke with these [points] on an area of [width] x [height], made by [trace] the first time. */
    fun of(points: List<*>, width: Float, height: Float, trace: Path.() -> Unit): Path {
        if (width != this.width || height != this.height) {
            shapes.clear()
            this.width = width
            this.height = height
        }
        return shapes.getOrPut(points) { Path().apply(trace) }
    }
}
