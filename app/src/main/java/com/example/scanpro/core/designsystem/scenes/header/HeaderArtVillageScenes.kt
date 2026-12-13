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
// MAKAR SANKRANTI KITE DUEL (PATANG BAZI)
// Rooftop children operating spinning charkhi spool, fighter kites dipping
// and tangling in mid-air in an aerial kite-cutting duel.
// ---------------------------------------------------------------------------

internal fun DrawScope.kiteDuelScene(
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

internal fun DrawScope.dabbawalaRide(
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

internal fun DrawScope.camelCaravanWalk(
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

internal fun DrawScope.villagePostmanRide(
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
// KAMBALA BUFFALO MUD RACE (TULU NADU WATER SPRINT)
// A pair of mighty black water buffaloes sprinting through flooded paddy mud,
// kicking up rooster-tail spray plumes, led by an athletic jockey on a hydro-plane board.
// ---------------------------------------------------------------------------

internal fun DrawScope.kambalaMudRace(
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
