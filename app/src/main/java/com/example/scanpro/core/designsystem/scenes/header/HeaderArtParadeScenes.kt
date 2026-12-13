@file:Suppress("unused")

package com.example.scanpro.core.designsystem.scenes.header

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// ---------------------------------------------------------------------------
// ARMY MARCHING CONTINGENT, MILITARY TANK & BRASS BAND
// Indian Army marching contingent with main battle tank bringing up the rear,
// soldiers with service rifles and gleaming bayonets, drum major, and brass band.
// ---------------------------------------------------------------------------

internal fun DrawScope.armyMarch(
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

internal fun DrawScope.rosette(petal: Color, center: Color, r: Float) {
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

internal fun DrawScope.kathakaliPerformance(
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
