package com.example.scanpro.feature.tools.edit.doc

import android.graphics.Typeface
import android.os.Build
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.doc.DocFontCache
import com.example.scanpro.imaging.doc.DocFontChain
import com.example.scanpro.imaging.doc.DocLayout
import com.example.scanpro.imaging.doc.DocPage
import com.example.scanpro.imaging.doc.DocRun
import com.example.scanpro.imaging.doc.DocSaver
import com.example.scanpro.imaging.doc.EmbeddedFont
import com.example.scanpro.imaging.doc.FontLink
import com.example.scanpro.imaging.doc.RunStyle
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.Closeable
import java.io.File

/**
 * The fonts the editor draws changed text with (R5), from the PDF being edited ([doc], a copy the screen owns):
 * - [layout] lays a page's changed blocks out with the save's own fonts and shaper ([DocSaver.shaperFor]), so the
 *   screen's line breaks are the save's;
 * - [chain] is the shared [DocFontChain] for a page, whose links [typeface] turns into Android typefaces: the PDF's
 *   embedded font (written to `cache/pdfedit_doc/fonts/`), a standard family, or for Indian scripts the same system
 *   typeface the save's shaper ([com.example.scanpro.imaging.PhoneTextShaper]) draws its outlines with.
 * [close] closes the copy and deletes the font files.
 */
internal class DocScreenFonts(private val doc: PDDocument, private val options: DocSaver.Options, cacheDir: File, private val carried: (RunStyle) -> Typeface? = { null }) : Closeable {
    /** This session's own folder under `cache/pdfedit_doc/fonts/`, so closing one session never takes another's files. */
    val cache = DocFontCache(java.io.File(DocFontCache.dirIn(cacheDir), java.util.UUID.randomUUID().toString()))
    private val chains = HashMap<Int, DocFontChain>()
    private val faces = HashMap<File, Typeface?>()
    private var closed = false
    /** The save's fonts for [doc], which never changes here. Used under this object's lock. */
    private val rich by lazy(LazyThreadSafetyMode.NONE) { DocSaver.richFonts(doc, options) }

    /**
     * [page]'s changed blocks laid out as the save lays them out, by block id; empty when the copy is closed. Paragraphs
     * unchanged since [original] are kept where they are, as the save keeps them ([DocSaver.keeps]).
     */
    @Synchronized
    fun layout(page: DocPage, original: DocPage? = null): Map<Int, DocLayout.Laid> {
        if (closed) return emptyMap()
        // The fonts are chosen again each time for the blocks as they are now, as the save does; the pages are read once.
        val shaper = DocSaver.shaperFor(rich.again(), page)
        val laid = page.editBlocks.filter { it.dirty }.mapNotNull { b -> runCatching { b.id to DocLayout.block(b, shaper, original = DocSaver.extractedBlock(b, original), keep = DocSaver.keeps(b, original)) }.getOrNull() }.toMap()
        // Which link draws each piece, worked out here (off the main thread, while the copy is in hand) for [runsOf].
        val chain = chain(page.index)
        for (l in laid.values) for (p in l.paragraphs) {
            for (piece in p.lines.flatMap { it.pieces } + listOfNotNull(p.marker)) {
                runs.getOrPut(page.index to (piece.text to piece.style)) { runCatching { chain.runs(piece.style, piece.text) }.getOrDefault(emptyList()) }
            }
        }
        return laid
    }

    private val runs = java.util.concurrent.ConcurrentHashMap<Pair<Int, Pair<String, RunStyle>>, List<Pair<IntRange, FontLink>>>()

    /** The pieces of [text] in [style] on [page] and the link that draws each, as [layout] found them; null when not known. */
    fun runsOf(page: Int, text: String, style: RunStyle): List<Pair<IntRange, FontLink>>? = runs[page to (text to style)]?.takeIf { it.isNotEmpty() }

    /**
     * What the main thread needs to lay out and draw [page]'s text as it is typed, without the PDF: how wide each letter
     * is in each style of the page (as the save measures it) and the typefaces. Read here, off the main thread.
     */
    @Synchronized
    fun ready(page: DocPage): DocScreenText? {
        if (closed) return null
        val rich = rich.again()
        val measure = rich.measure(page.index)
        val runs = page.editBlocks.flatMap { b -> b.paragraphs.flatMap { p -> p.runs + listOfNotNull(p.markerStyle?.let { DocRun(p.listMarker, it) }) } }
        val letters = ((32..126).map { it.toChar() } + "•–—’‘“”".toList() + runs.flatMap { it.text.toList() }).distinct()
            .filter { !it.isSurrogate() && !it.isISOControl() && !PdfTextEditor.needsShaping(it.toString()) }
        val byStyle = runs.groupBy { DocScreenText.Face(it.style) }
        for (own in byStyle.values) own.forEach { rich.prepare(page.index, it.style, it.text) }
        val advances = byStyle.mapValues { (_, own) ->
            val style = own.first().style.copy(size = 100f)
            letters.associateWith { runCatching { measure.width(it.toString(), style) / 100f }.getOrDefault(0f) }.filterValues { it > 0f }
        }
        val embedded = byStyle.keys.map { it.fontRef }.distinct().associateWith { ref -> if (ref.isEmpty()) null else runCatching { own(page.index, ref) }.getOrNull() }
        val joined = byStyle.mapValues { (face, own) ->
            val style = own.first().style.copy(size = 100f)
            embedded[face.fontRef]?.joined.orEmpty().associateWith { runCatching { measure.width(it, style) / 100f }.getOrDefault(0f) }.filterValues { it > 0f }
        }
        return DocScreenText(advances, embedded, embedded.values.filterNotNull().associate { it.file to loaded(it.file) }, options.shaper, carried, joined)
    }

    /** The fallback chain for page [page] (used under this object's lock: it reads the copy). */
    @Synchronized
    fun chain(page: Int): DocFontChain = chains.getOrPut(page) {
        DocFontChain({ ref -> if (closed) null else own(page, ref) })
    }

    /** The PDF's font [ref] for the screen. The page is read before: only then is known which shapes of it have no letter ([PdfOwnLetters.unnamed]). */
    private fun own(page: Int, ref: String): EmbeddedFont? { rich.read(page); return cache.extract(doc, page, ref) }

    /** The typeface that draws [link] in [style]. */
    fun typeface(link: FontLink, style: RunStyle): Typeface = when (link) {
        is FontLink.Pdf -> loaded(link.font.file)?.let { Typeface.create(it, styleOf(style)) } ?: systemTypeface(style.family, style.bold, style.italic)
        is FontLink.Standard -> standardFace(link.family, style, carried)
        is FontLink.System -> systemTypeface(link.family, style.bold, style.italic)
        is FontLink.Script -> systemTypeface(style.family, style.bold, style.italic)
    }

    @Synchronized
    private fun loaded(file: File): Typeface? = faces.getOrPut(file) { loadTypeface(file) }

    override fun close() {
        synchronized(this) {
            closed = true
            runCatching { doc.close() }
            faces.clear()
        }
        cache.clear()
    }

    companion object {
        /** [file] as a typeface, or null when Android cannot load it (the chain then falls back). */
        fun loadTypeface(file: File): Typeface? = runCatching {
            if (!file.canRead()) null
            else if (Build.VERSION.SDK_INT >= 26) Typeface.Builder(file).build()
            else Typeface.createFromFile(file)
        }.getOrNull()

        /**
         * What shows a standard PDF font ([family]) on screen: the font chosen, else one the app carries that looks like it.
         * The phone's own "sans" is another font on each make (Samsung, Xiaomi and others, or one its owner picked), and the
         * page would look unlike the saved PDF there (F954).
         */
        fun standardFace(family: PdfTextEditor.Family, style: RunStyle, carried: (RunStyle) -> Typeface?): Typeface = carried(style)
            ?: when (family) {
                PdfTextEditor.Family.MONO -> null
                PdfTextEditor.Family.SERIF, PdfTextEditor.Family.GELASIO, PdfTextEditor.Family.TINOS, PdfTextEditor.Family.CALADEA -> carried(style.copy(family = PdfTextEditor.Family.GELASIO))
                else -> carried(style.copy(family = PdfTextEditor.Family.ROBOTO))
            } ?: systemTypeface(family, style.bold, style.italic)

        /** The phone's typeface for [family] (the same choice as the save's shaper makes). */
        fun systemTypeface(family: PdfTextEditor.Family, bold: Boolean, italic: Boolean): Typeface {
            val base = when (family) {
                PdfTextEditor.Family.SERIF, PdfTextEditor.Family.GELASIO, PdfTextEditor.Family.TINOS, PdfTextEditor.Family.CALADEA -> Typeface.SERIF
                PdfTextEditor.Family.MONO -> Typeface.MONOSPACE
                else -> Typeface.SANS_SERIF
            }
            return Typeface.create(base, styleOf(bold, italic))
        }

        fun styleOf(s: RunStyle) = styleOf(s.bold, s.italic)

        private fun styleOf(bold: Boolean, italic: Boolean) = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
    }
}
