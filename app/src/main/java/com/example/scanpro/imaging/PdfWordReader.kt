package com.example.scanpro.imaging

import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDTransparencyGroup
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import com.tom_roush.pdfbox.util.Matrix
import com.tom_roush.pdfbox.util.Vector
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.abs

/**
 * Reads a PDF's words as the PDF itself says they read (F897). A program that draws a letter by another shape of it (the
 * bracket beside a digit in many web pages, digits of one width, "ft" as one shape, most syllables of an Indian script) has
 * no table that could name it, and writes the letters beside the shape instead (/ActualText): Chrome's "Save as PDF" does
 * so. PDFBox's own reader does not look there, so "(29,031 feet)" read as "29,031 feet)", and such letters were missing from
 * everything searched, copied, redacted, compared or changed. Used in place of [PDFTextStripper] wherever words are read.
 */
internal open class PdfWordReader : PDFTextStripper() {
    private class Said(val text: String) { val letters = ArrayList<TextPosition>() }

    /** The marked content open now, innermost last: what it says it reads as, or null for one that says nothing. */
    private val open = ArrayList<Said?>()
    /** The outermost of [open] that says something: its words stand for all that is drawn inside it. */
    private var saying: Said? = null
    private val said = ArrayList<Said>()
    /** A drawing inside the page closes only what it opened itself. */
    private var floor = 0

    override fun processPage(page: PDPage) {
        open.clear(); said.clear(); saying = null; floor = 0
        super.processPage(page)
    }

    override fun processOperator(operator: Operator, operands: MutableList<COSBase>?) {
        when (operator.name) {
            "BDC" -> open += (if (saying == null) textOf(operands)?.let(::Said) else null)?.also { saying = it }
            "BMC" -> open += null
            "EMC" -> if (open.size > floor) close()
        }
        super.processOperator(operator, operands)
    }

    private fun close() {
        val ended = open.removeAt(open.lastIndex) ?: return
        if (ended.letters.isNotEmpty()) said += ended
        saying = null
    }

    override fun showForm(form: PDFormXObject) = within { super.showForm(form) }
    override fun showTransparencyGroup(form: PDTransparencyGroup) = within { super.showTransparencyGroup(form) }

    private inline fun within(draw: () -> Unit) {
        val outer = floor
        floor = open.size
        try {
            draw()
        } finally {
            while (open.size > floor) close()
            floor = outer
        }
    }

    /** Whether shapes the PDF has no letter for are read as well, each as a mark of its own ([PdfOwnLetters.unnamed]): for what writes them again. */
    protected open val keepsUnnamed: Boolean get() = false

    override fun showGlyph(textRenderingMatrix: Matrix, font: PDFont, code: Int, unicode: String?, displacement: Vector) {
        // PDFBox passes over such a shape in a font of thousands: here what the PDF says beside it could not be given to it either.
        val named = if (unicode == null && font is PDType0Font && (keepsUnnamed || saying != null)) PdfOwnLetters.unnamed(font, code) else null
        super.showGlyph(textRenderingMatrix, named ?: font, code, unicode, displacement)
    }

    override fun processTextPosition(text: TextPosition) {
        saying?.letters?.add(text)
        super.processTextPosition(text)
    }

    override fun writePage() {
        while (open.isNotEmpty()) close()
        if (said.isNotEmpty()) {
            val kept = Collections.newSetFromMap(IdentityHashMap<TextPosition, Boolean>())
            charactersByArticle.forEach(kept::addAll)
            val now = IdentityHashMap<TextPosition, TextPosition>()
            for (s in said) reread(s.letters.filter { it in kept }, s.text, now)
            said.clear()
            if (now.isNotEmpty()) for (letters in charactersByArticle) for (i in letters.indices) now[letters[i]]?.let { letters[i] = it }
            if (!keepsUnnamed) for (letters in charactersByArticle) letters.removeAll { PdfOwnLetters.hasMark(it.unicode.orEmpty()) }
        }
        super.writePage()
    }

    private fun reread(letters: List<TextPosition>, text: String, now: MutableMap<TextPosition, TextPosition>) {
        val first = letters.firstOrNull() ?: return
        // A word broken over two lines says so once for both: its letters stay where they are.
        if (letters.any { abs(it.yDirAdj - first.yDirAdj) > 0.5f * PdfTextEditor.sizeOf(first) }) return
        val own = letters.map { it.unicode.orEmpty() }
        val reads = share(own, text)
        for ((i, letter) in letters.withIndex()) {
            if (reads[i] == own[i]) continue
            now[letter] = TextPosition(
                letter.rotation, letter.pageWidth, letter.pageHeight, letter.textMatrix, letter.endX, letter.endY, letter.height, letter.individualWidths[0],
                letter.widthOfSpace, reads[i], letter.characterCodes, letter.font, letter.fontSize, letter.fontSizeInPt.toInt()
            ).also { replaced(letter, it) }
        }
        // Each letter drawn by one code: from now on that font can write it too.
        if (reads.all { it.codePointCount(0, it.length) == 1 }) for ((i, letter) in letters.withIndex()) if (reads[i] != own[i]) {
            letter.characterCodes.singleOrNull()?.let { code -> letter.font?.let { PdfOwnLetters.heard(it, reads[i].codePointAt(0), code) } }
        }
    }

    /** [was] goes on as [now], which reads differently: what a reader has noted of the one belongs to the other. */
    protected open fun replaced(was: TextPosition, now: TextPosition) = Unit

    private fun textOf(operands: List<COSBase>?): String? {
        val properties = when (val p = operands?.getOrNull(1)) {
            is COSDictionary -> p
            is COSName -> runCatching { resources?.getProperties(p)?.cosObject }.getOrNull()
            else -> null
        }
        return properties?.getString(COSName.ACTUAL_TEXT)?.takeIf { it.isNotEmpty() }
    }

    companion object {
        /**
         * What each of some letters reads as, where the font says they read [own] and the PDF that together they read [said];
         * "" for one that is part of the letter before it. [own] where the PDF says nothing that could be meant for them: a
         * tab for the dots that fill a line, a whole name for one small picture letter.
         */
        internal fun share(own: List<String>, said: String): List<String> {
            if (own.isEmpty() || own.joinToString("") == said || said.any { it < ' ' && !it.isWhitespace() }) return own
            if (said.none(::shows)) return own.map { o -> if (o.isEmpty() || o.any(::shows) || o.isBlank()) o else " " }
            var from = 0
            var at = 0
            while (from < own.size && own[from].isNotEmpty() && said.startsWith(own[from], at)) at += own[from++].length
            var to = own.size
            var end = said.length
            while (to > from && own[to - 1].isNotEmpty() && end - own[to - 1].length >= at && said.startsWith(own[to - 1], end - own[to - 1].length)) end -= own[--to].length
            val rest = said.substring(at, end)
            val parts = DrawnLetters.clusters(rest)
            if (rest.isEmpty() || parts.size > to - from + 3) return own
            val out = own.toMutableList()
            // Read off the page a word of a right-to-left script stands backwards, and is turned round later.
            val seen = if (rest.any(VisualText::isRightToLeft)) rest.reversed() else rest
            when {
                from == to -> if (from > 0) out[from - 1] += seen else out[0] = seen + out[0]
                seen.codePointCount(0, seen.length) == to - from -> {
                    var i = 0
                    for (k in from until to) { val n = Character.charCount(seen.codePointAt(i)); out[k] = seen.substring(i, i + n); i += n }
                }
                else -> for (k in from until to) out[k] = if (k == from) seen else ""
            }
            return out
        }

        private fun shows(c: Char): Boolean =
            !c.isWhitespace() && !Character.isSpaceChar(c) && Character.getType(c) != Character.FORMAT.toInt() && Character.getType(c) != Character.CONTROL.toInt()
    }
}
