package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.PdfOwnLetters
import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.fontbox.ttf.OTFParser
import com.tom_roush.fontbox.ttf.TTFParser
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDFontDescriptor
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.font.PDType3Font
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.util.Collections
import java.util.IdentityHashMap

/**
 * A font program a PDF embeds, written out as a TrueType or OpenType file the phone can load as a `Typeface` (R5), with
 * the letters it can draw: only those its Unicode cmap maps to a glyph. A subset holds just the letters the PDF used, so
 * a letter typed that it lacks goes down the [DocFontChain] instead of showing as an empty box. [has] says which it draws.
 */
internal class EmbeddedFont(
    val fontRef: String, val file: File,
    /** The groups of letters it draws as one joined shape ("ti", "ffi"), as the PDF does (F881). */
    val joined: Set<String> = emptySet(),
    private val has: (Int) -> Boolean
) {
    private val longest = joined.maxOfOrNull { it.length } ?: 0

    /** How many characters of [text] from [at] on it draws as one shape; 0 for none. */
    fun joinedAt(text: String, at: Int): Int {
        for (n in minOf(longest, text.length - at) downTo 2) if (text.substring(at, at + n) in joined) return n
        return 0
    }

    /** True when every letter of [text] (spaces and line breaks aside) has a glyph in this font. */
    fun covers(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            if (cp == '\n'.code || cp == '\r'.code) continue
            if (cp != ' '.code && !has(cp)) return false
        }
        return true
    }
}

/**
 * The PDF's embedded fonts written to [dir] (`cache/pdfedit_doc/fonts/`) for the screen. One file per distinct font
 * program, named by its digest; [clear] deletes them all when the editing session ends. A program Android cannot load is
 * made into one it can ([OutlineFont], F949): a TrueType subset with no Unicode cmap, as most programs embed, or with one
 * that names other letters than the PDF does (F957), bare CFF
 * (`FontFile3` of Type1C or CIDFontType0C) and Type 1 (`FontFile`); so are several subsets of one font, their letters put
 * together, and a font whose letters are drawings (Type 3), as Chrome makes them. Pictures of letters and a font that is not
 * embedded come back null, and the chain falls back.
 */
internal class DocFontCache(val dir: File) {
    private val found = HashMap<Pair<Int, String>, EmbeddedFont?>()

    /** Page [page]'s font named [fontRef] (its name without a subset prefix), or null when it cannot be used on screen. */
    @Synchronized
    fun extract(doc: PDDocument, page: Int, fontRef: String): EmbeddedFont? {
        if (fontRef.isEmpty() || page !in 0 until doc.numberOfPages) return null
        return found.getOrPut(page to fontRef) {
            runCatching {
                // Letters the phone drew into the PDF are in a Type 3 font named as the one around them, which is the one wanted (F896).
                val fonts = fontsOf(doc.getPage(page).resources, fontRef).let { all -> all.filter { it !is PDType3Font }.ifEmpty { all } }
                // One font whose own file Android can load is used as it is; anything else is made from the letters' outlines.
                fonts.singleOrNull()?.let { runCatching { write(fontRef, it) }.getOrNull() } ?: outlined(fontRef, fonts)
            }.getOrNull()
        }
    }

    /** Deletes every file written, and forgets them. */
    @Synchronized
    fun clear() {
        found.clear()
        dir.deleteRecursively()
    }

    /** The fonts named [fontRef] of [resources] and of the drawings inside them, each once. */
    private fun fontsOf(resources: PDResources?, fontRef: String, depth: Int = 0, seen: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())): List<PDFont> {
        if (resources == null || depth > 4 || !seen.add(resources.cosObject)) return emptyList()
        val own = resources.fontNames.mapNotNull { runCatching { resources.getFont(it) }.getOrNull() }
            .filter { PdfTextEditor.baseName(PdfTextEditor.nameOf(it)) == fontRef && seen.add(it.cosObject) }
        return own + resources.xObjectNames.flatMap { name ->
            val form = runCatching { if (resources.isImageXObject(name)) null else resources.getXObject(name) as? PDFormXObject }.getOrNull()
            fontsOf(form?.resources, fontRef, depth + 1, seen)
        }
    }

    /** [fonts] made into one file by their letters' outlines; the first font that has a letter draws it. */
    private fun outlined(fontRef: String, fonts: List<PDFont>): EmbeddedFont? {
        val letters = HashMap<Int, OutlineFont.Glyph>()
        val joined = LinkedHashMap<String, OutlineFont.Glyph>()
        val key = MessageDigest.getInstance("SHA-256")
        for (font in fonts) {
            if (!font.isEmbedded) continue
            val unit = PdfOwnLetters.unit(font)
            fun shape(code: Int): OutlineFont.Glyph? {
                val contours = PdfOwnLetters.contours(PdfOwnLetters.outline(font, code) ?: return null, FLAT / unit).onEach { c -> for (i in c.indices) c[i] *= unit }
                return OutlineFont.Glyph(contours, runCatching { font.getWidth(code) * if (font is PDType3Font) unit else 0.001f }.getOrDefault(0f))
            }
            for ((letter, code) in PdfOwnLetters.codes(font)) {
                if (letter in letters || letters.size >= MOST) continue
                if (!Character.isWhitespace(letter) && !Character.isSpaceChar(letter) && PdfOwnLetters.outline(font, code)?.isEmpty != false) continue
                letters[letter] = shape(code) ?: continue
            }
            for ((group, code) in PdfOwnLetters.joined(font)) if (group !in joined) joined[group] = shape(code) ?: continue
        }
        if (letters.keys.none { !Character.isWhitespace(it) }) return null
        val first = fonts.first()
        val descriptor = first.fontDescriptor
        val bytes = OutlineFont.build(
            letters, PdfTextEditor.isBold(first), PdfTextEditor.isItalic(first),
            descriptor?.ascent?.takeIf { it in 500f..1600f }?.div(1000f) ?: 0.93f, descriptor?.descent?.takeIf { it in -800f..-50f }?.div(1000f) ?: -0.25f, joined
        ) ?: return null
        dir.mkdirs()
        val file = File(dir, key.digest(bytes).take(12).joinToString("") { "%02x".format(it) } + ".ttf")
        if (!file.exists() || file.length() != bytes.size.toLong()) file.writeBytes(bytes)
        return EmbeddedFont(fontRef, file, joined.keys, letters.keys.filterTo(HashSet()) { it >= 0x20 && it != 0xFFFF }::contains)
    }

    private fun write(fontRef: String, font: PDFont): EmbeddedFont? {
        if (font is PDType3Font) return null
        val descriptor: PDFontDescriptor = (if (font is PDType0Font) font.descendantFont?.fontDescriptor else font.fontDescriptor) ?: return null
        val (bytes, open) = descriptor.fontFile2?.let { it.toByteArray() to false }
            ?: descriptor.fontFile3?.takeIf { it.cosObject.getCOSName(COSName.SUBTYPE)?.name == "OpenType" }?.let { it.toByteArray() to true }
            ?: return null
        if (bytes.isEmpty()) return null
        val parsed = if (open) OTFParser(true).parse(ByteArrayInputStream(bytes)) else TTFParser(true).parse(ByteArrayInputStream(bytes))
        // A cut-down copy may still list letters whose shapes were taken out: those are not its letters.
        val cut = font.name.orEmpty().getOrNull(6) == '+'
        val empty = HashSet<Int>()
        // Cut-down copies lose the table that says when a joined shape is drawn: made from outlines, the screen shows them as the PDF does.
        val joined = PdfOwnLetters.joined(font).keys
        val cmap = try {
            if (parsed.numberOfGlyphs < 2 || joined.isNotEmpty() && "GSUB" !in parsed.tableMap) null else parsed.getUnicodeCmap(true)?.takeIf { PdfOwnLetters.agrees(font, it::getGlyphId) && widthsAgree(font, parsed, it::getGlyphId) }?.also { map ->
                if (cut && !open) for (letter in TYPED) map.getGlyphId(letter).let { g -> if (g > 0 && parsed.glyph.getGlyph(g)?.path?.isEmpty != false) empty += letter }
            }
        } finally {
            parsed.close()
        }
        cmap ?: return null
        dir.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).take(12).joinToString("") { "%02x".format(it) }
        val file = File(dir, digest + if (open) ".otf" else ".ttf")
        if (!file.exists() || file.length() != bytes.size.toLong()) file.writeBytes(bytes)
        return EmbeddedFont(fontRef, file, joined) { it !in empty && cmap.getGlyphId(it) > 0 }
    }

    /**
     * Whether the file says its letters are as wide as the PDF does. A PDF reader goes by the PDF's own list, so some programs
     * leave the file's widths empty; Android goes by the file and drew such words as a smear or on one spot, and the
     * selection beside them (F1001). Such a font is made again from its outlines, with the PDF's widths.
     */
    private fun widthsAgree(font: PDFont, file: com.tom_roush.fontbox.ttf.TrueTypeFont, place: (Int) -> Int): Boolean {
        val unit = 1000f / file.unitsPerEm.coerceAtLeast(1)
        return PdfOwnLetters.codes(font).all { (letter, code) ->
            val at = place(letter)
            val wide = runCatching { font.getWidth(code) }.getOrNull()
            at == 0 || wide == null || kotlin.math.abs(file.getAdvanceWidth(at) * unit - wide) <= WIDTH_SLACK
        }
    }

    companion object {
        /** How far, in thousandths of the letter size, a file's letter widths may be from the PDF's. */
        private const val WIDTH_SLACK = 30f
        /** How far, in letter sizes, an outline's straight pieces may be from its curves: too little to see at any zoom here. */
        private const val FLAT = 0.0005f
        /** The most letters one made font holds: a page of Chinese has a few hundred different ones; the rest fall back. */
        private const val MOST = 3000
        /** The letters looked at one by one in a cut-down font: Latin with its accents, and common punctuation and signs. */
        private val TYPED = (0x21..0x7E) + (0xA1..0x24F) + (0x370..0x4FF) + (0x2010..0x2122)

        /** The folder under the app's cache the screen's fonts go in. */
        fun dirIn(cacheDir: File) = File(cacheDir, "pdfedit_doc/fonts")
    }
}

/** One link of [DocFontChain]: what draws a piece of text, on screen and in the saved PDF alike. */
internal sealed interface FontLink {
    /** The PDF's own font: its embedded program ([file]) holds every letter. */
    data class Pdf(val font: EmbeddedFont) : FontLink

    /** A standard PDF font of [family] (Helvetica, Times, Courier): Western letters the PDF's font cannot draw. */
    data class Standard(val family: PdfTextEditor.Family) : FontLink

    /** An Indian script's font ([file]: the phone's own; null when it has none and Android's fallback draws them). */
    data class Script(val script: IndicScript, val file: File?) : FontLink

    /** The phone's font for anything else (Greek, Cyrillic, symbols, emoji). */
    data class System(val family: PdfTextEditor.Family) : FontLink
}

/**
 * The one fallback chain (R5) the screen and the save share: the PDF's font, else a matching standard font, else the
 * script font for Devanagari (hi), Telugu, Kannada, Tamil and Malayalam, else the system font. [runs] cuts a run's text
 * where the link changes, only between grapheme clusters, so a letter the subset lacks is drawn by the same fallback
 * on the screen and in the PDF. [embedded] gives the PDF's font for a style's fontRef (null: none usable).
 */
internal class DocFontChain(
    private val embedded: (fontRef: String) -> EmbeddedFont?,
    private val scriptFile: (IndicScript) -> File? = { s -> File(s.systemFont).takeIf { it.canRead() } }
) {
    private val scripts = HashMap<IndicScript, File?>()

    private fun own(style: RunStyle): EmbeddedFont? = if (style.fontRef.isEmpty() || style.family.carried) null else runCatching { embedded(style.fontRef) }.getOrNull()

    /** The link that draws [cluster] (one grapheme cluster, or a whole run that one link covers) in [style]. */
    fun pick(style: RunStyle, cluster: String): FontLink {
        IndicScript.first(cluster)?.let { s -> return FontLink.Script(s, scripts.getOrPut(s) { runCatching { scriptFile(s) }.getOrNull() }) }
        val own = own(style)
        if (own != null && own.covers(cluster)) return FontLink.Pdf(own)
        val family = when (style.family) {
            PdfTextEditor.Family.SERIF, PdfTextEditor.Family.GELASIO, PdfTextEditor.Family.TINOS, PdfTextEditor.Family.CALADEA -> PdfTextEditor.Family.SERIF
            PdfTextEditor.Family.MONO -> PdfTextEditor.Family.MONO
            else -> PdfTextEditor.Family.SANS
        }
        return if (standardCovers(cluster)) FontLink.Standard(family) else FontLink.System(family)
    }

    /** [text] in [style] cut into pieces each drawn by one link, in order; spaces stay with the piece before them. */
    fun runs(style: RunStyle, text: String): List<Pair<IntRange, FontLink>> {
        if (text.isEmpty()) return emptyList()
        val out = ArrayList<Pair<IntRange, FontLink>>()
        val cuts = DocClusters.boundaries(text)
        var start = 0
        var shape = 0
        var link: FontLink? = null
        for (k in 0 until cuts.size - 1) {
            val a = cuts[k]
            val b = cuts[k + 1]
            if (a < shape) continue
            val cluster = text.substring(a, b)
            if (cluster.isBlank() && link != null) continue
            // Letters the PDF's font draws as one shape stay in that font, also when it lacks one of them on its own.
            val own = own(style)
            shape = a + (own?.joinedAt(text, a) ?: 0)
            val here = if (own != null && shape > a) FontLink.Pdf(own) else pick(style, cluster)
            if (link != null && here != link) {
                out += (start until a) to link
                start = a
            }
            link = here
        }
        out += (start until text.length) to (link ?: pick(style, text))
        return out
    }

    private fun standardCovers(text: String): Boolean =
        runCatching { PDType1Font.HELVETICA.encode(text.replace("\n", "")); true }.getOrDefault(false)
}
