package com.example.scanpro.imaging

import android.util.Base64
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import java.io.ByteArrayInputStream
import java.math.BigDecimal
import kotlin.math.sqrt

/**
 * The invisible text of a searchable PDF page (F418). Every word is shown with text render mode 3 (neither filled nor
 * stroked, so nothing is ever painted), in an embedded font whose glyphs are blank, through one two-byte code per
 * Unicode character and a ToUnicode map: search and copy give back exactly the recognised characters (Latin, Devanagari,
 * Chinese, anything). A word with a box is stretched to the box's width and sits on its bottom edge; text without a
 * box is flowed in a separate bounded layout that is not a claim about where the words are. It is appended once to a
 * page that holds only the picture.
 */
internal object InvisiblePdfTextLayer {
    // Original minimal TrueType from the owner's candidate; two blank glyphs, 1000 units per em.
    private const val FONT = "AAEAAAAKAIAAAwAgT1MvMkjnSSgAAAEoAAAAYGNtYXAADABzAAABkAAAADRnbHlmAAAAAAAAAcwAAAABaGVhZCGysuAAAACsAAAANmhoZWED6QPqAAAA5AAAACRobXR4A+gAAAAAAYgAAAAGbG9jYQAAAAAAAAHEAAAABm1heHAAAwACAAABCAAAACBuYW1lbGPZVAAAAdAAAAEmcG9zdG1nc80AAAL4AAAALAABAAAAAQAADQ4Afl8PPPUAAwPoAAAAAOFOOQAAAAAA4U45AAAAAAAAAAAAAAAAAwACAAAAAAAAAAEAAAPoAAAAAAPoAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAABAAEAAAACAAAAAAAAAAAAAgAAAAAAAAAAAAAAAAAAAAAAAwPoAZAABQAEAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAABAAAAAAAAAAAAAAAAPz8/PwAAACAAIAPoAAAAAAPoAAAAAAAAAAAAAAH0A+gAAAAgAAAD6AAAAAAAAAAAAAIAAAADAAAAFAADAAEAAAAUAAQAIAAAAAQABAABAAAAIP//AAAAIP///+EAAQAAAAAAAAAAAAAAAAAAAAAAAAAKAH4AAQAAAAAAAQARAAAAAQAAAAAAAgAHABEAAQAAAAAAAwARABgAAQAAAAAABAARAAAAAQAAAAAABgAPACkAAwABBAkAAQAiADgAAwABBAkAAgAOAFoAAwABBAkAAwAiAGgAAwABBAkABAAiADgAAwABBAkABgAeAIpTY2FuUHJvIE9DUiBCbGFua1JlZ3VsYXJTY2FuUHJvT0NSQmxhbmstMVNjYW5Qcm9PQ1JCbGFuawBTAGMAYQBuAFAAcgBvACAATwBDAFIAIABCAGwAYQBuAGsAUgBlAGcAdQBsAGEAcgBTAGMAYQBuAFAAcgBvAE8AQwBSAEIAbABhAG4AawAtADEAUwBjAGEAbgBQAHIAbwBPAEMAUgBCAGwAYQBuAGsAAAACAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAIAAAECBWJsYW5r"
    private const val WIDTH_PER_CHARACTER = 0.5f
    private const val MAX_FLOW_PITCH = 8f
    private const val MIN_FLOW_PITCH = 0.3f

    private fun name(s: String) = COSName.getPDFName(s)
    private fun arr(vararg ints: Int) = COSArray().apply { ints.forEach { add(COSInteger.get(it.toLong())) } }
    private fun stream(doc: PDDocument, bytes: ByteArray) =
        PDStream(doc, ByteArrayInputStream(bytes), COSName.FLATE_DECODE).cosObject

    private fun num(value: Float): String {
        require(value.isFinite())
        return BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
    }

    internal fun fontBytes(): ByteArray = Base64.decode(FONT, Base64.DEFAULT)

    private fun installFont(doc: PDDocument, page: PDPage, book: OcrCidBook): String {
        val base = "ScanProOCRBlank"
        val bytes = fontBytes()
        val fontFile = stream(doc, bytes).apply { setInt(name("Length1"), bytes.size) }
        val descriptor = COSDictionary().apply {
            setName(COSName.TYPE, "FontDescriptor")
            setName(name("FontName"), base)
            setInt(name("Flags"), 4) // Symbolic; the encoding is the explicit code map.
            setItem(name("FontBBox"), arr(0, 0, 1000, 1000))
            setInt(name("Ascent"), 1000); setInt(name("Descent"), 0)
            setInt(name("CapHeight"), 1000); setInt(name("ItalicAngle"), 0)
            setInt(name("StemV"), 80); setItem(name("FontFile2"), fontFile)
        }
        val system = COSDictionary().apply {
            setString(name("Registry"), "Adobe"); setString(name("Ordering"), "Identity")
            setInt(name("Supplement"), 0)
        }
        val glyphMap = ByteArray((book.entries.size + 1) * 2)
        for (cid in 1..book.entries.size) glyphMap[cid * 2 + 1] = 1 // glyph 1 (blank) for every code
        val descendant = COSDictionary().apply {
            setName(COSName.TYPE, "Font"); setName(COSName.SUBTYPE, "CIDFontType2")
            setName(name("BaseFont"), base); setItem(name("CIDSystemInfo"), system)
            setItem(name("FontDescriptor"), descriptor); setInt(name("DW"), 1000)
            setItem(name("CIDToGIDMap"), stream(doc, glyphMap))
        }
        val type0 = COSDictionary().apply {
            setName(COSName.TYPE, "Font"); setName(COSName.SUBTYPE, "Type0")
            setName(name("BaseFont"), base); setName(name("Encoding"), "Identity-H")
            setItem(name("DescendantFonts"), COSArray().apply { add(descendant) })
            setItem(name("ToUnicode"), stream(doc, book.toUnicode().toByteArray(Charsets.US_ASCII)))
        }
        val resources = page.resources ?: PDResources().also { page.resources = it }
        val dictionary = resources.cosObject
        val fonts = dictionary.getDictionaryObject(COSName.FONT) as? COSDictionary
            ?: COSDictionary().also { dictionary.setItem(COSName.FONT, it) }
        var index = 0
        while (fonts.containsKey(name("SPocr$index"))) index++
        val key = "SPocr$index"
        fonts.setItem(name(key), type0)
        return key
    }

    /**
     * The words without a box, flowed left to right and top to bottom inside the picture's rectangle at a line pitch
     * that makes them all fit (never truncated: if they cannot fit, the export fails). Their positions mean nothing.
     */
    internal fun flow(texts: List<String>, image: PdfImagePlacement): List<PdfRun> {
        val words = texts.flatMap { it.split(Regex("\\s+")).filter(String::isNotEmpty) }
        if (words.isEmpty()) return emptyList()
        val units = words.sumOf { (it.codePointCount(0, it.length) + 1) * WIDTH_PER_CHARACTER.toDouble() }.toFloat()
        var pitch = minOf(MAX_FLOW_PITCH, sqrt(image.width * image.height / (units * 1.3f)))
        while (pitch >= MIN_FLOW_PITCH) {
            lay(words, image, pitch)?.let { return it }
            pitch *= 0.9f
        }
        throw IllegalStateException("Unpositioned OCR text does not fit the page layout")
    }

    private fun lay(words: List<String>, image: PdfImagePlacement, pitch: Float): List<PdfRun>? {
        val out = ArrayList<PdfRun>(words.size)
        var x = image.left
        var line = 1
        for (word in words) {
            val count = word.codePointCount(0, word.length)
            val width = (count * pitch * WIDTH_PER_CHARACTER).coerceAtMost(image.width)
            val advance = width + pitch * WIDTH_PER_CHARACTER
            if (x > image.left && x + advance > image.left + image.width) { x = image.left; line++ }
            val bottom = image.top + line * pitch * 1.1f
            if (bottom > image.top + image.height) return null
            out += PdfRun(word, x, bottom, width, pitch)
            x += advance
        }
        return out
    }

    /** Appends [text] to [page], whose picture sits at [image] (shown-page points). Returns the number of words written. */
    @Suppress("DEPRECATION") // Raw hex codes: showText would re-encode them through the font.
    fun append(doc: PDDocument, page: PDPage, image: PdfImagePlacement, text: PdfPageText): Int {
        val rotation = PdfTextLayerMath.normalized(page.rotation)
        val box = page.cropBox
        val (shownWidth, shownHeight) = PdfTextLayerMath.shownSize(box.width, box.height, rotation)
        require(kotlin.math.abs(shownWidth - image.pageWidth) < 1f && kotlin.math.abs(shownHeight - image.pageHeight) < 1f) {
            "Picture placement does not match the page size"
        }
        val tokens = text.safeTokens()
        val runs = ArrayList<PdfRun>()
        val loose = ArrayList<String>()
        for (token in tokens) {
            val b = token.box
            if (b != null) runs += image.run(token.text, b) else loose += token.text
        }
        runs += flow(loose, image)
        if (runs.isEmpty()) return 0
        val book = OcrCidBook()
        // The space after a word keeps neighbouring words apart in extraction. Not after Chinese or Japanese text (F602):
        // those are written without spaces, and a space after every recognised piece broke phrases for copy and search.
        val shown = runs.map { it to (if (endsUnspaced(it.text)) it.text else it.text + " ") }
        shown.forEach { (_, withSpace) -> book.register(withSpace) }
        val font = installFont(doc, page, book)
        val cos = when (rotation) { 90, 270 -> "0"; 180 -> "-1"; else -> "1" }
        val sin = when (rotation) { 90 -> "1"; 270 -> "-1"; else -> "0" }
        val negSin = when (rotation) { 90 -> "-1"; 270 -> "1"; else -> "0" }
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { out ->
            out.appendRawCommands("BT\n3 Tr\n0 Tc\n0 Tw\n0 Ts\n")
            for ((run, withSpace) in shown) {
                val count = run.text.codePointCount(0, run.text.length)
                val size = run.height.coerceAtLeast(0.5f)
                // Every code advances one em; horizontal scaling makes the word's own characters span exactly its width.
                val scale = 100f * (run.width / count) / size
                val origin = PdfTextLayerMath.toPageSpace(
                    run.x / shownWidth, run.bottom / shownHeight, rotation, box.lowerLeftX, box.lowerLeftY, box.width, box.height
                )
                out.appendRawCommands(
                    "/$font ${num(size)} Tf\n${num(scale)} Tz\n" +
                        "$cos $sin $negSin $cos ${num(origin.x)} ${num(origin.y)} Tm\n<${book.encode(withSpace)}> Tj\n"
                )
            }
            out.appendRawCommands("ET\n")
        }
        return runs.size
    }
}

/** True when [text] ends in a Chinese character or Japanese kana: scripts written without spaces between words. */
internal fun endsUnspaced(text: String): Boolean {
    val last = text.trimEnd().lastOrNull() ?: return false
    return when (Character.UnicodeScript.of(last.code)) {
        Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> true
        else -> last in '\u3000'..'\u303F' || last in '\uFF00'..'\uFFEF' // CJK and full-width punctuation
    }
}
