package com.example.scanpro.core.designsystem.scenes

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The soft shadow a vehicle throws on the road. */
private fun DrawScope.shadow(left: Float, width: Float) {
    val u = size.height
    drawOval(Color.Black.copy(alpha = 0.16f), Offset(left, (GROUND - 0.025f) * u), Size(width, 0.06f * u))
}

/** The light a headlamp throws ahead of a vehicle facing right. */
private fun DrawScope.beam(from: Offset, reach: Float, spread: Float) {
    drawPath(
        Path().apply {
            moveTo(from.x, from.y)
            lineTo(from.x + reach, from.y - spread * 0.35f)
            lineTo(from.x + reach, from.y + spread)
            close()
        },
        Brush.horizontalGradient(listOf(Lamp.copy(alpha = 0.45f), Lamp.copy(alpha = 0f)), startX = from.x, endX = from.x + reach)
    )
}

/** A tyre on an alloy rim; the spokes turn as far as the vehicle has travelled. */
private fun DrawScope.wheel(centre: Offset, radius: Float, travelled: Float, spokes: Int = 5) {
    drawCircle(Tyre, radius, centre)
    drawCircle(Color.White.copy(alpha = 0.10f), radius * 0.9f, centre, style = Stroke(width = radius * 0.06f))
    val rim = radius * 0.66f
    drawCircle(Brush.radialGradient(listOf(Chrome, Steel), center = centre - Offset(rim * 0.3f, rim * 0.3f), radius = rim * 1.6f), rim, centre)
    val turn = travelled / radius
    for (i in 0 until spokes) {
        val angle = turn + i * (2f * PI.toFloat() / spokes)
        drawLine(DarkMetal, centre, centre + Offset(cos(angle), sin(angle)) * (rim * 0.92f), strokeWidth = radius * 0.13f, cap = StrokeCap.Round)
    }
    drawCircle(DarkMetal, radius * 0.2f, centre)
    drawCircle(Chrome, radius * 0.09f, centre)
}

/** Grey smoke rolling back from [from]: puffs that grow, rise and fade as they age. */
private fun DrawScope.smoke(from: Offset, p: Float, reach: Float, puffs: Int = 6, strength: Float = 0.4f) {
    val u = size.height
    for (i in 0 until puffs) {
        val age = (p * 14f + i / puffs.toFloat()) % 1f
        drawCircle(
            Color(0xFF9AA0A8).copy(alpha = (1f - age) * strength),
            (0.035f + age * 0.1f) * u,
            from + Offset(-age * reach, -age * 0.2f * u - sin(i * 2.1f) * 0.03f * u)
        )
    }
}

/** A low red racing car at full speed, facing right: tyre marks on the road behind it and smoke off the rear wheel. */
internal fun DrawScope.raceCar(x: Float, p: Float, c: ScenePalette) {
    val u = size.height
    val length = 1.4f * u
    val ground = GROUND * u
    val bounce = sin(p * 60f) * 0.004f * u
    fun at(along: Float, up: Float) = Offset(x + along * length, ground - up * u + bounce)
    val r = 0.1f * u
    val rearAxle = Offset(x + 0.2f * length, ground - r)
    val frontAxle = Offset(x + 0.8f * length, ground - r)
    // Two dark tyre marks, fading the further back they were laid.
    val marks = Brush.horizontalGradient(listOf(Color.Transparent, Tyre.copy(alpha = 0.55f)), startX = rearAxle.x - 1.6f * u, endX = rearAxle.x)
    drawLine(marks, Offset(rearAxle.x - 1.6f * u, ground - 0.012f * u), Offset(rearAxle.x, ground - 0.012f * u), strokeWidth = 0.022f * u)
    drawLine(marks, Offset(rearAxle.x - 1.45f * u, ground + 0.018f * u), Offset(rearAxle.x, ground + 0.018f * u), strokeWidth = 0.018f * u)
    smoke(Offset(rearAxle.x - r, ground - 0.05f * u), p, reach = 0.75f * u)
    // Streaks of air over the roof.
    for (i in 0..2) {
        val y = ground - (0.3f + i * 0.09f) * u
        val start = x - (0.25f + ((p * 9f + i * 0.37f) % 1f) * 0.5f) * u
        drawLine(c.soft.copy(alpha = 0.35f), Offset(start, y), Offset(start + 0.22f * u, y), strokeWidth = 0.012f * u, cap = StrokeCap.Round)
    }
    shadow(x - 0.02f * length, 1.04f * length)

    val red = Color(0xFFD9161B)
    // Rear wing on two struts.
    drawLine(DarkMetal, at(0.04f, 0.26f), at(0.03f, 0.38f), strokeWidth = 0.02f * u)
    drawLine(DarkMetal, at(0.1f, 0.27f), at(0.09f, 0.38f), strokeWidth = 0.02f * u)
    drawRoundRect(Tyre, at(-0.02f, 0.41f), Size(0.17f * length, 0.035f * u), CornerRadius(0.015f * u))
    val shell = Path().apply {
        fun to(o: Offset) = lineTo(o.x, o.y)
        moveTo(at(0.01f, 0.1f).x, at(0.01f, 0.1f).y)
        to(at(0f, 0.22f))
        quadraticTo(at(0f, 0.28f).x, at(0f, 0.28f).y, at(0.08f, 0.28f).x, at(0.08f, 0.28f).y)
        cubicTo(at(0.24f, 0.3f).x, at(0.24f, 0.3f).y, at(0.3f, 0.41f).x, at(0.3f, 0.41f).y, at(0.42f, 0.41f).x, at(0.42f, 0.41f).y)
        cubicTo(at(0.54f, 0.41f).x, at(0.54f, 0.41f).y, at(0.58f, 0.33f).x, at(0.58f, 0.33f).y, at(0.66f, 0.29f).x, at(0.66f, 0.29f).y)
        cubicTo(at(0.82f, 0.25f).x, at(0.82f, 0.25f).y, at(0.95f, 0.2f).x, at(0.95f, 0.2f).y, at(1f, 0.14f).x, at(1f, 0.14f).y)
        to(at(1f, 0.1f))
        close()
    }
    drawPath(shell, Brush.verticalGradient(listOf(red.lighter(0.35f), red, red.darker(0.4f)), startY = at(0f, 0.41f).y, endY = at(0f, 0.1f).y))
    // Dark tinted cockpit glass with a streak of sky on it.
    val canopy = Path().apply {
        moveTo(at(0.3f, 0.3f).x, at(0.3f, 0.3f).y)
        cubicTo(at(0.33f, 0.37f).x, at(0.33f, 0.37f).y, at(0.37f, 0.385f).x, at(0.37f, 0.385f).y, at(0.43f, 0.385f).x, at(0.43f, 0.385f).y)
        cubicTo(at(0.52f, 0.385f).x, at(0.52f, 0.385f).y, at(0.56f, 0.33f).x, at(0.56f, 0.33f).y, at(0.62f, 0.295f).x, at(0.62f, 0.295f).y)
        close()
    }
    drawPath(canopy, Brush.verticalGradient(listOf(Color(0xFF5B6B80), Color(0xFF151A22)), startY = at(0f, 0.385f).y, endY = at(0f, 0.29f).y))
    drawLine(Color.White.copy(alpha = 0.6f), at(0.36f, 0.36f), at(0.44f, 0.37f), strokeWidth = 0.01f * u, cap = StrokeCap.Round)
    drawLine(red.darker(0.3f), at(0.455f, 0.385f), at(0.47f, 0.3f), strokeWidth = 0.012f * u)
    // The light along the shoulder, a side intake ahead of the rear wheel, a door line and a white sill stripe.
    drawLine(Color.White.copy(alpha = 0.45f), at(0.1f, 0.265f), at(0.9f, 0.2f), strokeWidth = 0.01f * u, cap = StrokeCap.Round)
    drawPath(
        Path().apply {
            moveTo(at(0.29f, 0.24f).x, at(0.29f, 0.24f).y); lineTo(at(0.4f, 0.22f).x, at(0.4f, 0.22f).y)
            lineTo(at(0.34f, 0.15f).x, at(0.34f, 0.15f).y); lineTo(at(0.29f, 0.15f).x, at(0.29f, 0.15f).y); close()
        },
        Tyre.copy(alpha = 0.85f)
    )
    drawLine(red.darker(0.45f), at(0.47f, 0.28f), at(0.5f, 0.13f), strokeWidth = 0.008f * u)
    drawLine(Color.White.copy(alpha = 0.9f), at(0.3f, 0.125f), at(0.7f, 0.125f), strokeWidth = 0.014f * u)
    drawRect(Tyre, at(0.01f, 0.115f), Size(0.985f * length, 0.02f * u))
    // Lamps: a thin headlamp swept back along the wing, round tail lamps.
    drawPath(
        Path().apply {
            moveTo(at(0.9f, 0.2f).x, at(0.9f, 0.2f).y); lineTo(at(0.975f, 0.165f).x, at(0.975f, 0.165f).y)
            lineTo(at(0.93f, 0.17f).x, at(0.93f, 0.17f).y); close()
        },
        Lamp
    )
    drawCircle(TailRed.lighter(0.2f), 0.022f * u, at(0.015f, 0.22f))
    drawCircle(Lamp, 0.014f * u, at(0.74f, 0.22f))
    drawCircle(Tyre.copy(alpha = 0.9f), r * 1.2f, rearAxle + Offset(0f, bounce))
    drawCircle(Tyre.copy(alpha = 0.9f), r * 1.2f, frontAxle + Offset(0f, bounce))
    wheel(rearAxle, r, x * 3f)
    wheel(frontAxle, r, x * 3f)
}

/** A classic roadster motorcycle (Royal Enfield Bullet 350) and its rider, facing right. */
internal fun DrawScope.bike(x: Float, p: Float, c: ScenePalette) {
    val u = size.height
    val ground = GROUND * u
    val r = 0.125f * u
    val bounce = sin(p * 52f) * 0.007f * u
    fun at(along: Float, up: Float) = Offset(x + (along + 0.18f) * u, ground - up * u + bounce)
    val rear = Offset(at(0.14f, 0f).x, ground - r)
    val front = Offset(at(0.8f, 0f).x, ground - r)
    shadow(rear.x - r, front.x - rear.x + 2 * r)
    if (c.night) beam(at(0.78f, 0.47f), 0.50f * u, 0.24f * u)

    // Classic long chrome swept-back exhaust pipe with thumping smoke rings
    drawLine(Brush.horizontalGradient(listOf(Chrome, Steel, Chrome)), at(0.00f, 0.18f), at(0.44f, 0.13f), strokeWidth = 0.045f * u, cap = StrokeCap.Round)
    for (i in 0..2) {
        val sAge = fract(p * 24f + i * 0.33f)
        val sx = at(0.00f, 0.18f).x - sAge * 0.22f * u
        val sy = at(0.00f, 0.18f).y - sAge * 0.08f * u
        drawCircle(Steel.copy(alpha = (1f - sAge) * 0.35f), (0.015f + sAge * 0.03f) * u, Offset(sx, sy))
    }

    // Heavy tubular cradle frame
    drawLine(DarkMetal, Offset(rear.x, rear.y + bounce), at(0.42f, 0.16f), strokeWidth = 0.035f * u, cap = StrokeCap.Round)
    drawLine(DarkMetal, at(0.36f, 0.36f), at(0.42f, 0.14f), strokeWidth = 0.03f * u, cap = StrokeCap.Round)
    drawLine(DarkMetal, at(0.62f, 0.4f), at(0.52f, 0.14f), strokeWidth = 0.03f * u, cap = StrokeCap.Round)

    // Engine: air-cooled cylinder head with horizontal cooling fins and pushrod tube
    drawRoundRect(Brush.verticalGradient(listOf(Steel, DarkMetal)), at(0.38f, 0.3f), Size(0.17f * u, 0.2f * u), CornerRadius(0.03f * u))
    for (i in 0..4) drawLine(Tyre.copy(alpha = 0.6f), at(0.39f, 0.28f - i * 0.03f), at(0.54f, 0.28f - i * 0.03f), strokeWidth = 0.009f * u)
    drawLine(Chrome, at(0.48f, 0.29f), at(0.44f, 0.15f), strokeWidth = 0.016f * u, cap = StrokeCap.Round)
    drawCircle(Chrome, 0.035f * u, at(0.46f, 0.17f))

    // Telescopic front fork and retro handlebar
    drawLine(Chrome, Offset(front.x, front.y + bounce), at(0.69f, 0.5f), strokeWidth = 0.035f * u, cap = StrokeCap.Round)
    drawLine(DarkMetal, at(0.66f, 0.54f), at(0.72f, 0.55f), strokeWidth = 0.03f * u, cap = StrokeCap.Round)
    // Round chrome bullet headlamp with cowl
    drawCircle(Chrome, 0.045f * u, at(0.75f, 0.46f))
    drawCircle(Brush.radialGradient(listOf(Color.White, Lamp), center = at(0.76f, 0.47f), radius = 0.05f * u), 0.038f * u, at(0.75f, 0.46f))

    // Vintage mudguards with pinstripes
    val bikeColor = Color(0xFF1B3B2B)
    drawArc(bikeColor, 200f, 110f, false, Offset(front.x - r * 1.18f, front.y - r * 1.18f + bounce), Size(r * 2.36f, r * 2.36f), style = Stroke(0.032f * u, cap = StrokeCap.Round))
    drawArc(Color(0xFFE5AD43), 200f, 110f, false, Offset(front.x - r * 1.18f, front.y - r * 1.18f + bounce), Size(r * 2.36f, r * 2.36f), style = Stroke(0.008f * u, cap = StrokeCap.Round))
    drawArc(bikeColor, 215f, 100f, false, Offset(rear.x - r * 1.18f, rear.y - r * 1.18f + bounce), Size(r * 2.36f, r * 2.36f), style = Stroke(0.032f * u, cap = StrokeCap.Round))

    // Iconic teardrop fuel tank with dual gold pinstripes and chrome emblem badge
    val tank = Path().apply {
        moveTo(at(0.36f, 0.36f).x, at(0.36f, 0.36f).y)
        cubicTo(at(0.38f, 0.52f).x, at(0.38f, 0.52f).y, at(0.6f, 0.53f).x, at(0.6f, 0.53f).y, at(0.66f, 0.42f).x, at(0.66f, 0.42f).y)
        quadraticTo(at(0.6f, 0.34f).x, at(0.6f, 0.34f).y, at(0.36f, 0.36f).x, at(0.36f, 0.36f).y)
        close()
    }
    drawPath(tank, Brush.verticalGradient(listOf(bikeColor.lighter(0.3f), bikeColor, bikeColor.darker(0.35f)), startY = at(0f, 0.53f).y, endY = at(0f, 0.34f).y))
    drawLine(Color(0xFFE5AD43), at(0.42f, 0.46f), at(0.58f, 0.47f), strokeWidth = 0.012f * u, cap = StrokeCap.Round)
    drawCircle(Chrome, 0.016f * u, at(0.50f, 0.44f))

    // Contoured spring-saddle and tail lamp
    drawRoundRect(Tyre, at(0.12f, 0.42f), Size(0.26f * u, 0.065f * u), CornerRadius(0.03f * u))
    drawRoundRect(TailRed, at(0.08f, 0.4f), Size(0.032f * u, 0.032f * u), CornerRadius(0.01f * u))
    wheel(rear, r, x, spokes = 12)
    wheel(front, r, x, spokes = 12)

    // Rider: leather jacket, gloves, aerodynamic retro helmet, and fluttering red scarf!
    val hip = at(0.26f, 0.46f)
    val knee = at(0.46f, 0.36f)
    val foot = at(0.4f, 0.12f)
    drawLine(Denim, hip, knee, strokeWidth = 0.085f * u, cap = StrokeCap.Round)
    drawLine(Denim, knee, foot, strokeWidth = 0.07f * u, cap = StrokeCap.Round)
    drawRoundRect(Tyre, foot - Offset(0.03f * u, 0.02f * u), Size(0.11f * u, 0.05f * u), CornerRadius(0.02f * u))
    val shoulder = at(0.42f, 0.68f)
    val jacket = Color(0xFF3E2723)
    drawLine(Brush.linearGradient(listOf(jacket.darker(0.25f), jacket.lighter(0.15f)), start = hip, end = shoulder), hip + Offset(0.01f * u, -0.03f * u), shoulder, strokeWidth = 0.13f * u, cap = StrokeCap.Round)
    val elbow = at(0.56f, 0.57f)
    val hand = at(0.67f, 0.55f)
    drawLine(jacket.darker(0.12f), shoulder + Offset(0.02f * u, 0.03f * u), elbow, strokeWidth = 0.06f * u, cap = StrokeCap.Round)
    drawLine(jacket.darker(0.12f), elbow, hand, strokeWidth = 0.055f * u, cap = StrokeCap.Round)
    drawCircle(Tyre, 0.03f * u, hand)

    // Red scarf fluttering behind rider in the slipstream
    val scarfWave = sin(p * 45f) * 0.025f * u
    val neck = shoulder + Offset(0.01f * u, 0.05f * u)
    drawPath(
        Path().apply {
            moveTo(neck.x, neck.y)
            quadraticTo(neck.x - 0.12f * u, neck.y - 0.04f * u + scarfWave, neck.x - 0.24f * u, neck.y + 0.02f * u - scarfWave)
        },
        Color(0xFFD32F2F), style = Stroke(0.032f * u, cap = StrokeCap.Round)
    )

    // Retro open-face helmet with aviator goggles
    val helmet = at(0.47f, 0.8f)
    drawCircle(Brush.radialGradient(listOf(Color(0xFF5A6070), Tyre), center = helmet - Offset(0.03f * u, 0.03f * u), radius = 0.12f * u), 0.088f * u, helmet)
    drawArc(Brush.linearGradient(listOf(Glass, GlassDeep)), -50f, 95f, true, helmet - Offset(0.075f * u, 0.07f * u), Size(0.15f * u, 0.14f * u))
    drawLine(Color.White.copy(alpha = 0.6f), helmet + Offset(-0.05f * u, -0.05f * u), helmet + Offset(-0.01f * u, -0.07f * u), strokeWidth = 0.012f * u, cap = StrokeCap.Round)
}

/**
 * An auto-rickshaw as on Indian roads: green body, yellow hood, one front wheel, the driver at the handlebar. It
 * putters: the body rocks on its springs over the rear axle, the exhaust coughs out puffs, dust kicks up behind the
 * wheels and a charm swings from the hood.
 */
internal fun DrawScope.auto(x: Float, p: Float, c: ScenePalette) {
    val u = size.height
    val length = 1.02f * u
    val ground = GROUND * u
    val bounce = (sin(p * 40f) * 0.008f + abs(sin(p * 23f)) * 0.006f) * u
    fun at(along: Float, up: Float) = Offset(x + 0.14f * u + along * length, ground - up * u + bounce)
    val r = 0.09f * u
    val rear = Offset(at(0.2f, 0f).x, ground - r)
    val front = Offset(at(0.9f, 0f).x, ground - r)
    shadow(at(-0.03f, 0f).x, 1.06f * length)
    // Two-stroke exhaust: little puffs from under the tail, and dust off the road behind each wheel.
    smoke(Offset(at(-0.02f, 0f).x, ground - 0.16f * u), p * 1.6f, reach = 0.45f * u, puffs = 4, strength = 0.32f)
    for (wheelX in listOf(rear.x, front.x)) {
        for (i in 0..2) {
            val age = (p * 22f + i / 3f) % 1f
            drawCircle(c.soft.copy(alpha = (1f - age) * 0.22f), (0.015f + age * 0.03f) * u, Offset(wheelX - r - age * 0.22f * u, ground - 0.02f * u - age * 0.05f * u))
        }
    }
    // Everything above the axles rocks a little, nose up and nose down.
    rotate(sin(p * 31f) * 1.3f, pivot = Offset(rear.x, ground - r)) {
    if (c.night) beam(at(0.97f, 0.36f), 0.42f * u, 0.2f * u)

    // Inside, seen through the open side: the passenger bench and the driver.
    drawRoundRect(Color(0xFF7A2E2E), at(0.07f, 0.56f), Size(0.2f * length, 0.16f * u), CornerRadius(0.03f * u))
    val seat = at(0.56f, 0.44f)
    val neck = at(0.6f, 0.62f)
    drawLine(Color(0xFFB9A07A), seat, neck, strokeWidth = 0.11f * u, cap = StrokeCap.Round)
    drawLine(Color(0xFFB9A07A), neck + Offset(0f, 0.03f * u), at(0.74f, 0.5f), strokeWidth = 0.045f * u, cap = StrokeCap.Round)
    drawCircle(Skin, 0.055f * u, at(0.62f, 0.7f))
    drawArc(Tyre, 180f, 200f, true, at(0.62f, 0.7f) - Offset(0.058f * u, 0.062f * u), Size(0.116f * u, 0.1f * u))
    drawLine(DarkMetal, at(0.74f, 0.5f), at(0.8f, 0.4f), strokeWidth = 0.025f * u, cap = StrokeCap.Round)

    // Body: the tub, rising at the front into the nose over the single wheel.
    val tub = Path().apply {
        moveTo(at(0f, 0.13f).x, at(0f, 0.13f).y)
        lineTo(at(0f, 0.4f).x, at(0f, 0.4f).y)
        quadraticTo(at(0f, 0.44f).x, at(0f, 0.44f).y, at(0.04f, 0.44f).x, at(0.04f, 0.44f).y)
        lineTo(at(0.5f, 0.44f).x, at(0.5f, 0.44f).y)
        lineTo(at(0.52f, 0.3f).x, at(0.52f, 0.3f).y)
        lineTo(at(0.76f, 0.3f).x, at(0.76f, 0.3f).y)
        lineTo(at(0.8f, 0.44f).x, at(0.8f, 0.44f).y)
        cubicTo(at(0.93f, 0.44f).x, at(0.93f, 0.44f).y, at(1f, 0.36f).x, at(1f, 0.36f).y, at(1f, 0.24f).x, at(1f, 0.24f).y)
        lineTo(at(0.98f, 0.13f).x, at(0.98f, 0.13f).y)
        close()
    }
    drawPath(tub, Brush.verticalGradient(listOf(AutoGreen.lighter(0.22f), AutoGreen, AutoGreen.darker(0.35f)), startY = at(0f, 0.44f).y, endY = at(0f, 0.13f).y))
    drawLine(AutoYellow, at(0.01f, 0.3f), at(0.5f, 0.3f), strokeWidth = 0.022f * u)
    drawLine(Color.White.copy(alpha = 0.3f), at(0.05f, 0.415f), at(0.48f, 0.415f), strokeWidth = 0.01f * u, cap = StrokeCap.Round)
    drawRoundRect(Color.White, at(0.02f, 0.25f), Size(0.09f * length, 0.05f * u), CornerRadius(0.008f * u))
    // Hood: over the back, across the top, down to the windscreen.
    val hood = Path().apply {
        moveTo(at(-0.01f, 0.44f).x, at(-0.01f, 0.44f).y)
        cubicTo(at(-0.03f, 0.74f).x, at(-0.03f, 0.74f).y, at(0.04f, 0.86f).x, at(0.04f, 0.86f).y, at(0.2f, 0.87f).x, at(0.2f, 0.87f).y)
        lineTo(at(0.62f, 0.87f).x, at(0.62f, 0.87f).y)
        quadraticTo(at(0.76f, 0.87f).x, at(0.76f, 0.87f).y, at(0.8f, 0.78f).x, at(0.8f, 0.78f).y)
        lineTo(at(0.74f, 0.78f).x, at(0.74f, 0.78f).y)
        quadraticTo(at(0.72f, 0.81f).x, at(0.72f, 0.81f).y, at(0.62f, 0.81f).x, at(0.62f, 0.81f).y)
        lineTo(at(0.3f, 0.81f).x, at(0.3f, 0.81f).y)
        cubicTo(at(0.3f, 0.6f).x, at(0.3f, 0.6f).y, at(0.3f, 0.5f).x, at(0.3f, 0.5f).y, at(0.3f, 0.44f).x, at(0.3f, 0.44f).y)
        close()
    }
    drawPath(hood, Brush.verticalGradient(listOf(AutoYellow.lighter(0.3f), AutoYellow, AutoYellow.darker(0.22f)), startY = at(0f, 0.87f).y, endY = at(0f, 0.44f).y))
    // The little rear window in the hood, and the creases of the canvas.
    drawRoundRect(Tyre.copy(alpha = 0.55f), at(0.06f, 0.72f), Size(0.14f * length, 0.1f * u), CornerRadius(0.02f * u))
    drawLine(AutoYellow.darker(0.3f), at(0.24f, 0.84f), at(0.24f, 0.46f), strokeWidth = 0.008f * u)
    // Windscreen: glass in a dark frame, leaning back.
    val screen = Path().apply {
        moveTo(at(0.75f, 0.78f).x, at(0.75f, 0.78f).y)
        lineTo(at(0.8f, 0.78f).x, at(0.8f, 0.78f).y)
        lineTo(at(0.9f, 0.44f).x, at(0.9f, 0.44f).y)
        lineTo(at(0.84f, 0.44f).x, at(0.84f, 0.44f).y)
        close()
    }
    drawPath(screen, Brush.verticalGradient(listOf(Glass, GlassDeep), startY = at(0f, 0.78f).y, endY = at(0f, 0.44f).y), alpha = 0.9f)
    drawPath(screen, DarkMetal, style = Stroke(width = 0.012f * u))
    // A charm hanging from the hood behind the windscreen, swinging with the ride.
    val hook = at(0.7f, 0.81f)
    val charm = hook + Offset(sin(p * 31f + 1f) * 0.035f * u, 0.11f * u)
    drawLine(DarkMetal, hook, charm, strokeWidth = 0.006f * u)
    drawCircle(TailRed, 0.018f * u, charm)
    drawCircle(AutoYellow, 0.008f * u, charm + Offset(0f, 0.022f * u))
    // Headlamp, front mudguard and wheels.
    drawCircle(Brush.radialGradient(listOf(Color.White, Lamp), center = at(0.97f, 0.36f), radius = 0.05f * u), 0.035f * u, at(0.965f, 0.35f))
    drawArc(AutoYellow, 190f, 140f, false, Offset(front.x - r * 1.2f, front.y - r * 1.2f + bounce), Size(r * 2.4f, r * 2.4f), style = Stroke(0.03f * u, cap = StrokeCap.Round))
    drawCircle(Tyre.copy(alpha = 0.9f), r * 1.2f, rear + Offset(0f, bounce))
    }
    wheel(rear, r, x, spokes = 4)
    wheel(front, r, x, spokes = 4)
}

/** A painted lorry, facing right: panelled load body, cab with a decorated crown over it, tassels and a charm swinging. */
internal fun DrawScope.lorry(x: Float, p: Float, c: ScenePalette) {
    val u = size.height
    val length = 1.9f * u
    val ground = GROUND * u
    val bounce = sin(p * 34f) * 0.007f * u
    fun at(along: Float, up: Float) = Offset(x + along * length, ground - up * u + bounce)
    val sway = sin(p * 30f)
    val r = 0.105f * u
    shadow(x - 0.02f * length, 1.04f * length)
    if (c.night) beam(at(0.995f, 0.3f), 0.4f * u, 0.2f * u)
    smoke(at(0.02f, 0.2f), p, reach = 0.4f * u, puffs = 4, strength = 0.28f)

    val blue = Color(0xFF1F4E9C)
    val saffron = Color(0xFFF08A1C)
    val panels = listOf(Color(0xFFD62B2B), Color(0xFFF2B705), Color(0xFF1E9E5A), Color(0xFFE8641B), Color(0xFF8E3FB5))
    // Chassis, fuel tank and mud flap.
    drawRect(DarkMetal, at(0f, 0.2f), Size(length, 0.06f * u))
    drawRoundRect(Steel, at(0.4f, 0.2f), Size(0.14f * length, 0.08f * u), CornerRadius(0.03f * u))
    drawRect(Tyre, at(0.035f, 0.2f), Size(0.012f * length, 0.13f * u))
    // Load body: blue boards, a row of painted panels each with its motif, yellow rails, a red skirt with white dots.
    drawRect(Brush.verticalGradient(listOf(blue.lighter(0.2f), blue.darker(0.25f)), startY = at(0f, 0.74f).y, endY = at(0f, 0.2f).y), at(0f, 0.74f), Size(0.66f * length, 0.54f * u))
    val panelWidth = 0.66f * length / 5f
    for (i in 0..4) {
        val corner = at(0f, 0.66f) + Offset(i * panelWidth + 0.012f * u, 0f)
        val size = Size(panelWidth - 0.024f * u, 0.3f * u)
        drawRoundRect(panels[i], corner, size, CornerRadius(0.02f * u))
        val middle = corner + Offset(size.width / 2f, size.height / 2f)
        val motif = panels[(i + 2) % 5].lighter(0.35f)
        // A diamond on one panel, a flower on the next.
        if (i % 2 == 0) {
            drawPath(
                Path().apply {
                    moveTo(middle.x, middle.y - 0.1f * u); lineTo(middle.x + 0.07f * u, middle.y)
                    lineTo(middle.x, middle.y + 0.1f * u); lineTo(middle.x - 0.07f * u, middle.y); close()
                },
                motif
            )
            drawCircle(Color.White, 0.022f * u, middle)
        } else {
            for (petal in 0..5) {
                val angle = petal * PI.toFloat() / 3f
                drawCircle(motif, 0.035f * u, middle + Offset(cos(angle), sin(angle)) * (0.055f * u))
            }
            drawCircle(Color(0xFFFFF3C4), 0.03f * u, middle)
        }
    }
    drawRect(Color(0xFFF2B705), at(0f, 0.76f), Size(0.66f * length, 0.035f * u))
    drawRect(Color(0xFFF2B705), at(0f, 0.345f), Size(0.66f * length, 0.02f * u))
    drawRect(Color(0xFFC62828), at(0f, 0.31f), Size(0.66f * length, 0.06f * u))
    for (i in 0..13) drawCircle(Color.White, 0.011f * u, at(0.02f + i * 0.048f, 0.28f))
    // Tassels along the skirt, and a black charm on a string at the back, all swinging with the road.
    for (i in 0..9) {
        val top = at(0.03f + i * 0.066f, 0.25f)
        val end = top + Offset(-sway * 0.02f * u - 0.012f * u, 0.07f * u)
        drawLine(panels[i % 5], top, end, strokeWidth = 0.012f * u, cap = StrokeCap.Round)
        drawCircle(panels[(i + 1) % 5], 0.014f * u, end)
    }
    val charm = at(0.005f, 0.3f) + Offset(-sway * 0.035f * u - 0.03f * u, 0.14f * u)
    drawLine(Tyre, at(0.005f, 0.3f), charm, strokeWidth = 0.008f * u)
    drawCircle(Tyre, 0.03f * u, charm)

    // Cab: saffron, with the door, its window, the windscreen, a grille and a bumper.
    val cab = Path().apply {
        moveTo(at(0.68f, 0.2f).x, at(0.68f, 0.2f).y)
        lineTo(at(0.68f, 0.66f).x, at(0.68f, 0.66f).y)
        lineTo(at(0.93f, 0.66f).x, at(0.93f, 0.66f).y)
        cubicTo(at(0.97f, 0.64f).x, at(0.97f, 0.64f).y, at(0.995f, 0.5f).x, at(0.995f, 0.5f).y, at(1f, 0.4f).x, at(1f, 0.4f).y)
        lineTo(at(1f, 0.2f).x, at(1f, 0.2f).y)
        close()
    }
    drawPath(cab, Brush.verticalGradient(listOf(saffron.lighter(0.3f), saffron, saffron.darker(0.3f)), startY = at(0f, 0.66f).y, endY = at(0f, 0.2f).y))
    val glass = Brush.verticalGradient(listOf(Glass, GlassDeep), startY = at(0f, 0.62f).y, endY = at(0f, 0.44f).y)
    drawRoundRect(glass, at(0.7f, 0.62f), Size(0.09f * length, 0.17f * u), CornerRadius(0.02f * u))
    drawPath(
        Path().apply {
            moveTo(at(0.82f, 0.62f).x, at(0.82f, 0.62f).y); lineTo(at(0.935f, 0.62f).x, at(0.935f, 0.62f).y)
            lineTo(at(0.98f, 0.45f).x, at(0.98f, 0.45f).y); lineTo(at(0.82f, 0.45f).x, at(0.82f, 0.45f).y); close()
        },
        glass
    )
    drawLine(Color.White.copy(alpha = 0.55f), at(0.85f, 0.6f), at(0.88f, 0.48f), strokeWidth = 0.012f * u, cap = StrokeCap.Round)
    drawLine(saffron.darker(0.45f), at(0.805f, 0.64f), at(0.805f, 0.22f), strokeWidth = 0.008f * u)
    drawLine(Color(0xFF1E9E5A), at(0.69f, 0.41f), at(0.99f, 0.41f), strokeWidth = 0.022f * u)
    drawLine(Color(0xFFF2B705), at(0.69f, 0.385f), at(0.995f, 0.385f), strokeWidth = 0.012f * u)
    for (i in 0..2) drawLine(DarkMetal, at(0.955f, 0.36f - i * 0.03f), at(0.998f, 0.36f - i * 0.03f), strokeWidth = 0.01f * u)
    drawCircle(Brush.radialGradient(listOf(Color.White, Lamp), center = at(0.985f, 0.3f), radius = 0.05f * u), 0.032f * u, at(0.982f, 0.29f))
    drawRoundRect(Tyre, at(0.9f, 0.22f), Size(0.11f * length, 0.055f * u), CornerRadius(0.02f * u))
    for (i in 0..3) drawLine(Color(0xFFF2B705), at(0.915f + i * 0.024f, 0.215f), at(0.927f + i * 0.024f, 0.172f), strokeWidth = 0.012f * u)
    // The crown over the cab: a painted arch reaching forward, with a scalloped edge and a row of bright bosses.
    val crown = Path().apply {
        moveTo(at(0.66f, 0.66f).x, at(0.66f, 0.66f).y)
        lineTo(at(0.66f, 0.86f).x, at(0.66f, 0.86f).y)
        cubicTo(at(0.8f, 0.93f).x, at(0.8f, 0.93f).y, at(0.94f, 0.9f).x, at(0.94f, 0.9f).y, at(1.03f, 0.76f).x, at(1.03f, 0.76f).y)
        lineTo(at(1.02f, 0.7f).x, at(1.02f, 0.7f).y)
        lineTo(at(0.94f, 0.66f).x, at(0.94f, 0.66f).y)
        close()
    }
    drawPath(crown, Brush.verticalGradient(listOf(Color(0xFFFFD84A), Color(0xFFE8A200)), startY = at(0f, 0.92f).y, endY = at(0f, 0.66f).y))
    drawPath(crown, Color(0xFFC62828), style = Stroke(width = 0.016f * u))
    for (i in 0..5) {
        val boss = at(0.69f + i * 0.054f, 0.78f + sin(i * 0.6f) * 0.03f)
        drawCircle(panels[i % 5], 0.026f * u, boss)
        drawCircle(Color.White.copy(alpha = 0.8f), 0.009f * u, boss - Offset(0.006f * u, 0.006f * u))
    }
    for (i in 0..7) drawCircle(Color(0xFFC62828), 0.014f * u, at(0.68f + i * 0.038f, 0.675f))
    // Flag on the roof, streaming back.
    drawLine(DarkMetal, at(0.72f, 0.9f), at(0.72f, 1.02f), strokeWidth = 0.01f * u)
    drawPath(
        Path().apply {
            moveTo(at(0.72f, 1.02f).x, at(0.72f, 1.02f).y)
            lineTo(at(0.66f, 0.99f + sway * 0.01f).x, at(0.66f, 0.99f + sway * 0.01f).y)
            lineTo(at(0.72f, 0.95f).x, at(0.72f, 0.95f).y); close()
        },
        saffron
    )
    // Twin rear wheels and the front wheel.
    val wheels = listOf(0.12f, 0.24f, 0.86f)
    for (along in wheels) drawCircle(Tyre.copy(alpha = 0.9f), r * 1.18f, Offset(x + along * length, ground - r + bounce))
    for (along in wheels) wheel(Offset(x + along * length, ground - r), r, x, spokes = 6)
}

/** A white bullet train, facing right under its overhead wire: a long duck-bill nose, small windows, a thin blue line. */
internal fun DrawScope.train(x: Float, c: ScenePalette) {
    val u = size.height
    val length = 5.2f * u
    val ground = GROUND * u
    fun at(along: Float, up: Float) = Offset(x + along * length, ground - up * u)
    fun Path.to(along: Float, up: Float) = at(along, up).let { lineTo(it.x, it.y) }
    fun Path.curve(a1: Float, u1: Float, a2: Float, u2: Float, a3: Float, u3: Float) =
        cubicTo(at(a1, u1).x, at(a1, u1).y, at(a2, u2).x, at(a2, u2).y, at(a3, u3).x, at(a3, u3).y)
    val line = Color(0xFF1B4FA8)
    val window = Color(0xFF16202E)
    // Overhead wire and one low pantograph reaching up to it.
    drawLine(c.soft.copy(alpha = 0.45f), Offset(0f, 0.06f * u), Offset(size.width, 0.06f * u), strokeWidth = 0.008f * u)
    val foot = at(0.42f, 0.61f)
    val knee = at(0.41f, 0.74f)
    val shoe = Offset(at(0.42f, 0f).x, 0.07f * u)
    drawLine(DarkMetal, foot, knee, strokeWidth = 0.012f * u, cap = StrokeCap.Round)
    drawLine(DarkMetal, knee, shoe, strokeWidth = 0.012f * u, cap = StrokeCap.Round)
    drawLine(DarkMetal, shoe - Offset(0.06f * u, 0f), shoe + Offset(0.06f * u, 0f), strokeWidth = 0.016f * u, cap = StrokeCap.Round)
    // The air it pushes aside: faint streaks trailing behind the last car.
    for ((i, up) in listOf(0.52f, 0.36f, 0.2f).withIndex()) {
        val from = at(-0.015f - 0.02f * i, up)
        drawLine(
            Brush.horizontalGradient(listOf(Color.Transparent, c.soft.copy(alpha = 0.35f)), startX = from.x - 0.9f * u, endX = from.x),
            from - Offset(0.9f * u, 0f), from, strokeWidth = 0.014f * u, cap = StrokeCap.Round
        )
    }
    shadow(x, length)
    // Bogies, mostly hidden behind the skirt.
    for (along in listOf(0.04f, 0.085f, 0.215f, 0.26f, 0.3f, 0.345f, 0.475f, 0.52f, 0.56f, 0.605f, 0.76f, 0.805f)) {
        val centre = Offset(x + along * length, ground - 0.04f * u)
        drawCircle(Tyre, 0.04f * u, centre)
        drawCircle(Steel, 0.018f * u, centre)
    }
    // Body: three cars and the driving car, whose roof falls in one long curve to a low rounded tip.
    val shell = Path().apply {
        at(0f, 0.07f).let { moveTo(it.x, it.y) }
        to(0f, 0.57f)
        quadraticTo(at(0f, 0.61f).x, at(0f, 0.61f).y, at(0.008f, 0.61f).x, at(0.008f, 0.61f).y)
        to(0.76f, 0.61f)
        curve(0.85f, 0.61f, 0.9f, 0.4f, 0.985f, 0.25f)
        curve(1.003f, 0.21f, 1.003f, 0.13f, 0.98f, 0.1f)
        curve(0.96f, 0.08f, 0.93f, 0.07f, 0.9f, 0.07f)
        close()
    }
    drawPath(shell, Brush.verticalGradient(listOf(Color.White, Color(0xFFF4F6F9), Color(0xFFC3C9D2)), startY = at(0f, 0.61f).y, endY = at(0f, 0.07f).y))
    // A hairline round the body, so the white roof and nose stand out against a pale sky.
    drawPath(shell, c.soft.copy(alpha = 0.4f), style = Stroke(width = 0.008f * u))
    // The thin blue line under the windows, following the nose down to its tip, and a finer one below it.
    val stripe = Path().apply {
        at(0f, 0.33f).let { moveTo(it.x, it.y) }
        to(0.8f, 0.33f)
        curve(0.88f, 0.33f, 0.93f, 0.25f, 0.985f, 0.2f)
    }
    drawPath(stripe, line, style = Stroke(width = 0.04f * u, cap = StrokeCap.Butt))
    drawLine(line.lighter(0.35f), at(0f, 0.275f), at(0.82f, 0.275f), strokeWidth = 0.012f * u)
    // Small windows, a door at each car end, and the gaps between the cars.
    for (car in 0..2) {
        val start = 0.012f + car * 0.26f
        for (i in 0..8) drawRoundRect(window, at(start + 0.03f + i * 0.0245f, 0.5f), Size(0.017f * length, 0.085f * u), CornerRadius(0.02f * u))
        drawRoundRect(Color(0xFFDDE2E8), at(start + 0.006f, 0.55f), Size(0.016f * length, 0.42f * u), CornerRadius(0.012f * u))
        drawRoundRect(window, at(start + 0.0095f, 0.5f), Size(0.009f * length, 0.085f * u), CornerRadius(0.01f * u))
        if (car > 0) drawLine(DarkMetal, at(start - 0.003f, 0.61f), at(start - 0.003f, 0.08f), strokeWidth = 0.012f * u)
    }
    drawLine(DarkMetal, at(0.777f, 0.61f), at(0.777f, 0.08f), strokeWidth = 0.012f * u)
    drawLine(Color.White.copy(alpha = 0.9f), at(0.01f, 0.58f), at(0.76f, 0.58f), strokeWidth = 0.012f * u, cap = StrokeCap.Round)
    // Driving car: its door and two windows, then the small dark cockpit glass set into the top of the nose.
    drawRoundRect(Color(0xFFDDE2E8), at(0.784f, 0.55f), Size(0.016f * length, 0.42f * u), CornerRadius(0.012f * u))
    drawRoundRect(window, at(0.7875f, 0.5f), Size(0.009f * length, 0.085f * u), CornerRadius(0.01f * u))
    // Clipped to the body, so the glass follows the roof line exactly.
    clipPath(shell) {
        drawPath(
            Path().apply {
                at(0.8f, 0.64f).let { moveTo(it.x, it.y) }
                to(0.9f, 0.64f)
                to(0.9f, 0.4f)
                to(0.862f, 0.4f)
                curve(0.85f, 0.46f, 0.83f, 0.51f, 0.8f, 0.52f)
                close()
            },
            Brush.verticalGradient(listOf(Color(0xFF4A5A70), Color(0xFF0E131B)), startY = at(0f, 0.6f).y, endY = at(0f, 0.4f).y)
        )
    }
    // Headlamp low on the nose, its light at night, and the red marker beside it.
    drawOval(Brush.radialGradient(listOf(Color.White, Lamp), center = at(0.955f, 0.235f), radius = 0.05f * u), at(0.945f, 0.26f), Size(0.016f * length, 0.045f * u))
    if (c.night) beam(at(0.995f, 0.2f), 0.5f * u, 0.18f * u)
    drawCircle(TailRed, 0.012f * u, at(0.985f, 0.14f))
}

/** A racing motorcycle flat out, facing right: full fairing with a race number, the rider tucked in behind the screen. */
internal fun DrawScope.racingBike(x: Float, p: Float, c: ScenePalette) {
    val u = size.height
    val ground = GROUND * u
    val r = 0.125f * u
    val bounce = sin(p * 70f) * 0.004f * u
    fun at(along: Float, up: Float) = Offset(x + (along + 0.18f) * u, ground - up * u + bounce)
    fun Path.start(along: Float, up: Float) = at(along, up).let { moveTo(it.x, it.y) }
    fun Path.to(along: Float, up: Float) = at(along, up).let { lineTo(it.x, it.y) }
    fun Path.curve(a1: Float, u1: Float, a2: Float, u2: Float, a3: Float, u3: Float) =
        cubicTo(at(a1, u1).x, at(a1, u1).y, at(a2, u2).x, at(a2, u2).y, at(a3, u3).x, at(a3, u3).y)
    val paint = Color(0xFF1E6FE0)
    val rear = Offset(at(0.14f, 0f).x, ground - r)
    val front = Offset(at(0.84f, 0f).x, ground - r)
    shadow(rear.x - r, front.x - rear.x + 2 * r)
    smoke(at(0f, 0.3f), p, reach = 0.6f * u, puffs = 5, strength = 0.3f)
    // The air rushing past: streaks trailing behind.
    for (i in 0..2) {
        val from = at(-0.12f - 0.06f * i, 0.66f - 0.2f * i)
        drawLine(
            Brush.horizontalGradient(listOf(Color.Transparent, c.soft.copy(alpha = 0.4f)), startX = from.x - 0.5f * u, endX = from.x),
            from - Offset(0.5f * u, 0f), from, strokeWidth = 0.014f * u, cap = StrokeCap.Round
        )
    }
    if (c.night) beam(at(0.9f, 0.38f), 0.5f * u, 0.2f * u)
    // Swing arm, fork and exhaust, then the wheels.
    drawLine(DarkMetal, Offset(rear.x, rear.y + bounce), at(0.42f, 0.2f), strokeWidth = 0.04f * u, cap = StrokeCap.Round)
    drawLine(Chrome, Offset(front.x, front.y + bounce), at(0.72f, 0.46f), strokeWidth = 0.035f * u, cap = StrokeCap.Round)
    drawLine(Brush.horizontalGradient(listOf(Chrome, Steel)), at(0.02f, 0.33f), at(0.3f, 0.24f), strokeWidth = 0.05f * u, cap = StrokeCap.Round)
    wheel(rear, r, x, spokes = 5)
    wheel(front, r, x, spokes = 5)
    // Fairing: belly pan rising into the pointed nose.
    val fairing = Path().apply {
        start(0.3f, 0.12f)
        curve(0.3f, 0.3f, 0.34f, 0.4f, 0.4f, 0.44f)
        to(0.62f, 0.5f)
        curve(0.72f, 0.56f, 0.84f, 0.5f, 0.9f, 0.38f)
        curve(0.86f, 0.3f, 0.8f, 0.3f, 0.74f, 0.3f)
        curve(0.7f, 0.2f, 0.66f, 0.12f, 0.6f, 0.1f)
        close()
    }
    drawPath(fairing, Brush.verticalGradient(listOf(paint.lighter(0.25f), paint, paint.darker(0.35f)), startY = at(0f, 0.55f).y, endY = at(0f, 0.1f).y))
    // Seat unit: a high pointed tail, the seat dip and the tank.
    val tail = Path().apply {
        start(0.02f, 0.52f)
        to(0.26f, 0.42f)
        curve(0.34f, 0.4f, 0.36f, 0.5f, 0.44f, 0.54f)
        curve(0.52f, 0.57f, 0.6f, 0.54f, 0.64f, 0.5f)
        to(0.4f, 0.42f)
        to(0.2f, 0.36f)
        close()
    }
    drawPath(tail, Brush.verticalGradient(listOf(paint.lighter(0.3f), paint.darker(0.2f)), startY = at(0f, 0.56f).y, endY = at(0f, 0.36f).y))
    drawRoundRect(TailRed, at(0.01f, 0.51f), Size(0.035f * u, 0.03f * u), CornerRadius(0.01f * u))
    drawLine(Color.White.copy(alpha = 0.85f), at(0.44f, 0.4f), at(0.82f, 0.43f), strokeWidth = 0.014f * u, cap = StrokeCap.Round)
    // Race number on a white disc (a 1, which reads the same when the bike comes from the other side).
    drawCircle(Color.White, 0.06f * u, at(0.52f, 0.28f))
    drawLine(Tyre, at(0.52f, 0.315f), at(0.52f, 0.245f), strokeWidth = 0.02f * u, cap = StrokeCap.Round)
    // Screen bubble over the nose.
    drawPath(
        Path().apply {
            start(0.66f, 0.52f)
            curve(0.7f, 0.64f, 0.78f, 0.62f, 0.85f, 0.47f)
            close()
        },
        Brush.verticalGradient(listOf(Glass, GlassDeep), startY = at(0f, 0.62f).y, endY = at(0f, 0.47f).y), alpha = 0.85f
    )
    // Rider in leathers: knee tucked in, back flat, chin on the tank, helmet behind the screen.
    val leathers = c.brand
    val hip = at(0.24f, 0.5f)
    val knee = at(0.45f, 0.37f)
    val foot = at(0.31f, 0.2f)
    drawLine(leathers.darker(0.3f), hip, knee, strokeWidth = 0.085f * u, cap = StrokeCap.Round)
    drawLine(leathers.darker(0.3f), knee, foot, strokeWidth = 0.07f * u, cap = StrokeCap.Round)
    drawRoundRect(Tyre, foot - Offset(0.03f * u, 0.02f * u), Size(0.11f * u, 0.05f * u), CornerRadius(0.02f * u))
    val shoulder = at(0.5f, 0.63f)
    drawLine(Brush.linearGradient(listOf(leathers.darker(0.2f), leathers.lighter(0.15f)), start = hip, end = shoulder), hip + Offset(0.01f * u, -0.03f * u), shoulder, strokeWidth = 0.13f * u, cap = StrokeCap.Round)
    val elbow = at(0.6f, 0.5f)
    val hand = at(0.71f, 0.49f)
    drawLine(leathers.darker(0.12f), shoulder + Offset(0.02f * u, 0.03f * u), elbow, strokeWidth = 0.06f * u, cap = StrokeCap.Round)
    drawLine(leathers.darker(0.12f), elbow, hand, strokeWidth = 0.055f * u, cap = StrokeCap.Round)
    drawCircle(Tyre, 0.03f * u, hand)
    val helmet = at(0.6f, 0.69f)
    drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFFD0D4DA)), center = helmet - Offset(0.03f * u, 0.03f * u), radius = 0.12f * u), 0.085f * u, helmet)
    drawArc(Brush.linearGradient(listOf(Tyre, DarkMetal)), -40f, 80f, true, helmet - Offset(0.072f * u, 0.068f * u), Size(0.145f * u, 0.136f * u))
    drawLine(paint, helmet + Offset(-0.07f * u, -0.04f * u), helmet + Offset(0.01f * u, -0.082f * u), strokeWidth = 0.016f * u, cap = StrokeCap.Round)
}
