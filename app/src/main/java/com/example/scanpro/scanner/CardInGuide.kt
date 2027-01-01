package com.example.scanpro.scanner

import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.ScanMode
import java.io.File
import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.Mat

/**
 * Looks for an ID card again in the part of the photo round the guide (F1008). In the whole photo a pale card on a pale desk
 * loses to the desk's own edge or to a sheet under the card; cut down to the guide, the card is the largest thing there.
 */
internal object CardInGuide {
    /** How much of the guide's size is added on every side, so a card that reaches over the border is whole. */
    private const val ROOM = 0.12f
    private const val LOOK_SIZE = 1024

    /** The card in [photo] near [guide], in the photo's own coordinates, or null. */
    fun find(photo: File, guide: CropQuad): CropQuad? {
        val area = area(guide)
        val part = ImageProcessor.cropSourceToBitmap(photo, area, LOOK_SIZE)
        val found = try {
            tinted(part)?.let { toPhoto(area, it) }?.takeIf { IdCardOutline.fits(guide, it) } ?: listOf(ScanMode.ID_CARD, ScanMode.DOCUMENT).firstNotNullOfOrNull { mode ->
                DocumentEdgeDetector.detect(part, mode = mode).quad?.let { toPhoto(area, it) }?.takeIf { IdCardOutline.fits(guide, it) }
            }
        } finally {
            part.recycle()
        }
        return found
    }

    /** The card told from the desk by its colour, in 0..1 of [part]. */
    private fun tinted(part: Bitmap): CropQuad? {
        val rgba = Mat()
        return try {
            Utils.bitmapToMat(part, rgba)
            CardTint.find(rgba)?.let { found -> clockwise(found.map { NormalizedPoint((it.x / rgba.cols()).toFloat(), (it.y / rgba.rows()).toFloat()) }) }
        } finally {
            rgba.release()
        }
    }

    /** Four corners in any order, as an outline from the top left one round. */
    internal fun clockwise(corners: List<NormalizedPoint>): CropQuad {
        val x = corners.sumOf { it.x.toDouble() } / 4; val y = corners.sumOf { it.y.toDouble() } / 4
        val round = corners.sortedBy { kotlin.math.atan2(it.y - y, it.x - x) }
        val first = round.indices.minBy { round[it].x + round[it].y }
        return CropQuad(round[first], round[(first + 1) % 4], round[(first + 2) % 4], round[(first + 3) % 4])
    }

    /** [guide] with [ROOM] round it, within the photo. */
    internal fun area(guide: CropQuad): CropQuad {
        val w = (guide.topRight.x - guide.topLeft.x) * ROOM
        val h = (guide.bottomLeft.y - guide.topLeft.y) * ROOM
        val l = (guide.topLeft.x - w).coerceIn(0f, 1f); val r = (guide.topRight.x + w).coerceIn(0f, 1f)
        val t = (guide.topLeft.y - h).coerceIn(0f, 1f); val b = (guide.bottomLeft.y + h).coerceIn(0f, 1f)
        return CropQuad(NormalizedPoint(l, t), NormalizedPoint(r, t), NormalizedPoint(r, b), NormalizedPoint(l, b))
    }

    /** [found], an outline inside the upright rectangle [area], as an outline in the whole photo. */
    internal fun toPhoto(area: CropQuad, found: CropQuad): CropQuad {
        val w = area.topRight.x - area.topLeft.x
        val h = area.bottomLeft.y - area.topLeft.y
        fun at(p: NormalizedPoint) = NormalizedPoint(area.topLeft.x + p.x * w, area.topLeft.y + p.y * h)
        return CropQuad(at(found.topLeft), at(found.topRight), at(found.bottomRight), at(found.bottomLeft))
    }
}
