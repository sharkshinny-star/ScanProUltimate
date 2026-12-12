package com.example.scanpro.scanner.ui

import com.example.scanpro.scanner.DocumentDetection
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.example.scanpro.core.designsystem.bookHalfLetters
import com.example.scanpro.model.CropQuad
import com.example.scanpro.scanner.normalisedToFitCenter
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.imaging.Homography

/**
 * Book mode, two pages (R29): where the spread will be split. With a page outline from the edge detector, a dashed line
 * runs down the middle of that outline; without one (detection off, or nothing found yet) a fixed spread-shaped frame
 * shows where to put the book. Either way the two halves carry large translucent letters, A on the page saved first
 * ([bookHalfLetters]), so swapping the order visibly swaps the letters.
 *
 * [splitAt] is where the line goes as a share of the straightened spread's width (0.5 the middle): the camera passes
 * the cut predicted from the spreads taken so far ([com.example.scanpro.scanner.BookGutter.previewFraction]), since the
 * cut itself is made at the gutter found in the photo (S6). Read while drawing, so a new value only redraws.
 */
@Composable
internal fun BookSplitGuide(detection: () -> DocumentDetection?, quad: () -> CropQuad?, accent: Color, leftFirst: Boolean, mirrored: Boolean = false, splitAt: () -> Float = { 0.5f }) {
    val measurer = rememberTextMeasurer()
    val letterStyle = MaterialTheme.typography.displayLarge.copy(fontSize = 72.sp, lineHeight = 72.sp, fontWeight = FontWeight.Black, color = Color.White.copy(alpha = 0.5f))
    val (leftLetter, rightLetter) = bookHalfLetters(leftFirst)
    Canvas(Modifier.fillMaxSize()) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(18f, 12f))
        val outline = quad()
        // Read while drawing, like the outline, so a new detection result does not recompose the camera screen.
        val detection = detection()
        val at = splitAt().takeIf { it.isFinite() }?.coerceIn(0.4f, 0.6f) ?: 0.5f
        val leftCentre: Offset
        val rightCentre: Offset
        if (detection != null && outline != null) {
            val frameWidth = detection.frameWidth.toFloat().coerceAtLeast(1f)
            val frameHeight = detection.frameHeight.toFloat().coerceAtLeast(1f)
            fun point(x: Float, y: Float): Offset =
                normalisedToFitCenter(x, y, frameWidth, frameHeight, size.width, size.height, mirrored).let { (px, py) -> Offset(px, py) }
            // The cut is at [at] of the width of the page once it is straightened (BookGutter.splitAtSpine), and under
            // perspective that is not a fixed share along the top and bottom edges: it is the image of that line on the page.
            val map = Homography.squareToQuad(
                outline.topLeft.x, outline.topLeft.y, outline.topRight.x, outline.topRight.y,
                outline.bottomRight.x, outline.bottomRight.y, outline.bottomLeft.x, outline.bottomLeft.y
            )
            fun onPage(u: Float, v: Float): Offset? =
                map?.let { Homography.apply(it, u, v) }?.let { (x, y) -> point(x, y) }
            val topMid = onPage(at, 0f)
                ?: point(outline.topLeft.x + (outline.topRight.x - outline.topLeft.x) * at, outline.topLeft.y + (outline.topRight.y - outline.topLeft.y) * at)
            val bottomMid = onPage(at, 1f)
                ?: point(outline.bottomLeft.x + (outline.bottomRight.x - outline.bottomLeft.x) * at, outline.bottomLeft.y + (outline.bottomRight.y - outline.bottomLeft.y) * at)
            drawLine(accent.copy(alpha = 0.9f), topMid, bottomMid, strokeWidth = 4f, cap = StrokeCap.Round, pathEffect = dash)
            fun half(a: NormalizedPoint, b: Offset, c: NormalizedPoint, d: Offset): Offset {
                val pa = point(a.x, a.y)
                val pc = point(c.x, c.y)
                return Offset((pa.x + b.x + pc.x + d.x) / 4f, (pa.y + b.y + pc.y + d.y) / 4f)
            }
            leftCentre = half(outline.topLeft, topMid, outline.bottomLeft, bottomMid)
            rightCentre = half(outline.topRight, topMid, outline.bottomRight, bottomMid)
        } else {
            // A spread is wider than tall: 90 % of the width, about 0.7 as high, centred.
            val width = size.width * 0.9f
            val height = minOf(width * 0.72f, size.height * 0.7f)
            val topLeft = Offset((size.width - width) / 2f, (size.height - height) / 2f)
            drawRoundRect(Color.White.copy(alpha = 0.85f), topLeft, Size(width, height), CornerRadius(18f), style = Stroke(4f, pathEffect = dash))
            val cx = topLeft.x + width * at
            drawLine(accent.copy(alpha = 0.95f), Offset(cx, topLeft.y), Offset(cx, topLeft.y + height), strokeWidth = 4f, cap = StrokeCap.Round, pathEffect = dash)
            leftCentre = Offset(topLeft.x + width * at / 2f, topLeft.y + height / 2f)
            rightCentre = Offset(topLeft.x + width * (1f + at) / 2f, topLeft.y + height / 2f)
        }
        listOf(leftCentre to leftLetter, rightCentre to rightLetter).forEach { (centre, letter) ->
            val laid = measurer.measure(letter, letterStyle)
            drawText(laid, topLeft = Offset(centre.x - laid.size.width / 2f, centre.y - laid.size.height / 2f))
        }
    }
}
