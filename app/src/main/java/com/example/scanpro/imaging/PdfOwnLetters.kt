package com.example.scanpro.imaging

import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.os.Build
import com.tom_roush.fontbox.cmap.CMap
import com.tom_roush.fontbox.cmap.CMapParser
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.font.PDCIDFontType2
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDSimpleFont
import com.tom_roush.pdfbox.pdmodel.font.PDTrueTypeFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1CFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.font.PDType3Font
import com.tom_roush.pdfbox.pdmodel.font.PDVectorFont
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.abs

/**
 * The letters a PDF's own embedded font can write, and the code each is written with (F949).
 *
 * Most programs embed a cut-down copy whose letters are numbered in their own way (1, 2, 3 for "T", "e", "r"); the PDF's
 * ToUnicode table says which letter each number reads as. PDFBox writes with the font's own tables, which such a copy
 * lacks, so [PDFont.encode] refused every letter, and a changed line came back in Helvetica although "Same as PDF" was
 * chosen. [writable] gives the same font, writing with the codes the PDF itself uses.
 */
internal object PdfOwnLetters {
    private val writers = WeakHashMap<COSDictionary, WeakReference<PDFont>>()
    private val seen = WeakHashMap<COSDictionary, HashMap<Int, Boolean>>()

    /** [font] as a font that can write each letter the PDF's table names; [font] itself when it already can, or when there is no table. */
    fun writable(font: PDFont): PDFont {
        if (font is PDType3Font || font is Writer || !font.isEmbedded) return font
        val dict = font.cosObject
        synchronized(writers) { writers[dict]?.get() }?.let { return it }
        val made = runCatching {
            val table = Table.of(font) ?: return font
            if (table.codes.isEmpty() || table.codes.all { (letter, code) -> encoded(font, letter)?.contentEquals(table.bytes(code)) == true }) return font
            // The font's own table is asked for letters the PDF does not name, unless it is wrong about one it does (F957).
            table.asksFont = table.codes.none { (letter, code) ->
                val own = encoded(font, letter)
                own != null && !own.contentEquals(table.bytes(code)) && !same(outline(font, numberOf(own)), outline(font, code))
            }
            when (font) {
                is PDTrueTypeFont -> OwnTrueType(dict, table)
                is PDType0Font -> OwnType0(dict, table)
                is PDType1CFont -> OwnType1C(dict, table)
                is PDType1Font -> OwnType1(dict, table)
                else -> null
            }
        }.getOrNull() ?: return font
        synchronized(writers) { writers[dict] = WeakReference(made) }
        return made
    }

    /** The letters [font] writes, each with its code: from its ToUnicode table, else (a simple font) from its encoding's names. */
    fun codes(font: PDFont): Map<Int, Int> {
        if (font is PDType3Font || !font.isEmbedded) return emptyMap()
        Table.of(font)?.codes?.takeIf { it.isNotEmpty() }?.let { return it }
        val simple = font as? PDSimpleFont ?: return emptyMap()
        val encoding = simple.encoding ?: return emptyMap()
        val out = LinkedHashMap<Int, Int>()
        for (code in 0..255) {
            val name = encoding.getName(code)
            if (name == ".notdef") continue
            val letter = simple.glyphList?.toUnicode(name)?.let(::single) ?: continue
            if (letter !in out && there(font, code)) out[letter] = code
        }
        return out
    }

    /**
     * Whether a font file's own table of letters ([place]: a letter's place in the file, 0 for none) says the same as the PDF
     * does. Some programs put the PDF's own numbers in a table marked as one of ordinary letters; a PDF reader never looks
     * at it, but Android does, and drew "dRupyter" for "Jupyter" (F957). One letter that differs is enough: the file is
     * not to be used by its table. Two places with the same shape are the same letter. A cut-down copy must also list every
     * letter the PDF has of it; a whole font may leave some out (a joined "fi").
     */
    fun agrees(font: PDFont, place: (Int) -> Int): Boolean {
        val cut = font.name.orEmpty().getOrNull(6) == '+'
        return codes(font).all { (letter, code) ->
            if (Character.isWhitespace(letter) || Character.isSpaceChar(letter)) return@all true
            val real = placeOf(font, code) ?: return false
            val named = place(letter)
            if (named == 0) !cut else named == real || same(shapeAt(font, named), shapeAt(font, real))
        }
    }

    private fun placeOf(font: PDFont, code: Int): Int? = runCatching {
        when (font) {
            is PDTrueTypeFont -> font.codeToGID(code)
            is PDType0Font -> font.codeToGID(code)
            else -> null
        }
    }.getOrNull()

    private fun shapeAt(font: PDFont, place: Int): Path? = runCatching {
        val file = if (font is PDTrueTypeFont) font.trueTypeFont else ((font as? PDType0Font)?.descendantFont as? PDCIDFontType2)?.trueTypeFont
        file?.glyph?.getGlyph(place)?.path
    }.getOrNull()

    /** Whether two outlines are alike: as large, in the same place, and as long. */
    private fun same(a: Path?, b: Path?): Boolean {
        if (a == null || b == null) return false
        val p = RectF().also { a.computeBounds(it, true) }
        val q = RectF().also { b.computeBounds(it, true) }
        return abs(p.left - q.left) <= 1f && abs(p.top - q.top) <= 1f && abs(p.right - q.right) <= 1f && abs(p.bottom - q.bottom) <= 1f && abs(length(a) - length(b)) <= 2f
    }

    private fun length(path: Path): Float {
        val measure = PathMeasure(path, false)
        var total = 0f
        do total += measure.length while (measure.nextContour())
        return total
    }

    /** The outline of [code] in [font], in units of [unit] to the letter's size; null when there is none. */
    fun outline(font: PDFont, code: Int): Path? = runCatching {
        when (font) {
            is PDVectorFont -> font.getPath(code)
            is PDType1CFont -> font.getPath(font.codeToName(code))
            is PDType1Font -> font.getPath(font.codeToName(code))
            else -> null
        }
    }.getOrNull()

    /** What one unit of [outline] is worth, as a part of the letter's size. */
    fun unit(font: PDFont): Float = runCatching {
        when (font) {
            is PDTrueTypeFont -> 1f / font.trueTypeFont.unitsPerEm
            is PDType0Font -> (font.descendantFont as? PDCIDFontType2)?.let { 1f / it.trueTypeFont.unitsPerEm } ?: font.fontMatrix.scaleX
            else -> font.fontMatrix.scaleX
        }
    }.getOrNull()?.takeIf { it.isFinite() && it > 0f } ?: 0.001f

    /**
     * False only for a letter whose code draws nothing although it is not a space: a cut-down font keeps such places
     * for the letters it dropped, and text written with them is there but cannot be seen.
     */
    fun drawn(font: PDFont, code: Int): Boolean {
        val known = synchronized(seen) { seen.getOrPut(font.cosObject) { HashMap() } }
        synchronized(known) { known[code] }?.let { return it }
        // Only a cut-down copy ("ABCDEF+Name") has places with their shapes taken out.
        val shows = there(font, code) && (font.name.orEmpty().getOrNull(6) != '+' || blank(font, code) || outline(font, code)?.isEmpty != true)
        synchronized(known) { known[code] = shows }
        return shows
    }

    private fun there(font: PDFont, code: Int): Boolean = runCatching {
        when (font) {
            is PDVectorFont -> font.hasGlyph(code)
            is PDType1CFont -> font.hasGlyph(font.codeToName(code))
            is PDType1Font -> font.hasGlyph(font.codeToName(code))
            else -> true
        }
    }.getOrDefault(false)

    private fun blank(font: PDFont, code: Int) = runCatching { font.toUnicode(code) }.getOrNull()?.isBlank() == true

    /** [path]'s closed outlines as x0, y0, x1, y1…: straight pieces within [error] units of the curves. */
    fun contours(path: Path, error: Float): List<FloatArray> {
        val out = ArrayList<FloatArray>()
        val measure = PathMeasure(path, false)
        val point = FloatArray(2)
        do {
            val length = measure.length
            if (length <= 0f) continue
            val points = if (Build.VERSION.SDK_INT >= 26) {
                val contour = Path()
                measure.getSegment(0f, length, contour, true)
                val approximate = contour.approximate(error)
                FloatArray((approximate.size / 3) * 2) { i -> approximate[i / 2 * 3 + 1 + i % 2] }
            } else {
                val steps = (length / (error * 12f)).toInt().coerceIn(8, 600)
                FloatArray(steps * 2).also { made ->
                    for (step in 0 until steps) {
                        measure.getPosTan(length * step / steps, point, null)
                        made[step * 2] = point[0]
                        made[step * 2 + 1] = point[1]
                    }
                }
            }
            if (points.size >= 6) out += points
        } while (measure.nextContour())
        return out
    }

    private fun numberOf(bytes: ByteArray): Int = bytes.fold(0) { n, b -> (n shl 8) or (b.toInt() and 0xFF) }

    private fun encoded(font: PDFont, letter: Int): ByteArray? = runCatching { font.encode(String(Character.toChars(letter))) }.getOrNull()

    private fun single(text: String): Int? = text.takeIf { it.isNotEmpty() && it.codePointCount(0, it.length) == 1 }?.codePointAt(0)?.takeIf { it > 0 && it != 0xFFFD }

    /** The PDF's ToUnicode table turned round: [codes] by letter, each [size] bytes long, and what every code reads as. */
    private class Table(private val map: CMap, val codes: Map<Int, Int>, private val size: Int) {
        var asksFont = true

        fun bytes(code: Int): ByteArray = ByteArray(size) { i -> (code shr (8 * (size - 1 - i))).toByte() }

        /** What to write for [letter]: the PDF's code, else [other]'s when the PDF does not read that code as something else. */
        fun write(letter: Int, other: (Int) -> ByteArray): ByteArray {
            codes[letter]?.let { return bytes(it) }
            require(asksFont) { "The font's own table is wrong" }
            val made = other(letter)
            val reads = map.toUnicode(numberOf(made))
            require(reads == null || single(reads) == letter) { "Code of another letter" }
            return made
        }

        companion object {
            fun of(font: PDFont): Table? {
                val stream = font.cosObject.getDictionaryObject(COSName.TO_UNICODE) as? COSStream ?: return null
                val map = runCatching { stream.createInputStream().use { CMapParser().parse(it) } }.getOrNull()?.takeIf { it.hasUnicodeMappings() } ?: return null
                val size = if (font is PDType0Font) codeLength(font) ?: return null else 1
                val codes = LinkedHashMap<Int, Int>()
                for (code in 0 until if (size == 1) 256 else 0x10000) {
                    val letter = map.toUnicode(code)?.let(::single) ?: continue
                    if (letter !in codes && there(font, code)) codes[letter] = code
                }
                return Table(map, codes, size)
            }

            /** How many bytes each of a composite font's codes has, where they are all alike: 2 for nearly every one. */
            private fun codeLength(font: PDType0Font): Int? = when {
                font.cMap.name?.startsWith("Identity-") == true -> 2
                else -> listOf(0x41, 0x4141).mapNotNull { code ->
                    val bytes = if (code > 0xFF) byteArrayOf(0x41, 0x41) else byteArrayOf(0x41)
                    runCatching { bytes.inputStream().let { s -> font.readCode(s); if (s.available() == 0) bytes.size else null } }.getOrNull()
                }.let { read -> if (read.contains(1)) null else read.firstOrNull() }
            }
        }
    }

    private interface Writer
    private class OwnTrueType(dict: COSDictionary, private val table: Table) : PDTrueTypeFont(dict), Writer {
        override fun encode(unicode: Int): ByteArray = table.write(unicode) { super.encode(it) }
    }
    private class OwnType0(dict: COSDictionary, private val table: Table) : PDType0Font(dict), Writer {
        override fun encode(unicode: Int): ByteArray = table.write(unicode) { super.encode(it) }
    }
    private class OwnType1C(dict: COSDictionary, private val table: Table) : PDType1CFont(dict), Writer {
        override fun encode(unicode: Int): ByteArray = table.write(unicode) { super.encode(it) }
        // PDFBox measures by its own idea of each letter's name; the codes written are what counts.
        override fun getStringWidth(string: String): Float = widthOf(this, string)
    }
    private class OwnType1(dict: COSDictionary, private val table: Table) : PDType1Font(dict), Writer {
        override fun encode(unicode: Int): ByteArray = table.write(unicode) { super.encode(it) }
    }

    private fun widthOf(font: PDFont, text: String): Float {
        val input = font.encode(text).inputStream()
        var total = 0f
        while (input.available() > 0) total += font.getWidth(font.readCode(input))
        return total
    }
}
