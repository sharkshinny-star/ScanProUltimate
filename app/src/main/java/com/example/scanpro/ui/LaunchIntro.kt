package com.example.scanpro.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ManropeFamily
import com.example.scanpro.core.designsystem.drawBrandIcon
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

/*
 * The launch animation, drawn from the Figma design "Launch v2" (file wlMBDKuD8B4ojE2RjQZWYi: frame 2:2 holds the
 * keyframes, 6:2 the written spec). The Figma timeline ran 1.6 s and read as a blink on a phone (owner, 2026-11-08), so
 * every keyframe below is that timeline stretched about 1.4x, with the wordmark held long enough to be read; times are
 * seconds. It starts from exactly what the system has just shown (the launcher icon, @mipmap/ic_launcher, centred on
 * the window colour):
 *   0.00-0.72  the icon dips and springs; the mint scan line sweeps down the page
 *   0.78-1.12  a white halo ripples out
 *   0.66-1.24  an indigo-azure-teal flood grows out of the icon until it fills the screen; soft lights drift in
 *   0.92-1.52  the app name and the tagline rise into place and hold
 *   1.52-1.78  the icon zooms through and is gone before the app shows
 *   1.66-2.25  the colour crossfades into the app, which settles from 104 % (MainActivity, started by onReveal)
 * A tap skips to the zoom. One clock drives everything and is read only while drawing, so nothing recomposes per frame.
 *
 * The system launch screen shows the launcher icon
 * (themes.xml, windowSplashScreenAnimatedIcon) and used to build the old icon up itself. Playing 0.00-0.60 here as well
 * showed the same build-up twice, after a wait, and the launch felt stuck (owner, 2026-11-08, after it was stretched
 * to 3 s). So the animation now starts at [START_AT], with the scan line on its way back up and the brackets about to
 * snap, and plays at 1x: 1.65 s from the app's first frame to the app, a tap still skipping to the zoom.
 */

/** Where this animation picks up from the system launch screen, which has just built the icon itself. */
private const val START_AT = 0.60f

/** Real seconds per timeline second; 1 = as designed. Raise it to slow the whole animation down evenly. */
private const val PLAYBACK_STRETCH = 1f

/** Exit start: where a tap skips to. */
private const val EXIT_AT = 1.52f
/** The app starts to show and settle. */
private const val REVEAL_AT = 1.72f
private const val END_AT = 2.25f

private val EaseOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)
private val EaseIn = CubicBezierEasing(0.42f, 0f, 1f, 1f)
private val EaseInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
private val EaseOutBack = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)
/** Material 3 emphasized decelerate / accelerate. */
val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
private val Hold = Easing { if (it >= 1f) 1f else 0f }

/** A keyframe: [value] at [time] seconds, reached from the previous keyframe with [easing]. */
private class K(val time: Float, val value: Float, val easing: Easing = LinearEasing)

/** Value of a keyframe track at [t]; holds the first value before it starts and the last after it ends. */
private fun Array<K>.at(t: Float): Float {
    if (t <= this[0].time) return this[0].value
    for (i in 1 until size) {
        val k = this[i]
        if (t <= k.time) {
            val p = this[i - 1]
            return p.value + (k.value - p.value) * k.easing.transform((t - p.time) / (k.time - p.time))
        }
    }
    return last().value
}

private val IconScale = arrayOf(K(0f, 1f), K(0.1f, 0.92f, EaseOut), K(0.5f, 1.06f, EmphasizedDecelerate), K(0.72f, 1f, EaseInOut), K(1.52f, 1f), K(1.78f, 5f, EmphasizedAccelerate))
private val IconAlpha = arrayOf(K(1.56f, 1f), K(1.74f, 0f, EaseIn))
private val ShadowAlpha = arrayOf(K(0f, 0f), K(0.18f, 1f, EaseOut))
/** Scan line and wake offset, in px of the 144 px icon. */
private val Sweep = arrayOf(K(0f, -34f), K(0.08f, -34f), K(0.6f, 32.7f, EaseInOut), K(0.9f, 0f, EaseOutBack))
private val ScanAlpha = arrayOf(K(0f, 0f), K(0.1f, 1f, EaseOut))
private val HaloAlpha = arrayOf(K(0f, 0f), K(0.78f, 0f), K(0.84f, 0.65f, EaseOut), K(1.12f, 0f, EaseOut))
private val HaloScale = arrayOf(K(0.78f, 1f), K(1.12f, 1.9f, EaseOut))
/** Flood growth: 0 = hidden behind the icon, 1 = covering the screen. */
private val FloodGrowth = arrayOf(K(0f, 0f), K(0.66f, 0f), K(1.24f, 1f, EmphasizedDecelerate))
private val FloodAlpha = arrayOf(K(1.66f, 1f), K(2.02f, 0f, EaseInOut))
private val LightAlpha = arrayOf(K(0f, 0f), K(0.78f, 0f), K(1.3f, 1f, EaseOut), K(1.66f, 1f), K(2.02f, 0f, EaseInOut))
private val LightDrift = arrayOf(K(0.76f, 0f), K(2.05f, 1f, EaseOut))
private val WordAlpha = arrayOf(K(0f, 0f), K(0.92f, 0f), K(1.18f, 1f, EaseOut), K(1.52f, 1f), K(1.7f, 0f, EaseIn))
private val WordRise = arrayOf(K(0.92f, 18f), K(1.26f, 0f, EmphasizedDecelerate), K(1.52f, 0f), K(1.7f, -10f, EaseIn))
private val TagAlpha = arrayOf(K(0f, 0f), K(1.04f, 0f), K(1.28f, 1f, EaseOut), K(1.54f, 1f), K(1.7f, 0f, EaseIn))
private val TagRise = arrayOf(K(1.04f, 12f), K(1.32f, 0f, EmphasizedDecelerate), K(1.54f, 0f), K(1.7f, -8f, EaseIn))
private val BackgroundAlpha = arrayOf(K(1.72f, 1f), K(2.02f, 0f, EaseOut))

private val Mint = Color(0xFF2FD6A6)
private val IconShadow = Color(0xFF1B2AA8)
/** The flood: deep indigo through the brand indigo and azure to teal, with the mint of the scan line in it. */
private val FloodStops = arrayOf(0f to Color(0xFF2B37B8), 0.4f to Color(0xFF4356E0), 0.72f to Color(0xFF3D7CF2), 1f to Color(0xFF2BC0B4))

/** A soft light: centre and radius in the 412 x 892 design frame, its colour, and where it drifts to. */
private class Light(val x: Float, val y: Float, val r: Float, val color: Color, val dx: Float, val dy: Float)
private val Lights = listOf(
    Light(40f, 170f, 210f, Mint.copy(alpha = 0.5f), 30f, 24f),
    Light(400f, 70f, 190f, Color(0xFF7DD3FC).copy(alpha = 0.45f), -26f, 20f),
    Light(310f, 840f, 230f, Color(0xFFC7D2FE).copy(alpha = 0.5f), 20f, -30f)
)

private val IconSize = 144.dp
private val IconCorner = 38.dp

/**
 * Draws the launch animation over the app. [dark] is the app's own theme (the launch screen the system drew just
 * before is in the same mode from the second start on: MainActivity tells Android the app's choice). [onReveal] runs
 * once as the app starts to show (the caller settles the app into place then), [onFinished] once the animation is
 * over and can be removed.
 */
@Composable
fun LaunchIntro(dark: Boolean, onReveal: () -> Unit, onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val background = colorResource(if (dark) R.color.scanpro_window_dark else R.color.scanpro_window_light)
    val clock = remember { Animatable(START_AT) }
    val scope = rememberCoroutineScope()
    val reveal by rememberUpdatedState(onReveal)
    val finished by rememberUpdatedState(onFinished)
    val state = remember { object { var revealed = false; var job: Job? = null } }
    // True from the moment the app's first screen is shown (REVEAL_AT): the overlay then stops taking touches, so the
    // app under the last 0.5 s of crossfade answers taps at once. Colours, timing and start are untouched.
    var passThrough by remember { mutableStateOf(false) }

    fun play(from: Float) {
        state.job?.cancel()
        state.job = scope.launch {
            clock.snapTo(from)
            suspend fun runTo(target: Float) {
                val ms = ((target - clock.value) * 1000f * PLAYBACK_STRETCH).roundToInt()
                if (ms > 0) clock.animateTo(target, tween(ms, easing = LinearEasing))
            }
            runTo(REVEAL_AT)
            if (!state.revealed) {
                state.revealed = true
                passThrough = true
                reveal()
            }
            runTo(END_AT)
            finished()
        }
    }
    LaunchedEffect(Unit) { play(START_AT) }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            // A tap skips to the zoom; until the app shows it also keeps taps off the app underneath, after that
            // taps go through to it (the modifier is dropped, so the overlay consumes nothing).
            .then(if (passThrough) Modifier else Modifier.pointerInput(Unit) { detectTapGestures { if (clock.value < EXIT_AT) play(EXIT_AT) } })
            .clearAndSetSemantics { }
    ) {
        val textTop = maxHeight / 2 + IconSize / 2 + 26.dp
        Canvas(Modifier.fillMaxSize()) { drawIntro(clock.value, background) }
        Column(
            Modifier.fillMaxWidth().offset(y = textTop),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                stringResource(R.string.app_name),
                style = TextStyle(fontFamily = ManropeFamily, fontWeight = FontWeight.ExtraBold, fontSize = 40.sp, letterSpacing = (-1).sp),
                color = Color.White,
                // The name is long (ScanAnyTime): one line that shrinks from 40 sp to fit a small phone or a large
                // system font size, with a margin, instead of wrapping or running off the screen.
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 40.sp),
                modifier = Modifier.padding(horizontal = 24.dp).graphicsLayer {
                    val t = clock.value
                    alpha = WordAlpha.at(t)
                    translationY = WordRise.at(t).dp.toPx()
                }
            )
            Text(
                stringResource(R.string.launch_tagline),
                style = TextStyle(fontFamily = ManropeFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
                color = Color.White.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    val t = clock.value
                    alpha = TagAlpha.at(t)
                    // The tagline sits 56dp below the wordmark's top in the design; the column already stacks them.
                    translationY = TagRise.at(t).dp.toPx()
                }
            )
        }
    }
}

private fun DrawScope.drawIntro(t: Float, background: Color) {
    val w = size.width
    val h = size.height
    val c = center
    val sx = w / 412.dp.toPx()
    val sy = h / 892.dp.toPx()
    drawRect(background.copy(alpha = BackgroundAlpha.at(t)))

    // Colour flood: from just behind the icon to past the screen corners.
    val growth = FloodGrowth.at(t)
    val floodAlpha = FloodAlpha.at(t)
    if (growth > 0f && floodAlpha > 0f) {
        val start = 65.dp.toPx()
        val r = start + (hypot(w / 2f, h / 2f) * 1.02f - start) * growth
        drawCircle(
            Brush.linearGradient(*FloodStops, start = Offset(c.x - r, c.y - r), end = Offset(c.x + r, c.y + r)),
            radius = r,
            center = c,
            alpha = floodAlpha
        )
    }

    // Soft lights drifting over the colour.
    val lightAlpha = LightAlpha.at(t)
    if (lightAlpha > 0f) {
        val drift = LightDrift.at(t)
        Lights.forEach { l ->
            val centre = Offset((l.x + l.dx * drift).dp.toPx() * sx, (l.y + l.dy * drift).dp.toPx() * sy)
            val radius = l.r.dp.toPx() * sx
            drawCircle(Brush.radialGradient(listOf(l.color, Color.Transparent), centre, radius), radius, centre, alpha = lightAlpha)
        }
    }

    val icon = IconSize.toPx()
    // Lock-on halo.
    val haloAlpha = HaloAlpha.at(t)
    if (haloAlpha > 0f) {
        drawCircle(Color.White, radius = icon / 2f * HaloScale.at(t), center = c, alpha = haloAlpha, style = Stroke(2.dp.toPx()))
    }

    val iconAlpha = IconAlpha.at(t)
    if (iconAlpha <= 0f) return
    val scale = IconScale.at(t)
    val topLeft = Offset(c.x - icon / 2f, c.y - icon / 2f)
    val corner = CornerRadius(IconCorner.toPx())
    val tile = Path().apply { addRoundRect(RoundRect(topLeft.x, topLeft.y, topLeft.x + icon, topLeft.y + icon, corner)) }
    withTransform({ scale(scale, scale, c) }) {
        // Shadow: soft rings fading outwards under the tile, faded in after the hand-over from the system's icon.
        val shadow = ShadowAlpha.at(t) * iconAlpha
        if (shadow > 0f) {
            val spread = 15.dp.toPx()
            val drop = 14.dp.toPx()
            for (i in 1..6) {
                val grow = spread * i / 6f
                drawRoundRect(
                    IconShadow,
                    topLeft = Offset(topLeft.x - grow, topLeft.y + drop - grow),
                    size = Size(icon + 2 * grow, icon + 2 * grow),
                    cornerRadius = CornerRadius(corner.x + grow),
                    alpha = 0.06f * shadow
                )
            }
        }
        // The tile is the app icon itself (dark charcoal, the PDF page in its scan frame, the mint SCANNER strip), drawn
        // from the same art as the launcher icon; the mint scan line sweeps over the page as before.
        clipPath(tile) {
            translate(topLeft.x, topLeft.y) {
                val layer = iconAlpha < 1f
                if (layer) drawContext.canvas.saveLayer(Rect(0f, 0f, icon, icon), Paint().apply { alpha = iconAlpha })
                // The sweep keyframes are in px of a 144 px tile, the icon grid is 108 units: 53 is where the old line sat.
                drawBrandIcon(icon, scanLine = 55.5f + Sweep.at(t) * 0.75f, scanAlpha = ScanAlpha.at(t))
                if (layer) drawContext.canvas.restore()
            }
        }
    }
}
