package com.example.scanpro.imaging

import android.graphics.Matrix
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.os.Build
import com.tom_roush.fontbox.cmap.CMap
import com.tom_roush.fontbox.cmap.CMapParser
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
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
import java.text.Normalizer
import java.util.WeakHashMap
import kotlin.math.abs

/**
 * The letters a PDF's own embedded font can write, and the code each is written with (F949).
 *
 * Most programs embed a cut-down copy whose letters are numbered in their own way (1, 2, 3 for "T", "e", "r"); the PDF's
 * ToUnicode table says which letter each number reads as. PDFBox writes with the font's own tables, which such a copy
 * lacks, so [PDFont.encode] refused every letter, and a changed line came back in Helvetica although "Same as PDF" was
 * chosen. [writable] gives the same font, writing with the codes the PDF itself uses.
 *
 * Many fonts also draw some letters as one joined shape ("ti", "tt", "ffi"), which has a code of its own. [join] puts such
 * codes in a text before it is measured or written, so a changed line keeps its joined letters like the lines around it, and
 * a word whose "f" is only there as part of "ffi" can still be written in its own font (F881).
 */
internal object PdfOwnLetters {
    private val writers = WeakHashMap<COSDictionary, WeakReference<PDFont>>()
    /** Fonts that write rightly by themselves, each with the table of letters it was found to (looked through once, not for every piece of a line). */
    private val able = WeakHashMap<COSDictionary, WeakReference<COSBase>>()
    private val seen = WeakHashMap<COSDictionary, HashMap<Int, Boolean>>()

    /**
     * [font] as a font that can write each letter the PDF's table names; [font] itself when it already can, or when there is no
     * table. One of thousands of letters that is only named in the file (Chinese, Japanese, Korean) never can: PDFBox writes the
     * numbers its own stand-in for it has, which are other letters in every PDF reader (F979).
     */
    fun writable(font: PDFont): PDFont {
        val outside = !font.isEmbedded
        if (font is Writer || outside && font !is PDType0Font) return font
        val dict = font.cosObject
        synchronized(writers) { writers[dict]?.get() }?.let { return it }
        val names: COSBase = dict.getDictionaryObject(COSName.TO_UNICODE) ?: dict
        // Letters only a page told of, or shapes no letter is known for: the font alone cannot write those.
        val more = !outside && (synchronized(heard) { dict in heard } || synchronized(silent) { silent[dict] }?.let { s -> synchronized(s) { s.containsValue(true) } } == true)
        if (!more && synchronized(able) { able[dict]?.get() } === names) return font
        fun asItIs(): PDFont { synchronized(able) { able[dict] = WeakReference(names) }; return font }
        val made = runCatching {
            if (outside) return@runCatching OwnType0(dict, Table.outside(font as PDType0Font))
            val table = Table.of(font) ?: (if (more) Table.bare(font) else null) ?: return asItIs()
            if (font is PDType3Font) return@runCatching OwnType3(dict, table)
            if (!more && table.joined.isEmpty() && (table.codes.isEmpty() || table.codes.all { (letter, code) -> encoded(font, letter)?.contentEquals(table.bytes(code)) == true })) return asItIs()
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

    /** Letters read off a page beside their shape, which the font itself has no name for (F897), each with its code. */
    private val heard = WeakHashMap<COSDictionary, HashMap<Int, Int>>()

    /** On some page [font] draws [letter] with [code], says the PDF beside it: a changed line can be written with it as well. */
    fun heard(font: PDFont, letter: Int, code: Int) {
        if (!font.isEmbedded || letter >= FIRST || Character.isWhitespace(letter) || Character.isSpaceChar(letter)) return
        if (runCatching { font.toUnicode(code) }.getOrNull()?.let(::single) == letter || !there(font, code)) return
        synchronized(heard) { heard.getOrPut(font.cosObject) { HashMap() }.putIfAbsent(letter, code) }
    }

    /** The codes of shapes the PDF has no letter for, by font: true for one that draws something. */
    private val silent = WeakHashMap<COSDictionary, HashMap<Int, Boolean>>()

    /**
     * [font] as one that reads [code], for which the PDF has no letter at all, as a mark that only this font can write and
     * measure; null when nothing is drawn for it. Text extraction leaves such shapes out: the line read with holes in it, and
     * once it was changed its new words stood over the shapes that were left behind (F982).
     */
    fun unnamed(font: PDType0Font, code: Int): PDFont? {
        if (!font.isEmbedded || code !in 0..0xFFFD) return null
        val known = synchronized(silent) { silent.getOrPut(font.cosObject) { HashMap() } }
        val draws = synchronized(known) { known[code] } ?: (there(font, code) && outline(font, code)?.isEmpty == false).also { synchronized(known) { known[code] = it } }
        return if (draws) writable(font) as? OwnType0 else null
    }

    private fun isUnnamed(font: COSDictionary, code: Int): Boolean = synchronized(silent) { silent[font] }?.let { s -> synchronized(s) { s[code] } } == true

    /**
     * What the shape [code] of [font] reads as that no letter is known for. Several cut-down copies of one font can number their
     * shapes each in its own way: a mark also says which of them, by its full name, it is from.
     */
    private fun markOf(font: COSDictionary, code: Int): Int =
        if (code >= FEW) MARK + code else FIRST + Math.floorMod(font.getNameAsString(COSName.BASE_FONT).orEmpty().hashCode(), (MARK - FIRST) / FEW - 1) * FEW + code

    /** The code of the shape of [font] that reads as [mark], or null when it is not one of its. */
    private fun unnamedBy(font: COSDictionary, mark: Int): Int? =
        (if (mark >= MARK) mark - MARK else (mark - FIRST) % FEW).takeIf { mark >= FIRST && markOf(font, it) == mark && isUnnamed(font, it) }

    /** True when [text] has the mark of a shape no letter is known for ([unnamed]). */
    fun hasMark(text: String): Boolean = text.any { it >= FIRST_MARK && it.isHighSurrogate() }

    /** [text] without such marks: they mean nothing outside the PDF they are from. */
    fun named(text: String): String {
        if (!hasMark(text)) return text
        val out = StringBuilder()
        var i = 0
        while (i < text.length) { val letter = text.codePointAt(i); if (letter < FIRST) out.appendCodePoint(letter); i += Character.charCount(letter) }
        return out.toString()
    }

    /**
     * Whether [text] written in [font] reads as [text] in other programs too, by the tables the PDF has for it. A letter that only
     * a page or the font's file told of is written all the same, but was then neither found nor copied: the page has to say
     * beside it what it is (F981).
     */
    fun reads(font: PDFont, text: String): Boolean = runCatching {
        if (!font.isEmbedded || font.willBeSubset()) return true
        val map = mapOf(font)
        val said = StringBuilder()
        val input = font.encode(join(font, text)).inputStream()
        while (input.available() > 0) {
            val code = font.readCode(input)
            if (isUnnamed(font.cosObject, code)) continue
            said.append(map?.toUnicode(code) ?: if (font is PDSimpleFont) font.toUnicode(code) ?: code.toChar().toString() else if (font is PDType0Font && font.cMapUCS2 != null) font.toUnicode(code).orEmpty() else "")
        }
        fun plain(s: CharSequence) = Normalizer.normalize(s, Normalizer.Form.NFKC)
        plain(said) == plain(named(text))
    }.getOrDefault(true)

    private val maps = WeakHashMap<COSDictionary, Pair<WeakReference<COSStream>, CMap?>>()

    /** [font]'s ToUnicode table, or null when it has none that says anything. */
    private fun mapOf(font: PDFont): CMap? {
        val stream = font.cosObject.getDictionaryObject(COSName.TO_UNICODE) as? COSStream ?: return null
        synchronized(maps) { maps[font.cosObject] }?.let { (of, map) -> if (of.get() === stream) return map }
        val map = runCatching { stream.createInputStream().use { CMapParser().parse(it) } }.getOrNull()?.takeIf { it.hasUnicodeMappings() }
        synchronized(maps) { maps[font.cosObject] = WeakReference(stream) to map }
        return map
    }

    private fun heardBy(font: COSDictionary, letter: Int): Int? = synchronized(heard) { heard[font]?.get(letter) }

    /** The letters [font] writes, each with its code: from its ToUnicode table, else (a simple font) from its encoding's names. */
    fun codes(font: PDFont): Map<Int, Int> {
        if (!font.isEmbedded) return emptyMap()
        val out = LinkedHashMap<Int, Int>()
        Table.of(font)?.codes?.takeIf { it.isNotEmpty() }?.let(out::putAll)
            ?: named(font) { code, reads -> single(reads)?.let { letter -> if (letter !in out && there(font, code)) out[letter] = code } }
        synchronized(heard) { heard[font.cosObject]?.toMap() }?.forEach { (letter, code) -> out.putIfAbsent(letter, code) }
        synchronized(silent) { silent[font.cosObject] }?.let { s -> synchronized(s) { s.filterValues { it }.keys.toList() } }?.forEach { out[markOf(font.cosObject, it)] = it }
        return out
    }

    /** What each code of a simple font reads as, by the names in its encoding. */
    private inline fun named(font: PDFont, each: (Int, String) -> Unit) {
        val simple = font as? PDSimpleFont ?: return
        val encoding = simple.encoding ?: return
        for (code in 0..255) {
            val name = encoding.getName(code)
            if (name != ".notdef") simple.glyphList?.toUnicode(name)?.let { each(code, it) }
        }
    }

    /** The letters [font] has a joined shape for ("ti", "ffi"), each with its code (F881). */
    fun joined(font: PDFont): Map<String, Int> {
        if (font is Writer) return font.table.joined
        if (!font.isEmbedded) return emptyMap()
        return runCatching { Table.of(font)?.joined }.getOrNull().orEmpty()
    }

    /** How many characters of [text] from [at] on [font] draws as one joined shape; 0 for none. The longest one counts. */
    fun joinedAt(font: PDFont, text: String, at: Int): Int = (font as? Writer)?.table?.joinedAt(text, at) ?: 0

    /**
     * [text] with every group of letters [font] has a joined shape for as that shape's own mark, which only [font] can write
     * and measure; [text] itself for any other font. To be used right before writing or measuring, never kept.
     */
    fun join(font: PDFont, text: String): String {
        val table = (font as? Writer)?.table?.takeIf { it.joined.isNotEmpty() } ?: return text
        var out: StringBuilder? = null
        var i = 0
        while (i < text.length) {
            val n = table.joinedAt(text, i)
            if (n > 0) (out ?: StringBuilder(text.substring(0, i)).also { out = it }).appendCodePoint(MARK + table.joined.getValue(text.substring(i, i + n)))
            else out?.append(text[i])
            i += maxOf(n, 1)
        }
        return out?.toString() ?: text
    }

    /** Where the marks of joined shapes start: letters no font names (the last private plane of Unicode). A shape's mark is this plus its code. */
    private const val MARK = 0x100000

    /** Where the marks of shapes without a letter start, in the private plane before it ([markOf]): from here on nothing is a letter. */
    const val FIRST = 0xF0000

    /** How many shapes of one font have a mark there; the others' are as those of joined shapes. */
    private const val FEW = 2048

    /** The first half of the first of these marks in a text. */
    private const val FIRST_MARK = '\uDB80'

    /**
     * The groups a font that can draws joined everywhere: "fi", "ffl", "ti", "tt", "Th" and their like. Others ("ct", "st") are
     * ornaments some programs use for a heading only, and must not turn up in the text below it.
     */
    private fun joins(text: String): Boolean = text == "Th" || text.length in 2..4 && when (text[0]) {
        'f' -> text.all { it in "ftijlbhkry" }
        't' -> text.all { it in "tfi" }
        else -> false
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
            // No file has a letter for a shape that has none.
            if (letter >= FIRST) return false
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
            is PDType3Font -> drawing(font, code)
            else -> null
        }
    }.getOrNull()

    /**
     * The outline of a letter that is a drawing of its own (Type 3), turned as the font says; null when it is more than a filled
     * shape in the colour of the text (a picture of the letter, lines, other colours).
     */
    private fun drawing(font: PDType3Font, code: Int): Path? {
        val letter = font.getCharProc(code) ?: return null
        val path = Path()
        val numbers = ArrayList<Float>()
        var x = 0f
        var y = 0f
        val tokens = PDFStreamParser(letter).apply { parse() }.tokens
        for (token in tokens) {
            if (token is COSNumber) { numbers += token.floatValue(); continue }
            val n = numbers.toFloatArray()
            numbers.clear()
            fun to(px: Float, py: Float) { x = px; y = py }
            when ((token as? Operator)?.name ?: continue) {
                "m" -> { path.moveTo(n[0], n[1]); to(n[0], n[1]) }
                "l" -> { path.lineTo(n[0], n[1]); to(n[0], n[1]) }
                "c" -> { path.cubicTo(n[0], n[1], n[2], n[3], n[4], n[5]); to(n[4], n[5]) }
                "v" -> { path.cubicTo(x, y, n[0], n[1], n[2], n[3]); to(n[2], n[3]) }
                "y" -> { path.cubicTo(n[0], n[1], n[2], n[3], n[2], n[3]); to(n[2], n[3]) }
                "re" -> { path.moveTo(n[0], n[1]); path.lineTo(n[0] + n[2], n[1]); path.lineTo(n[0] + n[2], n[1] + n[3]); path.lineTo(n[0], n[1] + n[3]); path.close(); to(n[0], n[1]) }
                "h" -> path.close()
                "f", "F", "f*", "d1", "q", "Q", "n" -> Unit
                else -> return null
            }
        }
        val m = font.fontMatrix
        val size = abs(m.scaleX).takeIf { it > 0f } ?: return null
        path.transform(Matrix().apply { setValues(floatArrayOf(m.scaleX / size, m.shearX / size, m.translateX / size, m.shearY / size, m.scaleY / size, m.translateY / size, 0f, 0f, 1f)) })
        return path
    }

    /** What one unit of [outline] is worth, as a part of the letter's size. */
    fun unit(font: PDFont): Float = runCatching {
        when (font) {
            is PDTrueTypeFont -> 1f / font.trueTypeFont.unitsPerEm
            is PDType0Font -> (font.descendantFont as? PDCIDFontType2)?.let { 1f / it.trueTypeFont.unitsPerEm } ?: font.fontMatrix.scaleX
            else -> abs(font.fontMatrix.scaleX)
        }
    }.getOrNull()?.takeIf { it.isFinite() && it > 0f } ?: 0.001f

    /**
     * False for a letter whose code draws nothing although it is not a space (a cut-down font keeps such places for the
     * letters it dropped, and text written with them is there but cannot be seen), for a space that takes no room: the
     * fonts of a PDF made by LaTeX have none, and its words ran together when a line was changed (F897); and for a letter the
     * PDF gives no room though the font does: a copy of the font made for a few letters, whose others pile up (F980).
     */
    fun drawn(font: PDFont, code: Int): Boolean {
        val known = synchronized(seen) { seen.getOrPut(font.cosObject) { HashMap() } }
        synchronized(known) { known[code] }?.let { return it }
        // Only a cut-down copy ("ABCDEF+Name") has places with their shapes taken out.
        val shows = there(font, code) && if (blank(font, code)) runCatching { font.getWidth(code) > 0f }.getOrDefault(true)
        else (font.name.orEmpty().getOrNull(6) != '+' || outline(font, code)?.isEmpty != true) && runCatching { font.getWidth(code) > 0f || font.getWidthFromFont(code) <= 0f }.getOrDefault(true)
        synchronized(known) { known[code] = shows }
        return shows
    }

    /**
     * False for a letter of a font that is only named in the PDF (Arial, say) when the PDF gives it no width: Word keeps such an
     * entry for the spaces and hyphens of a line, and letters written with it all land on one spot (F1064).
     */
    fun hasRoom(font: PDFont, code: Int): Boolean =
        font is PDType3Font || runCatching { font.getWidth(code) > 0f || font.getWidthFromFont(code) <= 0f }.getOrDefault(true)

    private fun there(font: PDFont, code: Int): Boolean = runCatching {
        when (font) {
            is PDVectorFont -> font.hasGlyph(code)
            is PDType1CFont -> font.hasGlyph(font.codeToName(code))
            is PDType1Font -> font.hasGlyph(font.codeToName(code))
            is PDType3Font -> font.getCharProc(code) != null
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

    /**
     * The PDF's ToUnicode table ([map]) turned round: [codes] by letter, each [size] bytes long, what every code reads as, and
     * the codes of [joined] shapes. Without such a table (null) only the joined shapes the font's own encoding names are known.
     */
    private class Table(
        private val font: COSDictionary, private val map: CMap?, val codes: Map<Int, Int>, val joined: Map<String, Int>, private val size: Int,
        /** The codes written in one byte where the others take [size]. */
        private val short: Set<Int> = emptySet()
    ) {
        var asksFont = true
        private val longest = joined.keys.maxOfOrNull { it.length } ?: 0

        fun joinedAt(text: String, at: Int): Int {
            for (n in minOf(longest, text.length - at) downTo 2) if (text.substring(at, at + n) in joined) return n
            return 0
        }

        fun bytes(code: Int): ByteArray = if (code in short) byteArrayOf(code.toByte()) else ByteArray(size) { i -> (code shr (8 * (size - 1 - i))).toByte() }

        /** What to write for [letter]: the PDF's code, else [other]'s when the PDF does not read that code as something else. */
        fun write(letter: Int, other: (Int) -> ByteArray): ByteArray {
            codes[letter]?.let { return bytes(it) }
            heardBy(font, letter)?.let { return bytes(it) }
            if (letter >= MARK && letter - MARK in joined.values) return bytes(letter - MARK)
            if (letter >= FIRST) return bytes(requireNotNull(unnamedBy(font, letter)) { "No such shape" })
            require(asksFont) { "The font's own table is wrong" }
            val made = other(letter)
            val reads = map?.toUnicode(numberOf(made))
            require(reads == null || single(reads) == letter) { "Code of another letter" }
            return made
        }

        companion object {
            fun of(font: PDFont): Table? {
                val codes = LinkedHashMap<Int, Int>()
                val doubled = LinkedHashMap<Int, MutableList<Int>>()
                val joined = LinkedHashMap<String, Int>()
                // A joined shape reads as its letters ("ti"), or as the one sign Unicode has for a few of them ("\uFB01" for "fi").
                fun take(code: Int, reads: String, letters: Boolean) {
                    val letter = single(reads)
                    val group = if (letter == null) reads else if (letter in 0xFB00..0xFB04) Normalizer.normalize(reads, Normalizer.Form.NFKC) else ""
                    if (joins(group) && group !in joined && there(font, code) && (font is PDType3Font || outline(font, code)?.isEmpty == false)) joined[group] = code
                    if (letters && letter != null && there(font, code)) codes.putIfAbsent(letter, code)?.let { first -> doubled.getOrPut(letter) { mutableListOf(first) } += code }
                }
                val map = mapOf(font)
                if (map == null) {
                    named(font) { code, reads -> take(code, reads, letters = font is PDType3Font) }
                    return if (joined.isEmpty() && codes.isEmpty()) null else Table(font.cosObject, null, codes, joined, 1)
                }
                val size = if (font is PDType0Font) codeLength(font) ?: return null else 1
                for (code in 0 until if (size == 1) 256 else 0x10000) map.toUnicode(code)?.let { take(code, it, letters = true) }
                // Some PDFs say of a joined "fl" that it is an "l": the letter's own code is the one whose shape is called so (F979).
                for ((letter, all) in doubled) codes[letter] = all.firstOrNull { nameReads(font, it) == letter }
                    ?: encoded(font, letter)?.let(::numberOf)?.takeIf { it in all } ?: all.first()
                return Table(font.cosObject, map, codes, joined, size)
            }

            /** For a font without any table: only what the pages tell of its letters ([heard], [unnamed]). */
            fun bare(font: PDFont): Table? = (if (font is PDType0Font) codeLength(font) else 1)?.let { Table(font.cosObject, null, emptyMap(), emptyMap(), it) }

            private fun nameReads(font: PDFont, code: Int): Int? = (font as? PDSimpleFont)?.let { simple ->
                runCatching { simple.encoding?.getName(code)?.let { simple.glyphList?.toUnicode(it) }?.let(::single) }.getOrNull()
            }

            /** The codes of a font that is not in the file, turned round from what each reads as; it is never asked itself. */
            fun outside(font: PDType0Font): Table {
                val codes = LinkedHashMap<Int, Int>()
                val short = HashSet<Int>()
                val map = mapOf(font)
                val known = map != null || font.cMapUCS2 != null
                for (first in 0..255) {
                    val bytes = if (known) taken(font, first) else 0
                    if (bytes == 1) short += first
                    for (code in if (bytes == 1) first..first else if (bytes == 2) (first shl 8)..(first shl 8 or 0xFF) else IntRange.EMPTY) {
                        val reads = map?.toUnicode(code) ?: (if (font.cMapUCS2 == null) null else runCatching { font.toUnicode(code) }.getOrNull()) ?: continue
                        single(reads)?.let { codes.putIfAbsent(it, code) }
                    }
                }
                return Table(font.cosObject, map, codes, emptyMap(), 2, short).apply { asksFont = false }
            }

            /** How many bytes the code takes that starts with [first]. */
            private fun taken(font: PDType0Font, first: Int): Int = runCatching {
                val input = byteArrayOf(first.toByte(), 0x41, 0x41, 0x41).inputStream()
                font.readCode(input)
                4 - input.available()
            }.getOrDefault(0)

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

    private interface Writer { val table: Table }
    private class OwnTrueType(dict: COSDictionary, override val table: Table) : PDTrueTypeFont(dict), Writer {
        override fun encode(unicode: Int): ByteArray = table.write(unicode) { super.encode(it) }
    }
    private class OwnType0(dict: COSDictionary, override val table: Table) : PDType0Font(dict), Writer {
        override fun encode(unicode: Int): ByteArray = table.write(unicode) { super.encode(it) }
        override fun toUnicode(code: Int): String? = super.toUnicode(code) ?: if (isUnnamed(cosObject, code)) String(Character.toChars(markOf(cosObject, code))) else null
    }
    private class OwnType1C(dict: COSDictionary, override val table: Table) : PDType1CFont(dict), Writer {
        override fun encode(unicode: Int): ByteArray = table.write(unicode) { super.encode(it) }
        override fun getStringWidth(string: String): Float = widthOf(this, string)
    }
    private class OwnType1(dict: COSDictionary, override val table: Table) : PDType1Font(dict), Writer {
        override fun encode(unicode: Int): ByteArray = table.write(unicode) { super.encode(it) }
    }

    /** A font whose letters are drawings, as Chrome makes them of many fonts, the phone's own among them (F897). Its widths are in units of its own. */
    private class OwnType3(dict: COSDictionary, override val table: Table) : PDType3Font(dict), Writer {
        override fun encode(unicode: Int): ByteArray = table.write(unicode) { throw IllegalArgumentException("Not a letter of this font") }
        override fun getStringWidth(string: String): Float = widthOf(this, string) * abs(fontMatrix.scaleX) * 1000f
    }

    /**
     * How wide [text] is in [font], in thousandths of its size. PDFBox measures a Type 1 font kept in the short form (CFF) by its own
     * idea of each letter's name and in the font file's own units: in a PDF whose fonts are drawn on a grid of 3,333 and not
     * 1,000, a changed title came out over three times too wide and broke after every word (F1077). The codes written and the
     * widths the PDF gives them are what counts.
     */
    fun stringWidth(font: PDFont, text: String): Float = if (font is PDType1CFont) widthOf(font, text) else font.getStringWidth(text)

    private fun widthOf(font: PDFont, text: String): Float {
        val input = font.encode(text).inputStream()
        var total = 0f
        while (input.available() > 0) total += font.getWidth(font.readCode(input))
        return total
    }
}
