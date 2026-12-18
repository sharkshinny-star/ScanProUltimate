package com.example.scanpro.model

/**
 * Where a signature goes on its page, as fractions of the page (the box the stamp is fitted into), turned
 * [rotationDegrees] clockwise about the box's centre the way the page renderer turns mark-up.
 */
data class SignaturePlacement(val x: Float, val y: Float, val width: Float, val height: Float, val rotationDegrees: Float = 0f)

/**
 * Where typed text goes on its page (S3): its box as fractions of the page and its ARGB colour. The box is exactly
 * the one shown while placing, and the page renderer lays the text out in it the same way.
 */
data class TextPlacement(val x: Float, val y: Float, val width: Float, val height: Float, val color: Int = PageAnnotation.DEFAULT_TEXT_COLOR)
