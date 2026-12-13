@file:Suppress("unused")

package com.example.scanpro.core.designsystem.scenes.header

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
// INDIAN BULLOCK CART (BAIL GADI)
// A pair of white humped Zebu bullocks with painted curved horns and brass bells,
// pulling a wooden spoked cart loaded with golden straw, farmer holding reins.
// ---------------------------------------------------------------------------

internal fun DrawScope.bullockCartWalk(
    p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cadence = p * 6.5f
    // Gentle vertical creak & rocking of the cart as it rolls over village dirt tracks
    val cartBob = sin(TAU * cadence * 2f) * 0.9f
    placed(0f, 0f) {
        // Bullocks leading at front (x = 55f)
        placed(55f, 0f) {
            bullockPair(cadence, p, palette, dark, s)
        }
        // Cart and farmer behind (x = -40f)
        placed(-40f, cartBob) {
            bullockCart(cadence, p, palette, dark, s)
        }
        // Heavy carved wooden yoke connecting cart tongue to bullock withers
        line(Art.teakDark, -12f, -18f + cartBob, 58f, -28f, 3.2f)
        line(Art.teakLight, -12f, -19f + cartBob, 58f, -29f, 1.2f)
        // Braided leather reins running from farmer's hands to bullock bridles / nose-rings
        val reinSag = sin(TAU * cadence) * 1.5f
        curve(s, rgba(Art.teakDark, 0.75f), Pens.fine) {
            moveTo(-10f, -32f + cartBob); q(22f, -22f + reinSag, 68f, -33f)
            moveTo(-10f, -32f + cartBob); q(24f, -20f + reinSag, 76f, -31f)
        }
    }
}

private fun DrawScope.bullockPair(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    // Far-side bullock (slightly darker shadow tone, turquoise horns, staggered stride)
    placed(-12f, -4f, 0.94f) {
        indianBullock(cadence + 0.35f, p, far = true, hornColor = Art.jade, s = s)
    }
    // Near-side bullock (vermilion horns)
    placed(0f, 0f, 1.0f) {
        indianBullock(cadence, p, far = false, hornColor = Art.crimson, s = s)
    }
}

private fun DrawScope.indianBullock(
    cadence: Float, p: Float, far: Boolean, hornColor: Color, s: SceneScratch,
) {
    val cycle = fract(cadence)
    val bodyBob = -0.7f + 0.7f * cos(TAU * cycle * 2f)
    val headNod = sin(TAU * cycle) * 3.0f

    val coat = if (far) Art.bullockGrey else Art.bullockWhite
    val coatShade = if (far) Art.bullockDark else Art.bullockGrey

    // Ground shadow & hoof dust kickup
    ellipse(rgba(Art.charcoal, if (far) 0.12f else 0.18f), 0f, 0.8f, 28f, 3.4f)
    if (fract(cadence * 2f) < 0.35f) {
        drawCircle(rgba(Art.strawGold, if (far) 0.18f else 0.28f), 1.8f, o(-14f, 0f))
        drawCircle(rgba(Art.strawGold, if (far) 0.18f else 0.28f), 1.8f, o(16f, 0f))
    }

    // Far legs
    bullockLeg(-14f, cadence + 0.5f, s, front = false, far = true)
    bullockLeg(16f, cadence, s, front = true, far = true)

    placed(0f, bodyBob) {
        // Muscular torso and barrel chest
        curve(s, coat) {
            moveTo(-22f, -22f); q(-14f, -32f, 2f, -30f)
            // Iconic Zebu hump (hump rises high above withers with muscular curvature)
            q(8f, -43f, 13f, -43f); q(18f, -41f, 18f, -30f)
            // Neck and powerful chest
            lineTo(26f, -28f); q(27f, -12f, 15f, -10f)
            // Belly and flank
            lineTo(-15f, -10f); q(-24f, -12f, -22f, -22f); close()
        }
        // Shadow underneath flanks and shoulder definition
        curve(s, coatShade) {
            moveTo(-18f, -12f); q(0f, -16f, 18f, -11f); lineTo(14f, -10f); lineTo(-15f, -10f); close()
        }
        // Shoulder muscle line
        curve(s, coatShade, Pens.fine) {
            moveTo(14f, -30f); q(18f, -22f, 14f, -14f)
        }

        // Swaying braided tail with dark tufted tip
        val tailSway = sin(TAU * cadence * 1.5f) * 4.5f
        curve(s, coatShade, Pens.small) {
            moveTo(-22f, -22f); q(-27f, -15f, -25f + tailSway, -6f)
        }
        drawOval(Art.charcoal, o(-26.5f + tailSway, -6f), Size(3.6f, 6.5f))

        // Flapping broad dewlap (throat skin fold characteristic of Indian Zebu cattle)
        curve(s, coatShade) {
            moveTo(16f, -26f); q(25f, -18f, 21f, -11f); q(15f, -14f, 16f, -22f); close()
        }

        // Head and neck with nodding motion
        placed(20f, -27f, 1f, headNod) {
            // Muzzle and cheek
            curve(s, coat) {
                moveTo(-3f, -5f); q(4f, -11f, 12f, -8f)
                lineTo(19f, -1f); q(17f, 5.5f, 10f, 4.5f)
                lineTo(-2f, 3f); close()
            }
            // Dark muzzle and pinkish nostrils puffing faint warm breath
            drawOval(Art.charcoal, o(13.5f, -3f), Size(6.5f, 5.5f))
            drawCircle(Art.skinLight, 1.2f, o(18f, -1f))
            // Expressive gentle bovine eye with white highlight
            drawOval(Color.White, o(7f, -7.5f), Size(3.6f, 2.4f))
            drawCircle(Art.charcoal, 1.3f, o(8.6f, -6.5f))
            drawCircle(Color.White, 0.45f, o(9.0f, -6.9f))

            // Drooping soft ear that flicks with motion
            val earFlap = sin(TAU * cadence * 2f) * 2.5f
            curve(s, coatShade) {
                moveTo(3f, -6f); q(-2f, -3f, -5f, 2f + earFlap); q(0f, 0f, 3f, -3f); close()
            }

            // Majestic curved lyre horns painted bright festival color with shining brass finials
            curve(s, hornColor, Pens.medium) {
                moveTo(6f, -9f); q(3f, -21f, 9.5f, -28f)
            }
            drawCircle(Art.gold, 1.5f, o(9.6f, -28.2f))
            line(Art.goldLight, 7.5f, -23f, 9.2f, -27f, 1.0f)

            // Embroidered neck collar with jingling brass bells (Ghungroo)
            curve(s, Art.crimson, Pens.bold) {
                moveTo(-2f, -1f); q(4f, 6.5f, 8f, 4.5f)
            }
            line(Art.goldLight, -1f, 0f, 7f, 5.0f, 1.1f)
            // Jingling brass bells with chime arcs
            repeat(3) { b ->
                val bx = b * 3.8f
                val by = 3.2f + b * 1.0f
                val bSwing = sin(TAU * cadence * 2f + b) * 1.8f
                drawCircle(Art.brass, 1.8f, o(bx + bSwing, by))
                drawCircle(Art.goldLight, 0.8f, o(bx + bSwing - 0.4f, by - 0.4f))
            }
        }
    }

    // Near legs
    bullockLeg(-14f, cadence, s, front = false, far = false)
    bullockLeg(16f, cadence + 0.5f, s, front = true, far = false)
}

private fun DrawScope.bullockLeg(
    hipX: Float, cadence: Float, s: SceneScratch, front: Boolean, far: Boolean,
) {
    val q = fract(cadence)
    val support = 0.58f
    val inAir = q > support
    val t = if (inAir) (q - support) / (1f - support) else q / support
    val footX = hipX + if (inAir) mix(-8f, 10f, ease(t)) else mix(10f, -8f, t)
    val footY = if (inAir) -4.5f * sin(PI.toFloat() * t) else 0f

    val hip = o(hipX, -14f)
    val foot = o(footX, footY)
    val dX = foot.x - hip.x; val dY = foot.y - hip.y
    val raw = sqrt(dX * dX + dY * dY).coerceAtLeast(0.001f)
    val d = min(raw, 15.5f)
    val l1 = 8.2f; val l2 = 8.2f
    val along = (l1 * l1 - l2 * l2 + d * d) / (2f * d)
    val rise = sqrt(max(0f, l1 * l1 - along * along))
    val dir = if (front) 1f else -1f
    val knee = o(hip.x + dX / raw * along + dir * dY / raw * rise, hip.y + dY / raw * along - dir * dX / raw * rise)

    val coat = if (far) Art.bullockGrey else Art.bullockWhite
    curve(s, coat, Stroke(3.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)) {
        moveTo(hip.x, hip.y); lineTo(knee.x, knee.y); lineTo(foot.x, foot.y - 1.8f)
    }
    // Black split cloven hoof with fetlock hair
    placed(foot.x, foot.y) {
        drawOval(Art.hoof, o(-2.4f, -2.6f), Size(4.8f, 3.0f))
        line(Art.charcoal, 0f, -2.6f, 0f, -0.2f, 0.7f) // split cleft
    }
}

private fun DrawScope.bullockCart(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    // Massive 12-spoke wooden wheels with rotating carved spokes & iron rim
    val wheelRadius = 20f
    val wheelCenterY = -wheelRadius
    val wheelRotation = (p * 360f * 3.5f) % 360f

    // Far wheel (partially obscured)
    placed(5f, wheelCenterY, 0.92f, wheelRotation) {
        cartWheel(far = true, s = s)
    }

    // Heavy wooden cart bed floor with cross-beams
    box(Art.teakDark, -48f, -25f, 62f, 4.8f, 1.2f)
    line(Art.teakLight, -48f, -25.5f, 14f, -25.5f, 1.1f)
    // Slatted side railings (Pata)
    repeat(6) { i ->
        val postX = -46f + i * 11.5f
        line(Art.teak, postX, -25f, postX, -39f, 2.6f)
    }
    line(Art.teakLight, -48f, -39f, 14f, -39f, 2.4f)
    line(Art.teakDark, -48f, -32f, 14f, -32f, 1.5f)

    // Suspended earthen clay water pot (Matka) in rope cradle under the cart
    val potSway = sin(TAU * cadence + 0.5f) * 2f
    placed(-30f, -20f) {
        line(Art.teakDark, 0f, 0f, potSway, 7f, 1.0f)
        drawCircle(Art.chestnut, 3.4f, o(potSway, 9f))
        drawCircle(Art.chestnutLight, 1.2f, o(potSway - 0.8f, 8f))
    }

    // Swinging hurricane kerosene lantern from rear stake
    val lanternSway = sin(TAU * cadence * 1.5f) * 3f
    placed(-46f, -38f) {
        line(Art.charcoal, 0f, 0f, lanternSway, 6f, 0.9f)
        box(Art.brass, lanternSway - 2.5f, 6f, 5f, 6f, 0.6f)
        drawCircle(if (dark) Art.sun else Art.goldLight, 1.4f, o(lanternSway, 9f))
    }

    // Golden straw / hay bales piled high on cart bed with loose dangling strands
    curve(s, Art.strawGold) {
        moveTo(-47f, -25f); q(-48f, -46f, -30f, -50f)
        q(-10f, -56f, 2f, -50f); q(14f, -46f, 12f, -25f); close()
    }
    curve(s, Art.strawDark, Pens.fine) {
        moveTo(-44f, -30f); q(-25f, -45f, 8f, -30f)
        moveTo(-38f, -40f); q(-15f, -51f, 2f, -40f)
        moveTo(-28f, -47f); q(-10f, -53f, -2f, -47f)
    }
    // Loose golden straw stalks fluttering in the breeze
    repeat(6) { st ->
        val stX = -42f + st * 9f
        val stWave = sin(TAU * p * 5f + st) * 2.0f
        line(Art.strawGold, stX, -26f, stX - 3f + stWave, -20f, 1.0f)
    }
    // Securing criss-cross ropes tied over hay
    line(Art.teakDark, -40f, -25f, -15f, -52f, 1.2f)
    line(Art.teakDark, -15f, -52f, 8f, -25f, 1.2f)

    // Farmer (Kisan) seated at front of cart
    placed(12f, -25f) {
        farmerOnCart(cadence, p, s)
    }

    // Near wooden wheel
    placed(-14f, wheelCenterY, 1.0f, wheelRotation) {
        cartWheel(far = false, s = s)
    }
}

private fun DrawScope.cartWheel(far: Boolean, s: SceneScratch) {
    val r = 20f
    val rimCol = if (far) Art.teakDark else Art.teak
    val ironCol = if (far) Art.charcoal else Art.hoof

    // Outer iron tire band with iron rim studs
    drawCircle(ironCol, r, Offset.Zero, style = Stroke(2.0f))
    repeat(12) { st ->
        val sta = st * TAU / 12f
        drawCircle(Art.chrome, 0.7f, o(cos(sta) * (r - 0.9f), sin(sta) * (r - 0.9f)))
    }
    // Wooden felloe ring
    drawCircle(rimCol, r - 1.4f, Offset.Zero, style = Stroke(2.4f))
    drawCircle(Art.teakLight, r - 2.5f, Offset.Zero, style = Stroke(0.7f))

    // 12 carved tapered wooden spokes radiating from center hub
    repeat(12) { i ->
        val ang = i * TAU / 12f
        line(if (far) Art.teakDark else Art.teakLight, cos(ang) * 4f, sin(ang) * 4f, cos(ang) * (r - 2f), sin(ang) * (r - 2f), 1.8f)
    }

    // Heavy wooden axle hub with iron binding rings and linchpin
    drawCircle(Art.teakDark, 5.2f, Offset.Zero)
    drawCircle(Art.brass, 3.4f, Offset.Zero)
    drawCircle(Art.charcoal, 1.6f, Offset.Zero)
    line(Art.chrome, -2.6f, 0f, 2.6f, 0f, 1.0f)
}

private fun DrawScope.farmerOnCart(cadence: Float, p: Float, s: SceneScratch) {
    val sway = sin(TAU * cadence * 2f) * 1.3f

    // Legs draped over front board
    line(Art.pearl, 0f, 0f, 4f, 8f, 3.6f)
    line(Art.pearlShade, 4f, 8f, 4f, 15f, 3.2f)
    drawOval(Art.skinDark, o(3f, 14f), Size(4.2f, 2.6f))

    // Torso in white/cream kurta
    placed(0f, 0f, 1f, sway) {
        curve(s, Art.pearl) {
            moveTo(-4f, 0f); lineTo(4f, 0f); lineTo(5f, -14f); lineTo(-5f, -14f); close()
        }
        line(Art.pearlShade, -4f, -14f, 0f, -4f, 1.1f)

        // Arm holding bamboo driving rod (Pachhedi/Satta) with whipcord
        line(Art.pearl, 2f, -12f, 8f, -6f, 2.8f)
        drawCircle(Art.skin, 1.5f, o(8f, -6f))
        line(Art.gold, 8f, -6f, 19f, -19f, 1.3f)
        // Whipcord lash flicking dynamically
        val lashWave = sin(TAU * cadence * 2f) * 2.5f
        curve(s, Art.teakDark, Pens.fine) {
            moveTo(19f, -19f); q(22f, -24f + lashWave, 26f, -22f + lashWave)
        }

        // Head and vibrant turban (Pagdi)
        placed(0f, -16f) {
            drawPath(Shapes.rowerFace, Art.skin)
            drawCircle(Art.charcoal, 0.9f, o(2.5f, -1f))
            // Curled rustic moustache
            curve(s, Art.charcoal) {
                moveTo(1f, 1.5f); q(4.5f, 1f, 6.8f, 3.8f); lineTo(1f, 2.5f); close()
            }
            // Saffron/Red Indian Turban with layered folds
            curve(s, Art.saffron) {
                moveTo(-5f, -3f); q(-7f, -10f, 0f, -13f); q(7f, -10f, 5f, -3f); close()
            }
            curve(s, Art.crimson, Pens.small) {
                moveTo(-4f, -5f); q(0f, -10f, 4f, -5f)
                moveTo(-3f, -8f); q(0f, -12f, 3f, -8f)
            }
            // Fluttering turban tail (shamla) catching the slipstream
            val shamlaWave = sin(TAU * p * 5f) * 2.5f
            curve(s, Art.saffron) {
                moveTo(-5f, -5f); q(-9f, -3f + shamlaWave, -12f, 5f + shamlaWave); lineTo(-7f, 5f); close()
            }
        }
    }
}

// ---------------------------------------------------------------------------
// INDIAN STATE TRANSPORT / PRIVATE HIGHWAY BUS
// Vibrant classic Indian bus with roof luggage carrier, open windows with
// passengers, driver steering, "HORN OK PLEASE" painted back, and exhaust rings.
// ---------------------------------------------------------------------------

internal fun DrawScope.indianBusRide(
    p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cadence = p * 12f
    // Rhythmic highway chassis bounce over asphalt expansion joints
    val roadBounce = sin(TAU * cadence) * 1.1f
    val pitch = sin(TAU * cadence * 0.5f) * 0.5f

    placed(0f, roadBounce, 1f, pitch) {
        indianBusBody(cadence, p, palette, dark, s)
    }
    // Exhaust pipe smoke puffs trailing from rear bumper
    repeat(5) { i ->
        val smokeAge = fract(p * 7f + i * 0.20f)
        val sx = -78f - smokeAge * 50f
        val sy = -8f - smokeAge * 12f
        val sr = 2.5f + smokeAge * 7.5f
        val sAlpha = (1f - smokeAge) * (if (dark) 0.35f else 0.48f)
        drawCircle(rgba(Art.dieselSmoke, sAlpha), sr, o(sx, sy))
        drawCircle(rgba(Color.White, sAlpha * 0.5f), sr * 0.5f, o(sx - 1f, sy - 1f))
    }
}

private fun DrawScope.indianBusBody(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val busW = 148f
    val busH = 46f
    val busLeft = -74f
    val busBottom = -11f
    val busTop = busBottom - busH

    // Ground shadow beneath bus
    ellipse(rgba(Art.charcoal, 0.35f), 0f, 0.5f, 76f, 4.0f)

    // Wheels: Front wheel at x = 40f, Rear dual wheel at x = -44f
    val wheelRadius = 11.5f
    val wheelCenterY = -wheelRadius
    val wheelRotation = (p * 360f * 8f) % 360f

    // Main bus body shell: Rounded rectangular aerodynamic coachwork
    box(Art.busRed, busLeft, busTop, busW, busH, 4f)
    // Lower skirt accent band (Marigold Yellow / Cream)
    box(Art.busYellow, busLeft, busBottom - 14f, busW, 14f, 2f)
    // Decorative tricolour speed pinstripes along the body side
    line(Color.White, busLeft, busBottom - 14f, busLeft + busW, busBottom - 14f, 1.4f)
    line(Art.saffron, busLeft + 15f, busBottom - 8f, busLeft + busW - 6f, busBottom - 8f, 1.2f)
    line(Art.leaf, busLeft + 15f, busBottom - 6f, busLeft + busW - 6f, busBottom - 6f, 1.2f)

    // Rear painted classic Indian vehicle signage: "HORN OK PLEASE"
    placed(busLeft + 6f, busBottom - 26f) {
        box(Color.White, -3f, -9f, 18f, 8f, 1.2f)
        line(Art.crimson, 0f, -5f, 12f, -5f, 1.2f)
    }

    // Front windshield visor and curved cab
    curve(s, Art.busYellow) {
        moveTo(busLeft + busW - 4f, busTop); lineTo(busLeft + busW + 5f, busTop + 6f)
        lineTo(busLeft + busW, busTop + 14f); lineTo(busLeft + busW - 10f, busTop); close()
    }
    // Front chrome radiator grille and bumper
    box(Art.chrome, busLeft + busW - 2f, busBottom - 18f, 4f, 14f, 1f)
    repeat(4) { g ->
        line(Art.charcoal, busLeft + busW - 1f, busBottom - 16f + g * 3f, busLeft + busW + 2f, busBottom - 16f + g * 3f, 1.0f)
    }
    // Twin shining headlights with chrome bezels
    drawCircle(Art.chrome, 3.2f, o(busLeft + busW + 1f, busBottom - 10f))
    drawCircle(Art.sun, 2.2f, o(busLeft + busW + 1f, busBottom - 10f))
    drawCircle(Color.White, 1.0f, o(busLeft + busW + 0.5f, busBottom - 10.5f))

    // Dangling black cloth tassel / nimbu-mirchi talisman to ward off evil eye
    val tasselSway = sin(TAU * p * 6f) * 2.5f
    line(Art.charcoal, busLeft + busW, busBottom - 4f, busLeft + busW + tasselSway, busBottom + 3f, 1.2f)
    drawCircle(Art.leaf, 1.0f, o(busLeft + busW + tasselSway, busBottom + 1f))
    drawCircle(Art.crimson, 1.0f, o(busLeft + busW + tasselSway, busBottom + 3f))

    // Windows & Passengers
    busWindowsAndPassengers(busLeft, busTop, busW, p, s)

    // Roof Luggage Carrier (heavy metal rack loaded with trunks, bags, bedrolls)
    busRoofLuggage(busLeft + 10f, busTop, busW - 30f, p, s)

    // Access ladder on rear corner
    repeat(6) { ld ->
        val ly = busTop + 6f + ld * 6f
        line(Art.chrome, busLeft + 2f, ly, busLeft + 8f, ly, 1.2f)
    }
    line(Art.chrome, busLeft + 2f, busTop + 4f, busLeft + 2f, busBottom - 2f, 1.4f)
    line(Art.chrome, busLeft + 8f, busTop + 4f, busLeft + 8f, busBottom - 2f, 1.4f)

    // Wheels
    placed(40f, wheelCenterY, 1f, wheelRotation) {
        busWheel(s)
    }
    placed(-44f, wheelCenterY, 1f, wheelRotation) {
        busWheel(s)
    }
}

private fun DrawScope.busWindowsAndPassengers(
    busLeft: Float, busTop: Float, busW: Float, p: Float, s: SceneScratch,
) {
    val winY = busTop + 14f
    val winH = 17f
    val winW = 20f

    // Windshield (Front driver window)
    val frontWinX = busLeft + busW - 26f
    box(Art.charcoal, frontWinX, winY, 22f, winH, 2f)
    drawRect(rgba(Art.waterLight, 0.45f), o(frontWinX + 1f, winY + 1f), Size(20f, winH - 2f))
    // Bus Driver in uniform with angled horizontal steering wheel
    placed(frontWinX + 12f, winY + winH - 2f) {
        drawCircle(Art.navyBlue, 3.2f, o(0f, -11f))
        drawPath(Shapes.rowerFace, Art.skin)
        drawCircle(Art.navyBlue, 3.0f, o(0f, -14f))
        line(Art.gold, -2f, -12.5f, 2f, -12.5f, 0.8f)
        val steerWobble = sin(TAU * p * 3f) * 12f
        line(Art.navyBlue, -2f, -8f, 5f, -6f, 1.8f)
        placed(6f, -6f, 1f, steerWobble) {
            line(Art.charcoal, -4f, 0f, 4f, 0f, 1.6f)
            drawCircle(Art.chrome, 1.0f, Offset.Zero)
        }
    }

    // 4 Passenger Windows along the side
    repeat(4) { wIdx ->
        val wx = busLeft + 14f + wIdx * 25f
        box(Art.charcoal, wx, winY, winW, winH, 1.5f)
        drawRect(rgba(Art.waterLight, 0.35f), o(wx + 1f, winY + 1f), Size(winW - 2f, winH - 2f))
        line(Art.chrome, wx + 1f, winY + winH * 0.45f, wx + winW - 1f, winY + winH * 0.45f, 0.9f)
        line(Art.chrome, wx + 1f, winY + winH * 0.70f, wx + winW - 1f, winY + winH * 0.70f, 0.9f)

        placed(wx + winW * 0.5f, winY + winH - 1f) {
            when (wIdx) {
                0 -> {
                    // Elder reading newspaper
                    drawCircle(Art.skinDark, 3.5f, o(0f, -11f))
                    drawCircle(Art.pearl, 3.8f, o(0f, -13f))
                    box(Color.White, -6f, -10f, 12f, 8f, 0.5f)
                    line(Art.charcoal, -4f, -7f, 4f, -7f, 0.7f)
                    line(Art.charcoal, -4f, -5f, 4f, -5f, 0.7f)
                }
                1 -> {
                    // Woman with vibrant saffron/coral dupatta
                    drawCircle(Art.skinLight, 3.4f, o(0f, -10.5f))
                    curve(s, Art.coral) {
                        moveTo(-4f, -7f); q(-6f, -14f, 0f, -15f); q(6f, -14f, 4f, -7f); close()
                    }
                    drawCircle(Art.gold, 0.7f, o(2.5f, -9.5f))
                }
                2 -> {
                    // Cheerful boy with fluttering red scarf/handkerchief out the window
                    drawCircle(Art.skin, 3.2f, o(0f, -10f))
                    drawCircle(Art.hair, 3.0f, o(0f, -12f))
                    line(Art.skin, 1f, -6f, 6f, -3f, 1.6f)
                    val scarfWave = sin(TAU * p * 7f) * 2f
                    curve(s, Art.crimson) {
                        moveTo(6f, -3f); q(10f, -5f + scarfWave, 14f, -2f + scarfWave)
                        lineTo(12f, 1f); close()
                    }
                }
                3 -> {
                    // Commuter holding overhead strap
                    drawCircle(Art.skinDeep, 3.4f, o(0f, -11f))
                    drawCircle(Art.hair, 3.2f, o(0f, -13f))
                    line(Art.charcoal, -2f, -16f, -2f, -10f, 1.0f)
                    line(Art.skin, -2f, -14f, 0f, -8f, 1.6f)
                }
            }
        }
    }
}

private fun DrawScope.busRoofLuggage(
    rackLeft: Float, busTop: Float, rackW: Float, p: Float, s: SceneScratch,
) {
    val rackY = busTop - 1f
    val railH = 7f
    line(Art.chrome, rackLeft, rackY - railH, rackLeft + rackW, rackY - railH, 1.4f)
    repeat(8) { r ->
        val rx = rackLeft + r * (rackW / 7f)
        line(Art.chrome, rx, rackY, rx, rackY - railH, 1.1f)
    }

    // Heavy travel luggage stacked securely on roof
    box(Art.slate, rackLeft + 6f, rackY - 9f, 18f, 8f, 1.2f)
    line(Art.chrome, rackLeft + 6f, rackY - 5f, rackLeft + 24f, rackY - 5f, 0.8f)
    box(Art.navyBlue, rackLeft + 28f, rackY - 8f, 16f, 7f, 1.0f)
    box(Art.crimsonDark, rackLeft + 30f, rackY - 14f, 12f, 6f, 1.0f)
    drawOval(Art.khaki, o(rackLeft + 48f, rackY - 7f), Size(15f, 6.5f))
    line(Art.charcoal, rackLeft + 52f, rackY - 7f, rackLeft + 52f, rackY - 0.5f, 0.9f)
    line(Art.charcoal, rackLeft + 58f, rackY - 7f, rackLeft + 58f, rackY - 0.5f, 0.9f)
    box(Art.teak, rackLeft + 66f, rackY - 9f, 14f, 8f, 1.0f)
    line(Art.teakLight, rackLeft + 66f, rackY - 5f, rackLeft + 80f, rackY - 5f, 0.8f)

    // Nylon tying ropes zigzagging across luggage
    curve(s, Art.saffron, Pens.fine) {
        moveTo(rackLeft + 4f, rackY); lineTo(rackLeft + 16f, rackY - 10f)
        lineTo(rackLeft + 36f, rackY - 15f); lineTo(rackLeft + 54f, rackY - 8f)
        lineTo(rackLeft + 72f, rackY - 10f); lineTo(rackLeft + 82f, rackY)
    }
}

private fun DrawScope.busWheel(s: SceneScratch) {
    val r = 11.5f
    drawCircle(Art.tyreRubber, r, Offset.Zero)
    drawCircle(Art.charcoal, r - 2.2f, Offset.Zero)
    drawCircle(Art.chrome, r - 3.8f, Offset.Zero)
    drawCircle(Art.slateDark, r - 5.5f, Offset.Zero)
    drawCircle(Art.busRed, 3.2f, Offset.Zero)
    repeat(6) { n ->
        val na = n * TAU / 6f
        drawCircle(Art.chrome, 0.8f, o(cos(na) * 4.4f, sin(na) * 4.4f))
    }
}

// ---------------------------------------------------------------------------
// INDIAN FARM TRACTOR WITH TROLLEY (MAHINDRA / SWARAJ STYLE)
// Heavy farm tractor with big chevron rear tires, farmer in turban,
// puffing exhaust stack, pulling a steel trolley packed with cheerful villagers.
// ---------------------------------------------------------------------------

internal fun DrawScope.tractorTrolleyRide(
    p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val cadence = p * 10f
    val chugBounce = sin(TAU * cadence) * 1.3f
    val trolleyPitch = sin(TAU * cadence + 0.6f) * 0.9f

    placed(0f, 0f) {
        // Tractor leading at front (x = 35f)
        placed(35f, chugBounce) {
            farmTractor(cadence, p, palette, dark, s)
        }
        // Heavy steel trolley behind (x = -55f)
        placed(-55f, chugBounce + trolleyPitch) {
            farmTrolley(cadence, p, palette, dark, s)
        }
        // Heavy steel U-drawbar hitch, coupling pin, and safety chains
        line(Art.charcoal, -18f, -12f + chugBounce, 14f, -14f + chugBounce, 3.4f)
        drawCircle(Art.chrome, 2.4f, o(-2f, -13f + chugBounce))
        // Safety chain sag
        curve(s, Art.charcoal, Pens.fine) {
            moveTo(-16f, -11f + chugBounce); q(-2f, -8f + chugBounce, 12f, -13f + chugBounce)
        }
    }
}

private fun DrawScope.farmTractor(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    ellipse(rgba(Art.charcoal, 0.35f), 0f, 0.5f, 34f, 3.2f)

    val rearR = 19f
    val frontR = 10f
    val rearY = -rearR
    val frontY = -frontR
    val rearRot = (p * 360f * 5.2f) % 360f
    val frontRot = (p * 360f * 9.8f) % 360f

    // Dust roostertail kicked up behind giant rear tire
    if (fract(cadence * 1.5f) < 0.45f) {
        val dAge = fract(cadence * 1.5f) / 0.45f
        drawCircle(rgba(Art.strawGold, (1f - dAge) * 0.35f), 2f + dAge * 4.5f, o(-30f - dAge * 12f, -3f - dAge * 6f))
    }

    // Heavy cast-iron counterweight bumper slabs stacked on front nose
    box(Art.charcoal, 27f, -22f, 5.5f, 10f, 1.0f)
    repeat(3) { b ->
        line(Art.gunMetal, 27f, -21f + b * 3f, 32.5f, -21f + b * 3f, 1.0f)
    }

    // Front axle beam & kingpin steering tie-rod
    line(Art.charcoal, 16f, frontY, 26f, frontY, 2.8f)
    drawCircle(Art.chrome, 1.8f, o(22f, frontY))

    // Tractor engine hood (iconic Mahindra red with chrome branding strip)
    box(Art.tractorRed, -4f, -33f, 32f, 17f, 3f)
    line(Art.chrome, -4f, -25f, 28f, -25f, 1.4f) // chrome branding trim
    line(Art.tractorRedDark, -4f, -22f, 28f, -22f, 1.2f)

    // Exposed cylinder engine block with cast cooling ribs under hood
    box(Art.gunMetal, 2f, -20f, 14f, 8f, 0.8f)
    repeat(4) { cb ->
        line(Art.charcoal, 4f + cb * 3f, -20f, 4f + cb * 3f, -13f, 1.0f)
    }

    // Front radiator grille with horizontal cooling louvers
    box(Art.chrome, 26f, -32f, 3.8f, 15f, 1.2f)
    repeat(5) { g ->
        val gy = -30f + g * 2.6f
        line(Art.charcoal, 27f, gy, 29f, gy, 1.0f)
    }

    // Round chrome headlamps with bright glowing beam
    drawCircle(Art.chrome, 2.6f, o(27.5f, -29f))
    drawCircle(Art.sun, 2.0f, o(27.5f, -29f))
    drawCircle(Color.White, 0.9f, o(27.0f, -29.5f))
    // Night forward beam
    if (dark) {
        curve(s, rgba(Art.sun, 0.20f)) {
            moveTo(28f, -29f); lineTo(80f, -40f); lineTo(80f, -10f); close()
        }
    }

    // Indian Tricolour flag fluttering on front antenna mast
    line(Art.chrome, 26f, -33f, 26f, -46f, 1.2f)
    drawCircle(Art.gold, 1.0f, o(26f, -46f))
    val flagWave = sin(TAU * p * 6f) * 1.6f
    curve(s, Art.saffron) {
        moveTo(26f, -46f); lineTo(35f, -46f + flagWave); lineTo(35f, -43f + flagWave); lineTo(26f, -43f); close()
    }
    curve(s, Color.White) {
        moveTo(26f, -43f); lineTo(35f, -43f + flagWave); lineTo(35f, -40f + flagWave); lineTo(26f, -40f); close()
    }
    drawCircle(Art.navyBlue, 0.7f, o(30.5f, -41.5f + flagWave))
    curve(s, Art.leaf) {
        moveTo(26f, -40f); lineTo(35f, -40f + flagWave); lineTo(35f, -37f + flagWave); lineTo(26f, -37f); close()
    }

    // Rear curved fender mudguard wrapping over the giant tire
    curve(s, Art.tractorRed) {
        moveTo(-27f, -19f); q(-27f, -39f, -4f, -39f); q(15f, -39f, 15f, -22f)
        lineTo(11f, -22f); q(11f, -35f, -4f, -35f); q(-23f, -35f, -23f, -19f); close()
    }
    // Rear red safety reflector & white pillion grab handle
    drawCircle(Art.crimson, 1.2f, o(-26f, -24f))
    line(Color.White, -10f, -39f, -2f, -39f, 1.2f)

    // Air cleaner intake bowl on hood
    drawCircle(Art.chrome, 2.0f, o(12f, -35f))
    line(Art.charcoal, 12f, -33f, 12f, -35f, 1.4f)

    // High vertical exhaust stack with clattering flapper cap & diesel smoke puffs
    line(Art.charcoal, 18f, -33f, 18f, -50f, 2.6f)
    box(Art.gunMetal, 16.5f, -48f, 3.2f, 8f, 0.8f) // muffler heat shield
    val capPop = abs(sin(TAU * cadence * 2f)) * 28f
    placed(18f, -50f, 1f, -capPop) {
        line(Art.charcoal, -1f, 0f, 4.5f, 0f, 1.6f)
    }
    // Multi-phase diesel smoke puffs with darker soot core
    repeat(4) { sm ->
        val smAge = fract(cadence * 0.7f + sm * 0.25f)
        val smX = 18f - smAge * 28f
        val smY = -51f - smAge * 16f
        val smR = 1.8f + smAge * 6.5f
        val smAlpha = (1f - smAge) * (if (dark) 0.32f else 0.48f)
        drawCircle(rgba(Art.dieselSmoke, smAlpha), smR, o(smX, smY))
        drawCircle(rgba(Art.charcoal, smAlpha * 0.5f), smR * 0.45f, o(smX, smY))
    }

    // Farmer driving the tractor
    placed(-4f, -35f) {
        tractorFarmer(cadence, p, s)
    }

    // 3-Spoke tractor steering wheel & steering column
    line(Art.charcoal, 8f, -33f, 2f, -42f, 2.2f)
    placed(2f, -42f, 1f, -20f) {
        line(Art.charcoal, -4.5f, 0f, 4.5f, 0f, 2.6f)
        drawCircle(Art.chrome, 1.2f, Offset.Zero)
    }
    // Gear shift lever with round knob
    line(Art.chrome, -1f, -34f, 1f, -39f, 1.2f)
    drawCircle(Art.charcoal, 1.1f, o(1f, -39f))

    // Giant agricultural rear wheel with angled V-chevron traction lugs
    placed(-12f, rearY, 1f, rearRot) {
        tractorRearWheel(rearR, s)
    }

    // Front steering wheel
    placed(22f, frontY, 1f, frontRot) {
        tractorFrontWheel(frontR, s)
    }
}

private fun DrawScope.tractorFarmer(cadence: Float, p: Float, s: SceneScratch) {
    val bodySway = sin(TAU * cadence) * 1.6f

    // Spring-cushioned tractor bucket seat
    box(Art.charcoal, -6f, 0f, 11f, 2.8f, 1.0f)
    line(Art.chrome, -1f, 2.8f, -1f, 5.5f, 1.8f) // suspension spring

    placed(0f, 0f, 1f, bodySway) {
        // Torso in white/cream kurta
        curve(s, Art.pearl) {
            moveTo(-4f, 0f); lineTo(4f, 0f); lineTo(5f, -15f); lineTo(-5f, -15f); close()
        }
        // Arms gripping the steering wheel firmly
        line(Art.pearl, 2f, -12f, 7f, -8f, 2.6f)
        drawCircle(Art.skin, 1.4f, o(7f, -8f))

        // Head, rustic curled moustache, and vibrant mustard/saffron turban
        placed(0f, -17f) {
            drawPath(Shapes.rowerFace, Art.skin)
            drawCircle(Art.charcoal, 0.9f, o(2.5f, -1f))
            curve(s, Art.charcoal) {
                moveTo(0f, 1.5f); q(4.5f, 0.5f, 7f, 3.8f); lineTo(0f, 2.5f); close()
            }
            // Traditional Indian turban with layered cloth folds
            curve(s, Art.mustardYellow) {
                moveTo(-5.5f, -2f); q(-8.5f, -9f, 0f, -13.5f); q(8.5f, -9f, 5.5f, -2f); close()
            }
            curve(s, Art.fieldGreen) {
                moveTo(-2f, -13.5f); lineTo(3f, -13.5f); lineTo(5.5f, -20f); lineTo(-4.5f, -20f); close()
            }
            line(Art.goldLight, -3f, -17f, 4f, -17f, 0.9f)
            // Long fluttering turban tail (shamla) catching the slipstream
            val shamlaWave = sin(TAU * p * 6f) * 2.8f
            curve(s, Art.mustardYellow) {
                moveTo(-5f, -4f); q(-9f, -1f + shamlaWave, -14f, 8f + shamlaWave); lineTo(-9f, 8f); close()
            }
        }
    }
}

private fun DrawScope.tractorRearWheel(r: Float, s: SceneScratch) {
    // Heavy rubber tire casing
    drawCircle(Art.tyreRubber, r, Offset.Zero)
    drawCircle(Art.charcoal, r - 3.4f, Offset.Zero)

    // 12 authentic angled V-chevron agricultural traction lugs
    repeat(12) { i ->
        val ang = i * TAU / 12f
        val cosA = cos(ang); val sinA = sin(ang)
        val cosB = cos(ang + 0.16f); val sinB = sin(ang + 0.16f)
        line(Art.charcoal, cosA * (r - 3.2f), sinA * (r - 3.2f), cosB * r, sinB * r, 2.8f)
        line(Art.tyreRubber, cosA * (r - 3.2f), sinA * (r - 3.2f), cosB * (r - 0.5f), sinB * (r - 0.5f), 1.6f)
    }

    // Heavy yellow steel rim with cast wheel weights & 6 chrome lug bolts
    drawCircle(Art.busYellow, r - 4.8f, Offset.Zero)
    drawCircle(Art.tractorRed, r - 8.0f, Offset.Zero)
    drawCircle(Art.charcoal, 3.2f, Offset.Zero)
    repeat(6) { b ->
        val ba = b * TAU / 6f
        drawCircle(Art.chrome, 1.0f, o(cos(ba) * 5.4f, sin(ba) * 5.4f))
    }
}

private fun DrawScope.tractorFrontWheel(r: Float, s: SceneScratch) {
    drawCircle(Art.tyreRubber, r, Offset.Zero)
    drawCircle(Art.charcoal, r - 2.2f, Offset.Zero)
    // Deep center rib for directional steering in loose soil
    drawCircle(Art.tyreRubber, r - 1.2f, Offset.Zero, style = Stroke(0.9f))
    drawCircle(Art.busYellow, r - 3.5f, Offset.Zero)
    drawCircle(Art.charcoal, 2.4f, Offset.Zero)
    repeat(4) { b ->
        val ba = b * TAU / 4f
        drawCircle(Art.chrome, 0.9f, o(cos(ba) * 3.4f, sin(ba) * 3.4f))
    }
}

private fun DrawScope.farmTrolley(
    cadence: Float, p: Float, palette: ScenePalette, dark: Boolean, s: SceneScratch,
) {
    val trW = 76f
    val trH = 19f
    val trLeft = -38f
    val trBottom = -12f
    val trTop = trBottom - trH

    ellipse(rgba(Art.charcoal, 0.35f), 0f, 0.5f, 42f, 3.4f)

    // Corrugated green steel cargo bed with vertical stiffener channels
    box(Art.fieldGreen, trLeft, trTop, trW, trH, 2.2f)
    repeat(9) { r ->
        val rx = trLeft + 5f + r * 8.0f
        line(rgba(Art.charcoal, 0.35f), rx, trTop + 1f, rx, trBottom - 1f, 1.3f)
    }
    // Wooden upper side-extension planks (Phatte)
    line(Art.teakLight, trLeft, trTop, trLeft + trW, trTop, 2.4f)

    // Sugarcane stalks & wheat straw spilling over the edges
    repeat(11) { hz ->
        val hx = trLeft + 4f + hz * 6.5f
        line(Art.mustardYellow, hx, trBottom, hx + 4f, trBottom - 6f, 1.5f)
        line(Art.strawGold, hx - 2f, trTop, hx + 3f, trTop - 4f, 1.2f)
    }

    // Lower safety hazard bar with yellow/black diagonal safety chevrons
    box(Art.charcoal, trLeft, trBottom - 2f, trW, 4f, 0.5f)
    repeat(12) { ch ->
        val chx = trLeft + 3f + ch * 6f
        line(Art.mustardYellow, chx, trBottom + 2f, chx + 3f, trBottom - 2f, 1.2f)
    }

    // Cheerful villagers riding in the trolley
    trolleyVillagers(trLeft, trTop, trW, p, s)

    // Tandem axle wheels with leaf spring suspension packs
    val trWheelR = 10.5f
    val trWheelY = -trWheelR
    val trWheelRot = (p * 360f * 9.2f) % 360f

    // Leaf spring suspension assemblies over wheels
    line(Art.charcoal, -22f, trTop + trH + 2f, -2f, trTop + trH + 2f, 2.0f)
    line(Art.charcoal, 2f, trTop + trH + 2f, 22f, trTop + trH + 2f, 2.0f)

    placed(-12f, trWheelY, 1f, trWheelRot) {
        tractorFrontWheel(trWheelR, s)
    }
    placed(12f, trWheelY, 1f, trWheelRot) {
        tractorFrontWheel(trWheelR, s)
    }
}

private fun DrawScope.trolleyVillagers(
    trLeft: Float, trTop: Float, trW: Float, p: Float, s: SceneScratch,
) {
    // 1. Village Elder (Dada-ji) at the rear: white beard, turban, brass chai kulhad
    placed(trLeft + trW - 12f, trTop + 1f) {
        drawCircle(Art.skinDark, 3.6f, o(0f, -11f))
        drawCircle(Art.pearl, 4.0f, o(0f, -13f)) // turban
        // White beard
        curve(s, Art.pearl) {
            moveTo(-2.5f, -9f); q(0f, -4f, 2.5f, -9f); close()
        }
        curve(s, Art.navyBlue) {
            moveTo(-4f, 0f); lineTo(4f, 0f); lineTo(4f, -8f); lineTo(-4f, -8f); close()
        }
        // Brass chai kulhad / walking stick
        box(Art.brass, -8f, -7f, 6f, 8f, 1.0f)
        drawCircle(Art.goldLight, 1.2f, o(-5f, -8f))
    }

    // 2. Energetic young village boy standing up and waving a pennant/flag joyfully!
    val waveArm = sin(TAU * p * 6f) * 20f
    placed(trLeft + trW - 30f, trTop + 1f) {
        drawCircle(Art.skin, 3.5f, o(0f, -11f))
        drawCircle(Art.hair, 3.4f, o(0f, -13f))
        curve(s, Art.saffron) {
            moveTo(-4f, 0f); lineTo(4f, 0f); lineTo(4f, -8f); lineTo(-4f, -8f); close()
        }
        placed(-4f, -8f, 1f, -25f + waveArm) {
            line(Art.saffron, 0f, 0f, -5f, -9f, 2.2f)
            drawCircle(Art.skin, 1.3f, o(-5f, -9f))
            // Small waving flag
            line(Art.teakDark, -5f, -9f, -5f, -18f, 1.0f)
            curve(s, Art.saffron) {
                moveTo(-5f, -18f); lineTo(-1f, -16f); lineTo(-5f, -14f); close()
            }
        }
        placed(4f, -8f, 1f, 25f - waveArm) {
            line(Art.saffron, 0f, 0f, 5f, -8f, 2.2f)
            drawCircle(Art.skin, 1.3f, o(5f, -8f))
        }
    }

    // 3. Village woman in vibrant coral/magenta dupatta with golden border fluttering in wind
    placed(trLeft + 24f, trTop + 1f) {
        drawCircle(Art.skinLight, 3.4f, o(0f, -10.5f))
        curve(s, Art.coral) {
            moveTo(-4f, 0f); lineTo(4f, 0f); lineTo(3f, -7f); lineTo(-3f, -7f); close()
        }
        val dupattaWave = sin(TAU * p * 5f) * 3.5f
        curve(s, Art.mustardYellow) {
            moveTo(-3f, -7f); q(-8f, -12f + dupattaWave, -15f, -6f + dupattaWave)
            lineTo(-13f, -3f); close()
        }
        // Gold earrings & bangles glinting
        drawCircle(Art.gold, 0.8f, o(3f, -10f))
        drawCircle(Art.gold, 0.8f, o(-3.5f, -4f))
    }

    // 4. Little child sitting on the tailgate with feet dangling and swinging happily
    placed(trLeft + 10f, trTop + 1f) {
        drawOval(Art.khaki, o(-2f, -5f), Size(12f, 7f))
        drawCircle(Art.skin, 2.9f, o(2f, -11f))
        drawCircle(Art.hair, 2.8f, o(2f, -13f))
        curve(s, Art.tractorRed) {
            moveTo(-1f, -4f); lineTo(5f, -4f); lineTo(4f, -9f); lineTo(0f, -9f); close()
        }
        // Dangling little legs swinging back and forth
        val legSwing = sin(TAU * p * 4f) * 12f
        placed(1f, 2f, 1f, legSwing) {
            line(Art.skin, 0f, 0f, 0f, 7f, 1.8f)
            drawCircle(Art.skin, 1.0f, o(0f, 7f))
        }
        placed(4f, 2f, 1f, -legSwing) {
            line(Art.skin, 0f, 0f, 0f, 7f, 1.8f)
            drawCircle(Art.skin, 1.0f, o(0f, 7f))
        }
    }
}
