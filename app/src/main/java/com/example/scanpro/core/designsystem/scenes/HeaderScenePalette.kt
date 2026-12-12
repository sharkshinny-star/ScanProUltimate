package com.example.scanpro.core.designsystem.scenes

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.floor

/** The theme's colours, and whether it is night: headlamps throw their beams only after dark. */
internal data class ScenePalette(val ink: Color, val soft: Color, val brand: Color, val paper: Color, val night: Boolean)

/** Where the road is, as a part of the strip's height. */
internal const val GROUND = 0.95f

internal val Tyre = Color(0xFF1B1C20)
internal val Steel = Color(0xFF9AA3AD)
internal val Chrome = Color(0xFFD9DEE3)
internal val DarkMetal = Color(0xFF3A3F47)
internal val Glass = Color(0xFFBFE0FF)
internal val GlassDeep = Color(0xFF6FA6DA)
internal val Lamp = Color(0xFFFFE08A)
internal val TailRed = Color(0xFFD9342B)
internal val Fur = Color(0xFF8A5A3C)
internal val FurDark = Color(0xFF5E3B26)
internal val FurLight = Color(0xFFB07A55)
internal val Face = Color(0xFFF1D0B0)
internal val Vine = Color(0xFF3F8F4A)
internal val VineDark = Color(0xFF2C6B36)
internal val ScanGreen = Color(0xFF2ECC8F)
internal val AutoYellow = Color(0xFFF7C514)
internal val AutoGreen = Color(0xFF237A3B)
private val BikeRed = Color(0xFFD63C2F)
internal val Skin = Color(0xFFC68A5E)
internal val Denim = Color(0xFF2F4A6B)

internal fun Color.lighter(by: Float) = lerp(this, Color.White, by)
internal fun Color.darker(by: Float) = lerp(this, Color.Black, by)
internal fun fract(v: Float) = v - floor(v)
