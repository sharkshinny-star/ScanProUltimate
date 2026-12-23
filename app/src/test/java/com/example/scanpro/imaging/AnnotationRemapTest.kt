package com.example.scanpro.imaging

import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.rotatedClockwise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnotationRemapTest {
    private fun box(x: Float, y: Float, w: Float, h: Float) = PageAnnotation(type = AnnotationType.REDACT, x = x, y = y, width = w, height = h)
    private fun rect(l: Float, t: Float, r: Float, b: Float) =
        CropQuad(NormalizedPoint(l, t), NormalizedPoint(r, t), NormalizedPoint(r, b), NormalizedPoint(l, b))

    @Test
    fun boxFollowsItsContentWhenTheCropShrinks() {
        // Full page -> left half: a box at x 0.2..0.3 of the photo is at 0.4..0.6 of the new page.
        val moved = AnnotationRemap.remap(listOf(box(0.2f, 0.4f, 0.1f, 0.1f)), CropQuad.DEFAULT, rect(0f, 0f, 0.5f, 1f), 0, 0.75f)
        assertEquals(1, moved.size)
        assertEquals(0.4f, moved[0].x, 1e-3f)
        assertEquals(0.2f, moved[0].width, 1e-3f)
        assertEquals(0.4f, moved[0].y, 1e-3f)
        assertEquals(0.1f, moved[0].height, 1e-3f)
    }

    @Test
    fun boxWhoseContentIsCroppedAwayIsDropped() {
        val moved = AnnotationRemap.remap(listOf(box(0.7f, 0.4f, 0.1f, 0.1f).copy(type = AnnotationType.HIGHLIGHT)), CropQuad.DEFAULT, rect(0f, 0f, 0.5f, 1f), 0, 0.75f)
        assertTrue(moved.isEmpty())
    }

    @Test
    fun rotationIsUndoneAndRedone() {
        // Page turned a quarter turn: a box near the photo's top-left corner sits near the page's top-right.
        val photoBox = box(0.1f, 0.1f, 0.1f, 0.1f)
        val turned = photoBox.rotatedClockwise()
        val moved = AnnotationRemap.remap(listOf(turned), CropQuad.DEFAULT, rect(0f, 0f, 0.5f, 0.5f), 90, 1f)
        // In the new crop the photo box is at 0.2..0.4 both ways; turned clockwise that is x 0.6..0.8, y 0.2..0.4.
        assertEquals(0.6f, moved[0].x, 1e-3f)
        assertEquals(0.2f, moved[0].y, 1e-3f)
        assertEquals(0.2f, moved[0].width, 1e-3f)
        assertEquals(0.2f, moved[0].height, 1e-3f)
    }

    @Test
    fun perspectiveMappingRoundTrips() {
        val crop = CropQuad(NormalizedPoint(0.1f, 0.05f), NormalizedPoint(0.9f, 0.12f), NormalizedPoint(0.85f, 0.95f), NormalizedPoint(0.05f, 0.9f))
        val mapping = CropMapping(crop, 0.75f)
        val (x, y) = mapping.toSource(0.3f, 0.7f)!!
        val (u, v) = mapping.fromSource(x, y)!!
        assertEquals(0.3f, u, 1e-4f)
        assertEquals(0.7f, v, 1e-4f)
        assertEquals(0.1f, mapping.toSource(0f, 0f)!!.first, 1e-5f)
        assertEquals(0.95f, mapping.toSource(1f, 1f)!!.second, 1e-5f)
    }

    @Test
    fun curvedMappingRoundTrips() {
        val crop = rect(0.1f, 0.1f, 0.9f, 0.9f).copy(topBow = NormalizedPoint(0f, -0.06f), bottomBow = NormalizedPoint(0f, 0.04f))
        val mapping = CropMapping(crop, 0.75f)
        // The top edge's middle bulges up to y = 0.04.
        assertEquals(0.04f, mapping.toSource(0.5f, 0f)!!.second, 2e-3f)
        for ((u, v) in listOf(0.2f to 0.3f, 0.5f to 0.5f, 0.85f to 0.9f)) {
            val (x, y) = mapping.toSource(u, v)!!
            val back = mapping.fromSource(x, y)!!
            assertEquals(u, back.first, 1e-3f)
            assertEquals(v, back.second, 1e-3f)
        }
    }

    @Test
    fun curvedSidesRoundTrip() {
        val crop = rect(0.1f, 0.1f, 0.9f, 0.9f).copy(leftBow = NormalizedPoint(-0.05f, 0f), rightBow = NormalizedPoint(0.03f, 0f))
        val mapping = CropMapping(crop, 1.33f)
        assertEquals(0.05f, mapping.toSource(0f, 0.5f)!!.first, 2e-3f)
        for ((u, v) in listOf(0.1f to 0.5f, 0.5f to 0.2f, 0.9f to 0.8f)) {
            val (x, y) = mapping.toSource(u, v)!!
            val back = mapping.fromSource(x, y)!!
            assertEquals(u, back.first, 1e-3f)
            assertEquals(v, back.second, 1e-3f)
        }
    }

    @Test
    fun quarterTurnMovesTheBoxAndTurnsItsContent() {
        val text = PageAnnotation(type = AnnotationType.TEXT, x = 0.1f, y = 0.2f, width = 0.6f, height = 0.1f, rotationDegrees = -28f, text = "DRAFT")
        val turned = text.rotatedClockwise()
        // A box near the top-left, wide: after a clockwise turn it stands near the top-right, tall.
        assertEquals(0.7f, turned.x, 1e-4f)
        assertEquals(0.1f, turned.y, 1e-4f)
        assertEquals(0.1f, turned.width, 1e-4f)
        assertEquals(0.6f, turned.height, 1e-4f)
        // The text turns with the page: -28° on the upright page is 62° once the page lies on its side.
        assertEquals(62f, turned.rotationDegrees, 1e-4f)
        // Four quarter turns bring everything back.
        val around = turned.rotatedClockwise().rotatedClockwise().rotatedClockwise()
        assertEquals(text.x, around.x, 1e-4f)
        assertEquals(text.y, around.y, 1e-4f)
        assertEquals(text.width, around.width, 1e-4f)
        assertEquals(text.height, around.height, 1e-4f)
        assertEquals(332f, around.rotationDegrees, 1e-3f)
    }

    @Test
    fun unchangedCropKeepsAnnotationsAsTheyAre() {
        val items = listOf(box(0.1f, 0.2f, 0.3f, 0.1f))
        assertEquals(items, AnnotationRemap.remap(items, CropQuad.DEFAULT, CropQuad.DEFAULT, 0, 1f))
    }

    // When the curved refinement does not converge a box used to stay where it was, over the wrong content (a redaction
    // then no longer hid what it had). It now moves to the straight-crop estimate, and a redaction also grows a little.
    private val approximately: (CropMapping, Float, Float) -> CropMapping.Placement? =
        { _, x, y -> CropMapping.Placement(x, y, approximate = true) }

    @Test
    fun aRedactionPlacedOnlyApproximatelyMovesAndGrowsByAMargin() {
        val moved = AnnotationRemap.remap(listOf(box(0.2f, 0.4f, 0.1f, 0.1f)), CropQuad.DEFAULT, rect(0f, 0f, 0.9f, 1f), 0, 0.75f, approximately)
        assertEquals(1, moved.size)
        assertEquals(0.18f, moved[0].x, 1e-4f)
        assertEquals(0.14f, moved[0].width, 1e-4f)
        assertEquals(0.38f, moved[0].y, 1e-4f)
        assertEquals(0.14f, moved[0].height, 1e-4f)
    }

    @Test
    fun otherMarkUpPlacedApproximatelyMovesButIsNotGrown() {
        val highlight = box(0.2f, 0.4f, 0.1f, 0.1f).copy(type = AnnotationType.HIGHLIGHT)
        val moved = AnnotationRemap.remap(listOf(highlight), CropQuad.DEFAULT, rect(0f, 0f, 0.9f, 1f), 0, 0.75f, approximately)
        assertEquals(0.2f, moved[0].x, 1e-4f)
        assertEquals(0.1f, moved[0].width, 1e-4f)
    }

    @Test
    fun anApproximatelyPlacedBoxOutsideTheNewPageIsDroppedNotKept() {
        val moved = AnnotationRemap.remap(listOf(box(1.4f, 0.4f, 0.1f, 0.1f).copy(type = AnnotationType.HIGHLIGHT)), CropQuad.DEFAULT, rect(0f, 0f, 0.5f, 1f), 0, 0.75f, approximately)
        assertTrue(moved.isEmpty())
    }

    @Test
    fun placeIsExactAndNotApproximateWhenTheMappingConverges() {
        val mapping = CropMapping(rect(0.1f, 0.1f, 0.9f, 0.8f), 0.75f)
        val (x, y) = mapping.toSource(0.3f, 0.6f)!!
        val placed = mapping.place(x, y)!!
        assertEquals(0.3f, placed.u, 1e-3f)
        assertEquals(0.6f, placed.v, 1e-3f)
        assertEquals(false, placed.approximate)
    }

    @Test
    fun aRedactionCutByATighterCropStillCoversAllOfItWhenTheCropIsWidenedAgain() {
        val tight = rect(0f, 0f, 0.5f, 1f)
        val hidden = listOf(box(0.4f, 0.4f, 0.3f, 0.1f), box(0.7f, 0.4f, 0.1f, 0.1f))
        val there = AnnotationRemap.remap(hidden, CropQuad.DEFAULT, tight, 0, 0.75f)
        val back = AnnotationRemap.remap(there, tight, CropQuad.DEFAULT, 0, 0.75f)
        assertEquals(2, back.size)
        hidden.zip(back).forEach { (was, now) ->
            assertEquals(was.x, now.x, 1e-3f); assertEquals(was.y, now.y, 1e-3f)
            assertEquals(was.width, now.width, 1e-3f); assertEquals(was.height, now.height, 1e-3f)
        }
    }

    /** Where the strokes run and how thick, in photo pixels of a photo 750 x 1000, for a page turned by [rotation]. */
    private fun photoStroke(item: PageAnnotation, crop: CropQuad, rotation: Int): List<Pair<Pair<Float, Float>, Float>> {
        val mapping = CropMapping(crop, 0.75f)
        val pageAspect = if (rotation % 180 == 0) mapping.pageAspect else 1f / mapping.pageAspect
        fun source(x: Float, y: Float): Pair<Float, Float> {
            var p = x to y
            repeat(rotation / 90) { p = p.second to (1f - p.first) }
            return mapping.toSource(p.first, p.second)!!.let { it.first * 750f to it.second * 1000f }
        }
        return item.strokes.flatten().map { p ->
            val x = item.x + p.x * item.width; val y = item.y + p.y * item.height
            val at = source(x, y)
            // The thinnest reach of the brush, over all directions.
            at to (0 until 16).minOf { i ->
                val angle = Math.PI * i / 16
                val rim = source(x + item.brushSize / 2 * Math.cos(angle).toFloat(), y + item.brushSize / 2 * pageAspect * Math.sin(angle).toFloat())
                kotlin.math.hypot(rim.first - at.first, rim.second - at.second)
            }
        }
    }

    @Test
    fun eraserStrokesStayOverTheirContentAndAreNeverThinnerWhenTheCropChanges() {
        val line = listOf(listOf(NormalizedPoint(0.1f, 0.3f), NormalizedPoint(0.45f, 0.32f), NormalizedPoint(0.8f, 0.3f)))
        val erased = com.example.scanpro.data.eraserAnnotation(line, 0.05f)!!
        val leaning = CropQuad(NormalizedPoint(0.05f, 0.1f), NormalizedPoint(0.62f, 0.05f), NormalizedPoint(0.6f, 0.7f), NormalizedPoint(0f, 0.8f))
        for (rotation in listOf(0, 90, 180, 270)) for (crop in listOf(rect(0f, 0f, 0.5f, 0.5f), rect(0.2f, 0.25f, 0.6f, 0.9f), leaning)) {
            val before = photoStroke(erased, CropQuad.DEFAULT, rotation)
            val tight = AnnotationRemap.remap(listOf(erased), CropQuad.DEFAULT, crop, rotation, 0.75f).single()
            val back = AnnotationRemap.remap(listOf(tight), crop, CropQuad.DEFAULT, rotation, 0.75f).single()
            for ((item, on) in listOf(tight to crop, back to CropQuad.DEFAULT)) photoStroke(item, on, rotation).zip(before).forEach { (now, was) ->
                assertEquals("turned $rotation, x", was.first.first, now.first.first, 1f)
                assertEquals("turned $rotation, y", was.first.second, now.first.second, 1f)
                assertTrue("turned $rotation: ${now.second} px where it was ${was.second}", now.second >= was.second * 0.99f)
            }
            assertTrue(tight.strokes.flatten().all { it.x in 0f..1f && it.y in 0f..1f })
        }
    }

    @Test
    fun aWideBrushSurvivesBeingSaved() {
        val erased = com.example.scanpro.data.eraserAnnotation(listOf(listOf(NormalizedPoint(0.2f, 0.2f))), 0.2f)!!
        val tight = AnnotationRemap.remap(listOf(erased), CropQuad.DEFAULT, rect(0f, 0f, 0.4f, 0.4f), 0, 0.75f).single()
        assertEquals(0.5f, tight.brushSize, 1e-2f)
        val json = com.example.scanpro.data.JsonCodec.encodeAnnotations(listOf(tight))
        assertEquals(tight.brushSize, com.example.scanpro.data.JsonCodec.decodeAnnotations(json).single().brushSize, 1e-4f)
    }

    @Test
    fun theBrushIsMeasuredOnThePageInItsRealShape() {
        // Seen at an angle, so the page is taller than the lengths of its sides say.
        val tilted = CropQuad(NormalizedPoint(0.3f, 0.2f), NormalizedPoint(0.7f, 0.2f), NormalizedPoint(0.85f, 0.7f), NormalizedPoint(0.15f, 0.7f))
        val asSeen = CropMapping(tilted.copy(asSeen = true), 0.75f).pageAspect; val real = CropMapping(tilted, 0.75f).pageAspect
        assertTrue("$real is narrower than $asSeen", real < asSeen * 0.95f)
        // Along the page's width the brush is a share of the width in either shape.
        val erased = com.example.scanpro.data.eraserAnnotation(listOf(listOf(NormalizedPoint(0.5f, 0.5f))), 0.05f)!!
        val before = photoStroke(erased, tilted.copy(asSeen = true), 0).single()
        val after = photoStroke(AnnotationRemap.remap(listOf(erased), tilted.copy(asSeen = true), tilted, 0, 0.75f).single(), tilted, 0).single()
        assertEquals(before.first.first, after.first.first, 1f); assertEquals(before.first.second, after.first.second, 1f)
        assertTrue("${after.second} px where it was ${before.second}", after.second >= before.second * 0.99f)
    }
}
