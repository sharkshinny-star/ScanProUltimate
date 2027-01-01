package com.example.scanpro.imaging

import com.example.scanpro.imaging.PdfTextEditor.Family
import com.example.scanpro.imaging.doc.DocClusters
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDType3Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.util.Locale

/**
 * Letters that no font of the PDF, of the app or of the phone can write (a tick, an emoji, Chinese), drawn as the phone shows
 * them (F896). Each becomes a letter of a Type 3 font made here: it looks as it did while it was typed and is still text that
 * is found, copied and edited again. One such letter used to take every word of its line with it.
 */
internal class DrawnLetters(private val doc: PDDocument, private val shaper: PdfTextEditor.Shaper) {
    /** The look of the letters: the phone's family, weight and slant; and [name], the font the words around them are in. */
    data class Look(val family: Family, val bold: Boolean, val italic: Boolean, val name: String)

    private class Glyph(val width: Float, val outline: List<FloatArray>, val picture: PdfTextEditor.Picture?)

    /** One Type 3 font: a letter is one byte, so it holds up to [MOST]. */
    private class Font(val dict: COSDictionary, val font: PDType3Font, val reads: PDStream) {
        val codes = LinkedHashMap<String, Int>()
        val names = COSArray()
        var last = 0
        val widths = COSArray()
        val box = floatArrayOf(0f, 0f, 0f, 0f)
    }

    private val glyphs = HashMap<Pair<Look, String>, Glyph?>()
    private val fonts = HashMap<Look, ArrayList<Font>>()
    private val images = HashMap<PdfTextEditor.Picture, PDImageXObject>()

    /** How wide [text] is, for each point of its size. A letter with nothing to draw (a control character) takes no room. */
    fun width(text: String, look: Look): Float = clusters(text).sumOf { (glyph(it, look)?.width ?: 0f).toDouble() }.toFloat()

    /** Shows [text] at [size] from the current point of the text object open in [stream]; the font set there is changed. */
    fun show(stream: PDPageContentStream, text: String, look: Look, size: Float) {
        var current: Font? = null
        val codes = StringBuilder()
        fun flush() {
            if (codes.isEmpty()) return
            stream.setFont(current!!.font, size)
            @Suppress("DEPRECATION") stream.appendRawCommands("<$codes> Tj\n")
            codes.clear()
        }
        for (letter in clusters(text)) {
            val glyph = glyph(letter, look) ?: continue
            val font = fontOf(letter, look, glyph)
            if (font !== current) { flush(); current = font }
            codes.append("%02X".format(Locale.ROOT, font.codes.getValue(letter)))
        }
        flush()
    }

    /** [letter] as a picture of the page, when the phone draws it in colours of its own (an emoji) and not with an outline. */
    fun picture(letter: String): Pair<PDImageXObject, PdfTextEditor.Picture>? {
        val picture = glyph(letter, PICTURES)?.picture ?: return null
        return imageOf(picture) to picture
    }

    private fun imageOf(picture: PdfTextEditor.Picture) = images.getOrPut(picture) { LosslessFactory.createFromImage(doc, picture.bitmap) }

    private fun glyph(letter: String, look: Look): Glyph? = glyphs.getOrPut(look.copy(name = "") to letter) {
        if (letter.all { it.isISOControl() }) return@getOrPut null
        runCatching {
            val width = shaper.width(letter, look.family, look.bold, look.italic).takeIf { it.isFinite() && it >= 0f } ?: return@runCatching null
            val outline = shaper.outline(letter, look.family, look.bold, look.italic).filter { it.size >= 6 }
            val picture = if (outline.isEmpty()) shaper.picture(letter) else null
            if (outline.isEmpty() && picture == null && !letter.isBlank()) null else Glyph(width, outline, picture)
        }.getOrNull()
    }

    private fun fontOf(letter: String, look: Look, glyph: Glyph): Font {
        val own = fonts.getOrPut(look) { ArrayList() }
        own.firstOrNull { letter in it.codes }?.let { return it }
        val font = own.lastOrNull()?.takeIf { it.last < MOST } ?: newFont(look).also { own += it }
        add(font, letter, glyph)
        return font
    }

    private fun newFont(look: Look): Font {
        val reads = PDStream(doc)
        val dict = COSDictionary().apply {
            setItem(COSName.TYPE, COSName.FONT)
            setItem(COSName.SUBTYPE, COSName.TYPE3)
            // Called as the font of the words around them is: read again, the line is in one font.
            setItem(COSName.NAME, COSName.getPDFName(look.name))
            setItem(COSName.FONT_MATRIX, numbers(0.001f, 0f, 0f, 0.001f, 0f, 0f))
            setItem(COSName.CHAR_PROCS, COSDictionary())
            setItem(COSName.RESOURCES, COSDictionary())
            setItem(COSName.TO_UNICODE, reads.cosObject)
        }
        return Font(dict, PDType3Font(dict), reads)
    }

    /** Gives [letter] the next code of [font], with its shape, its width and what it reads. */
    private fun add(font: Font, letter: String, glyph: Glyph) {
        fun next(name: COSName, width: String): Int {
            if (font.last == 0) font.names.add(COSInteger.ONE)
            font.names.add(name)
            font.widths.add(COSFloat(width))
            return ++font.last
        }
        // Not 32: a PDF's word spacing widens that code whatever it is (F895).
        if (font.last == 31) next(COSName.getPDFName(".notdef"), "0")
        val code = font.last + 1
        font.codes[letter] = code
        val name = COSName.getPDFName("g$code")
        val body = StringBuilder()
        val wide = glyph.width * UNITS
        val picture = glyph.picture
        if (picture != null) {
            grow(font, picture.left * UNITS, picture.bottom * UNITS, (picture.left + picture.width) * UNITS, (picture.bottom + picture.height) * UNITS)
            // In its own colours.
            body.append(number(wide)).append(" 0 d0\nq ").append(number(picture.width * UNITS)).append(" 0 0 ").append(number(picture.height * UNITS)).append(' ')
                .append(number(picture.left * UNITS)).append(' ').append(number(picture.bottom * UNITS)).append(" cm /").append(name.name).append(" Do Q\n")
            val resources = font.dict.getDictionaryObject(COSName.RESOURCES) as COSDictionary
            val drawings = resources.getDictionaryObject(COSName.XOBJECT) as? COSDictionary ?: COSDictionary().also { resources.setItem(COSName.XOBJECT, it) }
            drawings.setItem(name, imageOf(picture).cosObject)
        } else {
            val xs = glyph.outline.flatMap { c -> c.filterIndexed { i, _ -> i % 2 == 0 } }
            val ys = glyph.outline.flatMap { c -> c.filterIndexed { i, _ -> i % 2 == 1 } }
            val box = if (xs.isEmpty()) floatArrayOf(0f, 0f, 0f, 0f) else floatArrayOf(xs.min() * UNITS, ys.min() * UNITS, xs.max() * UNITS, ys.max() * UNITS)
            grow(font, box[0], box[1], box[2], box[3])
            // In the colour the words are written in.
            body.append(number(wide)).append(" 0 ").append(box.joinToString(" ", transform = ::number)).append(" d1\n")
            for (contour in glyph.outline) {
                for (i in contour.indices step 2) body.append(number(contour[i] * UNITS)).append(' ').append(number(contour[i + 1] * UNITS)).append(if (i == 0) " m\n" else " l\n")
                body.append("h\n")
            }
            if (glyph.outline.isNotEmpty()) body.append("f\n")
        }
        (font.dict.getDictionaryObject(COSName.CHAR_PROCS) as COSDictionary).setItem(name, streamOf(body.toString()))
        next(name, number(wide))
        font.dict.setItem(COSName.ENCODING, COSDictionary().apply { setItem(COSName.TYPE, COSName.ENCODING); setItem(COSName.DIFFERENCES, font.names) })
        font.dict.setItem(COSName.WIDTHS, font.widths)
        font.dict.setInt(COSName.FIRST_CHAR, 1)
        font.dict.setInt(COSName.LAST_CHAR, code)
        font.dict.setItem(COSName.FONT_BBOX, numbers(*font.box))
        write(font.reads, readsAs(font.codes))
    }

    private fun grow(font: Font, x0: Float, y0: Float, x1: Float, y1: Float) {
        val b = font.box
        b[0] = minOf(b[0], x0); b[1] = minOf(b[1], y0); b[2] = maxOf(b[2], x1); b[3] = maxOf(b[3], y1)
    }

    private fun streamOf(text: String) = PDStream(doc).also { write(it, text) }.cosObject

    private fun write(stream: PDStream, text: String) = stream.createOutputStream(COSName.FLATE_DECODE).use { it.write(text.toByteArray(Charsets.ISO_8859_1)) }

    /** The ToUnicode table of [codes]: what each letter reads when it is searched for or copied. */
    private fun readsAs(codes: Map<String, Int>): String = buildString {
        append("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n")
        append("/CMapName /Adobe-Identity-UCS def\n/CMapType 2 def\n1 begincodespacerange\n<00> <FF>\nendcodespacerange\n")
        for (part in codes.entries.chunked(100)) {
            append(part.size).append(" beginbfchar\n")
            for ((letter, code) in part) append("<%02X> <".format(Locale.ROOT, code)).append(letter.map { "%04X".format(Locale.ROOT, it.code) }.joinToString("")).append(">\n")
            append("endbfchar\n")
        }
        append("endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n")
    }

    companion object {
        /** Letters in one font (codes 1 to 255). */
        private const val MOST = 255
        private const val UNITS = 1000f
        private val PICTURES = Look(Family.SANS, bold = false, italic = false, name = "")

        /** [text] cut into the letters a reader sees: an emoji of several parts, or a letter with its accents, is one. */
        fun clusters(text: String): List<String> = DocClusters.boundaries(text).zipWithNext { a, b -> text.substring(a, b) }

        private fun numbers(vararg values: Float) = COSArray().apply { for (v in values) add(COSFloat(number(v))) }

        private fun number(value: Float): String =
            if (!value.isFinite()) "0" else java.math.BigDecimal(value.toDouble()).setScale(3, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }
}
