package com.example.scanpro.core.designsystem

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.lerp
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.scanpro.R
import com.example.scanpro.model.AccentPalette
import com.example.scanpro.model.ThemeMode

/*
 * ScanPro design system.
 *
 * Colour: a Material 3 scheme with every surface-container tier filled in, so elevation is expressed
 * through tone rather than shadows, plus a small set of brand colours (the hero gradient and the mint
 * "scan line" accent) that Material has no slot for. Type: Manrope, a variable font, for everything.
 * Five colour themes ([AccentPalette]): Indigo here, the others in Palettes.kt.
 */

// ---------------------------------------------------------------------------------------------
// Brand colours (outside the Material scheme)
// ---------------------------------------------------------------------------------------------

/** Colours Material 3 has no role for: the hero gradient, the scan-line accent and paper tones. */
@Immutable
data class ScanProColors(
    /** Start and end of the brand gradient used on the hero card, the scan button and the brand mark. */
    val gradientStart: Color,
    val gradientEnd: Color,
    /** Text and icons drawn on top of the brand gradient. */
    val onGradient: Color,
    /** Muted text on top of the brand gradient. */
    val onGradientMuted: Color,
    /** The mint scan-line accent; also the "success" colour of a captured page. */
    val scanLine: Color,
    /** The colour of a sheet of paper in illustrations and thumbnails. */
    val paper: Color,
    /** Ink lines drawn on illustrated paper. */
    val ink: Color,
    /** The card of a first-visit tour (lavender) and of one that shows something new in the app (peach). */
    val guide: GuideColors = GuideLight,
    val guideNew: GuideColors = GuideNewLight
)

/** A tour card: its background from [top] to [bottom], the tile behind its icon, its text, and the ring round the lit button. */
@Immutable
data class GuideColors(val top: Color, val bottom: Color, val tile: Color, val title: Color, val body: Color, val ring: Color)

internal val GuideLight = GuideColors(
    top = Color(0xFFFFFFFF), bottom = Color(0xFFE6E9FF), tile = Color(0xFFC9D0FF),
    title = Color(0xFF1B1C2B), body = Color(0xFF3B3D52), ring = Color(0xFF8C98FF)
)
internal val GuideDark = GuideColors(
    top = Color(0xFF383D70), bottom = Color(0xFF2A2E58), tile = Color(0xFF4B529A),
    title = Color(0xFFF5F6FF), body = Color(0xFFD9DCF3), ring = Color(0xFFAAB3FF)
)
internal val GuideNewLight = GuideColors(
    top = Color(0xFFFFFFFF), bottom = Color(0xFFFFEBDD), tile = Color(0xFFFFD2B3),
    title = Color(0xFF1B1C2B), body = Color(0xFF3B3D52), ring = Color(0xFFFF9D5C)
)
internal val GuideNewDark = GuideColors(
    top = Color(0xFF573A26), bottom = Color(0xFF412A1B), tile = Color(0xFF7C4E2C),
    title = Color(0xFFFFF5EE), body = Color(0xFFF0DACB), ring = Color(0xFFFFB27D)
)

private val LightBrand = ScanProColors(
    gradientStart = Color(0xFF3346D3),
    gradientEnd = Color(0xFF6E5BE6),
    onGradient = Color(0xFFFFFFFF),
    onGradientMuted = Color(0xFFF8F8FE),
    scanLine = Color(0xFF2FD6A6),
    paper = Color(0xFFFFFFFF),
    ink = Color(0xFFB9C0FF)
)

private val DarkBrand = ScanProColors(
    gradientStart = Color(0xFF3E4FD1),
    gradientEnd = Color(0xFF7262DC),
    onGradient = Color(0xFFFFFFFF),
    onGradientMuted = Color(0xFFFFFFFF),
    scanLine = Color(0xFF3DE3B2),
    paper = Color(0xFFF3F4FA),
    ink = Color(0xFF8E97E8)
)

val LocalScanProColors = staticCompositionLocalOf { LightBrand }

/** Shortcut to the brand colours next to [MaterialTheme.colorScheme]. */
object ScanProTheme {
    val colors: ScanProColors
        @Composable @ReadOnlyComposable get() = LocalScanProColors.current
}

// ---------------------------------------------------------------------------------------------
// Material colour schemes
// ---------------------------------------------------------------------------------------------

private val ScanProLight = lightColorScheme(
    primary = Color(0xFF3346D3),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDFE2FF),
    onPrimaryContainer = Color(0xFF0A1472),
    inversePrimary = Color(0xFFB9C0FF),
    secondary = Color(0xFF0B7A68),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE3E6FF),
    onSecondaryContainer = Color(0xFF26359F),
    tertiary = Color(0xFF8F5300),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDDB8),
    onTertiaryContainer = Color(0xFF2E1800),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF4F5FA),
    onBackground = Color(0xFF171A26),
    surface = Color(0xFFF4F5FA),
    onSurface = Color(0xFF171A26),
    surfaceVariant = Color(0xFFE3E6F0),
    onSurfaceVariant = Color(0xFF4B5162),
    surfaceTint = Color(0xFF3346D3),
    inverseSurface = Color(0xFF2C2F3B),
    inverseOnSurface = Color(0xFFEEF0F7),
    outline = Color(0xFF767C8E),
    outlineVariant = Color(0xFFDEE1EB),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFD7D9E2),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFCFCFE),
    surfaceContainerHigh = Color(0xFFE9EBF7),
    surfaceContainerHighest = Color(0xFFE1E4F1)
)

private val ScanProDark = darkColorScheme(
    primary = Color(0xFFB9C0FF),
    onPrimary = Color(0xFF0E1A8C),
    primaryContainer = Color(0xFF2B3CBB),
    onPrimaryContainer = Color(0xFFDFE2FF),
    inversePrimary = Color(0xFF3346D3),
    secondary = Color(0xFF5CDDBF),
    onSecondary = Color(0xFF003730),
    secondaryContainer = Color(0xFF2F3A80),
    onSecondaryContainer = Color(0xFFDDE1FF),
    tertiary = Color(0xFFFFB95C),
    onTertiary = Color(0xFF462A00),
    tertiaryContainer = Color(0xFF653E00),
    onTertiaryContainer = Color(0xFFFFDDB8),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF111214),
    onBackground = Color(0xFFE8E9ED),
    surface = Color(0xFF111214),
    onSurface = Color(0xFFE8E9ED),
    surfaceVariant = Color(0xFF2C2D31),
    onSurfaceVariant = Color(0xFFBEC1C9),
    surfaceTint = Color(0xFFB9C0FF),
    inverseSurface = Color(0xFFE3E5EF),
    inverseOnSurface = Color(0xFF2C2F3B),
    outline = Color(0xFF8A8F9E),
    outlineVariant = Color(0xFF3A3C42),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF37393E),
    surfaceDim = Color(0xFF111214),
    surfaceContainerLowest = Color(0xFF0B0C0D),
    surfaceContainerLow = Color(0xFF1C1D20),
    surfaceContainer = Color(0xFF1E1F23),
    surfaceContainerHigh = Color(0xFF282A2E),
    surfaceContainerHighest = Color(0xFF333539)
)

// ---------------------------------------------------------------------------------------------
// Shape and type
// ---------------------------------------------------------------------------------------------

private val ScanProShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

/**
 * Manrope, one variable file covering every weight. Android 8 and newer honour the weight axis; older
 * versions get the file's default instance, which is still a clean geometric sans.
 */
private fun manrope(weight: FontWeight) = Font(
    resId = R.font.manrope,
    weight = weight,
    style = FontStyle.Normal,
    variationSettings = FontVariation.Settings(weight, FontStyle.Normal)
)

val ManropeFamily = FontFamily(
    manrope(FontWeight.Normal),
    manrope(FontWeight.Medium),
    manrope(FontWeight.SemiBold),
    manrope(FontWeight.Bold),
    manrope(FontWeight.ExtraBold)
)

private fun style(size: Int, line: Int, weight: FontWeight, tracking: Float = 0f) = TextStyle(
    fontFamily = ManropeFamily,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
    letterSpacing = tracking.sp
)

private val ScanProTypography = Typography(
    displayLarge = style(56, 62, FontWeight.ExtraBold, -1.5f),
    displayMedium = style(44, 50, FontWeight.ExtraBold, -1.2f),
    displaySmall = style(36, 42, FontWeight.ExtraBold, -0.9f),
    headlineLarge = style(32, 38, FontWeight.ExtraBold, -0.8f),
    headlineMedium = style(28, 34, FontWeight.ExtraBold, -0.6f),
    headlineSmall = style(24, 30, FontWeight.Bold, -0.4f),
    titleLarge = style(22, 28, FontWeight.Bold, -0.3f),
    titleMedium = style(16, 22, FontWeight.SemiBold, 0f),
    titleSmall = style(14, 20, FontWeight.SemiBold, 0f),
    bodyLarge = style(16, 24, FontWeight.Normal, 0f),
    bodyMedium = style(14, 20, FontWeight.Normal, 0f),
    bodySmall = style(12, 16, FontWeight.Normal, 0.1f),
    labelLarge = style(14, 20, FontWeight.SemiBold, 0.1f),
    labelMedium = style(12, 16, FontWeight.SemiBold, 0.3f),
    labelSmall = style(11, 14, FontWeight.SemiBold, 0.4f)
)

// ---------------------------------------------------------------------------------------------
// Theme
// ---------------------------------------------------------------------------------------------

/** Brand colours for a wallpaper-derived scheme: the gradient runs from its primary to its tertiary. */
private fun dynamicBrand(scheme: ColorScheme, dark: Boolean): ScanProColors {
    val base = if (dark) DarkBrand else LightBrand
    return base.copy(
        gradientStart = if (dark) scheme.primaryContainer else scheme.primary,
        gradientEnd = if (dark) scheme.tertiaryContainer else scheme.tertiary,
        onGradient = if (dark) scheme.onPrimaryContainer else scheme.onPrimary,
        onGradientMuted = (if (dark) scheme.onPrimaryContainer else scheme.onPrimary).copy(alpha = 0.78f)
    )
}

/**
 * The finish the indigo theme is drawn with (F1049), in another theme's own colour: in light, white cards on a page with a
 * breath of the colour and soft fills for fields and chosen chips; in dark, the same calm greys whatever the colour.
 */
private fun ColorScheme.finished(dark: Boolean): ColorScheme {
    if (dark) return copy(
        background = ScanProDark.background, onBackground = ScanProDark.onBackground,
        surface = ScanProDark.surface, onSurface = ScanProDark.onSurface,
        surfaceVariant = ScanProDark.surfaceVariant, onSurfaceVariant = ScanProDark.onSurfaceVariant,
        outline = ScanProDark.outline, outlineVariant = ScanProDark.outlineVariant,
        surfaceBright = ScanProDark.surfaceBright, surfaceDim = ScanProDark.surfaceDim,
        surfaceContainerLowest = ScanProDark.surfaceContainerLowest, surfaceContainerLow = ScanProDark.surfaceContainerLow,
        surfaceContainer = ScanProDark.surfaceContainer, surfaceContainerHigh = ScanProDark.surfaceContainerHigh,
        surfaceContainerHighest = ScanProDark.surfaceContainerHighest,
        onSecondaryContainer = lerp(onSecondaryContainer, Color.White, 0.45f)
    )
    fun tint(share: Float) = lerp(Color.White, surfaceTint, share)
    return lightFinish().copy(secondaryContainer = tint(0.14f), onSecondaryContainer = lerp(primary, Color.Black, 0.15f))
}

/** The light page, cards, bars and fields of [finished]; also used for wallpaper colours, which keep their own accents. */
private fun ColorScheme.lightFinish(): ColorScheme {
    fun tint(share: Float) = lerp(Color.White, surfaceTint, share)
    return copy(
        background = tint(0.052f), surface = tint(0.052f), surfaceBright = Color.White, surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color.White, surfaceContainer = tint(0.012f), surfaceContainerHigh = tint(0.095f),
        surfaceContainerHighest = tint(0.13f), outlineVariant = lerp(Color(0xFFDFE0E6), surfaceTint, 0.05f)
    )
}

// Worked out once: a new scheme object on each call would redraw every screen that reads a colour.
private val FinishedLight = AccentPalette.entries.associateWith { accentScheme(it, dark = false).let { s -> if (it == AccentPalette.INDIGO) s else s.finished(dark = false) } }
private val FinishedDark = AccentPalette.entries.associateWith { accentScheme(it, dark = true).let { s -> if (it == AccentPalette.INDIGO) s else s.finished(dark = true) } }

/** The Material scheme of a colour theme, before any wallpaper colours. */
internal fun paletteScheme(palette: AccentPalette, dark: Boolean): ColorScheme = (if (dark) FinishedDark else FinishedLight).getValue(palette)

private fun accentScheme(palette: AccentPalette, dark: Boolean): ColorScheme = when (palette) {
    AccentPalette.INDIGO -> if (dark) ScanProDark else ScanProLight
    AccentPalette.OCEAN -> if (dark) OceanDark else OceanLight
    AccentPalette.EMERALD -> if (dark) EmeraldDark else EmeraldLight
    AccentPalette.SUNSET -> if (dark) SunsetDark else SunsetLight
    AccentPalette.BERRY -> if (dark) BerryDark else BerryLight
}

/** The brand colours (gradient, scan line, paper) of a colour theme; also used to draw its swatch. */
fun paletteBrand(palette: AccentPalette, dark: Boolean): ScanProColors = when (palette) {
    AccentPalette.INDIGO -> if (dark) DarkBrand else LightBrand
    AccentPalette.OCEAN -> if (dark) OceanBrandDark else OceanBrandLight
    AccentPalette.EMERALD -> if (dark) EmeraldBrandDark else EmeraldBrandLight
    AccentPalette.SUNSET -> if (dark) SunsetBrandDark else SunsetBrandLight
    AccentPalette.BERRY -> if (dark) BerryBrandDark else BerryBrandLight
}

@Composable
fun ScanProTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    dynamicColor: Boolean = false,
    palette: AccentPalette = AccentPalette.INDIGO,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val darkSystem = isSystemInDarkTheme()
    val dark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> darkSystem
    }
    val dynamic = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colors = when {
        dynamic && dark -> dynamicDarkColorScheme(context)
        dynamic -> remember(context, LocalConfiguration.current) { dynamicLightColorScheme(context).lightFinish() }
        else -> paletteScheme(palette, dark)
    }
    val brand = (if (dynamic) dynamicBrand(colors, dark) else paletteBrand(palette, dark))
        .let { if (dark) it.copy(guide = GuideDark, guideNew = GuideNewDark) else it }
    // MaterialTheme sets no content colour, and screens drawn straight on the background (Welcome, Lock, Scan review)
    // have no Surface to set one: their text and icons without an explicit colour defaulted to black, unreadable in
    // dark mode. Surfaces, cards and buttons still set their own.
    CompositionLocalProvider(LocalScanProColors provides brand, LocalContentColor provides colors.onBackground) {
        MaterialTheme(
            colorScheme = colors,
            typography = ScanProTypography,
            shapes = ScanProShapes,
            content = content
        )
    }
}
