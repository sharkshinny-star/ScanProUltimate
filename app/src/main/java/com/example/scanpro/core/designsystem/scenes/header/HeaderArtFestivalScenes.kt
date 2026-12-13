@file:Suppress("unused")

package com.example.scanpro.core.designsystem.scenes.header

import androidx.compose.foundation.layout.width
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// ---------------------------------------------------------------------------
// SNAKE BOAT REGATTA (CHUNDAN VALLAM)
// Raised ornate stern, tapered bow, rhythmic surge impulse, and singing lead.
// ---------------------------------------------------------------------------

internal fun DrawScope.regatta(p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch) {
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

internal fun DrawScope.arm(root: Offset, hand: Offset, color: Color, s: SceneScratch, bend: Float, width: Float) {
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

internal fun DrawScope.procession(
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

internal fun DrawScope.taperedBone(a: Offset, b: Offset, ra: Float, rb: Float, color: Color, s: SceneScratch) {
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
