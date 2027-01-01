package com.example.scanpro.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The soft, wide shadow a white card has on the light page. On a dark page a card is told by its lighter fill alone. */
@Composable
fun Modifier.softLift(shape: Shape, height: Dp = 6.dp, colour: Color = SOFT_SHADOW): Modifier =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) this
    else shadow(height, shape, clip = false, ambientColor = colour, spotColor = colour)

private val SOFT_SHADOW = Color(0x66303A8C)
