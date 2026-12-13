package com.example.scanpro.core.designsystem

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser

/**
 * The app icon drawn in Compose: the visible square of the launcher icon (charcoal tile, scan frame, document with
 * PDF, turquoise strip), from the same artwork as the launcher ([BrandIconArt], generated from the SVG in store/brand).
 * These are the icon's own colours, not the app theme's.
 */
private fun artPath(d: String) = PathParser().parsePathString(d).toPath()

private val ArtFrame = artPath(BrandIconArt.FRAME)
private val ArtShadow = artPath(BrandIconArt.SHADOW)
private val ArtPaper = artPath(BrandIconArt.PAPER)
private val ArtFold = artPath(BrandIconArt.FOLD)
private val ArtPdf = artPath(BrandIconArt.PDF)
private val ArtLines = artPath(BrandIconArt.LINES)
private val ArtLabel = artPath(BrandIconArt.LABEL)

private val CharcoalTop = Color(0xFF233E49)
private val CharcoalBottom = Color(0xFF0C222D)
internal val IconMintLight = Color(0xFF48F4D0)
internal val IconMintDeep = Color(0xFF13CFA6)
private val PaperTop = Color(0xFFFFFFFF)
private val PaperBottom = Color(0xFFE6F3F1)
private val FoldStart = Color(0xFFA2D8CF)
private val FoldEnd = Color(0xFFD7F4EC)
private val PdfInk = Color(0xFF13333D)
private val LineInk = Color(0xFF618A90)
private val LabelInk = Color(0xFF10343A)
private val ShadowInk = Color(0xFF081820)

/**
 * Draws the icon into a square of [s] px at the origin. [background] false leaves out the tile and strip (the mark on
 * another background). [scanLine] is the grid y (see [BrandIconArt]) of a turquoise line across the document, or null.
 * [scanAlpha] fades that line.
 */
internal fun DrawScope.drawBrandIcon(s: Float, background: Boolean = true, scanLine: Float? = null, scanAlpha: Float = 1f) {
    val span = BrandIconArt.VISIBLE_MAX - BrandIconArt.VISIBLE_MIN
    val k = s / span
    withTransform({
        scale(k, k, Offset.Zero)
        translate(-BrandIconArt.VISIBLE_MIN, -BrandIconArt.VISIBLE_MIN)
    }) {
        val lo = BrandIconArt.VISIBLE_MIN
        val hi = BrandIconArt.VISIBLE_MAX
        if (background) {
            drawRect(
                Brush.linearGradient(listOf(CharcoalTop, CharcoalBottom), Offset(0f, 0f), Offset(108f, 108f)),
                topLeft = Offset(lo, lo), size = Size(span, span)
            )
            drawRect(
                Brush.linearGradient(listOf(IconMintLight, IconMintDeep), Offset(lo, BrandIconArt.STRIP_TOP), Offset(hi, BrandIconArt.STRIP_TOP + 14f)),
                topLeft = Offset(lo, BrandIconArt.STRIP_TOP), size = Size(span, hi - BrandIconArt.STRIP_TOP)
            )
            drawPath(ArtLabel, LabelInk)
        }
        drawPath(
            ArtFrame,
            Brush.linearGradient(listOf(IconMintLight, IconMintDeep), Offset(31.8f, 32f), Offset(76.2f, 63.8f)),
            style = Stroke(BrandIconArt.FRAME_WIDTH, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(ArtShadow, ShadowInk, alpha = 0.46f)
        drawPath(ArtPaper, Brush.linearGradient(listOf(PaperTop, PaperBottom), Offset(39f, BrandIconArt.PAPER_TOP), Offset(69f, BrandIconArt.PAPER_BOTTOM)))
        drawPath(ArtFold, Brush.linearGradient(listOf(FoldStart, FoldEnd), Offset(58f, 29f), Offset(69f, 40f)))
        drawPath(ArtPdf, PdfInk)
        drawPath(ArtLines, LineInk, style = Stroke(BrandIconArt.LINES_WIDTH, cap = StrokeCap.Round))
        if (scanLine != null && scanAlpha > 0f) {
            clipPath(ArtPaper) {
                val glow = 3f
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, IconMintLight.copy(alpha = 0.4f * scanAlpha)), startY = scanLine - glow * 2, endY = scanLine),
                    topLeft = Offset(30f, scanLine - glow * 2), size = Size(48f, glow * 2)
                )
                drawRect(IconMintDeep.copy(alpha = scanAlpha), topLeft = Offset(30f, scanLine - 0.7f), size = Size(48f, 1.4f))
            }
        }
    }
}

/** Where the scan line is (grid y) [t] of the way through a sweep, from the top of the document to the bottom and back. */
internal fun brandSweepY(t: Float): Float {
    val f = (scanLineY(t) - 28f) / (80f - 28f)
    return BrandIconArt.PAPER_TOP + f.coerceIn(0f, 1f) * (BrandIconArt.PAPER_BOTTOM - BrandIconArt.PAPER_TOP)
}
