package com.example.scanpro.imaging.doc

import android.content.Context
import android.util.Base64
import com.example.scanpro.R
import com.tom_roush.fontbox.ttf.TTFParser
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDFontFactory
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer

/**
 * PDFs made here as word processors, browsers and page-layout programs make them, with made-up words: fonts whose letters
 * are numbered in their own way, and pages drawn at a scale.
 */
internal object OwnFontPdfs {
    /** Boxes instead of letters: "A" is one box, "B" two; a bare CFF font program made for this test. */
    private const val BOXES = "AQAEAQABAQELQm94TGV0dGVycwABAQET+BsC74v4iPlQBccPi/cJEs4RAAEBAQxCb3ggTGV0dGVycwAAAAABACIAIwAEAQEEBxMr+OwO+OwO+OzvFvgk+VD8JAYO+OzvFvcq+VD7Kgb3jv1QFfcq+VD7KgYO"

    /** Inter cut down to [letters] as LibreOffice does: letter k has code k (from 1), with no table of letters and no names; only ToUnicode says what they are. */
    fun numbered(context: Context, doc: PDDocument, letters: String): PDFont = embedded(inter(context), doc, letters, 1) { glyphs ->
        // A Macintosh table (format 6): codes 1, 2, 3… to the letters' places.
        ByteBuffer.allocate(12 + 10 + 2 * (glyphs.size + 1)).apply {
            putShort(0); putShort(1); putShort(1); putShort(0); putInt(12)
            putShort(6); putShort((10 + 2 * (glyphs.size + 1)).toShort()); putShort(0); putShort(0); putShort((glyphs.size + 1).toShort())
            putShort(0); glyphs.forEach { putShort(it.toShort()) }
        }.array()
    }

    /**
     * The same, but the table says it is one of ordinary letters (Unicode) while it holds the PDF's own numbers from
     * [first]: "A" in it is the letter numbered 65, whichever that is. Seen in CVs made with office programs.
     */
    fun mislabelled(ttf: ByteArray, doc: PDDocument, letters: String, first: Int, name: String = "Inter-Regular"): PDFont = embedded(ttf, doc, letters, first, name) { glyphs ->
        // Format 4: one stretch of codes with a list of places, and the closing one.
        val length = 16 + 8 * 2 + 2 * glyphs.size
        ByteBuffer.allocate(12 + length).apply {
            putShort(0); putShort(1); putShort(3); putShort(1); putInt(12)
            putShort(4); putShort(length.toShort()); putShort(0); putShort(4); putShort(4); putShort(1); putShort(0)
            putShort((first + glyphs.size - 1).toShort()); putShort(-1); putShort(0)
            putShort(first.toShort()); putShort(-1); putShort(0); putShort(1); putShort(4); putShort(0)
            glyphs.forEach { putShort(it.toShort()) }
        }.array()
    }

    /**
     * Inter with ordinary letters, but a font file that says every letter is 0 wide (the space aside), while the PDF has the
     * right widths: a PDF reader shows it well. Seen in a CV made with an office program (F1001).
     */
    fun widthless(context: Context, doc: PDDocument): PDFont {
        val whole = inter(context)
        val parsed = TTFParser(true).parse(ByteArrayInputStream(whole))
        val map = parsed.getUnicodeCmap(true)
        val b = ByteBuffer.wrap(whole)
        fun table(tag: String): ByteArray = (0 until b.getShort(4)).map { 12 + 16 * it }.first { String(whole, it, 4) == tag }.let { whole.copyOfRange(b.getInt(it + 8), b.getInt(it + 8) + b.getInt(it + 12)) }
        val hmtx = ByteBuffer.wrap(table("hmtx"))
        val space = map.getGlyphId(' '.code)
        for (i in 0 until ByteBuffer.wrap(table("hhea")).getShort(34)) if (i != space) hmtx.putShort(4 * i, 0)
        return PDFontFactory.createFont(COSDictionary().apply {
            setItem(COSName.TYPE, COSName.FONT); setItem(COSName.SUBTYPE, COSName.TRUE_TYPE); setName(COSName.BASE_FONT, "DAAAAA+Inter-Regular")
            setInt(COSName.FIRST_CHAR, 32); setInt(COSName.LAST_CHAR, 126)
            setItem(COSName.WIDTHS, COSArray().apply { for (c in 32..126) add(COSFloat(parsed.getAdvanceWidth(map.getGlyphId(c)) * 1000f / parsed.unitsPerEm)) })
            setItem(COSName.ENCODING, COSName.WIN_ANSI_ENCODING)
            setItem(COSName.FONT_DESC, descriptor("DAAAAA+Inter-Regular", 32).apply { setItem(COSName.FONT_FILE2, PDStream(doc, ByteArrayInputStream(replaced(whole, mapOf("hmtx" to hmtx.array()))))) })
        })
    }

    /**
     * Inter cut down to [letters] with joined shapes, as LibreOffice cuts Carlito: after the letters come the codes of [groups]
     * ("ti"), each drawn as the letter given with it, so a test can tell the joined shape from its letters side by side.
     */
    fun joining(context: Context, doc: PDDocument, letters: String, groups: List<Pair<String, Char>>): PDFont =
        embedded(inter(context), doc, letters + groups.joinToString("") { it.second.toString() }, 1, reads = letters.map { it.toString() } + groups.map { it.first }) { glyphs ->
            ByteBuffer.allocate(12 + 10 + 2 * (glyphs.size + 1)).apply {
                putShort(0); putShort(1); putShort(1); putShort(0); putInt(12)
                putShort(6); putShort((10 + 2 * (glyphs.size + 1)).toShort()); putShort(0); putShort(0); putShort((glyphs.size + 1).toShort())
                putShort(0); glyphs.forEach { putShort(it.toShort()) }
            }.array()
        }

    fun inter(context: Context): ByteArray = context.resources.openRawResource(R.font.inter_regular).use { it.readBytes() }

    private fun embedded(whole: ByteArray, doc: PDDocument, letters: String, first: Int, name: String = "Inter-Regular", reads: List<String> = letters.map { it.toString() }, tableOf: (List<Int>) -> ByteArray): PDFont {
        val parsed = TTFParser(true).parse(ByteArrayInputStream(whole))
        val map = parsed.getUnicodeCmap(true)
        val glyphs = letters.map { map.getGlyphId(it.code) }
        val widths = glyphs.map { parsed.getAdvanceWidth(it) * 1000f / parsed.unitsPerEm }
        val table = tableOf(glyphs)
        val post = ByteBuffer.allocate(32).putInt(0x00030000).array()
        val font = COSDictionary().apply {
            setItem(COSName.TYPE, COSName.FONT); setItem(COSName.SUBTYPE, COSName.TRUE_TYPE); setName(COSName.BASE_FONT, "BAAAAA+$name")
            setInt(COSName.FIRST_CHAR, first - 1); setInt(COSName.LAST_CHAR, first - 1 + letters.length)
            setItem(COSName.WIDTHS, COSArray().apply { add(COSInteger.get(0)); widths.forEach { add(COSFloat(it)) } })
            setItem(COSName.FONT_DESC, descriptor("BAAAAA+$name", 4).apply { setItem(COSName.FONT_FILE2, PDStream(doc, ByteArrayInputStream(replaced(whole, mapOf("cmap" to table, "post" to post))))) })
            setItem(COSName.TO_UNICODE, PDStream(doc, ByteArrayInputStream(toUnicode(reads, first).toByteArray())))
        }
        return PDFontFactory.createFont(font)
    }

    /** The boxes font ([BOXES]), embedded as a page-layout program does. */
    fun boxes(doc: PDDocument): PDFont = PDFontFactory.createFont(COSDictionary().apply {
        setItem(COSName.TYPE, COSName.FONT); setItem(COSName.SUBTYPE, COSName.TYPE1); setName(COSName.BASE_FONT, "CAAAAA+BoxLetters")
        setInt(COSName.FIRST_CHAR, 32); setInt(COSName.LAST_CHAR, 66)
        setItem(COSName.WIDTHS, COSArray().apply { repeat(35) { add(COSInteger.get(600)) } })
        setItem(COSName.ENCODING, COSName.WIN_ANSI_ENCODING)
        val file = PDStream(doc, ByteArrayInputStream(Base64.decode(BOXES, Base64.DEFAULT))).also { it.cosObject.setName(COSName.SUBTYPE, "Type1C") }
        setItem(COSName.FONT_DESC, descriptor("CAAAAA+BoxLetters", 32).apply { setItem(COSName.FONT_FILE3, file) })
    })

    private fun descriptor(name: String, flags: Int) = COSDictionary().apply {
        setItem(COSName.TYPE, COSName.FONT_DESC); setName(COSName.FONT_NAME, name); setInt(COSName.FLAGS, flags)
        setFloat(COSName.ASCENT, 950f); setFloat(COSName.DESCENT, -250f)
        setItem(COSName.FONT_BBOX, COSArray().apply { listOf(-200f, -250f, 1200f, 950f).forEach { add(COSFloat(it)) } })
    }

    private fun toUnicode(reads: List<String>, first: Int) = "/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n/CMapName /Adobe-Identity-UCS def\n/CMapType 2 def\n" +
        "1 begincodespacerange\n<00> <FF>\nendcodespacerange\n" + reads.withIndex().chunked(90).joinToString("") { part ->
            "${part.size} beginbfchar\n" + part.joinToString("") { (i, text) -> "<%02X> <%s>\n".format(i + first, text.map { "%04X".format(it.code) }.joinToString("")) } + "endbfchar\n"
        } + "endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n"

    /** The font file [ttf] with some of its tables replaced. */
    private fun replaced(ttf: ByteArray, tables: Map<String, ByteArray>): ByteArray {
        val b = ByteBuffer.wrap(ttf)
        val n = b.getShort(4).toInt()
        val parts = (0 until n).map { i ->
            val at = 12 + 16 * i
            val tag = String(ttf, at, 4)
            tag to (tables[tag] ?: ttf.copyOfRange(b.getInt(at + 8), b.getInt(at + 8) + b.getInt(at + 12)))
        }
        val out = ByteBuffer.allocate(12 + 16 * n + parts.sumOf { (it.second.size + 3) / 4 * 4 })
        out.put(ttf, 0, 12)
        var at = 12 + 16 * n
        for ((tag, bytes) in parts) { out.put(tag.toByteArray()); out.putInt(0); out.putInt(at); out.putInt(bytes.size); at += (bytes.size + 3) / 4 * 4 }
        for ((_, bytes) in parts) { out.put(bytes); repeat((4 - bytes.size % 4) % 4) { out.put(0) } }
        return out.array()
    }

    /**
     * One A4 page: [lines], each from [left] on its baseline [top] points down, at [size] points on the page, all drawn at
     * [scale] (a browser draws its pages at 0.75 or less, so the size it writes in the file is another).
     */
    fun page(file: File, lines: List<Pair<Float, String>>, size: Float = 10.5f, scale: Float = 1f, left: Float = 60f, width: Float = 595f, font: (PDDocument) -> PDFont, write: (PDFont, String) -> ByteArray = { f, t -> f.encode(t) }): File {
        PDDocument().use { doc ->
            val page = PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle(width, 842f)).also { doc.addPage(it) }
            val f = font(doc)
            page.resources = PDResources().also { it.put(COSName.getPDFName("F1"), f) }
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.OVERWRITE, false).use { s ->
                s.saveGraphicsState()
                @Suppress("DEPRECATION")
                s.appendRawCommands("$scale 0 0 ${-scale} 0 842 cm\n")
                for ((top, text) in lines) {
                    val hex = write(f, text).joinToString("") { "%02X".format(it) }
                    @Suppress("DEPRECATION")
                    s.appendRawCommands("BT /F1 ${size / scale} Tf 1 0 0 -1 ${left / scale} ${top / scale} Tm <$hex> Tj ET\n")
                }
                s.restoreGraphicsState()
            }
            doc.save(file)
        }
        return file
    }

    /**
     * [text] in a font that numbers its letters ([numbered]), wrapped at [width] and all lines but the last stretched to it as
     * LibreOffice does it: the room between two words is split, half of it before the space and half behind it.
     */
    fun justified(context: Context, file: File, letters: String, text: String, left: Float = 60f, width: Float = 230f, size: Float = 11f): File {
        PDDocument().use { doc ->
            val page = PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle(595f, 842f)).also { doc.addPage(it) }
            val f = numbered(context, doc, letters)
            val own = com.example.scanpro.imaging.PdfOwnLetters.writable(f)
            page.resources = PDResources().also { it.put(COSName.getPDFName("F1"), f) }
            fun wide(line: String) = own.getStringWidth(line) / 1000f * size
            val lines = text.split(' ').fold(listOf<String>()) { all, word ->
                val longer = all.lastOrNull()?.let { "$it $word" }
                if (longer != null && wide(longer) <= width) all.dropLast(1) + longer else all + word
            }
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.OVERWRITE, false).use { s ->
                lines.forEachIndexed { k, line ->
                    val room = if (k == lines.lastIndex) 0f else (width - wide(line)) / line.count { it == ' ' }
                    val half = -room / 2f * 1000f / size
                    val array = line.split(' ').joinToString(" $half <%02X> $half ".format(letters.indexOf(' ') + 1)) { w -> "<" + w.map { "%02X".format(letters.indexOf(it) + 1) }.joinToString("") + ">" }
                    @Suppress("DEPRECATION")
                    s.appendRawCommands("BT /F1 $size Tf 1 0 0 1 $left ${700f - 13f * k} Tm [$array] TJ ET\n")
                }
            }
            doc.save(file)
        }
        return file
    }
}
