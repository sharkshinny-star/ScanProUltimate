@file:Suppress("unused")

package com.scanpro.ui.header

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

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
    TigerProwl,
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
    scene: HeaderScene = HeaderScene.RoyalProcession,
    modifier: Modifier = Modifier,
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

/**
 * Interactive live demo header for testing SnakeBoatRace and RoyalProcession.
 * Cycles between SnakeBoatRace and RoyalProcession every 8 seconds, or tap to switch immediately!
 */
@Composable
fun ScanProBoatChariotDemoHeader(
    modifier: Modifier = Modifier,
    palette: ScenePalette = scanProScenePalette(),
) {
    val activeScene = remember { mutableStateOf(HeaderScene.SnakeBoatRace) }
    val transition = rememberInfiniteTransition(label = "BoatChariot demo")
    val progress = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(durationMillis = SCENE_DURATION_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "Pass",
    )
    val lastP = remember { mutableFloatStateOf(0f) }
    if (progress.value < lastP.floatValue) {
        activeScene.value = when(activeScene.value) {
            HeaderScene.SnakeBoatRace -> HeaderScene.RoyalProcession
            HeaderScene.RoyalProcession -> HeaderScene.ArmyMarch
            HeaderScene.ArmyMarch -> HeaderScene.Kathakali
            HeaderScene.Kathakali -> HeaderScene.KiteDuel
            HeaderScene.KiteDuel -> HeaderScene.Dabbawala
            HeaderScene.Dabbawala -> HeaderScene.CamelCaravan
            HeaderScene.CamelCaravan -> HeaderScene.Postman
            HeaderScene.Postman -> HeaderScene.TigerProwl
            HeaderScene.TigerProwl -> HeaderScene.Kambala
            HeaderScene.Kambala -> HeaderScene.BullockCart
            HeaderScene.BullockCart -> HeaderScene.IndianBus
            HeaderScene.IndianBus -> HeaderScene.TractorTrolley
            else -> HeaderScene.SnakeBoatRace
        }
    }
    lastP.floatValue = progress.value
    val scratch = remember { SceneScratch() }
    val interaction = remember { MutableInteractionSource() }
    Canvas(
        modifier
            .height(52.dp)
            .clipToBounds()
            .clickable(interactionSource = interaction, indication = null) {
                activeScene.value = when(activeScene.value) {
                    HeaderScene.SnakeBoatRace -> HeaderScene.RoyalProcession
                    HeaderScene.RoyalProcession -> HeaderScene.ArmyMarch
                    HeaderScene.ArmyMarch -> HeaderScene.Kathakali
                    HeaderScene.Kathakali -> HeaderScene.KiteDuel
                    HeaderScene.KiteDuel -> HeaderScene.Dabbawala
                    HeaderScene.Dabbawala -> HeaderScene.CamelCaravan
                    HeaderScene.CamelCaravan -> HeaderScene.Postman
                    HeaderScene.Postman -> HeaderScene.TigerProwl
                    HeaderScene.TigerProwl -> HeaderScene.Kambala
                    HeaderScene.Kambala -> HeaderScene.BullockCart
                    HeaderScene.BullockCart -> HeaderScene.IndianBus
                    HeaderScene.IndianBus -> HeaderScene.TractorTrolley
                    else -> HeaderScene.SnakeBoatRace
                }
            }
            .clearAndSetSemantics { }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    ) {
        val p = progress.value
        renderScene(sceneTravelX(p, activeScene.value), p, palette, activeScene.value, scratch)
        drawRect(
            Brush.horizontalGradient(0f to Color.Transparent, 0.07f to Color.Black, 0.93f to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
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
        HeaderScene.TigerProwl -> {
            // High-speed savannah predatory chase: deer leaping ahead, tiger in full rotary gallop
            val extent = 280f
            val chaseP = t + sin(t * 18f * TAU) * 0.0032f
            (-extent + (w + 2f * extent) * chaseP) * s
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

fun DrawScope.myScene(x: Float, p: Float, palette: ScenePalette) =
    drawRoyalProcession(x, p, palette)

fun DrawScope.drawSnakeBoatRace(x: Float, p: Float, palette: ScenePalette) =
    renderScene(x, p, palette, HeaderScene.SnakeBoatRace, SceneScratch())

fun DrawScope.drawRoyalProcession(x: Float, p: Float, palette: ScenePalette) =
    renderScene(x, p, palette, HeaderScene.RoyalProcession, SceneScratch())

fun DrawScope.drawArmyMarch(x: Float, p: Float, palette: ScenePalette) =
    renderScene(x, p, palette, HeaderScene.ArmyMarch, SceneScratch())

fun DrawScope.drawKathakali(x: Float, p: Float, palette: ScenePalette) =
    renderScene(x, p, palette, HeaderScene.Kathakali, SceneScratch())

fun DrawScope.drawKiteDuel(x: Float, p: Float, palette: ScenePalette) =
    renderScene(x, p, palette, HeaderScene.KiteDuel, SceneScratch())

fun DrawScope.drawDabbawala(x: Float, p: Float, palette: ScenePalette) =
    renderScene(x, p, palette, HeaderScene.Dabbawala, SceneScratch())

fun DrawScope.drawCamelCaravan(x: Float, p: Float, palette: ScenePalette) =
    renderScene(x, p, palette, HeaderScene.CamelCaravan, SceneScratch())

fun DrawScope.drawPostman(x: Float, p: Float, palette: ScenePalette) =
    renderScene(x, p, palette, HeaderScene.Postman, SceneScratch())

fun DrawScope.drawTigerProwl(x: Float, p: Float, palette: ScenePalette) =
    renderScene(x, p, palette, HeaderScene.TigerProwl, SceneScratch())

fun DrawScope.drawKambala(x: Float, p: Float, palette: ScenePalette) =
    renderScene(x, p, palette, HeaderScene.Kambala, SceneScratch())

fun DrawScope.drawBullockCart(x: Float, p: Float, palette: ScenePalette) =
    renderScene(x, p, palette, HeaderScene.BullockCart, SceneScratch())

fun DrawScope.drawIndianBus(x: Float, p: Float, palette: ScenePalette) =
    renderScene(x, p, palette, HeaderScene.IndianBus, SceneScratch())

fun DrawScope.drawTractorTrolley(x: Float, p: Float, palette: ScenePalette) =
    renderScene(x, p, palette, HeaderScene.TractorTrolley, SceneScratch())

fun DrawScope.drawChariot(x: Float, p: Float, palette: ScenePalette) =
    drawRoyalProcession(x, p, palette)

private const val TAU = 6.283185307f
private const val RAD_TO_DEG = 57.2957795f
private fun cleanProgress(p: Float) = if (p.isFinite()) p.coerceIn(0f, 1f) else 0f
private fun fract(v: Float) = v - kotlin.math.floor(v)
private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun ease(t: Float): Float {
    val q = t.coerceIn(0f, 1f)
    return q * q * (3f - 2f * q)
}
private fun rgba(color: Color, alpha: Float) = color.copy(alpha = color.alpha * alpha.coerceIn(0f, 1f))
private fun o(x: Float, y: Float) = Offset(x, y)
private fun path(block: Path.() -> Unit) = Path().apply(block)
private fun Path.q(cx: Float, cy: Float, x: Float, y: Float) = quadraticBezierTo(cx, cy, x, y)
private fun Path.c(a: Float, b: Float, c: Float, d: Float, e: Float, f: Float) = cubicTo(a,b,c,d,e,f)
private class SceneScratch { val path = Path() }

private object Art {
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
    val tigerOrange = Color(0xFFE67E22)
    val tigerLight = Color(0xFFF39C12)
    val tigerDark = Color(0xFFBA4A00)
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

private object Pens {
    val hairline = Stroke(0.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val fine = Stroke(0.85f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val small = Stroke(1.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val medium = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val bold = Stroke(2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
}

private object Paints {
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

private inline fun DrawScope.placed(
    x: Float = 0f, y: Float = 0f, scale: Float = 1f, rotation: Float = 0f,
    crossinline block: DrawScope.() -> Unit,
) {
    withTransform({
        translate(x,y)
        if (rotation != 0f) rotate(rotation, Offset.Zero)
        if (scale != 1f) scale(scale,scale,Offset.Zero)
    }) { block() }
}

private fun DrawScope.line(color: Color, x1: Float, y1: Float, x2: Float, y2: Float, width: Float = 1.2f) =
    drawLine(color, o(x1,y1), o(x2,y2), width, StrokeCap.Round)
private fun DrawScope.ellipse(color: Color, x: Float, y: Float, rx: Float, ry: Float) =
    drawOval(color, o(x-rx,y-ry), Size(rx*2f,ry*2f))
private fun DrawScope.box(color: Color, x: Float, y: Float, w: Float, h: Float, radius: Float = 2f) =
    drawRoundRect(color,o(x,y),Size(w,h),CornerRadius(radius,radius))

private inline fun DrawScope.curve(
    scratch: SceneScratch, color: Color, stroke: Stroke? = null,
    block: Path.() -> Unit,
) {
    val p = scratch.path
    p.reset(); p.block()
    if (stroke == null) drawPath(p,color) else drawPath(p,color,style=stroke)
}

private inline fun DrawScope.curve(
    scratch: SceneScratch, brush: Brush, stroke: Stroke? = null,
    block: Path.() -> Unit,
) {
    val p = scratch.path
    p.reset(); p.block()
    if (stroke == null) drawPath(p,brush) else drawPath(p,brush,style=stroke)
}

private fun DrawScope.renderScene(
    x: Float, p: Float, palette: ScenePalette, scene: HeaderScene, scratch: SceneScratch,
) {
    if (size.height <= 0f || size.width <= 0f || !x.isFinite()) return
    val s = size.height/156f
    val width = size.width/s
    val t = cleanProgress(p)
    val base = 0.92f*size.height/s
    val dark = palette.ink.luminance() > 0.5f
    clipRect {
        withTransform({ scale(s,s,Offset.Zero) }) {
            environment(width,base,t,palette,dark,scene,scratch)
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
                    HeaderScene.TigerProwl -> tigerProwlWalk(t,palette,dark,scratch)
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
    scene: HeaderScene, s: SceneScratch,
) {
    val haze = if(dark) 0.16f else 0.13f
    // Warm sun or moon with concentric atmospheric halo
    placed(w*0.89f,26f) {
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
    val cloudOffset = (p * 15f) % w
    placed(((w*0.14f + cloudOffset) % w), 34f, 0.82f) {
        ellipse(rgba(palette.soft,0.06f), 0f, 4f, 34f, 5.5f)
        drawPath(Shapes.cloud, rgba(palette.soft, 0.10f))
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
    } else if(scene == HeaderScene.TigerProwl) {
        // High-speed golden Indian Savannah / Ranthambore Grassland
        // 1. Warm sunbaked horizon & rolling savanna ridges
        curve(s, rgba(Art.strawDark, if(dark) 0.18f else 0.28f)) {
            moveTo(0f, base - 14f)
            q(w * 0.25f, base - 28f, w * 0.55f, base - 16f)
            q(w * 0.80f, base - 32f, w, base - 18f)
            lineTo(w, base + 8f); lineTo(0f, base + 8f); close()
        }
        // 2. Distant flat-topped umbrella Acacia thorn trees (silhouettes in parallax)
        repeat(2) { treeIdx ->
            val treeX = (w * (treeIdx * 0.52f + 0.18f)) % w
            placed(treeX, base - 14f) {
                // Slender angled acacia trunk and branch arms
                curve(s, rgba(Art.oliveDark, if(dark) 0.40f else 0.50f), Pens.small) {
                    moveTo(0f, 0f); q(2f, -12f, -3f, -24f)
                    moveTo(-3f, -24f); q(-8f, -30f, -16f, -34f)
                    moveTo(-3f, -24f); q(4f, -29f, 14f, -33f)
                }
                // Wide flat-topped umbrella foliage canopy
                drawOval(rgba(Art.oliveDark, if(dark) 0.35f else 0.45f), o(-24f, -39f), Size(48f, 9f))
                drawOval(rgba(Art.oliveDark, if(dark) 0.30f else 0.40f), o(-18f, -43f), Size(36f, 7f))
            }
        }
        // 3. Savannah ground baseline with sunbaked earth
        line(rgba(Art.sandGold, if(dark) 0.70f else 0.85f), 0f, base, w, base, 2.4f)
        line(rgba(Art.strawDark, if(dark) 0.50f else 0.65f), 0f, base + 2.5f, w, base + 2.5f, 1.4f)
        // 4. High-velocity wind streaks & dust haze slicing horizontally across the plains
        repeat(10) { i ->
            val sx = ((i * 32f - p * 220f) % (w + 40f) + (w + 40f)) % (w + 40f) - 20f
            val sy = base - 6f - (i % 5) * 8f
            val slen = 18f + (i % 3) * 12f
            line(rgba(Art.sandGold, if(dark) 0.25f else 0.35f), sx, sy, sx + slen, sy, 1.0f)
        }
        // 5. Billows of dust kicked up along the ground by racing hooves and paws
        repeat(8) { i ->
            val dx = ((i * 42f - p * 160f) % (w + 50f) + (w + 50f)) % (w + 50f) - 25f
            val dy = base - 2f - (i % 3) * 3f
            val dr = 3.5f + (i % 3) * 2f
            drawCircle(rgba(Art.strawGold, if(dark) 0.20f else 0.30f), dr, o(dx, dy))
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
// SNAKE BOAT REGATTA (CHUNDAN VALLAM)
// Raised ornate stern, tapered bow, rhythmic surge impulse, and singing lead.
// ---------------------------------------------------------------------------

private fun DrawScope.regatta(p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch) {
    val cadence = p * 6f  // Six complete stroke cycles per 8 seconds
    // Back lane boat with depth stagger, clear lane gap and phase lead
    placed(-135f, -36f, 0.78f, 0.18f * sin(TAU * p * 3f + 0.8f)) {
        boat(cadence + 0.22f, p, coral = false, palette = palette, dark = dark, s = s)
    }
    // Near foreground boat with synchronized power-stroke surge
    placed(85f, -1.4f, 1f, 0.16f * sin(TAU * p * 3f)) {
        boat(cadence, p, coral = true, palette = palette, dark = dark, s = s)
    }
}

private fun DrawScope.boat(
    cadence: Float, p: Float, coral: Boolean, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val accent = if(coral) Art.coral else Art.jade
    val trim = if(coral) Art.crimson else Art.jadeDark

    // Realistic water reflection and hull wake
    ellipse(rgba(Art.water, 0.10f), 8f, 2.8f, 165f, 4.2f)
    ellipse(rgba(Art.water, 0.15f), 4f, 2.2f, 142f, 2.4f)
    drawPath(Shapes.wake, rgba(Art.water, 0.45f), style = Pens.small)
    placed(-4f, 3f, 0.94f) {
        drawPath(Shapes.wake, rgba(Art.waterLight, 0.70f), style = Pens.fine)
    }

    // Layered churning hydrodynamic wake trailing from stern
    repeat(6) { i ->
        val wakeAge = fract(p * 5f + i * 0.166f)
        val wx = -180f - wakeAge * 85f
        val wy = 3f + (i % 2) * 2.5f + wakeAge * 3.5f
        val wr = 2.0f + wakeAge * 8f
        val wAlpha = (1f - wakeAge) * (if(dark) 0.45f else 0.60f)
        ellipse(rgba(Art.waterFoam, wAlpha), wx, wy, wr * 1.8f, wr * 0.45f)
        ellipse(rgba(Art.water, wAlpha * 0.7f), wx - 2f, wy, wr * 1.4f, wr * 0.35f)
    }

    // Translucent waterline immersion: makes the hull sit IN the water
    curve(s, rgba(Art.water, if(dark) 0.45f else 0.55f)) {
        moveTo(-150f, -4f); c(-70f, 4f, 60f, 2f, 138f, -3f)
        lineTo(138f, 2f); c(60f, 6f, -70f, 7f, -150f, 2f); close()
    }
    curve(s, rgba(Art.waterFoam, if(dark) 0.35f else 0.50f), Pens.fine) {
        moveTo(-145f, -2.8f); c(-68f, 3.8f, 62f, 2.2f, 135f, -2.5f)
    }

    // Visible wooden interior with cross benches
    drawPath(Shapes.boatInterior, Art.teakDark)
    repeat(9) { i ->
        val px = -115f + i * 29.5f
        line(Art.teakLight, px, -22.7f, px + 12f, -17.5f, 2.2f)
        line(rgba(Art.goldLight, 0.5f), px, -23.2f, px + 12f, -18f, 0.7f)
    }

    // Far-side rowers in background depth
    repeat(7) { i ->
        placed(-95f + i * 30f, -6.5f, 0.90f) {
            rower(cadence - i * 0.010f + 0.035f, i, coral, far = true, s = s)
        }
    }

    // Master steersman balancing the massive amara thuzha oar at stern
    steersman(cadence, p, coral, s)

    // Center rhythm keeper / singer (Vanchipattu lead) clapping and cheering!
    leadSinger(cadence, coral, s)

    // Near-side rowers
    repeat(8) { i ->
        placed(-105f + i * 30f, 0f) {
            rower(cadence - i * 0.010f, i, coral, far = false, s = s)
        }
    }

    // Rich teak hull with golden brass inlays and sheer line
    drawPath(Shapes.boatHull, Paints.boat)
    drawPath(Shapes.boatHull, rgba(Art.goldShade, 0.75f), style = Pens.fine)
    drawPath(Shapes.boatSheen, rgba(Art.goldLight, 0.14f))
    drawPath(Shapes.boatInlay, trim, style = Pens.bold)
    drawPath(Shapes.boatRail, Art.gold, style = Pens.medium)
    placed(0f, -1.0f) {
        drawPath(Shapes.boatRail, rgba(Art.goldLight, 0.95f), style = Pens.fine)
    }
    drawPath(Shapes.boatKeel, rgba(Art.goldLight, 0.4f), style = Pens.fine)

    // Engraved rosettes and brass hull fasteners
    repeat(11) { i ->
        val xx = -112f + i * 23.5f
        val bend = 2.0f * sin((i / 10f) * PI.toFloat())
        line(rgba(Art.teakDark, 0.4f), xx, -15.5f + bend, xx + 4.5f, -7.5f + bend, 0.85f)
        drawCircle(Art.goldLight, 0.85f, o(xx + 2f, -17.2f + bend))
        if(i % 2 == 0) {
            placed(xx + 9f, -11.2f + bend, 0.58f) { rosette(Art.goldLight, trim, 4.2f) }
        }
    }

    // Ornate stern carving (Amaram) with golden finial
    drawPath(Shapes.sternInset, accent)
    drawPath(Shapes.sternEngraving, Art.goldLight, style = Pens.fine)
    ellipse(Art.gold, -176.5f, -76f, 3.4f, 4.8f)
    ellipse(Art.goldLight, -177.0f, -77.2f, 1.2f, 2.2f)

    // Fluttering silk streamers trailing from the towering stern
    val flutter = sin(p * 45f) * 3.5f
    val flutter2 = cos(p * 40f + 1.2f) * 3f
    curve(s, if(coral) Art.crimson else Art.jadeDark, Pens.small) {
        moveTo(-178f, -77f)
        q(-192f, -80f + flutter, -208f, -78f + flutter2)
    }
    curve(s, Art.gold, Pens.fine) {
        moveTo(-177f, -74f)
        q(-190f, -76f + flutter * 0.8f, -204f, -74f + flutter2 * 0.9f)
    }

    // Foreground paddle shafts and rowers' hands
    repeat(8) { i ->
        placed(-105f + i * 30f, 0f) {
            paddleAndHands(cadence - i * 0.010f, i, coral, s)
        }
    }

    // Slicing bow wave wash and airborne spray droplets
    curve(s, rgba(Art.waterLight, 0.85f), Pens.small) {
        moveTo(136f, -3f); c(154f, -7.5f, 168f, -7f, 178f, -2.5f)
        c(186f, 0.5f, 192f, -1.2f, 197f, -3.5f)
    }
    curve(s, rgba(Art.waterFoam, if(dark) 0.75f else 0.98f), Pens.fine) {
        moveTo(144f, -3.8f); q(162f, -8f, 180f, -3f)
    }
    // Bow spray droplets leaping off the knife-edge prow
    repeat(6) { i ->
        val dropletProgress = fract(cadence * 1.5f + i * 0.166f)
        val sprayX = 176f + dropletProgress * 24f + (i % 3) * 3f
        val sprayY = -3f - 12f * dropletProgress * (1f - dropletProgress * 0.85f) - (i % 2) * 2.5f
        val sprayAlpha = (1f - dropletProgress) * 0.9f
        drawCircle(rgba(Art.waterFoam, sprayAlpha), 1.25f - dropletProgress * 0.5f, o(sprayX, sprayY))
        drawCircle(rgba(Art.waterLight, sprayAlpha * 0.6f), 0.7f, o(sprayX - 0.8f, sprayY + 0.8f))
    }
}

/** Leader / singer who stands, claps and keeps the rowing cadence */
private fun DrawScope.leadSinger(cadence: Float, coral: Boolean, s: SceneScratch) {
    val q = fract(cadence)
    val clap = sin(q * TAU)
    placed(12f, -17f) {
        // Dhoti
        curve(s, Art.ivory) {
            moveTo(-4f, -12f); lineTo(5f, -12f); lineTo(7f, 0f); lineTo(-3f, 0f); close()
        }
        line(Art.gold, -4f, -12f, 5f, -12f, 1.2f)
        // Torso
        curve(s, if(coral) Paints.coral else Paints.jade) {
            moveTo(-4f, -28f); q(0f, -31f, 5f, -28f); lineTo(4f, -12f); lineTo(-4f, -12f); close()
        }
        // Head with victory scarf
        box(Art.skin, -1f, -34f, 3.5f, 5f, 1f)
        placed(0f, -37f) {
            drawPath(Shapes.rowerFace, Art.skin)
            drawPath(Shapes.rowerHair, Art.hair)
            line(Art.gold, -5f, -5.5f, 5.5f, -5.5f, 2.5f)
            // Clapping cloth flutter
            curve(s, Art.crimson, Pens.fine) {
                moveTo(-5f, -5f); q(-8f, -7f + clap * 1.5f, -11f, -4f + clap * 2f)
            }
        }
        // Clapping arms swinging up and down in celebration
        val armY = -24f + clap * 3f
        arm(o(-3f, -26f), o(2f, armY), Art.skin, s, -1f, 3.2f)
        arm(o(4f, -26f), o(2f, armY), Art.skin, s, 1f, 3.2f)
        drawCircle(Art.skinLight, 1.6f, o(2f, armY))
    }
}

private data class StrokePose(
    val q: Float, val lean: Float, val px: Float, val py: Float,
    val dx: Float, val dy: Float, val lift: Float,
)

private fun strokePose(cycle: Float): StrokePose {
    val q = fract(cycle)
    val power = q < 0.60f
    val a: Float
    val lift: Float
    if(power) {
        a = mix(36f, -29f, ease(q / 0.60f))
        lift = 0f
    } else {
        val r = (q - 0.60f) / 0.40f
        a = mix(-29f, 36f, ease(r))
        lift = 11f * sin(PI.toFloat() * r)
    }
    val rad = a / RAD_TO_DEG
    val dx = sin(rad)
    val dy = cos(rad)
    val lean = a / 36f * 4.7f
    return StrokePose(q, lean, 6f + lean * 0.43f, -1.5f - 32f * dy - lift, dx, dy, lift)
}

private fun DrawScope.rower(cycle: Float, index: Int, coral: Boolean, far: Boolean, s: SceneScratch) {
    val a = strokePose(cycle)
    val skin = if(index % 3 == 0) Art.skinDeep else if(index % 3 == 1) Art.skin else Art.skinLight
    val shirt = if(coral) Paints.coral else Paints.jade

    curve(s, Art.ivory) {
        moveTo(-5f, -23f); q(1f, -25f, 7f, -22f); lineTo(13f, -18f)
        lineTo(11f, -14f); lineTo(-5f, -16f); close()
    }
    line(Art.ivoryShade, 1f, -22f, 8f, -17f, 0.9f)
    line(skin, 8f, -17.5f, 15f, -15.4f, 3f)

    val body = s.path
    body.reset(); body.moveTo(-5f, -22f)
    body.cubicTo(-5f, -30f, a.lean - 8f, -36f, a.lean - 5f, -42f)
    body.quadraticBezierTo(a.lean + 0.5f, -46f, a.lean + 7f, -41f)
    body.lineTo(6f, -22f); body.close()
    drawPath(body, shirt)

    curve(s, rgba(if(coral) Art.coralDark else Art.jadeDark, 0.40f)) {
        moveTo(a.lean - 4f, -40f); lineTo(-4f, -23f); lineTo(0f, -23f)
        lineTo(a.lean, -39f); close()
    }
    line(Art.ivory, a.lean - 3f, -42f, a.lean + 4f, -40.5f, 1.1f)
    line(Art.ivoryShade, -3f, -23f, 5f, -23f, 1.2f)
    box(skin, a.lean - 1.0f, -48f, 4.0f, 6f, 1f)
    placed(a.lean, -50.5f, 1f, -2.8f * a.lean / 4.7f) {
        drawPath(Shapes.rowerFace, skin)
        drawPath(Shapes.rowerHair, Art.hair)
        line(if(coral) Art.crimson else Art.jadeDark, -5.0f, -6.2f, 5.8f, -5.5f, 2.8f)
        line(Art.ivory, -4f, -6.7f, 4.7f, -6.0f, 0.65f)
        curve(s, if(coral) Art.crimson else Art.jadeDark, Pens.medium) {
            moveTo(-4.8f, -5.8f); q(-9f, -5f, -10f, -2.0f + sin(cycle * TAU) * 1.4f)
        }
        ellipse(Art.hair, 5.5f, -1.2f, 0.7f, 0.8f)
        ellipse(Art.skinLight, -0.4f, -0.2f, 1.1f, 1.55f)
        line(Art.skinDark, 4.3f, 3.3f, 6.2f, 3.0f, 0.6f)
        if(index % 3 == 1) line(Art.hair, 3.9f, 2.1f, 6.6f, 2.0f, 0.75f)
    }
    if(far) paddleAndHands(cycle, index, coral, s, far = true)
}

private fun DrawScope.paddleAndHands(
    cycle: Float, index: Int, coral: Boolean, s: SceneScratch, far: Boolean = false,
) {
    val a = strokePose(cycle)
    val skin = if(index % 3 == 0) Art.skinDeep else if(index % 3 == 1) Art.skin else Art.skinLight
    placed(a.px, a.py, 1f, -atan2(a.dx, a.dy) * RAD_TO_DEG) {
        line(Art.teakDark, 0f, -12.0f, 0f, 34f, 2.4f)
        line(Art.teakLight, -0.45f, -11.5f, -0.45f, 29f, 1.5f)
        drawPath(Shapes.paddleBlade, Art.goldShade)
        drawPath(Shapes.paddleBladeLight, Art.teakLight)
        line(Art.goldLight, -0.3f, 26.5f, -0.3f, 36f, 0.8f)
        line(Art.ivory, -1.8f, -11.2f, 1.8f, -11.2f, 1.5f)
    }
    val h1 = o(a.px - 8f * a.dx, a.py - 8f * a.dy)
    val h2 = o(a.px + 7.5f * a.dx, a.py + 7.5f * a.dy)
    arm(o(a.lean - 3f, -39f), h1, skin, s, -1f, 3.4f)
    arm(o(a.lean + 5f, -38f), h2, skin, s, 1f, 3.8f)
    drawCircle(Art.skinLight, 1.6f, h1)
    drawCircle(Art.skinLight, 1.7f, h2)

    // Dynamic water splash & frothing ripples at blade entry point
    if(!far && a.q < 0.60f) {
        val bx = a.px + 32f * a.dx
        val entry = (1f - a.q / 0.22f).coerceIn(0f, 1f)
        ellipse(rgba(Art.water, 0.45f * (1f - a.q)), bx, -0.2f, 4.8f + 7f * a.q, 0.85f)
        if(entry > 0f) {
            curve(s, rgba(Art.waterFoam, 0.95f * entry), Pens.small) {
                moveTo(bx - 2f, 0f); q(bx - 5f, -7f * entry, bx - 8f, -3.5f * entry)
                moveTo(bx + 1f, 0f); q(bx + 4.5f, -5f * entry, bx + 7f, -2.5f * entry)
            }
            drawCircle(rgba(Art.waterLight, entry * 0.75f), 1.1f, o(bx - 6.5f, -5.5f * entry))
            drawCircle(rgba(Art.waterFoam, entry * 0.8f), 0.85f, o(bx + 5.5f, -4f * entry))
        }
    }
}

private fun DrawScope.arm(root: Offset, hand: Offset, color: Color, s: SceneScratch, bend: Float, width: Float) {
    val elbow = o(mix(root.x, hand.x, 0.48f) + bend * 3.5f, mix(root.y, hand.y, 0.48f) + 3f)
    curve(s, color, Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)) {
        moveTo(root.x, root.y); q(elbow.x, elbow.y, hand.x, hand.y)
    }
    curve(s, rgba(Art.skinLight, 0.55f), Pens.fine) {
        moveTo(root.x - 0.5f, root.y - 0.7f); q(elbow.x - 0.4f, elbow.y - 0.7f, hand.x - 0.4f, hand.y - 0.6f)
    }
}

private fun DrawScope.steersman(cadence: Float, p: Float, coral: Boolean, s: SceneScratch) {
    placed(-137f, -18f, 1f, -1.2f * sin(cadence * TAU)) {
        line(Art.skinDark, -4f, -13f, -7f, 0f, 4.1f)
        line(Art.skin, -0.2f, -13f, 8f, -1f, 4.2f)
        drawPath(Shapes.steersmanDhoti, Art.ivory)
        line(Art.ivoryShade, -3f, -19f, 1f, -10f, 0.8f)
        drawPath(Shapes.steersmanShirt, if(coral) Paints.coral else Paints.jade)
        box(Art.skin, -1f, -43f, 3.4f, 5f, 1f)
        placed(0f, -46f) {
            drawPath(Shapes.rowerFace, Art.skin)
            drawPath(Shapes.rowerHair, Art.hair)
            line(Art.ivory, -5f, -6f, 5.5f, -5.5f, 2.8f)
            ellipse(Art.hair, 5.5f, -1f, 0.7f, 0.8f)
        }
        val sway = 3f * sin(TAU * cadence)
        line(Art.teakLight, 9f, -39f, -35f + sway, 13f, 2.5f)
        line(Art.goldShade, -32f + sway, 10f, -38f + sway, 17f, 4.8f)
        arm(o(-3f, -35f), o(6f, -35.4f), Art.skin, s, 1f, 3.6f)
        arm(o(4f, -34f), o(-2f, -25f), Art.skin, s, -1f, 3.8f)
        drawCircle(Art.skinLight, 1.7f, o(6f, -35.4f))
        drawCircle(Art.skinLight, 1.7f, o(-2f, -25f))
    }
}

// ---------------------------------------------------------------------------
// ROYAL PROCESSION
// Royal Chariot, twin galloping horses, ceremonial escort elephant, and king.
// ---------------------------------------------------------------------------

private fun DrawScope.procession(
    distance: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    // Armed Royal Soldiers marching in disciplined formation behind the elephant
    // Soldier 2 (middle rank, background depth offset)
    placed(-350f, -3.5f, 0.84f) {
        indianSoldier(distance / 0.84f, p, palette, dark, s, saffron = false, phase = 0.50f)
    }
    // Soldier 3 (rearguard, foreground depth)
    placed(-385f, 0f, 0.88f) {
        indianSoldier(distance / 0.88f, p, palette, dark, s, saffron = true, phase = 0.25f)
    }
    // Soldier 1 (lead guard behind elephant, foreground depth)
    placed(-315f, 0f, 0.88f) {
        indianSoldier(distance / 0.88f, p, palette, dark, s, saffron = true, phase = 0.0f)
    }

    // Escort elephant placed majestically in the procession
    placed(-220f, 0f, 0.91f) { elephant(distance / 0.91f, p, palette, dark, s) }

    // Far horse, drawbar, and far chariot wheel
    placed(144f, -5f, 0.91f) { horse(distance / 0.91f, p, chestnut = false, far = true, s = s, phase = 0.47f) }

    // Gold drawbar connecting carriage to harness
    curve(s, Art.goldShade, Pens.bold) {
        moveTo(-14f, -30f); q(49f, -35f, 117f, -50f)
    }
    curve(s, Art.goldLight, Pens.fine) {
        moveTo(-12f, -31.2f); q(52f, -36f, 117f, -51.2f)
    }

    // Royal Chariot
    placed(-67f, 0f) { chariot(distance, p, palette, dark, s) }

    // Near horse
    placed(98f, 0f) { horse(distance, p, chestnut = true, far = false, s = s, phase = 0f) }

    // Reins connecting driver's hands to horse bridles with dynamic vibration sag
    val head = horseBob(distance, 0f) - 6f
    val farHead = (horseBob(distance / 0.91f, 0.47f) - 6f) * 0.91f
    val sag = 1.2f * sin(TAU * p * 4.5f)
    curve(s, Art.chestnutDark, Pens.small) {
        moveTo(-22f, -81f); c(18f, -63f + sag, 103f, -66f, 163f, -73f + head)
        moveTo(-22f, -79f); c(30f, -64f + sag, 125f, -64f, 203f, -71.4f + farHead)
    }
    curve(s, rgba(Art.goldLight, 0.75f), Pens.fine) {
        moveTo(-22f, -82f); c(20f, -64f + sag, 103f, -67f, 163f, -74f + head)
    }

    // Main leather traces
    curve(s, Art.chestnutDark, Pens.medium) {
        moveTo(-23f, -34f); q(33f, -33f, 119f, -48f)
    }
    line(Art.gold, 115f, -50f, 122f, -46f, 2.2f)
}

private fun horseCycle(distance: Float, offset: Float) = fract(distance * 0.62f / 36f + offset)
private fun horseBob(distance: Float, offset: Float) = -0.75f + 0.75f * cos(TAU * horseCycle(distance, offset) * 2f)

private fun DrawScope.horse(
    distance: Float, p: Float, chestnut: Boolean, far: Boolean, s: SceneScratch, phase: Float,
) {
    val coat = if(chestnut) Art.chestnut else Art.pearl
    val shade = if(chestnut) Art.chestnutDark else Art.pearlShade
    val light = if(chestnut) Art.chestnutLight else Art.ivory
    val mane = if(chestnut) Art.hair else Art.pearlDark
    val brush = if(chestnut) Paints.chestnut else Paints.pearl
    val bob = horseBob(distance, phase) - 6f

    // Dynamic ground shadow and hoof dust puffs
    ellipse(rgba(Art.ink, if(far) 0.055f else 0.09f), 0f, 1.2f, 62f, 2.2f)
    if (!far) {
        repeat(3) { i ->
            val dustAge = fract(p * 7f + i * 0.33f)
            val dustX = -28f - dustAge * 22f
            val dustY = -2f - dustAge * 6f
            drawCircle(rgba(shade, (1f - dustAge) * 0.25f), (1f + dustAge * 3.5f), o(dustX, dustY))
        }
    }

    // Far legs
    horseLeg(-31f, -43f + bob, distance, phase + 0.5f, false, shade, light, s, true)
    horseLeg(29f, -44f + bob, distance, phase + 0.25f, true, shade, light, s, true)

    placed(0f, bob) {
        // Flowing horse tail with wind flutter
        val tailFlutter = sin(TAU * p * 5f + phase * TAU) * 6f
        placed(-43f, -58f, 1f, 4.5f * sin(TAU * p * 4f + phase * TAU) + tailFlutter * 0.5f) {
            drawPath(Shapes.horseTail, mane)
            drawPath(Shapes.horseTailLight, rgba(light, 0.40f), style = Pens.fine)
        }

        drawPath(Shapes.horseBody, brush)
        drawPath(Shapes.horseBody, rgba(shade, 0.30f), style = Pens.fine)
        drawPath(Shapes.horseMuscle, rgba(light, 0.32f))
        drawPath(Shapes.horseBelly, rgba(shade, 0.28f))

        // Neck, mane with flowing strands, and sculpted head
        drawPath(Shapes.horseNeck, brush)
        drawPath(Shapes.horseNeckLight, rgba(light, 0.35f))

        // Multi-strand wind-blown mane
        drawPath(Shapes.horseMane, mane)
        val maneFlutter = sin(TAU * p * 6f + phase * 2f) * 1.5f
        placed(maneFlutter, 0f) {
            drawPath(Shapes.maneStrands, rgba(light, 0.40f), style = Pens.fine)
        }

        drawPath(Shapes.horseHead, brush)
        drawPath(Shapes.horseHead, rgba(shade, 0.30f), style = Pens.fine)
        drawPath(Shapes.horseMuzzle, if(chestnut) Art.chestnutLight else Art.ivoryShade)
        drawPath(Shapes.horseFaceBlaze, if(chestnut) Art.ivory else rgba(Color.White, 0.7f))
        drawPath(Shapes.horseEarInner, rgba(if(chestnut) Art.crimsonDark else Art.chestnutLight, 0.5f))

        // Expressive eyes with glint
        ellipse(Art.hair, 51.3f, -83.7f, 1.25f, 1.1f)
        drawCircle(Art.ivory, 0.45f, o(51.6f, -84.0f))
        line(shade, 49.6f, -86.3f, 52.5f, -85.7f, 0.85f)
        ellipse(Art.hair, 68.7f, -71.6f, 1.05f, 0.75f)
        line(shade, 63f, -67.5f, 69.0f, -67.9f, 0.85f)

        // Embroidered ceremonial saddlecloth with gold trims and rosettes
        drawPath(Shapes.saddlecloth, if(chestnut) Art.crimson else Art.jade)
        drawPath(Shapes.saddleTrim, Art.gold, style = Pens.medium)
        drawPath(Shapes.saddleInset, rgba(Art.ivory, 0.22f), style = Pens.fine)
        placed(-10f, -52f, 1f) {
            rosette(Art.goldLight, if(chestnut) Art.crimsonDark else Art.jadeDark, 7.2f)
        }
        repeat(5) { i ->
            val xx = -26f + i * 7.4f
            line(Art.gold, xx, -39.0f, xx, -36.1f, 0.9f)
            drawCircle(Art.goldLight, 0.85f, o(xx, -35.8f))
        }

        // Leather girth and brass buckles
        drawPath(Shapes.horseGirth, Art.chestnutDark, style = Pens.bold)
        box(Art.gold, 18.7f, -51f, 4.7f, 5.0f, 1f)
        box(Art.chestnutDark, 20.0f, -49.7f, 2.1f, 2.3f, 0.4f)

        // Bridle, bit and breastplate
        drawPath(Shapes.horseBridle, Art.chestnutDark, style = Pens.medium)
        placed(0f, -0.4f) { drawPath(Shapes.horseBridle, Art.gold, style = Pens.fine) }
        drawCircle(Art.goldLight, 2.3f, o(63.4f, -72.6f))
        drawCircle(Art.chestnutDark, 1.1f, o(63.4f, -72.6f))
        drawPath(Shapes.horseBreastCollar, Art.gold, style = Pens.bold)
        drawPath(Shapes.horseBreastCollar, Art.crimson, style = Pens.small)
        repeat(4) { i ->
            val xx = 26.5f + i * 3.0f
            val yy = -53.3f + i * 3.6f
            drawCircle(Art.goldLight, 1.35f, o(xx, yy))
        }
        // Forehead rosette
        placed(46.5f, -91.2f) { rosette(Art.goldLight, Art.crimson, 3.2f) }
    }

    // Near legs
    horseLeg(-30f, -43f + bob, distance, phase, false, coat, light, s, false)
    horseLeg(29f, -44f + bob, distance, phase + 0.75f, true, coat, light, s, false)

    placed(0f, bob) {
        drawPath(Shapes.horseShoulder, rgba(light, 0.22f))
        drawPath(Shapes.horseHaunchContour, rgba(shade, 0.5f), style = Pens.fine)
    }
}

private fun DrawScope.horseLeg(
    rootX: Float, rootY: Float, distance: Float, offset: Float, front: Boolean,
    coat: Color, light: Color, s: SceneScratch, far: Boolean,
) {
    val q = horseCycle(distance, offset)
    val support = 0.62f
    val swing = if(q < support) 0f else (q - support) / (1f - support)
    val footX = rootX + if(q < support) mix(18f, -18f, q / support) else mix(-18f, 18f, ease(swing))
    val footY = -4.0f - if(q < support) 0f else 10f * sin(PI.toFloat() * swing)
    val root = o(rootX, rootY)
    val foot = o(footX, footY)

    val dX = foot.x - root.x; val dY = foot.y - root.y
    val raw = sqrt(dX * dX + dY * dY).coerceAtLeast(0.001f)
    val d = min(raw, 50.3f)
    val l1 = 25f; val l2 = 25.5f
    val along = (l1 * l1 - l2 * l2 + d * d) / (2f * d)
    val rise = sqrt(max(0f, l1 * l1 - along * along))
    val bend = if(front) -1f else 1f
    val knee = o(root.x + dX / raw * along - dY / raw * rise * bend, root.y + dY / raw * along + dX / raw * rise * bend)

    taperedBone(root, knee, if(front) 4.1f else 5.9f, 2.9f, coat, s)
    taperedBone(knee, foot, 2.9f, 1.65f, coat, s)
    ellipse(coat, knee.x, knee.y, 2.9f, 2.9f)
    line(rgba(light, if(far) 0.22f else 0.65f), knee.x - 0.7f, knee.y + 1f, foot.x - 0.7f, foot.y - 1f, 1.05f)

    val sockY = mix(knee.y, foot.y, 0.67f)
    val sockX = mix(knee.x, foot.x, 0.67f)
    taperedBone(o(sockX, sockY), foot, 2.1f, 1.9f, Art.ivory, s)

    val angle = if(q < support) 0f else -12f * sin(PI.toFloat() * swing)
    placed(foot.x, foot.y, 1f, angle) {
        drawPath(Shapes.hoof, Art.hoof)
        line(rgba(Art.chrome, 0.65f), -2.4f, 1.2f, 2.6f, 1.0f, 0.75f)
    }
}

private fun DrawScope.taperedBone(a: Offset, b: Offset, ra: Float, rb: Float, color: Color, s: SceneScratch) {
    val dx = b.x - a.x; val dy = b.y - a.y
    val length = sqrt(dx * dx + dy * dy).coerceAtLeast(0.001f)
    val nx = -dy / length; val ny = dx / length
    curve(s, color) {
        moveTo(a.x + nx * ra, a.y + ny * ra)
        lineTo(b.x + nx * rb, b.y + ny * rb)
        q(b.x + dx / length * rb, b.y + dy / length * rb, b.x - nx * rb, b.y - ny * rb)
        lineTo(a.x - nx * ra, a.y - ny * ra)
        q(a.x - dx / length * ra, a.y - dy / length * ra, a.x + nx * ra, a.y + ny * ra)
        close()
    }
    drawPath(s.path, rgba(Art.chestnutDark, 0.22f), style = Pens.fine)
}

private fun DrawScope.chariot(distance: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch) {
    val bounce = 0.75f * sin(TAU * p * 6f)
    ellipse(rgba(palette.soft, 0.14f), -12f, 0.9f, 88f, 2.6f)

    // Far wheel rolling
    placed(-46f, -20f) { wheel(distance, 20f, true) }
    placed(41f, -18f) { wheel(distance, 18f, true) }

    placed(0f, bounce) {
        // Chassis & leaf spring suspension
        line(Art.goldDark, -59f, -28f, 54f, -28f, 4.2f)
        drawPath(Shapes.leafSpring, Art.goldShade, style = Pens.bold)
        placed(0f, -2.3f) { drawPath(Shapes.leafSpring, Art.goldLight, style = Pens.fine) }
        drawPath(Shapes.cartBackRail, Art.goldShade, style = Pens.bold)

        // Golden throne pillars
        line(Art.goldShade, -52f, -112f, -52f, -52f, 3.8f)
        line(Art.goldLight, -53f, -112f, -53f, -52f, 1.2f)
        line(Art.goldShade, 10f, -112f, 10f, -53f, 3.8f)
        line(Art.goldLight, 9f, -112f, 9f, -53f, 1.2f)
        drawPath(Shapes.throne, Art.gold)
        drawPath(Shapes.throneInset, Art.jadeDark)
        drawPath(Shapes.throneCushion, Paints.jade)

        // Silk curtains
        drawPath(Shapes.cartCurtain, Art.crimsonDark)
        drawPath(Shapes.cartCurtainFold, Art.crimsonLight, style = Pens.fine)

        placed(-18f, 0f) { king(p, s) }
        placed(40f, -3f) { driver(p, s) }

        // Carved royal chariot body & inlays
        drawPath(Shapes.cartBody, Paints.cart)
        drawPath(Shapes.cartBody, Art.goldShade, style = Pens.medium)
        drawPath(Shapes.cartPanel, Art.jadeDark)
        drawPath(Shapes.cartPanelInset, Art.jade)
        drawPath(Shapes.cartTopRail, Art.goldLight, style = Pens.bold)
        drawPath(Shapes.cartLowerRail, Art.gold, style = Pens.medium)

        // Arched lotus medallions
        repeat(5) { i ->
            placed(-47f + i * 16.0f, -46f, 0.86f) {
                drawPath(Shapes.archMotif, Art.gold, style = Pens.small)
                drawPath(Shapes.lotus, Art.goldLight)
                drawCircle(Art.crimson, 1.2f, o(0f, -1f))
            }
        }
        repeat(13) { i ->
            drawCircle(Art.goldLight, 0.8f, o(-57f + i * 7.5f, -33.4f))
        }

        // Royal scroll case
        placed(-58f, -65f, 0.74f, -16f) {
            box(Art.ivory, -4f, -9f, 9f, 18f, 2f)
            line(Art.ivoryShade, -1f, -6f, -1f, 6f, 0.9f)
            box(Art.crimson, -4.5f, -1.5f, 10f, 3f, 0.8f)
            drawCircle(Art.gold, 1.8f, o(0.5f, 0f))
        }

        // Canopy with ribs and swaying bead fringe
        drawPath(Shapes.canopy, Paints.canopy)
        drawPath(Shapes.canopyRibs, Art.goldLight, style = Pens.small)
        drawPath(Shapes.canopyRim, Art.gold, style = Pens.bold)

        repeat(10) { i ->
            val xx = -58f + i * 8f
            val sway = 1.2f * sin(TAU * p * 5f + i * 0.45f)
            line(Art.gold, xx, -113f, xx + sway, -107.5f, 0.9f)
            drawCircle(Art.goldLight, 1.4f, o(xx + sway, -106.8f))
        }

        // Royal finial & twin-tailed waving silk pennant on canopy peak
        line(Art.goldShade, -22f, -129f, -22f, -137f, 1.8f)
        ellipse(Art.gold, -22f, -136.5f, 2.4f, 3.2f)
        drawCircle(Art.goldLight, 0.9f, o(-22.5f, -137.1f))

        val flagFlutter = sin(p * 35f) * 2.8f
        val flagFlutter2 = cos(p * 32f) * 2.5f
        curve(s, Art.crimson) {
            moveTo(-22f, -135f)
            q(-36f, -137f + flagFlutter, -48f, -134f + flagFlutter2)
            lineTo(-42f, -130f + flagFlutter)
            lineTo(-48f, -126f + flagFlutter2)
            q(-35f, -127f + flagFlutter, -22f, -129f)
            close()
        }
        line(Art.goldLight, -22f, -132f, -44f, -130f + flagFlutter, 0.8f)

        // Front and rear terminals
        drawArc(Art.gold, -30f, 270f, false, o(40f, -66f), Size(12f, 12f), style = Pens.bold)
        drawArc(Art.gold, 120f, 250f, false, o(-68f, -66f), Size(11f, 11f), style = Pens.bold)
    }

    // Near wheel rolling with specular glints
    placed(-30f, -23f) { wheel(distance, 23f, false) }
    placed(39f, -20f) { wheel(distance, 20f, false) }
}

private fun DrawScope.wheel(distance: Float, r: Float, far: Boolean) {
    val angle = distance / r * RAD_TO_DEG
    drawCircle(if(far) Art.goldDark else Art.charcoal, r, Offset.Zero)
    drawCircle(Art.goldShade, r - 1.6f, Offset.Zero)
    drawCircle(Art.goldLight, r - 3.1f, Offset.Zero)
    drawCircle(if(far) Art.teakDark else Art.teak, r - 4.8f, Offset.Zero)
    placed(rotation = angle) {
        repeat(12) { i ->
            val a = i * TAU / 12f
            line(Art.goldShade, cos(a) * 3.2f, sin(a) * 3.2f, cos(a) * (r - 4.7f), sin(a) * (r - 4.7f), 2.6f)
            line(Art.goldLight, cos(a) * 4f - 0.25f, sin(a) * 4f - 0.25f, cos(a) * (r - 5.5f) - 0.25f, sin(a) * (r - 5.5f) - 0.25f, 1.15f)
            drawCircle(Art.goldLight, 0.85f, o(cos(a) * (r - 2.3f), sin(a) * (r - 2.3f)))
        }
    }
    drawCircle(Art.goldShade, 5.2f, Offset.Zero)
    drawCircle(Art.gold, 4.3f, Offset.Zero)
    drawCircle(Art.crimson, 2.6f, Offset.Zero)
    drawCircle(Art.goldLight, 0.95f, o(-1f, -1.1f))
    drawArc(rgba(Art.ivory, 0.75f), 205f, 95f, false, o(-r + 1.1f, -r + 1.1f), Size(2f * r - 2.2f, 2f * r - 2.2f), style = Pens.fine)
}

private fun DrawScope.king(p: Float, s: SceneScratch) {
    drawPath(Shapes.kingCape, Art.crimson)
    drawPath(Shapes.kingCapeLight, Art.crimsonLight, style = Pens.fine)
    drawPath(Shapes.kingRobe, Paints.jade)
    drawPath(Shapes.kingSash, Art.goldLight)
    line(Art.gold, -6f, -76f, 9f, -73f, 1.9f)
    box(Art.skin, -1.6f, -97f, 5.4f, 7f, 1f)
    placed(0f, -102f) {
        drawPath(Shapes.kingFace, Art.skinLight)
        drawPath(Shapes.kingHair, Art.hair)
        ellipse(Art.hair, 5.2f, -0.8f, 0.9f, 0.8f)
        drawPath(Shapes.moustache, Art.hair)
        ellipse(Art.skin, 0f, 0f, 1.1f, 1.6f)
        drawCircle(Art.gold, 1f, o(0.2f, 2.8f))
        line(Art.crimson, 2.8f, -4.7f, 3.0f, -2.3f, 0.8f)

        // Crown with sparkling ruby and emerald jewels
        drawPath(Shapes.crown, Art.gold)
        drawPath(Shapes.crownHighlight, Art.goldLight, style = Pens.fine)
        drawCircle(Art.jade, 1.35f, o(1.2f, -8.8f))
        drawCircle(Art.crimson, 0.95f, o(-3.5f, -8.5f))
        drawCircle(Art.crimson, 0.95f, o(5.4f, -8.5f))
    }
    arm(o(8f, -87f), o(21f, -74f), Art.jade, s, 1f, 5.2f)
    line(Art.goldLight, 16f, -78f, 19f, -80f, 1.9f)
    ellipse(Art.skinLight, 22f, -73.5f, 3.0f, 2.1f)
    arm(o(-5f, -87f), o(-10f, -72f), Art.jade, s, -1f, 4.8f)
    ellipse(Art.skinLight, -10f, -71f, 2.6f, 2f)
    curve(s, Art.gold, Pens.bold) { moveTo(-13f, -69f); q(0f, -76f, 26f, -70f) }
    repeat(3) { i -> drawCircle(Art.goldLight, 0.9f, o(1.5f, -84f + i * 4f)) }
}

private fun DrawScope.driver(p: Float, s: SceneScratch) {
    drawPath(Shapes.driverBody, Art.ivory)
    line(Art.gold, -7f, -58f, 5f, -58f, 1.8f)
    box(Art.skin, -0.8f, -83f, 3.7f, 5f, 1f)
    placed(0f, -87f, 0.83f) {
        drawPath(Shapes.rowerFace, Art.skin)
        drawPath(Shapes.rowerHair, Art.hair)
        ellipse(Art.crimson, 0f, -6.4f, 7f, 3.5f)
        line(Art.goldLight, -5f, -7f, 4f, -5.8f, 1f)
        ellipse(Art.hair, 5.5f, -1f, 0.8f, 0.8f)
    }
    arm(o(2f, -76f), o(5f, -78f), Art.skin, s, 1f, 3.6f)
    arm(o(-4f, -76f), o(7f, -77f), Art.skin, s, -1f, 3.3f)
    line(Art.crimson, -5f, -78f, 1f, -63f, 3f)
    line(Art.goldLight, -5.5f, -78f, 0.5f, -63f, 0.8f)
}

private fun DrawScope.elephant(
    distance: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val bob = 0.65f * sin(TAU * p * 4f)
    ellipse(rgba(palette.soft, 0.12f), 1f, 1.2f, 78f, 2.8f)

    elephantLeg(-35f, distance, 0.5f, Art.slateDark, s)
    elephantLeg(30f, distance, 0.0f, Art.slateDark, s)

    placed(0f, bob) {
        // Tail with tuft
        val tailSway = 2.5f * sin(TAU * p * 3.5f)
        curve(s, Art.slateDark, Pens.bold) {
            moveTo(-57f, -59f); q(-70f, -44f, -68f + tailSway, -22f)
        }
        ellipse(Art.slateDark, -68f + tailSway, -21f, 2.6f, 4.6f)

        drawPath(Shapes.elephantBody, Paints.elephant)
        drawPath(Shapes.elephantBackLight, rgba(Art.slateLight, 0.38f))
        drawPath(Shapes.elephantBelly, rgba(Art.slateDark, 0.28f))

        // Head, ear and swaying trunk with curl
        drawPath(Shapes.elephantHead, Paints.elephant)
        val trunkSwing = 3.2f * sin(TAU * p * 3f + 0.8f)
        placed(51f, -66f, 1f, trunkSwing) {
            drawPath(Shapes.elephantTrunk, Paints.elephant)
            drawPath(Shapes.trunkCreases, rgba(Art.slateDark, 0.68f), style = Pens.fine)
        }
        val earFlap = 2.2f * sin(TAU * p * 2.5f)
        placed(25f, -65f, 1f, earFlap) {
            drawPath(Shapes.elephantEar, Art.slate)
            drawPath(Shapes.elephantEarInset, rgba(Art.slateLight, 0.5f))
            drawPath(Shapes.elephantEarRim, rgba(Art.slateDark, 0.6f), style = Pens.fine)
        }

        // Tusk with gold band
        drawPath(Shapes.elephantTusk, Art.ivory)
        drawPath(Shapes.elephantTuskLine, Art.ivoryShade, style = Pens.fine)
        line(Art.gold, 52f, -52f, 54f, -48f, 1.5f)

        ellipse(Art.ink, 45.5f, -75f, 1.7f, 1.45f)
        drawCircle(Art.ivory, 0.55f, o(46.0f, -75.4f))
        drawPath(Shapes.elephantBrow, rgba(Art.slateDark, 0.72f), style = Pens.small)

        // Ornate Nettipattam (gold forehead caparison with cascading beads)
        drawPath(Shapes.elephantHeadpiece, Art.gold)
        drawPath(Shapes.elephantHeadpieceInset, Art.crimson)
        repeat(5) { i ->
            drawCircle(Art.goldLight, 1.15f, o(41.5f + i * 2.5f, -92f + i * 4.2f))
        }
        curve(s, Art.gold, Pens.small) { moveTo(48f, -60f); q(50f, -39f, 40f, -33f) }
        drawCircle(Art.gold, 2.9f, o(40f, -32f))
        drawCircle(Art.goldLight, 0.9f, o(39f, -33f))

        // Ceremonial Jhul (velvet blanket with gold scallops and swinging tassels)
        drawPath(Shapes.elephantBlanket, Art.goldShade)
        drawPath(Shapes.elephantBlanketInset, Paints.cart)
        drawPath(Shapes.elephantBlanketBorder, Art.goldLight, style = Pens.medium)
        repeat(4) { i ->
            placed(-42f + i * 14.5f, -70f, 0.9f) {
                drawPath(Shapes.archMotif, Art.gold, style = Pens.fine)
                drawPath(Shapes.lotus, Art.goldLight)
                drawCircle(Art.jade, 1.25f, o(0f, -1f))
            }
        }
        repeat(9) { i ->
            val xx = -48f + i * 7.1f
            val sw = 1.1f * sin(TAU * p * 4.5f + i * 0.4f)
            line(Art.gold, xx, -56f, xx + sw, -51.0f, 1.0f)
            drawCircle(Art.goldLight, 1.3f, o(xx + sw, -50.2f))
        }

        // Royal Howdah
        drawPath(Shapes.howdah, Art.gold)
        drawPath(Shapes.howdahInset, Art.jade)
        drawPath(Shapes.howdahCushion, Art.crimson)
        repeat(3) { i ->
            placed(-26f + i * 12f, -101f, 0.65f) {
                rosette(Art.goldLight, Art.crimsonDark, 4.2f)
            }
        }

        // Mahout
        placed(25f, -92f, 0.72f) {
            drawPath(Shapes.mahoutBody, Paints.jade)
            box(Art.skin, -1f, -32f, 4f, 5f, 1f)
            placed(0f, -37f) {
                drawPath(Shapes.rowerFace, Art.skin)
                drawPath(Shapes.rowerHair, Art.hair)
                ellipse(Art.crimson, 0f, -6.0f, 7f, 3.3f)
                line(Art.goldLight, -4f, -6.8f, 4f, -5.7f, 0.8f)
                ellipse(Art.hair, 5.5f, -1f, 0.8f, 0.8f)
            }
            arm(o(5f, -22f), o(17f, -9f), Art.skin, s, 1f, 3.6f)
            line(Art.ivory, 1f, -4f, 14f, 4f, 5f)
            line(Art.skin, 14f, 4f, 15f, 16f, 3.6f)
        }
    }

    elephantLeg(-36f, distance, 0f, Art.slate, s)
    elephantLeg(28f, distance, 0.5f, Art.slate, s)
}

private fun DrawScope.elephantLeg(root: Float, distance: Float, phase: Float, coat: Color, s: SceneScratch) {
    val q = fract(distance * 0.70f / 38f + phase)
    val inAir = q > 0.70f
    val t = if(inAir) (q - 0.70f) / 0.30f else q / 0.70f
    val x = root + if(inAir) mix(-19f, 19f, ease(t)) else mix(19f, -19f, t)
    val y = if(inAir) -6.5f * sin(PI.toFloat() * t) else 0f
    curve(s, coat) {
        moveTo(root - 10f, -43f); q(root - 10f, -25f, x - 8f, y - 5f)
        q(x - 10f, y, x - 5f, y); lineTo(x + 7f, y)
        q(x + 11f, y, x + 8f, y - 6f); lineTo(root + 10f, -43f); close()
    }
    curve(s, rgba(Art.slateLight, 0.38f), Pens.small) {
        moveTo(root - 6f, -36f); q(root - 6f, -19f, x - 5.5f, y - 7f)
    }
    repeat(3) { i ->
        ellipse(Art.ivoryShade, x - 4f + i * 4.1f, y - 2.4f, 1.55f, 2.2f)
        line(Art.ivory, x - 4.6f + i * 4.1f, y - 3f, x - 3.5f + i * 4.1f, y - 3f, 0.75f)
    }
    line(rgba(Art.slateDark, 0.48f), x - 4f, y - 9f, x + 5f, y - 9f, 0.85f)
}

private fun DrawScope.indianSoldier(
    distance: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
    saffron: Boolean, phase: Float,
) {
    val coat = if(saffron) Art.saffron else Art.crimson
    val coatShade = if(saffron) Art.saffronDark else Art.crimsonDark
    val cycle = fract(distance * 0.70f / 32f + phase)
    val bob = -0.5f + 0.5f * cos(TAU * cycle * 2f)

    // Soft dynamic contact shadow
    ellipse(rgba(palette.soft, if(dark) 0.12f else 0.18f), 0f, 0.9f, 16f, 2.2f)

    // Marching dust puffs at foot strike
    val dustAge = fract(cycle * 2f)
    if (dustAge < 0.45f) {
        val dAlpha = (1f - dustAge / 0.45f) * 0.25f
        drawCircle(rgba(Art.pearlShade, dAlpha), 1.2f + dustAge * 5f, o(-6f - dustAge * 10f, -1f))
    }

    // Legs marching kinematics - far leg
    soldierLeg(-3.5f, distance, phase + 0.5f, s, far = true)

    placed(0f, bob) {
        // Scabbard hanging from hip (behind near arm/shield)
        curve(s, Art.crimsonDark, Pens.bold) {
            moveTo(-2f, -18f); q(-9f, -14f, -16f, -7f)
        }
        curve(s, Art.gold, Pens.fine) {
            moveTo(-1.5f, -18f); lineTo(-3.5f, -17f) // scabbard mouth
            moveTo(-14f, -9f); lineTo(-16.5f, -6.5f) // chape tip
        }
        // Talwar disc hilt and pommel
        curve(s, Art.goldLight, Pens.small) {
            moveTo(-2f, -18f); lineTo(1.5f, -22f) // grip
        }
        drawCircle(Art.gold, 2.2f, o(1.8f, -22.5f)) // disc pommel
        drawCircle(Art.goldLight, 0.8f, o(1.8f, -22.5f))
        line(Art.goldShade, 1.8f, -22.5f, 2.8f, -24.5f, 1f) // pommel spike

        // Main body / Angarkha (tunic)
        curve(s, coat) {
            moveTo(-6.5f, -34f); q(0f, -36f, 7.5f, -34f)
            lineTo(8.5f, -18f); lineTo(-7.5f, -18f); close()
        }
        // Angarkha diagonal overlap fold & gold embroidery
        curve(s, Art.gold, Pens.fine) {
            moveTo(5f, -34f); q(1f, -26f, -7.5f, -18f)
        }
        curve(s, coatShade, Pens.fine) {
            moveTo(-6.5f, -34f); lineTo(-7.5f, -18f)
        }

        // Crossed leather cuirass harness with central brass boss
        curve(s, Art.chestnutDark, Pens.small) {
            moveTo(-5.5f, -33f); lineTo(6.5f, -20f)
            moveTo(5.5f, -33f); lineTo(-6.5f, -20f)
        }
        drawCircle(Art.gold, 2.0f, o(0.5f, -26.5f))
        drawCircle(Art.goldLight, 0.9f, o(0.2f, -26.8f))

        // Kamarband (silk waist sash)
        curve(s, Art.gold) {
            moveTo(-7.5f, -19f); lineTo(8.5f, -19f); lineTo(8f, -15f); lineTo(-7f, -15f); close()
        }
        line(Art.goldLight, -7.5f, -19f, 8.5f, -19f, 0.8f)
        // Sash hanging pleated drape
        curve(s, coatShade) {
            moveTo(-4f, -15f); lineTo(-1f, -15f); lineTo(-2f, -8f); lineTo(-5f, -8f); close()
        }
        line(Art.gold, -5f, -8f, -2f, -8f, 0.9f)

        // Neck
        box(Art.skin, -1.2f, -38f, 4.2f, 5.5f, 1f)

        // Head and Royal Warrior Turban
        placed(0f, -42f) {
            drawPath(Shapes.rowerFace, Art.skin)
            drawPath(Shapes.rowerHair, Art.hair)
            // Fierce warrior moustache
            drawPath(Shapes.moustache, Art.hair)
            // Vermilion valor tilak on forehead
            line(Art.crimson, 3.2f, -4.5f, 3.2f, -1.5f, 1.1f)
            drawCircle(Art.goldLight, 0.6f, o(3.2f, -1.2f))

            // Royal Pagri / Turban
            curve(s, coat) {
                moveTo(-7.5f, -5.5f); q(-2f, -14f, 6.5f, -13f)
                q(10.5f, -12f, 8f, -4.5f); q(1f, 1f, -7.5f, -5.5f); close()
            }
            // Turban wrap folds
            curve(s, coatShade, Pens.fine) {
                moveTo(-6.5f, -7f); q(0f, -12f, 7.5f, -6f)
                moveTo(-5f, -9.5f); q(1f, -14f, 6f, -9f)
            }
            // Gold sarpech / jewel crest
            drawCircle(Art.gold, 1.4f, o(3.5f, -12.5f))
            drawCircle(Art.crimson, 0.7f, o(3.5f, -12.5f))
            // Feather aigrette plume
            curve(s, Art.ivory, Pens.fine) {
                moveTo(3.5f, -13.5f); q(4.5f, -18f, 7f, -19.5f)
            }
            // Fluttering shamla tail behind turban
            val flutter = sin(TAU * p * 5f + phase * 2f) * 2f
            curve(s, coat, Pens.small) {
                moveTo(-7f, -6f); q(-11f, -7f + flutter, -13f, -2f + flutter * 1.5f)
            }
        }

        // Left arm and Dhal (round buckler shield)
        placed(2.5f, -24f) {
            // Shield base
            drawCircle(Art.charcoal, 8.5f, Offset.Zero)
            drawCircle(Art.slateDark, 7.4f, Offset.Zero)
            drawCircle(Art.goldShade, 8.5f, Offset.Zero, style = Pens.small)
            drawCircle(Art.goldLight, 8.1f, Offset.Zero, style = Pens.fine)
            // 4 golden boss studs
            val bossDist = 4.2f
            drawCircle(Art.goldLight, 1.25f, o(0f, -bossDist))
            drawCircle(Art.goldLight, 1.25f, o(bossDist, 0f))
            drawCircle(Art.goldLight, 1.25f, o(0f, bossDist))
            drawCircle(Art.goldLight, 1.25f, o(-bossDist, 0f))
            // Center sun boss
            drawCircle(Art.gold, 1.9f, Offset.Zero)
            drawCircle(Art.crimson, 0.9f, Offset.Zero)
        }

        // Right arm holding upright Bhala (royal spear)
        arm(o(-4.5f, -32f), o(7f, -26f), coat, s, -1f, 3.8f)
        drawCircle(Art.skinLight, 1.6f, o(7f, -26f))

        // Tall Upright Spear (Bhala)
        val spearSway = 1.0f * sin(TAU * cycle)
        placed(7f, -26f, 1f, spearSway) {
            // Spear shaft
            line(Art.teakDark, 0f, 24f, 0f, -48f, 2.2f)
            line(Art.teakLight, -0.4f, 24f, -0.4f, -46f, 1.1f)
            // Brass collar fittings
            box(Art.gold, -1.2f, -48f, 2.4f, 4f, 0.6f)
            box(Art.goldLight, -0.9f, -47.5f, 1.8f, 1.2f, 0.3f)

            // Gleaming leaf spearhead
            curve(s, Art.chrome) {
                moveTo(0f, -63f); q(3.4f, -56f, 1.8f, -48f)
                lineTo(-1.8f, -48f); q(-3.4f, -56f, 0f, -63f); close()
            }
            line(Color.White, 0f, -62f, 0f, -48f, 0.9f) // center spine ridge

            // Fluttering royal silk pennant
            val pFlutter = sin(p * 38f + phase * 3f) * 2.8f
            val pFlutter2 = cos(p * 34f + phase * 2f) * 2.4f
            curve(s, if(saffron) Art.crimson else Art.saffron) {
                moveTo(0f, -48f)
                q(-8f, -49f + pFlutter, -16f, -46f + pFlutter2)
                lineTo(-12f, -42f + pFlutter)
                lineTo(-16f, -38f + pFlutter2)
                q(-8f, -41f + pFlutter, 0f, -42f)
                close()
            }
            line(Art.goldLight, 0f, -45f, -12f, -42f + pFlutter, 0.75f)
        }
    }

    // Near leg
    soldierLeg(-3.5f, distance, phase, s, far = false)
}

private fun DrawScope.soldierLeg(
    hipX: Float, distance: Float, phase: Float, s: SceneScratch, far: Boolean,
) {
    val q = fract(distance * 0.70f / 32f + phase)
    val support = 0.58f
    val inAir = q > support
    val t = if(inAir) (q - support) / (1f - support) else q / support
    val footX = hipX + if(inAir) mix(-10f, 11f, ease(t)) else mix(11f, -10f, t)
    val footY = if(inAir) -5.5f * sin(PI.toFloat() * t) else 0f

    val hip = o(hipX, -16f)
    val foot = o(footX, footY)

    // Calculate knee bend
    val dX = foot.x - hip.x; val dY = foot.y - hip.y
    val raw = sqrt(dX * dX + dY * dY).coerceAtLeast(0.001f)
    val d = min(raw, 18.5f)
    val l1 = 9.5f; val l2 = 9.5f
    val along = (l1 * l1 - l2 * l2 + d * d) / (2f * d)
    val rise = sqrt(max(0f, l1 * l1 - along * along))
    val knee = o(hip.x + dX / raw * along + dY / raw * rise, hip.y + dY / raw * along - dX / raw * rise)

    val clothColor = if(far) Art.ivoryShade else Art.ivory
    val shoeColor = if(far) Art.chestnutDark else Art.chestnut

    // Dhoti / Churidar pleated trousers
    curve(s, clothColor, Stroke(3.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)) {
        moveTo(hip.x, hip.y); lineTo(knee.x, knee.y); lineTo(foot.x, foot.y - 2.5f)
    }
    line(Art.goldLight, hip.x + 0.4f, hip.y, knee.x + 0.4f, knee.y, 0.8f)

    // Royal Jooti / Mojari shoe with upturned toe
    placed(foot.x, foot.y) {
        curve(s, shoeColor) {
            moveTo(-4.5f, -3f); lineTo(3.5f, -3f); q(5.8f, -2.5f, 6.2f, -5f)
            lineTo(6.5f, -1f); lineTo(-4.5f, -1f); close()
        }
        line(Art.gold, -2.5f, -3f, 3f, -3f, 0.7f)
    }
}

// ---------------------------------------------------------------------------
// ARMY MARCHING CONTINGENT, MILITARY TANK & BRASS BAND
// Indian Army marching contingent with main battle tank bringing up the rear,
// soldiers with service rifles and gleaming bayonets, drum major, and brass band.
// ---------------------------------------------------------------------------

private fun DrawScope.armyMarch(
    p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cadence = p * 16f  // 16 marching paces in 8 seconds (120 paces per minute)

    // 0. Heavy Indian Army Battle Tank (Panzer) rolling in rear of contingent
    placed(-290f, 0f) { militaryTank(cadence, p, palette, dark, s) }

    // 1. Ceremonial Drum Major leading the parade at front
    placed(95f, 0f) { drumMajor(cadence, p, palette, dark, s) }

    // 2. Military Brass & Percussion Band
    placed(55f, 0f) { bandsmanTrumpet(cadence, p, palette, dark, s) }
    placed(18f, 0f) { bandsmanSnare(cadence, p, palette, dark, s) }
    placed(-22f, 0f) { bandsmanBassDrum(cadence, p, palette, dark, s) }

    // 3. National Colour Guard (Flag Bearer with Indian Tricolour)
    placed(-65f, 0f) { flagBearer(cadence, p, palette, dark, s) }

    // 4. Armed Infantry Platoon (Soldiers with Service Rifles and Fixed Bayonets)
    placed(-110f, 0f, 1f) { armedSoldier(cadence, p, palette, dark, s, far = false) }
    placed(-145f, -3.5f, 0.92f) { armedSoldier(cadence + 0.5f, p, palette, dark, s, far = true) }
    placed(-180f, 0f, 1f) { armedSoldier(cadence, p, palette, dark, s, far = false) }
    placed(-215f, -3.5f, 0.92f) { armedSoldier(cadence + 0.5f, p, palette, dark, s, far = true) }
}

private fun DrawScope.militaryTank(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val rumble = sin(TAU * cadence * 2.5f) * 0.7f

    // Heavy tank ground shadow
    ellipse(rgba(Art.ink, 0.28f), 0f, 1.2f, 62f, 3.8f)

    placed(0f, rumble) {
        // Continuous tracked tread assembly
        curve(s, Art.tyreRubber) {
            moveTo(-48f, -4f); lineTo(48f, -4f)
            q(56f, -4f, 54f, -12f)
            lineTo(46f, -16f); lineTo(-46f, -16f)
            lineTo(-54f, -12f)
            q(-56f, -4f, -48f, -4f); close()
        }
        drawRoundRect(Art.charcoal, o(-48f, -15f), Size(96f, 10f), CornerRadius(4f))

        // 6 rotating road wheels with rubber rims & steel hubs
        val trackRot = cadence * 1.5f * TAU
        repeat(6) { i ->
            val wx = -38f + i * 15.2f
            val wy = -10.5f
            drawCircle(Art.charcoal, 5.2f, o(wx, wy))
            drawCircle(Art.tankGreenDark, 4.0f, o(wx, wy))
            drawCircle(Art.gunMetal, 2.0f, o(wx, wy))
            line(Art.charcoal, wx - cos(trackRot) * 3f, wy - sin(trackRot) * 3f, wx + cos(trackRot) * 3f, wy + sin(trackRot) * 3f, 0.9f)
        }
        drawCircle(Art.gunMetal, 4.0f, o(-49f, -12f))
        drawCircle(Art.gunMetal, 4.0f, o(49f, -12f))

        // Side skirt armor plates
        curve(s, Art.tankGreen) {
            moveTo(-52f, -16f); lineTo(52f, -16f); lineTo(50f, -21f); lineTo(-50f, -21f); close()
        }
        line(Art.tankGreenDark, -50f, -16f, 50f, -16f, 1.4f)

        // Main armored hull with sloped glacis
        curve(s, Art.tankGreen) {
            moveTo(-48f, -21f)
            lineTo(44f, -21f)
            lineTo(56f, -24f)
            lineTo(38f, -31f)
            lineTo(-44f, -31f)
            close()
        }
        curve(s, Art.tankCamo) {
            moveTo(-10f, -31f); lineTo(14f, -31f); lineTo(10f, -21f); lineTo(-14f, -21f); close()
        }
        drawCircle(Art.goldLight, 1.8f, o(48f, -26f))
        drawCircle(Color.White, 0.9f, o(48f, -26f))

        // Sloped revolving turret
        placed(2f, -31f) {
            curve(s, Art.tankGreenDark) {
                moveTo(-28f, 0f); lineTo(26f, 0f)
                lineTo(22f, -13f); lineTo(-24f, -13f); close()
            }
            curve(s, Art.tankCamo) {
                moveTo(-4f, -13f); lineTo(12f, -13f); lineTo(14f, 0f); lineTo(-2f, 0f); close()
            }

            // Gun mantlet & 120mm main battle cannon barrel
            box(Art.charcoal, 20f, -10f, 6f, 8f, 1f)
            line(Art.gunMetal, 26f, -6f, 74f, -6f, 4.2f)
            line(Art.charcoal, 26f, -6f, 74f, -6f, 3.4f)
            line(Art.chrome, 26f, -7.2f, 74f, -7.2f, 1.0f)
            drawRoundRect(Art.tankGreen, o(44f, -9f), Size(11f, 6f), CornerRadius(1f))
            line(Art.gunMetal, 44f, -6f, 55f, -6f, 1.2f)
            box(Art.charcoal, 72f, -8f, 4.5f, 4f, 0.8f)

            // Smoke grenade dischargers
            repeat(3) { g ->
                val gx = 10f + g * 3.5f
                line(Art.charcoal, gx, -10f, gx + 2f, -14f, 1.6f)
            }

            // Commander cupola & Commander
            box(Art.charcoal, -10f, -16f, 12f, 3.5f, 1f)
            placed(-4f, -16f) {
                curve(s, Art.oliveDrab) {
                    moveTo(-4f, 0f); lineTo(4f, 0f); lineTo(3f, -7f); lineTo(-3f, -7f); close()
                }
                placed(0f, -10f) {
                    drawCircle(Art.skin, 3.2f, Offset.Zero)
                    curve(s, Art.charcoal) {
                        moveTo(-4f, 0f); q(0f, -4f, 4f, -1f); lineTo(3f, 2f); close()
                    }
                    drawCircle(Art.gold, 0.8f, o(-1.5f, 0.5f))
                    box(Art.charcoal, 2f, -1.5f, 4.5f, 3.0f, 0.5f)
                    drawCircle(Art.waterLight, 0.9f, o(6.5f, 0f))
                }
            }

            // Rear antenna with Indian Tricolour pennant
            line(Art.charcoal, -22f, -13f, -26f, -38f, 1.1f)
            val pennantWave = sin(TAU * p * 5f) * 1.5f
            placed(-26f, -38f) {
                curve(s, Art.saffron) {
                    moveTo(0f, 0f); lineTo(10f, 1.5f + pennantWave); lineTo(10f, 4.5f); lineTo(0f, 3f); close()
                }
                curve(s, Color.White) {
                    moveTo(0f, 3f); lineTo(10f, 4.5f); lineTo(10f, 7.5f); lineTo(0f, 6f); close()
                }
                curve(s, Art.fieldGreen) {
                    moveTo(0f, 6f); lineTo(10f, 7.5f); lineTo(10f, 10.5f + pennantWave); lineTo(0f, 9f); close()
                }
            }
        }

        // Diesel exhaust smoke puffs
        repeat(4) { e ->
            val exAge = fract(p * 8f + e * 0.25f)
            val exX = -52f - exAge * 28f
            val exY = -28f - exAge * 12f + sin(exAge * 10f) * 4f
            val exR = 2.5f + exAge * 7f
            val exAlpha = (1f - exAge) * (if(dark) 0.35f else 0.45f)
            ellipse(rgba(Art.dieselSmoke, exAlpha), exX, exY, exR * 1.4f, exR * 0.9f)
        }
    }
}

private fun DrawScope.drumMajor(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cycle = fract(cadence)
    val bob = -0.5f + 0.5f * cos(TAU * cycle * 2f)

    ellipse(rgba(palette.soft, if(dark) 0.12f else 0.18f), 0f, 0.9f, 16f, 2.2f)
    marchDust(cycle, s)

    paradeLeg(0f, cadence + 0.5f, s, far = true, darkTrousers = true)

    placed(0f, bob) {
        // Navy blue ceremonial sash / skirt hem
        curve(s, Art.navyBlue) {
            moveTo(-5.5f, -16f); lineTo(5.5f, -16f); lineTo(5f, -12f); lineTo(-5f, -12f); close()
        }
        line(Art.crimson, 5f, -16f, 4.5f, -12f, 1.1f)

        // Scarlet ceremonial tunic with gold braid frogging
        curve(s, Art.crimson) {
            moveTo(-6.5f, -34f); q(0f, -36f, 6.5f, -34f)
            lineTo(7f, -17f); lineTo(-7f, -17f); close()
        }
        repeat(5) { i ->
            val y = -32f + i * 3.2f
            line(Art.goldLight, -4.5f, y, 4.5f, y, 1.1f)
            drawCircle(Art.gold, 0.9f, o(-4.5f, y))
            drawCircle(Art.gold, 0.9f, o(4.5f, y))
        }
        // Gold epaulettes with bullion fringe
        box(Art.gold, -7.8f, -35.5f, 3.8f, 2.2f, 0.6f)
        box(Art.gold, 4f, -35.5f, 3.8f, 2.2f, 0.6f)
        line(Art.goldLight, -7f, -33.3f, -5f, -31.5f, 0.9f)
        line(Art.goldLight, 5f, -33.3f, 7f, -31.5f, 0.9f)

        // White ceremonial cross-belt & waist belt with golden buckle
        line(Color.White, -6f, -34f, 5.5f, -18f, 2.2f)
        line(Color.White, -6f, -18f, 6f, -18f, 2.4f)
        drawCircle(Art.goldLight, 1.6f, o(0f, -18f))

        // Neck and head
        box(Art.skin, -1.2f, -38f, 3.6f, 5f, 1f)
        placed(0f, -42f) {
            drawPath(Shapes.rowerFace, Art.skin)
            drawPath(Shapes.rowerHair, Art.hair)
            drawPath(Shapes.moustache, Art.hair)

            // Ceremonial Shako / Bearskin with gold chin strap & red hackle plume
            curve(s, Art.charcoal) {
                moveTo(-5.5f, -4f); lineTo(5.5f, -4f); lineTo(6f, -19f); q(0f, -21f, -6f, -19f); close()
            }
            line(Art.goldLight, -4.5f, -4.5f, 4.5f, -4.5f, 1.2f)
            // Plume waving
            val plumeWave = sin(TAU * cadence * 2f) * 1.5f
            curve(s, Color.White, Pens.small) {
                moveTo(4.5f, -19f); q(6.5f + plumeWave, -25f, 8f + plumeWave, -28f)
            }
            curve(s, Art.crimson, Pens.small) {
                moveTo(4f, -18f); q(5.5f + plumeWave * 0.8f, -22f, 6.5f + plumeWave * 0.8f, -24f)
            }
        }

        // Left arm swinging straight back with ceremonial precision
        val armSwing = sin(TAU * cadence) * 32f
        placed(-4.5f, -33f, 1f, -armSwing) {
            line(Art.crimson, 0f, 0f, -4f, 14f, 3.8f)
            drawCircle(Color.White, 1.7f, o(-4f, 14f)) // white glove
        }

        // Right arm holding & twirling the ceremonial gold mace
        val macePump = sin(TAU * cadence * 2f) * 4.5f
        placed(4.5f, -33f) {
            line(Art.crimson, 0f, 0f, 8f, 6f, 3.8f)
            drawCircle(Color.White, 1.7f, o(8f, 6f)) // white glove

            placed(8f, 6f + macePump, 1f, 14f * sin(TAU * cadence)) {
                // Polished dark wood shaft with gold spiral binding
                line(Art.teakDark, 0f, 18f, 0f, -30f, 2.4f)
                line(Art.goldLight, -0.4f, 18f, -0.4f, -28f, 0.9f)
                // Crown head of mace with Ashoka / globe finial
                drawCircle(Art.gold, 3.6f, o(0f, -30f))
                drawCircle(Art.goldLight, 2.0f, o(-0.8f, -31f))
                drawCircle(Art.crimson, 1.1f, o(0f, -30f))
                box(Art.goldLight, -1.2f, -35.5f, 2.4f, 2.4f, 0.5f)
                // Dual silk tassels swaying dynamically
                val tasselSway = sin(TAU * cadence * 2f + 0.8f) * 3f
                curve(s, Art.gold, Pens.fine) {
                    moveTo(0f, -27f); q(3.5f, -21f, 3f + tasselSway, -13f)
                    moveTo(0f, -27f); q(-3.5f, -21f, -3f + tasselSway, -13f)
                }
            }
        }
    }

    paradeLeg(0f, cadence, s, far = false, darkTrousers = true)
}

private fun DrawScope.bandsmanTrumpet(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cycle = fract(cadence)
    val bob = -0.5f + 0.5f * cos(TAU * cycle * 2f)

    ellipse(rgba(palette.soft, if(dark) 0.12f else 0.18f), 0f, 0.9f, 16f, 2.2f)
    marchDust(cycle, s)

    paradeLeg(0f, cadence + 0.5f, s, far = true, darkTrousers = true)

    placed(0f, bob) {
        curve(s, Art.navyBlue) {
            moveTo(-5f, -16f); lineTo(5f, -16f); lineTo(4.5f, -12f); lineTo(-4.5f, -12f); close()
        }
        line(Art.crimson, 4.5f, -16f, 4.2f, -12f, 1.1f)

        curve(s, Art.crimson) {
            moveTo(-6f, -34f); q(0f, -36f, 6f, -34f)
            lineTo(6.5f, -17f); lineTo(-6.5f, -17f); close()
        }
        line(Color.White, -5.5f, -18f, 5.5f, -18f, 2.2f)
        line(Color.White, -5f, -33f, 4.5f, -18f, 2.0f)

        box(Art.skin, -1.2f, -37f, 3.6f, 5f, 1f)
        placed(0f, -41f) {
            drawPath(Shapes.rowerFace, Art.skin)
            drawPath(Shapes.rowerHair, Art.hair)
            drawPath(Shapes.moustache, Art.hair)
            // Beret with golden badge & peak
            curve(s, Art.navyBlue) {
                moveTo(-5.5f, -4f); lineTo(6f, -4f); lineTo(8f, -9f); lineTo(-6.5f, -9f); close()
            }
            line(Art.crimson, -5.5f, -4.5f, 6f, -4.5f, 1.2f)
            drawCircle(Art.gold, 1.1f, o(1f, -6.5f))
            curve(s, Art.charcoal) {
                moveTo(3f, -3.5f); q(7f, -3.5f, 9f, -1.5f); lineTo(3f, -2.5f); close()
            }
        }

        // Fanfare trumpet held high with embroidered regimental banner
        val hornSway = 1.2f * sin(TAU * cadence)
        placed(2f, -32f, 1f, hornSway) {
            line(Art.crimson, -4f, 0f, 6f, -3f, 3.6f)
            line(Art.crimson, 2f, 2f, 8f, -3f, 3.4f)
            drawCircle(Color.White, 1.6f, o(6f, -3f))
            drawCircle(Color.White, 1.6f, o(8f, -3f))

            // Brass horn tube & valves
            line(Art.gold, 2f, -4f, 19f, -5f, 2.0f)
            line(Art.goldLight, 2f, -4.5f, 19f, -5.5f, 0.9f)
            box(Art.goldLight, 8f, -7.5f, 3.8f, 3.2f, 0.4f)
            line(Art.goldShade, 9f, -8f, 9f, -5f, 1.0f)
            line(Art.goldShade, 10.5f, -8f, 10.5f, -5f, 1.0f)
            // Flared trumpet bell with light glint
            curve(s, Art.gold) {
                moveTo(19f, -5f); q(23f, -8.5f, 26f, -10f)
                lineTo(26f, -0.2f); q(23f, -1.8f, 19f, -5f); close()
            }
            drawOval(Art.goldLight, o(25.5f, -5f), Size(1.6f, 9.5f))

            // Embroidered crimson & gold regimental banner fluttering beneath
            val bWave = sin(TAU * p * 5f) * 2.0f
            curve(s, Art.crimson) {
                moveTo(8f, -3f); lineTo(18f, -3.5f)
                lineTo(18f, 7.5f + bWave); lineTo(8f, 8f + bWave * 0.8f); close()
            }
            line(Art.goldLight, 8f, 8f + bWave * 0.8f, 18f, 7.5f + bWave, 1.0f)
            drawCircle(Art.gold, 1.3f, o(13f, 2.2f + bWave * 0.5f))
        }
    }

    paradeLeg(0f, cadence, s, far = false, darkTrousers = true)
}

private fun DrawScope.bandsmanSnare(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cycle = fract(cadence)
    val bob = -0.5f + 0.5f * cos(TAU * cycle * 2f)

    ellipse(rgba(palette.soft, if(dark) 0.12f else 0.18f), 0f, 0.9f, 16f, 2.2f)
    marchDust(cycle, s)

    paradeLeg(0f, cadence + 0.5f, s, far = true, darkTrousers = true)

    placed(0f, bob) {
        curve(s, Art.navyBlue) {
            moveTo(-5f, -16f); lineTo(5f, -16f); lineTo(4.5f, -12f); lineTo(-4.5f, -12f); close()
        }
        line(Art.crimson, 4.5f, -16f, 4.2f, -12f, 1.1f)

        curve(s, Art.crimson) {
            moveTo(-6f, -34f); q(0f, -36f, 6f, -34f)
            lineTo(6.5f, -17f); lineTo(-6.5f, -17f); close()
        }
        line(Color.White, -5.5f, -18f, 5.5f, -18f, 2.2f)
        line(Color.White, -5f, -33f, 4.5f, -18f, 2.0f)

        box(Art.skin, -1.2f, -37f, 3.6f, 5f, 1f)
        placed(0f, -41f) {
            drawPath(Shapes.rowerFace, Art.skin)
            drawPath(Shapes.rowerHair, Art.hair)
            drawPath(Shapes.moustache, Art.hair)
            curve(s, Art.navyBlue) {
                moveTo(-5.5f, -4f); lineTo(6f, -4f); lineTo(8f, -9f); lineTo(-6.5f, -9f); close()
            }
            line(Art.crimson, -5.5f, -4.5f, 6f, -4.5f, 1.2f)
            drawCircle(Art.gold, 1.1f, o(1f, -6.5f))
            curve(s, Art.charcoal) {
                moveTo(3f, -3.5f); q(7f, -3.5f, 9f, -1.5f); lineTo(3f, -2.5f); close()
            }
        }

        // Regimental snare drum with rope tensioning and rim
        placed(3f, -22f) {
            drawRoundRect(Art.brass, o(-6.5f, -3f), Size(13f, 8.5f), CornerRadius(1.2f))
            drawOval(Color.White, o(0f, -3f), Size(6.5f, 2.6f))
            drawOval(Color.White, o(0f, 5.5f), Size(6.5f, 2.6f))
            line(Art.crimson, -6.5f, -3f, 6.5f, -3f, 1.5f)
            line(Art.crimson, -6.5f, 5.5f, 6.5f, 5.5f, 1.5f)
            repeat(5) { i ->
                val dx = -5f + i * 2.5f
                line(Color.White, dx, -3f, dx + 1.2f, 5.5f, 0.85f)
            }
        }

        // Drumsticks executing rapid rolls on the snare
        val beat1 = abs(sin(TAU * cadence * 2f))
        val beat2 = abs(cos(TAU * cadence * 2f))
        line(Art.crimson, -3f, -32f, 0f, -23f - beat1 * 3.5f, 3.5f)
        drawCircle(Color.White, 1.5f, o(0f, -23f - beat1 * 3.5f))
        line(Art.ivory, 0f, -23f - beat1 * 3.5f, 3.2f, -22f, 1.2f)
        line(Art.crimson, 3f, -32f, 6f, -23f - beat2 * 3.5f, 3.5f)
        drawCircle(Color.White, 1.5f, o(6f, -23f - beat2 * 3.5f))
        line(Art.ivory, 6f, -23f - beat2 * 3.5f, 4.2f, -22f, 1.2f)
    }

    paradeLeg(0f, cadence, s, far = false, darkTrousers = true)
}

private fun DrawScope.bandsmanBassDrum(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cycle = fract(cadence)
    val bob = -0.5f + 0.5f * cos(TAU * cycle * 2f)

    ellipse(rgba(palette.soft, if(dark) 0.12f else 0.18f), 0f, 0.9f, 18f, 2.2f)
    marchDust(cycle, s)

    paradeLeg(0f, cadence + 0.5f, s, far = true, darkTrousers = true)

    placed(0f, bob) {
        curve(s, Art.navyBlue) {
            moveTo(-5f, -16f); lineTo(5f, -16f); lineTo(4.5f, -12f); lineTo(-4.5f, -12f); close()
        }
        line(Art.crimson, 4.5f, -16f, 4.2f, -12f, 1.1f)

        curve(s, Art.crimson) {
            moveTo(-6f, -34f); q(0f, -36f, 6f, -34f)
            lineTo(6.5f, -17f); lineTo(-6.5f, -17f); close()
        }

        // Traditional leopard skin apron draped over torso!
        curve(s, Art.khaki) {
            moveTo(-5f, -32f); lineTo(5f, -32f); lineTo(6f, -17f); lineTo(-6f, -17f); close()
        }
        repeat(6) { i ->
            val lx = -4f + (i % 3) * 3.8f
            val ly = -29f + (i / 3) * 6.5f
            drawCircle(Art.charcoal, 0.9f, o(lx, ly))
            drawCircle(Art.teakDark, 0.45f, o(lx, ly))
        }

        box(Art.skin, -1.2f, -37f, 3.6f, 5f, 1f)
        placed(0f, -41f) {
            drawPath(Shapes.rowerFace, Art.skin)
            drawPath(Shapes.rowerHair, Art.hair)
            drawPath(Shapes.moustache, Art.hair)
            curve(s, Art.navyBlue) {
                moveTo(-5.5f, -4f); lineTo(6f, -4f); lineTo(8f, -9f); lineTo(-6.5f, -9f); close()
            }
            line(Art.crimson, -5.5f, -4.5f, 6f, -4.5f, 1.2f)
            drawCircle(Art.gold, 1.1f, o(1f, -6.5f))
            curve(s, Art.charcoal) {
                moveTo(3f, -3.5f); q(7f, -3.5f, 9f, -1.5f); lineTo(3f, -2.5f); close()
            }
        }

        // Massive ceremonial bass drum with national regimental emblem
        placed(3f, -23f) {
            drawCircle(Art.navyBlue, 11.5f, Offset.Zero)
            drawCircle(Art.brass, 10.6f, Offset.Zero, style = Pens.small)
            drawCircle(Art.ivory, 9.5f, Offset.Zero)
            drawCircle(Art.goldShade, 4.8f, Offset.Zero, style = Pens.fine)
            drawCircle(Art.crimson, 2.4f, Offset.Zero)
            drawCircle(Art.goldLight, 1.0f, Offset.Zero)
        }

        // Swinging padded felt mallets on cadence beats
        val swingM = sin(TAU * cadence) * 6f
        line(Art.crimson, 3f, -33f, 14f, -22f + swingM, 3.6f)
        drawCircle(Color.White, 1.5f, o(14f, -22f + swingM))
        line(Art.teakDark, 14f, -22f + swingM, 13f, -22f, 1.3f)
        drawCircle(Color.White, 2.4f, o(13f, -22f))
    }

    paradeLeg(0f, cadence, s, far = false, darkTrousers = true)
}

private fun DrawScope.flagBearer(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cycle = fract(cadence)
    val bob = -0.5f + 0.5f * cos(TAU * cycle * 2f)

    ellipse(rgba(palette.soft, if(dark) 0.12f else 0.18f), 0f, 0.9f, 16f, 2.2f)
    marchDust(cycle, s)

    paradeLeg(0f, cadence + 0.5f, s, far = true, darkTrousers = false)

    placed(0f, bob) {
        curve(s, Art.oliveDark) {
            moveTo(-5f, -16f); lineTo(5f, -16f); lineTo(4.5f, -12f); lineTo(-4.5f, -12f); close()
        }

        curve(s, Art.oliveDrab) {
            moveTo(-6f, -34f); q(0f, -36f, 6f, -34f)
            lineTo(6.5f, -17f); lineTo(-6.5f, -17f); close()
        }
        line(Color.White, -5.5f, -18f, 5.5f, -18f, 2.2f)
        line(Color.White, 5.5f, -33f, -4.5f, -18f, 2.2f)

        box(Art.teakDark, 1f, -19f, 4.5f, 5.5f, 0.8f)

        box(Art.skin, -1.2f, -37f, 3.6f, 5f, 1f)
        placed(0f, -41f) {
            drawPath(Shapes.rowerFace, Art.skin)
            drawPath(Shapes.rowerHair, Art.hair)
            drawPath(Shapes.moustache, Art.hair)
            // Maroon regimental beret with golden Ashoka insignia
            curve(s, Art.crimsonDark) {
                moveTo(-5f, -4.5f); q(-2f, -10f, 5.5f, -8f)
                q(8f, -6f, 6.5f, -4.2f); lineTo(-5f, -4.5f); close()
            }
            drawCircle(Art.gold, 1.2f, o(-2f, -6.5f))
        }

        line(Art.oliveDrab, -4f, -32f, 3f, -22f, 3.6f)
        line(Art.oliveDrab, 4f, -32f, 3f, -27f, 3.6f)
        drawCircle(Color.White, 1.6f, o(3f, -22f))
        drawCircle(Color.White, 1.6f, o(3f, -27f))

        // High ceremonial flagstaff with golden Ashoka Lion spearhead
        placed(3f, -18f) {
            line(Art.teakDark, 0f, 0f, 0f, -64f, 2.6f)
            line(Art.goldLight, -0.4f, 0f, -0.4f, -62f, 0.9f)
            curve(s, Art.gold) {
                moveTo(0f, -69f); lineTo(2.6f, -64f); lineTo(-2.6f, -64f); close()
            }
            drawCircle(Art.goldLight, 1.2f, o(0f, -64f))

            // National Tricolour with multi-frequency aerodynamic wave ripples
            val topY = -63f
            val waveSpeed = p * 44f

            for (col in 0..14) {
                val x1 = col * 2f
                val x2 = (col + 1) * 2f
                val w1 = sin(x1 * 0.22f - waveSpeed) * 2.0f + cos(x1 * 0.14f - waveSpeed * 0.75f) * 1.3f
                val w2 = sin(x2 * 0.22f - waveSpeed) * 2.0f + cos(x2 * 0.14f - waveSpeed * 0.75f) * 1.3f

                curve(s, Art.saffron) {
                    moveTo(x1, topY + w1); lineTo(x2, topY + w2)
                    lineTo(x2, topY + 6.2f + w2); lineTo(x1, topY + 6.2f + w1); close()
                }
                curve(s, Color.White) {
                    moveTo(x1, topY + 6.2f + w1); lineTo(x2, topY + 6.2f + w2)
                    lineTo(x2, topY + 12.4f + w2); lineTo(x1, topY + 12.4f + w1); close()
                }
                curve(s, Art.leaf) {
                    moveTo(x1, topY + 12.4f + w1); lineTo(x2, topY + 12.4f + w2)
                    lineTo(x2, topY + 18.6f + w2); lineTo(x1, topY + 18.6f + w1); close()
                }
            }

            // 24-spoke Ashoka Chakra on white band
            val cX = 15f
            val cY = topY + 9.3f + sin(cX * 0.22f - waveSpeed) * 2.0f
            drawCircle(Art.navyBlue, 2.4f, o(cX, cY), style = Pens.fine)
            drawCircle(Art.navyBlue, 0.7f, o(cX, cY))
            repeat(12) { i ->
                val ca = i * TAU / 12f
                line(Art.navyBlue, cX, cY, cX + cos(ca) * 2.1f, cY + sin(ca) * 2.1f, 0.6f)
            }
        }
    }

    paradeLeg(0f, cadence, s, far = false, darkTrousers = false)
}

private fun DrawScope.armedSoldier(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch, far: Boolean,
) {
    val cycle = fract(cadence)
    val bob = -0.5f + 0.5f * cos(TAU * cycle * 2f)

    ellipse(rgba(palette.soft, if(dark) 0.11f else 0.16f), 0f, 0.9f, 16f, 2.2f)
    marchDust(cycle, s)

    val uniformCoat = if(far) Art.oliveDark else Art.oliveDrab
    val uniformTrousers = if(far) Art.oliveDark else Art.oliveDrab

    paradeLeg(0f, cadence + 0.5f, s, far = true, darkTrousers = false)

    placed(0f, bob) {
        curve(s, uniformTrousers) {
            moveTo(-5f, -16f); lineTo(5f, -16f); lineTo(4.5f, -12f); lineTo(-4.5f, -12f); close()
        }

        curve(s, uniformCoat) {
            moveTo(-6f, -34f); q(0f, -36f, 6f, -34f)
            lineTo(6.5f, -17f); lineTo(-6.5f, -17f); close()
        }
        line(Color.White, -5.5f, -18f, 5.5f, -18f, 2.4f)
        drawCircle(Art.goldLight, 1.4f, o(0f, -18f))
        line(Color.White, -5.5f, -34f, -5.5f, -18f, 1.5f)
        line(Color.White, 5.5f, -34f, 5.5f, -18f, 1.5f)

        box(Art.skin, -1.2f, -37f, 3.6f, 5f, 1f)
        placed(0f, -41f) {
            drawPath(Shapes.rowerFace, Art.skin)
            drawPath(Shapes.rowerHair, Art.hair)
            drawPath(Shapes.moustache, Art.hair)
            curve(s, Art.oliveDark) {
                moveTo(-5f, -4.5f); q(-2f, -10f, 5.5f, -8f)
                q(8f, -6f, 6.5f, -4.2f); lineTo(-5f, -4.5f); close()
            }
            drawCircle(Art.gold, 1.1f, o(-2f, -6.5f))
        }

        // Military service rifle carried at Port / Shoulder Arms
        militaryRifle(s)

        // Left arm holding rifle firmly at chest/fore-end
        line(uniformCoat, -5f, -32f, -1f, -22f, 3.8f)
        drawCircle(Color.White, 1.8f, o(-1f, -22f)) // white parade glove

        // Right arm in synchronized 90-degree forward parade swing
        val armAngle = sin(TAU * cadence) * 54f
        placed(5f, -32f, 1f, armAngle) {
            line(uniformCoat, 0f, 0f, 0f, 14f, 3.6f)
            drawCircle(Color.White, 1.8f, o(0f, 14f)) // clenched white glove
        }
    }

    paradeLeg(0f, cadence, s, far = false, darkTrousers = false)
}

private fun DrawScope.militaryRifle(s: SceneScratch) {
    placed(1f, -14f, 1f, -8f) {
        // Rifle wooden buttstock & plate
        curve(s, Art.teakDark) {
            moveTo(-2.8f, 0f); lineTo(2.8f, 0f); lineTo(2.2f, -14f); lineTo(-2.2f, -14f); close()
        }
        line(Art.gunMetal, -2.8f, 0f, 2.8f, 0f, 1.8f)

        // Wooden stock body & handguard
        line(Art.teak, 0f, -14f, 0f, -32f, 3.2f)

        // Receiver, curved magazine & bolt
        box(Art.gunMetal, -1.8f, -24f, 3.6f, 7.5f, 0.5f)
        // Curved 30-round magazine projecting forward
        curve(s, Art.charcoal) {
            moveTo(1.8f, -23f); q(4.5f, -20f, 4.0f, -16f); lineTo(1.8f, -17f); close()
        }
        line(Art.chrome, -1.8f, -22f, -3.5f, -23f, 1.2f) // bolt handle

        // Long solid black/gunmetal barrel pointing proudly high
        line(Art.charcoal, 0f, -32f, 0f, -48f, 2.6f)
        line(Art.chrome, -0.5f, -32f, -0.5f, -48f, 1.0f) // highlight sheen
        // Front sight post
        line(Art.gunMetal, 0f, -47f, 1.8f, -47.5f, 1.4f)

        // Gleaming 15-inch chrome bayonet with shining white blade edge
        line(Art.gunMetal, -1.2f, -48f, 2.5f, -48f, 1.6f) // bayonet crossguard
        curve(s, Art.chrome) {
            moveTo(0.8f, -48f); lineTo(1.8f, -48f); lineTo(1.4f, -65f); lineTo(0.4f, -48f); close()
        }
        line(Color.White, 0.8f, -48f, 1.4f, -65f, 1.1f) // brilliant specular glint on blade edge!

        // White parade rifle sling
        curve(s, Color.White, Pens.small) {
            moveTo(0f, -12f); q(5.5f, -24f, 0f, -36f)
        }
    }
}

private fun DrawScope.paradeLeg(
    hipX: Float, cadence: Float, s: SceneScratch, far: Boolean, darkTrousers: Boolean,
) {
    val q = fract(cadence)
    val support = 0.52f
    val inAir = q > support
    val t = if(inAir) (q - support) / (1f - support) else q / support
    val footX = hipX + if(inAir) mix(-12f, 14f, ease(t)) else mix(14f, -12f, t)
    val footY = if(inAir) -8.0f * sin(PI.toFloat() * t) else 0f

    val hip = o(hipX, -16f)
    val foot = o(footX, footY)

    val dX = foot.x - hip.x; val dY = foot.y - hip.y
    val raw = sqrt(dX * dX + dY * dY).coerceAtLeast(0.001f)
    val d = min(raw, 19.2f)
    val l1 = 10.0f; val l2 = 10.0f
    val along = (l1 * l1 - l2 * l2 + d * d) / (2f * d)
    val rise = sqrt(max(0f, l1 * l1 - along * along))
    val knee = o(hip.x + dX / raw * along + dY / raw * rise, hip.y + dY / raw * along - dX / raw * rise)

    val trouserColor = if(darkTrousers) {
        if(far) Art.charcoal else Art.navyBlue
    } else {
        if(far) Art.oliveDark else Art.oliveDrab
    }

    curve(s, trouserColor, Stroke(4.0f, cap = StrokeCap.Round, join = StrokeJoin.Round)) {
        moveTo(hip.x, hip.y); lineTo(knee.x, knee.y); lineTo(foot.x, foot.y - 3.0f)
    }
    if (darkTrousers) {
        line(Art.crimson, hip.x + 0.4f, hip.y, knee.x + 0.4f, knee.y, 0.95f)
    }

    // Polished black drill boots with white spats / gaiter trim
    placed(foot.x, foot.y) {
        curve(s, Art.charcoal) {
            moveTo(-4.8f, -3.4f); lineTo(4.4f, -3.4f); q(6.4f, -2.6f, 6.8f, -5.0f)
            lineTo(7.0f, -0.8f); lineTo(-4.8f, -0.8f); close()
        }
        line(Color.White, 2.6f, -3.6f, 5.8f, -3.6f, 0.9f)
    }
}

private fun DrawScope.marchDust(cycle: Float, s: SceneScratch) {
    val dustAge = fract(cycle * 2f)
    if (dustAge < 0.40f) {
        val dAlpha = (1f - dustAge / 0.40f) * 0.28f
        drawCircle(rgba(Art.pearlShade, dAlpha), 1.0f + dustAge * 4.5f, o(-6f - dustAge * 8f, -0.8f))
    }
}

private fun DrawScope.rosette(petal: Color, center: Color, r: Float) {
    repeat(6) { i ->
        val a = i * TAU / 6f
        drawCircle(petal, r * 0.31f, o(cos(a) * r * 0.49f, sin(a) * r * 0.49f))
    }
    drawCircle(center, r * 0.33f, Offset.Zero)
    drawCircle(Art.goldLight, r * 0.13f, o(-r * 0.06f, -r * 0.07f))
}

// ---------------------------------------------------------------------------
// KERALA CHENDA MELAM & KATHAKALI
// Kathakali dancer in traditional Paccha (green) makeup, billowing layered
// crinoline skirt, towering golden Kireedam crown, and Chenda temple drummers.
// ---------------------------------------------------------------------------

private fun DrawScope.kathakaliPerformance(
    x: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    // Authentic temple ensemble rhythm (cadence = 14 beats across cycle)
    val cadence = p * 14f

    // 1. Traditional silk temple parasol (Muthukkuda) in rear
    placed(-96f, -6f) { muthukkudaParasol(p, s) }

    // 2. Curved brass Kombu horn player
    placed(-116f, 0f, 0.86f) { kombuHornPlayer(cadence, p, s) }

    // 3. Bronze Ilathalam cymbal clashing player
    placed(-84f, 0f, 0.90f) { ilathalamPlayer(cadence, p, s) }

    // 4. Bass Veekku Chenda drummer
    placed(-52f, -2f, 0.92f) { veekkuChendaDrummer(cadence + 0.5f, p, s) }

    // 5. Lead Master Uruttu Chenda drummer
    placed(-20f, 0f, 0.98f) { chendaDrummer(cadence, p, s, far = false) }

    // 6. Kathakali Dancer with ultra-detailed Paccha makeup, 3-tier billowing skirt, Kireedam crown
    placed(28f, 0f) { kathakaliDancer(cadence, p, palette, dark, s) }
}

private fun DrawScope.muthukkudaParasol(p: Float, s: SceneScratch) {
    val sway = sin(TAU * p * 2f) * 1.5f
    line(Art.teakDark, 0f, 6f, sway * 0.4f, -62f, 2.2f)
    drawCircle(Art.gold, 2.0f, o(sway * 0.4f, -62f))
    placed(sway * 0.4f, -62f) {
        curve(s, Art.crimson) {
            moveTo(-22f, 0f); q(0f, -14f, 22f, 0f); lineTo(20f, 4f); lineTo(-20f, 4f); close()
        }
        line(Art.gold, -20f, 4f, 20f, 4f, 2.0f)
        line(Art.gold, 0f, -13f, 0f, -20f, 1.8f)
        drawCircle(Art.goldLight, 2.0f, o(0f, -20f))
        repeat(5) { i ->
            val tx = -16f + i * 8f
            val tSway = sin(TAU * p * 3.5f + i) * 1.5f
            line(Art.gold, tx, 4f, tx + tSway, 9f, 1.0f)
            drawCircle(Art.goldLight, 1.1f, o(tx + tSway, 9f))
        }
    }
}

private fun DrawScope.kombuHornPlayer(cadence: Float, p: Float, s: SceneScratch) {
    val cycle = fract(cadence)
    val bob = 0.6f * abs(sin(TAU * cycle))
    ellipse(rgba(Art.ink, 0.12f), 0f, 0.9f, 16f, 2.2f)
    placed(0f, -bob) {
        curve(s, Art.ivory) {
            moveTo(-5.5f, -22f); lineTo(5.5f, -22f); lineTo(6.5f, -2f); lineTo(-6.5f, -2f); close()
        }
        line(Art.gold, -6.5f, -2f, 6.5f, -2f, 1.8f)
        line(Art.skinDark, -3.5f, -2f, -3.5f, 0f, 3.0f)
        line(Art.skinDark, 3.5f, -2f, 3.5f, 0f, 3.0f)

        curve(s, Art.skinDark) {
            moveTo(-5.5f, -40f); q(0f, -42f, 5.5f, -40f); lineTo(6f, -22f); lineTo(-6f, -22f); close()
        }
        placed(0f, -48f) {
            drawPath(Shapes.rowerFace, Art.skinDark)
            drawPath(Shapes.rowerHair, Art.hair)
            drawCircle(Art.hair, 2.5f, o(-3.5f, -4f))
        }

        curve(s, Art.brass, Pens.bold) {
            moveTo(2f, -45f); q(14f, -40f, 18f, -60f); q(22f, -75f, 8f, -80f)
        }
        drawOval(Art.brass, o(5f, -84f), Size(8f, 5f))
        drawOval(Art.goldLight, o(6f, -83.5f), Size(6f, 4f))

        line(Art.skinDark, 4f, -38f, 8f, -45f, 3.0f)
        line(Art.skinDark, -2f, -38f, 12f, -50f, 3.0f)

        val soundAge = fract(p * 6f)
        if (soundAge < 0.6f) {
            val sAlpha = (1f - soundAge / 0.6f) * 0.65f
            drawArc(rgba(Art.goldLight, sAlpha), -120f, 120f, false, o(4f - soundAge * 8f, -86f - soundAge * 8f), Size(12f + soundAge * 16f, 10f + soundAge * 16f), style = Pens.fine)
        }
    }
}

private fun DrawScope.ilathalamPlayer(cadence: Float, p: Float, s: SceneScratch) {
    val cycle = fract(cadence)
    val strike = sin(TAU * cycle)
    val bob = 0.7f * abs(strike)
    ellipse(rgba(Art.ink, 0.14f), 0f, 0.9f, 18f, 2.4f)
    placed(0f, -bob) {
        curve(s, Art.ivory) {
            moveTo(-6f, -23f); lineTo(6f, -23f); lineTo(7.5f, -2f); lineTo(-7.5f, -2f); close()
        }
        line(Art.gold, -7.5f, -2f, 7.5f, -2f, 1.8f)
        line(Art.skin, -3.5f, -2f, -3.5f, 0f, 3.2f)
        line(Art.skin, 3.5f, -2f, 3.5f, 0f, 3.2f)

        curve(s, Art.skin) {
            moveTo(-6f, -42f); q(0f, -44f, 6f, -42f); lineTo(6.5f, -23f); lineTo(-6.5f, -23f); close()
        }
        placed(0f, -50f) {
            drawPath(Shapes.rowerFace, Art.skin)
            drawPath(Shapes.rowerHair, Art.hair)
            drawCircle(Art.hair, 2.8f, o(-4f, -4f))
            line(Art.sun, 1.2f, -3.2f, 3.2f, -3.2f, 1.0f)
        }

        val clashGap = abs(strike) * 6f
        placed(2f - clashGap, -32f) {
            drawOval(Art.brass, o(-1f, -6f), Size(2.5f, 12f))
            drawCircle(Art.goldLight, 1.5f, o(0.2f, 0f))
            line(Art.crimson, 0f, 0f, -4f, -2f, 1.2f)
        }
        placed(5f + clashGap, -32f) {
            drawOval(Art.brass, o(-1f, -6f), Size(2.5f, 12f))
            drawCircle(Art.goldLight, 1.5f, o(-0.2f, 0f))
            line(Art.crimson, 0f, 0f, 4f, -2f, 1.2f)
        }
        line(Art.skin, -4f, -40f, 2f - clashGap, -32f, 3.0f)
        line(Art.skin, 4f, -40f, 5f + clashGap, -32f, 3.0f)

        if (clashGap < 1.2f) {
            drawCircle(Color.White, 2.5f, o(3.5f, -32f))
            drawCircle(Art.goldLight, 4.5f, o(3.5f, -32f))
            repeat(4) { a ->
                val ang = a * TAU / 4f
                line(Art.goldLight, 3.5f, -32f, 3.5f + cos(ang) * 6f, -32f + sin(ang) * 6f, 0.9f)
            }
        }
    }
}

private fun DrawScope.veekkuChendaDrummer(cadence: Float, p: Float, s: SceneScratch) {
    val cycle = fract(cadence)
    val strike = sin(TAU * cycle)
    val bob = 0.9f * abs(strike)
    ellipse(rgba(Art.ink, 0.14f), 0f, 0.9f, 20f, 2.5f)
    placed(0f, -bob) {
        curve(s, Art.ivory) {
            moveTo(-6.5f, -24f); lineTo(6.5f, -24f); lineTo(8f, -2f); lineTo(-8f, -2f); close()
        }
        line(Art.gold, -8f, -2f, 8f, -2f, 1.8f)
        line(Art.skinDark, -4f, -2f, -4f, 0f, 3.2f)
        line(Art.skinDark, 4f, -2f, 4f, 0f, 3.2f)

        curve(s, Art.skinDark) {
            moveTo(-6.5f, -43f); q(0f, -45f, 6.5f, -43f); lineTo(7f, -24f); lineTo(-7f, -24f); close()
        }
        placed(0f, -51f) {
            drawPath(Shapes.rowerFace, Art.skinDark)
            drawPath(Shapes.rowerHair, Art.hair)
            drawCircle(Art.hair, 2.8f, o(-4f, -4f))
            line(Art.sun, 1.2f, -3.2f, 3.2f, -3.2f, 1.0f)
        }

        placed(3f, -22f, 1f, -8f) {
            drawRoundRect(Art.teakDark, o(-8f, -15f), Size(16f, 30f), CornerRadius(2f))
            line(Art.teakLight, -6.5f, -14f, -6.5f, 14f, 1.5f)
            repeat(4) { i ->
                val ry = -11f + i * 7f
                line(Art.brass, -8f, ry, 8f, ry, 1.2f)
            }
            drawOval(Art.ivoryShade, o(-8f, -18f), Size(16f, 7f))
            drawOval(Art.teakDark, o(-6f, -17f), Size(12f, 5f))
            drawOval(Art.ivoryShade, o(-8f, 12f), Size(16f, 7f))
        }

        val handStrike = sin(TAU * cycle) * 25f
        placed(-4f, -41f, 1f, handStrike) {
            line(Art.skinDark, 0f, 0f, 4f, 12f, 3.2f)
            drawCircle(Art.skinLight, 1.6f, o(4f, 12f))
        }
        placed(5f, -41f, 1f, -handStrike) {
            line(Art.skinDark, 0f, 0f, -1f, 14f, 3.2f)
            drawCircle(Art.skinLight, 1.6f, o(-1f, 14f))
            line(Art.teakLight, -1f, 14f, 5f, 24f, 1.8f)
        }
    }
}

private fun DrawScope.chendaDrummer(
    cadence: Float, p: Float, s: SceneScratch, far: Boolean,
) {
    val cycle = fract(cadence)
    val strike = sin(TAU * cycle)
    val bob = 0.8f * abs(strike)
    val skinCol = if(far) Art.skinDark else Art.skin

    ellipse(rgba(Art.ink, if(far) 0.10f else 0.16f), 0f, 0.9f, 20f, 2.6f)

    placed(0f, -bob) {
        // Kasavu Mundu (traditional Kerala cream dhoti with gold border)
        curve(s, Art.ivory) {
            moveTo(-7f, -24f); lineTo(7f, -24f); lineTo(8.5f, -2f); lineTo(-8.5f, -2f); close()
        }
        line(Art.gold, -8.5f, -2f, 8.5f, -2f, 2.0f) // Gold Kasavu border
        line(Art.ivoryShade, -1f, -24f, 0f, -2f, 1.0f) // pleat fold

        // Bare feet with bronze ankle bells
        placed(-4.5f, 0f) { line(skinCol, 0f, -2.5f, 0f, 0f, 3.4f); drawCircle(Art.brass, 1.2f, o(0f, -1.5f)) }
        placed(4.5f, 0f) { line(skinCol, 0f, -2.5f, 0f, 0f, 3.4f); drawCircle(Art.brass, 1.2f, o(0f, -1.5f)) }

        // Torso with sacred sandalwood paste stripes (Chandanam)
        curve(s, skinCol) {
            moveTo(-6.5f, -44f); q(0f, -46f, 6.5f, -44f)
            lineTo(7f, -24f); lineTo(-7f, -24f); close()
        }
        // Sandalwood paste markings across chest & arms
        repeat(3) { i ->
            val cy = -38f + i * 4.5f
            line(Art.sun, -3.8f, cy, 3.8f, cy, 1.1f)
            drawCircle(Art.crimson, 0.7f, o(0f, cy))
        }

        // Head with black hair knot (Kuduma) swaying
        val kudumaSway = sin(TAU * cycle) * 2f
        box(skinCol, -1.2f, -48f, 3.6f, 5f, 1f)
        placed(0f, -52f) {
            drawPath(Shapes.rowerFace, skinCol)
            drawPath(Shapes.rowerHair, Art.hair)
            drawCircle(Art.hair, 3.0f, o(-4.5f + kudumaSway, -4.5f)) // Kuduma bun
            line(Art.sun, 1.5f, -3.5f, 3.5f, -3.5f, 1.2f)           // forehead tilak
        }

        // Traditional Chenda drum hanging from red cloth shoulder strap
        curve(s, Art.crimsonDark, Pens.medium) {
            moveTo(-6f, -44f); q(-2f, -32f, 4f, -20f)
        }
        placed(4f, -20f, 1f, 14f) {
            // Cylindrical wooden drum body
            drawRoundRect(Art.teakDark, o(-7.5f, -14f), Size(15f, 28f), CornerRadius(2f))
            line(Art.teakLight, -6.5f, -13f, -6.5f, 13f, 1.4f)
            line(Art.teakLight, 2.5f, -13f, 2.5f, 13f, 1.4f)
            // Drum leather braces & brass tuning rings
            repeat(4) { i ->
                val ry = -10f + i * 6.5f
                line(Art.brass, -7.5f, ry, 7.5f, ry, 1.2f)
            }
            // Top drumhead (parchment)
            drawOval(Art.ivoryShade, o(-7.5f, -17f), Size(15f, 6.5f))
            drawOval(Art.teakDark, o(-6f, -16f), Size(12f, 4.5f))
            // Bottom drumhead
            drawOval(Art.ivoryShade, o(-7.5f, 11f), Size(15f, 6.5f))

            // Sound pulsation shockwaves radiating on strike
            val hitPulse = (1f - fract(cycle * 2f)).coerceIn(0f, 1f)
            if (hitPulse > 0.35f) {
                drawOval(rgba(Art.goldLight, hitPulse * 0.7f), o(-10f, -20f), Size(20f, 9f), style = Pens.fine)
                drawOval(rgba(Art.gold, hitPulse * 0.4f), o(-13f, -23f), Size(26f, 12f), style = Pens.fine)
            }
        }

        // Arms striking Chenda with curved wooden sticks (Chenda Kolu)
        val strikeArm1 = sin(TAU * cycle) * 42f
        val strikeArm2 = cos(TAU * cycle) * 42f
        placed(-4f, -42f, 1f, strikeArm1) {
            line(skinCol, 0f, 0f, 4f, 14f, 3.4f)
            drawCircle(Art.skinLight, 1.5f, o(4f, 14f))
            // Curved drum stick
            curve(s, Art.teakLight, Pens.small) {
                moveTo(4f, 14f); q(12f, 18f, 15f, 25f)
            }
        }
        placed(5f, -42f, 1f, -strikeArm2) {
            line(skinCol, 0f, 0f, -2f, 13f, 3.4f)
            drawCircle(Art.skinLight, 1.5f, o(-2f, 13f))
            curve(s, Art.teakLight, Pens.small) {
                moveTo(-2f, 13f); q(4f, 17f, 8f, 24f)
            }
        }
    }
}

private fun DrawScope.kathakaliDancer(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cycle = fract(cadence)
    val stamp = sin(TAU * cycle)
    val bob = 1.6f * abs(stamp)
    val skirtWave = 8.5f * sin(TAU * cycle)

    // Stage ground shadow
    ellipse(rgba(Art.ink, 0.18f), 0f, 1.0f, 42f, 3.6f)

    placed(0f, -bob) {
        // Aramandi bent knees and stamping feet
        val leftFootLift = if(stamp > 0f) stamp * 5.5f else 0f
        val rightFootLift = if(stamp < 0f) -stamp * 5.5f else 0f

        // Chilanka (golden anklet bells) on feet with strike sparkles
        placed(-14f, -leftFootLift) {
            line(Art.pacchaDark, 0f, -12f, 0f, 0f, 4.4f)
            repeat(3) { i -> drawCircle(Art.goldLight, 1.3f, o(-2.2f + i * 2.2f, -2.5f)) }
            if (leftFootLift > 3.5f) {
                drawCircle(rgba(Art.goldLight, 0.6f), 2.2f, o(0f, -2f))
            }
        }
        placed(14f, -rightFootLift) {
            line(Art.pacchaDark, 0f, -12f, 0f, 0f, 4.4f)
            repeat(3) { i -> drawCircle(Art.goldLight, 1.3f, o(-2.2f + i * 2.2f, -2.5f)) }
            if (rightFootLift > 3.5f) {
                drawCircle(rgba(Art.goldLight, 0.6f), 2.2f, o(0f, -2f))
            }
        }

        // Billowing flared layered skirt (Udukku / Pavada)
        curve(s, Art.ivory) {
            moveTo(-10f, -44f); lineTo(10f, -44f)
            q(28f + skirtWave * 0.4f, -22f, 34f + skirtWave, -10f)
            lineTo(-34f + skirtWave, -10f)
            q(-28f + skirtWave * 0.4f, -22f, -10f, -44f)
            close()
        }
        // Skirt pleat layers & rich red & gold decorative bands
        curve(s, Art.crimson) {
            moveTo(-34f + skirtWave, -10f); lineTo(34f + skirtWave, -10f)
            lineTo(36f + skirtWave, -4f); lineTo(-36f + skirtWave, -4f); close()
        }
        line(Art.gold, -36f + skirtWave, -4f, 36f + skirtWave, -4f, 2.4f)
        line(Art.goldLight, -34f + skirtWave, -10f, 34f + skirtWave, -10f, 1.4f)
        // Alternating red and ivory pleat drapes
        repeat(7) { i ->
            val px = -25f + i * 8f + skirtWave * (0.3f + i * 0.08f)
            line(if(i % 2 == 0) Art.crimsonDark else Art.ivoryShade, px * 0.4f, -44f, px, -10f, 1.3f)
        }

        // Upper body: Kanchuka (velvet jacket) and gold breastplate (Mala)
        curve(s, Art.crimsonDark) {
            moveTo(-9f, -66f); q(0f, -68f, 9f, -66f)
            lineTo(10f, -44f); lineTo(-10f, -44f); close()
        }
        // Golden garlands and chest ornaments
        repeat(4) { i ->
            val gy = -62f + i * 5f
            curve(s, Art.gold, Pens.fine) {
                moveTo(-7f, gy); q(0f, gy + 4.5f, 7f, gy)
            }
            drawCircle(Art.goldLight, 1.2f, o(0f, gy + 4f))
        }

        // White silk shoulder scarves (Uttariyam) with mirror tassels
        val scarfWave = sin(TAU * cycle + 1.2f) * 3.5f
        curve(s, Art.ivory, Pens.small) {
            moveTo(-8f, -65f); q(-15f, -52f, -17f + scarfWave, -32f)
            moveTo(8f, -65f); q(15f, -52f, 17f - scarfWave, -32f)
        }
        drawCircle(Art.goldLight, 2.0f, o(-17f + scarfWave, -32f))
        drawCircle(Art.goldLight, 2.0f, o(17f - scarfWave, -32f))

        // Kathakali Head with Paccha makeup & white Chutti border
        placed(0f, -73f) {
            // Golden circular Prabhamandalam (halo disc back)
            drawCircle(Art.gold, 18f, Offset.Zero)
            drawCircle(Art.crimson, 15f, Offset.Zero)
            drawCircle(Art.jadeDark, 12.5f, Offset.Zero)
            drawCircle(Art.goldLight, 10.5f, Offset.Zero, style = Pens.small)
            repeat(14) { i ->
                val ha = i * TAU / 14f
                drawCircle(Art.goldLight, 1.4f, o(cos(ha) * 16.5f, sin(ha) * 16.5f))
            }

            // Paccha green face
            drawOval(Art.kathakaliGreen, o(-6.5f, -7.5f), Size(13f, 15f))

            // White Chutti facial ridge (paper contour around jaw)
            curve(s, Color.White, Pens.small) {
                moveTo(-6f, -3.5f); q(-7f, 4f, 0f, 7.5f); q(7f, 4f, 6f, -3.5f)
            }

            // Dramatic expressive eyes (Navarasa netra abhinaya)
            val eyeLook = sin(TAU * p * 4f) * 1.6f
            drawOval(Color.White, o(-4.8f, -3f), Size(4.2f, 2.6f))
            drawOval(Color.White, o(0.6f, -3f), Size(4.2f, 2.6f))
            drawCircle(Art.charcoal, 1.1f, o(-2.7f + eyeLook, -1.7f))
            drawCircle(Art.charcoal, 1.1f, o(2.7f + eyeLook, -1.7f))
            drawCircle(Art.crimsonDark, 0.6f, o(-2.7f + eyeLook, -1.7f))
            drawCircle(Art.crimsonDark, 0.6f, o(2.7f + eyeLook, -1.7f))

            // High arched black eyebrows
            curve(s, Art.charcoal, Pens.fine) {
                moveTo(-5.5f, -4.2f); q(-2.8f, -7f, 0f, -4.8f); q(2.8f, -7f, 5.5f, -4.2f)
            }
            // Vermilion lips
            drawOval(Art.crimson, o(-2.2f, 3.4f), Size(4.4f, 2.0f))
            // Forehead tilak
            drawCircle(Art.gold, 1.2f, o(0f, -5f))
            drawCircle(Art.crimson, 0.7f, o(0f, -5f))

            // Kundalam (large golden ear ornaments)
            drawCircle(Art.gold, 3.0f, o(-8f, 0f))
            drawCircle(Art.crimson, 1.5f, o(-8f, 0f))
            drawCircle(Art.gold, 3.0f, o(8f, 0f))
            drawCircle(Art.crimson, 1.5f, o(8f, 0f))

            // Towering Kireedam crown (tiered golden spire)
            curve(s, Art.gold) {
                moveTo(-7.5f, -7.5f); lineTo(7.5f, -7.5f)
                lineTo(5f, -30f); lineTo(0f, -37f); lineTo(-5f, -30f); close()
            }
            line(Art.goldLight, 0f, -7.5f, 0f, -36f, 1.2f)
            repeat(4) { i ->
                val cy = -11.5f - i * 5.5f
                val hw = 6f - i * 1.2f
                line(Art.crimson, -hw, cy, hw, cy, 1.5f)
                drawCircle(Art.jade, 1.0f, o(0f, cy))
            }
            drawCircle(Art.goldLight, 1.8f, o(0f, -37f))
        }

        // Expressive Mudra hands with long silver fingernails
        val handWave = sin(TAU * cycle) * 14f
        // Right hand mudra (Pataka mudra held up)
        placed(12f, -54f, 1f, handWave) {
            line(Art.pacchaLight, 0f, 0f, 10f, -13f, 3.6f)
            drawCircle(Art.pacchaLight, 2.2f, o(10f, -13f))
            // Palm painted with red alaktaka dye
            drawCircle(Art.crimson, 1.1f, o(10f, -13f))
            repeat(4) { i ->
                line(Art.pacchaLight, 9f + i * 1.3f, -14f, 9.5f + i * 1.3f, -19f, 1.1f)
            }
        }
        // Left hand mudra (flaring out with long silver nails)
        placed(-12f, -54f, 1f, -handWave) {
            line(Art.pacchaLight, 0f, 0f, -10f, -9f, 3.6f)
            drawCircle(Art.pacchaLight, 2.2f, o(-10f, -9f))
            // Long silver claw finger extensions
            repeat(4) { i ->
                val fy = -8f - i * 1.3f
                line(Art.chrome, -10f, fy, -17f, fy - 2f, 1.0f)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// MAKAR SANKRANTI KITE DUEL (PATANG BAZI)
// Rooftop children operating spinning charkhi spool, fighter kites dipping
// and tangling in mid-air in an aerial kite-cutting duel.
// ---------------------------------------------------------------------------

private fun DrawScope.kiteDuelScene(
    x: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    // 1. Distant festival sky filled with soaring background kites
    distantFestivalKites(p, s)

    // 2. Rooftop children operating Charkhi and flying kite
    placed(0f, 0f) {
        charkhiChild(p, s)
        kiteFlyerChild(p, s)
    }

    // 3. Aerial fighter kites dueling across the wide sky
    aerialKiteDuel(p, s)
}

private fun DrawScope.distantFestivalKites(p: Float, s: SceneScratch) {
    // 6 miniature festive fighter kites soaring, banking, and dipping in distant sky
    val colors = listOf(
        Art.saffron to Art.crimson,
        Art.jade to Art.goldLight,
        Art.coral to Art.mustardYellow,
        Art.fieldGreen to Art.sun,
        Art.navyBlue to Art.coralLight,
        Art.crimson to Art.ivory
    )
    repeat(6) { i ->
        val kProgress = fract(p * (0.8f + i * 0.15f) + i * 0.16f)
        val kx = 40f + i * 42f + sin(TAU * kProgress * 2f + i) * 16f
        val ky = -135f + (i % 3) * 18f + cos(TAU * kProgress * 1.5f + i) * 10f
        val rot = sin(TAU * kProgress * 3f + i) * 22f
        val (c1, c2) = colors[i]
        placed(kx, ky, 0.42f, rot) {
            fighterKite(c1, c2, c1, s)
            // Tiny fluttering tail string
            val tailWave = sin(TAU * p * 6f + i) * 6f
            line(Art.chrome, 0f, 18f, tailWave, 28f, 0.7f)
        }
    }
}

private fun DrawScope.charkhiChild(p: Float, s: SceneScratch) {
    val t = cleanProgress(p)
    val isCut = t > 0.48f

    placed(-18f, 0f) {
        ellipse(rgba(Art.ink, 0.12f), 0f, 0.8f, 13f, 2.2f)
        // Folded legs
        curve(s, Art.navyBlue) {
            moveTo(-6f, -10f); lineTo(6f, -10f); lineTo(8.5f, 0f); lineTo(-8.5f, 0f); close()
        }
        // Kurta
        curve(s, Art.coral) {
            moveTo(-5.5f, -24f); q(0f, -26f, 5.5f, -24f); lineTo(6.5f, -10f); lineTo(-6.5f, -10f); close()
        }
        // Head
        drawCircle(Art.skinLight, 4.4f, o(0f, -28f))
        drawCircle(Art.hair, 4.4f, o(-1.2f, -30f))

        if (!isCut) {
            // Charkhi (wooden string spool) spinning rapidly with bright magenta glass manja
            placed(7f, -17f) {
                val spin = (p * 90f) * RAD_TO_DEG
                line(Art.teakDark, 0f, -10f, 0f, 10f, 2.6f)
                // Spool drum with wound bright pink/red glass manja
                drawOval(Art.crimsonLight, o(-6f, -7f), Size(12f, 14f))
                line(Art.crimson, -5f, -5f, 5f, 5f, 1.4f)
                placed(0f, 0f, 1f, spin) {
                    line(Art.teakLight, -7f, 0f, 7f, 0f, 1.6f)
                    line(Art.teakLight, 0f, -7f, 0f, 7f, 1.6f)
                    drawCircle(Art.gold, 1.4f, Offset.Zero)
                }
            }
            // Dynamic hand-over-hand winding arm motion
            val armPump = sin(TAU * p * 12f) * 2.5f
            arm(o(-4f, -22f), o(7f, -19f + armPump), Art.skinLight, s, -1f, 2.6f)
            arm(o(4f, -22f), o(7f, -15f - armPump), Art.skinLight, s, 1f, 2.6f)
        } else {
            // Victorious celebration: standing / cheering "Kai Po Che!"
            val cheerBounce = abs(sin(TAU * p * 6f)) * 3.5f
            placed(0f, -cheerBounce) {
                // Arms thrown up cheering joyfully
                arm(o(-4f, -22f), o(-10f, -40f), Art.skinLight, s, -1f, 2.8f)
                arm(o(4f, -22f), o(10f, -40f), Art.skinLight, s, 1f, 2.8f)
                drawCircle(Art.skinLight, 1.6f, o(-10f, -40f))
                drawCircle(Art.skinLight, 1.6f, o(10f, -40f))
            }
        }
    }
}

private fun DrawScope.kiteFlyerChild(p: Float, s: SceneScratch) {
    val t = cleanProgress(p)
    val isCut = t > 0.48f

    placed(14f, 0f) {
        val tug = sin(TAU * p * 8f) * 3.5f
        ellipse(rgba(Art.ink, 0.14f), 0f, 0.8f, 12f, 2.2f)
        // Athletic leaning stance: legs bent, gripping rooftop
        line(Art.charcoal, -3.5f, -15f, -5.5f, 0f, 3.6f)
        line(Art.charcoal, 3.5f, -15f, 5.5f, 0f, 3.6f)
        // Yellow kurta
        curve(s, Art.sun) {
            moveTo(-5.5f, -32f); q(0f, -34f, 5.5f, -32f); lineTo(6.5f, -15f); lineTo(-6.5f, -15f); close()
        }
        // Head tilted up looking at sky dogfight
        placed(1.5f, -36f, 1f, -18f) {
            drawCircle(Art.skinLight, 4.6f, Offset.Zero)
            drawCircle(Art.hair, 4.6f, o(-1.6f, -2f))
            drawCircle(Art.charcoal, 0.9f, o(2.4f, -1f)) // focused eye
            drawOval(Art.crimson, o(2.4f, 1.8f), Size(2.6f, 1.6f)) // cheering open mouth
        }

        val handX = 11f + tug
        val handY = -45f
        arm(o(-3f, -30f), o(handX, handY), Art.skinLight, s, -1f, 3.0f)
        drawCircle(Art.skinLight, 1.6f, o(handX, handY))

        // Manja string line ascending dynamically to Fighter Kite with tension arc
        val k1X = if (!isCut) 68f + sin(t * 22f) * 32f else 84f + sin(t * 10f) * 16f
        val k1Y = if (!isCut) -120f + cos(t * 18f) * 18f else -130f + sin(t * 14f) * 8f

        curve(s, Art.saffronLight, Pens.fine) {
            moveTo(handX, handY)
            q((handX + k1X) * 0.5f - 12f, (handY + k1Y) * 0.5f + 14f, k1X, k1Y)
        }
    }
}

private fun DrawScope.aerialKiteDuel(p: Float, s: SceneScratch) {
    val t = cleanProgress(p)
    val isCut = t > 0.48f

    // 1. Victorious Kite 1 (Saffron & Gold fighter kite with Crimson tail)
    val k1X = if (!isCut) {
        68f + sin(t * 22f) * 32f
    } else {
        84f + sin(t * 10f) * 16f
    }
    val k1Y = if (!isCut) {
        -120f + cos(t * 18f) * 18f
    } else {
        -130f + sin(t * 14f) * 8f  // Triumphant victory loop
    }
    val k1Rot = if (!isCut) sin(t * 20f) * 28f else 18f + sin(t * 12f) * 24f

    placed(k1X, k1Y, 1f, k1Rot) {
        fighterKite(Art.saffron, Art.gold, Art.crimson, s)
    }

    // 2. Challenging Kite 2 (Jade & Coral fighter kite)
    if (!isCut) {
        val duelPhase = t / 0.48f
        val k2X = 92f - sin(duelPhase * 20f) * 36f
        val k2Y = -114f + sin(duelPhase * 16f) * 24f
        val k2Rot = -22f - cos(duelPhase * 18f) * 32f
        placed(k2X, k2Y, 0.96f, k2Rot) {
            fighterKite(Art.jade, Art.coral, Art.ivory, s)
        }
        // Clashing vibrating manja lines with spark glints!
        val midX = (k1X + k2X) * 0.5f
        val midY = (k1Y + k2Y) * 0.5f
        val stringVibe = sin(TAU * p * 30f) * 2f
        curve(s, Art.chrome, Pens.fine) {
            moveTo(k1X, k1Y); q(midX + stringVibe, midY - 6f, k2X, k2Y)
        }
        // Crushed glass-powder friction sparks at cutting junction!
        drawCircle(rgba(Art.goldLight, 0.95f), 2.2f, o(midX, midY - 3f))
        drawCircle(rgba(Color.White, 0.9f), 1.0f, o(midX, midY - 3f))
    } else {
        // Severed kite fluttering, tumbling in wild spinning death spiral (Chakkar)
        val cutProgress = (t - 0.48f) / 0.52f
        val tumbleX = 85f + cutProgress * 115f
        val tumbleY = -108f + cutProgress * 98f + sin(cutProgress * 22f) * 15f
        val tumbleRot = cutProgress * 980f // multi-rotation tumble
        val tumbleScale = 0.96f * (1f - cutProgress * 0.48f) // shrinks into distance

        placed(tumbleX, tumbleY, tumbleScale, tumbleRot) {
            fighterKite(Art.jade, Art.coral, Art.ivory, s)
        }
        // Severed dangling string tail drifting erratically down
        curve(s, Art.chrome, Pens.fine) {
            val drift = sin(cutProgress * 18f) * 16f
            moveTo(tumbleX, tumbleY)
            q(tumbleX - 18f + drift, tumbleY + 22f, tumbleX - 34f, tumbleY + 44f)
        }

        // Celebratory confetti burst celebrating "Kai Po Che!"
        repeat(10) { i ->
            val confAge = fract(cutProgress * 2.8f + i * 0.10f)
            val cx = k1X - 28f + (i * 9f) + sin(confAge * 9f) * 18f
            val cy = k1Y + confAge * 55f
            val cCol = if(i % 3 == 0) Art.crimson else if(i % 3 == 1) Art.goldLight else Art.jadeLight
            line(cCol, cx, cy, cx + cos(i * 1.5f) * 4.5f, cy + sin(i * 1.5f) * 4.5f, 1.4f)
        }
    }
}

private fun DrawScope.fighterKite(mainColor: Color, accentColor: Color, tailColor: Color, s: SceneScratch) {
    // Diamond body of authentic Indian Patang
    curve(s, mainColor) {
        moveTo(0f, -14f); lineTo(14f, 0f); lineTo(0f, 14f); lineTo(-14f, 0f); close()
    }
    // Geometric Chilgoza dual-tone panels
    curve(s, accentColor) {
        moveTo(0f, -14f); lineTo(14f, 0f); lineTo(0f, 0f); close()
        moveTo(0f, 0f); lineTo(-14f, 0f); lineTo(0f, 14f); close()
    }
    // Bamboo spine (Thadda)
    line(Art.teakDark, 0f, -14f, 0f, 14f, 1.3f)
    // Curved bamboo bow spar (Kaap)
    curve(s, Art.teakLight, Pens.fine) {
        moveTo(-14f, 0f); q(0f, -11.5f, 14f, 0f)
    }
    // Triangular paper tail (Tukkal) with decorative fringe
    curve(s, tailColor) {
        moveTo(-3.8f, 14f); lineTo(3.8f, 14f); lineTo(0f, 22f); close()
    }
    line(tailColor, -1.5f, 22f, -2.5f, 26f, 0.8f)
    line(tailColor, 1.5f, 22f, 2.5f, 26f, 0.8f)
}

// ---------------------------------------------------------------------------
// MUMBAI DABBAWALA ON BICYCLE
// Crisp white kurta-pyjama & Gandhi topi, old roadster bicycle with turning
// pedals and spokes, loaded tiered tiffin crates, ting-ting bell.
// ---------------------------------------------------------------------------

private fun DrawScope.dabbawalaRide(
    p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    // Fast, spirited 4200ms Mumbai cadence (18 pedal revolutions)
    val cadence = p * 18f
    placed(0f, 0f) {
        dabbawalaBicycle(cadence, p, palette, dark, s)
    }
}

private fun DrawScope.dabbawalaBicycle(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cycle = fract(cadence)
    val pedalAngle = cycle * TAU
    val roll = sin(pedalAngle) * 1.5f // natural bike rocking roll

    ellipse(rgba(Art.ink, 0.18f), 0f, 1.0f, 62f, 2.8f)

    placed(0f, 0f, 1f, roll) {
        // Wheels at x = -38f (rear) and x = 38f (front), radius = 17f
        placed(-38f, -17f) { bicycleWheel(cadence, dark, s) }
        placed(38f, -17f) { bicycleWheel(cadence, dark, s) }

        // Classic black roadster bicycle diamond frame
        val bb = o(-4f, -17f)
        val rearHub = o(-38f, -17f)
        val frontHub = o(38f, -17f)
        val seatCluster = o(-16f, -38f)
        val headTubeTop = o(25f, -44f)
        val headTubeBottom = o(29f, -32f)

        line(Art.charcoal, rearHub.x, rearHub.y, seatCluster.x, seatCluster.y, 2.4f)
        line(Art.charcoal, rearHub.x, rearHub.y, bb.x, bb.y, 2.4f)
        line(Art.charcoal, bb.x, bb.y, seatCluster.x, seatCluster.y, 2.6f)
        line(Art.charcoal, bb.x, bb.y, headTubeBottom.x, headTubeBottom.y, 2.6f)
        line(Art.charcoal, seatCluster.x, seatCluster.y, headTubeTop.x, headTubeTop.y, 2.6f)
        line(Art.charcoal, frontHub.x, frontHub.y, headTubeBottom.x, headTubeBottom.y, 2.4f)
        line(Art.charcoal, headTubeBottom.x, headTubeBottom.y, headTubeTop.x, headTubeTop.y, 2.8f)

        // Mudguards with white safety paint tips
        curve(s, Art.charcoal, Pens.medium) {
            moveTo(-55f, -17f); q(-48f, -36f, -22f, -32f)
        }
        curve(s, Art.charcoal, Pens.medium) {
            moveTo(21f, -32f); q(48f, -36f, 55f, -17f)
        }
        line(Color.White, 48f, -28f, 55f, -17f, 2.0f)
        line(Color.White, -55f, -17f, -48f, -28f, 2.0f)

        // Saddle
        line(Art.chrome, seatCluster.x, seatCluster.y, seatCluster.x - 2f, seatCluster.y - 6f, 2.2f)
        curve(s, Art.teakDark) {
            moveTo(seatCluster.x - 7.5f, seatCluster.y - 7f)
            lineTo(seatCluster.x + 5.5f, seatCluster.y - 7f)
            lineTo(seatCluster.x + 3.5f, seatCluster.y - 5f)
            lineTo(seatCluster.x - 6.5f, seatCluster.y - 5f); close()
        }

        // Handlebars swept back
        line(Art.chrome, headTubeTop.x, headTubeTop.y, headTubeTop.x - 1f, headTubeTop.y - 7f, 2.2f)
        curve(s, Art.chrome, Pens.medium) {
            moveTo(headTubeTop.x - 6f, headTubeTop.y - 7f)
            lineTo(headTubeTop.x + 2f, headTubeTop.y - 7f)
            lineTo(headTubeTop.x - 5f, headTubeTop.y - 4f)
        }
        line(Art.charcoal, headTubeTop.x - 5f, headTubeTop.y - 4f, headTubeTop.x - 9f, headTubeTop.y - 3f, 2.8f)

        // Handlebar bell flicking with dual "ting-ting" chime soundwaves
        val bellPulse = (sin(p * 32f) * 0.5f + 0.5f).coerceIn(0f, 1f)
        drawCircle(Art.chrome, 2.4f, o(headTubeTop.x, headTubeTop.y - 9f))
        drawCircle(Art.brass, 1.2f, o(headTubeTop.x, headTubeTop.y - 9f))
        if (bellPulse > 0.35f) {
            drawArc(rgba(Art.goldLight, bellPulse), -120f, 90f, false, o(headTubeTop.x - 6f, headTubeTop.y - 15f), Size(12f, 12f), style = Pens.fine)
            drawArc(rgba(Art.gold, bellPulse * 0.7f), -130f, 110f, false, o(headTubeTop.x - 9f, headTubeTop.y - 18f), Size(18f, 18f), style = Pens.fine)
        }

        // Heavy-duty rear cargo rack & long wooden Dabba crate
        val crateVibe = 0.8f * sin(TAU * p * 18f)
        line(Art.charcoal, rearHub.x, rearHub.y, -34f, -36f, 2.2f)
        line(Art.charcoal, seatCluster.x, seatCluster.y, -46f, -36f, 2.2f)

        placed(0f, crateVibe) {
            // Long wooden crate mounted on carrier
            box(Art.teak, -64f, -42f, 40f, 7.5f, 1.4f)
            line(Art.teakLight, -64f, -39f, -24f, -39f, 1.0f)
            line(Art.teakDark, -52f, -42f, -52f, -34.5f, 1.2f)
            line(Art.teakDark, -38f, -42f, -38f, -34.5f, 1.2f)

            // Stacked tiered stainless-steel tiffin boxes with route coding
            repeat(4) { i ->
                val dx = -60f + i * 9.2f
                repeat(3) { tier ->
                    val dy = -44f - tier * 5.4f
                    drawRoundRect(Art.chrome, o(dx, dy), Size(8f, 5f), CornerRadius(1f))
                    line(Color.White, dx + 0.9f, dy + 0.6f, dx + 0.9f, dy + 4.4f, 0.9f)
                }
                // Brass carry handle & clips
                line(Art.brass, dx - 0.5f, -61f, dx + 8.5f, -61f, 1.1f)
                line(Art.brass, dx - 0.5f, -61f, dx - 0.5f, -44f, 0.9f)
                line(Art.brass, dx + 8.5f, -61f, dx + 8.5f, -44f, 0.9f)
                // Color-coded Mumbai railway delivery marking on top (VLP, CSMT, BND, DDR)
                val codeCol = if(i == 0) Art.crimson else if(i == 1) Art.jade else if(i == 2) Art.saffron else Art.sun
                drawCircle(codeCol, 1.2f, o(dx + 4f, -61.5f))
            }

            // Handlebar basket with two extra dabbas
            box(Art.teakDark, 28f, -44f, 13f, 10f, 1.5f)
            repeat(2) { i ->
                val bx = 30f + i * 5.8f
                drawRoundRect(Art.chrome, o(bx, -49f), Size(5.4f, 13f), CornerRadius(1f))
                line(Color.White, bx + 0.7f, -48.5f, bx + 0.7f, -36.5f, 0.8f)
            }
        }

        // Pedals and Dabbawala legs kinematics
        val crankR = 5.4f
        val pedalX1 = bb.x + cos(pedalAngle) * crankR
        val pedalY1 = bb.y + sin(pedalAngle) * crankR
        val pedalX2 = bb.x - cos(pedalAngle) * crankR
        val pedalY2 = bb.y - sin(pedalAngle) * crankR

        line(Art.chrome, bb.x, bb.y, pedalX1, pedalY1, 2.2f)
        line(Art.charcoal, pedalX1 - 2.8f, pedalY1, pedalX1 + 2.8f, pedalY1, 2.4f)

        // Far leg pedalling (Leg 2)
        cyclistLeg(seatCluster.x, seatCluster.y - 8f, pedalX2, pedalY2, Art.ivoryShade, s)

        // Dabbawala Torso & Kurta
        val kurtaFlutter = sin(p * 36f) * 2.2f
        curve(s, Art.ivory) {
            moveTo(seatCluster.x - 3f + kurtaFlutter, seatCluster.y - 8f)
            lineTo(headTubeTop.x - 14f, headTubeTop.y - 15f)
            lineTo(headTubeTop.x - 8f, headTubeTop.y - 12f)
            lineTo(seatCluster.x + 5f, seatCluster.y - 8f)
            close()
        }
        line(Art.ivoryShade, seatCluster.x, seatCluster.y - 8f, headTubeTop.x - 11f, headTubeTop.y - 14f, 1.2f)

        // Arms holding handlebars
        arm(o(headTubeTop.x - 11f, headTubeTop.y - 14f), o(headTubeTop.x - 6f, headTubeTop.y - 4f), Art.ivory, s, 1f, 3.4f)
        drawCircle(Art.skinLight, 1.6f, o(headTubeTop.x - 6f, headTubeTop.y - 4f))

        // Head with crisp white Gandhi Topi
        placed(headTubeTop.x - 14f, headTubeTop.y - 20f) {
            drawPath(Shapes.rowerFace, Art.skin)
            drawPath(Shapes.moustache, Art.hair)
            // White Gandhi Topi (boat cap)
            curve(s, Art.ivory) {
                moveTo(-6.5f, -4f); q(-2f, -11f, 6.5f, -8f)
                lineTo(8.5f, -4f); lineTo(-6.5f, -4f); close()
            }
            line(Art.ivoryShade, -5f, -4f, 6.5f, -7.5f, 1.0f)
        }

        // Near leg pedalling (Leg 1)
        cyclistLeg(seatCluster.x, seatCluster.y - 8f, pedalX1, pedalY1, Art.ivory, s)
    }
}

private fun DrawScope.cyclistLeg(hipX: Float, hipY: Float, footX: Float, footY: Float, trouserCol: Color, s: SceneScratch) {
    val dX = footX - hipX; val dY = footY - hipY
    val raw = sqrt(dX * dX + dY * dY).coerceAtLeast(0.001f)
    val d = min(raw, 25f)
    val l1 = 13.8f; val l2 = 13.8f
    val along = (l1 * l1 - l2 * l2 + d * d) / (2f * d)
    val rise = sqrt(max(0f, l1 * l1 - along * along))
    val knee = o(hipX + dX / raw * along + dY / raw * rise, hipY + dY / raw * along - dX / raw * rise)

    curve(s, trouserCol, Stroke(3.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)) {
        moveTo(hipX, hipY); lineTo(knee.x, knee.y); lineTo(footX, footY)
    }
    line(Art.teakDark, footX - 3.8f, footY + 1f, footX + 3.8f, footY + 1f, 2.4f)
}

private fun DrawScope.bicycleWheel(cadence: Float, dark: Boolean, s: SceneScratch) {
    val r = 17f
    drawCircle(Art.charcoal, r, Offset.Zero, style = Pens.bold)
    drawCircle(Art.chrome, r - 1.5f, Offset.Zero, style = Pens.fine)
    drawCircle(Art.chrome, 2.4f, Offset.Zero)

    val spin = cadence * TAU
    repeat(8) { i ->
        val a = spin + i * TAU / 8f
        line(rgba(Art.chrome, if(dark) 0.55f else 0.70f), 0f, 0f, cos(a) * (r - 1.5f), sin(a) * (r - 1.5f), 0.8f)
    }
}

// ---------------------------------------------------------------------------
// RAJASTHAN CAMEL CARAVAN (THAR DESERT)
// Turbaned Rajasthani nomadic trader leading two pacing camels across
// desert dunes with embroidered mirror-work saddlecloths and swaying bells.
// ---------------------------------------------------------------------------

private fun DrawScope.camelCaravanWalk(
    distance: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    // 1. Rajasthani nomadic trader / Rabari leading at front
    placed(98f, 0f) { rajasthaniDriver(distance, p, s) }

    // Lead rope connecting trader to Camel 1
    val leadSway = 2.4f * sin(TAU * p * 2.5f)
    curve(s, Art.chestnutDark, Pens.small) {
        moveTo(92f, -22f); q(68f, -12f + leadSway, 46f, -54f)
    }

    // 2. Front lead Camel (ornate embroidered blanket, Gorband, brass bell)
    placed(20f, 0f) { desertCamel(distance, p, palette, dark, s, far = false, phase = 0f) }

    // Connecting rope from Camel 1 to Camel 2
    val caravanRopeSway = 3.0f * sin(TAU * p * 2.5f + 1f)
    curve(s, Art.chestnutDark, Pens.small) {
        moveTo(-16f, -42f); q(-52f, -18f + caravanRopeSway, -92f, -48f)
    }

    // 3. Trailing Camel in caravan (depth perspective)
    placed(-118f, -2.5f, 0.90f) { desertCamel(distance, p, palette, dark, s, far = true, phase = 0.5f) }
}

private fun DrawScope.rajasthaniDriver(distance: Float, p: Float, s: SceneScratch) {
    val cycle = fract(distance * 0.55f / 36f)
    val bob = -0.6f + 0.6f * cos(TAU * cycle * 2f)

    ellipse(rgba(Art.ink, 0.14f), 0f, 0.9f, 18f, 2.4f)

    driverLeg(0f, cycle + 0.5f, s, far = true)

    placed(0f, bob) {
        // White cotton Angarkha
        curve(s, Art.ivory) {
            moveTo(-5.5f, -34f); q(0f, -36f, 5.5f, -34f); lineTo(6.5f, -16f); lineTo(-6.5f, -16f); close()
        }
        line(Art.crimson, -6.5f, -16f, 6.5f, -16f, 2.2f)

        // Head and towering royal red & saffron Rajasthani Pagri (turban)
        placed(0f, -41f) {
            drawPath(Shapes.rowerFace, Art.skin)
            drawPath(Shapes.moustache, Art.hair)
            curve(s, Art.crimson) {
                moveTo(-7.5f, -4f); q(-3f, -15f, 6.5f, -14f); q(13f, -12f, 8.5f, -3f); close()
            }
            curve(s, Art.saffron, Pens.small) {
                moveTo(-6.5f, -7f); q(0f, -13f, 7.5f, -6f)
            }
            val flutter = sin(TAU * p * 4f) * 3.5f
            curve(s, Art.crimson, Pens.small) {
                moveTo(-7.5f, -5f); q(-13f, -6f + flutter, -16f, 2f + flutter * 1.5f)
            }
        }

        // Arms: holding shepherd's stick (Lathi) and camel lead rope
        arm(o(-4f, -30f), o(6f, -22f), Art.ivory, s, -1f, 3.4f)
        drawCircle(Art.skinLight, 1.5f, o(6f, -22f))
        line(Art.teakDark, 6f, -35f, 7f, 0f, 2.0f)
    }

    driverLeg(0f, cycle, s, far = false)
}

private fun DrawScope.driverLeg(hipX: Float, cycle: Float, s: SceneScratch, far: Boolean) {
    val q = fract(cycle)
    val support = 0.55f
    val inAir = q > support
    val t = if(inAir) (q - support) / (1f - support) else q / support
    val footX = hipX + if(inAir) mix(-10f, 11f, ease(t)) else mix(11f, -10f, t)
    val footY = if(inAir) -5.5f * sin(PI.toFloat() * t) else 0f

    val hip = o(hipX, -16f)
    val foot = o(footX, footY)
    val dX = foot.x - hip.x; val dY = foot.y - hip.y
    val raw = sqrt(dX * dX + dY * dY).coerceAtLeast(0.001f)
    val d = min(raw, 18.5f)
    val l1 = 9.5f; val l2 = 9.5f
    val along = (l1 * l1 - l2 * l2 + d * d) / (2f * d)
    val rise = sqrt(max(0f, l1 * l1 - along * along))
    val knee = o(hip.x + dX / raw * along + dY / raw * rise, hip.y + dY / raw * along - dX / raw * rise)

    val clothCol = if(far) Art.ivoryShade else Art.ivory
    curve(s, clothCol, Stroke(3.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)) {
        moveTo(hip.x, hip.y); lineTo(knee.x, knee.y); lineTo(foot.x, foot.y - 2f)
    }
    placed(foot.x, foot.y) {
        curve(s, Art.chestnutDark) {
            moveTo(-4f, -2.5f); lineTo(3f, -2.5f); q(5.5f, -2f, 6f, -4.5f); lineTo(6f, -0.8f); lineTo(-4f, -0.8f); close()
        }
    }
}

private fun DrawScope.desertCamel(
    distance: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
    far: Boolean, phase: Float,
) {
    val coatCol = if(far) Art.khakiDark else Art.khaki
    val shadeCol = Art.teakDark
    val bob = 1.3f * sin(TAU * (distance * 0.55f / 36f + phase) * 2f)

    // Camel Pacing Gait (both legs on one side move forward together!)
    val leftGait = fract(distance * 0.55f / 36f + phase)
    val rightGait = fract(distance * 0.55f / 36f + phase + 0.5f)

    ellipse(rgba(palette.soft, if(far) 0.10f else 0.16f), 0f, 1.2f, 56f, 2.8f)

    // Far legs (Left side)
    camelLeg(-26f, -42f + bob, leftGait, coatCol, s, front = false, far = true)
    camelLeg(24f, -42f + bob, leftGait, coatCol, s, front = true, far = true)

    placed(0f, bob) {
        val tailSway = sin(TAU * p * 3.5f + phase * 2f) * 3.5f
        curve(s, coatCol, Pens.bold) {
            moveTo(-36f, -52f); q(-45f, -42f, -43f + tailSway, -28f)
        }
        drawCircle(shadeCol, 2.6f, o(-43f + tailSway, -28f))

        curve(s, coatCol) {
            moveTo(-36f, -54f)
            q(-12f, -58f, -2f, -74f)
            q(8f, -74f, 14f, -54f)
            lineTo(26f, -52f)
            lineTo(24f, -38f); lineTo(-32f, -38f); close()
        }
        curve(s, rgba(shadeCol, 0.25f), Pens.fine) {
            moveTo(-14f, -58f); q(-2f, -72f, 8f, -58f)
        }

        val neckBob = sin(TAU * p * 2.2f + phase * 2f) * 1.8f
        placed(24f, -50f, 1f, neckBob) {
            curve(s, coatCol) {
                moveTo(0f, 0f); q(14f, -14f, 12f, -32f)
                lineTo(18f, -32f); q(22f, -12f, 5f, 2f); close()
            }
            placed(14f, -32f) {
                drawOval(coatCol, o(-2f, -7f), Size(15f, 9f))
                drawCircle(coatCol, 2.4f, o(0f, -8f))
                drawCircle(Art.charcoal, 1.4f, o(5.5f, -4.5f))
                drawCircle(Color.White, 0.5f, o(6f, -5f))
                line(shadeCol, 8.5f, -1f, 13f, -2f, 1.2f)
                drawCircle(Art.crimson, 1.3f, o(11.5f, -3.5f))
            }

            // Gorband (ornate Rajasthani braided neck breastplate with pom-poms & brass bells)
            curve(s, Art.crimson, Pens.bold) {
                moveTo(2f, -2f); q(14f, -12f, 13f, -28f)
            }
            repeat(5) { i ->
                val gy = -5f - i * 5.2f
                val gx = 5f + i * 1.8f
                val pomCol = if(i % 3 == 0) Art.saffron else if(i % 3 == 1) Art.jade else Art.goldLight
                drawCircle(pomCol, 1.8f, o(gx, gy))
            }
            val bellSway = sin(TAU * p * 4.5f + phase * 3f) * 3.5f
            line(Art.brass, 7f, -12f, 7f + bellSway, -4f, 1.5f)
            drawCircle(Art.brass, 2.6f, o(7f + bellSway, -3f))
            drawCircle(Art.goldLight, 1.0f, o(7f + bellSway, -3.5f))
        }

        // Embroidered mirror-work saddlecloth over hump
        curve(s, Art.crimson) {
            moveTo(-22f, -60f); lineTo(12f, -60f); lineTo(14f, -42f); lineTo(-24f, -42f); close()
        }
        line(Art.gold, -24f, -42f, 14f, -42f, 2.0f)
        repeat(4) { i ->
            val mx = -18f + i * 8.5f
            drawCircle(Art.chrome, 1.9f, o(mx, -51f))
            drawCircle(Color.White, 0.9f, o(mx - 0.4f, -51.4f))
            drawCircle(Art.gold, 2.4f, o(mx, -51f), style = Pens.fine)
        }
        repeat(5) { i ->
            val tx = -22f + i * 7.5f
            val tSway = sin(TAU * p * 4f + i) * 2.2f
            line(if(i % 2 == 0) Art.saffron else Art.jade, tx, -42f, tx + tSway, -35f, 1.3f)
            drawCircle(Art.goldLight, 1.2f, o(tx + tSway, -34.5f))
        }
    }

    // Near legs (Right side)
    camelLeg(-24f, -42f + bob, rightGait, coatCol, s, front = false, far = false)
    camelLeg(26f, -42f + bob, rightGait, coatCol, s, front = true, far = false)
}

private fun DrawScope.camelLeg(
    rootX: Float, rootY: Float, gait: Float, coatCol: Color, s: SceneScratch, front: Boolean, far: Boolean,
) {
    val q = fract(gait)
    val support = 0.58f
    val inAir = q > support
    val t = if(inAir) (q - support) / (1f - support) else q / support
    val footX = rootX + if(inAir) mix(-15f, 16f, ease(t)) else mix(16f, -15f, t)
    val footY = if(inAir) -8.5f * sin(PI.toFloat() * t) else 0f

    val root = o(rootX, rootY)
    val foot = o(footX, footY)
    val dX = foot.x - root.x; val dY = foot.y - root.y
    val raw = sqrt(dX * dX + dY * dY).coerceAtLeast(0.001f)
    val d = min(raw, 44f)
    val l1 = 22f; val l2 = 22.5f
    val along = (l1 * l1 - l2 * l2 + d * d) / (2f * d)
    val rise = sqrt(max(0f, l1 * l1 - along * along))
    val bend = if(front) -1f else 1f
    val knee = o(root.x + dX / raw * along - dY / raw * rise * bend, root.y + dY / raw * along + dX / raw * rise * bend)

    val boneCol = if(far) Art.khakiDark else coatCol
    taperedBone(root, knee, 4.0f, 2.8f, boneCol, s)
    taperedBone(knee, foot, 2.8f, 2.0f, boneCol, s)
    drawCircle(boneCol, 2.6f, knee)

    // Wide padded split-toed camel foot (sand-adapted)
    placed(foot.x, foot.y) {
        drawOval(Art.teakDark, o(-4.5f, -2.5f), Size(9f, 3.2f))
        line(Art.khaki, -2f, -1f, -2f, 0f, 0.9f)
    }
}

// ---------------------------------------------------------------------------
// VILLAGE POSTMAN (DAKIA) ON OLD ROADSTER
// Khaki uniform postman on roadster bicycle with bulging leather satchel,
// letters fluttering out into slipstream, and cheerful indie dog trotting.
// ---------------------------------------------------------------------------

private fun DrawScope.villagePostmanRide(
    p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    // Brisk rural delivery pace (15 revolutions)
    val cadence = p * 15f

    // 1. Letters playfully fluttering in slipstream behind postman
    flyingLetters(p, s)

    // 2. Postman riding roadster bicycle
    placed(0f, 0f) { postmanBicycle(cadence, p, palette, dark, s) }

    // 3. Cheerful village indie dog galloping beside front wheel
    placed(58f, 0f) { villageDog(p, s) }
}

private fun DrawScope.flyingLetters(p: Float, s: SceneScratch) {
    repeat(5) { i ->
        val letterAge = fract(p * 3.4f + i * 0.20f)
        val lx = -46f - letterAge * 85f
        val ly = -32f + sin(letterAge * 16f + i * 1.8f) * 15f
        val rot = sin(letterAge * 24f + i) * 48f
        val scale = 1f - letterAge * 0.38f

        placed(lx, ly, scale, rot) {
            when (i % 4) {
                0 -> {
                    // Blue inland letter (Antardeshiye Patra)
                    drawRoundRect(Color(0xFF88C9EE), o(-5f, -3.5f), Size(10f, 7f), CornerRadius(0.8f))
                    line(Art.navyBlue, -5f, -3.5f, 0f, 0.8f, 0.7f)
                    line(Art.navyBlue, 5f, -3.5f, 0f, 0.8f, 0.7f)
                    drawRect(Art.crimson, o(2.2f, -2.8f), Size(2.2f, 2.0f))
                    line(Art.navyBlue, -3.5f, 2.0f, 1.5f, 2.0f, 0.6f)
                }
                1 -> {
                    // Golden-yellow postcard with red stamp & cancellation mark
                    drawRoundRect(Art.sun, o(-5.5f, -3.5f), Size(11f, 7f), CornerRadius(0.6f))
                    line(Art.charcoal, 0f, -3.5f, 0f, 3.5f, 0.6f)
                    drawRect(Art.crimson, o(2.6f, -3f), Size(2.2f, 2.0f))
                    // Round postmark cancellation circle
                    drawCircle(Art.charcoal, 1.6f, o(2.0f, -1.8f), style = Pens.fine)
                    line(Art.charcoal, -4.5f, 1.8f, -1.0f, 1.8f, 0.5f)
                }
                2 -> {
                    // Classic white airmail envelope with red/blue diagonal border
                    drawRoundRect(Color.White, o(-5f, -3.2f), Size(10f, 6.4f), CornerRadius(0.8f))
                    line(Art.crimson, -4.8f, -3f, 4.8f, 3f, 0.8f)
                    line(Art.navyBlue, -4.8f, 3f, 4.8f, -3f, 0.8f)
                    drawRect(Art.crimson, o(2.2f, -2.8f), Size(2.0f, 1.8f))
                }
                else -> {
                    // Green registered speed post cover
                    drawRoundRect(Art.ivory, o(-5f, -3.2f), Size(10f, 6.4f), CornerRadius(0.8f))
                    box(Art.fieldGreen, -4.5f, -2.5f, 3.5f, 2.0f, 0.3f)
                    drawRect(Art.crimson, o(2.2f, -2.8f), Size(2.0f, 1.8f))
                    line(Art.charcoal, -3f, 1.5f, 3f, 1.5f, 0.5f)
                }
            }
        }
    }
}

private fun DrawScope.postmanBicycle(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cycle = fract(cadence)
    val pedalAngle = cycle * TAU
    val bumpSway = sin(TAU * cadence * 2f) * 0.8f

    ellipse(rgba(Art.ink, 0.18f), 0f, 1.0f, 60f, 2.8f)

    placed(0f, bumpSway) {
        placed(-36f, -17f) { bicycleWheel(cadence, dark, s) }
        placed(36f, -17f) { bicycleWheel(cadence, dark, s) }

        val bb = o(-3f, -17f)
        val rearHub = o(-36f, -17f)
        val frontHub = o(36f, -17f)
        val seatCluster = o(-14f, -37f)
        val headTubeTop = o(24f, -43f)
        val headTubeBottom = o(28f, -32f)

        // Heavy black roadster double-bar diamond frame
        line(Art.charcoal, rearHub.x, rearHub.y, seatCluster.x, seatCluster.y, 2.6f)
        line(Art.charcoal, rearHub.x, rearHub.y, bb.x, bb.y, 2.6f)
        line(Art.charcoal, bb.x, bb.y, seatCluster.x, seatCluster.y, 2.8f)
        line(Art.charcoal, bb.x, bb.y, headTubeBottom.x, headTubeBottom.y, 2.8f)
        // Double top tube characteristic of Indian heavy roadsters
        line(Art.charcoal, seatCluster.x, seatCluster.y, headTubeTop.x, headTubeTop.y, 2.6f)
        line(Art.charcoal, seatCluster.x, seatCluster.y + 3f, headTubeTop.x, headTubeTop.y + 3f, 1.8f)
        line(Art.charcoal, frontHub.x, frontHub.y, headTubeBottom.x, headTubeBottom.y, 2.6f)
        line(Art.charcoal, headTubeBottom.x, headTubeBottom.y, headTubeTop.x, headTubeTop.y, 3.0f)

        // Front chrome dynamo bullet headlamp casting forward beam
        placed(headTubeBottom.x + 3f, headTubeBottom.y - 3f) {
            box(Art.charcoal, -2f, -2.5f, 4f, 5f, 0.8f)
            drawOval(Art.chrome, o(0f, -3f), Size(6f, 6f))
            drawCircle(Art.goldLight, 2.2f, o(3f, 0f))
            drawCircle(Color.White, 1.2f, o(3f, 0f))
            curve(s, rgba(Art.sun, if(dark) 0.35f else 0.22f)) {
                moveTo(4f, -2f); lineTo(4f, 2f); lineTo(45f, 16f); lineTo(35f, 16f); close()
            }
        }
        // Front mudguard with red triangular India Post pennant flag
        val flagWave = sin(TAU * p * 6f) * 1.5f
        placed(frontHub.x + 12f, frontHub.y - 12f) {
            line(Art.chrome, 0f, 0f, 0f, -8f, 1.0f)
            curve(s, Art.crimson) {
                moveTo(0f, -8f); lineTo(7f, -5.5f + flagWave); lineTo(0f, -3f); close()
            }
        }

        // Full steel chain guard
        curve(s, Art.charcoal) {
            moveTo(bb.x - 3f, bb.y - 4f); lineTo(rearHub.x + 3f, rearHub.y - 2f)
            lineTo(rearHub.x + 3f, rearHub.y + 2f); lineTo(bb.x - 3f, bb.y + 4f); close()
        }
        drawCircle(Art.chrome, 3.8f, o(bb.x, bb.y))

        // Rear parcel carrier loaded with tied mail packages
        box(Art.chestnutLight, -49f, -42f, 19f, 9.0f, 1.2f)
        line(Art.teakDark, -49f, -38f, -30f, -38f, 1.0f)
        line(Art.teakDark, -39.5f, -42f, -39.5f, -33f, 1.0f)
        // Red sealing wax stamps on parcels
        drawCircle(Art.crimson, 1.2f, o(-44f, -38f))
        drawCircle(Art.crimson, 1.2f, o(-35f, -38f))

        // Pedals rotating on 360 degree crank
        val crankR = 5.5f
        val pedalX1 = bb.x + cos(pedalAngle) * crankR
        val pedalY1 = bb.y + sin(pedalAngle) * crankR
        val pedalX2 = bb.x - cos(pedalAngle) * crankR
        val pedalY2 = bb.y - sin(pedalAngle) * crankR

        line(Art.chrome, bb.x, bb.y, pedalX1, pedalY1, 2.2f)
        line(Art.charcoal, pedalX1 - 2.8f, pedalY1, pedalX1 + 2.8f, pedalY1, 2.5f)

        // Far leg
        cyclistLeg(seatCluster.x, seatCluster.y - 8f, pedalX2, pedalY2, Art.khakiDark, s)

        // Leather saddle with twin suspension coil springs
        drawOval(Art.chestnutDark, o(seatCluster.x - 4f, seatCluster.y - 6f), Size(9f, 3.5f))
        line(Art.chrome, seatCluster.x - 2f, seatCluster.y - 4f, seatCluster.x - 2f, seatCluster.y, 1.5f)
        line(Art.chrome, seatCluster.x + 2f, seatCluster.y - 4f, seatCluster.x + 2f, seatCluster.y, 1.5f)

        // Postman's torso in khaki uniform
        curve(s, Art.khaki) {
            moveTo(seatCluster.x - 3f, seatCluster.y - 8f)
            lineTo(headTubeTop.x - 14f, headTubeTop.y - 15f)
            lineTo(headTubeTop.x - 8f, headTubeTop.y - 12f)
            lineTo(seatCluster.x + 5f, seatCluster.y - 8f)
            close()
        }
        // Red collar and shoulder epaulettes
        line(Art.crimson, headTubeTop.x - 13f, headTubeTop.y - 16f, headTubeTop.x - 9f, headTubeTop.y - 13f, 2.2f)
        drawCircle(Art.gold, 0.9f, o(headTubeTop.x - 11f, headTubeTop.y - 14.5f))

        // Bulging dark leather mail satchel (Dak Thaila) slung across chest
        curve(s, Art.chestnutDark) {
            moveTo(headTubeTop.x - 15f, headTubeTop.y - 15f); lineTo(seatCluster.x + 2f, seatCluster.y - 12f)
        }
        box(Art.chestnutDark, seatCluster.x - 5f, seatCluster.y - 19f, 14f, 12f, 2.2f)
        // Brass buckle clasp & stamped envelopes peeking out
        drawRect(Art.gold, o(seatCluster.x + 1f, -24f), Size(3.0f, 2.4f))
        drawRect(Color.White, o(seatCluster.x + 2.5f, -28.5f), Size(5.5f, 4.5f))
        drawRect(Art.crimson, o(seatCluster.x + 6f, -28f), Size(1.5f, 1.5f))

        // Arms holding curved chrome handlebars
        arm(o(headTubeTop.x - 11f, headTubeTop.y - 14f), o(headTubeTop.x - 5f, headTubeTop.y - 4f), Art.khaki, s, 1f, 3.6f)
        drawCircle(Art.skinLight, 1.7f, o(headTubeTop.x - 5f, headTubeTop.y - 4f))

        // Shiny chrome bell on handlebar with ting-ting sound rings!
        placed(headTubeTop.x - 2f, headTubeTop.y - 7f) {
            drawCircle(Art.chrome, 2.2f, Offset.Zero)
            drawCircle(Color.White, 1.0f, o(-0.5f, -0.5f))
            val chimeAge = fract(p * 5f)
            if (chimeAge < 0.6f) {
                val chimeAlpha = (1f - chimeAge / 0.6f) * 0.7f
                drawArc(rgba(Art.goldLight, chimeAlpha), -45f, 90f, false, o(-3.5f - chimeAge * 5f, -3.5f - chimeAge * 5f), Size(7f + chimeAge * 10f, 7f + chimeAge * 10f), style = Pens.fine)
            }
        }

        // Postman's face, rustic moustache, and peaked postal cap
        placed(headTubeTop.x - 14f, headTubeTop.y - 20f) {
            drawPath(Shapes.rowerFace, Art.skin)
            drawPath(Shapes.moustache, Art.hair)
            // Khaki postal cap with red band & golden India Post emblem
            curve(s, Art.khaki) {
                moveTo(-6.5f, -4f); lineTo(6.5f, -4f); lineTo(5.5f, -9f); lineTo(-5.5f, -9f); close()
            }
            line(Art.crimson, -6.5f, -4f, 6.5f, -4f, 1.6f)
            line(Art.charcoal, 3f, -4f, 9.5f, -3f, 1.8f) // peak visor
            drawCircle(Art.gold, 1.2f, o(0f, -6.5f)) // golden horn badge
        }

        // Near leg pumping pedal on downstroke
        cyclistLeg(seatCluster.x, seatCluster.y - 8f, pedalX1, pedalY1, Art.khaki, s)
    }
}

private fun DrawScope.villageDog(p: Float, s: SceneScratch) {
    // Cheerful Indian Indie dog bounding happily beside postman
    val gallop = fract(p * 8f)
    val bounce = 5.2f * abs(sin(TAU * gallop))
    val tailWag = sin(TAU * p * 16f) * 12f

    ellipse(rgba(Art.ink, 0.14f), 0f, 0.8f, 22f, 2.5f)

    placed(0f, -bounce) {
        // High curved sickle tail wagging furiously with white tip
        placed(-14f, -18f, 1f, tailWag) {
            curve(s, Art.dogDark, Pens.bold) {
                moveTo(0f, 0f); q(-6f, -10f, -2f, -17f)
            }
            drawCircle(Color.White, 1.6f, o(-2f, -17f))
        }

        // Dog torso: fawn coat with white chest blaze
        drawOval(Art.dogTan, o(-14f, -20f), Size(22f, 10f))
        drawOval(Color.White, o(-4f, -16f), Size(10f, 6f))

        // True 4-phase canine bounding legs with white socks on paws
        val legSwing1 = sin(TAU * gallop) * 16f
        val legSwing2 = -sin(TAU * gallop) * 16f

        line(Art.dogDark, -10f, -14f, -10f + legSwing1, 0f, 2.8f)
        line(Art.dogTan, -7f, -14f, -7f + legSwing2, 0f, 2.8f)
        line(Art.dogDark, 5f, -14f, 5f + legSwing2, 0f, 2.8f)
        line(Art.dogTan, 8f, -14f, 8f + legSwing1, 0f, 2.8f)
        // White sock paws
        drawCircle(Color.White, 1.2f, o(-10f + legSwing1, 0f))
        drawCircle(Color.White, 1.2f, o(-7f + legSwing2, 0f))
        drawCircle(Color.White, 1.2f, o(5f + legSwing2, 0f))
        drawCircle(Color.White, 1.2f, o(8f + legSwing1, 0f))

        // Dog head, floppy bouncing ears, and happy panting pink tongue
        placed(9f, -22f) {
            drawCircle(Art.dogTan, 5.0f, Offset.Zero)
            drawOval(Art.dogDark, o(2f, -1.5f), Size(6.8f, 4.4f)) // dark muzzle
            drawCircle(Art.charcoal, 1.4f, o(7.4f, -1f)) // black nose
            drawCircle(Art.charcoal, 1.1f, o(1.6f, -2f)) // eye
            drawCircle(Color.White, 0.45f, o(1.9f, -2.4f))

            // Floppy ears bouncing up and down with the gallop
            val earBounce = sin(TAU * gallop * 2f) * 4.0f
            curve(s, Art.dogDark) {
                moveTo(-3f, -4f); lineTo(-1f, -13f + earBounce); lineTo(2f, -4f); close()
            }
            // Happy pink tongue lolling out in the breeze!
            drawOval(Art.crimsonLight, o(5.0f, 1.5f), Size(4.0f, 2.4f))
        }
    }
}

// ---------------------------------------------------------------------------
// ROYAL BENGAL TIGER CHASE (SAVANNAH PURSUIT)
// High-stakes predatory chase: three nimble spotted deer (Chital) in desperate
// flight, pursued by a Royal Bengal Tiger in full predatory rotary gallop.
// Dynamic breathing distance: the tiger surges forward with claw-extended lunges,
// narrowing the gap, while the panicked trailing fawn bounds ahead and glances back!
// ---------------------------------------------------------------------------

private fun DrawScope.tigerProwlWalk(
    p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cadence = p * 18f  // Fast hunting sprint cadence

    // Dynamic pursuit surge mechanics:
    // Across the chase, the gap dynamically contracts and expands:
    // Tiger winds up and lunges forward, shrinking the distance to striking range!
    // The trailing deer panics, kicking into high gear and leaping frantically ahead, widening the gap!
    val chaseWave = sin(TAU * p * 3.5f) // 3.5 dramatic attack-surge cycles across screen
    val tigerSurge = chaseWave * 20f + sin(TAU * p * 7f) * 6f // -26f to +26f lunging oscillation
    val tigerLungeActive = tigerSurge > 0f

    // Dust storm kicked up by tiger's sprinting hind paws
    val tigerX = -50f + tigerSurge
    savannahDustStorm(cadence, p, tigerX, s)

    // Background savannah reeds whipping violently in the slipstream
    savannahGrass(p, s, front = false)

    // Three fleeing Indian spotted deer (Chital) in desperate flight:
    // Stag (Lead buck out front): soaring over the grass with massive clearing leaps
    val stagX = 94f + sin(TAU * p * 3.5f + 1.2f) * 8f
    placed(stagX, 0f) {
        chitalDeer(cadence * 1.05f + 0.5f, p, s, isStag = true, lookBack = false, panic = false)
    }

    // Doe (Agile middle deer): bounding gracefully, staying ahead of danger
    val doeX = 52f + sin(TAU * p * 3.5f + 0.6f) * 10f
    placed(doeX, 0f) {
        chitalDeer(cadence * 1.05f + 0.25f, p, s, isStag = false, isFawn = false, lookBack = false, panic = false)
    }

    // Trailing Fawn/Doe (Closest to the tiger's jaws!):
    // Panics when tiger lunges close: scrambles forward, leaps frantically, and looks back over shoulder in terror!
    val fawnPanicForward = if (tigerLungeActive) tigerSurge * 0.55f else 0f
    val fawnX = 14f + fawnPanicForward
    placed(fawnX, 0f) {
        chitalDeer(
            cadence * 1.05f, p, s,
            isStag = false,
            isFawn = true,
            lookBack = tigerLungeActive,
            panic = tigerLungeActive,
        )
    }

    // Royal Bengal Tiger in ferocious rotary gallop pursuit!
    // Surges forward to -24f at apex of lunge, front paw swiping within inches of the fawn!
    placed(tigerX, 0f) {
        bengalTiger(cadence, p, palette, dark, s, lunging = tigerLungeActive)
    }

    // Foreground savannah grass whipping in the foreground
    savannahGrass(p, s, front = true)
}

private fun DrawScope.savannahDustStorm(cadence: Float, p: Float, tigerX: Float, s: SceneScratch) {
    // Explosive dust clouds flung backward from tiger's digging claws
    repeat(6) { i ->
        val dustAge = fract(cadence * 0.45f + i * 0.166f)
        val dx = tigerX - 22f - dustAge * 45f - i * 4f
        val dy = -dustAge * 14f - (i % 3) * 2f
        val dr = 2.0f + dustAge * 7f
        val dAlpha = (1f - dustAge) * 0.45f
        drawCircle(rgba(Art.sandGold, dAlpha), dr, o(dx, dy))
        drawCircle(rgba(Art.strawDark, dAlpha * 0.7f), dr * 0.7f, o(dx + 2f, dy + 1f))
    }
    // High-speed flying clods of dry earth
    repeat(4) { i ->
        val clodAge = fract(cadence * 0.8f + i * 0.25f)
        val cx = tigerX - 18f - clodAge * 38f
        val cy = -clodAge * 18f + (clodAge * clodAge) * 16f - 3f
        if (cy <= 0f) {
            drawCircle(Art.teakDark, 1.2f, o(cx, cy))
        }
    }
}

private fun DrawScope.savannahGrass(p: Float, s: SceneScratch, front: Boolean) {
    val count = if(front) 12 else 9
    repeat(count) { i ->
        val rx = -70f + i * 16f
        // Intense wind whip from the galloping animals
        val whip = sin(TAU * p * 3.5f + i * 0.7f) * 8f - 5f // strong backward bend!
        val grassH = 26f + (i % 4) * 8f
        val col = if(front) {
            if(i % 3 == 0) Art.sandGold else if(i % 3 == 1) Art.strawGold else Art.strawDark
        } else {
            rgba(Art.oliveDark, 0.45f)
        }
        val pen = if(front) Pens.small else Pens.fine
        curve(s, col, pen) {
            moveTo(rx, 0f)
            q(rx - 4f, -grassH * 0.5f, rx + whip, -grassH)
        }
    }
}

private fun DrawScope.deerLeg(
    rootX: Float, rootY: Float, cycle: Float, s: SceneScratch, front: Boolean, far: Boolean,
) {
    val q = fract(cycle)
    val support = 0.45f
    val inAir = q > support
    val t = if (inAir) (q - support) / (1f - support) else q / support

    // Front legs reach far forward on strike and tuck back in air
    // Hind legs drive far back on push-off and tuck under in air
    val footX = if (front) {
        rootX + if (inAir) mix(-10f, 16f, ease(t)) else mix(16f, -10f, t)
    } else {
        rootX + if (inAir) mix(12f, -18f, ease(t)) else mix(-18f, 12f, t)
    }
    val footY = if (inAir) -10f * sin(PI.toFloat() * t) else 0f

    val root = o(rootX, rootY)
    val foot = o(footX, footY)
    val dX = foot.x - root.x; val dY = foot.y - root.y
    val raw = sqrt(dX * dX + dY * dY).coerceAtLeast(0.001f)
    val d = min(raw, 24f)
    val l1 = 12f; val l2 = 12.5f
    val along = (l1 * l1 - l2 * l2 + d * d) / (2f * d)
    val rise = sqrt(max(0f, l1 * l1 - along * along))
    val bend = if (front) -1f else 1f
    val knee = o(root.x + dX / raw * along - dY / raw * rise * bend, root.y + dY / raw * along + dX / raw * rise * bend)

    val coatCol = if (far) Art.deerDark else Art.deerTan
    taperedBone(root, knee, if (front) 2.6f else 3.4f, 1.8f, coatCol, s)
    taperedBone(knee, foot, 1.8f, 1.2f, coatCol, s)

    // Cloven black hoof
    placed(foot.x, foot.y) {
        drawOval(Art.charcoal, o(-1.8f, -1.2f), Size(3.6f, 2.2f))
    }
}

private fun DrawScope.chitalDeer(
    cadence: Float, p: Float, s: SceneScratch,
    isStag: Boolean = false, isFawn: Boolean = false,
    lookBack: Boolean = false, panic: Boolean = false,
) {
    val cycle = fract(cadence)
    // High-flying bounding leaps with suspension:
    val leapH = if (panic) 20f else if (isFawn) 16f else 18f
    val leap = -abs(sin(TAU * cycle)) * leapH
    val scale = if (isFawn) 0.68f else if (isStag) 1.04f else 0.88f

    placed(0f, leap, scale) {
        // Dynamic ground shadow that shrinks and diffuses when airborne
        val shadowAlpha = mix(0.24f, 0.08f, abs(leap) / 20f)
        val shadowW = mix(24f, 14f, abs(leap) / 20f)
        ellipse(rgba(Art.ink, shadowAlpha), 0f, -leap * 0.85f + 1.0f, shadowW, 2.4f)

        val coat = Art.deerTan
        val white = Color.White
        val hindPhase = fract(cycle)
        val frontPhase = fract(cycle + 0.35f)

        // Far legs (rendered behind body in darker shade)
        deerLeg(-14f, -16f, hindPhase, s, front = false, far = true)
        deerLeg(12f, -16f, frontPhase, s, front = true, far = true)

        // Torso & body
        curve(s, coat) {
            moveTo(-16f, -22f)
            q(-2f, -26f, 14f, -20f)
            lineTo(13f, -13f)
            lineTo(-13f, -13f)
            close()
        }
        // White belly and throat flank
        curve(s, white) {
            moveTo(-12f, -13f)
            lineTo(12f, -13f)
            lineTo(10f, -10f)
            lineTo(-10f, -10f)
            close()
        }
        // Rosette spots along the flank
        repeat(5) { i ->
            val spotX = -8f + i * 4.2f
            drawCircle(white, 0.9f, o(spotX, -18f))
            drawCircle(white, 0.8f, o(spotX + 1.8f, -15.5f))
        }

        // Flashing alarm tail: held upright or flared in panic
        val tailAngle = if (panic) -65f else -30f
        placed(-15f, -21f, 1f, tailAngle) {
            curve(s, coat) {
                moveTo(0f, 0f); q(-6f, -3f, -8f, -7f); lineTo(-5f, -8f); close()
            }
            curve(s, white) {
                moveTo(-1f, 0f); q(-6f, -3f, -7f, -7f); lineTo(-3f, -7f); close()
            }
        }

        // Head and neck:
        if (lookBack) {
            // Panicked backward look over the shoulder at the snarling tiger!
            curve(s, coat) {
                moveTo(8f, -20f); lineTo(-4f, -32f); lineTo(0f, -34f); lineTo(12f, -19f); close()
            }
            placed(-3f, -35f) {
                drawCircle(coat, 3.8f, Offset.Zero)
                drawOval(white, o(-1f, 0.5f), Size(3.8f, 2.6f))
                // Wide fearful black eye looking back at tiger (leftwards)
                drawCircle(Art.charcoal, 1.4f, o(-1.8f, -0.8f))
                drawCircle(white, 0.5f, o(-2.2f, -1.1f))
                // Black nose pad pointing down/left
                drawCircle(Art.charcoal, 1.0f, o(-3.6f, 1.2f))
                // Ears pinned flat back in terror
                curve(s, coat) {
                    moveTo(1f, -3f); lineTo(8f, -8f); lineTo(3f, -2f); close()
                }
                drawCircle(Art.charcoal, 0.8f, o(8f, -8f))
            }
        } else {
            // Forward stretched aerodynamic neck and head
            curve(s, coat) {
                moveTo(10f, -20f); lineTo(22f, -34f); lineTo(17f, -35f); lineTo(6f, -19f); close()
            }
            // Throat white blaze
            curve(s, white) {
                moveTo(11f, -19f); lineTo(20f, -31f); lineTo(18f, -32f); lineTo(9f, -19f); close()
            }
            placed(21f, -36f) {
                drawCircle(coat, 4.2f, Offset.Zero)
                drawOval(white, o(-1f, 1f), Size(4.2f, 3f))
                drawCircle(Art.charcoal, 1.2f, o(3.4f, 1.5f)) // nose
                drawCircle(Art.charcoal, 1.3f, o(0.5f, -1.2f)) // eye
                drawCircle(white, 0.5f, o(0.2f, -1.5f))
                // Ears pinned back in the wind
                curve(s, coat) {
                    moveTo(-2f, -3f); lineTo(-9f, -11f); lineTo(-4f, -2f); close()
                }
                drawCircle(Art.charcoal, 0.9f, o(-9f, -11f))

                // Majestic branching antlers for the lead stag
                if (isStag) {
                    curve(s, Art.teakDark, Pens.small) {
                        moveTo(0f, -3f); q(5f, -18f, -3f, -28f)
                        moveTo(1f, -10f); lineTo(7f, -15f)
                        moveTo(2f, -18f); lineTo(9f, -23f)
                        moveTo(-1f, -24f); lineTo(-7f, -27f)
                    }
                }
            }
        }

        // Near legs (rendered in front of body)
        deerLeg(-11f, -16f, hindPhase + 0.5f, s, front = false, far = false)
        deerLeg(15f, -16f, frontPhase + 0.5f, s, front = true, far = false)
    }
}

private fun DrawScope.bengalTiger(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
    lunging: Boolean,
) {
    val cycle = fract(cadence)
    val gallopBob = -abs(sin(TAU * cycle)) * (if (lunging) 9.5f else 7.5f)
    val spineFlex = sin(TAU * cycle) * (if (lunging) 6.0f else 4.0f)
    val stretch = if (lunging) 1.10f else 1.0f

    // Shadow
    ellipse(rgba(Art.ink, 0.24f), 0f, -gallopBob * 0.8f + 1.0f, 58f * stretch, 3.2f)

    val hindPhase = fract(cycle)
    val frontPhase = fract(cycle + 0.45f)

    // Far legs
    tigerLeg(-22f * stretch, -20f, hindPhase, s, front = false, far = true, lunging = lunging)
    tigerLeg(20f * stretch, -22f, frontPhase, s, front = true, far = true, lunging = lunging)

    placed(0f, gallopBob + spineFlex) {
        // Dynamic whipping counterbalance tail
        val tailWhip = sin(TAU * p * 6.5f) * 11f
        placed(-27f * stretch, -29f) {
            curve(s, Art.tigerOrange, Pens.bold) {
                moveTo(0f, 0f); q(-16f, -3f + tailWhip, -28f, -15f + tailWhip * 1.6f)
            }
            // Striped tail bands
            repeat(6) { i ->
                val tr = i * 0.16f
                drawCircle(Art.charcoal, 1.7f, o(-3f - tr * 20f, -1f - tr * 11f + tailWhip * tr))
            }
            // Distinct black tail tip
            drawCircle(Art.charcoal, 2.8f, o(-28f, -15f + tailWhip * 1.6f))
        }

        // Muscular predator spine and ribcage
        curve(s, Art.tigerOrange) {
            moveTo(-27f * stretch, -27f)
            q(-4f, -34f + spineFlex, 16f * stretch, -29f)
            lineTo(26f * stretch, -25f)
            lineTo(22f * stretch, -13f)
            lineTo(-22f * stretch, -15f)
            close()
        }
        // White underbelly and throat
        curve(s, Art.ivory) {
            moveTo(-19f * stretch, -15f)
            lineTo(20f * stretch, -13f)
            lineTo(22f * stretch, -9f)
            lineTo(-17f * stretch, -9f)
            close()
        }

        // Vertical tiger stripes across the ribcage and flanks
        repeat(7) { i ->
            val sx = (-20f + i * 6.5f) * stretch
            curve(s, Art.charcoal, Pens.small) {
                moveTo(sx, -32f)
                q(sx + 2.5f, -24f, sx - 1.5f, -14f)
            }
        }

        // Prominent muscular shoulder hump (scapula) pumping
        val scapulaY = -31f - spineFlex * 0.6f
        drawOval(Art.tigerOrange, o(14f * stretch, scapulaY), Size(14f, 10f))
        curve(s, Art.tigerDark, Pens.fine) {
            moveTo(16f * stretch, scapulaY + 1f); q(22f * stretch, scapulaY + 4f, 18f * stretch, scapulaY + 9f)
        }

        // Snarling tiger head with predatory intensity
        val headX = (28f + (if (lunging) 5f else 0f)) * stretch
        placed(headX, -27f) {
            // Main skull and muscular jowls
            drawCircle(Art.tigerOrange, 9.6f, Offset.Zero)

            // Gaping snarling jaws:
            curve(s, Art.charcoal) {
                moveTo(3f, -1f); lineTo(12f, 0f); lineTo(6f, 8f); lineTo(0f, 4f); close()
            }
            // Pink mouth cavity and tongue
            drawOval(Art.crimsonLight, o(3.2f, 1.8f), Size(5.5f, 3.2f))
            // Menacing upper and lower white fangs (canines)
            line(Art.ivory, 9.5f, 0.2f, 9.5f, 6.2f, 1.8f) // upper right canine
            line(Art.ivory, 6.0f, 7.2f, 6.0f, 2.5f, 1.6f) // lower right canine
            // Sharp incisors
            line(Color.White, 7.8f, 0.8f, 7.8f, 3.2f, 1.1f)

            // White muzzle and whisker pads
            drawOval(Art.ivory, o(3f, -2.5f), Size(8.5f, 5.5f))
            drawCircle(Art.charcoal, 1.5f, o(9.5f, -2.0f)) // black nose pad

            // Long whiskers trailing back in the wind
            line(Color.White, 7.5f, -1.0f, 16.5f, -3.5f, 0.8f)
            line(Color.White, 7.5f, 0.2f, 17.0f, 1.2f, 0.8f)
            line(Color.White, 7.5f, 1.5f, 15.5f, 5.5f, 0.8f)

            // Burning amber eye with sharp slit pupil locked forward on prey
            drawOval(Art.sun, o(2.0f, -5.5f), Size(4.0f, 2.8f))
            line(Art.charcoal, 4.0f, -6.5f, 4.0f, -4.2f, 1.5f) // slit pupil
            drawCircle(Color.White, 0.7f, o(3.3f, -5.8f))       // eye glint
            // Fierce furrowed brow stripe
            line(Art.charcoal, 1.2f, -7.5f, 5.5f, -6.2f, 1.8f)

            // Cheek stripes and facial markings
            curve(s, Art.charcoal, Pens.fine) {
                moveTo(-1f, -8f); lineTo(3f, -7f)
                moveTo(-4f, -4f); lineTo(-1f, -4f)
                moveTo(-3f, 2f); lineTo(0f, 1f)
            }

            // Pinned rounded ear (aggressive attack posture)
            placed(-2f, -10f) {
                // Jet black ear back
                drawCircle(Art.charcoal, 3.8f, Offset.Zero)
                // Distinctive pure white "ocelli" false eye-spot in center
                drawCircle(Color.White, 1.9f, Offset.Zero)
            }
        }
    }

    // Near legs
    tigerLeg(-18f * stretch, -20f, hindPhase + 0.5f, s, front = false, far = false, lunging = lunging)
    tigerLeg(22f * stretch, -22f, frontPhase + 0.5f, s, front = true, far = false, lunging = lunging)
}

private fun DrawScope.tigerLeg(
    rootX: Float, rootY: Float, cycle: Float, s: SceneScratch,
    front: Boolean, far: Boolean, lunging: Boolean,
) {
    val q = fract(cycle)
    val support = 0.52f
    val inAir = q > support
    val t = if(inAir) (q - support) / (1f - support) else q / support

    // In a predatory rotary gallop, front paw reaches far out in front to hook prey,
    // hind paw thrusts far backward into the earth
    val frontReach = if (lunging) 24f else 18f
    val hindDrive = if (lunging) -20f else -16f

    val footX = if (front) {
        rootX + if (inAir) mix(-12f, frontReach, ease(t)) else mix(frontReach, -12f, t)
    } else {
        rootX + if (inAir) mix(14f, hindDrive, ease(t)) else mix(hindDrive, 14f, t)
    }
    val footY = if(inAir) -9.0f * sin(PI.toFloat() * t) else 0f

    val root = o(rootX, rootY)
    val foot = o(footX, footY)
    val dX = foot.x - root.x; val dY = foot.y - root.y
    val raw = sqrt(dX * dX + dY * dY).coerceAtLeast(0.001f)
    val d = min(raw, 28f)
    val l1 = 14.5f; val l2 = 14.5f
    val along = (l1 * l1 - l2 * l2 + d * d) / (2f * d)
    val rise = sqrt(max(0f, l1 * l1 - along * along))
    val bend = if(front) -1f else 1f
    val knee = o(root.x + dX / raw * along - dY / raw * rise * bend, root.y + dY / raw * along + dX / raw * rise * bend)

    val coatCol = if(far) Art.tigerDark else Art.tigerOrange
    taperedBone(root, knee, 4.2f, 3.2f, coatCol, s)
    taperedBone(knee, foot, 3.2f, 2.4f, coatCol, s)

    // Muscle stripes on the limb
    line(Art.charcoal, root.x - 1f, root.y + 4f, root.x + 2f, root.y + 4f, 1.4f)
    line(Art.charcoal, knee.x - 1f, knee.y, knee.x + 2f, knee.y, 1.4f)

    // Broad paw pad with unsheathed razor claws
    placed(foot.x, foot.y) {
        drawOval(coatCol, o(-3.5f, -2.5f), Size(8.5f, 3.8f))
        repeat(3) { i -> drawCircle(Art.charcoal, 0.8f, o(-2f + i * 2f, 0f)) }

        // Sharp curved ivory claws extending forward on front paws!
        if (front) {
            repeat(3) { c ->
                val cx = 2.2f + c * 1.5f
                curve(s, Art.ivory, Pens.fine) {
                    moveTo(cx, 0f); q(cx + 2.0f, 0.4f, cx + 2.8f, 2.0f)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// KAMBALA BUFFALO MUD RACE (TULU NADU WATER SPRINT)
// A pair of mighty black water buffaloes sprinting through flooded paddy mud,
// kicking up rooster-tail spray plumes, led by an athletic jockey on a hydro-plane board.
// ---------------------------------------------------------------------------

private fun DrawScope.kambalaMudRace(
    p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cadence = p * 14f

    // 1. Massive exploding rooster-tail water spray plumes behind buffaloes & jockey
    waterSprayPlume(cadence, p, s)

    // 2. Sprinting pair of mighty black water buffaloes
    placed(25f, 0f) { kambalaBuffaloPair(cadence, p, s) }

    // 3. Athletic Kambala jockey sprinting behind on hydro-plane plank holding reins & whip
    placed(-42f, 0f) { kambalaJockey(cadence, p, palette, dark, s) }
}

private fun DrawScope.waterSprayPlume(cadence: Float, p: Float, s: SceneScratch) {
    repeat(12) { i ->
        val dropAge = fract(p * 7f + i * 0.083f)
        val dx = -10f - dropAge * 75f - (i % 3) * 12f
        val dy = -2f - sin(dropAge * PI.toFloat()) * (18f + (i % 4) * 8f)
        val dr = 1.8f + dropAge * 6f
        val dAlpha = (1f - dropAge) * 0.70f
        ellipse(rgba(Art.waterSplash, dAlpha), dx, dy, dr * 1.5f, dr * 0.8f)
        ellipse(rgba(Color.White, dAlpha * 0.8f), dx + 1f, dy - 1f, dr * 0.9f, dr * 0.5f)
    }
}

private fun DrawScope.kambalaBuffaloPair(cadence: Float, p: Float, s: SceneScratch) {
    placed(12f, -3.5f, 0.94f) { kambalaBuffalo(cadence + 0.5f, p, far = true, s) }
    placed(0f, 0f, 1.0f) { kambalaBuffalo(cadence, p, far = false, s) }

    line(Art.teakDark, -12f, -28f, 16f, -31f, 3.2f)
    line(Art.crimson, -12f, -28f, -65f, -32f, 1.2f)
    line(Art.crimson, 16f, -31f, -65f, -32f, 1.2f)
}

private fun DrawScope.kambalaBuffalo(
    cadence: Float, p: Float, far: Boolean, s: SceneScratch,
) {
    val cycle = fract(cadence)
    val gallopBob = -abs(sin(TAU * cycle)) * 5.5f
    val bodyCol = if(far) Art.buffaloDark else Art.buffaloBlack

    ellipse(rgba(Art.mudBrown, 0.35f), 0f, -gallopBob * 0.8f + 1.0f, 52f, 3.2f)

    repeat(3) { i ->
        val swAge = fract(cycle * 2f + i * 0.33f)
        drawOval(rgba(Art.waterSplash, (1f - swAge) * 0.6f), o(-25f + i * 15f - swAge * 12f, -swAge * 8f), Size(12f + swAge * 8f, 4f + swAge * 3f))
    }

    val legPhase1 = sin(TAU * cycle) * 16f
    val legPhase2 = -sin(TAU * cycle) * 16f

    line(Art.buffaloDark, -18f, -18f, -18f + legPhase2, 0f, 3.8f)
    line(Art.buffaloDark, 16f, -18f, 16f + legPhase1, 0f, 3.8f)

    placed(0f, gallopBob) {
        curve(s, bodyCol) {
            moveTo(-24f, -24f)
            q(-6f, -34f, 16f, -28f)
            lineTo(26f, -22f)
            lineTo(22f, -12f)
            lineTo(-20f, -14f)
            close()
        }
        curve(s, rgba(Art.slateLight, 0.25f), Pens.fine) {
            moveTo(-20f, -25f); q(-4f, -32f, 14f, -27f)
        }

        val tailSway = sin(TAU * p * 5f) * 8f
        curve(s, bodyCol, Pens.bold) {
            moveTo(-24f, -24f); q(-30f, -16f + tailSway, -28f, -4f + tailSway)
        }
        drawCircle(bodyCol, 2.5f, o(-28f, -4f + tailSway))

        placed(28f, -24f) {
            drawCircle(bodyCol, 9.5f, Offset.Zero)
            drawOval(bodyCol, o(3f, -1f), Size(9f, 6.5f))
            drawCircle(Art.charcoal, 1.4f, o(11f, 1.5f))
            drawCircle(Art.charcoal, 1.2f, o(2f, -3f))
            drawCircle(Art.sun, 0.6f, o(2.3f, -3f))

            val mistAge = fract(p * 4f)
            if (mistAge < 0.6f) {
                drawOval(rgba(Color.White, (1f - mistAge / 0.6f) * 0.45f), o(12f + mistAge * 8f, -mistAge * 4f), Size(6f + mistAge * 6f, 3f + mistAge * 3f))
            }

            line(Art.crimson, -2f, -7f, 4f, -3f, 2.4f)
            drawCircle(Art.gold, 1.6f, o(1f, -5f))
            drawCircle(Art.chrome, 0.8f, o(1f, -5f))

            curve(s, Art.buffaloHorn, Pens.bold) {
                moveTo(-2f, -8f); q(-14f, -18f, -22f, -10f)
            }
            line(Art.brass, -20f, -12f, -24f, -9f, 2.4f)
            drawCircle(Art.goldLight, 1.2f, o(-24f, -9f))

            curve(s, bodyCol) {
                moveTo(-1f, -2f); lineTo(-8f, 2f); lineTo(-3f, 1f); close()
            }
        }
    }

    line(bodyCol, -14f, -18f, -14f + legPhase1, 0f, 4.2f)
    line(bodyCol, 20f, -18f, 20f + legPhase2, 0f, 4.2f)
    drawCircle(Art.charcoal, 2.2f, o(-14f + legPhase1, 0f))
    drawCircle(Art.charcoal, 2.2f, o(20f + legPhase2, 0f))
}

private fun DrawScope.kambalaJockey(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cycle = fract(cadence)
    val sprintBob = 1.2f * abs(sin(TAU * cycle))

    drawRoundRect(Art.teakDark, o(-10f, -3f), Size(24f, 4.5f), CornerRadius(1.2f))
    line(Art.teakLight, -9f, -1f, 13f, -1f, 1.0f)
    drawOval(rgba(Art.waterSplash, 0.70f), o(12f, -4f), Size(10f, 4f))

    placed(0f, -sprintBob) {
        val leg1 = sin(TAU * cycle) * 14f
        val leg2 = -sin(TAU * cycle) * 14f

        line(Art.skinDark, -4f, -18f, -4f + leg1, -2f, 3.6f)
        line(Art.skinDark, 4f, -18f, 4f + leg2, -2f, 3.6f)

        curve(s, Art.crimson) {
            moveTo(-6f, -18f); lineTo(6f, -18f); lineTo(5f, -12f); lineTo(-5f, -12f); close()
        }
        line(Art.gold, -6f, -18f, 6f, -18f, 1.4f)

        curve(s, Art.skinDark) {
            moveTo(-6f, -36f); lineTo(8f, -32f); lineTo(6f, -18f); lineTo(-5f, -18f); close()
        }

        line(Art.skinDark, -1f, -33f, 14f, -28f, 3.4f)
        drawCircle(Art.skinLight, 1.8f, o(14f, -28f))

        val whipWave = sin(TAU * cycle * 2f) * 16f
        placed(-2f, -34f, 1f, whipWave) {
            line(Art.skinDark, 0f, 0f, -6f, -16f, 3.4f)
            drawCircle(Art.skinLight, 1.8f, o(-6f, -16f))
            curve(s, Art.charcoal, Pens.medium) {
                moveTo(-6f, -16f); q(-12f, -28f, -2f, -36f); q(8f, -40f, 14f, -32f)
            }
        }

        placed(4f, -40f) {
            drawPath(Shapes.rowerFace, Art.skinDark)
            drawPath(Shapes.moustache, Art.hair)

            curve(s, Art.crimson) {
                moveTo(-5f, -5f); lineTo(5f, -5f); lineTo(4f, -10f); lineTo(-4f, -10f); close()
            }
            line(Art.gold, -5f, -5f, 5f, -5f, 1.4f)
            val headTailWave = sin(TAU * p * 6f) * 3f
            curve(s, Art.crimson, Pens.small) {
                moveTo(-4f, -7f); q(-10f, -6f + headTailWave, -16f, -10f + headTailWave)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// INDIAN BULLOCK CART (BAIL GADI)
// A pair of white humped Zebu bullocks with painted curved horns and brass bells,
// pulling a wooden spoked cart loaded with golden straw, farmer holding reins.
// ---------------------------------------------------------------------------

private fun DrawScope.bullockCartWalk(
    p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cadence = p * 6.5f
    // Gentle vertical creak & rocking of the cart as it rolls over village dirt tracks
    val cartBob = sin(TAU * cadence * 2f) * 0.9f
    placed(0f, 0f) {
        // Bullocks leading at front (x = 55f)
        placed(55f, 0f) {
            bullockPair(cadence, p, palette, dark, s)
        }
        // Cart and farmer behind (x = -40f)
        placed(-40f, cartBob) {
            bullockCart(cadence, p, palette, dark, s)
        }
        // Heavy carved wooden yoke connecting cart tongue to bullock withers
        line(Art.teakDark, -12f, -18f + cartBob, 58f, -28f, 3.2f)
        line(Art.teakLight, -12f, -19f + cartBob, 58f, -29f, 1.2f)
        // Braided leather reins running from farmer's hands to bullock bridles / nose-rings
        val reinSag = sin(TAU * cadence) * 1.5f
        curve(s, rgba(Art.teakDark, 0.75f), Pens.fine) {
            moveTo(-10f, -32f + cartBob); q(22f, -22f + reinSag, 68f, -33f)
            moveTo(-10f, -32f + cartBob); q(24f, -20f + reinSag, 76f, -31f)
        }
    }
}

private fun DrawScope.bullockPair(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    // Far-side bullock (slightly darker shadow tone, turquoise horns, staggered stride)
    placed(-12f, -4f, 0.94f) {
        indianBullock(cadence + 0.35f, p, far = true, hornColor = Art.jade, s = s)
    }
    // Near-side bullock (vermilion horns)
    placed(0f, 0f, 1.0f) {
        indianBullock(cadence, p, far = false, hornColor = Art.crimson, s = s)
    }
}

private fun DrawScope.indianBullock(
    cadence: Float, p: Float, far: Boolean, hornColor: Color, s: SceneScratch,
) {
    val cycle = fract(cadence)
    val bodyBob = -0.7f + 0.7f * cos(TAU * cycle * 2f)
    val headNod = sin(TAU * cycle) * 3.0f

    val coat = if (far) Art.bullockGrey else Art.bullockWhite
    val coatShade = if (far) Art.bullockDark else Art.bullockGrey

    // Ground shadow & hoof dust kickup
    ellipse(rgba(Art.charcoal, if (far) 0.12f else 0.18f), 0f, 0.8f, 28f, 3.4f)
    if (fract(cadence * 2f) < 0.35f) {
        drawCircle(rgba(Art.strawGold, if (far) 0.18f else 0.28f), 1.8f, o(-14f, 0f))
        drawCircle(rgba(Art.strawGold, if (far) 0.18f else 0.28f), 1.8f, o(16f, 0f))
    }

    // Far legs
    bullockLeg(-14f, cadence + 0.5f, s, front = false, far = true)
    bullockLeg(16f, cadence, s, front = true, far = true)

    placed(0f, bodyBob) {
        // Muscular torso and barrel chest
        curve(s, coat) {
            moveTo(-22f, -22f); q(-14f, -32f, 2f, -30f)
            // Iconic Zebu hump (hump rises high above withers with muscular curvature)
            q(8f, -43f, 13f, -43f); q(18f, -41f, 18f, -30f)
            // Neck and powerful chest
            lineTo(26f, -28f); q(27f, -12f, 15f, -10f)
            // Belly and flank
            lineTo(-15f, -10f); q(-24f, -12f, -22f, -22f); close()
        }
        // Shadow underneath flanks and shoulder definition
        curve(s, coatShade) {
            moveTo(-18f, -12f); q(0f, -16f, 18f, -11f); lineTo(14f, -10f); lineTo(-15f, -10f); close()
        }
        // Shoulder muscle line
        curve(s, coatShade, Pens.fine) {
            moveTo(14f, -30f); q(18f, -22f, 14f, -14f)
        }

        // Swaying braided tail with dark tufted tip
        val tailSway = sin(TAU * cadence * 1.5f) * 4.5f
        curve(s, coatShade, Pens.small) {
            moveTo(-22f, -22f); q(-27f, -15f, -25f + tailSway, -6f)
        }
        drawOval(Art.charcoal, o(-26.5f + tailSway, -6f), Size(3.6f, 6.5f))

        // Flapping broad dewlap (throat skin fold characteristic of Indian Zebu cattle)
        curve(s, coatShade) {
            moveTo(16f, -26f); q(25f, -18f, 21f, -11f); q(15f, -14f, 16f, -22f); close()
        }

        // Head and neck with nodding motion
        placed(20f, -27f, 1f, headNod) {
            // Muzzle and cheek
            curve(s, coat) {
                moveTo(-3f, -5f); q(4f, -11f, 12f, -8f)
                lineTo(19f, -1f); q(17f, 5.5f, 10f, 4.5f)
                lineTo(-2f, 3f); close()
            }
            // Dark muzzle and pinkish nostrils puffing faint warm breath
            drawOval(Art.charcoal, o(13.5f, -3f), Size(6.5f, 5.5f))
            drawCircle(Art.skinLight, 1.2f, o(18f, -1f))
            // Expressive gentle bovine eye with white highlight
            drawOval(Color.White, o(7f, -7.5f), Size(3.6f, 2.4f))
            drawCircle(Art.charcoal, 1.3f, o(8.6f, -6.5f))
            drawCircle(Color.White, 0.45f, o(9.0f, -6.9f))

            // Drooping soft ear that flicks with motion
            val earFlap = sin(TAU * cadence * 2f) * 2.5f
            curve(s, coatShade) {
                moveTo(3f, -6f); q(-2f, -3f, -5f, 2f + earFlap); q(0f, 0f, 3f, -3f); close()
            }

            // Majestic curved lyre horns painted bright festival color with shining brass finials
            curve(s, hornColor, Pens.medium) {
                moveTo(6f, -9f); q(3f, -21f, 9.5f, -28f)
            }
            drawCircle(Art.gold, 1.5f, o(9.6f, -28.2f))
            line(Art.goldLight, 7.5f, -23f, 9.2f, -27f, 1.0f)

            // Embroidered neck collar with jingling brass bells (Ghungroo)
            curve(s, Art.crimson, Pens.bold) {
                moveTo(-2f, -1f); q(4f, 6.5f, 8f, 4.5f)
            }
            line(Art.goldLight, -1f, 0f, 7f, 5.0f, 1.1f)
            // Jingling brass bells with chime arcs
            repeat(3) { b ->
                val bx = b * 3.8f
                val by = 3.2f + b * 1.0f
                val bSwing = sin(TAU * cadence * 2f + b) * 1.8f
                drawCircle(Art.brass, 1.8f, o(bx + bSwing, by))
                drawCircle(Art.goldLight, 0.8f, o(bx + bSwing - 0.4f, by - 0.4f))
            }
        }
    }

    // Near legs
    bullockLeg(-14f, cadence, s, front = false, far = false)
    bullockLeg(16f, cadence + 0.5f, s, front = true, far = false)
}

private fun DrawScope.bullockLeg(
    hipX: Float, cadence: Float, s: SceneScratch, front: Boolean, far: Boolean,
) {
    val q = fract(cadence)
    val support = 0.58f
    val inAir = q > support
    val t = if (inAir) (q - support) / (1f - support) else q / support
    val footX = hipX + if (inAir) mix(-8f, 10f, ease(t)) else mix(10f, -8f, t)
    val footY = if (inAir) -4.5f * sin(PI.toFloat() * t) else 0f

    val hip = o(hipX, -14f)
    val foot = o(footX, footY)
    val dX = foot.x - hip.x; val dY = foot.y - hip.y
    val raw = sqrt(dX * dX + dY * dY).coerceAtLeast(0.001f)
    val d = min(raw, 15.5f)
    val l1 = 8.2f; val l2 = 8.2f
    val along = (l1 * l1 - l2 * l2 + d * d) / (2f * d)
    val rise = sqrt(max(0f, l1 * l1 - along * along))
    val dir = if (front) 1f else -1f
    val knee = o(hip.x + dX / raw * along + dir * dY / raw * rise, hip.y + dY / raw * along - dir * dX / raw * rise)

    val coat = if (far) Art.bullockGrey else Art.bullockWhite
    curve(s, coat, Stroke(3.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)) {
        moveTo(hip.x, hip.y); lineTo(knee.x, knee.y); lineTo(foot.x, foot.y - 1.8f)
    }
    // Black split cloven hoof with fetlock hair
    placed(foot.x, foot.y) {
        drawOval(Art.hoof, o(-2.4f, -2.6f), Size(4.8f, 3.0f))
        line(Art.charcoal, 0f, -2.6f, 0f, -0.2f, 0.7f) // split cleft
    }
}

private fun DrawScope.bullockCart(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    // Massive 12-spoke wooden wheels with rotating carved spokes & iron rim
    val wheelRadius = 20f
    val wheelCenterY = -wheelRadius
    val wheelRotation = (p * 360f * 3.5f) % 360f

    // Far wheel (partially obscured)
    placed(5f, wheelCenterY, 0.92f, wheelRotation) {
        cartWheel(far = true, s = s)
    }

    // Heavy wooden cart bed floor with cross-beams
    box(Art.teakDark, -48f, -25f, 62f, 4.8f, 1.2f)
    line(Art.teakLight, -48f, -25.5f, 14f, -25.5f, 1.1f)
    // Slatted side railings (Pata)
    repeat(6) { i ->
        val postX = -46f + i * 11.5f
        line(Art.teak, postX, -25f, postX, -39f, 2.6f)
    }
    line(Art.teakLight, -48f, -39f, 14f, -39f, 2.4f)
    line(Art.teakDark, -48f, -32f, 14f, -32f, 1.5f)

    // Suspended earthen clay water pot (Matka) in rope cradle under the cart
    val potSway = sin(TAU * cadence + 0.5f) * 2f
    placed(-30f, -20f) {
        line(Art.teakDark, 0f, 0f, potSway, 7f, 1.0f)
        drawCircle(Art.chestnut, 3.4f, o(potSway, 9f))
        drawCircle(Art.chestnutLight, 1.2f, o(potSway - 0.8f, 8f))
    }

    // Swinging hurricane kerosene lantern from rear stake
    val lanternSway = sin(TAU * cadence * 1.5f) * 3f
    placed(-46f, -38f) {
        line(Art.charcoal, 0f, 0f, lanternSway, 6f, 0.9f)
        box(Art.brass, lanternSway - 2.5f, 6f, 5f, 6f, 0.6f)
        drawCircle(if (dark) Art.sun else Art.goldLight, 1.4f, o(lanternSway, 9f))
    }

    // Golden straw / hay bales piled high on cart bed with loose dangling strands
    curve(s, Art.strawGold) {
        moveTo(-47f, -25f); q(-48f, -46f, -30f, -50f)
        q(-10f, -56f, 2f, -50f); q(14f, -46f, 12f, -25f); close()
    }
    curve(s, Art.strawDark, Pens.fine) {
        moveTo(-44f, -30f); q(-25f, -45f, 8f, -30f)
        moveTo(-38f, -40f); q(-15f, -51f, 2f, -40f)
        moveTo(-28f, -47f); q(-10f, -53f, -2f, -47f)
    }
    // Loose golden straw stalks fluttering in the breeze
    repeat(6) { st ->
        val stX = -42f + st * 9f
        val stWave = sin(TAU * p * 5f + st) * 2.0f
        line(Art.strawGold, stX, -26f, stX - 3f + stWave, -20f, 1.0f)
    }
    // Securing criss-cross ropes tied over hay
    line(Art.teakDark, -40f, -25f, -15f, -52f, 1.2f)
    line(Art.teakDark, -15f, -52f, 8f, -25f, 1.2f)

    // Farmer (Kisan) seated at front of cart
    placed(12f, -25f) {
        farmerOnCart(cadence, p, s)
    }

    // Near wooden wheel
    placed(-14f, wheelCenterY, 1.0f, wheelRotation) {
        cartWheel(far = false, s = s)
    }
}

private fun DrawScope.cartWheel(far: Boolean, s: SceneScratch) {
    val r = 20f
    val rimCol = if (far) Art.teakDark else Art.teak
    val ironCol = if (far) Art.charcoal else Art.hoof

    // Outer iron tire band with iron rim studs
    drawCircle(ironCol, r, Offset.Zero, style = Stroke(2.0f))
    repeat(12) { st ->
        val sta = st * TAU / 12f
        drawCircle(Art.chrome, 0.7f, o(cos(sta) * (r - 0.9f), sin(sta) * (r - 0.9f)))
    }
    // Wooden felloe ring
    drawCircle(rimCol, r - 1.4f, Offset.Zero, style = Stroke(2.4f))
    drawCircle(Art.teakLight, r - 2.5f, Offset.Zero, style = Stroke(0.7f))

    // 12 carved tapered wooden spokes radiating from center hub
    repeat(12) { i ->
        val ang = i * TAU / 12f
        line(if (far) Art.teakDark else Art.teakLight, cos(ang) * 4f, sin(ang) * 4f, cos(ang) * (r - 2f), sin(ang) * (r - 2f), 1.8f)
    }

    // Heavy wooden axle hub with iron binding rings and linchpin
    drawCircle(Art.teakDark, 5.2f, Offset.Zero)
    drawCircle(Art.brass, 3.4f, Offset.Zero)
    drawCircle(Art.charcoal, 1.6f, Offset.Zero)
    line(Art.chrome, -2.6f, 0f, 2.6f, 0f, 1.0f)
}

private fun DrawScope.farmerOnCart(cadence: Float, p: Float, s: SceneScratch) {
    val sway = sin(TAU * cadence * 2f) * 1.3f

    // Legs draped over front board
    line(Art.pearl, 0f, 0f, 4f, 8f, 3.6f)
    line(Art.pearlShade, 4f, 8f, 4f, 15f, 3.2f)
    drawOval(Art.skinDark, o(3f, 14f), Size(4.2f, 2.6f))

    // Torso in white/cream kurta
    placed(0f, 0f, 1f, sway) {
        curve(s, Art.pearl) {
            moveTo(-4f, 0f); lineTo(4f, 0f); lineTo(5f, -14f); lineTo(-5f, -14f); close()
        }
        line(Art.pearlShade, -4f, -14f, 0f, -4f, 1.1f)

        // Arm holding bamboo driving rod (Pachhedi/Satta) with whipcord
        line(Art.pearl, 2f, -12f, 8f, -6f, 2.8f)
        drawCircle(Art.skin, 1.5f, o(8f, -6f))
        line(Art.gold, 8f, -6f, 19f, -19f, 1.3f)
        // Whipcord lash flicking dynamically
        val lashWave = sin(TAU * cadence * 2f) * 2.5f
        curve(s, Art.teakDark, Pens.fine) {
            moveTo(19f, -19f); q(22f, -24f + lashWave, 26f, -22f + lashWave)
        }

        // Head and vibrant turban (Pagdi)
        placed(0f, -16f) {
            drawPath(Shapes.rowerFace, Art.skin)
            drawCircle(Art.charcoal, 0.9f, o(2.5f, -1f))
            // Curled rustic moustache
            curve(s, Art.charcoal) {
                moveTo(1f, 1.5f); q(4.5f, 1f, 6.8f, 3.8f); lineTo(1f, 2.5f); close()
            }
            // Saffron/Red Indian Turban with layered folds
            curve(s, Art.saffron) {
                moveTo(-5f, -3f); q(-7f, -10f, 0f, -13f); q(7f, -10f, 5f, -3f); close()
            }
            curve(s, Art.crimson, Pens.small) {
                moveTo(-4f, -5f); q(0f, -10f, 4f, -5f)
                moveTo(-3f, -8f); q(0f, -12f, 3f, -8f)
            }
            // Fluttering turban tail (shamla) catching the slipstream
            val shamlaWave = sin(TAU * p * 5f) * 2.5f
            curve(s, Art.saffron) {
                moveTo(-5f, -5f); q(-9f, -3f + shamlaWave, -12f, 5f + shamlaWave); lineTo(-7f, 5f); close()
            }
        }
    }
}

// ---------------------------------------------------------------------------
// INDIAN STATE TRANSPORT / PRIVATE HIGHWAY BUS
// Vibrant classic Indian bus with roof luggage carrier, open windows with
// passengers, driver steering, "HORN OK PLEASE" painted back, and exhaust rings.
// ---------------------------------------------------------------------------

private fun DrawScope.indianBusRide(
    p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cadence = p * 12f
    // Rhythmic highway chassis bounce over asphalt expansion joints
    val roadBounce = sin(TAU * cadence) * 1.1f
    val pitch = sin(TAU * cadence * 0.5f) * 0.5f

    placed(0f, roadBounce, 1f, pitch) {
        indianBusBody(cadence, p, palette, dark, s)
    }
    // Exhaust pipe smoke puffs trailing from rear bumper
    repeat(5) { i ->
        val smokeAge = fract(p * 7f + i * 0.20f)
        val sx = -78f - smokeAge * 50f
        val sy = -8f - smokeAge * 12f
        val sr = 2.5f + smokeAge * 7.5f
        val sAlpha = (1f - smokeAge) * (if (dark) 0.35f else 0.48f)
        drawCircle(rgba(Art.dieselSmoke, sAlpha), sr, o(sx, sy))
        drawCircle(rgba(Color.White, sAlpha * 0.5f), sr * 0.5f, o(sx - 1f, sy - 1f))
    }
}

private fun DrawScope.indianBusBody(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val busW = 148f
    val busH = 46f
    val busLeft = -74f
    val busBottom = -11f
    val busTop = busBottom - busH

    // Ground shadow beneath bus
    ellipse(rgba(Art.charcoal, 0.35f), 0f, 0.5f, 76f, 4.0f)

    // Wheels: Front wheel at x = 40f, Rear dual wheel at x = -44f
    val wheelRadius = 11.5f
    val wheelCenterY = -wheelRadius
    val wheelRotation = (p * 360f * 8f) % 360f

    // Main bus body shell: Rounded rectangular aerodynamic coachwork
    box(Art.busRed, busLeft, busTop, busW, busH, 4f)
    // Lower skirt accent band (Marigold Yellow / Cream)
    box(Art.busYellow, busLeft, busBottom - 14f, busW, 14f, 2f)
    // Decorative tricolour speed pinstripes along the body side
    line(Color.White, busLeft, busBottom - 14f, busLeft + busW, busBottom - 14f, 1.4f)
    line(Art.saffron, busLeft + 15f, busBottom - 8f, busLeft + busW - 6f, busBottom - 8f, 1.2f)
    line(Art.leaf, busLeft + 15f, busBottom - 6f, busLeft + busW - 6f, busBottom - 6f, 1.2f)

    // Rear painted classic Indian vehicle signage: "HORN OK PLEASE"
    placed(busLeft + 6f, busBottom - 26f) {
        box(Color.White, -3f, -9f, 18f, 8f, 1.2f)
        line(Art.crimson, 0f, -5f, 12f, -5f, 1.2f)
    }

    // Front windshield visor and curved cab
    curve(s, Art.busYellow) {
        moveTo(busLeft + busW - 4f, busTop); lineTo(busLeft + busW + 5f, busTop + 6f)
        lineTo(busLeft + busW, busTop + 14f); lineTo(busLeft + busW - 10f, busTop); close()
    }
    // Front chrome radiator grille and bumper
    box(Art.chrome, busLeft + busW - 2f, busBottom - 18f, 4f, 14f, 1f)
    repeat(4) { g ->
        line(Art.charcoal, busLeft + busW - 1f, busBottom - 16f + g * 3f, busLeft + busW + 2f, busBottom - 16f + g * 3f, 1.0f)
    }
    // Twin shining headlights with chrome bezels
    drawCircle(Art.chrome, 3.2f, o(busLeft + busW + 1f, busBottom - 10f))
    drawCircle(Art.sun, 2.2f, o(busLeft + busW + 1f, busBottom - 10f))
    drawCircle(Color.White, 1.0f, o(busLeft + busW + 0.5f, busBottom - 10.5f))

    // Dangling black cloth tassel / nimbu-mirchi talisman to ward off evil eye
    val tasselSway = sin(TAU * p * 6f) * 2.5f
    line(Art.charcoal, busLeft + busW, busBottom - 4f, busLeft + busW + tasselSway, busBottom + 3f, 1.2f)
    drawCircle(Art.leaf, 1.0f, o(busLeft + busW + tasselSway, busBottom + 1f))
    drawCircle(Art.crimson, 1.0f, o(busLeft + busW + tasselSway, busBottom + 3f))

    // Windows & Passengers
    busWindowsAndPassengers(busLeft, busTop, busW, p, s)

    // Roof Luggage Carrier (heavy metal rack loaded with trunks, bags, bedrolls)
    busRoofLuggage(busLeft + 10f, busTop, busW - 30f, p, s)

    // Access ladder on rear corner
    repeat(6) { ld ->
        val ly = busTop + 6f + ld * 6f
        line(Art.chrome, busLeft + 2f, ly, busLeft + 8f, ly, 1.2f)
    }
    line(Art.chrome, busLeft + 2f, busTop + 4f, busLeft + 2f, busBottom - 2f, 1.4f)
    line(Art.chrome, busLeft + 8f, busTop + 4f, busLeft + 8f, busBottom - 2f, 1.4f)

    // Wheels
    placed(40f, wheelCenterY, 1f, wheelRotation) {
        busWheel(s)
    }
    placed(-44f, wheelCenterY, 1f, wheelRotation) {
        busWheel(s)
    }
}

private fun DrawScope.busWindowsAndPassengers(
    busLeft: Float, busTop: Float, busW: Float, p: Float, s: SceneScratch,
) {
    val winY = busTop + 14f
    val winH = 17f
    val winW = 20f

    // Windshield (Front driver window)
    val frontWinX = busLeft + busW - 26f
    box(Art.charcoal, frontWinX, winY, 22f, winH, 2f)
    drawRect(rgba(Art.waterLight, 0.45f), o(frontWinX + 1f, winY + 1f), Size(20f, winH - 2f))
    // Bus Driver in uniform with angled horizontal steering wheel
    placed(frontWinX + 12f, winY + winH - 2f) {
        drawCircle(Art.navyBlue, 3.2f, o(0f, -11f))
        drawPath(Shapes.rowerFace, Art.skin)
        drawCircle(Art.navyBlue, 3.0f, o(0f, -14f))
        line(Art.gold, -2f, -12.5f, 2f, -12.5f, 0.8f)
        val steerWobble = sin(TAU * p * 3f) * 12f
        line(Art.navyBlue, -2f, -8f, 5f, -6f, 1.8f)
        placed(6f, -6f, 1f, steerWobble) {
            line(Art.charcoal, -4f, 0f, 4f, 0f, 1.6f)
            drawCircle(Art.chrome, 1.0f, Offset.Zero)
        }
    }

    // 4 Passenger Windows along the side
    repeat(4) { wIdx ->
        val wx = busLeft + 14f + wIdx * 25f
        box(Art.charcoal, wx, winY, winW, winH, 1.5f)
        drawRect(rgba(Art.waterLight, 0.35f), o(wx + 1f, winY + 1f), Size(winW - 2f, winH - 2f))
        line(Art.chrome, wx + 1f, winY + winH * 0.45f, wx + winW - 1f, winY + winH * 0.45f, 0.9f)
        line(Art.chrome, wx + 1f, winY + winH * 0.70f, wx + winW - 1f, winY + winH * 0.70f, 0.9f)

        placed(wx + winW * 0.5f, winY + winH - 1f) {
            when (wIdx) {
                0 -> {
                    // Elder reading newspaper
                    drawCircle(Art.skinDark, 3.5f, o(0f, -11f))
                    drawCircle(Art.pearl, 3.8f, o(0f, -13f))
                    box(Color.White, -6f, -10f, 12f, 8f, 0.5f)
                    line(Art.charcoal, -4f, -7f, 4f, -7f, 0.7f)
                    line(Art.charcoal, -4f, -5f, 4f, -5f, 0.7f)
                }
                1 -> {
                    // Woman with vibrant saffron/coral dupatta
                    drawCircle(Art.skinLight, 3.4f, o(0f, -10.5f))
                    curve(s, Art.coral) {
                        moveTo(-4f, -7f); q(-6f, -14f, 0f, -15f); q(6f, -14f, 4f, -7f); close()
                    }
                    drawCircle(Art.gold, 0.7f, o(2.5f, -9.5f))
                }
                2 -> {
                    // Cheerful boy with fluttering red scarf/handkerchief out the window
                    drawCircle(Art.skin, 3.2f, o(0f, -10f))
                    drawCircle(Art.hair, 3.0f, o(0f, -12f))
                    line(Art.skin, 1f, -6f, 6f, -3f, 1.6f)
                    val scarfWave = sin(TAU * p * 7f) * 2f
                    curve(s, Art.crimson) {
                        moveTo(6f, -3f); q(10f, -5f + scarfWave, 14f, -2f + scarfWave)
                        lineTo(12f, 1f); close()
                    }
                }
                3 -> {
                    // Commuter holding overhead strap
                    drawCircle(Art.skinDeep, 3.4f, o(0f, -11f))
                    drawCircle(Art.hair, 3.2f, o(0f, -13f))
                    line(Art.charcoal, -2f, -16f, -2f, -10f, 1.0f)
                    line(Art.skin, -2f, -14f, 0f, -8f, 1.6f)
                }
            }
        }
    }
}

private fun DrawScope.busRoofLuggage(
    rackLeft: Float, busTop: Float, rackW: Float, p: Float, s: SceneScratch,
) {
    val rackY = busTop - 1f
    val railH = 7f
    line(Art.chrome, rackLeft, rackY - railH, rackLeft + rackW, rackY - railH, 1.4f)
    repeat(8) { r ->
        val rx = rackLeft + r * (rackW / 7f)
        line(Art.chrome, rx, rackY, rx, rackY - railH, 1.1f)
    }

    // Heavy travel luggage stacked securely on roof
    box(Art.slate, rackLeft + 6f, rackY - 9f, 18f, 8f, 1.2f)
    line(Art.chrome, rackLeft + 6f, rackY - 5f, rackLeft + 24f, rackY - 5f, 0.8f)
    box(Art.navyBlue, rackLeft + 28f, rackY - 8f, 16f, 7f, 1.0f)
    box(Art.crimsonDark, rackLeft + 30f, rackY - 14f, 12f, 6f, 1.0f)
    drawOval(Art.khaki, o(rackLeft + 48f, rackY - 7f), Size(15f, 6.5f))
    line(Art.charcoal, rackLeft + 52f, rackY - 7f, rackLeft + 52f, rackY - 0.5f, 0.9f)
    line(Art.charcoal, rackLeft + 58f, rackY - 7f, rackLeft + 58f, rackY - 0.5f, 0.9f)
    box(Art.teak, rackLeft + 66f, rackY - 9f, 14f, 8f, 1.0f)
    line(Art.teakLight, rackLeft + 66f, rackY - 5f, rackLeft + 80f, rackY - 5f, 0.8f)

    // Nylon tying ropes zigzagging across luggage
    curve(s, Art.saffron, Pens.fine) {
        moveTo(rackLeft + 4f, rackY); lineTo(rackLeft + 16f, rackY - 10f)
        lineTo(rackLeft + 36f, rackY - 15f); lineTo(rackLeft + 54f, rackY - 8f)
        lineTo(rackLeft + 72f, rackY - 10f); lineTo(rackLeft + 82f, rackY)
    }
}

private fun DrawScope.busWheel(s: SceneScratch) {
    val r = 11.5f
    drawCircle(Art.tyreRubber, r, Offset.Zero)
    drawCircle(Art.charcoal, r - 2.2f, Offset.Zero)
    drawCircle(Art.chrome, r - 3.8f, Offset.Zero)
    drawCircle(Art.slateDark, r - 5.5f, Offset.Zero)
    drawCircle(Art.busRed, 3.2f, Offset.Zero)
    repeat(6) { n ->
        val na = n * TAU / 6f
        drawCircle(Art.chrome, 0.8f, o(cos(na) * 4.4f, sin(na) * 4.4f))
    }
}

// ---------------------------------------------------------------------------
// INDIAN FARM TRACTOR WITH TROLLEY (MAHINDRA / SWARAJ STYLE)
// Heavy farm tractor with big chevron rear tires, farmer in turban,
// puffing exhaust stack, pulling a steel trolley packed with cheerful villagers.
// ---------------------------------------------------------------------------

private fun DrawScope.tractorTrolleyRide(
    p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cadence = p * 10f
    val chugBounce = sin(TAU * cadence) * 1.3f
    val trolleyPitch = sin(TAU * cadence + 0.6f) * 0.9f

    placed(0f, 0f) {
        // Tractor leading at front (x = 35f)
        placed(35f, chugBounce) {
            farmTractor(cadence, p, palette, dark, s)
        }
        // Heavy steel trolley behind (x = -55f)
        placed(-55f, chugBounce + trolleyPitch) {
            farmTrolley(cadence, p, palette, dark, s)
        }
        // Heavy steel U-drawbar hitch, coupling pin, and safety chains
        line(Art.charcoal, -18f, -12f + chugBounce, 14f, -14f + chugBounce, 3.4f)
        drawCircle(Art.chrome, 2.4f, o(-2f, -13f + chugBounce))
        // Safety chain sag
        curve(s, Art.charcoal, Pens.fine) {
            moveTo(-16f, -11f + chugBounce); q(-2f, -8f + chugBounce, 12f, -13f + chugBounce)
        }
    }
}

private fun DrawScope.farmTractor(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    ellipse(rgba(Art.charcoal, 0.35f), 0f, 0.5f, 34f, 3.2f)

    val rearR = 19f
    val frontR = 10f
    val rearY = -rearR
    val frontY = -frontR
    val rearRot = (p * 360f * 5.2f) % 360f
    val frontRot = (p * 360f * 9.8f) % 360f

    // Dust roostertail kicked up behind giant rear tire
    if (fract(cadence * 1.5f) < 0.45f) {
        val dAge = fract(cadence * 1.5f) / 0.45f
        drawCircle(rgba(Art.strawGold, (1f - dAge) * 0.35f), 2f + dAge * 4.5f, o(-30f - dAge * 12f, -3f - dAge * 6f))
    }

    // Heavy cast-iron counterweight bumper slabs stacked on front nose
    box(Art.charcoal, 27f, -22f, 5.5f, 10f, 1.0f)
    repeat(3) { b ->
        line(Art.gunMetal, 27f, -21f + b * 3f, 32.5f, -21f + b * 3f, 1.0f)
    }

    // Front axle beam & kingpin steering tie-rod
    line(Art.charcoal, 16f, frontY, 26f, frontY, 2.8f)
    drawCircle(Art.chrome, 1.8f, o(22f, frontY))

    // Tractor engine hood (iconic Mahindra red with chrome branding strip)
    box(Art.tractorRed, -4f, -33f, 32f, 17f, 3f)
    line(Art.chrome, -4f, -25f, 28f, -25f, 1.4f) // chrome branding trim
    line(Art.tractorRedDark, -4f, -22f, 28f, -22f, 1.2f)

    // Exposed cylinder engine block with cast cooling ribs under hood
    box(Art.gunMetal, 2f, -20f, 14f, 8f, 0.8f)
    repeat(4) { cb ->
        line(Art.charcoal, 4f + cb * 3f, -20f, 4f + cb * 3f, -13f, 1.0f)
    }

    // Front radiator grille with horizontal cooling louvers
    box(Art.chrome, 26f, -32f, 3.8f, 15f, 1.2f)
    repeat(5) { g ->
        val gy = -30f + g * 2.6f
        line(Art.charcoal, 27f, gy, 29f, gy, 1.0f)
    }

    // Round chrome headlamps with bright glowing beam
    drawCircle(Art.chrome, 2.6f, o(27.5f, -29f))
    drawCircle(Art.sun, 2.0f, o(27.5f, -29f))
    drawCircle(Color.White, 0.9f, o(27.0f, -29.5f))
    // Night forward beam
    if (dark) {
        curve(s, rgba(Art.sun, 0.20f)) {
            moveTo(28f, -29f); lineTo(80f, -40f); lineTo(80f, -10f); close()
        }
    }

    // Indian Tricolour flag fluttering on front antenna mast
    line(Art.chrome, 26f, -33f, 26f, -46f, 1.2f)
    drawCircle(Art.gold, 1.0f, o(26f, -46f))
    val flagWave = sin(TAU * p * 6f) * 1.6f
    curve(s, Art.saffron) {
        moveTo(26f, -46f); lineTo(35f, -46f + flagWave); lineTo(35f, -43f + flagWave); lineTo(26f, -43f); close()
    }
    curve(s, Color.White) {
        moveTo(26f, -43f); lineTo(35f, -43f + flagWave); lineTo(35f, -40f + flagWave); lineTo(26f, -40f); close()
    }
    drawCircle(Art.navyBlue, 0.7f, o(30.5f, -41.5f + flagWave))
    curve(s, Art.leaf) {
        moveTo(26f, -40f); lineTo(35f, -40f + flagWave); lineTo(35f, -37f + flagWave); lineTo(26f, -37f); close()
    }

    // Rear curved fender mudguard wrapping over the giant tire
    curve(s, Art.tractorRed) {
        moveTo(-27f, -19f); q(-27f, -39f, -4f, -39f); q(15f, -39f, 15f, -22f)
        lineTo(11f, -22f); q(11f, -35f, -4f, -35f); q(-23f, -35f, -23f, -19f); close()
    }
    // Rear red safety reflector & white pillion grab handle
    drawCircle(Art.crimson, 1.2f, o(-26f, -24f))
    line(Color.White, -10f, -39f, -2f, -39f, 1.2f)

    // Air cleaner intake bowl on hood
    drawCircle(Art.chrome, 2.0f, o(12f, -35f))
    line(Art.charcoal, 12f, -33f, 12f, -35f, 1.4f)

    // High vertical exhaust stack with clattering flapper cap & diesel smoke puffs
    line(Art.charcoal, 18f, -33f, 18f, -50f, 2.6f)
    box(Art.gunMetal, 16.5f, -48f, 3.2f, 8f, 0.8f) // muffler heat shield
    val capPop = abs(sin(TAU * cadence * 2f)) * 28f
    placed(18f, -50f, 1f, -capPop) {
        line(Art.charcoal, -1f, 0f, 4.5f, 0f, 1.6f)
    }
    // Multi-phase diesel smoke puffs with darker soot core
    repeat(4) { sm ->
        val smAge = fract(cadence * 0.7f + sm * 0.25f)
        val smX = 18f - smAge * 28f
        val smY = -51f - smAge * 16f
        val smR = 1.8f + smAge * 6.5f
        val smAlpha = (1f - smAge) * (if (dark) 0.32f else 0.48f)
        drawCircle(rgba(Art.dieselSmoke, smAlpha), smR, o(smX, smY))
        drawCircle(rgba(Art.charcoal, smAlpha * 0.5f), smR * 0.45f, o(smX, smY))
    }

    // Farmer driving the tractor
    placed(-4f, -35f) {
        tractorFarmer(cadence, p, s)
    }

    // 3-Spoke tractor steering wheel & steering column
    line(Art.charcoal, 8f, -33f, 2f, -42f, 2.2f)
    placed(2f, -42f, 1f, -20f) {
        line(Art.charcoal, -4.5f, 0f, 4.5f, 0f, 2.6f)
        drawCircle(Art.chrome, 1.2f, Offset.Zero)
    }
    // Gear shift lever with round knob
    line(Art.chrome, -1f, -34f, 1f, -39f, 1.2f)
    drawCircle(Art.charcoal, 1.1f, o(1f, -39f))

    // Giant agricultural rear wheel with angled V-chevron traction lugs
    placed(-12f, rearY, 1f, rearRot) {
        tractorRearWheel(rearR, s)
    }

    // Front steering wheel
    placed(22f, frontY, 1f, frontRot) {
        tractorFrontWheel(frontR, s)
    }
}

private fun DrawScope.tractorFarmer(cadence: Float, p: Float, s: SceneScratch) {
    val bodySway = sin(TAU * cadence) * 1.6f

    // Spring-cushioned tractor bucket seat
    box(Art.charcoal, -6f, 0f, 11f, 2.8f, 1.0f)
    line(Art.chrome, -1f, 2.8f, -1f, 5.5f, 1.8f) // suspension spring

    placed(0f, 0f, 1f, bodySway) {
        // Torso in white/cream kurta
        curve(s, Art.pearl) {
            moveTo(-4f, 0f); lineTo(4f, 0f); lineTo(5f, -15f); lineTo(-5f, -15f); close()
        }
        // Arms gripping the steering wheel firmly
        line(Art.pearl, 2f, -12f, 7f, -8f, 2.6f)
        drawCircle(Art.skin, 1.4f, o(7f, -8f))

        // Head, rustic curled moustache, and vibrant mustard/saffron turban
        placed(0f, -17f) {
            drawPath(Shapes.rowerFace, Art.skin)
            drawCircle(Art.charcoal, 0.9f, o(2.5f, -1f))
            curve(s, Art.charcoal) {
                moveTo(0f, 1.5f); q(4.5f, 0.5f, 7f, 3.8f); lineTo(0f, 2.5f); close()
            }
            // Traditional Indian turban with layered cloth folds
            curve(s, Art.mustardYellow) {
                moveTo(-5.5f, -2f); q(-8.5f, -9f, 0f, -13.5f); q(8.5f, -9f, 5.5f, -2f); close()
            }
            curve(s, Art.fieldGreen) {
                moveTo(-2f, -13.5f); lineTo(3f, -13.5f); lineTo(5.5f, -20f); lineTo(-4.5f, -20f); close()
            }
            line(Art.goldLight, -3f, -17f, 4f, -17f, 0.9f)
            // Long fluttering turban tail (shamla) catching the slipstream
            val shamlaWave = sin(TAU * p * 6f) * 2.8f
            curve(s, Art.mustardYellow) {
                moveTo(-5f, -4f); q(-9f, -1f + shamlaWave, -14f, 8f + shamlaWave); lineTo(-9f, 8f); close()
            }
        }
    }
}

private fun DrawScope.tractorRearWheel(r: Float, s: SceneScratch) {
    // Heavy rubber tire casing
    drawCircle(Art.tyreRubber, r, Offset.Zero)
    drawCircle(Art.charcoal, r - 3.4f, Offset.Zero)

    // 12 authentic angled V-chevron agricultural traction lugs
    repeat(12) { i ->
        val ang = i * TAU / 12f
        val cosA = cos(ang); val sinA = sin(ang)
        val cosB = cos(ang + 0.16f); val sinB = sin(ang + 0.16f)
        line(Art.charcoal, cosA * (r - 3.2f), sinA * (r - 3.2f), cosB * r, sinB * r, 2.8f)
        line(Art.tyreRubber, cosA * (r - 3.2f), sinA * (r - 3.2f), cosB * (r - 0.5f), sinB * (r - 0.5f), 1.6f)
    }

    // Heavy yellow steel rim with cast wheel weights & 6 chrome lug bolts
    drawCircle(Art.busYellow, r - 4.8f, Offset.Zero)
    drawCircle(Art.tractorRed, r - 8.0f, Offset.Zero)
    drawCircle(Art.charcoal, 3.2f, Offset.Zero)
    repeat(6) { b ->
        val ba = b * TAU / 6f
        drawCircle(Art.chrome, 1.0f, o(cos(ba) * 5.4f, sin(ba) * 5.4f))
    }
}

private fun DrawScope.tractorFrontWheel(r: Float, s: SceneScratch) {
    drawCircle(Art.tyreRubber, r, Offset.Zero)
    drawCircle(Art.charcoal, r - 2.2f, Offset.Zero)
    // Deep center rib for directional steering in loose soil
    drawCircle(Art.tyreRubber, r - 1.2f, Offset.Zero, style = Stroke(0.9f))
    drawCircle(Art.busYellow, r - 3.5f, Offset.Zero)
    drawCircle(Art.charcoal, 2.4f, Offset.Zero)
    repeat(4) { b ->
        val ba = b * TAU / 4f
        drawCircle(Art.chrome, 0.9f, o(cos(ba) * 3.4f, sin(ba) * 3.4f))
    }
}

private fun DrawScope.farmTrolley(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val trW = 76f
    val trH = 19f
    val trLeft = -38f
    val trBottom = -12f
    val trTop = trBottom - trH

    ellipse(rgba(Art.charcoal, 0.35f), 0f, 0.5f, 42f, 3.4f)

    // Corrugated green steel cargo bed with vertical stiffener channels
    box(Art.fieldGreen, trLeft, trTop, trW, trH, 2.2f)
    repeat(9) { r ->
        val rx = trLeft + 5f + r * 8.0f
        line(rgba(Art.charcoal, 0.35f), rx, trTop + 1f, rx, trBottom - 1f, 1.3f)
    }
    // Wooden upper side-extension planks (Phatte)
    line(Art.teakLight, trLeft, trTop, trLeft + trW, trTop, 2.4f)

    // Sugarcane stalks & wheat straw spilling over the edges
    repeat(11) { hz ->
        val hx = trLeft + 4f + hz * 6.5f
        line(Art.mustardYellow, hx, trBottom, hx + 4f, trBottom - 6f, 1.5f)
        line(Art.strawGold, hx - 2f, trTop, hx + 3f, trTop - 4f, 1.2f)
    }

    // Lower safety hazard bar with yellow/black diagonal safety chevrons
    box(Art.charcoal, trLeft, trBottom - 2f, trW, 4f, 0.5f)
    repeat(12) { ch ->
        val chx = trLeft + 3f + ch * 6f
        line(Art.mustardYellow, chx, trBottom + 2f, chx + 3f, trBottom - 2f, 1.2f)
    }

    // Cheerful villagers riding in the trolley
    trolleyVillagers(trLeft, trTop, trW, p, s)

    // Tandem axle wheels with leaf spring suspension packs
    val trWheelR = 10.5f
    val trWheelY = -trWheelR
    val trWheelRot = (p * 360f * 9.2f) % 360f

    // Leaf spring suspension assemblies over wheels
    line(Art.charcoal, -22f, trTop + trH + 2f, -2f, trTop + trH + 2f, 2.0f)
    line(Art.charcoal, 2f, trTop + trH + 2f, 22f, trTop + trH + 2f, 2.0f)

    placed(-12f, trWheelY, 1f, trWheelRot) {
        tractorFrontWheel(trWheelR, s)
    }
    placed(12f, trWheelY, 1f, trWheelRot) {
        tractorFrontWheel(trWheelR, s)
    }
}

private fun DrawScope.trolleyVillagers(
    trLeft: Float, trTop: Float, trW: Float, p: Float, s: SceneScratch,
) {
    // 1. Village Elder (Dada-ji) at the rear: white beard, turban, brass chai kulhad
    placed(trLeft + trW - 12f, trTop + 1f) {
        drawCircle(Art.skinDark, 3.6f, o(0f, -11f))
        drawCircle(Art.pearl, 4.0f, o(0f, -13f)) // turban
        // White beard
        curve(s, Art.pearl) {
            moveTo(-2.5f, -9f); q(0f, -4f, 2.5f, -9f); close()
        }
        curve(s, Art.navyBlue) {
            moveTo(-4f, 0f); lineTo(4f, 0f); lineTo(4f, -8f); lineTo(-4f, -8f); close()
        }
        // Brass chai kulhad / walking stick
        box(Art.brass, -8f, -7f, 6f, 8f, 1.0f)
        drawCircle(Art.goldLight, 1.2f, o(-5f, -8f))
    }

    // 2. Energetic young village boy standing up and waving a pennant/flag joyfully!
    val waveArm = sin(TAU * p * 6f) * 20f
    placed(trLeft + trW - 30f, trTop + 1f) {
        drawCircle(Art.skin, 3.5f, o(0f, -11f))
        drawCircle(Art.hair, 3.4f, o(0f, -13f))
        curve(s, Art.saffron) {
            moveTo(-4f, 0f); lineTo(4f, 0f); lineTo(4f, -8f); lineTo(-4f, -8f); close()
        }
        placed(-4f, -8f, 1f, -25f + waveArm) {
            line(Art.saffron, 0f, 0f, -5f, -9f, 2.2f)
            drawCircle(Art.skin, 1.3f, o(-5f, -9f))
            // Small waving flag
            line(Art.teakDark, -5f, -9f, -5f, -18f, 1.0f)
            curve(s, Art.saffron) {
                moveTo(-5f, -18f); lineTo(-1f, -16f); lineTo(-5f, -14f); close()
            }
        }
        placed(4f, -8f, 1f, 25f - waveArm) {
            line(Art.saffron, 0f, 0f, 5f, -8f, 2.2f)
            drawCircle(Art.skin, 1.3f, o(5f, -8f))
        }
    }

    // 3. Village woman in vibrant coral/magenta dupatta with golden border fluttering in wind
    placed(trLeft + 24f, trTop + 1f) {
        drawCircle(Art.skinLight, 3.4f, o(0f, -10.5f))
        curve(s, Art.coral) {
            moveTo(-4f, 0f); lineTo(4f, 0f); lineTo(3f, -7f); lineTo(-3f, -7f); close()
        }
        val dupattaWave = sin(TAU * p * 5f) * 3.5f
        curve(s, Art.mustardYellow) {
            moveTo(-3f, -7f); q(-8f, -12f + dupattaWave, -15f, -6f + dupattaWave)
            lineTo(-13f, -3f); close()
        }
        // Gold earrings & bangles glinting
        drawCircle(Art.gold, 0.8f, o(3f, -10f))
        drawCircle(Art.gold, 0.8f, o(-3.5f, -4f))
    }

    // 4. Little child sitting on the tailgate with feet dangling and swinging happily
    placed(trLeft + 10f, trTop + 1f) {
        drawOval(Art.khaki, o(-2f, -5f), Size(12f, 7f))
        drawCircle(Art.skin, 2.9f, o(2f, -11f))
        drawCircle(Art.hair, 2.8f, o(2f, -13f))
        curve(s, Art.tractorRed) {
            moveTo(-1f, -4f); lineTo(5f, -4f); lineTo(4f, -9f); lineTo(0f, -9f); close()
        }
        // Dangling little legs swinging back and forth
        val legSwing = sin(TAU * p * 4f) * 12f
        placed(1f, 2f, 1f, legSwing) {
            line(Art.skin, 0f, 0f, 0f, 7f, 1.8f)
            drawCircle(Art.skin, 1.0f, o(0f, 7f))
        }
        placed(4f, 2f, 1f, -legSwing) {
            line(Art.skin, 0f, 0f, 0f, 7f, 1.8f)
            drawCircle(Art.skin, 1.0f, o(0f, 7f))
        }
    }
}

// ---------------------------------------------------------------------------
// CACHED VECTOR ARTWORK
// ---------------------------------------------------------------------------
private object Shapes {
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
