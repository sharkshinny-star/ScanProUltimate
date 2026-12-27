package com.example.scanpro.imaging.doc

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File

/**
 * Made-up CVs as common programs export them: section headings with a rule under them ([Rule]), bullets drawn in five ways
 * ([Bullet]), items that wrap with a hanging indent, headings close to their text, one or two columns, plain or
 * justified. Every line drawn is noted ([Cv.lines]), so a test can say where each one was and must still be.
 */
internal object DocCvFixtures {
    const val H = 842f
    const val W = 595f

    /** Word and LaTeX: a thin filled box; browsers and others: a stroked line; Canva-like: a closed outline, filled. */
    enum class Rule { STROKE, FILL, BORDER }

    /** "•" before the words in one piece of text; as text of its own; in the Symbol font; twice the size and lower; a small filled circle. */
    enum class Bullet { INLINE, SEPARATE, SYMBOL, LARGE, CIRCLE }

    data class Spec(
        val name: String, val rule: Rule, val bullet: Bullet, val embedded: Boolean = false, val twoColumns: Boolean = false, val justified: Boolean = false,
        /** Rules reach this far past the text on both sides (Word draws a paragraph border so). */
        val overhang: Float = 1.5f, val size: Float = 10f, val pitch: Float = 13f, val itemGap: Float = 13f,
        /** The fonts number their letters in their own way, in a table marked as one of ordinary letters (F957). */
        val mislabelled: Boolean = false
    ) { override fun toString() = name }

    val ALL = listOf(
        Spec("word", Rule.FILL, Bullet.SYMBOL, embedded = true, itemGap = 14f),
        Spec("docs", Rule.STROKE, Bullet.SEPARATE, embedded = true, overhang = 0f, pitch = 15f, itemGap = 15f),
        Spec("latex", Rule.FILL, Bullet.LARGE, justified = true, overhang = 0f, pitch = 12f, itemGap = 15f),
        Spec("canva", Rule.BORDER, Bullet.CIRCLE, twoColumns = true, embedded = true, overhang = 0f, pitch = 14f, itemGap = 18f),
        Spec("plain", Rule.STROKE, Bullet.INLINE, itemGap = 13f),
        Spec("office", Rule.FILL, Bullet.SYMBOL, embedded = true, size = 9.96f, itemGap = 14f, mislabelled = true)
    )

    /** One line as drawn: [baseline] down from the top, [left] where its words start. */
    data class Line(val text: String, val left: Float, val baseline: Float, val right: Float, val item: Int, val kind: Kind)
    enum class Kind { NAME, CONTACT, HEADING, BODY, TITLE, ITEM }
    class Cv(val spec: Spec, val file: File, val lines: List<Line>, val rules: List<DocRect>, val bullets: List<Pair<Float, Float>>)

    const val EDIT_ITEM = "Planted a kitchen garden with forty volunteers and kept a weekly diary of rainfall, seed stock and harvest weights for the parish newsletter"
    const val SHORT_ITEM = "Baking: sourdough, rye, oat biscuits"
    const val SUMMARY = "Patient organiser who likes turning muddled cupboards into tidy ones and who has spent nine summers running the village fair, from booking the brass band to counting the raffle tickets"
    val SKILLS = listOf("Gardening: pruning, grafting, compost", SHORT_ITEM, "Music: tin whistle, spoons", "Languages: Welsh, some Breton")
    val WORK = listOf(
        EDIT_ITEM, "Repaired the old weather station and trained six neighbours to read its dials every morning before the school bus arrives",
        "Wrote a short guide to hedge laying that the county library now keeps on its open shelf"
    )
    val SIDE = listOf("Chess club", "Bell ringing", "Fell walking")

    /** The order the letters of the "office" fonts are numbered in, from 1: a space, 32 elsewhere, is another letter here. */
    private val NUMBERED = (listOf(' ', '•') + ('!'..'~').shuffled(java.util.Random(7))).joinToString("")

    private fun font(doc: PDDocument, spec: Spec, name: String, standard: PDFont): PDFont = if (!spec.embedded) standard else
        if (spec.mislabelled) OwnFontPdfs.mislabelled(ttf("inter_$name").readBytes(), doc, NUMBERED, 1, "Inter-" + name.replaceFirstChar { it.uppercase() }) else
        ttf("roboto_$name").let { f -> f.inputStream().use { PDType0Font.load(doc, it) } }

    private fun ttf(name: String): File = listOf("src/main/res/font/$name.ttf", "app/src/main/res/font/$name.ttf").map(::File).first { it.exists() }

    fun build(dir: File, spec: Spec): Cv {
        val doc = PDDocument()
        val page = PDPage(PDRectangle(W, H))
        doc.addPage(page)
        val reg = font(doc, spec, "regular", PDType1Font.HELVETICA)
        val bold = font(doc, spec, "bold", PDType1Font.HELVETICA_BOLD)
        val italic = font(doc, spec, "italic", PDType1Font.HELVETICA_OBLIQUE)
        val lines = ArrayList<Line>(); val rules = ArrayList<DocRect>(); val bullets = ArrayList<Pair<Float, Float>>()
        var item = 0
        fun numbered(f: PDFont) = spec.mislabelled && !f.isStandard14
        fun width(s: String, f: PDFont, size: Float) = (if (numbered(f)) s.sumOf { f.getWidth(NUMBERED.indexOf(it) + 1).toDouble() }.toFloat() else f.getStringWidth(s)) / 1000f * size
        PDPageContentStream(doc, page).use { cs ->
            fun colour(rgb: Int) = cs.setNonStrokingColor(((rgb shr 16) and 255) / 255f, ((rgb shr 8) and 255) / 255f, (rgb and 255) / 255f)
            fun words(s: String, f: PDFont) {
                @Suppress("DEPRECATION")
                if (numbered(f)) cs.appendRawCommands("<" + s.map { "%02X".format(NUMBERED.indexOf(it) + 1) }.joinToString("") + "> Tj\n") else cs.showText(s)
            }
            fun show(x: Float, y: Float, s: String, f: PDFont, size: Float, ws: Float = 0f) {
                if (ws != 0f) {
                    // Word by word, as justified text in a two-byte font comes.
                    var at = x
                    for (w in s.split(' ')) { cs.beginText(); cs.setFont(f, size); cs.newLineAtOffset(at, H - y); words(w, f); cs.endText(); at += width("$w ", f, size) + ws }
                    return
                }
                cs.beginText(); cs.setFont(f, size); cs.newLineAtOffset(x, H - y); words(s, f); cs.endText()
            }
            fun note(s: String, x: Float, y: Float, r: Float, kind: Kind) { lines += Line(s, x, y, r, item, kind) }
            fun rule(l: Float, r: Float, y: Float) {
                val a = l - spec.overhang; val b = r + spec.overhang; val t = 0.75f
                when (spec.rule) {
                    Rule.STROKE -> { cs.setStrokingColor(0x1F / 255f, 0x3A / 255f, 0x5F / 255f); cs.setLineWidth(t); cs.moveTo(a, H - y - t / 2); cs.lineTo(b, H - y - t / 2); cs.stroke() }
                    Rule.FILL -> { colour(0x1F3A5F); cs.addRect(a, H - y - t, b - a, t); cs.fill(); colour(0) }
                    Rule.BORDER -> { colour(0x1F3A5F); cs.moveTo(a, H - y); cs.lineTo(b, H - y); cs.lineTo(b, H - y - t); cs.lineTo(a, H - y - t); cs.closePath(); cs.fill(); colour(0) }
                }
                rules += DocRect(a, y, b, y + t)
            }
            fun wrap(s: String, w: Float, f: PDFont): List<String> {
                val out = ArrayList<String>(); var line = ""
                for (word in s.split(' ')) { val n = if (line.isEmpty()) word else "$line $word"; if (width(n, f, spec.size) > w && line.isNotEmpty()) { out += line; line = word } else line = n }
                return out + line
            }
            fun bullet(x: Float, y: Float) {
                bullets += x to y
                when (spec.bullet) {
                    Bullet.INLINE -> Unit
                    Bullet.SEPARATE -> show(x, y, "•", reg, spec.size)
                    Bullet.SYMBOL -> show(x, y, "•", PDType1Font.SYMBOL, spec.size)
                    Bullet.LARGE -> show(x, y + 2.2f, "•", PDType1Font.TIMES_ROMAN, spec.size * 1.8f)
                    Bullet.CIRCLE -> {
                        val r = 1.6f; val k = r * 0.5523f; val cx = x + r; val cy = H - (y - spec.size * 0.33f)
                        cs.moveTo(cx + r, cy); cs.curveTo(cx + r, cy + k, cx + k, cy + r, cx, cy + r); cs.curveTo(cx - k, cy + r, cx - r, cy + k, cx - r, cy)
                        cs.curveTo(cx - r, cy - k, cx - k, cy - r, cx, cy - r); cs.curveTo(cx + k, cy - r, cx + r, cy - k, cx + r, cy); cs.closePath(); cs.fill()
                    }
                }
            }
            /** Items from baseline [y0]; the baseline after the last. A bold label ends at the colon. */
            fun items(texts: List<String>, l: Float, r: Float, y0: Float): Float {
                var y = y0
                for (t in texts) {
                    item++
                    val hang = if (spec.bullet == Bullet.INLINE) width("•  ", reg, spec.size) else 14f
                    val x = l + hang
                    val rows = wrap(t, r - x, reg)
                    rows.forEachIndexed { i, row ->
                        if (i > 0) y += spec.pitch
                        if (i == 0) bullet(l, y)
                        val label = if (i == 0 && ':' in row) row.substringBefore(':') + ":" else ""
                        if (label.isNotEmpty() && spec.bullet != Bullet.INLINE) {
                            show(x, y, label, bold, spec.size)
                            val x2 = x + width("$label ", bold, spec.size)
                            show(x2, y, row.removePrefix("$label "), reg, spec.size)
                            note(row, x, y, x2 + width(row.removePrefix("$label "), reg, spec.size), Kind.ITEM)
                        } else {
                            val ws = if (spec.justified && i < rows.lastIndex) (r - x - width(row, reg, spec.size)) / row.count { it == ' ' } else 0f
                            if (spec.bullet == Bullet.INLINE && i == 0) show(l, y, "•  $row", reg, spec.size) else show(x, y, row, reg, spec.size, ws)
                            note(row, x, y, if (ws != 0f) r else x + width(row, reg, spec.size), Kind.ITEM)
                        }
                    }
                    y += spec.itemGap
                }
                return y - spec.itemGap
            }
            /** A heading at baseline [y] with its rule under it; the baseline of the text after it. */
            fun heading(s: String, l: Float, r: Float, y: Float): Float {
                item++
                colour(0x1F3A5F); show(l, y, s, bold, 12f); colour(0)
                note(s, l, y, l + width(s, bold, 12f), Kind.HEADING)
                rule(l, r, y + 4f)
                return y + 17f
            }
            fun body(s: String, l: Float, r: Float, y0: Float): Float {
                item++
                var y = y0
                val rows = wrap(s, r - l, reg)
                rows.forEachIndexed { i, row ->
                    if (i > 0) y += spec.pitch
                    val ws = if (spec.justified && i < rows.lastIndex) (r - l - width(row, reg, spec.size)) / row.count { it == ' ' } else 0f
                    show(l, y, row, reg, spec.size, ws); note(row, l, y, if (ws != 0f) r else l + width(row, reg, spec.size), Kind.BODY)
                }
                return y
            }
            val left = if (spec.twoColumns) 215f else 60f
            val right = W - 50f
            fun centred(s: String, f: PDFont, size: Float, y: Float, kind: Kind) {
                item++
                val x = (left + right - width(s, f, size)) / 2f
                show(x, y, s, f, size); note(s, x, y, x + width(s, f, size), kind)
            }
            centred("Quilla Fernsby", bold, 22f, 70f, Kind.NAME)
            centred("12 Mill Row, Llanfoo | quilla@example.org", reg, spec.size, 88f, Kind.CONTACT)
            var y = heading("SUMMARY", left, right, 112f)
            y = body(SUMMARY, left, right, y)
            y = heading("PRACTICAL SKILLS", left, right, y + 19f)
            y = items(SKILLS, left, right, y)
            y = heading("VILLAGE WORK", left, right, y + 19f)
            item++
            show(left, y, "Community Garden Project", bold, spec.size); note("Community Garden Project", left, y, left + width("Community Garden Project", bold, spec.size), Kind.TITLE)
            y += 12f
            item++
            show(left, y, "Tools: spade, rake, patience", italic, 9f); note("Tools: spade, rake, patience", left, y, left + width("Tools: spade, rake, patience", italic, 9f), Kind.TITLE)
            y = items(WORK, left, right, y + 15f)
            y = heading("REFERENCES", left, right, y + 19f)
            body("Glad to give two names on request", left, right, y)
            if (spec.twoColumns) {
                var z = heading("INTERESTS", 40f, 180f, 112f)
                for (s in SIDE) { item++; show(40f, z, s, reg, spec.size); note(s, 40f, z, 40f + width(s, reg, spec.size), Kind.BODY); z += 16f }
                z = heading("SCHOOLING", 40f, 180f, z + 14f)
                body("Certificate in dry stone walling and field drainage, with merit", 40f, 180f, z)
            }
        }
        val file = File(dir, "cv_${spec.name}.pdf")
        doc.save(file)
        doc.close()
        return Cv(spec, file, lines, rules, bullets)
    }
}
