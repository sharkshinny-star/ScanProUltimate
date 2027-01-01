package com.example.scanpro.core.designsystem

import com.example.scanpro.core.designsystem.scenes.ProcessingDots
import com.example.scanpro.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.State
import androidx.compose.ui.platform.LocalInspectionMode
import kotlin.math.PI
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.rememberUpdatedState
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import java.util.Calendar
import kotlin.math.sin
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ProvideTextStyle

/*
 * Brand building blocks shared by the welcome, lock, home and settings screens: the mark, the wordmark,
 * the ambient "aurora" backdrop, the gradient call-to-action and a few layout helpers. Everything is drawn
 * with Compose, so it stays crisp at any size and follows the active colours.
 */

/**
 * The ScanPro mark: a sheet of paper inside scanner brackets with a mint scan line across it, on the
 * brand gradient. Mirrors the launcher icon so the app looks the same from the home screen onwards.
 */
@Composable
fun BrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    /** Draw the mark on a transparent background (for use on the gradient itself). */
    bare: Boolean = false,
    /** Home's mark: the scan line sweeps the page once per launch, and again when [documentCount] goes up. */
    sweep: Boolean = false,
    /** Documents in the library, or null while not known yet. A rise means a scan (or import) was just saved. */
    documentCount: Int? = null
) {
    val name = stringResource(R.string.brand_wordmark)
    // 1 is at rest; 0 to 1 is one sweep. Read in the draw phase, so a sweep only redraws this canvas.
    val sweepProgress = remember { Animatable(1f) }
    if (sweep && rememberMotionEnabled() && !LocalInspectionMode.current) {
        LaunchedEffect(documentCount) {
            if (BrandSweep.shouldPlay(documentCount)) {
                sweepProgress.snapTo(0f)
                sweepProgress.animateTo(1f, tween(SWEEP_MILLIS, easing = LinearEasing))
            }
        }
    }
    Canvas(
        modifier
            .size(size)
            .semantics { contentDescription = name }
    ) {
        val s = this.size.minDimension
        val line = sweepProgress.value
        // The scan line shows only while sweeping; at rest the icon is the plain artwork.
        // Rounded like a launcher tile (the artwork itself is a full square).
        val tile = Path().apply { addRoundRect(RoundRect(0f, 0f, s, s, CornerRadius(s * 0.24f))) }
        clipPath(tile) {
            drawBrandIcon(s, background = !bare, scanLine = if (line < 1f) brandSweepY(line) else null, scanAlpha = sin(line * PI.toFloat()).coerceIn(0f, 1f))
        }
    }
}

private const val SWEEP_MILLIS = 1100

/**
 * When Home's mark sweeps: the first time it is shown after the app starts, then each time the library's document
 * count goes up (kept for the whole process, so coming back to Home from the camera still sees the rise).
 */
internal object BrandSweep {
    private var launched = false
    private var lastCount = -1

    fun shouldPlay(count: Int?): Boolean {
        val rose = count != null && lastCount >= 0 && count > lastCount
        if (count != null) lastCount = count
        if (!launched) {
            launched = true
            return true
        }
        return rose
    }

    /** For tests. */
    internal fun reset() {
        launched = false
        lastCount = -1
    }
}

/**
 * Where the scan line is (in the glyph's 108-unit square) [t] of the way through a sweep: down the page from the top
 * to the bottom, then back up to rest in the middle. 1 and above is at rest.
 */
internal fun scanLineY(t: Float): Float {
    if (t >= 1f) return SCAN_REST_Y
    fun ease(x: Float) = x * x * (3f - 2f * x)
    return if (t < SWEEP_DOWN) {
        SCAN_TOP_Y + (SCAN_BOTTOM_Y - SCAN_TOP_Y) * ease((t / SWEEP_DOWN).coerceIn(0f, 1f))
    } else {
        SCAN_BOTTOM_Y + (SCAN_REST_Y - SCAN_BOTTOM_Y) * ease(((t - SWEEP_DOWN) / (1f - SWEEP_DOWN)).coerceIn(0f, 1f))
    }
}

private const val SCAN_REST_Y = 55.5f
private const val SCAN_TOP_Y = 28f
private const val SCAN_BOTTOM_Y = 80f
private const val SWEEP_DOWN = 0.65f

/** The paper-and-brackets glyph on its own, sized to a square of [s] px. Shared by the mark and illustrations. */
internal fun DrawScope.drawScanGlyph(s: Float, paper: Color, ink: Color, line: Color, bracket: Color, sweep: Float = 1f) {
    val u = s / 108f
    // Sheet with a folded corner.
    val sheet = Path().apply {
        moveTo(36f * u, 26f * u)
        lineTo(62f * u, 26f * u)
        lineTo(74f * u, 38f * u)
        lineTo(74f * u, 78f * u)
        arcTo(androidx.compose.ui.geometry.Rect(64f * u, 72f * u, 74f * u, 82f * u), 0f, 90f, false)
        lineTo(39f * u, 82f * u)
        arcTo(androidx.compose.ui.geometry.Rect(34f * u, 72f * u, 44f * u, 82f * u), 90f, 90f, false)
        lineTo(34f * u, 31f * u)
        arcTo(androidx.compose.ui.geometry.Rect(34f * u, 26f * u, 44f * u, 36f * u), 180f, 90f, false)
        close()
    }
    drawPath(sheet, paper)
    val fold = Path().apply {
        moveTo(62f * u, 26f * u)
        lineTo(62f * u, 38f * u)
        lineTo(74f * u, 38f * u)
        close()
    }
    drawPath(fold, ink.copy(alpha = ink.alpha * 0.6f))
    // Text lines.
    val lineStroke = Stroke(width = 4f * u, cap = StrokeCap.Round)
    drawLine(ink, Offset(43f * u, 46f * u), Offset(58f * u, 46f * u), lineStroke.width, StrokeCap.Round)
    drawLine(ink, Offset(43f * u, 65f * u), Offset(63f * u, 65f * u), lineStroke.width, StrokeCap.Round)
    // Scan line, running past the sheet on both sides; during a sweep it moves, with a soft glow on the part just read.
    val y = scanLineY(sweep)
    if (sweep < 1f) {
        val glow = sin(sweep * PI.toFloat()) * 0.45f
        val down = sweep < SWEEP_DOWN
        val from = if (down) y - 14f else y
        val to = if (down) y else y + 14f
        drawRect(
            Brush.verticalGradient(
                if (down) listOf(Color.Transparent, line.copy(alpha = glow)) else listOf(line.copy(alpha = glow), Color.Transparent),
                startY = from * u, endY = to * u
            ),
            topLeft = Offset(30f * u, from * u),
            size = androidx.compose.ui.geometry.Size(48f * u, (to - from) * u)
        )
    }
    drawLine(line, Offset(24f * u, y * u), Offset(84f * u, y * u), 5f * u, StrokeCap.Round)
    // Brackets.
    val bw = 4.5f * u
    fun bracket(x: Float, y: Float, dx: Float, dy: Float) {
        val p = Path().apply {
            moveTo((x + dx * 12f) * u, y * u)
            lineTo((x + dx * 4f) * u, y * u)
            quadraticTo(x * u, y * u, x * u, (y + dy * 4f) * u)
            lineTo(x * u, (y + dy * 12f) * u)
        }
        drawPath(p, bracket, style = Stroke(bw, cap = StrokeCap.Round))
    }
    bracket(20f, 20f, 1f, 1f)
    bracket(88f, 20f, -1f, 1f)
    bracket(20f, 88f, 1f, -1f)
    bracket(88f, 88f, -1f, -1f)
}

/**
 * The app name set in the brand weight, on one line. Beside the mark and the bar's buttons on a small phone, or with a
 * large system font size, there is little room, so the size shrinks to fit (a large font size is capped first) instead
 * of the name being clipped.
 */
@Composable
fun BrandWordmark(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    val factor = minOf(1f, 1.3f / LocalDensity.current.fontScale)
    Text(
        stringResource(R.string.brand_wordmark),
        modifier = modifier,
        style = MaterialTheme.typography.titleLarge.copy(lineHeight = 24.sp * factor),
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.6).sp,
        color = color,
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = 12.sp * factor, maxFontSize = 18.sp * factor)
    )
}

/** Time-based greeting string resource (Good morning / afternoon / evening). */
@StringRes
fun greetingRes(hour: Int): Int =
    when (hour) {
        // F140: everything outside 4-16 used to be evening, so Home said "Good evening" at 2 am.
        in 5..11 -> R.string.greeting_morning
        in 12..16 -> R.string.greeting_afternoon
        in 17..23 -> R.string.greeting_evening
        else -> R.string.greeting_night
    }

@StringRes
fun greetingRes(): Int = greetingRes(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))

/** Mark and wordmark side by side, with an optional uppercase wishing message/subtitle underneath. */
@Composable
fun BrandLockup(
    modifier: Modifier = Modifier,
    markSize: Dp = 28.dp,
    color: Color = MaterialTheme.colorScheme.onSurface,
    subtitle: String? = null,
    /** Home: the mark's scan line sweeps (see [BrandMark]). */
    sweep: Boolean = false,
    documentCount: Int? = null
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.Center) {
        // The app's name is the heading of Home (R132): with no recent documents there is no other one.
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) { heading() }) {
            BrandMark(size = markSize, sweep = sweep, documentCount = documentCount)
            Spacer(Modifier.width(4.dp))
            BrandWordmark(color = color)
        }
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

/** Whether the system animator scale is above 0 (animations on); true when it cannot be read. */
fun readMotionEnabled(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
}.getOrDefault(true)

/**
 * Whether animations are on, provided once at the root (MainActivity) by [rememberLiveMotionEnabled] so every
 * reader follows a change in the system settings while the app is open. Null where nothing provides it.
 */
val LocalMotionEnabled = compositionLocalOf<Boolean?> { null }

/**
 * Reads the animator scale and keeps it current: a settings observer updates it when the person turns
 * animations off or on while the app is open, instead of the first value being kept until the app restarts.
 */
@Composable
fun rememberLiveMotionEnabled(): Boolean {
    val context = LocalContext.current
    val enabled = remember(context) { mutableStateOf(readMotionEnabled(context)) }
    DisposableEffect(context) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                enabled.value = readMotionEnabled(context)
            }
        }
        val registered = runCatching {
            resolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer
            )
        }.isSuccess
        // Catch a change made while the observer was not registered (for example while the screen was rebuilt).
        enabled.value = readMotionEnabled(context)
        onDispose { if (registered) resolver.unregisterContentObserver(observer) }
    }
    return enabled.value
}

/**
 * False when the person has turned animations off in developer or accessibility settings (animator
 * scale 0), so decorative loops can stay still instead of fighting that choice and burning battery.
 * Follows [LocalMotionEnabled] (kept current at the root); a one-off read only where nothing provides it.
 */
@Composable
fun rememberMotionEnabled(): Boolean {
    val provided = LocalMotionEnabled.current
    val context = LocalContext.current
    val fallback = remember(context) { readMotionEnabled(context) }
    return provided ?: fallback
}

/**
 * The ambient backdrop behind the welcome and lock screens: the theme background with two soft colour
 * fields that drift slowly. Drawn behind the system bars so the colour runs edge to edge.
 */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier, animated: Boolean = rememberMotionEnabled(), content: @Composable () -> Unit = {}) {
    val brand = ScanProTheme.colors
    val background = MaterialTheme.colorScheme.background
    val dark = MaterialTheme.colorScheme.onBackground.luminanceApprox() > 0.5f
    val strength = if (dark) 0.34f else 0.22f
    // No infinite transition at all while motion is off (system animator scale 0 or the app's reduced-motion setting):
    // it would otherwise keep requesting a frame every vsync for a backdrop that does not move.
    // Not read here (no `by`): read while drawing, so the drift redraws the backdrop without recomposing it and its content
    // sixty times a second.
    val animatedDrift: State<Float> = if (animated) {
        rememberInfiniteTransition(label = "aurora").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Reverse),
            label = "drift"
        )
    } else {
        remember { mutableFloatStateOf(0.5f) }
    }
    Box(
        modifier
            .fillMaxSize()
            .background(background)
            .drawWithCache {
                val w = size.width
                val h = size.height
                onDrawBehind {
                    val d = animatedDrift.value
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(brand.gradientEnd.copy(alpha = strength), Color.Transparent),
                            center = Offset(w * (0.15f + 0.2f * d), h * (0.08f + 0.06f * d)),
                            radius = w * 0.75f
                        ),
                        radius = w * 0.75f,
                        center = Offset(w * (0.15f + 0.2f * d), h * (0.08f + 0.06f * d))
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(brand.scanLine.copy(alpha = strength * 0.65f), Color.Transparent),
                            center = Offset(w * (0.95f - 0.15f * d), h * (0.42f + 0.08f * d)),
                            radius = w * 0.6f
                        ),
                        radius = w * 0.6f,
                        center = Offset(w * (0.95f - 0.15f * d), h * (0.42f + 0.08f * d))
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(brand.gradientStart.copy(alpha = strength * 0.8f), Color.Transparent),
                            center = Offset(w * (0.3f + 0.1f * d), h * 0.95f),
                            radius = w * 0.7f
                        ),
                        radius = w * 0.7f,
                        center = Offset(w * (0.3f + 0.1f * d), h * 0.95f)
                    )
                }
            }
    ) { content() }
}

private fun Color.luminanceApprox(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

/** A pill at one line of text; a label that wraps makes the button taller and the ends stay this round. */
val MainButtonShape = RoundedCornerShape(28.dp)

/**
 * The one main button (F788): a flat pill in the theme's colour, the same on every screen, so the next step is always easy
 * to find. [danger] is for a step that removes something. At least 52 dp tall; a label that wraps at large text makes it
 * taller instead of being clipped (R230). The brand gradient is kept for scanning: the round Scan button and Home's card.
 */
@Composable
fun MainButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = MainButtonShape,
        contentPadding = contentPadding,
        colors = if (danger) ButtonDefaults.buttonColors(containerColor = scheme.error, contentColor = scheme.onError) else ButtonDefaults.buttonColors(),
        modifier = modifier.heightIn(min = 52.dp)
    ) {
        ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)) { content() }
    }
}

/** [MainButton] with a label and, before it, an icon. */
@Composable
fun MainButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    danger: Boolean = false
) {
    MainButton(onClick = onClick, modifier = modifier, enabled = enabled, danger = danger) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text)
    }
}

/** A section title with an optional trailing action, used above lists and grids. */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (actionLabel != null && onAction != null) {
            // At most 160 dp wide: a long action word ("அனைத்தையும் பார்") at a large text size once took the whole
            // row and left the title one letter wide.
            TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.widthIn(max = 160.dp)) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Small uppercase label used above groups (settings sections, home eyebrow). */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    Text(
        text.uppercase(),
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall,
        letterSpacing = 1.2.sp,
        color = color,
        fontWeight = FontWeight.Bold
    )
}

/**
 * A tone for icon tiles. Each has a container and a foreground that read in both light and dark, so a
 * grid of shortcuts can give every action its own hue without any of them clashing with the theme.
 */
@Immutable
class TileTone(val lightContainer: Color, val lightContent: Color, val darkContainer: Color, val darkContent: Color) {
    @Composable
    fun container(): Color = if (isDarkTheme()) darkContainer else lightContainer

    @Composable
    fun content(): Color = if (isDarkTheme()) darkContent else lightContent

    companion object {
        val Indigo = TileTone(Color(0xFFE1E4FF), Color(0xFF2F40C8), Color(0xFF2B3474), Color(0xFFC3C9FF))
        val Teal = TileTone(Color(0xFFCCF3E8), Color(0xFF066B5B), Color(0xFF14463F), Color(0xFF7CE8CD))
        val Amber = TileTone(Color(0xFFFFE6BF), Color(0xFF8A4F00), Color(0xFF4E3410), Color(0xFFFFC978))
        val Rose = TileTone(Color(0xFFFFDCE3), Color(0xFFA8233F), Color(0xFF55202B), Color(0xFFFFADBE))
        val Violet = TileTone(Color(0xFFEBDDFF), Color(0xFF6A3BC9), Color(0xFF3B2A63), Color(0xFFD4BBFF))
        val Sky = TileTone(Color(0xFFD5ECFF), Color(0xFF0B5A9C), Color(0xFF173A56), Color(0xFF9CD1FF))
        val Coral = TileTone(Color(0xFFFFE1D6), Color(0xFFB03A1A), Color(0xFF552619), Color(0xFFFFB59D))
        val Slate = TileTone(Color(0xFFE4E7EF), Color(0xFF3A4255), Color(0xFF353A47), Color(0xFFC8CDDA))
    }
}

@Composable
fun isDarkTheme(): Boolean = MaterialTheme.colorScheme.background.luminanceApprox() < 0.5f

/**
 * D6: the one amber of the favourite star, wherever it is shown (the Document screen's top bar, the list row and the
 * grid badge), so a favourite looks the same everywhere and in every colour theme. These are the default theme's own
 * ambers, the ones its list stars already used, so that theme's Home is unchanged; the Document screen's star used a
 * third amber (0xFFC47A00) in both light and dark. Both stay at least 3:1 on every card colour, a selected one included.
 */
object FavouriteStar {
    val Light = Color(0xFF8F5300)
    val Dark = Color(0xFFFFB95C)

    fun colour(dark: Boolean): Color = if (dark) Dark else Light
}

/** [FavouriteStar]'s amber for the current theme. */
@Composable
fun favouriteStarColour(): Color = FavouriteStar.colour(isDarkTheme())

/** A rounded square holding an icon on a toned background; the building block of tiles and settings rows. */
@Composable
fun IconTile(
    icon: ImageVector,
    tone: TileTone,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    corner: Dp = 14.dp,
    iconSize: Dp = 22.dp
) {
    Surface(shape = RoundedCornerShape(corner), color = tone.container(), modifier = modifier.size(size)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tone.content(), modifier = Modifier.size(iconSize))
        }
    }
}

/** A hairline between grouped rows that stops short of the leading icon column. */
@Composable
fun InsetDivider(startIndent: Dp = 68.dp) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = startIndent)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    )
}

/**
 * Chrome for the full-screen editors that sit on a dark canvas whatever the app theme (crop, markup,
 * scanner, review): the backdrop behind the page, the control panel below it, and a translucent "glass"
 * for buttons floating over the image.
 */
object DarkChrome {
    val backdrop = Color(0xFF0B0D14)
    val panel = Color(0xFF14161F)
    val glass = Color(0xFF0F1118).copy(alpha = 0.72f)
    val text = Color.White
    val mutedText = Color.White.copy(alpha = 0.7f)
    val disabledText = Color.White.copy(alpha = 0.35f)
    /** The amber used for "on" states of tools such as curve mode. */
    val highlight = Color(0xFFFFB95C)
    /** The fill of a delete button on the dark screens; white text on it reads at 5.6:1. */
    val danger = Color(0xFFC62828)
}

/**
 * One icon-over-label action in a dark editor toolbar. [highlighted] is the on or off state of a tool that switches, which a screen
 * reader reads out; null marks a plain action without a state.
 */
@Composable
fun DarkToolAction(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    highlighted: Boolean? = null,
    onClick: () -> Unit
) {
    val state = highlighted?.let { stringResource(if (it) R.string.common_on else R.string.common_off) }
    val tint = when {
        !enabled -> DarkChrome.disabledText
        highlighted == true -> DarkChrome.highlight
        else -> DarkChrome.text
    }
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (highlighted == true) DarkChrome.highlight.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (state != null) stateDescription = state }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, color = tint, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/**
 * The confirming button in a dark editor's bar: [MainButton]'s colour and shape, 44 dp tall to fit the bar.
 * The label's growth is capped, so its whole line fits at the largest text sizes.
 */
@Composable
fun AccentButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, loading: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 44.dp),
        shape = MainButtonShape,
        colors = ButtonDefaults.buttonColors(
            // The theme's own disabled colours are made for a light screen.
            disabledContainerColor = Color.White.copy(alpha = 0.14f),
            disabledContentColor = DarkChrome.disabledText
        )
    ) {
        if (loading) {
            ProcessingDots(scheme.onPrimary)
        } else {
            Text(text, style = MaterialTheme.typography.labelLarge.cappedFontScale(), fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/** A text button that reads on the dark editor chrome. */
@Composable
fun DarkTextButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    TextButton(onClick = onClick, enabled = enabled, colors = ButtonDefaults.textButtonColors(contentColor = DarkChrome.text, disabledContentColor = DarkChrome.disabledText)) {
        Text(text)
    }
}

/** An outlined button that reads on the dark editor chrome. */
@Composable
fun DarkOutlinedButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = DarkChrome.text, disabledContentColor = DarkChrome.disabledText),
        border = BorderStroke(1.dp, Color.White.copy(alpha = if (enabled) 0.35f else 0.15f))
    ) { Text(text) }
}

/** Round glass button for icons floating over an image, such as back or close. */
@Composable
fun GlassIconButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(shape = CircleShape, color = DarkChrome.glass, modifier = modifier) {
        IconButton(onClick = onClick) { Icon(icon, contentDescription = contentDescription, tint = DarkChrome.text) }
    }
}
