package com.example.scanpro.core.designsystem.scenes

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.flow.first
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Three birds crossing from right to left: body, head, beak, tail and a wing that beats. */
internal fun DrawScope.birds(p: Float, c: ScenePalette, seed: Int = 0) {
    val u = size.height
    // Two to five birds, at heights and sizes that change each time the scene comes round.
    val random = Random(seed)
    val count = 2 + random.nextInt(4)
    val heights = FloatArray(count) { 0.24f + random.nextFloat() * 0.4f }
    val sizes = FloatArray(count) { 0.75f + random.nextFloat() * 0.3f }
    val feather = lerp(c.ink, c.soft, 0.35f)
    for (i in 0 until count) {
        val k = sizes[i] * u
        // Each a little behind the one before, rising and falling as it goes.
        val x = size.width + 0.3f * u - (size.width + 1.7f * u) * p + i * 0.42f * u
        val y = heights[i] * u + sin(p * 4f * PI.toFloat() + i * 1.7f) * 0.06f * u
        val beat = sin(p * 2f * PI.toFloat() * 10f + i * 1.3f)
        // Tail, then the far wing behind the body, the body and head, then the near wing.
        drawPath(
            Path().apply { moveTo(x + 0.08f * k, y); lineTo(x + 0.2f * k, y - 0.035f * k); lineTo(x + 0.19f * k, y + 0.03f * k); close() },
            feather.darker(0.2f)
        )
        fun wing(depth: Float, colour: Color) = drawPath(
            Path().apply {
                moveTo(x - 0.05f * k, y - 0.01f * k)
                quadraticTo(x + 0.02f * k, y - beat * 0.16f * k * depth, x + 0.1f * k, y - beat * 0.24f * k * depth)
                quadraticTo(x + 0.09f * k, y - beat * 0.08f * k * depth, x + 0.07f * k, y + 0.005f * k)
                close()
            },
            colour
        )
        wing(0.85f, feather.darker(0.3f))
        drawOval(Brush.verticalGradient(listOf(feather, feather.lighter(0.45f)), startY = y - 0.05f * k, endY = y + 0.05f * k), Offset(x - 0.11f * k, y - 0.045f * k), Size(0.22f * k, 0.09f * k))
        drawCircle(feather, 0.042f * k, Offset(x - 0.11f * k, y - 0.02f * k))
        drawPath(
            Path().apply { moveTo(x - 0.145f * k, y - 0.03f * k); lineTo(x - 0.2f * k, y - 0.012f * k); lineTo(x - 0.145f * k, y - 0.002f * k); close() },
            Color(0xFFF2A33A)
        )
        drawCircle(Color.White, 0.011f * k, Offset(x - 0.122f * k, y - 0.028f * k))
        drawCircle(Color.Black, 0.006f * k, Offset(x - 0.124f * k, y - 0.028f * k))
        wing(1f, feather.darker(0.1f))
    }
}

/** A monkey that comes down a vine, swings there holding a scanned page, and climbs back out of sight. */
internal fun DrawScope.monkey(p: Float, c: ScenePalette, left: Boolean) {
    val u = size.height
    // Comes down in the first eighth, goes back up in the last tenth, and swings in between.
    val out = (minOf(p / 0.125f, (1f - p) / 0.1f, 1f)).coerceIn(0f, 1f)
    val eased = out * out * (3f - 2f * out)
    val anchor = Offset(size.width * (if (left) 0.3f else 0.62f), 0f)
    // Drawn hanging straight down, lifted out of sight by the part of the drop still to come, then swung as one.
    val lift = (1f - eased) * 0.98f * u
    val phase = p * 2f * PI.toFloat() * 3.5f
    rotate(sin(phase) * 18f * eased, pivot = anchor) {
        val grip = Offset(anchor.x, 0.2f * u - lift)
        // Vine with a few leaves.
        drawLine(Brush.horizontalGradient(listOf(VineDark, Vine), startX = grip.x - 0.02f * u, endX = grip.x + 0.02f * u), Offset(anchor.x, -0.1f * u), grip + Offset(0f, 0.08f * u), strokeWidth = 0.034f * u, cap = StrokeCap.Round)
        fun leaf(at: Offset, turn: Float) = rotate(turn, pivot = at) {
            drawOval(Vine, at - Offset(0f, 0.022f * u), Size(0.095f * u, 0.044f * u))
            drawLine(VineDark, at, at + Offset(0.085f * u, 0f), strokeWidth = 0.006f * u)
        }
        leaf(grip + Offset(0.01f * u, -0.1f * u), -25f)
        leaf(grip + Offset(-0.01f * u, -0.02f * u), 205f)

        val chest = Offset(grip.x + 0.035f * u, grip.y + 0.36f * u)
        val fur = Brush.radialGradient(listOf(FurLight, Fur, FurDark), center = chest - Offset(0.05f * u, 0.08f * u), radius = 0.3f * u)
        // Tail: long, thinning, curled at the end.
        val tail = Path().apply {
            moveTo(chest.x - 0.06f * u, chest.y + 0.1f * u)
            cubicTo(chest.x - 0.3f * u, chest.y + 0.24f * u, chest.x - 0.36f * u, chest.y - 0.06f * u, chest.x - 0.24f * u, chest.y - 0.1f * u)
            cubicTo(chest.x - 0.17f * u, chest.y - 0.12f * u, chest.x - 0.17f * u, chest.y - 0.02f * u, chest.x - 0.23f * u, chest.y - 0.03f * u)
        }
        drawPath(tail, FurDark, style = Stroke(width = 0.042f * u, cap = StrokeCap.Round))
        drawPath(tail, Fur, style = Stroke(width = 0.026f * u, cap = StrokeCap.Round))
        // Legs: thigh, shin and foot, trailing a little behind the swing.
        val kick = sin(phase - 0.9f) * 0.035f * u
        fun leg(side: Float) {
            val hip = chest + Offset(side * 0.05f * u, 0.1f * u)
            val knee = hip + Offset(side * 0.07f * u + kick * 0.5f, 0.09f * u)
            val ankle = knee + Offset(-side * 0.03f * u + kick, 0.1f * u)
            drawLine(FurDark, hip, knee, strokeWidth = 0.062f * u, cap = StrokeCap.Round)
            drawLine(Fur, knee, ankle, strokeWidth = 0.05f * u, cap = StrokeCap.Round)
            drawOval(Face.darker(0.12f), ankle - Offset(0.035f * u, 0.012f * u), Size(0.075f * u, 0.04f * u))
        }
        leg(-1f)
        leg(1f)
        // The arm that holds on: shoulder, elbow, and the hand wrapped round the vine.
        val shoulder = chest + Offset(0.03f * u, -0.1f * u)
        val elbow = Offset(grip.x + 0.06f * u, grip.y + 0.14f * u)
        drawLine(FurDark, shoulder, elbow, strokeWidth = 0.058f * u, cap = StrokeCap.Round)
        drawLine(Fur, elbow, grip, strokeWidth = 0.05f * u, cap = StrokeCap.Round)
        // Body with a paler belly.
        drawOval(fur, chest - Offset(0.105f * u, 0.13f * u), Size(0.21f * u, 0.27f * u))
        drawOval(Brush.verticalGradient(listOf(Face, Face.darker(0.12f)), startY = chest.y - 0.07f * u, endY = chest.y + 0.1f * u), chest - Offset(0.06f * u, 0.06f * u), Size(0.12f * u, 0.17f * u))
        drawOval(Face.darker(0.1f), grip - Offset(0.035f * u, 0.02f * u), Size(0.07f * u, 0.045f * u))
        monkeyHead(Offset(chest.x - 0.085f * u, chest.y - 0.2f * u), blink = blinking(p, 6.5f))
        // The other arm holds out a scanned page: its shadow, the sheet, lines of text and the green scan line.
        val page = chest + Offset(0.16f * u, -0.12f * u)
        val hand = page + Offset(0.01f * u, 0.14f * u)
        val bend = chest + Offset(0.12f * u, 0.06f * u)
        drawLine(FurDark, chest + Offset(0.06f * u, -0.05f * u), bend, strokeWidth = 0.055f * u, cap = StrokeCap.Round)
        drawLine(Fur, bend, hand, strokeWidth = 0.048f * u, cap = StrokeCap.Round)
        rotate(8f, pivot = page) { scanPage(page, c, sin(phase * 1.3f)) }
        drawOval(Face.darker(0.1f), hand - Offset(0.028f * u, 0.02f * u), Size(0.056f * u, 0.04f * u))
    }
}

/** The monkey's head: ears, fur, the heart-shaped face, muzzle, eyes with a glint, brows and a smile. */
/** [blink] draws the eyes shut. */
private fun DrawScope.monkeyHead(head: Offset, blink: Boolean = false) {
    val u = size.height
    for (side in listOf(-1f, 1f)) {
        drawCircle(FurDark, 0.045f * u, head + Offset(side * 0.105f * u, -0.005f * u))
        drawCircle(Color(0xFFE0A58C), 0.025f * u, head + Offset(side * 0.105f * u, -0.005f * u))
    }
    drawCircle(Brush.radialGradient(listOf(FurLight, Fur, FurDark), center = head - Offset(0.04f * u, 0.05f * u), radius = 0.17f * u), 0.11f * u, head)
    drawCircle(Face, 0.05f * u, head + Offset(-0.035f * u, -0.012f * u))
    drawCircle(Face, 0.05f * u, head + Offset(0.035f * u, -0.012f * u))
    drawOval(Face, head + Offset(-0.065f * u, 0f), Size(0.13f * u, 0.095f * u))
    for (side in listOf(-1f, 1f)) {
        val eye = head + Offset(side * 0.034f * u, -0.018f * u)
        if (blink) {
            drawLine(Color(0xFF2A1A12), eye - Offset(0.016f * u, 0f), eye + Offset(0.016f * u, 0f), strokeWidth = 0.008f * u, cap = StrokeCap.Round)
        } else {
            drawCircle(Color.White, 0.02f * u, eye)
            drawCircle(Color(0xFF2A1A12), 0.013f * u, eye + Offset(0.003f * u, 0.002f * u))
            drawCircle(Color.White, 0.005f * u, eye + Offset(0.007f * u, -0.004f * u))
        }
        drawLine(FurDark, eye + Offset(-0.02f * u, -0.03f * u), eye + Offset(0.02f * u, -0.033f * u), strokeWidth = 0.009f * u, cap = StrokeCap.Round)
    }
    drawCircle(FurDark, 0.006f * u, head + Offset(-0.01f * u, 0.03f * u))
    drawCircle(FurDark, 0.006f * u, head + Offset(0.01f * u, 0.03f * u))
    drawArc(
        Color(0xFF5A3A26), startAngle = 15f, sweepAngle = 150f, useCenter = false,
        topLeft = head + Offset(-0.04f * u, 0.022f * u), size = Size(0.08f * u, 0.05f * u),
        style = Stroke(width = 0.012f * u, cap = StrokeCap.Round)
    )
}

/** A scanned page as ScanPro draws one: its shadow, the sheet, lines of text, and the green scan line at [scan] (-1 to 1). */
private fun DrawScope.scanPage(page: Offset, c: ScenePalette, scan: Float) {
    val u = size.height
    val sheet = Size(0.16f * u, 0.2f * u)
    drawRoundRect(Color.Black.copy(alpha = 0.18f), page + Offset(0.012f * u, 0.014f * u), sheet, CornerRadius(0.02f * u))
    drawRoundRect(Color.White, page, sheet, CornerRadius(0.02f * u))
    drawRoundRect(c.brand, page, sheet, CornerRadius(0.02f * u), style = Stroke(width = 0.014f * u))
    for (row in 0..3) {
        val y = 0.04f * u + row * 0.038f * u
        drawLine(c.brand.copy(alpha = 0.45f), page + Offset(0.028f * u, y), page + Offset((if (row == 3) 0.09f else 0.13f) * u, y), strokeWidth = 0.011f * u, cap = StrokeCap.Round)
    }
    val line = 0.03f * u + (0.5f + 0.5f * scan) * 0.14f * u
    drawLine(ScanGreen, page + Offset(-0.015f * u, line), page + Offset(0.175f * u, line), strokeWidth = 0.02f * u, cap = StrokeCap.Round)
}

/** A monkey sitting on the road, tossing a scanned page into the air and catching it, its tail flicking. */
internal fun DrawScope.monkeyPlay(p: Float, c: ScenePalette, left: Boolean) {
    val u = size.height
    val ground = GROUND * u
    // Pops up from below at the start and ducks back down at the end.
    val out = (minOf(p / 0.1f, (1f - p) / 0.1f, 1f)).coerceIn(0f, 1f)
    val sink = (1f - out * out * (3f - 2f * out)) * 0.7f * u
    val seat = Offset(size.width * (if (left) 0.32f else 0.6f), ground + sink)
    // One toss: up and down along an arc, the page turning once on the way.
    val toss = (p * 5f) % 1f
    val height = 4f * toss * (1f - toss)
    val chest = seat + Offset(0f, -0.2f * u)
    drawOval(Color.Black.copy(alpha = 0.14f), seat + Offset(-0.2f * u, -0.03f * u), Size(0.42f * u, 0.06f * u))
    // Tail lying on the ground behind, its tip flicking.
    val flick = sin(p * 2f * PI.toFloat() * 6f) * 0.05f * u
    val tail = Path().apply {
        moveTo(chest.x - 0.08f * u, seat.y - 0.06f * u)
        cubicTo(chest.x - 0.26f * u, seat.y - 0.02f * u, chest.x - 0.34f * u, seat.y - 0.06f * u, chest.x - 0.33f * u, seat.y - 0.2f * u + flick)
    }
    drawPath(tail, FurDark, style = Stroke(width = 0.042f * u, cap = StrokeCap.Round))
    drawPath(tail, Fur, style = Stroke(width = 0.026f * u, cap = StrokeCap.Round))
    // Legs folded in front, feet resting on the road.
    for (side in listOf(-1f, 1f)) {
        val knee = chest + Offset(side * 0.13f * u, 0.07f * u)
        val foot = Offset(chest.x + side * 0.1f * u + 0.03f * u, seat.y - 0.03f * u)
        drawLine(FurDark, chest + Offset(side * 0.05f * u, 0.1f * u), knee, strokeWidth = 0.062f * u, cap = StrokeCap.Round)
        drawLine(Fur, knee, foot, strokeWidth = 0.05f * u, cap = StrokeCap.Round)
        drawOval(Face.darker(0.12f), foot - Offset(0.03f * u, 0.02f * u), Size(0.085f * u, 0.042f * u))
    }
    drawOval(Brush.radialGradient(listOf(FurLight, Fur, FurDark), center = chest - Offset(0.05f * u, 0.08f * u), radius = 0.3f * u), chest - Offset(0.11f * u, 0.12f * u), Size(0.22f * u, 0.28f * u))
    drawOval(Brush.verticalGradient(listOf(Face, Face.darker(0.12f)), startY = chest.y - 0.06f * u, endY = chest.y + 0.11f * u), chest - Offset(0.062f * u, 0.05f * u), Size(0.124f * u, 0.17f * u))
    // The page above the hands; the arms follow it up as it leaves and come back to catch it.
    val reach = (0.16f + 0.1f * minOf(height * 3f, 1f)) * u
    val page = Offset(chest.x + 0.02f * u, chest.y - 0.3f * u - height * 0.26f * u)
    for (side in listOf(-1f, 1f)) {
        val shoulder = chest + Offset(side * 0.08f * u, -0.07f * u)
        val elbow = shoulder + Offset(side * 0.09f * u, -0.03f * u)
        val hand = Offset(chest.x + side * 0.09f * u, chest.y - 0.07f * u - reach)
        drawLine(FurDark, shoulder, elbow, strokeWidth = 0.055f * u, cap = StrokeCap.Round)
        drawLine(Fur, elbow, hand, strokeWidth = 0.048f * u, cap = StrokeCap.Round)
        drawOval(Face.darker(0.1f), hand - Offset(0.028f * u, 0.02f * u), Size(0.056f * u, 0.04f * u))
    }
    // Head tipped back a little while the page is high.
    val head = chest + Offset(-0.005f * u, -0.21f * u)
    rotate(-10f * height, pivot = head) { monkeyHead(head, blink = blinking(p, 6.2f)) }
    rotate(360f * toss, pivot = page) { scanPage(page - Offset(0.08f * u, 0.1f * u), c, sin(p * 40f)) }
}

/** The build and clothes of a walking or running figure; [height] is a share of the strip's height. */
private class Figure(val height: Float, val top: Color, val bottom: Color, val hair: Color, val skirt: Boolean = false, val skin: Color = Skin)

/**
 * A person seen from the side, facing right, standing at [feetX]. Legs and arms swing with [phase] (radians);
 * [run] goes from 0, a walk, to 1, a flat-out run; [lean] tips the body forward (degrees); [reach] holds the near arm
 * out ahead (0 to 1) instead of letting it swing. [extras] draws on top, in the leaning body's frame.
 */
private fun DrawScope.figure(
    feetX: Float,
    f: Figure,
    phase: Float,
    run: Float,
    lean: Float,
    reach: Float = 0f,
    extras: DrawScope.(head: Offset, neck: Offset, hand: Offset, h: Float) -> Unit = { _, _, _, _ -> }
) {
    val u = size.height
    val ground = GROUND * u
    val h = f.height * u
    val hip = Offset(feetX, ground - 0.46f * h - abs(sin(phase)) * 0.015f * h * (1f + run))
    drawOval(Color.Black.copy(alpha = 0.14f), Offset(feetX - 0.2f * h, ground - 0.03f * u), Size(0.4f * h, 0.05f * u))
    val stride = (0.13f + 0.15f * run) * h
    fun leg(at: Float, tone: Color) {
        // The foot lifts while it swings forward and stays down while it pushes back.
        val foot = Offset(feetX + sin(at) * stride, ground - 0.02f * h - maxOf(cos(at), 0f) * (0.03f + 0.1f * run) * h)
        val knee = Offset((hip.x + foot.x) / 2f + (0.05f + 0.05f * run) * h, (hip.y + foot.y) / 2f)
        if (f.skirt) {
            drawLine(f.skin, Offset(foot.x, ground - 0.13f * h), foot, strokeWidth = 0.05f * h, cap = StrokeCap.Round)
        } else {
            drawLine(tone, hip, knee, strokeWidth = 0.085f * h, cap = StrokeCap.Round)
            drawLine(tone, knee, foot, strokeWidth = 0.07f * h, cap = StrokeCap.Round)
        }
        drawRoundRect(Tyre, foot - Offset(0.03f * h, 0.03f * h), Size(0.12f * h, 0.05f * h), CornerRadius(0.02f * h))
    }
    leg(phase + PI.toFloat(), f.bottom.darker(0.2f))
    leg(phase, f.bottom)
    if (f.skirt) {
        val sway = sin(phase) * 0.03f * h
        drawPath(
            Path().apply {
                moveTo(hip.x - 0.08f * h, hip.y - 0.02f * h)
                lineTo(hip.x + 0.08f * h, hip.y - 0.02f * h)
                lineTo(feetX + 0.15f * h + sway, ground - 0.1f * h)
                lineTo(feetX - 0.14f * h + sway, ground - 0.1f * h)
                close()
            },
            Brush.verticalGradient(listOf(f.bottom.lighter(0.12f), f.bottom.darker(0.25f)), startY = hip.y, endY = ground)
        )
    }
    rotate(lean, pivot = hip) {
        val neck = hip + Offset(0f, -0.32f * h)
        val shoulder = neck + Offset(0f, 0.05f * h)
        fun arm(at: Float, tone: Color, reaching: Float): Offset {
            val down = Offset(sin(at) * (0.1f + 0.1f * run) * h, (0.25f - 0.08f * run) * h)
            val out = Offset(0.27f * h, 0.02f * h + sin(at * 2f) * 0.01f * h)
            val hand = shoulder + Offset(down.x + (out.x - down.x) * reaching, down.y + (out.y - down.y) * reaching)
            val bend = run * (1f - reaching) * 0.04f * h
            val elbow = Offset((shoulder.x + hand.x) / 2f - bend, (shoulder.y + hand.y) / 2f + bend)
            drawLine(tone, shoulder, elbow, strokeWidth = 0.06f * h, cap = StrokeCap.Round)
            drawLine(tone, elbow, hand, strokeWidth = 0.05f * h, cap = StrokeCap.Round)
            drawCircle(f.skin, 0.03f * h, hand)
            return hand
        }
        arm(phase, f.top.darker(0.28f), 0f)
        drawLine(
            Brush.verticalGradient(listOf(f.top.lighter(0.15f), f.top.darker(0.2f)), startY = neck.y, endY = hip.y),
            hip + Offset(0f, -0.04f * h), neck + Offset(0f, 0.06f * h), strokeWidth = 0.17f * h, cap = StrokeCap.Round
        )
        val hand = arm(phase + PI.toFloat(), f.top.darker(0.1f), reach)
        val head = neck + Offset(0.015f * h, -0.085f * h)
        drawCircle(f.skin, 0.09f * h, head)
        drawArc(f.hair, 160f, 190f, true, head - Offset(0.095f * h, 0.1f * h), Size(0.19f * h, 0.17f * h))
        drawCircle(Color(0xFF2A1A12), 0.012f * h, head + Offset(0.045f * h, -0.005f * h))
        extras(head, neck, hand, h)
    }
}

/** An old lady walking slowly to the right: grey bun, glasses, a shawl over a long skirt, leaning on her stick. */
internal fun DrawScope.oldLady(x: Float, p: Float) {
    val u = size.height
    val ground = GROUND * u
    val lady = Figure(0.66f, top = Color(0xFF8E6BAE), bottom = Color(0xFFB5475B), hair = Color(0xFFD9DADF), skirt = true)
    val wood = Color(0xFF6B4A2E)
    figure(x + 0.3f * u, lady, phase = p * 2f * PI.toFloat() * 11f, run = 0f, lean = 13f, reach = 0.55f) { head, neck, hand, h ->
        drawCircle(lady.hair, 0.045f * h, head + Offset(-0.1f * h, -0.03f * h))
        drawCircle(DarkMetal, 0.03f * h, head + Offset(0.05f * h, -0.005f * h), style = Stroke(0.008f * h))
        // The end of the shawl hanging down her back.
        drawLine(lady.top.lighter(0.25f), neck + Offset(-0.06f * h, 0.05f * h), neck + Offset(-0.1f * h, 0.27f * h), strokeWidth = 0.05f * h, cap = StrokeCap.Round)
        // The stick: its crook in her hand, its foot on the ground ahead of her.
        val grip = hand + Offset(-0.01f * h, -0.03f * h)
        drawLine(wood, grip, Offset(hand.x + 0.05f * h, ground), strokeWidth = 0.024f * h, cap = StrokeCap.Round)
        drawLine(wood, grip, grip + Offset(-0.05f * h, 0f), strokeWidth = 0.024f * h, cap = StrokeCap.Round)
    }
}

/** A child running flat out to the right, mouth open. */
private fun DrawScope.kid(feetX: Float, p: Float, shirt: Color) {
    val child = Figure(0.46f, top = shirt, bottom = Denim, hair = Color(0xFF2B2118))
    figure(feetX, child, phase = p * 2f * PI.toFloat() * 16f, run = 1f, lean = 14f) { head, _, _, h ->
        drawCircle(Color(0xFF7A2E2E), 0.022f * h, head + Offset(0.05f * h, 0.04f * h))
    }
}

/** A tan dog bounding to the right: legs galloping in pairs, ear and tongue flapping, tail up and wagging. */
private fun DrawScope.dog(x: Float, p: Float) {
    val u = size.height
    val ground = GROUND * u
    val coat = Color(0xFFC98A4B)
    val dark = coat.darker(0.3f)
    val phase = p * 2f * PI.toFloat() * 14f
    val wag = sin(phase * 1.5f) * 0.04f * u
    val body = Offset(x + 0.3f * u, ground - 0.2f * u - abs(sin(phase)) * 0.03f * u)
    drawOval(Color.Black.copy(alpha = 0.14f), Offset(body.x - 0.22f * u, ground - 0.03f * u), Size(0.46f * u, 0.05f * u))
    fun leg(from: Offset, at: Float, tone: Color) {
        val paw = Offset(from.x + sin(at) * 0.09f * u, ground - 0.015f * u - maxOf(cos(at), 0f) * 0.05f * u)
        val joint = Offset((from.x + paw.x) / 2f - 0.02f * u, (from.y + paw.y) / 2f)
        drawLine(tone, from, joint, strokeWidth = 0.042f * u, cap = StrokeCap.Round)
        drawLine(tone, joint, paw, strokeWidth = 0.034f * u, cap = StrokeCap.Round)
    }
    val rearHip = body + Offset(-0.14f * u, 0.02f * u)
    val frontHip = body + Offset(0.13f * u, 0.02f * u)
    leg(rearHip, phase + 0.7f, dark)
    leg(frontHip, phase + PI.toFloat() + 0.7f, dark)
    drawLine(coat, body + Offset(-0.19f * u, -0.03f * u), body + Offset(-0.29f * u, -0.13f * u + wag), strokeWidth = 0.03f * u, cap = StrokeCap.Round)
    val head = body + Offset(0.24f * u, -0.1f * u)
    drawLine(coat, body + Offset(0.15f * u, -0.03f * u), head, strokeWidth = 0.08f * u, cap = StrokeCap.Round)
    drawOval(
        Brush.verticalGradient(listOf(coat.lighter(0.18f), coat.darker(0.15f)), startY = body.y - 0.08f * u, endY = body.y + 0.08f * u),
        body - Offset(0.21f * u, 0.075f * u), Size(0.42f * u, 0.15f * u)
    )
    leg(rearHip, phase, coat)
    leg(frontHip, phase + PI.toFloat(), coat)
    // Head: snout, nose, eye, a floppy ear and the tongue out.
    drawLine(Color(0xFFE5677A), head + Offset(0.07f * u, 0.035f * u), head + Offset(0.075f * u, 0.075f * u + wag * 0.3f), strokeWidth = 0.02f * u, cap = StrokeCap.Round)
    drawCircle(coat, 0.07f * u, head)
    drawRoundRect(coat.lighter(0.22f), head + Offset(0.03f * u, -0.015f * u), Size(0.095f * u, 0.058f * u), CornerRadius(0.025f * u))
    drawCircle(Tyre, 0.015f * u, head + Offset(0.118f * u, 0.002f * u))
    drawCircle(Color(0xFF2A1A12), 0.011f * u, head + Offset(0.03f * u, -0.028f * u))
    drawLine(dark, head + Offset(-0.03f * u, -0.05f * u), head + Offset(-0.08f * u, 0.01f * u + wag * 0.5f), strokeWidth = 0.042f * u, cap = StrokeCap.Round)
}

/** A child running away to the right with a dog bounding after them. */
internal fun DrawScope.dogChase(x: Float, p: Float) {
    dog(x, p)
    kid(x + 1.3f * size.height, p, Color(0xFFF2B33D))
}

/** A child running off clutching a stolen sweet and their mother running after them with a stick/belan raised in hand. */
internal fun DrawScope.mumChase(x: Float, p: Float) {
    val u = size.height
    val mum = Figure(0.72f, top = Color(0xFFD32F2F), bottom = Color(0xFFC2185B), hair = Color(0xFF1B1C20))
    val phase = p * 2f * PI.toFloat() * 11f
    figure(x + 0.28f * u, mum, phase, run = 0.88f, lean = 14f, reach = 0.95f) { head, neck, hand, h ->
        val fly = sin(phase * 1.3f) * 0.035f * h
        drawLine(mum.hair, head + Offset(-0.07f * h, -0.02f * h), head + Offset(-0.24f * h, 0.04f * h + fly), strokeWidth = 0.042f * h, cap = StrokeCap.Round)
        // White jasmine flowers (Gajra) along hair braid
        repeat(3) { i ->
            val gx = head.x - 0.10f * h - i * 0.045f * h
            val gy = head.y + 0.005f * h + i * 0.015f * h + fly * (0.3f + i * 0.2f)
            drawCircle(Color.White, 0.014f * h, Offset(gx, gy))
        }
        // Forehead vermilion bindi
        drawCircle(Color(0xFFD32F2F), 0.012f * h, head + Offset(0.05f * h, -0.01f * h))

        // Fluttering saree pallu with gold border trailing in the chase
        val pallu = neck + Offset(-0.05f * h, 0.06f * h)
        drawPath(
            Path().apply {
                moveTo(pallu.x, pallu.y)
                quadraticTo(pallu.x - 0.15f * h, pallu.y - 0.08f * h + fly, pallu.x - 0.32f * h, pallu.y + 0.06f * h - fly)
            },
            Color(0xFFE5AD43), style = Stroke(width = 0.04f * h, cap = StrokeCap.Round)
        )
        drawPath(
            Path().apply {
                moveTo(pallu.x, pallu.y + 0.02f * h)
                quadraticTo(pallu.x - 0.15f * h, pallu.y - 0.06f * h + fly, pallu.x - 0.32f * h, pallu.y + 0.08f * h - fly)
            },
            Color(0xFFFFD54F), style = Stroke(width = 0.015f * h, cap = StrokeCap.Round)
        )

        // Wooden stick / rolling pin (belan / danda) held high in mother's raised outstretched hand!
        val stickAngle = sin(phase * 1.5f) * 0.04f * h
        val stickStart = hand + Offset(-0.02f * h, 0.02f * h)
        val stickEnd = hand + Offset(0.12f * h, -0.16f * h + stickAngle)
        drawLine(
            Color(0xFF8D5B28),
            stickStart,
            stickEnd,
            strokeWidth = 0.028f * h,
            cap = StrokeCap.Round
        )
        drawCircle(Color(0xFF5D3A1A), 0.022f * h, stickStart)
        drawCircle(Color(0xFF5D3A1A), 0.022f * h, stickEnd)
    }

    // Naughty child running flat out ahead clutching stolen round golden laddu sweet
    val child = Figure(0.46f, top = Color(0xFF0288D1), bottom = Denim, hair = Color(0xFF1B1C20))
    val kidPhase = p * 2f * PI.toFloat() * 16f
    figure(x + 1.18f * u, child, phase = kidPhase, run = 1f, lean = 16f) { head, _, hand, h ->
        drawCircle(Color(0xFF7A2E2E), 0.024f * h, head + Offset(0.05f * h, 0.04f * h))
        drawCircle(Color(0xFFFFB300), 0.035f * h, hand + Offset(0.04f * h, 0.02f * h))
        drawCircle(Color(0xFFFFE082), 0.018f * h, hand + Offset(0.03f * h, 0.01f * h))
    }
}

/** A zombie shuffling to the right, slowly: arms out, one leg dragging, head lolling. */
internal fun DrawScope.zombie(x: Float, p: Float, c: ScenePalette) {
    val u = size.height
    val ground = GROUND * u
    val skin = Color(0xFF8DBB6B)
    val shade = skin.darker(0.3f)
    val shirt = Color(0xFF6C7C90)
    val trousers = Color(0xFF3B3F52)
    val step = p * 2f * PI.toFloat() * 9f
    // Each step lurches the body forward and down a little.
    val lurch = sin(step)
    val middle = x + 0.3f * u
    val hip = Offset(middle, ground - 0.36f * u + abs(lurch) * 0.012f * u)
    drawOval(Color.Black.copy(alpha = 0.15f), Offset(middle - 0.17f * u, ground - 0.03f * u), Size(0.36f * u, 0.06f * u))
    // Legs: the far one drags stiff behind, the near one takes the short steps.
    val dragFoot = Offset(middle - 0.11f * u - lurch * 0.02f * u, ground - 0.02f * u)
    drawLine(trousers.darker(0.2f), hip + Offset(-0.03f * u, 0f), dragFoot, strokeWidth = 0.075f * u, cap = StrokeCap.Round)
    drawRoundRect(Tyre, dragFoot - Offset(0.035f * u, 0.03f * u), Size(0.11f * u, 0.05f * u), CornerRadius(0.02f * u))
    val knee = hip + Offset(0.05f * u + lurch * 0.03f * u, 0.17f * u)
    val foot = Offset(middle + 0.07f * u + lurch * 0.06f * u, ground - 0.02f * u - maxOf(lurch, 0f) * 0.03f * u)
    drawLine(trousers, hip + Offset(0.03f * u, 0f), knee, strokeWidth = 0.08f * u, cap = StrokeCap.Round)
    drawLine(trousers, knee, foot, strokeWidth = 0.07f * u, cap = StrokeCap.Round)
    drawRoundRect(Tyre, foot - Offset(0.03f * u, 0.03f * u), Size(0.12f * u, 0.05f * u), CornerRadius(0.02f * u))
    // Body leaning forward, in a torn shirt.
    rotate(9f + lurch * 3f, pivot = hip) {
        val neck = hip + Offset(0f, -0.3f * u)
        val torso = Path().apply {
            moveTo(hip.x - 0.085f * u, neck.y + 0.02f * u)
            lineTo(hip.x + 0.085f * u, neck.y + 0.02f * u)
            lineTo(hip.x + 0.09f * u, hip.y + 0.03f * u)
            // Ragged hem.
            lineTo(hip.x + 0.05f * u, hip.y - 0.01f * u)
            lineTo(hip.x + 0.02f * u, hip.y + 0.045f * u)
            lineTo(hip.x - 0.02f * u, hip.y)
            lineTo(hip.x - 0.05f * u, hip.y + 0.04f * u)
            lineTo(hip.x - 0.09f * u, hip.y)
            close()
        }
        drawPath(torso, Brush.verticalGradient(listOf(shirt.lighter(0.15f), shirt.darker(0.3f)), startY = neck.y, endY = hip.y))
        drawLine(shirt.darker(0.45f), neck + Offset(-0.03f * u, 0.12f * u), neck + Offset(0.02f * u, 0.17f * u), strokeWidth = 0.012f * u, cap = StrokeCap.Round)
        drawCircle(skin.darker(0.1f), 0.022f * u, neck + Offset(0.04f * u, 0.2f * u))
        // Arms straight out ahead, hands hanging, bobbing out of step with each other.
        for (side in listOf(0f, 1f)) {
            val bob = sin(step + side * 1.6f) * 0.02f * u
            val shoulder = neck + Offset(0.03f * u, 0.07f * u + side * 0.04f * u)
            val wrist = shoulder + Offset(0.27f * u, 0.01f * u + bob)
            val tone = if (side == 0f) shade else skin
            drawLine(if (side == 0f) shirt.darker(0.25f) else shirt, shoulder, shoulder + Offset(0.12f * u, bob * 0.4f), strokeWidth = 0.065f * u, cap = StrokeCap.Round)
            drawLine(tone, shoulder + Offset(0.12f * u, bob * 0.4f), wrist, strokeWidth = 0.045f * u, cap = StrokeCap.Round)
            for (finger in 0..2) {
                drawLine(tone, wrist, wrist + Offset(0.035f * u, (finger - 0.3f) * 0.025f * u + 0.02f * u), strokeWidth = 0.014f * u, cap = StrokeCap.Round)
            }
        }
        // Head: lolling to one side, thin hair, one wide eye and one drooping, a crooked stitched mouth.
        val head = neck + Offset(0.035f * u, -0.085f * u)
        rotate(lurch * 7f + 6f, pivot = neck) {
            drawOval(Brush.radialGradient(listOf(skin.lighter(0.2f), skin, shade), center = head - Offset(0.03f * u, 0.04f * u), radius = 0.17f * u), head - Offset(0.095f * u, 0.105f * u), Size(0.19f * u, 0.21f * u))
            drawArc(Color(0xFF2B2E36), 185f, 150f, true, head - Offset(0.098f * u, 0.115f * u), Size(0.19f * u, 0.14f * u))
            drawCircle(shade, 0.035f * u, head + Offset(0.04f * u, -0.01f * u))
            if (blinking(p, 11f)) {
                drawLine(Color(0xFF2A1A12), head + Offset(0.018f * u, -0.01f * u), head + Offset(0.062f * u, -0.01f * u), strokeWidth = 0.009f * u, cap = StrokeCap.Round)
            } else {
                drawCircle(Color(0xFFFFF7D6), 0.027f * u, head + Offset(0.04f * u, -0.01f * u))
                drawCircle(Color(0xFF2A1A12), 0.01f * u, head + Offset(0.05f * u, -0.008f * u))
            }
            drawCircle(shade, 0.022f * u, head + Offset(-0.02f * u, 0f))
            drawLine(Color(0xFF2A1A12), head + Offset(-0.035f * u, -0.002f * u), head + Offset(-0.005f * u, 0.004f * u), strokeWidth = 0.01f * u, cap = StrokeCap.Round)
            val mouth = head + Offset(-0.01f * u, 0.055f * u)
            drawLine(Color(0xFF3A2A2A), mouth, mouth + Offset(0.075f * u, -0.008f * u), strokeWidth = 0.012f * u, cap = StrokeCap.Round)
            for (stitch in 0..2) {
                val at = mouth + Offset(0.015f * u + stitch * 0.022f * u, -0.002f * u - stitch * 0.002f * u)
                drawLine(Color(0xFF3A2A2A), at - Offset(0f, 0.012f * u), at + Offset(0f, 0.012f * u), strokeWidth = 0.007f * u)
            }
            drawLine(shade, head + Offset(0.075f * u, -0.06f * u), head + Offset(0.055f * u, -0.035f * u), strokeWidth = 0.008f * u, cap = StrokeCap.Round)
        }
    }
}
