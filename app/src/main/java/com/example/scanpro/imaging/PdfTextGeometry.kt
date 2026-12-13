package com.example.scanpro.imaging

import com.example.scanpro.model.ScanPage
import java.util.Locale

/*
 * Geometry and text preparation for the invisible text layer of a searchable PDF (F418, T108). The pieces here are
 * adapted from the owner's candidate (docs/external/ScanPro_WorldClass.py, `emit`): the box and CID book types are
 * kept, the revision strings were dropped (a page's export reads its text from the same ScanPage that supplies the
 * picture, so there is no second revision to compare), and the redaction and unpositioned-text rules follow the
 * page model of R184 to R186.
 */

/** Fractions of the final, upright, flattened page picture (0,0 top left). */
internal data class PdfOcrBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init {
        require(listOf(left, top, right, bottom).all { it.isFinite() && it in 0f..1f })
        require(right > left && bottom > top)
    }

    fun intersects(other: PdfOcrBox): Boolean =
        left < other.right && right > other.left && top < other.bottom && bottom > other.top

    companion object {
        /** A box clamped onto the picture, or null when it is not finite or has no area once clamped. */
        fun of(left: Float, top: Float, right: Float, bottom: Float): PdfOcrBox? {
            if (!(left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite())) return null
            val l = left.coerceIn(0f, 1f)
            val t = top.coerceIn(0f, 1f)
            val r = right.coerceIn(0f, 1f)
            val b = bottom.coerceIn(0f, 1f)
            return if (r > l && b > t) PdfOcrBox(l, t, r, b) else null
        }
    }
}

/** One word of the page's text; [box] is null when the text has no known position (it is then flowed, see the layer). */
internal data class PdfOcrToken(val text: String, val box: PdfOcrBox?)

/**
 * Everything the text layer of one page may contain. [redactions] are the footprints of the page's marks that hide
 * content (black-out, erase, a replacement text with a background). A word that touches one is never written, and a
 * page with such a mark never gets text without a position: it cannot be checked against the mark.
 */
internal data class PdfPageText(
    val tokens: List<PdfOcrToken>,
    val redactions: List<PdfOcrBox> = emptyList(),
    val hasRedactions: Boolean = false
) {
    fun safeTokens(): List<PdfOcrToken> {
        require(!hasRedactions || redactions.isNotEmpty()) { "Missing redaction geometry" }
        val masked = hasRedactions || redactions.isNotEmpty()
        return tokens.filter { token ->
            val box = token.box
            when {
                token.text.isBlank() -> false
                box == null -> !masked
                else -> redactions.none { it.intersects(box) }
            }
        }
    }

    companion object {
        /**
         * The text of [page] for its PDF page, in stored reading order: the corrected words with their boxes, plus the
         * text that has no box. Null when there is nothing to write.
         */
        fun from(page: ScanPage): PdfPageText? {
            val marks = page.annotations.filter { it.hidesContent }
            // The mark's own box; a quarter-turned mark has the same footprint (see ImageProcessor's annotation drawing).
            val redactions = marks.map { PdfOcrBox.of(it.x, it.y, it.x + it.width, it.y + it.height) }
            // A mark whose footprint cannot be mapped cannot be checked against the words: fail closed with no text layer
            // for this page (the export itself goes on).
            if (redactions.any { it == null }) return null
            val hasMarks = marks.isNotEmpty()
            val tokens = ArrayList<PdfOcrToken>()
            if (page.ocrWords.isNotEmpty()) {
                page.ocrWords.forEach { word ->
                    val text = sanitise(word.text)
                    if (text.isBlank()) return@forEach
                    tokens += PdfOcrToken(text, PdfOcrBox.of(word.left, word.top, word.right, word.bottom)?.takeIf { it.usable() })
                }
            } else {
                // No word boxes: older scans, or hand-corrected text that could not be mapped onto the old boxes (R186).
                // The text stays extractable but is not claimed to be anywhere on the picture.
                val text = sanitise(page.ocrText)
                if (text.isNotBlank()) tokens += PdfOcrToken(text, null)
            }
            if (tokens.isEmpty()) return null
            return PdfPageText(tokens, redactions.filterNotNull(), hasMarks).takeIf { it.safeTokens().isNotEmpty() }
        }

        /** Drops NUL, other control characters (a line break becomes a space) and unpaired surrogates. */
        internal fun sanitise(text: String): String {
            val out = StringBuilder(text.length)
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                i += Character.charCount(cp)
                when {
                    cp in 0xD800..0xDFFF -> Unit
                    cp == '\n'.code || cp == '\r'.code || cp == '\t'.code -> out.append(' ')
                    cp < 0x20 || cp in 0x7F..0x9F -> Unit
                    else -> out.appendCodePoint(cp)
                }
            }
            return out.toString().trim()
        }
    }
}

/** A box too small to place a word in (under half a percent of the picture on either side) counts as no position. */
private fun PdfOcrBox.usable(): Boolean = right - left > 0.0005f && bottom - top > 0.0005f

/** A placed word on the shown page, in points from its top left corner: [bottom] is the baseline. */
internal data class PdfRun(val text: String, val x: Float, val bottom: Float, val width: Float, val height: Float)

/**
 * Where the page picture sits on the page as it is shown (origin top left, y down, in points). [pageWidth] and
 * [pageHeight] are the shown page's size: for a page with /Rotate 90 or 270 they are the media box's height and width.
 */
internal data class PdfImagePlacement(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val pageWidth: Float,
    val pageHeight: Float
) {
    init {
        require(listOf(left, top, width, height, pageWidth, pageHeight).all(Float::isFinite))
        require(left >= 0 && top >= 0 && width > 0 && height > 0)
        require(left + width <= pageWidth + 0.5f && top + height <= pageHeight + 0.5f) { "Picture outside the page" }
    }

    fun run(text: String, box: PdfOcrBox) = PdfRun(
        text, left + box.left * width, top + box.bottom * height, (box.right - box.left) * width, (box.bottom - box.top) * height
    )
}

/** One CID per Unicode scalar, not per UTF-16 code unit. Reject malformed surrogate data. */
internal class OcrCidBook {
    private val codes = linkedMapOf<Int, Int>()
    val entries: Map<Int, Int> get() = codes.toMap()

    fun scalars(text: String): List<Int> {
        val out = ArrayList<Int>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            require(cp !in 0xD800..0xDFFF) { "Malformed Unicode" }
            out += cp
            i += Character.charCount(cp)
        }
        return out
    }

    fun register(text: String) {
        for (cp in scalars(text)) if (cp !in codes) {
            require(codes.size < 65535) { "Too many distinct Unicode scalars in one page" }
            codes[cp] = codes.size + 1
        }
    }

    fun encode(text: String): String = scalars(text).joinToString("") { hex4(codes.getValue(it)) }

    fun toUnicode(): String = buildString {
        append("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n")
        append("/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n")
        append("/CMapName /ScanProOcrUCS def\n/CMapType 2 def\n")
        append("1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n")
        for (batch in codes.entries.chunked(100)) {
            append("${batch.size} beginbfchar\n")
            for ((cp, cid) in batch) {
                append("<${hex4(cid)}> <")
                Character.toChars(cp).forEach { append(hex4(it.code)) }
                append(">\n")
            }
            append("endbfchar\n")
        }
        append("endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n")
    }

    private fun hex4(value: Int) = value.toString(16).uppercase(Locale.ROOT).padStart(4, '0')
}
