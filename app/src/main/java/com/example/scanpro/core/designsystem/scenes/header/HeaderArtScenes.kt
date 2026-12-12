@file:Suppress("unused")

package com.example.scanpro.core.designsystem.scenes.header

/*
 * SCANPRO - SNAKE BOAT REGATTA & ROYAL CHARIOT
 * One self-contained, editable Compose Canvas file. No image, font, JSON,
 * network, Lottie, or other artwork dependency is required.
 *
 * 52 dp high / 200 dp default width / transparent / 8 seconds by default.
 * All dimensions below are in a 156-high illustration coordinate system;
 * the actual scale is size.height / 156, and the baseline is 0.92 * height.
 *
 * Usage:
 *   ScanProAnimatedHeader(scene = HeaderScene.SnakeBoatRace)
 *   ScanProAnimatedHeader(scene = HeaderScene.RoyalProcession)
 *
 * Explicit LIGHT mode (including when Android is in dark mode):
 *   ScanProAnimatedHeader(palette = lightScenePalette())
 * Explicit DARK mode:
 *   ScanProAnimatedHeader(palette = darkScenePalette())
 * Otherwise the host MaterialTheme supplies the palette, not system settings.
 *
 * Improvements in this release:
 * - Snake Boat Regatta:
 *   * Dynamic water physics: synchronized power-stroke surge acceleration & bow lift.
 *   * Organic foaming wake, hydrodynamic oar splash plumes, and bubbling water disturbances.
 *   * Authentic rhythmic singer/cheerer (Vanchipattu lead) clapping in time with the stroke.
 *   * Fluttering stern silk streamers and wind-whipped headcloth ribbons.
 *   * Teak hull reflections in the rippling backwater.
 * - Royal Procession:
 *   * Flowing multi-harmonic horse manes and tails with wind aerodynamics.
 *   * Hoof dust puffs kicked back on each stride and soft dynamic contact shadows.
 *   * Grand royal chariot: swinging golden bead fringe, twin-tailed silk pennant on canopy,
 *     carved royal lion finial, and stationary specular reflections on rotating wheels.
 *   * Ceremonial royal elephant: grand Nettipattam with golden bell chains, realistic
 *     trunk curl and ear flap physics, and rich embroidered velvet Jhul caparison.
 *   * Bejewelled king with glittering sarpech turban jewel and emerald garland.
 */

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.floor

@Immutable
data class ScenePalette(
    val ink: Color,
    val soft: Color,
    val brand: Color,
    val paper: Color,
)

enum class HeaderScene {
    SnakeBoatRace,
    RoyalProcession,
    ArmyMarch,
    Kathakali,
    KiteDuel,
    Dabbawala,
    CamelCaravan,
    Postman,
    Kambala,
    BullockCart,
    IndianBus,
    TractorTrolley,
}

const val SCENE_DURATION_MS: Int = 8_000

fun lightScenePalette() = ScenePalette(
    ink = Color(0xFF263849), soft = Color(0xFF697E8C),
    brand = Color(0xFF168B9C), paper = Color(0xFFFFFDF6),
)

fun darkScenePalette() = ScenePalette(
    ink = Color(0xFFEAF1F4), soft = Color(0xFF9AB4C4),
    brand = Color(0xFF70D6D4), paper = Color(0xFFFFFDF6),
)

@Composable
fun scanProScenePalette() = ScenePalette(
    ink = MaterialTheme.colorScheme.onSurface,
    soft = MaterialTheme.colorScheme.outline,
    brand = MaterialTheme.colorScheme.primary,
    paper = Color(0xFFFFFDF6),
)

/**
 * Decorative, transparent artwork. Use only one scene per header.
 * Use the palette parameter to follow YOUR app's selected theme.
 * progressOverride is a normalized still-frame override, useful for screenshots.
 */
@Composable
fun ScanProAnimatedHeader(
    modifier: Modifier = Modifier,
    scene: HeaderScene = HeaderScene.RoyalProcession,
    palette: ScenePalette = scanProScenePalette(),
    animate: Boolean = true,
    durationMillis: Int = SCENE_DURATION_MS,
    progressOverride: Float? = null,
) {
    require(durationMillis > 0) { "durationMillis must be positive" }
    val progress: State<Float> = if (animate && progressOverride == null) {
        val transition = rememberInfiniteTransition(label = "ScanPro art")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                tween(durationMillis = durationMillis, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "Eight-second scene",
        )
    } else {
        rememberUpdatedState(cleanProgress(progressOverride ?: 0.5f))
    }
    val scratch = remember { SceneScratch() }
    Canvas(modifier.width(200.dp).height(52.dp).clipToBounds()) {
        val p = progress.value
        renderScene(sceneTravelX(p, scene), p, palette, scene, scratch)
    }
}

/** Anchor in actual canvas pixels, NOT dp. Each scene has bespoke kinematics and motion profiles. */
fun DrawScope.sceneTravelX(p: Float, scene: HeaderScene): Float {
    if (size.height <= 0f || size.width <= 0f) return 0f
    val s = size.height / 156f
    val w = size.width / s
    val t = cleanProgress(p)
    return when (scene) {
        HeaderScene.SnakeBoatRace -> {
            val extent = 350f
            (-extent + (w + 2f * extent) * t) * s
        }
        HeaderScene.RoyalProcession -> {
            val extent = 430f
            (-extent + (w + 2f * extent) * t) * s
        }
        HeaderScene.ArmyMarch -> {
            // Military parade drill: 120 paces/min with crisp forward step-plant impulses, extent accommodates rear tank
            val extent = 480f
            val drillP = t + sin(t * 16f * TAU) * 0.0035f
            (-extent + (w + 2f * extent) * drillP) * s
        }
        HeaderScene.Kathakali -> {
            // Stage performance: centered on temple courtyard stage with dramatic entrance,
            // commanding center presence during the intensive Aramandi dance, and graceful glide
            val stageX = if (t < 0.12f) {
                mix(w * 0.50f - 140f, w * 0.50f, ease(t / 0.12f))
            } else if (t < 0.88f) {
                val dt = (t - 0.12f) / 0.76f
                w * 0.50f + sin(dt * TAU * 2f) * 6f
            } else {
                mix(w * 0.50f, w * 0.50f + 160f, ease((t - 0.88f) / 0.12f))
            }
            stageX * s
        }
        HeaderScene.KiteDuel -> {
            // Rooftop terrace: children anchored at left (w * 0.22f), kites duel across the sky
            (w * 0.22f) * s
        }
        HeaderScene.Dabbawala -> {
            // Brisk Mumbai street hustle: fast, spirited transit across the screen
            val extent = 200f
            (-extent + (w + 2f * extent) * t) * s
        }
        HeaderScene.CamelCaravan -> {
            // Majestic, serene desert caravan crossing dunes
            val extent = 380f
            (-extent + (w + 2f * extent) * t) * s
        }
        HeaderScene.Postman -> {
            // Twin power strokes per pedal revolution (power surge on downstroke, easing at dead center)
            val extent = 200f
            val pedalP = t + sin(t * 15f * TAU * 2f) * 0.0035f
            (-extent + (w + 2f * extent) * pedalP) * s
        }
        HeaderScene.Kambala -> {
            // High-octane water-buffalo sprint across muddy paddy track with water spray
            val extent = 260f
            val sprintP = t + sin(t * 14f * TAU) * 0.0036f
            (-extent + (w + 2f * extent) * sprintP) * s
        }
        HeaderScene.BullockCart -> {
            // Heavy draft quad gait with rhythmic draft surge as bullocks lean into yoke
            val extent = 260f
            val draftP = t + sin(t * 6.5f * TAU) * 0.0042f
            (-extent + (w + 2f * extent) * draftP) * s
        }
        HeaderScene.IndianBus -> {
            // Brisk highway cruise across country
            val extent = 220f
            (-extent + (w + 2f * extent) * t) * s
        }
        HeaderScene.TractorTrolley -> {
            // High-torque diesel engine chugging pulses with heavy load inertia
            val extent = 250f
            val tractorP = t + sin(t * 10f * TAU) * 0.0032f
            (-extent + (w + 2f * extent) * tractorP) * s
        }
    }
}

internal const val TAU = 6.283185307f
internal const val RAD_TO_DEG = 57.2957795f
internal fun cleanProgress(p: Float) = if (p.isFinite()) p.coerceIn(0f, 1f) else 0f
internal fun fract(v: Float) = v - floor(v)
internal fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
internal fun ease(t: Float): Float {
    val q = t.coerceIn(0f, 1f)
    return q * q * (3f - 2f * q)
}
internal fun rgba(color: Color, alpha: Float) = color.copy(alpha = color.alpha * alpha.coerceIn(0f, 1f))
internal fun o(x: Float, y: Float) = Offset(x, y)
private fun path(block: Path.() -> Unit) = Path().apply(block)
internal fun Path.q(cx: Float, cy: Float, x: Float, y: Float) = quadraticBezierTo(cx, cy, x, y)
internal fun Path.c(a: Float, b: Float, c: Float, d: Float, e: Float, f: Float) = cubicTo(a,b,c,d,e,f)
/** One reusable path per strip, so a frame allocates no new path (the Home strip keeps one with `remember`). */
internal class SceneScratch { val path = Path() }

/**
 * One frame of [scene] at [p] for Home's header strip, which draws its own sky (sun or moon for the time of day)
 * behind it, so the scene's own sun and cloud are left out.
 */
internal fun DrawScope.drawHeaderArt(scene: HeaderScene, p: Float, palette: ScenePalette, scratch: SceneScratch) =
    renderScene(sceneTravelX(p, scene), p, palette, scene, scratch, sky = false)

internal object Art {
    val ink = Color(0xFF263443)
    val charcoal = Color(0xFF1B1C20)
    val chrome = Color(0xFFD9DEE3)
    val gold = Color(0xFFE5AD43)
    val goldLight = Color(0xFFFFE3A0)
    val goldShade = Color(0xFF9A6429)
    val goldDark = Color(0xFF644327)
    val crimson = Color(0xFFC63F58)
    val crimsonLight = Color(0xFFEE8291)
    val crimsonDark = Color(0xFF7D2943)
    val jade = Color(0xFF118D8F)
    val jadeLight = Color(0xFF62CEC0)
    val jadeDark = Color(0xFF155B65)
    val coral = Color(0xFFEA7758)
    val coralLight = Color(0xFFFFB78B)
    val coralDark = Color(0xFFAF503F)
    val saffron = Color(0xFFFF8822)
    val saffronLight = Color(0xFFFFB366)
    val saffronDark = Color(0xFFC85500)
    val ivory = Color(0xFFFFF2D6)
    val ivoryShade = Color(0xFFD8C5A2)
    val skin = Color(0xFFD39461)
    val skinLight = Color(0xFFF0BD85)
    val skinDark = Color(0xFFA56B48)
    val skinDeep = Color(0xFFB57A52)
    val hair = Color(0xFF39302E)
    val teak = Color(0xFF885132)
    val teakLight = Color(0xFFC28C59)
    val teakDark = Color(0xFF342C29)
    val water = Color(0xFF48ABB9)
    val waterLight = Color(0xFFA2DEE1)
    val waterDeep = Color(0xFF1C6370)
    val waterFoam = Color(0xFFE3F7F8)
    val leaf = Color(0xFF57A986)
    val slate = Color(0xFF7893A4)
    val slateLight = Color(0xFFBDCFD6)
    val slateDark = Color(0xFF4D677D)
    val chestnut = Color(0xFFA6613D)
    val chestnutLight = Color(0xFFD39B6C)
    val chestnutDark = Color(0xFF633D2B)
    val pearl = Color(0xFFF3E9D8)
    val pearlShade = Color(0xFFB6A68C)
    val pearlDark = Color(0xFF7E786B)
    val hoof = Color(0xFF393B3C)
    val sun = Color(0xFFFFD269)
    val khaki = Color(0xFFC3B091)
    val khakiDark = Color(0xFF8F7B5C)
    val oliveDrab = Color(0xFF435028)
    val oliveLight = Color(0xFF657540)
    val oliveDark = Color(0xFF283214)
    val navyBlue = Color(0xFF1B263B)
    val gunMetal = Color(0xFF2B2D42)
    val brass = Color(0xFFD4AF37)
    val kathakaliGreen = Color(0xFF1B8A44)
    val pacchaLight = Color(0xFF2ECC71)
    val pacchaDark = Color(0xFF0E5A27)
    val sandGold = Color(0xFFE5C158)
    val desertDune = Color(0xFFD4A348)
    val streetlampGlow = Color(0xFFFFE082)
    val trenchCoat = Color(0xFFC8AD7F)
    val trenchDark = Color(0xFF8D7349)
    val dogTan = Color(0xFFC68B59)
    val dogDark = Color(0xFF8A5328)
    val strawGold = Color(0xFFF4D06F)
    val strawDark = Color(0xFFC9A23E)
    val bullockWhite = Color(0xFFF0F3F4)
    val bullockGrey = Color(0xFFBDC3C7)
    val bullockDark = Color(0xFF7F8C8D)
    val tractorRed = Color(0xFFD32F2F)
    val tractorRedDark = Color(0xFF9A0007)
    val busRed = Color(0xFFC62828)
    val busYellow = Color(0xFFFFB300)
    val tyreRubber = Color(0xFF262626)
    val dieselSmoke = Color(0xFF90A4AE)
    val fieldGreen = Color(0xFF43A047)
    val mustardYellow = Color(0xFFFDD835)
    val tankGreen = Color(0xFF3B4E2B)
    val tankGreenDark = Color(0xFF263319)
    val tankCamo = Color(0xFF5A663C)
    val buffaloBlack = Color(0xFF1E2124)
    val buffaloDark = Color(0xFF121416)
    val buffaloHorn = Color(0xFF4A4E53)
    val waterSplash = Color(0xFFE0F4F7)
    val mudBrown = Color(0xFF5D4037)
    val mudBrownLight = Color(0xFF8D6E63)
    val deerTan = Color(0xFFC67D3A)
    val deerLight = Color(0xFFE0A060)
    val deerDark = Color(0xFF8D4A1B)
}

internal object Pens {
    val hairline = Stroke(0.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val fine = Stroke(0.85f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val small = Stroke(1.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val medium = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val bold = Stroke(2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
}

internal object Paints {
    val boat = Brush.linearGradient(listOf(Art.teakLight, Art.teak, Art.teakDark), o(0f,-26f), o(0f,5f))
    val gold = Brush.linearGradient(listOf(Art.goldLight, Art.gold, Art.goldShade), o(-20f,-105f), o(15f,-25f))
    val cart = Brush.linearGradient(listOf(Art.crimsonLight, Art.crimson, Art.crimsonDark), o(-50f,-70f), o(-10f,-27f))
    val canopy = Brush.linearGradient(listOf(Art.crimsonLight, Art.crimson, Art.crimsonDark), o(-40f,-132f), o(-20f,-113f))
    val chestnut = Brush.linearGradient(listOf(Art.chestnutLight, Art.chestnut, Art.chestnutDark), o(-8f,-85f), o(15f,-28f))
    val pearl = Brush.linearGradient(listOf(Color(0xFFFFF9EA), Art.pearl, Art.pearlShade), o(-8f,-85f), o(15f,-28f))
    val elephant = Brush.linearGradient(listOf(Art.slateLight, Art.slate, Art.slateDark), o(-30f,-95f), o(25f,-21f))
    val jade = Brush.linearGradient(listOf(Art.jadeLight, Art.jade, Art.jadeDark), o(0f,-52f), o(12f,-15f))
    val coral = Brush.linearGradient(listOf(Art.coralLight, Art.coral, Art.coralDark), o(0f,-52f), o(12f,-15f))
}

internal inline fun DrawScope.placed(
    x: Float = 0f, y: Float = 0f, scale: Float = 1f, rotation: Float = 0f,
    crossinline block: DrawScope.() -> Unit,
) {
    withTransform({
        translate(x,y)
        if (rotation != 0f) rotate(rotation, Offset.Zero)
        if (scale != 1f) scale(scale,scale,Offset.Zero)
    }) { block() }
}

internal fun DrawScope.line(color: Color, x1: Float, y1: Float, x2: Float, y2: Float, width: Float = 1.2f) =
    drawLine(color, o(x1,y1), o(x2,y2), width, StrokeCap.Round)
internal fun DrawScope.ellipse(color: Color, x: Float, y: Float, rx: Float, ry: Float) =
    drawOval(color, o(x-rx,y-ry), Size(rx*2f,ry*2f))
internal fun DrawScope.box(color: Color, x: Float, y: Float, w: Float, h: Float, radius: Float = 2f) =
    drawRoundRect(color,o(x,y),Size(w,h),CornerRadius(radius,radius))

internal inline fun DrawScope.curve(
    scratch: SceneScratch, color: Color, stroke: Stroke? = null,
    block: Path.() -> Unit,
) {
    val p = scratch.path
    p.reset(); p.block()
    if (stroke == null) drawPath(p,color) else drawPath(p,color,style=stroke)
}

internal inline fun DrawScope.curve(
    scratch: SceneScratch, brush: Brush, stroke: Stroke? = null,
    block: Path.() -> Unit,
) {
    val p = scratch.path
    p.reset(); p.block()
    if (stroke == null) drawPath(p,brush) else drawPath(p,brush,style=stroke)
}

private fun DrawScope.renderScene(
    x: Float, p: Float, palette: ScenePalette, scene: HeaderScene, scratch: SceneScratch, sky: Boolean = true,
) {
    if (size.height <= 0f || size.width <= 0f || !x.isFinite()) return
    val s = size.height/156f
    val width = size.width/s
    val t = cleanProgress(p)
    val base = 0.92f*size.height/s
    val dark = palette.ink.luminance() > 0.5f
    clipRect {
        withTransform({ scale(s,s,Offset.Zero) }) {
            environment(width,base,t,palette,dark,scene,scratch,sky)
            placed(x/s,base) {
                when(scene) {
                    HeaderScene.SnakeBoatRace -> regatta(t,palette,dark,scratch)
                    HeaderScene.RoyalProcession -> procession(x/s,t,palette,dark,scratch)
                    HeaderScene.ArmyMarch -> armyMarch(t,palette,dark,scratch)
                    HeaderScene.Kathakali -> kathakaliPerformance(x/s,t,palette,dark,scratch)
                    HeaderScene.KiteDuel -> kiteDuelScene(x/s,t,palette,dark,scratch)
                    HeaderScene.Dabbawala -> dabbawalaRide(t,palette,dark,scratch)
                    HeaderScene.CamelCaravan -> camelCaravanWalk(x/s,t,palette,dark,scratch)
                    HeaderScene.Postman -> villagePostmanRide(t,palette,dark,scratch)
                    HeaderScene.Kambala -> kambalaMudRace(t,palette,dark,scratch)
                    HeaderScene.BullockCart -> bullockCartWalk(t,palette,dark,scratch)
                    HeaderScene.IndianBus -> indianBusRide(t,palette,dark,scratch)
                    HeaderScene.TractorTrolley -> tractorTrolleyRide(t,palette,dark,scratch)
                }
            }
        }
    }
}

private fun DrawScope.environment(
    w: Float, base: Float, p: Float, palette: ScenePalette, dark: Boolean,
    scene: HeaderScene, s: SceneScratch, sky: Boolean = true,
) {
    val haze = if(dark) 0.16f else 0.13f
    // Warm sun or moon with concentric atmospheric halo (left out on Home, whose strip draws the sky itself)
    if (sky) placed(w*0.89f,26f) {
        drawCircle(rgba(if(dark) palette.soft else Art.sun, 0.06f), 24f, Offset.Zero)
        drawCircle(rgba(if(dark) palette.soft else Art.sun, 0.12f), 18f, Offset.Zero)
        drawCircle(if(dark) palette.paper else Art.sun, 10.7f, Offset.Zero)
        drawCircle(if(dark) Color.White else Art.goldLight, 7.9f, o(-1.2f,-1.2f))
        drawArc(rgba(if(dark) palette.soft else Art.goldShade, 0.45f), -60f, 145f, false, o(-7.6f,-7.6f), Size(15.2f,15.2f), style=Pens.fine)
        repeat(8) { i ->
            val a = i*TAU/8f
            line(rgba(if(dark) palette.soft else Art.gold, 0.65f), cos(a)*14f, sin(a)*14f, cos(a)*18f, sin(a)*18f, 0.95f)
        }
    }
    // Drifting ambient cloud
    if (sky) {
        val cloudOffset = (p * 15f) % w
        placed(((w*0.14f + cloudOffset) % w), 34f, 0.82f) {
            ellipse(rgba(palette.soft,0.06f), 0f, 4f, 34f, 5.5f)
            drawPath(Shapes.cloud, rgba(palette.soft, 0.10f))
        }
    }
    if(scene == HeaderScene.SnakeBoatRace) {
        // Distant Kerala backwater shoreline with gentle undulations
        curve(s, rgba(Art.waterDeep, haze * 0.9f)) {
            moveTo(0f,base-13f); c(w*0.10f,base-54f,w*0.13f,base-59f,w*0.24f,base-22f)
            c(w*0.34f,base-65f,w*0.39f,base-47f,w*0.48f,base-18f)
            c(w*0.66f,base-65f,w*0.71f,base-52f,w*0.82f,base-18f)
            c(w*0.89f,base-47f,w*0.95f,base-49f,w,base-18f)
            lineTo(w,base-9f); lineTo(0f,base-9f); close()
        }
        // Flowing backwater river surface gradient body
        drawRect(
            Brush.verticalGradient(
                listOf(
                    rgba(Art.waterDeep, if(dark) 0.35f else 0.45f),
                    rgba(Art.water, if(dark) 0.25f else 0.35f),
                    rgba(Art.waterLight, if(dark) 0.12f else 0.18f),
                ),
                startY = base - 16f,
                endY = base + 18f,
            ),
            topLeft = o(0f, base - 16f),
            size = Size(w, 34f),
        )
        // Deep flowing river wave currents across the water surface
        repeat(3) { row ->
            val yRow = base - 9f + row * 6.5f
            val waveSpeed = if(row == 0) 38f else if(row == 1) 52f else 68f
            val waveOffset = (p * waveSpeed) % 60f
            val waveAmp = 1.8f - row * 0.3f
            val waveColor = if(row == 0) rgba(Art.waterLight, if(dark) 0.40f else 0.50f)
                            else if(row == 1) rgba(Art.water, if(dark) 0.30f else 0.40f)
                            else rgba(Art.waterFoam, if(dark) 0.22f else 0.30f)
            curve(s, waveColor, Pens.fine) {
                var x = -waveOffset
                moveTo(x, yRow)
                while(x <= w + 60f) {
                    q(x + 15f, yRow - waveAmp, x + 30f, yRow)
                    q(x + 45f, yRow + waveAmp, x + 60f, yRow)
                    x += 60f
                }
            }
        }
        // Shimmering sunlight/moonlight glint reflections
        repeat(9) { i ->
            val glintX = (w * (i * 0.11f + 0.05f) + p * 15f) % w
            val glintY = base - 8f + (i % 3) * 6.5f
            val glintPulse = abs(sin(TAU * p * 2.5f + i * 1.1f))
            line(
                rgba(if(dark) Art.waterFoam else Art.goldLight, glintPulse * (if(dark) 0.45f else 0.65f)),
                glintX - 4f * glintPulse, glintY,
                glintX + 4f * glintPulse, glintY,
                0.8f,
            )
        }
        // Animated water ripple lines flowing against the boat
        repeat(11) { i ->
            val y = base - 2f - (i % 4) * 5.8f
            val shift = ((p * 45f + i * 22f) % w)
            val cx = (w * (i + 0.5f) / 11f + shift) % w
            val len = 12f + (i % 3) * 8f
            line(rgba(Art.water, if(dark) 0.22f else 0.28f), cx - len * 0.5f, y, cx + len * 0.5f, y, 0.85f)
        }
        // Flying river birds with flapping wings
        repeat(3) { i ->
            val bx = ((w * (0.55f + 0.12f * i) - p * 30f) % w + w) % w
            val by = 25f + 7f * i
            val flap = 2.2f * sin(TAU * p * 3.5f + i * 1.5f)
            curve(s, rgba(palette.soft, 0.5f), Pens.fine) {
                moveTo(bx - 6f, by - flap)
                q(bx - 2f, by - 2f, bx, by)
                q(bx + 2f, by - 2f, bx + 6f, by - flap)
            }
        }
        // Riverbank reeds swaying in the wind
        placed(14f, base + 1f) { reeds(p, s) }
        placed(w - 16f, base + 1f) { reeds(p + 0.35f, s) }
        ellipse(rgba(Art.leaf, 0.55f), w * 0.12f, base + 1.5f, 6.2f, 1.2f)
        ellipse(rgba(Art.leaf, 0.45f), w * 0.86f, base + 1.5f, 7.0f, 1.3f)
    } else if(scene == HeaderScene.ArmyMarch) {
        // Grand ceremonial parade avenue (Kartavya Path / Rajpath)
        line(rgba(Art.crimsonDark, if(dark) 0.55f else 0.65f), 0f, base, w, base, 1.8f)
        line(rgba(Art.gold, 0.45f), 0f, base + 2.4f, w, base + 2.4f, 1.0f)
        repeat(10) { i ->
            val markX = (w * (i + 0.5f) / 10f) % w
            line(rgba(Color.White, if(dark) 0.35f else 0.45f), markX - 8f, base + 5f, markX + 8f, base + 5f, 1.1f)
        }
        repeat(4) { i ->
            val poleX = (w * (i * 0.28f + 0.08f)) % w
            line(rgba(Art.gold, 0.70f), poleX, base, poleX, base - 38f, 1.2f)
            drawCircle(Art.goldLight, 1.2f, o(poleX, base - 38f))
            val pennantWave = sin(TAU * p * 3.5f + i * 1.2f) * 1.5f
            curve(s, if(i % 2 == 0) Art.saffron else Art.leaf) {
                moveTo(poleX, base - 38f)
                lineTo(poleX + 11f, base - 35f + pennantWave)
                lineTo(poleX + 7f, base - 32f)
                lineTo(poleX + 11f, base - 29f + pennantWave)
                lineTo(poleX, base - 26f)
                close()
            }
        }
    } else if(scene == HeaderScene.Kathakali) {
        // Kerala temple stone courtyard, granite pavers, and traditional bronze Nilavilakku lamp
        line(rgba(palette.soft, if(dark) 0.40f else 0.30f), 0f, base, w, base, 1.6f)
        line(rgba(Art.goldShade, 0.35f), 0f, base + 2f, w, base + 2f, 0.9f)
        repeat(12) { i ->
            val px = (w * i / 12f)
            line(rgba(palette.soft, 0.15f), px, base, px, base + 6f, 0.9f)
        }
        val lampX = w * 0.86f
        placed(lampX, base) {
            drawRoundRect(Art.brass, o(-6f, -3f), Size(12f, 3.5f), CornerRadius(1f))
            line(Art.brass, 0f, -3f, 0f, -44f, 2.4f)
            line(Art.goldLight, -0.4f, -3f, -0.4f, -42f, 0.9f)
            drawOval(Art.brass, o(-8f, -22f), Size(16f, 5f))
            drawOval(Art.brass, o(-10f, -44f), Size(20f, 6f))
            val flameFlicker = sin(TAU * p * 6f) * 1.5f
            val fColor = if(dark) Art.sun else Art.saffronLight
            drawCircle(rgba(Art.gold, 0.28f), 12f, o(0f, -46f))
            drawOval(fColor, o(-2.5f, -51f + flameFlicker), Size(5f, 8f))
            drawCircle(Color.White, 1.4f, o(0f, -47f + flameFlicker))
        }
        val bellX = w * 0.12f
        line(Art.teakDark, bellX, 0f, bellX, base - 68f, 2.5f)
        drawCircle(Art.brass, 1.6f, o(bellX, base - 68f))
        line(Art.brass, bellX, base - 68f, bellX, base - 56f, 1.2f)
        curve(s, Art.brass) {
            moveTo(bellX - 5f, base - 48f); lineTo(bellX + 5f, base - 48f)
            lineTo(bellX + 3f, base - 56f); lineTo(bellX - 3f, base - 56f); close()
        }
        drawCircle(Art.goldLight, 1.2f, o(bellX, base - 47f))
    } else if(scene == HeaderScene.KiteDuel) {
        // Rooftop terrace, parapet wall, and festive bunting strings
        line(rgba(Art.crimsonDark, if(dark) 0.55f else 0.65f), 0f, base, w, base, 2.2f)
        drawRect(rgba(palette.soft, if(dark) 0.18f else 0.25f), o(0f, base), Size(w, 16f))
        repeat(16) { i ->
            val bx = w * i / 16f
            line(rgba(Art.coralDark, 0.45f), bx, base, bx, base + 4f, 1.0f)
        }
        curve(s, rgba(palette.soft, 0.40f), Pens.fine) {
            moveTo(0f, base - 34f); q(w * 0.5f, base - 26f, w, base - 32f)
        }
        repeat(10) { i ->
            val fx = w * (i + 0.5f) / 10f
            val fy = base - 30f + sin((i / 10f) * PI.toFloat()) * 4f
            val fWave = sin(TAU * p * 5f + i) * 2.5f
            val fCol = if(i % 3 == 0) Art.crimson else if(i % 3 == 1) Art.saffron else Art.jade
            curve(s, fCol) {
                moveTo(fx - 4f, fy); lineTo(fx + 4f, fy)
                lineTo(fx + fWave, fy + 8f); close()
            }
        }
        repeat(3) { i ->
            val rx = w * (0.45f + i * 0.20f)
            drawRect(rgba(palette.soft, 0.12f), o(rx - 8f, base - 18f), Size(16f, 18f))
            drawArc(rgba(palette.soft, 0.12f), 180f, 180f, true, o(rx - 8f, base - 26f), Size(16f, 16f))
        }
    } else if(scene == HeaderScene.Dabbawala) {
        // Mumbai Marine Drive & road
        line(rgba(Art.charcoal, if(dark) 0.65f else 0.75f), 0f, base, w, base, 2.4f)
        line(rgba(Color.White, if(dark) 0.35f else 0.45f), 0f, base + 2.5f, w, base + 2.5f, 1.2f)
        repeat(10) { i ->
            val lx = ((i * 32f - p * 120f) % (w + 40f) + (w + 40f)) % (w + 40f) - 20f
            line(rgba(Color.White, 0.55f), lx, base + 6f, lx + 16f, base + 6f, 1.4f)
        }
        repeat(3) { i ->
            val px = (w * (i * 0.38f + 0.12f)) % w
            val palmSway = sin(TAU * p * 3f + i) * 3f
            curve(s, rgba(palette.soft, 0.35f), Pens.medium) {
                moveTo(px, base); q(px + 2f, base - 20f, px + 5f + palmSway, base - 42f)
            }
            placed(px + 5f + palmSway, base - 42f) {
                repeat(6) { j ->
                    val pa = j * TAU / 6f
                    val frondSway = sin(TAU * p * 4f + j) * 2f
                    curve(s, rgba(Art.leaf, 0.45f), Pens.fine) {
                        moveTo(0f, 0f); q(cos(pa) * 10f, sin(pa) * 8f + 3f, cos(pa) * 18f + frondSway, sin(pa) * 14f + 7f)
                    }
                }
            }
        }
    } else if(scene == HeaderScene.CamelCaravan) {
        // Rolling golden desert sand dunes
        curve(s, rgba(Art.desertDune, if(dark) 0.28f else 0.38f)) {
            moveTo(0f, base - 14f)
            c(w * 0.25f, base - 42f, w * 0.45f, base - 12f, w * 0.70f, base - 36f)
            c(w * 0.85f, base - 48f, w * 0.95f, base - 24f, w, base - 28f)
            lineTo(w, base + 14f); lineTo(0f, base + 14f); close()
        }
        curve(s, rgba(Art.sandGold, if(dark) 0.45f else 0.55f)) {
            moveTo(0f, base - 3f)
            q(w * 0.3f, base - 20f, w * 0.6f, base - 6f)
            q(w * 0.85f, base - 16f, w, base - 3f)
            lineTo(w, base + 14f); lineTo(0f, base + 14f); close()
        }
        line(rgba(Art.sandGold, 0.75f), 0f, base, w, base, 1.4f)
        repeat(6) { i ->
            val dx = ((p * 55f + i * 32f) % w)
            val dy = base - 6f - (i % 3) * 6f
            line(rgba(Art.sandGold, 0.35f), dx - 14f, dy, dx + 14f, dy, 0.85f)
        }
    } else if(scene == HeaderScene.Postman) {
        // Country lane & village milestone
        line(rgba(Art.teakDark, if(dark) 0.50f else 0.60f), 0f, base, w, base, 2f)
        line(rgba(Art.khaki, 0.40f), 0f, base + 2.5f, w, base + 2.5f, 1.1f)
        val msX = w * 0.82f
        drawRoundRect(Color.White, o(msX - 4.5f, base - 16f), Size(9f, 16f), CornerRadius(4.5f))
        drawArc(Art.saffron, 180f, 180f, true, o(msX - 4.5f, base - 16f), Size(9f, 9f))
        line(Art.charcoal, msX - 2.8f, base - 6f, msX + 2.8f, base - 6f, 0.8f)
        repeat(8) { i ->
            val gx = (w * i / 8f)
            curve(s, rgba(Art.leaf, 0.55f), Pens.fine) {
                moveTo(gx, base); q(gx - 2f, base - 6f, gx - 4f, base - 9f)
                moveTo(gx, base); q(gx + 2f, base - 6f, gx + 4f, base - 9f)
            }
        }
    } else if(scene == HeaderScene.Kambala) {
        // Coastal Karnataka flooded muddy paddy track (Kare) & coconut palms
        line(rgba(Art.mudBrown, if(dark) 0.70f else 0.80f), 0f, base, w, base, 2.8f)
        // Muddy water surface layer
        drawRect(
            Brush.verticalGradient(
                listOf(rgba(Art.mudBrownLight, if(dark) 0.35f else 0.45f), rgba(Art.water, 0.25f), rgba(Art.mudBrown, 0.5f)),
                startY = base - 4f, endY = base + 16f,
            ),
            topLeft = o(0f, base - 4f),
            size = Size(w, 20f),
        )
        // Continuous water spray & rooster tails along the track
        repeat(8) { i ->
            val sx = ((p * 180f + i * 45f) % (w + 60f)) - 30f
            val sy = base - 2f - (i % 3) * 3f
            drawOval(rgba(Art.waterSplash, 0.45f), o(sx - 12f, sy), Size(24f, 5f))
        }
        // Palm trees along track boundary
        repeat(3) { i ->
            val px = (w * (i * 0.36f + 0.15f)) % w
            val palmSway = sin(TAU * p * 3f + i) * 2f
            curve(s, rgba(Art.teakDark, 0.45f), Pens.medium) {
                moveTo(px, base); q(px + 2f, base - 18f, px + 4f + palmSway, base - 38f)
            }
            placed(px + 4f + palmSway, base - 38f) {
                repeat(5) { j ->
                    val pa = j * TAU / 5f
                    curve(s, rgba(Art.leaf, 0.50f), Pens.fine) {
                        moveTo(0f, 0f); q(cos(pa) * 8f, sin(pa) * 6f + 2f, cos(pa) * 16f, sin(pa) * 11f + 5f)
                    }
                }
            }
        }
        // Cheering spectator festival bunting flags
        repeat(8) { i ->
            val fx = (w * (i + 0.5f) / 8f)
            val flagWave = sin(TAU * p * 6f + i) * 2f
            curve(s, if(i % 2 == 0) Art.crimson else Art.saffron) {
                moveTo(fx, base - 26f); lineTo(fx + 9f, base - 23f + flagWave); lineTo(fx, base - 20f); close()
            }
            line(Art.teakDark, fx, base, fx, base - 26f, 1.0f)
        }
    } else if(scene == HeaderScene.BullockCart) {
        // Rural Indian village dirt track, banyan tree with aerial roots & distant green fields
        line(rgba(Art.teakDark, if(dark) 0.65f else 0.75f), 0f, base, w, base, 2.2f)
        line(rgba(Art.strawGold, 0.40f), 0f, base + 2.5f, w, base + 2.5f, 1.2f)
        // Rolling green village hillock in background
        curve(s, rgba(Art.leaf, if(dark) 0.20f else 0.30f)) {
            moveTo(0f, base - 8f); q(w * 0.35f, base - 35f, w * 0.70f, base - 12f)
            q(w * 0.88f, base - 28f, w, base - 15f)
            lineTo(w, base + 8f); lineTo(0f, base + 8f); close()
        }
        // Majestic Banyan tree silhouette at right (w * 0.88f)
        val treeX = w * 0.88f
        placed(treeX, base) {
            curve(s, rgba(Art.teakDark, 0.55f)) {
                moveTo(-6f, 0f); q(-2f, -24f, -8f, -44f); lineTo(8f, -44f); q(2f, -24f, 6f, 0f); close()
            }
            // Broad dense banyan canopy
            drawOval(rgba(Art.leaf, if(dark) 0.45f else 0.55f), o(-32f, -65f), Size(64f, 28f))
            drawOval(rgba(Art.leaf, if(dark) 0.35f else 0.45f), o(-24f, -74f), Size(48f, 22f))
            // Hanging aerial roots (Bargad ki jadaen) swaying gently
            repeat(4) { r ->
                val rx = -16f + r * 10f
                val rSway = sin(TAU * p * 2f + r) * 1.5f
                line(rgba(Art.teak, 0.50f), rx, -44f, rx + rSway, -12f, 1.1f)
            }
        }
        // Puffs of dust kicking up behind wheels and hooves
        repeat(7) { i ->
            val dx = ((p * 45f + i * 28f) % w)
            val dy = base - 2f - (i % 3) * 3f
            line(rgba(Art.strawGold, 0.35f), dx - 8f, dy, dx + 8f, dy, 0.9f)
        }
    } else if(scene == HeaderScene.IndianBus) {
        // National Highway (NH) with asphalt road, yellow dashed divider & milestone
        line(rgba(Art.charcoal, if(dark) 0.80f else 0.90f), 0f, base, w, base, 2.5f)
        drawRect(rgba(Art.ink, 0.35f), o(0f, base), Size(w, 18f))
        // Yellow dashed center divider markings moving backwards with bus speed
        repeat(12) { i ->
            val lx = ((i * 36f - p * 160f) % (w + 40f) + (w + 40f)) % (w + 40f) - 20f
            line(Art.busYellow, lx, base + 6f, lx + 18f, base + 6f, 1.8f)
        }
        // Green-and-white roadside highway milestone ("NH 48")
        val msX = w * 0.78f
        drawRoundRect(Color.White, o(msX - 5f, base - 18f), Size(10f, 18f), CornerRadius(5f))
        drawArc(Art.fieldGreen, 180f, 180f, true, o(msX - 5f, base - 18f), Size(10f, 10f))
        line(Art.charcoal, msX - 3.2f, base - 6f, msX + 3.2f, base - 6f, 0.9f)
        // Telegraph poles with wires along highway
        repeat(3) { tp ->
            val tpx = (w * (tp * 0.38f + 0.10f)) % w
            line(rgba(Art.charcoal, 0.55f), tpx, base, tpx, base - 44f, 1.8f)
            line(rgba(Art.charcoal, 0.55f), tpx - 8f, base - 42f, tpx + 8f, base - 42f, 1.4f)
            // Drooping telegraph wire
            curve(s, rgba(Art.charcoal, 0.30f), Pens.fine) {
                moveTo(tpx - 8f, base - 42f); q(tpx + w * 0.19f, base - 35f, tpx + w * 0.38f - 8f, base - 42f)
            }
        }
    } else if(scene == HeaderScene.TractorTrolley) {
        // Lush agricultural mustard (Sarson) fields & village tube-well pump-house
        line(rgba(Art.teakDark, if(dark) 0.60f else 0.70f), 0f, base, w, base, 2.2f)
        line(rgba(Art.fieldGreen, 0.50f), 0f, base + 2.5f, w, base + 2.5f, 1.2f)
        // Yellow mustard flower fields in background
        curve(s, rgba(Art.mustardYellow, if(dark) 0.25f else 0.35f)) {
            moveTo(0f, base - 12f); q(w * 0.3f, base - 24f, w * 0.6f, base - 10f)
            q(w * 0.85f, base - 22f, w, base - 14f)
            lineTo(w, base + 8f); lineTo(0f, base + 8f); close()
        }
        // Village tube-well pump-house with water trough
        val phX = w * 0.16f
        placed(phX, base) {
            box(Art.chestnutDark, -10f, -22f, 20f, 22f, 1f) // brick room
            box(Art.teakLight, -12f, -24f, 24f, 3f, 1f) // roof slab
            box(Art.charcoal, -4f, -14f, 8f, 14f, 0.5f) // doorway
            // Flowing water trough
            box(Art.chrome, 10f, -8f, 16f, 8f, 1f)
            drawRect(Art.water, o(11f, -7f), Size(14f, 6f))
        }
        // Electric utility poles with power lines
        repeat(3) { ep ->
            val epx = (w * (ep * 0.40f + 0.30f)) % w
            line(rgba(Art.slate, 0.50f), epx, base, epx, base - 46f, 1.6f)
            line(rgba(Art.slate, 0.50f), epx - 6f, base - 44f, epx + 6f, base - 44f, 1.2f)
        }
    } else {
        // Royal highway ground line and decorative paving texture
        line(rgba(palette.soft, if(dark) 0.32f else 0.26f), 10f, base, w - 10f, base, 1.1f)
        repeat(8) { i ->
            val a = w * (i + 0.6f) / 8f
            line(rgba(palette.soft, 0.12f), a, base + 2.4f, a + 14f, base + 2.4f, 0.9f)
        }
        repeat(3) { i ->
            val px = if(i == 0) 18f else if(i == 1) w * 0.5f else w - 22f
            placed(px, base) {
                line(rgba(Art.leaf, 0.6f), 0f, 0f, -2.5f, -7f, 1.1f)
                line(rgba(Art.leaf, 0.45f), 1f, 0f, 4.5f, -5f, 1.1f)
                line(rgba(Art.gold, 0.5f), -2f, 0f, -4.5f, -3.5f, 1.1f)
            }
        }
    }
}

private fun DrawScope.reeds(p: Float, s: SceneScratch) {
    repeat(4) { i ->
        val x = i * 3.2f
        val sway = sin(TAU * p * 1.5f + i * 0.4f) * 1.8f
        curve(s, rgba(Art.leaf, 0.75f), Pens.fine) {
            moveTo(x, 0f); q(x - 3f, -11f, x + sway, -21f - i * 3.5f)
        }
        ellipse(rgba(Art.goldShade, 0.85f), x + sway, -21.5f - i * 3.5f, 1.3f, 3.8f)
    }
}

// ---------------------------------------------------------------------------
// CACHED VECTOR ARTWORK
// ---------------------------------------------------------------------------
internal object Shapes {
    val cloud = path {
        moveTo(-30f, 1f); c(-32f, -7f, -23f, -9f, -18f, -7f)
        c(-16f, -23f, 2f, -24f, 8f, -10f); c(19f, -17f, 31f, -9f, 30f, 2f)
        q(0f, 8f, -30f, 1f); close()
    }
    val boatHull = path {
        moveTo(-180f, -80f); c(-181f, -57f, -173f, -31f, -150f, -19f)
        c(-77f, -6f, 76f, -11f, 143f, -23f); q(166f, -28f, 190f, -35f)
        c(177f, -17f, 157f, -6f, 128f, -2f); c(34f, 7f, -94f, 6f, -145f, -7f)
        c(-174f, -14f, -188f, -41f, -185f, -73f); q(-184f, -80f, -180f, -80f); close()
    }
    val boatInterior = path {
        moveTo(-151f, -23f); c(-76f, -31f, 84f, -27f, 155f, -26f)
        lineTo(140f, -17f); c(41f, -9f, -86f, -7f, -144f, -16f); close()
    }
    val boatSheen = path {
        moveTo(-169f, -28f); c(-97f, -5f, 103f, -7f, 174f, -26f)
        c(146f, -12f, 88f, -6f, -11f, -5f); c(-97f, -4f, -139f, -10f, -169f, -28f); close()
    }
    val boatRail = path {
        moveTo(-181f, -79f); c(-181f, -49f, -174f, -31f, -149f, -21f)
        c(-71f, -8f, 86f, -11f, 144f, -24f); q(168f, -30f, 189f, -35f)
    }
    val boatInlay = path {
        moveTo(-177f, -50f); c(-176f, -21f, -159f, -13f, -129f, -11f)
        c(-30f, 0f, 94f, -3f, 148f, -14f)
    }
    val boatKeel = path { moveTo(-131f, -6f); c(-68f, 3f, 81f, 0f, 130f, -5f) }
    val sternInset = path {
        moveTo(-179f, -71f); c(-178f, -50f, -174f, -35f, -163f, -28f)
        c(-174f, -33f, -181f, -48f, -181f, -66f); close()
    }
    val sternEngraving = path {
        moveTo(-177f, -61f); q(-181f, -62f, -179f, -67f)
        moveTo(-175f, -49f); q(-180f, -51f, -177f, -55f)
        moveTo(-171f, -38f); q(-177f, -39f, -174f, -44f)
    }
    val wake = path {
        moveTo(-208f, 4f); c(-187f, -1f, -168f, 6f, -143f, 3f)
        moveTo(-199f, 8f); c(-183f, 4f, -174f, 9f, -156f, 6f)
        moveTo(-130f, 4f); q(-116f, 6f, -96f, 4.5f)
    }
    val rowerFace = path {
        moveTo(-5f, -5f); c(-5f, -11f, 5f, -11f, 6f, -5f)
        lineTo(6.1f, -2.4f); lineTo(8.6f, 0f); lineTo(6.8f, 1.2f)
        q(6.5f, 6f, 2.4f, 6f); q(-4f, 5f, -5f, -5f); close()
    }
    val rowerHair = path {
        moveTo(-5.5f, -1f); c(-9f, -10f, -1f, -13f, 4.7f, -9f)
        q(8f, -7f, 7f, -4.7f); q(2f, -6.5f, -0.4f, -4f)
        lineTo(-2.0f, 0.7f); lineTo(-3f, -2f); close()
    }
    val paddleBlade = path {
        moveTo(-1.1f, 24f); q(-4.2f, 28f, -3.7f, 34f)
        q(-3.1f, 39.5f, 0f, 40.5f); q(3.6f, 39f, 3.7f, 33f)
        q(4f, 28f, 1.2f, 24f); close()
    }
    val paddleBladeLight = path {
        moveTo(-0.8f, 25f); q(-3.0f, 29f, -2.7f, 34f)
        q(-2.3f, 38f, 0f, 39f); lineTo(0f, 25f); close()
    }
    val steersmanDhoti = path {
        moveTo(-6f, -23f); lineTo(7f, -23f); lineTo(10f, -10f)
        lineTo(2f, -7f); lineTo(-7f, -11f); close()
    }
    val steersmanShirt = path {
        moveTo(-6f, -39f); q(0f, -43f, 6f, -38f)
        lineTo(7f, -22f); lineTo(-7f, -22f); close()
    }
    val horseBody = path {
        moveTo(-46f, -58f); c(-47f, -67f, -31f, -73f, -19f, -68f)
        c(-4f, -64f, 7f, -66f, 21f, -65f); c(38f, -64f, 42f, -50f, 31f, -39f)
        c(21f, -31f, 2f, -33f, -14f, -37f); c(-32f, -33f, -49f, -39f, -46f, -58f); close()
    }
    val horseMuscle = path {
        moveTo(-43f, -59f); c(-40f, -68f, -24f, -68f, -21f, -59f)
        c(-15f, -46f, -28f, -40f, -39f, -44f); c(-46f, -47f, -47f, -54f, -43f, -59f); close()
    }
    val horseBelly = path {
        moveTo(-34f, -42f); c(-14f, -41f, 9f, -35f, 28f, -42f)
        c(17f, -30f, -2f, -33f, -16f, -37f); q(-29f, -34f, -34f, -42f); close()
    }
    val horseNeck = path {
        moveTo(7f, -62f); c(18f, -68f, 20f, -81f, 30f, -92f)
        c(37f, -100f, 48f, -96f, 47f, -85f); c(44f, -69f, 40f, -52f, 30f, -39f)
        lineTo(17f, -44f); q(22f, -57f, 7f, -62f); close()
    }
    val horseNeckLight = path {
        moveTo(31f, -89f); c(36f, -94f, 40f, -94f, 41f, -88f)
        c(37f, -77f, 30f, -68f, 26f, -58f); c(26f, -73f, 25f, -79f, 31f, -89f); close()
    }
    val horseMane = path {
        moveTo(43f, -95f); c(28f, -104f, 21f, -88f, 17f, -78f)
        q(12f, -67f, 5f, -64f); lineTo(15f, -62f); lineTo(15f, -69f)
        lineTo(21f, -67f); lineTo(20f, -76f); lineTo(25f, -74f)
        lineTo(25f, -82f); lineTo(30f, -81f); lineTo(31f, -88f)
        q(38f, -94f, 43f, -90f); close()
    }
    val maneStrands = path {
        moveTo(34f, -94f); q(25f, -87f, 21f, -72f)
        moveTo(30f, -92f); q(22f, -85f, 18f, -70f)
        moveTo(38f, -94f); q(31f, -91f, 28f, -85f)
    }
    val horseHead = path {
        moveTo(38f, -94f); lineTo(37f, -103f); q(39f, -107f, 43f, -96f)
        lineTo(46f, -98f); lineTo(47f, -105f); q(51f, -106f, 50f, -94f)
        c(57f, -91f, 58f, -82f, 62f, -78f); lineTo(71f, -73f)
        q(77f, -70f, 73f, -66f); q(70f, -64f, 62f, -67f)
        lineTo(51f, -71f); q(44f, -73f, 43f, -81f)
        q(34f, -86f, 38f, -94f); close()
    }
    val horseMuzzle = path {
        moveTo(63f, -77f); lineTo(72f, -73f); q(77f, -70f, 73f, -66f)
        q(69f, -65f, 62f, -68f); q(60f, -71f, 63f, -77f); close()
    }
    val horseFaceBlaze = path {
        moveTo(48f, -92f); lineTo(51f, -91f); q(53f, -83f, 62f, -76f)
        lineTo(60f, -73f); q(52f, -81f, 48f, -92f); close()
    }
    val horseEarInner = path {
        moveTo(39f, -101f); lineTo(42f, -95f); lineTo(40.5f, -95f); close()
        moveTo(48f, -102f); lineTo(49f, -95f); lineTo(47.5f, -95f); close()
    }
    val horseTail = path {
        moveTo(4f, 0f); c(-8f, -8f, -12f, 5f, -14f, 17f)
        c(-16f, 29f, -25f, 36f, -30f, 34f); c(-22f, 42f, -8f, 33f, -7f, 20f)
        c(-5f, 10f, -5f, 3f, 4f, 3f); close()
    }
    val horseTailLight = path { moveTo(-3f, 1f); c(-13f, 9f, -9f, 29f, -25f, 35f) }
    val saddlecloth = path {
        moveTo(-29f, -67f); q(-8f, -63f, 9f, -66f); lineTo(12f, -41f)
        q(3f, -38f, -5f, -40f); q(-16f, -35f, -29f, -40f); close()
    }
    val saddleTrim = path {
        moveTo(-28f, -65.5f); lineTo(-27.5f, -41f)
        q(-15f, -36f, -5f, -41f); q(4f, -39f, 10f, -42f); lineTo(7.5f, -64f)
    }
    val saddleInset = path { moveTo(-24f, -61f); lineTo(-23.5f, -44f); q(-10f, -40f, 6f, -45f); lineTo(4f, -61f) }
    val horseGirth = path { moveTo(17f, -64f); q(21f, -49f, 18f, -35f) }
    val horseBridle = path {
        moveTo(44f, -94f); lineTo(48f, -90f); lineTo(64f, -73f)
        moveTo(43f, -87f); lineTo(54f, -88f)
        moveTo(61f, -77f); lineTo(68f, -69f)
        moveTo(48f, -90f); q(44f, -73f, 60f, -69f)
    }
    val horseBreastCollar = path { moveTo(24f, -57f); q(25f, -47f, 38f, -39f) }
    val horseShoulder = path { moveTo(28f, -58f); c(40f, -58f, 39f, -41f, 27f, -40f); q(33f, -48f, 28f, -58f); close() }
    val horseHaunchContour = path { moveTo(-29f, -63f); c(-18f, -60f, -19f, -47f, -27f, -43f) }
    val hoof = path { moveTo(-2.4f, -0.7f); lineTo(2.3f, -1f); lineTo(5.4f, 2.5f); lineTo(5.4f, 4f); lineTo(-3.0f, 4f); close() }
    val leafSpring = path { moveTo(-59f, -30f); q(-21f, -17f, 15f, -30f); moveTo(-49f, -28f); q(-21f, -20f, 5f, -28f) }
    val cartBackRail = path { moveTo(-61f, -49f); lineTo(-61f, -67f); q(-23f, -74f, 32f, -66f); lineTo(40f, -48f) }
    val throne = path { moveTo(-43f, -65f); lineTo(-43f, -94f); q(-40f, -105f, -30f, -105f); q(-20f, -105f, -18f, -94f); lineTo(-18f, -65f); close() }
    val throneInset = path { moveTo(-39f, -65f); lineTo(-39f, -94f); q(-30f, -108f, -22f, -94f); lineTo(-22f, -65f); close() }
    val throneCushion = path { moveTo(-43f, -72f); q(-25f, -77f, -7f, -71f); lineTo(-8f, -65f); lineTo(-42f, -65f); close() }
    val cartCurtain = path { moveTo(-49f, -114f); lineTo(-37f, -114f); q(-49f, -96f, -46f, -78f); lineTo(-51f, -71f); close() }
    val cartCurtainFold = path { moveTo(-43f, -113f); q(-49f, -99f, -47f, -84f); moveTo(-47f, -113f); lineTo(-49f, -91f) }
    val cartBody = path {
        moveTo(-63f, -64f); q(-38f, -68f, -10f, -62f); q(22f, -57f, 46f, -64f)
        q(52f, -49f, 47f, -34f); q(5f, -24f, -56f, -33f); q(-64f, -47f, -63f, -64f); close()
    }
    val cartPanel = path { moveTo(-57f, -59f); q(-15f, -57f, 43f, -59f); lineTo(40f, -37f); q(-4f, -30f, -54f, -37f); close() }
    val cartPanelInset = path { moveTo(-53f, -56f); q(-12f, -53f, 38f, -55f); lineTo(36f, -39f); q(-5f, -34f, -51f, -39f); close() }
    val cartTopRail = path { moveTo(-66f, -65f); q(-38f, -69f, -10f, -63f); q(24f, -58f, 51f, -65f) }
    val cartLowerRail = path { moveTo(-57f, -34f); q(-6f, -25f, 47f, -35f) }
    val archMotif = path { moveTo(-6f, 6f); lineTo(-6f, -3f); q(-5f, -7f, 0f, -10f); q(5f, -7f, 6f, -3f); lineTo(6f, 6f) }
    val lotus = path {
        moveTo(0f, 4f); q(-7f, 0f, -5f, -4f); q(-2f, -3f, 0f, 0f)
        q(-3f, -6f, 0f, -8f); q(3f, -6f, 0f, 0f)
        q(2f, -3f, 5f, -4f); q(7f, 0f, 0f, 4f); close()
    }
    val canopy = path { moveTo(-65f, -114f); q(-48f, -128f, -22f, -130f); q(5f, -128f, 23f, -114f); q(-22f, -108f, -65f, -114f); close() }
    val canopyRibs = path {
        moveTo(-22f, -130f); q(-41f, -124f, -48f, -113f)
        moveTo(-22f, -130f); q(-28f, -122f, -29f, -111f)
        moveTo(-22f, -130f); q(-12f, -121f, -9f, -112f)
        moveTo(-22f, -130f); q(0f, -124f, 10f, -113f)
    }
    val canopyRim = path { moveTo(-65f, -114f); q(-22f, -107f, 23f, -114f) }
    val kingCape = path { moveTo(-6f, -93f); q(-16f, -89f, -20f, -67f); q(-15f, -57f, -2f, -60f); lineTo(5f, -85f); close() }
    val kingCapeLight = path { moveTo(-8f, -90f); q(-15f, -77f, -14f, -64f) }
    val kingRobe = path { moveTo(-6f, -91f); q(0f, -95f, 8f, -89f); lineTo(12f, -71f); q(18f, -65f, 23f, -59f); lineTo(-6f, -57f); q(-6f, -75f, -6f, -91f); close() }
    val kingSash = path { moveTo(-4f, -93f); lineTo(0f, -93f); lineTo(12f, -73f); lineTo(8f, -71f); close() }
    val kingFace = path { moveTo(-4f, -4f); q(-2f, -11f, 5f, -7f); q(8f, -5f, 7f, -1f); lineTo(10f, 1f); lineTo(7.5f, 2.1f); q(8f, 8f, 1f, 7f); q(-5f, 5f, -4f, -4f); close() }
    val kingHair = path { moveTo(-4f, 2f); q(-9f, -5f, -2f, -9f); q(6f, -12f, 8f, -5f); lineTo(1f, -6f); lineTo(-1f, 2f); close() }
    val moustache = path { moveTo(5.5f, 2.8f); q(8f, 2f, 8.9f, 4.6f); q(6f, 5f, 4.5f, 3.9f); q(2f, 5.8f, 0.7f, 4.4f); q(2.6f, 2.2f, 5.5f, 2.8f); close() }
    val crown = path { moveTo(-6.0f, -6.5f); lineTo(-8f, -15f); lineTo(-3.2f, -11.2f); lineTo(0.7f, -18f); lineTo(4f, -11.2f); lineTo(9f, -15f); lineTo(7f, -6.5f); close() }
    val crownHighlight = path { moveTo(-5.8f, -7f); lineTo(6.8f, -7f); moveTo(-5f, -12.4f); lineTo(-4f, -9f); moveTo(0.7f, -15.2f); lineTo(1.5f, -11.6f) }
    val driverBody = path { moveTo(-6f, -79f); q(0f, -82f, 6f, -77f); lineTo(7f, -60f); lineTo(12f, -51f); lineTo(-6f, -50f); close() }
    val elephantBody = path {
        moveTo(-59f, -72f); c(-59f, -95f, -32f, -103f, -7f, -97f)
        c(18f, -101f, 42f, -85f, 41f, -59f); c(42f, -33f, 10f, -26f, -17f, -30f)
        c(-43f, -29f, -65f, -45f, -59f, -72f); close()
    }
    val elephantBackLight = path { moveTo(-54f, -76f); c(-50f, -96f, -17f, -99f, 6f, -94f); c(-25f, -93f, -39f, -91f, -54f, -76f); close() }
    val elephantBelly = path { moveTo(-50f, -44f); c(-27f, -32f, 15f, -33f, 34f, -47f); c(26f, -25f, -28f, -23f, -50f, -44f); close() }
    val elephantHead = path { moveTo(26f, -87f); q(35f, -107f, 48f, -94f); q(63f, -88f, 59f, -65f); q(54f, -46f, 34f, -48f); q(19f, -66f, 26f, -87f); close() }
    val elephantTrunk = path { moveTo(-4f, -12f); q(13f, -4f, 11f, 20f); q(11f, 35f, 19f, 34f); q(25f, 33f, 23f, 25f); q(33f, 31f, 26f, 41f); q(15f, 51f, 6f, 36f); q(0f, 25f, 1f, 12f); q(-2f, 2f, -8f, -4f); close() }
    val trunkCreases = path { moveTo(5f, 11f); lineTo(10f, 10f); moveTo(5.7f, 17f); lineTo(10.6f, 16.2f); moveTo(7f, 24f); lineTo(12f, 22.8f); moveTo(10f, 31f); lineTo(14f, 28.9f) }
    val elephantEar = path { moveTo(1f, -22f); c(-18f, -28f, -28f, -7f, -23f, 11f); c(-20f, 27f, -2f, 27f, 6f, 7f); q(12f, -11f, 1f, -22f); close() }
    val elephantEarInset = path { moveTo(-1f, -17f); c(-18f, -19f, -22f, -2f, -17f, 12f); q(-8f, 24f, 0f, 6f); q(7f, -9f, -1f, -17f); close() }
    val elephantEarRim = path { moveTo(-4f, -20f); c(-20f, -20f, -25f, 4f, -17f, 16f); q(-8f, 25f, 1f, 12f) }
    val elephantTusk = path { moveTo(47f, -59f); q(60f, -41f, 73f, -46f); q(70f, -36f, 55f, -43f); q(45f, -48f, 43f, -57f); close() }
    val elephantTuskLine = path { moveTo(47f, -54f); q(57f, -41f, 69f, -43f) }
    val elephantBrow = path { moveTo(41f, -80f); q(46f, -84f, 50f, -79f) }
    val elephantHeadpiece = path { moveTo(36f, -96f); q(47f, -99f, 52f, -86f); lineTo(53f, -73f); q(48f, -75f, 45f, -87f); close() }
    val elephantHeadpieceInset = path { moveTo(40f, -95f); q(47f, -94f, 49f, -86f); lineTo(48f, -83f); q(45f, -91f, 40f, -95f); close() }
    val elephantBlanket = path { moveTo(-53f, -91f); q(-21f, -97f, 17f, -91f); lineTo(18f, -57f); q(-13f, -49f, -53f, -57f); close() }
    val elephantBlanketInset = path { moveTo(-50f, -88f); q(-20f, -92f, 14f, -88f); lineTo(15f, -59f); q(-18f, -53f, -50f, -59f); close() }
    val elephantBlanketBorder = path { moveTo(-46f, -86f); lineTo(-46f, -62f); q(-17f, -57f, 10f, -62f); lineTo(10f, -86f) }
    val howdah = path { moveTo(-39f, -94f); lineTo(-40f, -114f); q(-34f, -123f, -28f, -115f); q(-21f, -128f, -14f, -116f); q(-7f, -126f, -1f, -115f); q(6f, -123f, 10f, -114f); lineTo(9f, -94f); close() }
    val howdahInset = path { moveTo(-36f, -95f); lineTo(-36f, -111f); q(-29f, -117f, -23f, -109f); q(-14f, -119f, -8f, -109f); q(0f, -116f, 6f, -110f); lineTo(5f, -95f); close() }
    val howdahCushion = path { moveTo(-39f, -96f); q(-15f, -101f, 9f, -96f); lineTo(8f, -90f); lineTo(-38f, -90f); close() }
    val mahoutBody = path { moveTo(-5f, -27f); q(1f, -30f, 7f, -25f); lineTo(8f, -5f); lineTo(-7f, -5f); close() }
}
