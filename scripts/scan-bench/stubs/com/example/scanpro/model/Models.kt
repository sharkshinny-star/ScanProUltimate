package com.example.scanpro.model

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
data class NormalizedPoint(val x: Float, val y: Float)
data class CropQuad(val topLeft: NormalizedPoint = NormalizedPoint(0f, 0f), val topRight: NormalizedPoint = NormalizedPoint(1f, 0f),
    val bottomRight: NormalizedPoint = NormalizedPoint(1f, 1f), val bottomLeft: NormalizedPoint = NormalizedPoint(0f, 1f)) {
    fun straightened() = this
    fun isIdentity(epsilon: Float = 0.002f) = this == DEFAULT
    fun alignTo(target: CropQuad): CropQuad {
        fun dist(a: CropQuad, b: CropQuad): Float {
            fun d(p: NormalizedPoint, q: NormalizedPoint) = kotlin.math.hypot(p.x - q.x, p.y - q.y)
            return d(a.topLeft, b.topLeft) + d(a.topRight, b.topRight) + d(a.bottomRight, b.bottomRight) + d(a.bottomLeft, b.bottomLeft)
        }
        val rotations = listOf(
            this,
            CropQuad(topRight, bottomRight, bottomLeft, topLeft),
            CropQuad(bottomRight, bottomLeft, topLeft, topRight),
            CropQuad(bottomLeft, topLeft, topRight, bottomRight),
        )
        return rotations.minByOrNull { dist(it, target) } ?: this
    }
    companion object { val DEFAULT = CropQuad() } }

enum class PageFilter { ORIGINAL, AUTO, COLOR, GRAY, BW, WHITEBOARD }

enum class ScanMode { DOCUMENT, RECEIPT, WHITEBOARD, ID_CARD, BOOK, TEXT }

enum class PenInk { NONE, BLUE, RED, BOTH }

data class PageAdjustments(
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val removeShadows: Boolean = false,
    val removeFingers: Boolean = false,
    val enhance: Boolean = true,
    val penInk: PenInk = PenInk.NONE
) {
    fun normalized() = copy(
        brightness = brightness.coerceIn(-1f, 1f),
        contrast = contrast.coerceIn(0.6f, 1.6f),
        saturation = saturation.coerceIn(0f, 2f)
    )
    fun isTonallyNeutral(epsilon: Float = 0.001f): Boolean =
        kotlin.math.abs(brightness) < epsilon &&
            kotlin.math.abs(contrast - 1f) < epsilon &&
            kotlin.math.abs(saturation - 1f) < epsilon
    fun isNeutral(epsilon: Float = 0.001f): Boolean = isTonallyNeutral(epsilon) && !removeShadows && !removeFingers && penInk == PenInk.NONE
    companion object { val DEFAULT = PageAdjustments() }
}
