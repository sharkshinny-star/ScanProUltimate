package com.example.scanpro.imaging.doc

import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.PointF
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
        /** Segments of the path being built (page coordinates), and its rectangles. */
        private val segments = ArrayList<FloatArray>()
        private val rects = ArrayList<FloatArray>()
        private var current = PointF(0f, 0f)
        private var start = PointF(0f, 0f)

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
        override fun moveTo(x: Float, y: Float) { current = PointF(x, y); start = current }
        override fun lineTo(x: Float, y: Float) {
            segments += floatArrayOf(current.x, current.y, x, y)
            current = PointF(x, y)
        }
        override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) { current = PointF(x3, y3) }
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
            for (r in rects) {
                val rect = shape.rect(r[0], r[1], r[2], r[3])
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
            segments += keepSegments
            rects += keepRects
            strokePath()
        }

        private fun reset() { segments.clear(); rects.clear() }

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
