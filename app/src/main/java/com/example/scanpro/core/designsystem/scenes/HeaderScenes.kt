package com.example.scanpro.core.designsystem.scenes

import com.example.scanpro.core.designsystem.rememberMotionEnabled
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import android.content.Context
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.header.SceneScratch
import com.example.scanpro.core.designsystem.scenes.header.drawHeaderArt
import com.example.scanpro.core.designsystem.scenes.header.HeaderScene as BoatChariotHeaderScene
import com.example.scanpro.core.designsystem.scenes.header.ScenePalette as BoatChariotScenePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import java.util.Calendar

/** The little scenes that play beside the ScanPro name on Home. [millis] is how long one pass takes. */
enum class HeaderScene(val millis: Int) {
    /** A monkey comes down on a vine, swings while holding a scanned page, and goes back up. */
    MONKEY(6500),
    /** A monkey sits on the road and tosses a scanned page up and catches it. */
    MONKEY_PLAY(6200),
    /** Three birds fly across, flapping. */
    BIRDS(5200),
    /** A red racing car at speed, leaving tyre marks and smoke. */
    RACE_CAR(2600),
    BIKE(3800),
    /** A racing motorcycle flat out: full fairing, the rider tucked in behind the screen. */
    RACING_BIKE(2400),
    /** An auto-rickshaw: green body, yellow hood. */
    AUTO(4800),
    /** A painted lorry of the kind seen on Punjab's highways, crown over the cab and tassels swinging. */
    LORRY(6000),
    /** A white bullet train with a long duck-bill nose and a thin blue line, gone in a moment. */
    TRAIN(2400),
    /** A zombie shuffling slowly across, arms out. */
    ZOMBIE(11000),
    /** A small propeller plane towing a banner with the app's name. */
    PLANE(6500),
    /** A rocket that sits smoking on its pad, then lifts off out of the top. */
    ROCKET(5200),
    /** An elephant in a red and gold cloth, walking across. */
    ELEPHANT(9500),
    /** A paper plane folded from a scanned page, gliding up and down. */
    PAPER_PLANE(4800),
    /** An old lady in a shawl, walking slowly with her stick. */
    OLD_LADY(13000),
    /** A child running flat out with a dog bounding after them. */
    DOG_AND_KID(4400),
    /** A child running off and their mother running after them, one arm out. */
    MUM_AND_KID(5000),
    /** Two ornate Kerala snake boats racing across backwaters with water physics, bow spray, and chanting rowers. */
    SNAKE_BOAT(8000),
    /** A grand royal chariot with galloping horses, ceremonial escort elephant, and armed guards. */
    ROYAL_PROCESSION(8000),
    /** Indian Army ceremonial marching contingent with drum major, brass & percussion band, tricolour flag bearer, and armed infantry. */
    ARMY_MARCH(8000),
    /** Kerala Kathakali dancer in traditional Paccha makeup with billowing flared skirt and Chenda temple drummers. */
    KATHAKALI(7000),
    /** Makar Sankranti rooftop kite duel with spinning charkhi spool and aerial cutting dogfight. */
    KITE_DUEL(5600),
    /** Mumbai dabbawala in crisp white kurta & Gandhi topi pedalling old roadster bicycle with tiered tiffin crates. */
    DABBAWALA(4200),
    /** Rajasthan nomadic trader leading majestic camel caravan across golden Thar desert sand dunes. */
    CAMEL_CARAVAN(8600),
    /** Village postman (Dakia) in khaki with bulging leather mail satchel and cheerful indie dog trotting beside. */
    POSTMAN(4800),
    /** Coastal Karnataka Kambala water-buffalo sprint through flooded mud track with rooster-tail spray plumes and jockey. */
    KAMBALA(6000),
    /** Indian bullock cart (Bail Gadi) with white humped zebu pair, wooden spoke wheels, hay bales, and farmer. */
    BULLOCK_CART(8400),
    /** Classic colorful Indian highway bus with roof luggage carrier, driver, passengers at open windows, and exhaust. */
    INDIAN_BUS(5200),
    /** Indian farm tractor with farmer at the wheel and cheerful villagers riding in the hitched steel trolley. */
    TRACTOR_TROLLEY(6200)
}

/** The empty pause between two scenes: five seconds of plain sky (owner's request, 2026-11-19). */
private const val REST_MILLIS = 5000
/** While resting, the wait before the sky's next frame: with the wait for the display, about 30 frames a second. */
private const val SKY_REST_FRAME_GAP_MILLIS = 24L
/** What stands in the header when nothing may move and the scene in play does not fit there whole ([stillPoint]). */
internal val STILL_FALLBACK = HeaderScene.AUTO

/** How long a scene that crosses on the road is, in heights of the strip; null for the scenes that do not drive across. */
internal fun roadLength(scene: HeaderScene): Float? = when (scene) {
    HeaderScene.TRAIN -> 5.2f
    HeaderScene.LORRY -> 1.9f
    HeaderScene.ZOMBIE, HeaderScene.OLD_LADY -> 0.6f
    HeaderScene.DOG_AND_KID -> 1.7f
    HeaderScene.MUM_AND_KID -> 1.5f
    HeaderScene.RACE_CAR, HeaderScene.BIKE, HeaderScene.RACING_BIKE, HeaderScene.ELEPHANT, HeaderScene.AUTO -> 1.4f
    else -> null
}

/** How much of its way across a road scene has covered at [p] of its time. */
internal fun roadTravel(scene: HeaderScene, p: Float): Float = when (scene) {
    // The racing car and the racing bike pull away, faster and faster; the auto putters along in little surges;
    // everything else keeps a steady pace.
    HeaderScene.RACE_CAR, HeaderScene.RACING_BIKE -> p * (0.45f + 0.55f * p)
    HeaderScene.AUTO -> p + sin(p * 2f * PI.toFloat() * 4f) * 0.008f
    else -> p
}

/**
 * Where in its pass [scene] stands when nothing may move (Battery Saver, or animations off): the moment it is in the
 * middle of a strip [width] by [height], whole. Null when it has no such moment: too long for the strip, or a scene that
 * is only told by moving. It used to be half-way for every scene, which for the ones on the road is when their front is
 * well past the middle, so on a phone the auto stood half cut off at the edge (the owner's report).
 */
internal fun stillPoint(scene: HeaderScene, width: Float, height: Float): Float? {
    // The dancer and four players stand still across about two and a quarter strip heights.
    if (scene == HeaderScene.KATHAKALI) return 0.5f.takeIf { height > 0f && width >= height * 2.35f }
    val length = (roadLength(scene) ?: return null) * height
    if (height <= 0f || length > width * 0.95f) return null
    val wanted = (width + length) / (2f * (width + 2f * length))
    var low = 0f
    var high = 1f
    repeat(20) { val mid = (low + high) / 2f; if (roadTravel(scene, mid) < wanted) low = mid else high = mid }
    return (low + high) / 2f
}

private const val SCENE_PREFS = "header_scenes"
private const val KEY_BAG = "bag"
private const val KEY_LAST = "last"

/**
 * The order the scenes play in: every scene once, shuffled, before any comes round again. The scenes still to come are
 * kept between launches ([HeaderSceneStrip] stores them), so each opening of the app starts with a scene the last
 * openings did not show, instead of whatever a fresh shuffle happens to put first.
 */
internal object HeaderSceneBag {
    fun encode(scenes: List<HeaderScene>): String = scenes.joinToString(",") { it.name }

    /** Unknown names (a scene removed in a later version) are dropped. */
    fun decode(stored: String?): List<HeaderScene> =
        stored.orEmpty().split(',').mapNotNull { name -> HeaderScene.entries.firstOrNull { it.name == name } }

    /** The next scene and what is left after it. An empty bag is refilled, never starting with [last]. */
    fun draw(remaining: List<HeaderScene>, last: HeaderScene?, random: Random = Random): Pair<HeaderScene, List<HeaderScene>> {
        var bag = remaining.distinct()
        if (bag.isEmpty()) {
            bag = HeaderScene.entries.shuffled(random)
            if (bag.size > 1 && bag.first() == last) bag = bag.drop(1) + bag.first()
        }
        return bag.first() to bag.drop(1)
    }
}

/**
 * A small decoration for Home's top bar (owner's request, 2026-11-19): one scene at random, a pause, then another, a
 * different one each time and a different first one each time the app is opened ([HeaderSceneBag]); a tap sends the
 * scene off quickly (a short fade, a light tick) and moves on to the next. Behind them a little sky for the time of day
 * ([hour], 0 to 23): a sun and clouds, or a moon and stars, drawn behind every scene. Drawn with shapes only, nothing
 * downloaded. Time is read in the draw phase, so a frame only redraws this canvas. It is not read out.
 *
 * Each scene fades in and out at the ends of its pass, so nothing pops into view beside the name. After
 * [MAX_SCENES_PER_VISIT] scenes only the still sky stays (no more frames) until a tap. With animations turned off in
 * the phone's settings, or with Battery Saver on, one scene is drawn standing still in the middle of its pass (design
 * review 2026-12-16: the bare sky looked like a broken or empty strip; the owner's phone was in Battery Saver).
 *
 * [still] draws one scene at a fixed point of its pass (0 to 1), for screenshots.
 */
@Composable
fun HeaderSceneStrip(
    modifier: Modifier = Modifier,
    still: Pair<HeaderScene, Float>? = null,
    hour: Int = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
) {
    val motion = rememberMotionEnabled()
    val powerSave = rememberPowerSaveMode()
    val inspection = LocalInspectionMode.current
    val animated = still == null && motion && !powerSave && !inspection
    val scene = remember { mutableStateOf(still?.first ?: HeaderScene.entries.random()) }
    // Below zero: resting, only the sky is drawn.
    val progress = remember { mutableFloatStateOf(still?.second ?: -1f) }
    // 0 to 1 while a tapped scene hurries off; it fades out as it goes.
    val exit = remember { mutableFloatStateOf(0f) }
    val mirrored = remember { mutableStateOf(still == null && Random.nextBoolean()) }
    // Milliseconds since the strip appeared, for the sky, which never rests.
    val clock = remember { mutableLongStateOf(0L) }
    val skip = remember { mutableStateOf(false) }
    // A new number each pass, so a scene varies a little each time it comes round (how many birds, their heights).
    val seed = remember { mutableIntStateOf(Random.nextInt()) }
    if (still == null) {
        // Battery Saver (or no animations): one scene stands still in the middle ([stillPoint]); nothing moves.
        LaunchedEffect(animated) { if (!animated) { progress.floatValue = 0.5f; exit.floatValue = 0f } }
    }
    if (animated) {
        val context = LocalContext.current.applicationContext
        LaunchedEffect(Unit) {
            // Read off the main thread once; after that the preferences answer from memory.
            val prefs = withContext(Dispatchers.IO) {
                context.getSharedPreferences(SCENE_PREFS, Context.MODE_PRIVATE).also { it.all }
            }
            var bag = HeaderSceneBag.decode(prefs.getString(KEY_BAG, null))
            var last = HeaderSceneBag.decode(prefs.getString(KEY_LAST, null)).firstOrNull()
            fun next(): HeaderScene {
                val (picked, rest) = HeaderSceneBag.draw(bag, last)
                bag = rest
                last = picked
                prefs.edit().putString(KEY_BAG, HeaderSceneBag.encode(rest)).putString(KEY_LAST, picked.name).apply()
                return picked
            }
            scene.value = next()
            var first = -1L
            var lastFrame = -1L
            var start = -1L
            var exitFrom = -1L
            var exitStartP = 0f
            var shown = 1
            var parked = false
            var resumed = false
            fun begin(now: Long) {
                skip.value = false
                exitFrom = -1L
                exit.floatValue = 0f
                scene.value = next()
                mirrored.value = Random.nextBoolean()
                seed.intValue = Random.nextInt()
                start = now
                progress.floatValue = 0f
                shown++
            }
            while (true) {
                if (parked) {
                    // Enough scenes for this visit (R89): no frames at all until a tap asks for another.
                    snapshotFlow { skip.value }.first { it }
                    parked = false
                    resumed = true
                }
                withInfiniteAnimationFrameMillis { now ->
                    if (first < 0) first = now
                    // The sky carries on from where it stopped instead of jumping ahead by the time it stood still.
                    if (resumed) first += now - lastFrame
                    lastFrame = now
                    if (start < 0) start = now
                    clock.longValue = now - first
                    val elapsed = now - start
                    val length = scene.value.millis
                    when {
                        resumed -> {
                            resumed = false
                            shown = 0
                            begin(now)
                        }
                        // A tapped scene hurries to the end of its pass while fading out, then the next one starts.
                        exitFrom >= 0 -> {
                            val k = ((now - exitFrom) / EXIT_MILLIS.toFloat()).coerceAtMost(1f)
                            if (k >= 1f) begin(now) else {
                                exit.floatValue = k
                                progress.floatValue = exitStartP + (1f - exitStartP) * k * k
                            }
                        }
                        skip.value && progress.floatValue >= 0f -> {
                            skip.value = false
                            exitFrom = now
                            exitStartP = progress.floatValue
                        }
                        skip.value -> begin(now)
                        elapsed > length + REST_MILLIS -> if (shown >= MAX_SCENES_PER_VISIT) parked = true else begin(now)
                        elapsed <= length -> progress.floatValue = elapsed / length.toFloat()
                        else -> progress.floatValue = -1f
                    }
                }
                // Between scenes only the sky moves, a few pixels a second, so about 30 frames a second are plenty for it
                // (F308): the screen is no longer redrawn 90 or 120 times a second while Home just sits there. Positions
                // come from the frame time, so the sky moves at the same speed whatever the frame rate.
                if (progress.floatValue < 0f && !skip.value && !parked) delay(SKY_REST_FRAME_GAP_MILLIS)
            }
        }
    }
    val palette = ScenePalette(
        ink = MaterialTheme.colorScheme.onSurface,
        soft = MaterialTheme.colorScheme.onSurfaceVariant,
        brand = MaterialTheme.colorScheme.primary,
        paper = MaterialTheme.colorScheme.surfaceContainerLowest,
        night = hour !in 6..17
    )
    // Made once, not each frame (the larger scenes used to build a new palette and path 60 to 120 times a second).
    val artPalette = remember(palette) {
        BoatChariotScenePalette(ink = palette.ink, soft = palette.soft, brand = palette.brand, paper = palette.paper)
    }
    val artScratch = remember { SceneScratch() }
    val layerPaint = remember { Paint() }
    // The scene file's own colours are daylight colours: after dark they are dimmed towards the night sky.
    val nightTint = remember { ColorFilter.tint(Color(0x47101C38), BlendMode.SrcAtop) }
    // The banner the plane tows carries the app's name.
    val measurer = rememberTextMeasurer()
    val name = stringResource(R.string.core_recommend_app_subject)
    val banner = remember(measurer, name) {
        measurer.measure(name, TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold), maxLines = 1)
    }
    val interaction = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    val skyCache = remember { SkyCache() }
    Canvas(
        modifier
            .clipToBounds()
            // Outside the clickable: clearAndSetSemantics only clears what is inside it, so after it the tap was still
            // announced as an unnamed control (R132).
            .clearAndSetSemantics { }
            // A tap moves on to another scene. No ripple and nothing announced: it is a toy, not a control.
            .clickable(interactionSource = interaction, indication = null, enabled = animated) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                skip.value = true
            }
            // Drawn into a layer of its own, so the edges can be faded out below.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    ) {
        if (size.width < size.height) return@Canvas
        // The sky is behind every scene: the larger scenes used to bring their own sun, so the sky blinked out and back.
        sky(hour, clock.longValue, palette, skyCache)
        val standing = still == null && !animated
        val shown = scene.value
        val restAt = if (standing) stillPoint(shown, size.width, size.height) else null
        val current = if (standing && restAt == null) STILL_FALLBACK else shown
        val p = if (standing) restAt ?: stillPoint(STILL_FALLBACK, size.width, size.height) ?: 0.5f else progress.floatValue
        if (p >= 0f) {
            val art = current.art
            val alpha = sceneAlpha(p, exit.floatValue)
            val tint = art != null && palette.night
            val layered = alpha < 1f || tint
            if (layered) {
                layerPaint.alpha = alpha
                layerPaint.colorFilter = if (tint) nightTint else null
                drawIntoCanvas { it.saveLayer(Rect(Offset.Zero, size), layerPaint) }
            }
            if (art != null) {
                // Drawn facing right; half the time from the other side, like the other scenes.
                scale(scaleX = if (mirrored.value) -1f else 1f, scaleY = 1f) { drawHeaderArt(art, p, artPalette, artScratch) }
            } else {
                scene(current, p, mirrored.value, seed.intValue, palette, banner)
            }
            if (layered) drawIntoCanvas { it.restore() }
        }
        // Soft left and right edges: things slide in and out of view instead of being cut off beside the name.
        drawRect(
            Brush.horizontalGradient(0f to Color.Transparent, 0.04f to Color.Black, 0.96f to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn
        )
    }
}

/** How long a tapped scene takes to hurry off before the next one starts. */
private const val EXIT_MILLIS = 300
/** Scenes per visit to Home before only the still sky stays (R89: less distraction, fewer frames). A tap plays more. */
internal const val MAX_SCENES_PER_VISIT = 5
/** The part of a pass, at each end, over which a scene fades in or out. */
private const val SCENE_FADE = 0.06f

/** A scene's opacity [p] of the way through its pass, fading at both ends, and out while it hurries off ([exit]). */
internal fun sceneAlpha(p: Float, exit: Float = 0f): Float {
    val edge = (minOf(p, 1f - p) / SCENE_FADE).coerceIn(0f, 1f)
    return edge * edge * (3f - 2f * edge) * (1f - exit.coerceIn(0f, 1f))
}

/** The larger scenes drawn by the scene file in `header/`; null for the scenes drawn here. */
internal val HeaderScene.art: BoatChariotHeaderScene?
    get() = when (this) {
        HeaderScene.SNAKE_BOAT -> BoatChariotHeaderScene.SnakeBoatRace
        HeaderScene.ROYAL_PROCESSION -> BoatChariotHeaderScene.RoyalProcession
        HeaderScene.ARMY_MARCH -> BoatChariotHeaderScene.ArmyMarch
        HeaderScene.KATHAKALI -> BoatChariotHeaderScene.Kathakali
        HeaderScene.KITE_DUEL -> BoatChariotHeaderScene.KiteDuel
        HeaderScene.DABBAWALA -> BoatChariotHeaderScene.Dabbawala
        HeaderScene.CAMEL_CARAVAN -> BoatChariotHeaderScene.CamelCaravan
        HeaderScene.POSTMAN -> BoatChariotHeaderScene.Postman
        HeaderScene.KAMBALA -> BoatChariotHeaderScene.Kambala
        HeaderScene.BULLOCK_CART -> BoatChariotHeaderScene.BullockCart
        HeaderScene.INDIAN_BUS -> BoatChariotHeaderScene.IndianBus
        HeaderScene.TRACTOR_TROLLEY -> BoatChariotHeaderScene.TractorTrolley
        else -> null
    }

/** Whether Battery Saver is on, kept up to date while the caller is shown. */
@Composable
private fun rememberPowerSaveMode(): Boolean {
    val context = LocalContext.current.applicationContext
    val power = remember(context) { context.getSystemService(Context.POWER_SERVICE) as? PowerManager }
    val on = remember { mutableStateOf(power?.isPowerSaveMode == true) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                on.value = power?.isPowerSaveMode == true
            }
        }
        // A system broadcast only the system can send, so no permission is needed (AndroidX's helper asks for one on
        // Android 12 and older, which this app does not declare).
        val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(receiver, filter)
        }
        on.value = power?.isPowerSaveMode == true
        onDispose { context.unregisterReceiver(receiver) }
    }
    return on.value
}

/** One frame of [current], [p] of the way through its pass. Not for the [HeaderScene.art] scenes, drawn above. */
internal fun DrawScope.scene(current: HeaderScene, p: Float, mirrored: Boolean, seed: Int, palette: ScenePalette, banner: TextLayoutResult) {
        val u = size.height
        when (current) {
            HeaderScene.MONKEY -> monkey(p, palette, left = mirrored)
            HeaderScene.MONKEY_PLAY -> monkeyPlay(p, palette, left = mirrored)
            HeaderScene.BIRDS -> birds(p, palette, seed)
            HeaderScene.PLANE -> plane(p, palette, banner)
            HeaderScene.ROCKET -> rocket(p, palette, left = mirrored)
            HeaderScene.PAPER_PLANE -> scale(scaleX = if (mirrored) -1f else 1f, scaleY = 1f) { paperPlane(p, palette) }
            else -> {
                // A faint road (or rail), so the wheels have something to run on.
                drawLine(palette.soft.copy(alpha = 0.18f), Offset(0f, GROUND * u), Offset(size.width, GROUND * u), strokeWidth = 0.015f * u)
                val length = (roadLength(current) ?: 1.4f) * u
                val x = -length + (size.width + 2 * length) * roadTravel(current, p)
                // Drawn facing right; half the time it comes from the other side.
                scale(scaleX = if (mirrored) -1f else 1f, scaleY = 1f) {
                    when (current) {
                        HeaderScene.RACE_CAR -> raceCar(x, p, palette)
                        HeaderScene.BIKE -> bike(x, p, palette)
                        HeaderScene.RACING_BIKE -> racingBike(x, p, palette)
                        HeaderScene.OLD_LADY -> oldLady(x, p)
                        HeaderScene.DOG_AND_KID -> dogChase(x, p)
                        HeaderScene.MUM_AND_KID -> mumChase(x, p)
                        HeaderScene.LORRY -> lorry(x, p, palette)
                        HeaderScene.TRAIN -> train(x, palette)
                        HeaderScene.ZOMBIE -> zombie(x, p, palette)
                        HeaderScene.ELEPHANT -> elephant(x, p)
                        else -> auto(x, p, palette)
                    }
                }
            }
        }
}

/**
 * The sky behind the scenes: by day (6 to 17) a sun with slowly turning rays and two clouds drifting; otherwise a
 * crescent moon and a few stars that twinkle. Kept pale, so the scenes in front stay the subject.
 */
/**
 * The sky's gradients and the moon's outline for one size and palette. The sky is drawn on every frame while Home
 * shows, and building new gradient shaders (and, at night, combining two ovals into a crescent) each frame was
 * garbage for nothing; they change only with the size or the colours.
 */
private class SkyCache {
    private var key: Any? = null
    lateinit var sunGlow: Brush
    lateinit var sunDisc: Brush
    lateinit var moonGlow: Brush
    lateinit var crescent: Path
    lateinit var moonFace: Brush

    fun update(size: Size, c: ScenePalette): SkyCache {
        val wanted = size to c
        if (wanted == key) return this
        key = wanted
        val u = size.height
        val orb = Offset(size.width - 0.42f * u, 0.27f * u)
        val gold = Color(0xFFFFC53D)
        sunGlow = Brush.radialGradient(listOf(gold.copy(alpha = 0.35f), gold.copy(alpha = 0f)), center = orb, radius = 0.34f * u)
        sunDisc = Brush.radialGradient(listOf(Color(0xFFFFE58A), gold), center = orb - Offset(0.03f * u, 0.03f * u), radius = 0.16f * u)
        val moon = Color(0xFFF4E6B0)
        moonGlow = Brush.radialGradient(listOf(moon.copy(alpha = 0.3f), moon.copy(alpha = 0f)), center = orb, radius = 0.3f * u)
        // A crescent: the disc with a bite taken out of it.
        crescent = Path.combine(
            PathOperation.Difference,
            Path().apply { addOval(Rect(orb, 0.125f * u)) },
            Path().apply { addOval(Rect(orb + Offset(0.07f * u, -0.04f * u), 0.11f * u)) }
        )
        moonFace = Brush.linearGradient(listOf(Color(0xFFFFF6CF), moon.darker(0.12f)), start = orb - Offset(0.12f * u, 0.12f * u), end = orb + Offset(0.1f * u, 0.12f * u))
        return this
    }
}

private fun DrawScope.sky(hour: Int, millis: Long, c: ScenePalette, cache: SkyCache = SkyCache()) {
    val u = size.height
    val seconds = millis / 1000f
    val orb = Offset(size.width - 0.42f * u, 0.27f * u)
    val cached = cache.update(size, c)
    if (hour in 6..17) {
        val gold = Color(0xFFFFC53D)
        drawCircle(cached.sunGlow, 0.34f * u, orb)
        rotate(seconds * 8f, pivot = orb) {
            for (i in 0 until 8) {
                val angle = i * PI.toFloat() / 4f
                val direction = Offset(cos(angle), sin(angle))
                drawLine(gold.copy(alpha = 0.8f), orb + direction * (0.17f * u), orb + direction * (0.23f * u), strokeWidth = 0.022f * u, cap = StrokeCap.Round)
            }
        }
        drawCircle(cached.sunDisc, 0.125f * u, orb)
    } else {
        val stars = listOf(0.08f to 0.2f, 0.22f to 0.42f, 0.37f to 0.14f, 0.52f to 0.34f, 0.66f to 0.18f, 0.93f to 0.5f)
        stars.forEachIndexed { i, (along, down) ->
            val twinkle = 0.45f + 0.4f * sin(seconds * 2.2f + i * 1.9f)
            val centre = Offset(along * size.width, down * u)
            val arm = (0.025f + 0.012f * (i % 2)) * u
            drawLine(c.soft.copy(alpha = twinkle), centre - Offset(arm, 0f), centre + Offset(arm, 0f), strokeWidth = 0.012f * u, cap = StrokeCap.Round)
            drawLine(c.soft.copy(alpha = twinkle), centre - Offset(0f, arm), centre + Offset(0f, arm), strokeWidth = 0.012f * u, cap = StrokeCap.Round)
        }
        drawCircle(cached.moonGlow, 0.3f * u, orb)
        drawPath(cached.crescent, cached.moonFace)
    }
    // Clouds drift across and come round again; fainter at night.
    val tint = (if (hour in 6..17) c.soft.copy(alpha = 0.2f) else c.soft.copy(alpha = 0.12f))
    val lap = size.width + 1.2f * u
    for (i in 0..1) {
        val x = ((seconds * (0.035f + i * 0.02f) * u * 4f + i * 0.55f * lap) % lap) - 0.6f * u
        val y = (0.2f + i * 0.2f) * u
        val k = (1f - i * 0.25f) * u
        drawRoundRect(tint, Offset(x, y), Size(0.5f * k, 0.11f * k), CornerRadius(0.055f * k))
        drawCircle(tint, 0.09f * k, Offset(x + 0.16f * k, y + 0.01f * k))
        drawCircle(tint, 0.12f * k, Offset(x + 0.3f * k, y - 0.01f * k))
    }
}

