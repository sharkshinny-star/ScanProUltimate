package com.example.scanpro.core.designsystem.scenes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/** One half of a before and after picture, drawn on a page of [BEFORE_AFTER_PAGE]. */
private typealias PageDrawing = DrawScope.(DemoColours) -> Unit

/** What a page looks like before and after a tool. */
private class BeforeAfter(val before: PageDrawing, val after: PageDrawing)

/** The room each page of the picture takes. Fixed, so the picture never stretches with what it is put in. */
val BEFORE_AFTER_PAGE = DpSize(56.dp, 72.dp)

/** Whether [toolId] has a before and after picture. */
fun hasBeforeAfter(toolId: String): Boolean = toolId in PICTURES

/** A small page before [toolId], an arrow, and the same page after it. Decoration only: the text beside it says the same. */
@Composable
fun ToolBeforeAfter(toolId: String, modifier: Modifier = Modifier) {
    val picture = PICTURES[toolId] ?: return
    val colours = rememberDemoColours()
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.requiredSize(BEFORE_AFTER_PAGE).testTag("before-$toolId")) { picture.before(this, colours) }
        Icon(
            Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null,
            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 8.dp).size(22.dp)
        )
        Canvas(Modifier.requiredSize(BEFORE_AFTER_PAGE).testTag("after-$toolId")) { picture.after(this, colours) }
    }
}

private val DrawScope.sheet: Rect get() = mainPage(0.9f)

/** A page of a few thick lines: the thin ones of the large scenes cannot be seen at this size. */
private fun DrawScope.lines(page: Rect, c: DemoColours, rows: IntRange = 0..4, heading: Boolean = true) {
    val thick = page.height * 0.04f
    if (heading) drawLine(c.accent, Offset(page.left + page.width * 0.16f, row(page, -1)), Offset(page.left + page.width * 0.56f, row(page, -1)), thick * 1.3f, StrokeCap.Round)
    for (i in rows) {
        val (l, r) = lineSpan(page, i)
        drawLine(c.inkSoft, Offset(l, row(page, i)), Offset(r, row(page, i)), thick, StrokeCap.Round)
    }
}

private fun row(page: Rect, index: Int): Float = page.top + page.height * (0.3f + 0.13f * index)

private fun part(page: Rect, left: Float, top: Float, right: Float, bottom: Float): Rect =
    Rect(page.left + page.width * left, page.top + page.height * top, page.left + page.width * right, page.top + page.height * bottom)

private fun DrawScope.block(area: Rect, colour: Color, corner: Float = 0.12f) =
    drawRoundRect(colour, area.topLeft, area.size, CornerRadius(area.height * corner))

/** The word a search finds, marked; then the bar that hides it. */
private fun DrawScope.word(page: Rect, index: Int, left: Float, right: Float, colour: Color) {
    val y = row(page, index)
    block(Rect(page.left + page.width * left, y - page.height * 0.05f, page.left + page.width * right, y + page.height * 0.05f), colour, 0.2f)
}

private fun DrawScope.formFields(page: Rect, c: DemoColours, filled: Boolean) {
    for (i in 0..2) {
        val field = part(page, 0.14f, 0.24f + 0.23f * i, 0.86f, 0.39f + 0.23f * i)
        block(field, c.accentSoft)
        drawRoundRect(c.accent.copy(alpha = 0.6f), field.topLeft, field.size, CornerRadius(field.height * 0.12f), style = Stroke(page.height * 0.014f))
        if (filled) {
            val end = field.left + field.width * floatArrayOf(0.8f, 0.55f, 0.68f)[i]
            drawLine(c.ink, Offset(field.left + field.width * 0.12f, field.center.y), Offset(end, field.center.y), page.height * 0.045f, StrokeCap.Round)
        }
    }
    drawLine(c.accent, Offset(page.left + page.width * 0.16f, page.top + page.height * 0.13f), Offset(page.left + page.width * 0.56f, page.top + page.height * 0.13f), page.height * 0.05f, StrokeCap.Round)
}

/** The corner marks of a scan, round a paper form with lines to write on. */
private fun DrawScope.scannedForm(c: DemoColours, filled: Boolean) {
    val frame = mainPage(0.94f)
    val page = mainPage(0.74f)
    drawPaper(page, c)
    for (i in 0..2) {
        val y = page.top + page.height * (0.38f + 0.2f * i)
        drawLine(c.inkSoft, Offset(page.left + page.width * 0.14f, y), Offset(page.right - page.width * 0.14f, y), page.height * 0.02f)
        if (filled) {
            val end = page.left + page.width * floatArrayOf(0.72f, 0.5f, 0.62f)[i]
            drawLine(c.accent, Offset(page.left + page.width * 0.2f, y - page.height * 0.065f), Offset(end, y - page.height * 0.065f), page.height * 0.06f, StrokeCap.Round)
        }
    }
    drawLine(c.ink, Offset(page.left + page.width * 0.16f, page.top + page.height * 0.15f), Offset(page.left + page.width * 0.56f, page.top + page.height * 0.15f), page.height * 0.05f, StrokeCap.Round)
    val arm = frame.width * 0.2f
    val thick = frame.height * 0.035f
    for ((x, inX) in listOf(frame.left to arm, frame.right to -arm)) for ((y, inY) in listOf(frame.top to arm, frame.bottom to -arm)) {
        drawLine(c.mint, Offset(x, y), Offset(x + inX, y), thick, StrokeCap.Round)
        drawLine(c.mint, Offset(x, y), Offset(x, y + inY), thick, StrokeCap.Round)
    }
}

private fun DrawScope.photoPage(c: DemoColours) {
    val page = sheet
    drawPaper(page, c)
    drawPhoto(part(page, 0.14f, 0.12f, 0.86f, 0.5f), c)
    lines(page, c, 3..4, heading = false)
}

/** A round mark on the page's lower corner. */
private fun DrawScope.badge(page: Rect, colour: Color, sign: DrawScope.(centre: Offset, radius: Float) -> Unit) {
    val radius = page.width * 0.25f
    val centre = Offset(page.right - radius * 0.7f, page.bottom - radius * 0.9f)
    drawCircle(colour, radius, centre)
    sign(centre, radius)
}

private fun DrawScope.person(at: Offset, radius: Float, colour: Color) {
    drawCircle(colour, radius * 0.42f, at - Offset(0f, radius * 0.45f))
    drawArc(colour, 180f, 180f, true, at + Offset(-radius * 0.75f, radius * 0.12f), Size(radius * 1.5f, radius * 1.4f))
}

private val PLAIN: PageDrawing = { c -> sheet.let { drawPaper(it, c); lines(it, c) } }

/** The hidden details of a file (its author and date), shown as two tags at the foot of the page. */
private val WITH_DETAILS: PageDrawing = { c ->
    val page = sheet
    drawPaper(page, c)
    lines(page, c, 0..1)
    val tag = part(page, 0.12f, 0.58f, 0.88f, 0.88f)
    block(tag, c.highlight, 0.2f)
    person(Offset(tag.left + tag.width * 0.24f, tag.center.y), tag.height * 0.36f, c.redact)
    for ((y, end) in listOf(0.34f to 0.88f, 0.68f to 0.7f)) {
        drawLine(c.redact, Offset(tag.left + tag.width * 0.5f, tag.top + tag.height * y), Offset(tag.left + tag.width * end, tag.top + tag.height * y), page.height * 0.035f, StrokeCap.Round)
    }
}

/** Lazy for the same reason as the scenes: what it is made of is declared in this file and others. */
private val PICTURES: Map<String, BeforeAfter> by lazy {
    mapOf(
        "redact" to BeforeAfter(
            { c -> PLAIN(c); word(sheet, 1, 0.12f, 0.62f, c.highlight); word(sheet, 3, 0.12f, 0.5f, c.highlight) },
            { c -> PLAIN(c); word(sheet, 1, 0.12f, 0.62f, c.redact); word(sheet, 3, 0.12f, 0.5f, c.redact) }
        ),
        "redact_box" to BeforeAfter(
            { c -> photoPage(c) },
            { c -> photoPage(c); block(part(sheet, 0.12f, 0.1f, 0.88f, 0.52f), c.redact, 0.06f) }
        ),
        "fill" to BeforeAfter(
            { c -> drawPaper(sheet, c); formFields(sheet, c, filled = false) },
            { c -> drawPaper(sheet, c); formFields(sheet, c, filled = true) }
        ),
        "fill_scan" to BeforeAfter({ c -> scannedForm(c, filled = false) }, { c -> scannedForm(c, filled = true) }),
        "pdf2img" to BeforeAfter(
            { c -> photoPage(c) },
            { c ->
                // Two whole pages, each a picture in its own white frame.
                val back = pageAt(Offset(size.width * 0.6f, size.height * 0.42f), size.height * 0.72f)
                val front = pageAt(Offset(size.width * 0.42f, size.height * 0.57f), size.height * 0.72f)
                drawPhotoCard(back, c)
                drawPhotoCard(front, c, tint = Color(0xFFE64A19))
            }
        ),
        "extract_images" to BeforeAfter(
            { c -> photoPage(c) },
            { c ->
                val wide = size.width * 0.8f
                val tall = wide * 0.62f
                drawPhotoCard(Rect(Offset(size.width * 0.16f, size.height * 0.14f), Size(wide, tall)), c, tint = Color(0xFFE64A19))
                drawPhotoCard(Rect(Offset(size.width * 0.04f, size.height * 0.4f), Size(wide, tall)), c)
            }
        ),
        "page_numbers" to BeforeAfter(
            { c -> drawPaper(sheet, c); lines(sheet, c, 0..3) },
            { c ->
                val page = sheet
                drawPaper(page, c)
                lines(page, c, 0..3)
                // A "1", drawn: text this small would grow with the phone's font size.
                block(part(page, 0.32f, 0.77f, 0.68f, 0.95f), c.accent, 0.5f)
                val x = page.center.x + page.width * 0.02f
                val thick = page.height * 0.026f
                drawLine(Color.White, Offset(x, page.top + page.height * 0.805f), Offset(x, page.top + page.height * 0.915f), thick, StrokeCap.Round)
                drawLine(Color.White, Offset(x, page.top + page.height * 0.805f), Offset(x - page.width * 0.055f, page.top + page.height * 0.835f), thick, StrokeCap.Round)
            }
        ),
        "header_footer" to BeforeAfter(
            { c -> drawPaper(sheet, c); lines(sheet, c, 0..3, heading = false) },
            { c ->
                val page = sheet
                drawPaper(page, c)
                lines(page, c, 0..3, heading = false)
                block(part(page, 0.1f, 0.07f, 0.8f, 0.19f), c.accent, 0.3f)
                block(part(page, 0.1f, 0.82f, 0.9f, 0.93f), c.accent, 0.3f)
            }
        ),
        "greyscale" to BeforeAfter({ c -> drawColourPage(sheet, c) { it } }, { c -> drawColourPage(sheet, c, ::greyOf) }),
        "invert_pdf" to BeforeAfter({ c -> drawColourPage(sheet, c) { it } }, { c -> drawColourPage(sheet, c, ::invertOf) }),
        "pdf_info" to BeforeAfter(
            PLAIN,
            { c ->
                PLAIN(c)
                badge(sheet, c.accent) { centre, radius ->
                    drawCircle(Color.White, radius * 0.16f, centre - Offset(0f, radius * 0.48f))
                    drawLine(Color.White, centre - Offset(0f, radius * 0.1f), centre + Offset(0f, radius * 0.52f), radius * 0.26f, StrokeCap.Round)
                }
            }
        ),
        "sanitise" to BeforeAfter(
            WITH_DETAILS,
            { c ->
                drawPaper(sheet, c)
                lines(sheet, c, 0..1)
                badge(sheet, c.mint) { centre, radius -> drawDoneBadge(centre, radius, c, 1f) }
            }
        )
    )
}
