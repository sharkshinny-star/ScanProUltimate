package com.example.scanpro.scanner.ui

import com.example.scanpro.core.designsystem.MotionTokens
import com.example.scanpro.scanner.DocumentDetection
import com.example.scanpro.scanner.IdCardComposer
import com.example.scanpro.scanner.OverlayMapping
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.draw.alpha
import androidx.annotation.StringRes
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextAlign
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import kotlin.math.abs
import kotlin.math.hypot

/**
 * QR mode's viewfinder, like Google Lens: everything outside a centred square is dimmed, the square has rounded
 * corner brackets and a scan line sweeping down it, and a hint sits under it. Any code in view is read, inside the
 * square or not; the square only shows where to aim.
 */
@Composable
internal fun QrViewfinder(hint: String, motion: Boolean) {
    val transition = if (motion) rememberInfiniteTransition(label = "qr")
        else null
    // Read animation state only in the Canvas draw lambda: the camera preview stays out of per-frame recomposition.
    val sweep = transition?.animateFloat(
        0f, 1f,
        infiniteRepeatable(
            tween(2_100, easing = FastOutSlowInEasing),
            RepeatMode.Reverse
        ),
        label = "qrSweep"
    )
    val breathe = transition?.animateFloat(
        0.72f, 1f,
        infiniteRepeatable(
            tween(1_250, easing = FastOutSlowInEasing),
            RepeatMode.Reverse
        ),
        label = "qrBracketBreath"
    )
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val side = minOf(size.width * 0.68f, size.height * 0.42f)
            val left = (size.width - side) / 2f
            val top = (size.height - side) / 2f - 60.dp.toPx()
            val radius = 22.dp.toPx()
            val frame = RoundRect(left, top, left + side, top + side, radius, radius)
            val outside = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                addRoundRect(frame)
            }
            drawPath(outside, Color.Black.copy(alpha = 0.58f))

            val phase = sweep?.value ?: 0.5f
            val pulse = breathe?.value ?: 1f
            // A restrained glass-like frame gives the viewfinder depth without obscuring the camera image.
            drawRoundRect(
                Color.White.copy(alpha = 0.035f),
                topLeft = Offset(left, top),
                size = androidx.compose.ui.geometry.Size(side, side),
                cornerRadius = CornerRadius(radius)
            )
            drawRoundRect(
                Color.White.copy(alpha = 0.18f),
                topLeft = Offset(left + 1.dp.toPx(), top + 1.dp.toPx()),
                size = androidx.compose.ui.geometry.Size(side - 2.dp.toPx(), side - 2.dp.toPx()),
                cornerRadius = CornerRadius(radius),
                style = Stroke(1.dp.toPx())
            )

            val arm = side * 0.16f
            val w = 4.5.dp.toPx()
            fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                val path = Path().apply {
                    moveTo(x, y + dy * arm)
                    lineTo(x, y + dy * radius)
                    quadraticTo(x, y, x + dx * radius, y)
                    lineTo(x + dx * arm, y)
                }
                // Soft outer bloom plus the crisp bracket itself.
                drawPath(path, TorchOn.copy(alpha = 0.18f * pulse), style = Stroke(w * 3.2f, cap = StrokeCap.Round))
                drawPath(path, Color.White.copy(alpha = 0.78f + 0.22f * pulse), style = Stroke(w, cap = StrokeCap.Round))
            }
            corner(left, top, 1f, 1f)
            corner(left + side, top, -1f, 1f)
            corner(left, top + side, 1f, -1f)
            corner(left + side, top + side, -1f, -1f)

            val y = top + side * (0.1f + 0.8f * phase)
            val beamStart = left + radius
            val beamEnd = left + side - radius
            // Wide, low-alpha halo makes the scan beam feel luminous; the narrow core stays sharp.
            drawLine(TorchOn.copy(alpha = 0.16f), Offset(beamStart, y), Offset(beamEnd, y),
                strokeWidth = 15.dp.toPx(), cap = StrokeCap.Round)
            drawLine(
                Brush.horizontalGradient(
                    listOf(Color.Transparent, TorchOn.copy(alpha = 0.72f), Color.White, TorchOn.copy(alpha = 0.72f), Color.Transparent),
                    startX = beamStart, endX = beamEnd
                ),
                Offset(beamStart, y), Offset(beamEnd, y),
                strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round
            )
            // A tiny travelling focus point anchors the sweep and makes its direction immediately readable.
            val focusX = beamStart + (beamEnd - beamStart) * (0.18f + 0.64f * phase)
            drawCircle(TorchOn.copy(alpha = 0.22f), radius = 8.dp.toPx(), center = Offset(focusX, y))
            drawCircle(Color.White.copy(alpha = 0.95f), radius = 2.2.dp.toPx(), center = Offset(focusX, y))
        }
        Text(
            hint,
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 32.dp)
                .offset(y = 150.dp)
                .background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(16.dp))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 9.dp)
        )
    }
}

/** The ID card guide's rectangle in a camera area of [width] x [height] px: card-shaped, a little above centre. */
internal fun idCardFrame(width: Float, height: Float, density: Float, heightRatio: Float = IdCardKind.ID1_RATIO): FrameRect {
    // 88% of the width, but never taller than ID_GUIDE_MAX_HEIGHT of the area: in landscape a width-led guide was
    // taller than the camera area itself, so its top and bottom (and the Front/Back label) fell off screen (R61).
    val w = minOf(width * 0.88f, height * ID_GUIDE_MAX_HEIGHT / heightRatio)
    val h = w * heightRatio
    val left = (width - w) / 2f
    // The 40 dp lift above centre, as far as the area allows: the guide never starts above its top edge.
    val top = ((height - h) / 2f - 40f * density).coerceAtLeast(0f)
    return FrameRect(left, top, left + w, top + h)
}

/**
 * What ID card mode captures. Cards are ID-1 (85.6 x 54 mm); a passport photo page is ID-3 (125 x 88 mm), so its guide
 * is a little taller. Both sides put the front above the back on one page ([IdCardComposer]).
 */
internal enum class IdCardKind(@StringRes val labelRes: Int, val heightRatio: Float) {
    ONE_SIDE(R.string.scan_id_front_only, 0.63f),
    BOTH_SIDES(R.string.scan_id_both_sides, 0.63f),
    PASSPORT(R.string.scan_id_passport, 88f / 125f);

    companion object {
        /** Card height / width. 0.63 rather than 54 / 85.6 so the guide is unchanged from before. */
        const val ID1_RATIO = 0.63f
        const val ID3_RATIO = 88f / 125f
    }
}

internal data class FrameRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun width() = right - left
    fun height() = bottom - top
}

/**
 * Where the ID card guide lies in a photo of [imageWidth] x [imageHeight] (already upright) shown fitted and centred
 * in a [viewWidth] x [viewHeight] camera area, as the photo's crop: only the card inside the guide is kept.
 */
internal fun idCardCrop(
    viewWidth: Float,
    viewHeight: Float,
    imageWidth: Int,
    imageHeight: Int,
    density: Float,
    heightRatio: Float = IdCardKind.ID1_RATIO
): CropQuad? {
    if (viewWidth <= 0f || viewHeight <= 0f || imageWidth <= 0 || imageHeight <= 0) return null
    val scale = minOf(viewWidth / imageWidth, viewHeight / imageHeight)
    val shownW = imageWidth * scale
    val shownH = imageHeight * scale
    val offX = (viewWidth - shownW) / 2f
    val offY = (viewHeight - shownH) / 2f
    val frame = idCardFrame(viewWidth, viewHeight, density, heightRatio)
    fun nx(x: Float) = ((x - offX) / shownW).coerceIn(0f, 1f)
    fun ny(y: Float) = ((y - offY) / shownH).coerceIn(0f, 1f)
    val l = nx(frame.left); val r = nx(frame.right); val t = ny(frame.top); val b = ny(frame.bottom)
    if (r - l < 0.05f || b - t < 0.05f) return null
    return CropQuad(
        topLeft = NormalizedPoint(l, t), topRight = NormalizedPoint(r, t),
        bottomRight = NormalizedPoint(r, b), bottomLeft = NormalizedPoint(l, b)
    )
}

/**
 * Credit-card shaped guide with corner brackets, plus a Front/Back label. Everything outside the guide is blacked
 * out, since only what is inside it is kept (see [idCardCrop]).
 */
@Composable
internal fun IdCardFrame(label: String, heightRatio: Float) {
    val motion = rememberMotionEnabled()
    // Switching Front only / Both sides / Passport morphs the guide between the two card shapes instead of
    // snapping, and the whole guide settles in with a soft spring when the mode opens.
    val shownRatio by androidx.compose.animation.core.animateFloatAsState(
        heightRatio,
        if (motion) spring(dampingRatio = 0.8f, stiffness = 380f) else snap(),
        label = "idRatio"
    )
    var entered by remember { mutableStateOf(!motion) }
    LaunchedEffect(Unit) { entered = true }
    val appear by androidx.compose.animation.core.animateFloatAsState(
        if (entered) 1f else 0f,
        if (motion) spring(dampingRatio = 0.85f, stiffness = 300f) else snap(),
        label = "idAppear"
    )
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = appear }) {
        Canvas(Modifier.fillMaxSize()) {
            val frame = idCardFrame(size.width, size.height, density, shownRatio)
            val left = frame.left; val top = frame.top; val width = frame.width(); val height = frame.height()
            val radius = 14.dp.toPx()
            val outside = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                addRoundRect(RoundRect(left, top, left + width, top + height, radius, radius))
            }
            drawPath(outside, Color.Black.copy(alpha = 0.88f))
            val arm = 28.dp.toPx()
            val stroke = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
            fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                drawLine(Color.White, Offset(x, y), Offset(x + dx * arm, y), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(Color.White, Offset(x, y), Offset(x, y + dy * arm), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            corner(left, top, 1f, 1f)
            corner(left + width, top, -1f, 1f)
            corner(left, top + height, 1f, -1f)
            corner(left + width, top + height, -1f, -1f)
        }
        // The hint and the side label sit inside the guide (hint near its top edge, label in its middle), placed from the
        // same geometry as the brackets. They used fixed offsets from the screen and overlapped once the viewfinder got
        // smaller (F150) or on short screens.
        val local = LocalDensity.current
        var areaSize by remember { mutableStateOf(IntSize.Zero) }
        Box(Modifier.fillMaxSize().onSizeChanged { areaSize = it })
        if (areaSize.width > 0) {
            val frame = idCardFrame(areaSize.width.toFloat(), areaSize.height.toFloat(), local.density, shownRatio)
            Box(
                Modifier
                    .offset { IntOffset(frame.left.toInt(), frame.top.toInt()) }
                    .size(with(local) { frame.width().toDp() }, with(local) { frame.height().toDp() })
            ) {
                Text(
                    stringResource(R.string.scan_id_fit_inside),
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp, start = 16.dp, end = 16.dp)
                )
                Surface(modifier = Modifier.align(Alignment.Center), shape = RoundedCornerShape(12.dp), color = Color.Black.copy(alpha = 0.45f)) {
                    // "Front · 1 of 2" turns into "Back · 2 of 2" with a small rise, so the change of side is seen.
                    AnimatedContent(
                        targetState = label,
                        transitionSpec = {
                            (fadeIn(tween(MotionTokens.MEDIUM_MS)) + slideInVertically(tween(MotionTokens.MEDIUM_MS)) { it / 2 })
                                .togetherWith(fadeOut(tween(MotionTokens.SMALL_MS)))
                        },
                        label = "idSide"
                    ) { text ->
                        Text(text, color = Color.White, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp))
                    }
                }
            }
        }
    }
}

/**
 * Spirit level: the bubble drifts with the phone's lean and the ring turns mint when the phone is flat
 * over the page (within a few degrees), so a skewed shot is noticed before it is taken.
 */
@Composable
internal fun LevelBubble(tilt: () -> Offset, accent: Color, modifier: Modifier = Modifier) {
    // [tilt] is read only inside the draw block: a new reading (dozens a second) redraws this one
    // bubble and recomposes nothing. The mint blend is smoothed in the same place for the same reason.
    val blend = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        snapshotFlow { tilt().let { abs(it.x) < 6f && abs(it.y) < 6f } }
            .collectLatest { level -> blend.animateTo(if (level) 1f else 0f, tween(MotionTokens.SMALL_MS)) }
    }
    Canvas(modifier.size(44.dp)) {
        val lean = tilt()
        val ring = lerp(Color.White.copy(alpha = 0.7f), accent, blend.value)
        val radius = size.minDimension / 2f
        drawCircle(Color.Black.copy(alpha = 0.35f), radius)
        drawCircle(ring, radius - 1.5.dp.toPx(), style = Stroke(2.dp.toPx()))
        drawCircle(ring.copy(alpha = 0.5f), 5.dp.toPx(), style = Stroke(1.dp.toPx()))
        // Up to 25 degrees of lean moves the bubble to the rim.
        val reach = radius - 7.dp.toPx()
        val dx = (lean.x / 25f).coerceIn(-1f, 1f) * reach
        val dy = (-lean.y / 25f).coerceIn(-1f, 1f) * reach
        drawCircle(ring, 5.dp.toPx(), center = center + Offset(dx, dy))
    }
}

/**
 * Rule-of-thirds lines that help keep the document square to the camera. They are laid on the camera image itself (a 4:3
 * picture fitted and centred on the screen), not on the whole screen, so the thirds line up with what is saved. Each
 * line is a light stroke over a dark one: a single faint white line vanished on a white page.
 */
@Composable
internal fun ThirdsGrid() {
    Canvas(Modifier.fillMaxSize()) {
        val aspect = if (size.height >= size.width) 3f / 4f else 4f / 3f
        val width = minOf(size.width, size.height * aspect)
        val height = width / aspect
        val left = (size.width - width) / 2f
        val top = (size.height - height) / 2f
        val shadow = Color.Black.copy(alpha = 0.45f)
        val light = Color.White.copy(alpha = 0.9f)
        val thin = 1.dp.toPx()
        val wide = 3.dp.toPx()
        for (i in 1..2) {
            val x = left + width * i / 3f
            val y = top + height * i / 3f
            drawLine(shadow, Offset(x, top), Offset(x, top + height), strokeWidth = wide)
            drawLine(light, Offset(x, top), Offset(x, top + height), strokeWidth = thin)
            drawLine(shadow, Offset(left, y), Offset(left + width, y), strokeWidth = wide)
            drawLine(light, Offset(left, y), Offset(left + width, y), strokeWidth = thin)
        }
    }
}

/**
 * The page outline over the preview: a faint fill, an edge line and bracket corners. White while the page
 * is being tracked; mint, thicker and filled a touch more once it is steady. [quad] is the smoothed outline, read
 * while drawing so a new one each camera frame redraws only this outline;
 * [detection] supplies the frame size the outline is expressed in; it is a lambda read while drawing too, so a new
 * detection result redraws this overlay without recomposing the camera screen that holds it (PLAN-perf-2).
 */
@Composable
internal fun DocumentBoundaryOverlay(detection: () -> DocumentDetection?, quad: () -> CropQuad?, stable: Boolean, mirrored: Boolean = false) {
    val lineColor by androidx.compose.animation.animateColorAsState(if (stable) PageOutlineBlue else PageOutlineBlueSoft, tween(MotionTokens.MEDIUM_MS), label = "outline")
    val fillAlpha by androidx.compose.animation.core.animateFloatAsState(if (stable) 0.16f else 0.07f, tween(MotionTokens.MEDIUM_MS), label = "fill")
    // Stroke widths in dp (2026-11-18): they were raw pixels, under 1dp on a 3x phone, beside 4-5dp QR and ID marks.
    val weight by androidx.compose.animation.core.animateFloatAsState(if (stable) 3f else 2f, tween(MotionTokens.MEDIUM_MS), label = "weight")
    Canvas(Modifier.fillMaxSize()) {
        val result = detection() ?: return@Canvas
        val outline = quad() ?: return@Canvas
        // Fitted and centred like the preview, and mirrored with it on a front camera (R176).
        val fit = OverlayMapping.fit(size.width, size.height, result.frameWidth.toFloat(), result.frameHeight.toFloat())
        fun point(x: Float, y: Float): Offset = OverlayMapping.toView(x, y, fit, mirrored).let { (vx, vy) -> Offset(vx, vy) }
        val points = outline.asList().map { point(it.x, it.y) }
        val path = Path().apply {
            moveTo(points[0].x, points[0].y)
            lineTo(points[1].x, points[1].y)
            lineTo(points[2].x, points[2].y)
            lineTo(points[3].x, points[3].y)
            close()
        }
        drawPath(path, color = lineColor.copy(alpha = fillAlpha))
        drawPath(path, color = lineColor.copy(alpha = 0.9f), style = Stroke(width = weight.dp.toPx(), cap = StrokeCap.Round))

        // Bracket corners: a short run along each edge away from the corner, plus anchor dot on lock.
        val armLength = (size.minDimension * 0.052f).coerceIn(16.dp.toPx(), 32.dp.toPx())
        for (i in points.indices) {
            val corner = points[i]
            val next = points[(i + 1) % 4]
            val previous = points[(i + 3) % 4]
            fun arm(toward: Offset) {
                val dx = toward.x - corner.x
                val dy = toward.y - corner.y
                val length = hypot(dx, dy).coerceAtLeast(1f)
                val end = Offset(corner.x + dx / length * armLength, corner.y + dy / length * armLength)
                drawLine(lineColor, corner, end, strokeWidth = (weight + 1.5f).dp.toPx(), cap = StrokeCap.Round)
            }
            arm(next)
            arm(previous)
            if (stable) {
                drawCircle(Color.White, radius = 4.dp.toPx(), center = corner)
                drawCircle(lineColor, radius = 2.5.dp.toPx(), center = corner)
            }
        }
    }
}

private fun CropQuad.asList() = listOf(topLeft, topRight, bottomRight, bottomLeft)

/** The ID card guide takes at most this share of the camera area's height, leaving room for its label. */
private const val ID_GUIDE_MAX_HEIGHT = 0.72f
