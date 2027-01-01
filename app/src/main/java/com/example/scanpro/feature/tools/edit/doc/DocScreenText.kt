package com.example.scanpro.feature.tools.edit.doc

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.doc.DocFontChain
import com.example.scanpro.imaging.doc.DocLayout
import com.example.scanpro.imaging.doc.EmbeddedFont
import com.example.scanpro.imaging.doc.FontLink
import com.example.scanpro.imaging.doc.RunStyle
import java.io.File
import kotlin.math.floor

/**
 * Measures and draws one page's text on the main thread, so what is typed shows at once where the save will put it. The
 * widths are the save's own ([DocScreenFonts.ready] reads them from the PDF beforehand); a letter it did not foresee, and
 * all of them until they are read ([plain]), are measured by the typeface that draws them. For the main thread only.
 */
internal class DocScreenText(
    private val advances: Map<Face, Map<Char, Float>> = emptyMap(),
    private val embedded: Map<String, EmbeddedFont?> = emptyMap(),
    private val faces: Map<File, Typeface?> = emptyMap(),
    private val shaper: PdfTextEditor.Shaper? = null,
    /** The typeface of a font the app carries, for text set in one; null for any other. */
    private val carried: (RunStyle) -> Typeface? = { null },
    /** How wide the letters a font draws as one joined shape are ("ti", F881), as the save measures them. */
    private val joined: Map<Face, Map<String, Float>> = emptyMap()
) {
    /** What decides a letter's width besides its size. */
    data class Face(val fontRef: String, val family: PdfTextEditor.Family, val bold: Boolean, val italic: Boolean) {
        constructor(s: RunStyle) : this(s.fontRef, s.family, s.bold, s.italic)
    }

    private val chain = DocFontChain({ embedded[it] })
    private val links = HashMap<Pair<Face, String>, List<Pair<IntRange, FontLink>>>()
    private val widths = HashMap<Pair<Face, String>, Float>()
    private val families = HashMap<Typeface, FontFamily>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)

    private fun runs(text: String, style: RunStyle): List<Pair<IntRange, FontLink>> {
        if (links.size > KEPT) links.clear()
        return links.getOrPut(Face(style) to text) { chain.runs(style, text) }
    }

    private fun face(link: FontLink, style: RunStyle): Typeface = when (link) {
        is FontLink.Pdf -> faces[link.font.file]?.let { Typeface.create(it, DocScreenFonts.styleOf(style)) } ?: DocScreenFonts.systemTypeface(style.family, style.bold, style.italic)
        is FontLink.Standard -> DocScreenFonts.standardFace(link.family, style, carried)
        is FontLink.System -> DocScreenFonts.systemTypeface(link.family, style.bold, style.italic)
        is FontLink.Script -> DocScreenFonts.systemTypeface(style.family, style.bold, style.italic)
    }

    /** How wide [text] is drawn by the typefaces, for each point of its size. */
    private fun drawnWidth(text: String, style: RunStyle): Float {
        paint.textSize = EM
        return runs(text, style).sumOf { (range, link) -> paint.typeface = face(link, style); paint.measureText(text, range.first, range.last + 1).toDouble() }.toFloat() / EM
    }

    /** How wide the save makes [text], for each point of its size, letter by letter; null when it has a letter not measured beforehand. */
    private fun savedWidth(text: String, style: RunStyle): Float? {
        val table = advances[Face(style)] ?: return null
        val shapes = joined[Face(style)].orEmpty()
        val own = if (shapes.isEmpty()) null else embedded[style.fontRef]
        var total = 0.0
        var i = 0
        while (i < text.length) {
            val n = own?.joinedAt(text, i) ?: 0
            total += (if (n > 0) shapes[text.substring(i, i + n)] else table[text[i]]) ?: return null
            i += maxOf(n, 1)
        }
        return total.toFloat()
    }

    val measure = DocLayout.TextShaper { text, style ->
        if (text.isEmpty()) 0f else {
            if (widths.size > KEPT) widths.clear()
            style.size * widths.getOrPut(Face(style) to text) {
                if (shaper != null && PdfTextEditor.needsShaping(text)) shaper.width(text, style.family, style.bold, style.italic)
                else savedWidth(text, style) ?: drawnWidth(text, style)
            }
        }
    }

    /** Whether letters [drawn] wide can be stretched to [room]: much more or less, and the typeface's own widths are not to be trusted (F1001). */
    private fun trusted(drawn: Float, room: Float) = room <= 0f || drawn > 0f && room / drawn in 0.4f..2.5f

    /**
     * The typeface most of [text] is drawn in, for a text field, and how wide [text] is in it when its letters are [size] pixels
     * large. [room] is how wide it is to be: a typeface with no such widths gives way to the phone's, as the letters are clear.
     */
    fun fieldFace(text: String, style: RunStyle, size: Float, room: Float = 0f): Pair<FontFamily, Float> {
        val own = face(runs(text, style).maxByOrNull { (range, _) -> range.last - range.first }?.second ?: FontLink.System(style.family), style)
        paint.textSize = size
        paint.typeface = own
        val face = if (trusted(paint.measureText(text), room)) own else DocScreenFonts.systemTypeface(style.family, style.bold, style.italic)
        paint.typeface = face
        return families.getOrPut(face) { FontFamily(face) } to paint.measureText(text)
    }

    /**
     * The largest whole size up to [size] at which letters of [text] in [style] are no taller than [high] pixels. A text field
     * makes no line lower than its letters: over fonts taller than the page's lines, each paragraph pushed the next ones, and
     * the cursor with them, further down than the words on the page (F956).
     */
    fun fieldSize(text: String, style: RunStyle, size: Float, high: Int): Float {
        paint.typeface = face(runs(text, style).maxByOrNull { (range, _) -> range.last - range.first }?.second ?: FontLink.System(style.family), style)
        paint.textSize = EM
        val m = paint.fontMetrics
        // Letters of other scripts can come from another font of the phone's, some of them nearly twice as tall as their size.
        val tall = maxOf((m.descent - m.ascent) / EM, if (text.all { it.code < 0x250 }) 1.4f else 2f)
        return minOf(size, floor((high - 1) / tall)).coerceAtLeast(1f)
    }

    /** Draws [piece] on [baseline] in points, each letter in its own font, all of it as wide as the layout says, with its underline or line through. */
    fun draw(canvas: Canvas, piece: DocLayout.Piece, baseline: Float) {
        val style = piece.style
        paint.color = 0xFF000000.toInt() or style.colour
        if (piece.text.isNotBlank()) {
            val cut = runs(piece.text, style)
            val drawn = drawnWidth(piece.text, style) * style.size
            val factor = if (drawn > 0f && piece.width > 0f) piece.width / drawn else 1f
            paint.textSize = style.size
            var x = piece.x
            if (!trusted(drawn, piece.width) && !PdfTextEditor.needsShaping(piece.text)) {
                // Each letter where the PDF's own widths put it, not stretched.
                for ((range, link) in cut) {
                    paint.typeface = face(link, style)
                    for (i in range) canvas.drawText(piece.text, i, i + 1, piece.x + measure.width(piece.text.substring(0, i), style), baseline, paint)
                }
            } else for ((range, link) in cut) {
                paint.typeface = face(link, style)
                canvas.save()
                canvas.translate(x, baseline)
                canvas.scale(factor, 1f)
                canvas.drawText(piece.text, range.first, range.last + 1, 0f, 0f, paint)
                canvas.restore()
                x += paint.measureText(piece.text, range.first, range.last + 1) * factor
            }
        }
        val s = style.size
        if (style.underline) canvas.drawRect(piece.x, baseline + s * 0.08f, piece.right, baseline + s * 0.14f, paint)
        if (style.strike) canvas.drawRect(piece.x, baseline - s * 0.31f, piece.right, baseline - s * 0.25f, paint)
    }

    companion object {
        private const val EM = 100f
        private const val KEPT = 4000
        /** Before the PDF's fonts are read, and when they cannot be: the phone's typefaces measure. */
        fun plain() = DocScreenText()
    }
}
