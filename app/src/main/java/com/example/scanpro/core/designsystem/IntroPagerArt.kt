package com.example.scanpro.core.designsystem

import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import androidx.compose.ui.graphics.StrokeJoin

/*
 * Pictures for the three intro pages (Scan, Files, PDF tools) and the "Allow access" screen (2026-12-11, owner: the
 * old ones, a wooden desk with flat bills, looked dated and too dark in dark mode). Same rules as IntroArt.kt: each
 * scene is drawn in Compose on its own soft gradient, reads in light and dark themes, and only a scan line, a pulse or
 * a highlight moves (nothing moves with animations off). Decoration only, so none of the text-like bars is translated.
 */

private val Indigo = Color(0xFF3B47D6)
private val Violet = Color(0xFF7A5BE0)
private val Teal = Color(0xFF14B88A)
private val Amber = Color(0xFFF2A33A)
private val Coral = Color(0xFFE5533D)

/** Soft gradient backdrop with two blurred colour blobs; [dark] picks the deep variant. */
private fun DrawScope.drawBackdrop(dark: Boolean, a: Color, b: Color) {
    val top = if (dark) Color(0xFF151A2E) else Color(0xFFEDEFFF)
    val bottom = if (dark) Color(0xFF0E111C) else Color(0xFFF7F9FC)
    drawRect(Brush.verticalGradient(listOf(top, bottom)))
    val blob = if (dark) 0.22f else 0.18f
    drawCircle(Brush.radialGradient(listOf(a.copy(alpha = blob), Color.Transparent), Offset(size.width * 0.15f, size.height * 0.25f), size.width * 0.6f), size.width * 0.6f, Offset(size.width * 0.15f, size.height * 0.25f))
    drawCircle(Brush.radialGradient(listOf(b.copy(alpha = blob), Color.Transparent), Offset(size.width * 0.9f, size.height * 0.75f), size.width * 0.55f), size.width * 0.55f, Offset(size.width * 0.9f, size.height * 0.75f))
}

private fun DrawScope.cardColours(dark: Boolean) = if (dark) Color(0xFF232A40) to Color(0xFF3A4264) else Color.White to Color(0xFFDDE1EE)

// [clear] of the three pictures: the height at the top, under the status bar and Skip, that only the backdrop fills.

/** Page 1: a phone with a page on its screen under blue brackets and a scan line, a "found edges" tick floating beside it. */
@Composable
fun ScanIntroArt(modifier: Modifier = Modifier, dark: Boolean = false, clear: Dp = 0.dp) {
    val beamLoop = loop("introScan")
    Canvas(modifier.fillMaxSize().clipToBounds()) {
        val beam = beamLoop()
        drawBackdrop(dark, Indigo, Teal)
        inset(0f, clear.toPx(), 0f, 0f) {
            val phoneH = size.height * 0.86f
            val phoneW = min(phoneH * 0.5f, size.width * 0.5f)
            val phone = Rect(Offset(size.width / 2f - phoneW / 2f, size.height * 0.07f), Size(phoneW, phoneH))
            rotate(-4f, phone.center) {
                drawPhone(phone) { screen ->
                    drawRect(Color(0xFF2E333C), screen.topLeft, screen.size)
                    val page = Rect(Offset(screen.left + screen.width * 0.1f, screen.top + screen.height * 0.13f), Size(screen.width * 0.8f, screen.width * 0.8f * 1.3f))
                    drawBill(page)
                    drawScanBeam(page, beam, if (dark) 1.5f else 1f)
                    drawBrackets(page.inflate(screen.width * 0.04f), screen.width * 0.12f, screen.width * 0.025f, ScanBlue)
                    val shutter = Offset(screen.center.x, screen.bottom - screen.width * 0.16f)
                    drawCircle(Color.White, screen.width * 0.1f, shutter)
                    drawCircle(Color(0xFF2E333C), screen.width * 0.08f, shutter, style = Stroke(screen.width * 0.012f))
                }
            }
            // Floating chips: a green tick ("edges found") and a clean page, either side of the phone.
            val r = size.height * 0.085f
            val tick = Offset(phone.left - r * 0.6f, size.height * 0.32f + (beam - 0.5f) * r * 0.5f)
            drawCircle(Color.Black.copy(alpha = if (dark) 0.35f else 0.12f), r * 1.1f, tick + Offset(0f, r * 0.18f))
            drawCircle(Teal, r, tick)
            val check = Path().apply {
                moveTo(tick.x - r * 0.42f, tick.y + r * 0.02f); lineTo(tick.x - r * 0.1f, tick.y + r * 0.34f); lineTo(tick.x + r * 0.46f, tick.y - r * 0.32f)
            }
            drawPath(check, Color.White, style = Stroke(r * 0.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            val (card, edge) = cardColours(dark)
            val sheet = Rect(Offset(phone.right - r * 0.2f, size.height * 0.5f - (beam - 0.5f) * r * 0.4f), Size(r * 1.7f, r * 2.2f))
            drawPaperShadow(sheet, r * 0.12f, if (dark) 0.3f else 0.1f)
            drawRoundRect(card, sheet.topLeft, sheet.size, CornerRadius(r * 0.15f))
            drawRoundRect(edge, sheet.topLeft, sheet.size, CornerRadius(r * 0.15f), style = Stroke(r * 0.04f))
            for (i in 0 until 5) drawRoundRect(if (i == 0) Indigo else InkFaint, Offset(sheet.left + r * 0.22f, sheet.top + r * (0.3f + i * 0.34f)), Size(r * (if (i == 0) 0.7f else 1.26f - (i % 2) * 0.3f), r * 0.12f), CornerRadius(r))
        }
    }
}

/** Page 2: a search bar, folder tabs and a fan of documents, one lit by a moving highlight. */
@Composable
fun FilesIntroArt(modifier: Modifier = Modifier, dark: Boolean = false, clear: Dp = 0.dp) {
    val pulse = loop("introFiles", 2_800)
    Canvas(modifier.fillMaxSize().clipToBounds()) {
        val t = pulse()
        drawBackdrop(dark, Violet, Indigo)
        inset(0f, clear.toPx(), 0f, 0f) {
            val (card, edge) = cardColours(dark)
            val w = size.width
            val h = size.height
            // Search bar.
            val bar = Rect(Offset(w * 0.12f, h * 0.08f), Size(w * 0.76f, h * 0.13f))
            drawPaperShadow(bar, h * 0.012f, if (dark) 0.3f else 0.08f)
            drawRoundRect(card, bar.topLeft, bar.size, CornerRadius(bar.height / 2f))
            drawRoundRect(edge, bar.topLeft, bar.size, CornerRadius(bar.height / 2f), style = Stroke(2f))
            val lens = Offset(bar.left + bar.height * 0.55f, bar.center.y - bar.height * 0.04f)
            drawCircle(Indigo, bar.height * 0.17f, lens, style = Stroke(bar.height * 0.07f))
            drawLine(Indigo, lens + Offset(bar.height * 0.12f, bar.height * 0.12f), lens + Offset(bar.height * 0.26f, bar.height * 0.26f), bar.height * 0.07f, StrokeCap.Round)
            drawRoundRect(if (dark) Color(0xFF8E94C8) else InkSoft, Offset(bar.left + bar.height * 1.05f, bar.center.y - bar.height * 0.07f), Size(bar.width * 0.34f, bar.height * 0.14f), CornerRadius(bar.height))
            // Folder tabs.
            val tabs = listOf(Indigo, Teal, Amber, Violet)
            val tabW = w * 0.17f
            tabs.forEachIndexed { i, colour ->
                val x = w * 0.12f + i * (tabW + w * 0.027f)
                val lift = if (i == 0) h * 0.01f * (1f - t) else 0f
                drawRoundRect(colour.copy(alpha = if (i == 0) 1f else 0.55f), Offset(x, h * 0.27f - lift), Size(tabW, h * 0.09f), CornerRadius(h * 0.02f))
            }
            // Fan of three documents.
            val docW = min(w * 0.34f, h * 0.38f)
            val docH = docW * 1.3f
            val baseY = h * 0.4f
            listOf(-11f, 0f, 11f).forEachIndexed { i, angle ->
                val rect = Rect(Offset(w * 0.5f + (i - 1) * docW * 0.44f - docW / 2f, baseY + (if (i == 1) 0f else h * 0.03f)), Size(docW, docH))
                rotate(angle, rect.center) {
                    drawPaperShadow(rect, docW * 0.03f, if (dark) 0.3f else 0.09f)
                    drawBill(rect, if (dark) Color(0xFFDDE0EA) else Paper, if (dark) Color(0xFFB8BDCC) else PaperEdge)
                }
            }
            // The searched-for words lit up on the front document.
            val front = Rect(Offset(w * 0.5f - docW / 2f, baseY), Size(docW, docH))
            val hl = Rect(Offset(front.left + docW * 0.09f, front.top + docH * (0.34f + 0.22f * t)), Size(docW * 0.62f, docW * 0.075f))
            drawRoundRect(Amber.copy(alpha = 0.55f), hl.topLeft, hl.size, CornerRadius(hl.height / 2f))
            // Folder badge: item count.
            val badge = Offset(front.right - docW * 0.02f, front.top + docW * 0.02f)
            drawCircle(Coral, docW * 0.13f, badge)
            drawCircle(Color.White, docW * 0.035f, badge)
        }
    }
}

/** Page 3: a PDF with four tool tiles around it and a green shield holding a crossed-out wifi symbol that pulses. */
@Composable
fun PrivateToolsIntroArt(modifier: Modifier = Modifier, dark: Boolean = false, clear: Dp = 0.dp) {
    val pulse = loop("introTools", 2_600)
    Canvas(modifier.fillMaxSize().clipToBounds()) {
        val t = pulse()
        drawBackdrop(dark, Teal, Violet)
        inset(0f, clear.toPx(), 0f, 0f) {
            val w = size.width
            val h = size.height
            val (card, edge) = cardColours(dark)
            val doc = Rect(Offset(w * 0.5f - h * 0.24f, h * 0.1f), Size(h * 0.48f, h * 0.62f))
            drawPaperShadow(doc, h * 0.015f, if (dark) 0.3f else 0.09f)
            drawBill(doc, if (dark) Color(0xFFDDE0EA) else Paper, if (dark) Color(0xFFB8BDCC) else PaperEdge)
            // Tool tiles: merge, compress, sign, lock.
            val tile = h * 0.15f
            val spots = listOf(Offset(w * 0.16f, h * 0.18f) to Indigo, Offset(w * 0.16f, h * 0.4f) to Teal, Offset(w * 0.84f - tile, h * 0.18f) to Violet, Offset(w * 0.84f - tile, h * 0.4f) to Amber)
            spots.forEachIndexed { i, (pos, colour) ->
                val bob = sin((t + i * 0.25f) * PI.toFloat()) * h * 0.008f
                val r = Rect(pos + Offset(0f, bob), Size(tile, tile))
                drawPaperShadow(r, tile * 0.07f, if (dark) 0.35f else 0.1f)
                drawRoundRect(card, r.topLeft, r.size, CornerRadius(tile * 0.3f))
                drawRoundRect(edge, r.topLeft, r.size, CornerRadius(tile * 0.3f), style = Stroke(2f))
                val c = r.center
                val u = tile * 0.2f
                val s = Stroke(u * 0.34f, cap = StrokeCap.Round)
                when (i) {
                    0 -> { drawLine(colour, c + Offset(-u, -u), c + Offset(0f, 0f), s.width, StrokeCap.Round); drawLine(colour, c + Offset(u, -u), c + Offset(0f, 0f), s.width, StrokeCap.Round); drawLine(colour, c + Offset(0f, 0f), c + Offset(0f, u * 1.1f), s.width, StrokeCap.Round); drawLine(colour, c + Offset(-u * 0.45f, u * 0.65f), c + Offset(0f, u * 1.1f), s.width, StrokeCap.Round); drawLine(colour, c + Offset(u * 0.45f, u * 0.65f), c + Offset(0f, u * 1.1f), s.width, StrokeCap.Round) }
                    1 -> { drawLine(colour, c + Offset(-u, -u * 0.2f), c + Offset(u, -u * 0.2f), s.width, StrokeCap.Round); drawLine(colour, c + Offset(-u, u * 0.5f), c + Offset(u, u * 0.5f), s.width, StrokeCap.Round); drawLine(colour, c + Offset(0f, -u * 1.1f), c + Offset(0f, -u * 0.5f), s.width, StrokeCap.Round); drawLine(colour, c + Offset(0f, u * 1.1f), c + Offset(0f, u * 0.9f), s.width, StrokeCap.Round) }
                    2 -> { val p = Path().apply { moveTo(c.x - u, c.y + u); cubicTo(c.x - u * 0.2f, c.y - u * 1.4f, c.x + u * 0.2f, c.y + u * 1.4f, c.x + u, c.y - u * 0.6f) }; drawPath(p, colour, style = s) }
                    else -> { drawRoundRect(colour, c + Offset(-u * 0.8f, -u * 0.1f), Size(u * 1.6f, u * 1.2f), CornerRadius(u * 0.2f)); drawArc(colour, 180f, 180f, false, c + Offset(-u * 0.5f, -u * 0.9f), Size(u, u * 1.6f), style = s) }
                }
            }
            // Shield with the crossed-out wifi.
            val sw = h * 0.3f
            val sx = w * 0.5f + h * 0.04f
            val sy = h * 0.44f
            val ring = sw * (0.62f + 0.12f * t)
            drawCircle(Teal.copy(alpha = 0.18f * (1f - t)), ring, Offset(sx, sy + sw * 0.5f))
            val shield = Path().apply {
                moveTo(sx, sy); cubicTo(sx + sw * 0.25f, sy + sw * 0.1f, sx + sw * 0.45f, sy + sw * 0.1f, sx + sw * 0.5f, sy + sw * 0.1f)
                lineTo(sx + sw * 0.5f, sy + sw * 0.55f); cubicTo(sx + sw * 0.5f, sy + sw * 0.85f, sx + sw * 0.2f, sy + sw * 1.0f, sx, sy + sw * 1.12f)
                cubicTo(sx - sw * 0.2f, sy + sw * 1.0f, sx - sw * 0.5f, sy + sw * 0.85f, sx - sw * 0.5f, sy + sw * 0.55f)
                lineTo(sx - sw * 0.5f, sy + sw * 0.1f); cubicTo(sx - sw * 0.45f, sy + sw * 0.1f, sx - sw * 0.25f, sy + sw * 0.1f, sx, sy); close()
            }
            drawPath(shield, Brush.verticalGradient(listOf(Color(0xFF22C493), Color(0xFF0F8F69)), sy, sy + sw * 1.12f))
            drawPath(shield, Color.White.copy(alpha = 0.85f), style = Stroke(sw * 0.03f))
            val wc = Offset(sx, sy + sw * 0.7f)
            val ws = Stroke(sw * 0.055f, cap = StrokeCap.Round)
            for (k in 1..3) drawArc(Color.White, 225f, 90f, false, wc - Offset(sw * 0.13f * k, sw * 0.13f * k), Size(sw * 0.26f * k, sw * 0.26f * k), style = ws)
            drawCircle(Color.White, sw * 0.035f, wc)
            drawLine(Color.White, wc + Offset(-sw * 0.3f, -sw * 0.3f), wc + Offset(sw * 0.28f, sw * 0.2f), sw * 0.06f, StrokeCap.Round)
            // PDF tag.
            val tag = Rect(Offset(w * 0.16f, h * 0.66f), Size(h * 0.24f, h * 0.1f))
            drawRoundRect(Coral, tag.topLeft, tag.size, CornerRadius(h * 0.02f))
            val b = tag.height * 0.15f
            for (k in 0 until 3) drawRoundRect(Color.White, Offset(tag.left + tag.width * (0.18f + k * 0.26f), tag.center.y - b * (if (k == 1) 2.2f else 1.6f)), Size(tag.width * 0.16f, b * (if (k == 1) 4.4f else 3.2f)), CornerRadius(b))
        }
    }
}

/** "Allow access": a pulsing camera tile inside two rings (camera only since U22; the bell badge went with the notification ask). */
@Composable
fun PermissionsIntroArt(modifier: Modifier = Modifier, dark: Boolean = false) {
    val pulse = loop("introPermissions", 2_600)
    Canvas(modifier.fillMaxSize()) {
        val t = pulse()
        val c = center
        val base = min(size.width, size.height)
        val tint = if (dark) Color(0xFF8B96F5) else Indigo
        for (k in 0..2) drawCircle(tint.copy(alpha = (0.14f - k * 0.04f) * (if (k == 0) 0.6f + 0.4f * t else 1f)), base * (0.25f + k * 0.09f + (if (k == 0) 0.02f * t else 0f)), c)
        val tile = Rect(c - Offset(base * 0.2f, base * 0.2f), Size(base * 0.4f, base * 0.4f))
        drawPaperShadow(tile, base * 0.02f, if (dark) 0.4f else 0.12f)
        drawRoundRect(Brush.linearGradient(listOf(Indigo, Violet), tile.topLeft, tile.bottomRight), tile.topLeft, tile.size, CornerRadius(base * 0.1f))
        // Camera glyph.
        val u = base * 0.07f
        drawRoundRect(Color.White, c + Offset(-u * 1.6f, -u * 0.9f), Size(u * 3.2f, u * 2.2f), CornerRadius(u * 0.45f))
        drawRoundRect(Color.White, c + Offset(-u * 0.6f, -u * 1.3f), Size(u * 1.2f, u * 0.6f), CornerRadius(u * 0.2f))
        drawCircle(Indigo, u * 0.7f, c + Offset(0f, u * 0.2f))
        drawCircle(Color.White, u * 0.4f, c + Offset(0f, u * 0.2f))
        // Orbiting dots.
        for (k in 0 until 3) {
            val a = (k * 120f + t * 40f) * PI.toFloat() / 180f
            drawCircle(tint.copy(alpha = 0.5f), base * 0.016f, c + Offset(cos(a), sin(a)) * (base * 0.4f))
        }
    }
}
