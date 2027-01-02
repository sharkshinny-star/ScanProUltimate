package com.example.scanpro.imaging.doc

import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.PointF
import com.example.scanpro.imaging.PageInk
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.hypot

/**
 * The things on a page that are not text (plan §2, step 4), from one light pass over its drawing: images, lines and thin
 * boxes ([FixedItem.Rule]: table grids, underlines), filled boxes, and the page's annotations (links with their
 * addresses, form fields, the rest). Display points from the shown page's top-left.
 */
internal object FixedItemScanner {
    /** A box this thin (points) is a rule, not a fill. */
    private const val RULE_THICKNESS = 2.5f

    /** [withImageData] reads each image's file (JPEG as stored, anything else as PNG) for writers that embed it. */
    fun scan(doc: PDDocument, pageIndex: Int, withImageData: Boolean = false): List<FixedItem> {
        val page = doc.getPage(pageIndex)
        val out = ArrayList<FixedItem>()
        val shape = Shape(page)
        runCatching { Engine(page, shape, withImageData, out).run() }
        runCatching {
            for (annotation in page.annotations) {
                val r = annotation.rectangle ?: continue
                val rect = shape.rect(r.lowerLeftX, r.lowerLeftY, r.upperRightX, r.upperRightY)
                out += when (annotation) {
                    is PDAnnotationLink -> FixedItem.Link(rect, (annotation.action as? PDActionURI)?.uri)
                    is PDAnnotationWidget -> FixedItem.Widget(rect, annotation.cosObject.getString(COSName.T))
                    else -> FixedItem.Annot(rect, annotation.subtype.orEmpty())
                }
            }
        }
        return out
    }

    /** Page coordinates to display points, as [com.example.scanpro.imaging.PdfTextEditor] turns them. */
    private class Shape(page: PDPage) {
        val box = page.cropBox
        val rotation = ((page.rotation % 360) + 360) % 360
        val area = box.width * box.height

        fun point(x: Float, y: Float): Pair<Float, Float> {
            val rx = x - box.lowerLeftX
            val ry = y - box.lowerLeftY
            return when (rotation) {
                90 -> ry to rx
                180 -> (box.width - rx) to ry
                270 -> (box.height - ry) to (box.width - rx)
                else -> rx to (box.height - ry)
            }
        }

        fun rect(x0: Float, y0: Float, x1: Float, y1: Float): DocRect {
            val (ax, ay) = point(x0, y0)
            val (bx, by) = point(x1, y1)
            return DocRect(minOf(ax, bx), minOf(ay, by), maxOf(ax, bx), maxOf(ay, by))
        }
    }

    private class Engine(page: PDPage, val shape: Shape, val withData: Boolean, val out: MutableList<FixedItem>) : PDFGraphicsStreamEngine(page) {
        init { PageInk.listen(this) }

        /** Segments of the path being built (page coordinates), and its rectangles. */
        private val segments = ArrayList<FloatArray>()
        private val rects = ArrayList<FloatArray>()
        private var current = PointF(0f, 0f)
        private var start = PointF(0f, 0f)
        /** The ends and control points of the path's curves: a filled one as small as a bullet is a [FixedItem.Dot]. */
        private val curves = ArrayList<PointF>()
        /** The corners of each piece of the path that is made of straight lines only, in the order drawn; null for one with a curve. */
        private val pieces = ArrayList<MutableList<PointF>?>()

        fun run() = processPage(page)

        override fun appendRectangle(p0: PointF, p1: PointF, p2: PointF, p3: PointF) {
            rects += floatArrayOf(minOf(p0.x, p1.x, p2.x, p3.x), minOf(p0.y, p1.y, p2.y, p3.y), maxOf(p0.x, p1.x, p2.x, p3.x), maxOf(p0.y, p1.y, p2.y, p3.y))
            current = PointF(p0.x, p0.y)
            start = current
        }

        override fun drawImage(pdImage: PDImage) {
            val m = graphicsState.currentTransformationMatrix
            val corners = listOf(0f to 0f, 1f to 0f, 0f to 1f, 1f to 1f).map { (u, v) ->
                shape.point(m.scaleX * u + m.shearX * v + m.translateX, m.shearY * u + m.scaleY * v + m.translateY)
            }
            val rect = DocRect(corners.minOf { it.first }, corners.minOf { it.second }, corners.maxOf { it.first }, corners.maxOf { it.second })
            if (rect.width < 2f || rect.height < 2f) return
            var data: ByteArray? = null
            var mime: String? = null
            if (withData && pdImage is PDImageXObject) {
                runCatching {
                    if (pdImage.suffix == "jpg" && pdImage.colorSpace?.numberOfComponents != 4) {
                        data = pdImage.stream.createInputStream(listOf(COSName.DCT_DECODE.name)).use { it.readBytes() }
                        mime = "image/jpeg"
                    } else {
                        val bitmap = pdImage.image
                        data = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                        mime = "image/png"
                    }
                }
                if (data?.isEmpty() == true) { data = null; mime = null }
            }
            out += FixedItem.Image(rect, data, mime, pdImage.width, pdImage.height)
        }

        override fun clip(windingRule: Path.FillType) = Unit
        override fun moveTo(x: Float, y: Float) { current = PointF(x, y); start = current; pieces += mutableListOf(current) }
        override fun lineTo(x: Float, y: Float) {
            pieces.lastOrNull()?.add(PointF(x, y))
            segments += floatArrayOf(current.x, current.y, x, y)
            current = PointF(x, y)
        }
        override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
            if (pieces.isNotEmpty()) pieces[pieces.lastIndex] = null
            curves += current; curves += PointF(x1, y1); curves += PointF(x2, y2); curves += PointF(x3, y3)
            current = PointF(x3, y3)
        }
        override fun getCurrentPoint(): PointF = current
        override fun closePath() {
            if (current.x != start.x || current.y != start.y) segments += floatArrayOf(current.x, current.y, start.x, start.y)
            current = start
        }
        override fun endPath() = reset()
        override fun shadingFill(shadingName: COSName?) = Unit

        override fun strokePath() {
            val width = strokeWidth()
            val colour = runCatching { graphicsState.strokingColor.toRGB() and 0xFFFFFF }.getOrDefault(0)
            if (colour != 0xFFFFFF) {
                if (curves.isNotEmpty() && rects.isEmpty()) {
                    val rect = shape.rect(curves.minOf { it.x }, curves.minOf { it.y }, curves.maxOf { it.x }, curves.maxOf { it.y })
                    if (isDot(rect)) out += FixedItem.Dot(rect)
                }
                for (s in segments) addLine(s[0], s[1], s[2], s[3], width, colour)
                for (r in rects) {
                    addLine(r[0], r[1], r[2], r[1], width, colour); addLine(r[0], r[3], r[2], r[3], width, colour)
                    addLine(r[0], r[1], r[0], r[3], width, colour); addLine(r[2], r[1], r[2], r[3], width, colour)
                }
            }
            reset()
        }

        override fun fillPath(windingRule: Path.FillType) {
            val colour = runCatching { graphicsState.nonStrokingColor.toRGB() and 0xFFFFFF }.getOrDefault(0)
            if (curves.isNotEmpty() && rects.isEmpty() && colour != 0xFFFFFF) {
                val rect = shape.rect(curves.minOf { it.x }, curves.minOf { it.y }, curves.maxOf { it.x }, curves.maxOf { it.y })
                if (isDot(rect)) out += FixedItem.Dot(rect)
            }
            for (r in rects + pieces.mapNotNull { it?.let(::boxOf) }) {
                val rect = shape.rect(r[0], r[1], r[2], r[3])
                if (colour != 0xFFFFFF && isDot(rect)) out += FixedItem.Dot(rect)
                when {
                    minOf(rect.width, rect.height) <= RULE_THICKNESS && maxOf(rect.width, rect.height) > 4f ->
                        if (colour != 0xFFFFFF) out += FixedItem.Rule(rect, colour)
                    colour != 0xFFFFFF && rect.width * rect.height < shape.area * 0.9f -> out += FixedItem.Fill(rect, colour)
                }
            }
            reset()
        }

        override fun fillAndStrokePath(windingRule: Path.FillType) {
            val keepSegments = ArrayList(segments)
            val keepRects = ArrayList(rects)
            fillPath(windingRule)
            // (The pieces are not needed again: their lines are.)
            segments += keepSegments
            rects += keepRects
            strokePath()
        }

        private fun reset() { segments.clear(); rects.clear(); curves.clear(); pieces.clear() }

        /**
         * The box [corners] go round, when they are those of a level one: Windows' own "Print to PDF" draws every line of a table as four
         * lines round a thin box, not as a rectangle, and its tables had no lines for the editor (F1080).
         */
        private fun boxOf(corners: List<PointF>): FloatArray? {
            val c = if (corners.size == 5 && corners[0].let { abs(it.x - corners[4].x) < 0.01f && abs(it.y - corners[4].y) < 0.01f }) corners.dropLast(1) else corners
            if (c.size != 4) return null
            fun level(a: PointF, b: PointF) = abs(a.y - b.y) < 0.05f
            fun upright(a: PointF, b: PointF) = abs(a.x - b.x) < 0.05f
            val box = level(c[0], c[1]) && upright(c[1], c[2]) && level(c[2], c[3]) && upright(c[3], c[0]) || upright(c[0], c[1]) && level(c[1], c[2]) && upright(c[2], c[3]) && level(c[3], c[0])
            return if (box) floatArrayOf(c.minOf { it.x }, c.minOf { it.y }, c.maxOf { it.x }, c.maxOf { it.y }) else null
        }

        /** As wide as high, and between a pixel and the largest bullet. */
        private fun isDot(r: DocRect) = r.width in 1f..9f && r.height in 1f..9f && maxOf(r.width, r.height) <= 1.5f * minOf(r.width, r.height)

        private fun strokeWidth(): Float {
            val m = graphicsState.currentTransformationMatrix
            val scale = hypot(m.scaleX, m.shearY).takeIf { it > 0f } ?: 1f
            return (graphicsState.lineWidth * scale).coerceIn(0.25f, 6f)
        }

        /** An upright or level segment as a rule (slanted ones and dots are not). */
        private fun addLine(x0: Float, y0: Float, x1: Float, y1: Float, width: Float, colour: Int) {
            val level = abs(y1 - y0) < 0.5f
            val upright = abs(x1 - x0) < 0.5f
            if (!level && !upright) return
            if (hypot(x1 - x0, y1 - y0) < 3f) return
            val half = width / 2f
            val rect = if (level) shape.rect(minOf(x0, x1), y0 - half, maxOf(x0, x1), y0 + half)
            else shape.rect(x0 - half, minOf(y0, y1), x0 + half, maxOf(y0, y1))
            out += FixedItem.Rule(rect, colour)
        }
    }
}
