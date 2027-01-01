package com.example.scanpro.core.designsystem.scenes

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight

/*
 * Tool demonstrations (F195) for the tools that came after the first set, whose "How it works" card had words and no
 * picture (F829, owner 2026-12-25): Add scan, Delete pages, Edit PDF, Stamp or watermark, Translate, Enhance photo and
 * Image to text. Built with the shared pieces in ToolDemos.kt.
 */

/** Scenes by tool id for this group; [toolDemoScene] looks here after ToolDemos.kt's own. */
internal val MORE_TOOL_SCENES: Map<String, DemoScene> by lazy {
    mapOf(
        "add_scan" to AddScanScene,
        "delete_pages" to DeletePagesScene,
        "edit_pdf" to EditPdfScene,
        "stamp_watermark" to StampWatermarkScene,
        "translate" to TranslateScene,
        "enhance_img" to EnhanceImageScene,
        "passport_photo" to PassportScene,
        "img2text" to ImageToTextScene,
    )
}

private val WARN_RED = Color(0xFFE5484D)

/** A small page of a document with its [number] near the foot. */
private fun DrawScope.numberedPage(page: Rect, number: String, f: DemoFrame, tint: Color, lift: Float = 0f, alpha: Float = 1f) {
    if (alpha <= 0f) return
    drawPaper(page, f.c, lift = lift, alpha = alpha)
    val y = page.top + page.height * 0.14f
    drawLine(tint.copy(alpha = 0.85f * alpha), Offset(page.left + page.width * 0.14f, y), Offset(page.left + page.width * 0.58f, y), page.height * 0.035f, StrokeCap.Round)
    drawTextLines(page, f.c, alpha = alpha, count = 5, heading = false, bottom = 0.7f)
    drawPill(number, Offset(page.center.x, page.bottom - page.height * 0.12f), f.c, f, alpha, background = f.c.ink.copy(alpha = 0.78f))
}

/**
 * Add scan: a PDF of two pages on the left, a paper sheet on the desk on the right. A phone comes over the sheet, its
 * frame locks on and the scan line passes; the sheet lifts, flies over and becomes page 3.
 */
val AddScanScene = DemoScene(5_800, fadesOut = true) { f ->
    val c = f.c
    val t = f.t
    val h = size.height * 0.5f
    val y = size.height * 0.52f
    val step = size.width * 0.185f
    val first = size.width * 0.15f
    numberedPage(pageAt(Offset(first, y), h), "1", f, c.accent)
    numberedPage(pageAt(Offset(first + step, y), h), "2", f, c.accent)
    // The place the new page will take, waiting.
    val slot = pageAt(Offset(first + step * 2f, y), h)
    val fly = seg(t, 0.56f, 0.76f)
    val waiting = seg(t, 0.44f, 0.52f) * (1f - fly)
    if (waiting > 0f) drawRoundRect(c.mint.copy(alpha = 0.7f * waiting), slot.topLeft, slot.size, CornerRadius(slot.width * 0.04f), style = Stroke(size.minDimension * 0.012f))
    val desk = Offset(size.width * 0.8f, y)
    val throwUp = 4f * fly * (1f - fly)
    val at = Offset(mixf(desk.x, slot.center.x, fly), y - size.height * 0.14f * throwUp)
    val sheet = pageAt(at, h)
    rotate(7f * (1f - fly), sheet.center) {
        if (fly >= 1f) numberedPage(sheet, "3", f, c.mint) else {
            drawPaper(sheet, c, lift = throwUp)
            drawTextLines(sheet, c)
        }
    }
    val phone = window(t, 0.08f, 0.56f, 0.07f)
    if (phone > 0f) {
        val body = pageAt(Offset(desk.x, y - size.height * 0.16f * (1f - seg(t, 0.08f, 0.2f))), h * 1.3f)
        val line = size.minDimension * 0.022f
        drawRoundRect(c.ink.copy(alpha = 0.9f * phone), body.topLeft, body.size, CornerRadius(body.width * 0.12f), style = Stroke(line))
        drawLine(c.ink.copy(alpha = 0.9f * phone), Offset(body.center.x - body.width * 0.1f, body.top + line * 0.2f), Offset(body.center.x + body.width * 0.1f, body.top + line * 0.2f), line * 1.6f, StrokeCap.Round)
        val lock = seg(t, 0.2f, 0.28f) * phone
        if (lock > 0f) rotate(7f, desk) {
            val page = pageAt(desk, h * 1.04f)
            drawRoundRect(c.mint.copy(alpha = lock), page.topLeft, page.size, CornerRadius(page.width * 0.04f), style = Stroke(line * 0.6f))
            val pass = seg(t, 0.3f, 0.48f)
            drawScanPass(page, mixf(page.top, page.bottom, pass), c, window(t, 0.29f, 0.5f, 0.03f))
        }
    }
    drawDoneBadge(Offset(slot.right, slot.top), size.minDimension * 0.07f, c, seg(t, 0.8f, 0.85f))
}

/** Delete pages: a finger marks page 3 of four, it tips off the desk, and the pages left close up and are numbered again. */
val DeletePagesScene = DemoScene(5_200, fadesOut = true) { f ->
    val c = f.c
    val t = f.t
    val h = size.height * 0.46f
    val y = size.height * 0.48f
    val fall = seg(t, 0.44f, 0.62f)
    val close = seg(t, 0.58f, 0.74f)
    for (i in 0 until 4) {
        if (i == 2) continue
        val target = if (i == 3) 2 else i
        val x = mixf(size.width * (0.17f + i * 0.22f), size.width * (0.28f + target * 0.22f), close)
        numberedPage(pageAt(Offset(x, y), h), if (close > 0.5f) "${target + 1}" else "${i + 1}", f, c.accent)
    }
    val gone = pageAt(Offset(size.width * 0.61f, y), h).translate(Offset(0f, size.height * 0.6f * fall * fall))
    val marked = seg(t, 0.2f, 0.27f)
    rotate(16f * fall, gone.center) {
        numberedPage(gone, "3", f, c.accent, alpha = 1f - fall)
        if (marked > 0f) {
            val red = WARN_RED.copy(alpha = marked * (1f - fall))
            drawRoundRect(red.copy(alpha = red.alpha * 0.14f), gone.topLeft, gone.size, CornerRadius(gone.width * 0.04f))
            drawRoundRect(red, gone.topLeft, gone.size, CornerRadius(gone.width * 0.04f), style = Stroke(size.minDimension * 0.014f))
            val at = Offset(gone.right, gone.top)
            val r = size.minDimension * 0.05f
            drawCircle(red, r, at)
            val arm = r * 0.4f
            val white = Color.White.copy(alpha = red.alpha)
            drawLine(white, at + Offset(-arm, -arm), at + Offset(arm, arm), r * 0.2f, StrokeCap.Round)
            drawLine(white, at + Offset(-arm, arm), at + Offset(arm, -arm), r * 0.2f, StrokeCap.Round)
        }
    }
    val finger = window(t, 0.08f, 0.36f)
    drawFinger(Offset(size.width * 0.61f, mixf(size.height * 0.86f, y, seg(t, 0.08f, 0.2f))), c, finger, pressed = marked > 0f)
    drawDoneBadge(Offset(size.width * 0.88f, size.height * 0.16f), size.minDimension * 0.07f, c, seg(t, 0.78f, 0.83f))
}

/** Edit PDF: a tap opens a line of the page, the old words go letter by letter, the new ones are typed in, then the done badge. */
val EditPdfScene = DemoScene(6_000, fadesOut = true) { f ->
    val c = f.c
    val t = f.t
    val page = mainPage(scale = 0.86f)
    drawPaper(page, c)
    drawTextLines(page, c, count = 6, skip = setOf(2), top = 0.26f)
    val y = lineY(page, 2, 6, top = 0.26f)
    val left = page.left + page.width * 0.14f
    val before = "9 am Monday"
    val after = "4 pm Friday"
    val erased = (seg(t, 0.28f, 0.42f) * before.length).toInt()
    val typed = (seg(t, 0.46f, 0.66f) * after.length).toInt()
    val words = if (t < 0.45f) before.dropLast(erased) else after.take(typed)
    val style = TextStyle(
        fontSize = (page.height * 0.055f).toSp(),
        fontWeight = FontWeight.SemiBold,
        color = if (t < 0.45f) c.ink else c.accent
    )
    val layout = f.text.measure(words.ifEmpty { " " }, style, maxLines = 1)
    val open = window(t, 0.2f, 0.78f, 0.05f)
    if (open > 0f) {
        val box = Rect(left - page.width * 0.04f, y - layout.size.height * 0.62f, page.right - page.width * 0.1f, y + layout.size.height * 0.62f)
        drawRoundRect(c.accent.copy(alpha = 0.10f * open), box.topLeft, box.size, CornerRadius(box.height * 0.16f))
        drawRoundRect(c.accent.copy(alpha = 0.9f * open), box.topLeft, box.size, CornerRadius(box.height * 0.16f), style = Stroke(size.minDimension * 0.008f))
    }
    drawText(layout, topLeft = Offset(left, y - layout.size.height / 2f))
    // The cursor at the end of the words, on while typing and blinking between.
    val blink = (t * 14f) % 1f < 0.6f || t in 0.28f..0.66f
    if (open > 0.5f && blink) {
        val x = left + (if (words.isEmpty()) 0f else layout.size.width.toFloat()) + page.width * 0.012f
        drawLine(c.accent, Offset(x, y - layout.size.height * 0.45f), Offset(x, y + layout.size.height * 0.45f), size.minDimension * 0.011f)
    }
    val tap = Offset(left + page.width * 0.34f, mixf(page.bottom, y, seg(t, 0.06f, 0.16f)))
    drawFinger(tap, c, window(t, 0.06f, 0.26f), pressed = t > 0.16f)
    drawDoneBadge(Offset(page.right - page.width * 0.06f, page.bottom - page.height * 0.08f), page.width * 0.08f, c, seg(t, 0.8f, 0.85f))
}

/** Stamp or watermark: a "PAID" stamp comes down on the first page, then one pale word crosses every page of the file. */
val StampWatermarkScene = DemoScene(5_800, fadesOut = true) { f ->
    val c = f.c
    val t = f.t
    val h = size.height * 0.62f
    val y = size.height * 0.5f
    val mark = seg(t, 0.46f, 0.66f)
    for (i in 0 until 3) {
        val page = pageAt(Offset(size.width * (0.2f + i * 0.3f), y), h)
        drawPaper(page, c)
        drawTextLines(page, c, count = 6)
        val shown = seg(mark, i * 0.22f, 0.55f + i * 0.22f)
        if (shown > 0f) rotate(-38f, page.center) { word("COPY", page.center, page.width * 0.24f, c.accent.copy(alpha = 0.34f * shown), f) }
    }
    val first = pageAt(Offset(size.width * 0.2f, y), h)
    val drop = seg(t, 0.12f, 0.24f)
    if (drop > 0f) {
        val at = Offset(first.center.x + first.width * 0.12f, first.bottom - first.height * 0.2f)
        val w = first.width * 0.6f * (1.7f - 0.7f * drop)
        val tall = w * 0.42f
        val red = Color(0xFFC62828).copy(alpha = 0.92f * drop)
        rotate(-10f, at) {
            drawRoundRect(red, Offset(at.x - w / 2f, at.y - tall / 2f), Size(w, tall), CornerRadius(tall * 0.16f), style = Stroke(tall * 0.09f))
            word("PAID", at, tall * 0.6f, red, f)
        }
    }
    drawDoneBadge(Offset(size.width * 0.93f, size.height * 0.14f), size.minDimension * 0.07f, c, seg(t, 0.76f, 0.81f))
}

/** [text] in bold capitals [tall] pixels high, centred on [at]. */
private fun DrawScope.word(text: String, at: Offset, tall: Float, colour: Color, f: DemoFrame) {
    val style = TextStyle(fontSize = tall.toSp(), fontWeight = FontWeight.Bold, color = colour)
    val layout = f.text.measure(text, style, maxLines = 1)
    drawText(layout, topLeft = Offset(at.x - layout.size.width / 2f, at.y - layout.size.height / 2f))
}

/** "Hello", "Thank you", "Welcome" and "Good day" in the app's language, Hindi for English and any other (F939). */
internal fun translateDemoWords(language: String): List<String> = when (language) {
    "te" -> listOf("నమస్తే", "ధన్యవాదాలు", "స్వాగతం", "శుభ దినం")
    "ta" -> listOf("வணக்கம்", "நன்றி", "வரவேற்பு", "இனிய நாள்")
    "kn" -> listOf("ನಮಸ್ಕಾರ", "ಧನ್ಯವಾದ", "ಸ್ವಾಗತ", "ಶುಭ ದಿನ")
    "ml" -> listOf("നമസ്കാരം", "നന്ദി", "സ്വാഗതം", "ശുഭദിനം")
    else -> listOf("नमस्ते", "धन्यवाद", "स्वागत है", "शुभ दिन")
}

/** Translate: the page on the left keeps its words; a copy slides out to the right and its lines turn into another language one by one. */
val TranslateScene = DemoScene(5_800, fadesOut = true) { f ->
    val c = f.c
    val t = f.t
    val h = size.height * 0.76f
    val out = seg(t, 0.1f, 0.28f)
    val centre = Offset(size.width / 2f, size.height * 0.5f)
    val from = pageAt(Offset(mixf(centre.x, size.width * 0.28f, out), centre.y), h)
    val to = pageAt(Offset(mixf(centre.x, size.width * 0.72f, out), centre.y), h)
    val original = listOf("Hello", "Thank you", "Welcome", "Good day")
    val translated = translateDemoWords(f.language)
    val tall = h * 0.085f
    fun lines(page: Rect, words: List<String>, colour: Color, shown: (Int) -> Float) = words.forEachIndexed { i, text ->
        val a = shown(i)
        if (a > 0f) {
            val style = TextStyle(fontSize = tall.toSp(), color = colour.copy(alpha = colour.alpha * a))
            val layout = f.text.measure(text, style, maxLines = 1)
            drawText(layout, topLeft = Offset(page.left + page.width * 0.13f, page.top + page.height * (0.17f + i * 0.18f)))
        }
    }
    drawPaper(to, c, lift = 1f - out)
    val turned = { i: Int -> seg(t, 0.32f + i * 0.08f, 0.4f + i * 0.08f) }
    lines(to, original, c.ink) { 1f - turned(it) }
    lines(to, translated, c.accent, turned)
    drawPaper(from, c)
    lines(from, original, c.ink) { 1f }
    val arrow = out * (1f - seg(t, 0.9f, 0.95f))
    if (arrow > 0f) {
        val w = size.width * 0.05f
        val head = w * 0.5f
        val tip = Offset(centre.x + w, centre.y)
        val stroke = size.minDimension * 0.02f
        drawLine(c.accent.copy(alpha = arrow), Offset(centre.x - w, centre.y), tip, stroke, StrokeCap.Round)
        val path = Path().apply { moveTo(tip.x - head, tip.y - head); lineTo(tip.x, tip.y); lineTo(tip.x - head, tip.y + head) }
        drawPath(path, c.accent.copy(alpha = arrow), style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    drawDoneBadge(Offset(to.right, to.bottom - h * 0.06f), size.minDimension * 0.07f, c, seg(t, 0.76f, 0.81f))
}

/** Enhance photo: a dull grey photo; a bright line crosses it and leaves it clear and in full colour behind. */
val EnhanceImageScene = DemoScene(5_000, fadesOut = true) { f ->
    val c = f.c
    val t = f.t
    val h = size.height * 0.74f
    val w = minOf(h * 1.35f, size.width * 0.86f)
    val card = Rect(size.width / 2f - w / 2f, size.height * 0.5f - h / 2f, size.width / 2f + w / 2f, size.height * 0.5f + h / 2f)
    val x = mixf(card.left, card.right, seg(t, 0.2f, 0.58f))
    drawPhotoCard(card, c)
    clipRect(x, card.top, card.right, card.bottom) {
        drawPhotoCard(card, c, tint = Color(0xFF7C8088))
        drawRoundRect(Color(0xFF55585E).copy(alpha = 0.45f), card.topLeft, card.size, CornerRadius(card.width * 0.04f)) // the card's own corners
    }
    val line = window(t, 0.16f, 0.62f, 0.04f)
    if (line > 0f) drawLine(c.mint.copy(alpha = line), Offset(x, card.top - h * 0.05f), Offset(x, card.bottom + h * 0.05f), size.minDimension * 0.016f, StrokeCap.Round)
    // Two sparkles once it is clear.
    listOf(Offset(card.left + w * 0.2f, card.top + h * 0.26f) to 0.62f, Offset(card.left + w * 0.86f, card.top + h * 0.62f) to 0.68f).forEach { (at, from) ->
        val glow = window(t, from, from + 0.16f, 0.06f)
        val r = h * 0.09f * glow
        if (glow > 0f) {
            drawLine(Color.White.copy(alpha = glow), at - Offset(r, 0f), at + Offset(r, 0f), h * 0.018f, StrokeCap.Round)
            drawLine(Color.White.copy(alpha = glow), at - Offset(0f, r), at + Offset(0f, r), h * 0.018f, StrokeCap.Round)
        }
    }
    drawDoneBadge(Offset(card.right, card.top), size.minDimension * 0.07f, c, seg(t, 0.8f, 0.85f))
}

/** Passport photos: a portrait is framed, and its copies fill a sheet one after another. */
val PassportScene = DemoScene(5_200, fadesOut = true) { f ->
    val c = f.c
    val t = f.t
    val h = size.height * 0.5f
    val photo = Rect(Offset(size.width * 0.26f - h * 0.39f, size.height * 0.5f - h / 2f), Size(h * 0.78f, h))
    fun portrait(r: Rect, alpha: Float) {
        if (alpha <= 0f) return
        drawRect(Color(0xFFDCE8F5).copy(alpha = alpha), r.topLeft, r.size)
        clipRect(r.left, r.top, r.right, r.bottom) {
            drawOval(c.accent.copy(alpha = alpha), Offset(r.left + r.width * 0.08f, r.top + r.height * 0.7f), Size(r.width * 0.84f, r.height * 0.7f))
        }
        drawOval(Color(0xFFC98F6B).copy(alpha = alpha), Offset(r.left + r.width * 0.28f, r.top + r.height * 0.16f), Size(r.width * 0.44f, r.height * 0.5f))
    }
    portrait(photo, seg(t, 0.02f, 0.1f))
    val ring = window(t, 0.12f, 0.34f, 0.05f)
    if (ring > 0f) drawRoundRect(c.mint.copy(alpha = ring), photo.topLeft, photo.size, CornerRadius(h * 0.03f), style = Stroke(h * 0.035f))
    val sheet = pageAt(Offset(size.width * 0.7f, size.height * 0.5f), size.height * 0.8f)
    drawPaper(sheet, c, alpha = seg(t, 0.2f, 0.3f))
    val w = sheet.width * 0.25f
    val gap = sheet.width * 0.05f
    for (i in 0 until 9) {
        val at = Offset(sheet.left + sheet.width / 2f + (i % 3 - 1) * (w + gap) - w / 2f, sheet.top + sheet.height * 0.08f + (i / 3) * (w / 0.78f + gap))
        portrait(Rect(at, Size(w, w / 0.78f)), seg(t, 0.34f + i * 0.045f, 0.38f + i * 0.045f))
    }
    drawDoneBadge(Offset(sheet.right, sheet.bottom - size.height * 0.05f), size.minDimension * 0.07f, c, seg(t, 0.8f, 0.85f))
}

/** Image to text: the scan line reads a photo of a page, and its lines come out as words on a sheet beside it. */
val ImageToTextScene = DemoScene(5_600, fadesOut = true) { f ->
    val c = f.c
    val t = f.t
    val h = size.height * 0.76f
    val photo = pageAt(Offset(size.width * 0.28f, size.height * 0.5f), h)
    val sheet = pageAt(Offset(size.width * 0.72f, size.height * 0.5f), h)
    // A photographed page: darker, a little turned, with a dark table round it.
    drawRoundRect(Color(0xFF6B5A4A), photo.topLeft, photo.size, CornerRadius(photo.width * 0.04f))
    val inner = pageAt(photo.center, h * 0.82f)
    rotate(-5f, photo.center) {
        drawPaper(inner, c, paper = Color(0xFFE9E2D2))
        drawTextLines(inner, c, count = 5)
    }
    val pass = seg(t, 0.14f, 0.6f)
    drawScanPass(photo, mixf(photo.top, photo.bottom, pass), c, window(t, 0.12f, 0.62f, 0.03f))
    drawPaper(sheet, c, alpha = seg(t, 0.06f, 0.16f))
    listOf("Shopping list", "Rice 5 kg", "Milk", "Tea", "Soap").forEachIndexed { i, text ->
        val shown = seg(t, 0.24f + i * 0.08f, 0.3f + i * 0.08f)
        if (shown > 0f) {
            val style = TextStyle(
                fontSize = (h * (if (i == 0) 0.085f else 0.075f)).toSp(),
                fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal,
                color = c.ink.copy(alpha = c.ink.alpha * shown)
            )
            drawText(f.text.measure(text, style, maxLines = 1), topLeft = Offset(sheet.left + sheet.width * 0.12f, sheet.top + sheet.height * (0.12f + i * 0.15f)))
        }
    }
    drawDoneBadge(Offset(sheet.right, sheet.bottom - h * 0.06f), size.minDimension * 0.07f, c, seg(t, 0.72f, 0.77f))
}
