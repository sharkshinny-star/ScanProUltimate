package com.example.scanpro.scanner.ui

import com.example.scanpro.scanner.OutlineGlide
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberUpdatedState
import com.example.scanpro.core.designsystem.MotionTokens
import com.example.scanpro.scanner.DocumentDetection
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
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.PathEffect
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.cappedFontScale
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

/**
 * The ID card guide's rectangle in a camera area of [width] x [height] px: card-shaped, a little above centre. This is
 * the window that is kept. With [aboveShare] above 0 (Passport) the guide is the whole open booklet held upright: the
 * kept window is its lower half and the facing page, [aboveShare] window-heights tall, lies above it, so the window sits
 * lower and the whole booklet still fits the area.
 */
internal fun idCardFrame(
    width: Float,
    height: Float,
    density: Float,
    heightRatio: Float = IdCardKind.ID1_RATIO,
    aboveShare: Float = 0f
): FrameRect {
    val rows = 1f + aboveShare.coerceAtLeast(0f)
    // 88% of the width, but never taller than ID_GUIDE_MAX_HEIGHT of the area: in landscape a width-led guide was
    // taller than the camera area itself, so its top and bottom (and the Front/Back label) fell off screen (R61).
    // A passport booklet is two windows tall, so on a short (landscape) viewfinder it may take more of the height or
    // it would shrink to a stamp; it is still bounded.
    val maxHeight = ID_GUIDE_MAX_HEIGHT + (PASSPORT_GUIDE_MAX_HEIGHT - ID_GUIDE_MAX_HEIGHT) * aboveShare.coerceIn(0f, 1f)
    val w = minOf(width * 0.88f, height * maxHeight / (heightRatio * rows))
    val h = w * heightRatio
    val left = (width - w) / 2f
    // The 40 dp lift above centre, as far as the area allows: the guide never starts above its top edge. A passport's
    // booklet is tall, so it loses the lift as the facing page grows in: it stays clear of the top bar that way.
    val lift = 40f * density * (1f - aboveShare.coerceIn(0f, 1f))
    val top = ((height - h * rows) / 2f - lift).coerceAtLeast(0f) + h * aboveShare.coerceAtLeast(0f)
    return FrameRect(left, top, left + w, top + h)
}

/**
 * What ID card mode captures. Cards are ID-1 (85.6 x 54 mm); a passport data page is ID-3 (125 x 88 mm), so its window
 * is a little taller. The passport guide also draws the facing page above the window ([aboveShare]): the open booklet is
 * held upright, about 125 x 176 mm, and only the lower half (the data page) is kept. Both sides put the front and the
 * back side by side on one page ([com.example.scanpro.imaging.IdShare]); a passport takes up to [PASSPORT_MAX_PAGES]
 * pages, each saved on its own.
 */
internal enum class IdCardKind(@StringRes val labelRes: Int, val heightRatio: Float, val aboveShare: Float = 0f) {
    ONE_SIDE(R.string.scan_id_front_only, 0.63f),
    BOTH_SIDES(R.string.scan_id_both_sides, 0.63f),
    PASSPORT(R.string.scan_id_passport, 88f / 125f, aboveShare = 1f);

    companion object {
        /** Card height / width. 0.63 rather than 54 / 85.6 so the guide is unchanged from before. */
        const val ID1_RATIO = 0.63f
        const val ID3_RATIO = 88f / 125f

        /** Embassies and visa centres ask for the first and last pages: the data page plus up to three more. */
        const val PASSPORT_MAX_PAGES = 4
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
    heightRatio: Float = IdCardKind.ID1_RATIO,
    aboveShare: Float = 0f
): CropQuad? {
    if (viewWidth <= 0f || viewHeight <= 0f || imageWidth <= 0 || imageHeight <= 0) return null
    val scale = minOf(viewWidth / imageWidth, viewHeight / imageHeight)
    val shownW = imageWidth * scale
    val shownH = imageHeight * scale
    val offX = (viewWidth - shownW) / 2f
    val offY = (viewHeight - shownH) / 2f
    val frame = idCardFrame(viewWidth, viewHeight, density, heightRatio, aboveShare)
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
 * Card-shaped guide with corner brackets, plus a Front/Back label. Everything outside the guide is blacked out, since
 * only what is inside it is kept (see [idCardCrop]). For a passport the guide is the open booklet held upright: the facing
 * page is a faint dashed outline above the bright window (not kept), the fold runs across between them, and a dashed band
 * in the window's bottom quarter marks where the two lines of letters go.
 */
@Composable
internal fun IdCardFrame(label: String, kind: IdCardKind) {
    val motion = rememberMotionEnabled()
    // Switching One side / Both sides / Passport morphs the guide between the shapes instead of snapping (the facing
    // page grows out of the window's top edge), and the whole guide settles in with a soft spring when the mode opens.
    val shownRatio by androidx.compose.animation.core.animateFloatAsState(
        kind.heightRatio,
        if (motion) spring(dampingRatio = 0.8f, stiffness = 380f) else snap(),
        label = "idRatio"
    )
    val shownAbove by androidx.compose.animation.core.animateFloatAsState(
        kind.aboveShare,
        if (motion) spring(dampingRatio = 0.9f, stiffness = 380f) else snap(),
        label = "idAbove"
    )
    var entered by remember { mutableStateOf(!motion) }
    LaunchedEffect(Unit) { entered = true }
    val appear by androidx.compose.animation.core.animateFloatAsState(
        if (entered) 1f else 0f,
        if (motion) spring(dampingRatio = 0.85f, stiffness = 300f) else snap(),
        label = "idAppear"
    )
    val facing = shownAbove.coerceIn(0f, 1f)
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = appear }) {
        Canvas(Modifier.fillMaxSize()) {
            val frame = idCardFrame(size.width, size.height, density, shownRatio, shownAbove)
            val left = frame.left; val top = frame.top; val width = frame.width(); val height = frame.height()
            val radius = 14.dp.toPx()
            // With a facing page above, the window and the page join along the fold: square corners there.
            val joined = CornerRadius(radius * (1f - facing))
            val round = CornerRadius(radius)
            val window = RoundRect(left, top, left + width, top + height, joined, joined, round, round)
            val facingHeight = height * shownAbove.coerceAtLeast(0f)
            val facingTop = top - facingHeight
            val facingPage = RoundRect(
                left, facingTop, left + width, top, CornerRadius(radius * facing), CornerRadius(radius * facing),
                CornerRadius.Zero, CornerRadius.Zero
            )
            val outside = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                addRoundRect(window)
                if (facing > 0.01f) addRoundRect(facingPage)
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
            if (facing > 0.01f) {
                // The facing page is seen through a lighter dim and outlined with dashes: it is there to line the booklet up,
                // and is not kept. The fold is a thin solid line across the middle of the booklet.
                drawPath(Path().apply { addRoundRect(facingPage) }, Color.Black.copy(alpha = 0.4f * facing))
                drawPath(
                    Path().apply { addRoundRect(facingPage) },
                    Color.White.copy(alpha = 0.55f * facing),
                    style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 7.dp.toPx())))
                )
                drawLine(Color.White.copy(alpha = 0.7f * facing), Offset(left, top), Offset(left + width, top), 1.5.dp.toPx())
                // The band for the two lines of letters (the machine-readable zone) in the window's bottom quarter, with
                // faint rows of < marks inside it.
                val inset = width * PASSPORT_BAND_INSET
                val band = androidx.compose.ui.geometry.Rect(
                    left + inset, top + height * PASSPORT_BAND_TOP, left + width - inset, top + height * PASSPORT_BAND_BOTTOM
                )
                drawRoundRect(
                    Color.White.copy(alpha = 0.8f * facing), band.topLeft, band.size, CornerRadius(6.dp.toPx()),
                    style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())))
                )
                val step = 9.dp.toPx()
                val reach = 3.dp.toPx()
                val rows = floatArrayOf(0.3f, 0.7f)
                val count = ((band.width - 16.dp.toPx()) / step).toInt().coerceAtLeast(0)
                rows.forEach { share ->
                    val y = band.top + band.height * share
                    for (i in 0 until count) {
                        val x = band.left + 8.dp.toPx() + step * i + reach
                        drawLine(Color.White.copy(alpha = 0.22f * facing), Offset(x, y - reach), Offset(x - reach, y), 1.5.dp.toPx(), StrokeCap.Round)
                        drawLine(Color.White.copy(alpha = 0.22f * facing), Offset(x - reach, y), Offset(x, y + reach), 1.5.dp.toPx(), StrokeCap.Round)
                    }
                }
            }
        }
        // The side label is placed from the
        // same geometry as the brackets. They used fixed offsets from the screen and overlapped once the viewfinder got
        // smaller (F150) or on short screens.
        val local = LocalDensity.current
        var areaSize by remember { mutableStateOf(IntSize.Zero) }
        Box(Modifier.fillMaxSize().onSizeChanged { areaSize = it })
        if (areaSize.width > 0) {
            val frame = idCardFrame(areaSize.width.toFloat(), areaSize.height.toFloat(), local.density, shownRatio, shownAbove)
            // F1009: which side is next, clear of the card: just above the window, under it where there is no room above, and for a
            // passport on the facing page, which is not kept. It used to lie across the middle of the card.
            val gap = with(local) { 6.dp.toPx() }
            val above = shownAbove > 0.5f || frame.top >= with(local) { 78.dp.toPx() }
            val facingMiddle = frame.top - frame.height() * shownAbove / 2f
            Surface(
                modifier = Modifier.layout { measurable, constraints ->
                    val label = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = frame.width().toInt().coerceAtLeast(0)))
                    val y = when {
                        shownAbove > 0.5f -> facingMiddle - label.height / 2f
                        above -> frame.top - gap - label.height
                        else -> frame.bottom + gap
                    }
                    layout(label.width, label.height) { label.place((frame.left + (frame.width() - label.width) / 2f).toInt(), y.toInt()) }
                }.testTag("idGuideLabel"),
                shape = RoundedCornerShape(50), color = Color.Black.copy(alpha = 0.55f)
            ) {
                // "Front · 1 of 2" turns into "Back · 2 of 2" with a small rise, so the change of side is seen.
                AnimatedContent(
                    targetState = label,
                    transitionSpec = {
                        (fadeIn(tween(MotionTokens.MEDIUM_MS)) + slideInVertically(tween(MotionTokens.MEDIUM_MS)) { it / 2 })
                            .togetherWith(fadeOut(tween(MotionTokens.SMALL_MS)))
                    },
                    label = "idSide"
                ) { text ->
                    Text(
                        text, color = Color.White, style = MaterialTheme.typography.labelLarge.cappedFontScale(), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                    )
                }
            }
            Box(
                Modifier
                    .offset { IntOffset(frame.left.toInt(), frame.top.toInt()) }
                    .size(with(local) { frame.width().toDp() }, with(local) { frame.height().toDp() })
                    .testTag("idGuideWindow")
            ) {
                if (facing > 0.01f) {
                    // "Two lines of letters here", in the dashed band: the same share of the window as the band drawn above.
                    val bandHeight = with(local) { (frame.height() * (PASSPORT_BAND_BOTTOM - PASSPORT_BAND_TOP)).toDp() }
                    val bandBottomGap = with(local) { (frame.height() * (1f - PASSPORT_BAND_BOTTOM)).toDp() }
                    val bandInset = with(local) { (frame.width() * PASSPORT_BAND_INSET).toDp() }
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = bandBottomGap, start = bandInset + 6.dp, end = bandInset + 6.dp)
                            .requiredHeight(bandHeight)
                            .graphicsLayer { alpha = facing }
                            .testTag("idPassportBand"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            stringResource(R.string.scan_id_passport_band),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

/** The passport's band for the two lines of letters, as shares of the kept window: its inset from the sides, top and bottom. */
private const val PASSPORT_BAND_INSET = 0.05f
private const val PASSPORT_BAND_TOP = 0.74f
private const val PASSPORT_BAND_BOTTOM = 0.94f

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
 * The page highlight over the preview: the found page is filled with see-through blue under a thin edge (the owner
 * asked for a filled patch like TapScanner's, 2026-12-18, instead of an outline with bracket corners). Lighter while the
 * page is being tracked; stronger once it is steady. [quad] is the smoothed outline, read
 * while drawing so a new one each camera frame redraws only this outline;
 * [detection] supplies the frame size the outline is expressed in; it is a lambda read while drawing too, so a new
 * detection result redraws this overlay without recomposing the camera screen that holds it (PLAN-perf-2).
 */
@Composable
internal fun DocumentBoundaryOverlay(detection: () -> DocumentDetection?, quad: () -> CropQuad?, stable: Boolean, mirrored: Boolean = false) {
    val lineColor by androidx.compose.animation.animateColorAsState(if (stable) PageOutlineBlue else PageOutlineBlueSoft, tween(MotionTokens.MEDIUM_MS), label = "outline")
    val fillAlpha by androidx.compose.animation.core.animateFloatAsState(if (stable) 0.42f else 0.28f, tween(MotionTokens.MEDIUM_MS), label = "fill")
    // Stroke widths in dp (2026-11-18): they were raw pixels, under 1dp on a 3x phone, beside 4-5dp QR and ID marks.
    val weight by androidx.compose.animation.core.animateFloatAsState(if (stable) 2f else 1.5f, tween(MotionTokens.MEDIUM_MS), label = "weight")
    // F1043: between two analysed frames the outline glides, and it fades in and out. Frames are only asked for while it moves.
    val glide = remember { OutlineGlide() }
    var drawn by remember { mutableStateOf<Pair<CropQuad, Float>?>(null) }
    val still = !rememberMotionEnabled()
    // The effect outlives a recomposition (another mode): always the newest lambdas.
    val newestDetection by rememberUpdatedState(detection)
    val newestQuad by rememberUpdatedState(quad)
    LaunchedEffect(still) {
        snapshotFlow { if (newestDetection() == null) null else newestQuad() }.collectLatest { target ->
            if (still) {
                glide.jumpTo(target)
                drawn = glide.outline?.let { it to glide.alpha }
                return@collectLatest
            }
            var last = 0L
            do {
                val more = withFrameNanos { now ->
                    val elapsed = if (last == 0L) FIRST_FRAME_MS else (now - last) / 1_000_000f
                    last = now
                    glide.step(target, elapsed.coerceIn(0f, 100f)).also { drawn = glide.outline?.let { it to glide.alpha } }
                }
            } while (more)
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val result = detection() ?: return@Canvas
        val (outline, shown) = drawn ?: return@Canvas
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
        drawPath(path, color = lineColor.copy(alpha = fillAlpha * shown))
        drawPath(path, color = lineColor.copy(alpha = 0.9f * shown), style = Stroke(width = weight.dp.toPx(), join = StrokeJoin.Round))
    }
}

private fun CropQuad.asList() = listOf(topLeft, topRight, bottomRight, bottomLeft)

/** What the first frame of a glide counts for, as there is no frame before it to measure from. */
private const val FIRST_FRAME_MS = 16f

/** The ID card guide takes at most this share of the camera area's height, leaving room for its label. */
private const val ID_GUIDE_MAX_HEIGHT = 0.72f

/** The most of the viewfinder height the whole passport booklet (facing page and data page) may take. */
internal const val PASSPORT_GUIDE_MAX_HEIGHT = 0.92f
