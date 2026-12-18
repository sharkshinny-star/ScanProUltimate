package com.example.scanpro.imaging

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.userRequire
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDMetadata
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDFontFactory
import com.tom_roush.pdfbox.pdmodel.font.PDSimpleFont
import com.tom_roush.pdfbox.pdmodel.font.PDTrueTypeFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType3Font
import com.tom_roush.pdfbox.pdmodel.font.encoding.DictionaryEncoding
import com.tom_roush.pdfbox.pdmodel.font.encoding.Encoding
import com.tom_roush.pdfbox.pdmodel.font.encoding.WinAnsiEncoding
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDOutputIntent
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory

import com.tom_roush.pdfbox.util.Matrix
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import com.tom_roush.pdfbox.cos.COSInteger

/**
 * PDF/A export (N6): writes a copy made for PDF/A-2b (ISO 19005-2, level B: the pages look the same in years to come).
 *
 * What it does, in order:
 *  - refuses a protected file (PDF/A forbids encryption; the user unlocks it first);
 *  - removes JavaScript, actions that run programs or change the document (only go-to, web links, threads, form
 *    submission and the four page-turning named actions stay), automatic actions (/AA), attached files, XFA forms,
 *    and annotations PDF/A forbids or that have no appearance; the rest are made printable and visible;
 *  - embeds fonts: a page that uses Helvetica or Arial without embedding gets Liberation Sans, which has the same
 *    widths (bundled with PDFBox); a page that uses any other font that is not embedded, device CMYK colour (the
 *    output intent is RGB), or content that cannot be read, is drawn as a picture at [RASTER_DPI] instead, and the
 *    report says how many;
 *  - small fixes: image interpolation off, alternate images and OPI dropped, transfer functions removed, LZW data
 *    re-compressed with Flate, external stream data keys dropped, optional-content configurations named;
 *  - adds an sRGB output intent (an ICC profile built here from the sRGB primaries, see [srgbIccProfile]), XMP
 *    metadata whose title, author, dates and producer match the document information, and a document ID.
 *
 * It is made for PDF/A-2b, not proven: the app has no validator (such as veraPDF) to check the result, and already
 * embedded fonts, ICC profiles inside the file and other details are not checked.
 */
object PdfAExportTools {

    /** What the export changed, for the result card. */
    data class Report(
        val fontsEmbedded: Int = 0,
        val pagesRasterised: Int = 0,
        val itemsRemoved: Int = 0
    )

    const val RASTER_DPI = 200f
    private const val RASTER_MAX_SIDE = 3_300f
    private const val RASTER_JPEG_QUALITY = 90
    private const val MAX_DEPTH = 24

    // Annotation flags (PDF 32000-1, table 165).
    private const val FLAG_INVISIBLE = 1
    private const val FLAG_HIDDEN = 2
    private const val FLAG_PRINT = 4
    private const val FLAG_NO_VIEW = 32
    private const val FLAG_TOGGLE_NO_VIEW = 256
    private const val LIBERATION_SANS = "com/tom_roush/pdfbox/resources/ttf/LiberationSans-Regular.ttf"

    /** Fonts with Helvetica's widths, which Liberation Sans can stand in for. */
    private val HELVETICA_LIKE = setOf("helvetica", "arial", "arialmt", "liberationsans")

    /** Actions PDF/A-2 allows; Named only for the four below. */
    private val ALLOWED_ACTIONS = setOf("GoTo", "GoToR", "GoToE", "Thread", "URI", "SubmitForm", "Named")
    private val ALLOWED_NAMED = setOf("NextPage", "PrevPage", "FirstPage", "LastPage")

    /** Annotation types PDF/A-2 forbids, and file attachments (attached files are removed). */
    private val FORBIDDEN_ANNOTATIONS = setOf("3D", "Sound", "Movie", "Screen", "RichMedia", "FileAttachment")

    /** The keys a graphics state parameter dictionary can hold, to tell one without /Type from other dictionaries. */
    private val GSTATE_KEYS = setOf(
        "Type", "LW", "LC", "LJ", "ML", "D", "RI", "OP", "op", "OPM", "Font", "BG", "BG2", "UCR", "UCR2", "TR", "TR2", "HT",
        "FL", "SM", "SA", "BM", "SMask", "CA", "ca", "AIS", "TK"
    )

    private val LZW = COSName.getPDFName("LZWDecode")
    private val SIMPLE_FILTERS = setOf("LZWDecode", "FlateDecode", "ASCIIHexDecode", "ASCII85Decode", "RunLengthDecode", "LZW", "Fl", "AHx", "A85", "RL")

    /** What making the PDF/A copy will do to this file, counted without changing it (T19). */
    class Survey(
        val pages: Int,
        /** Fonts without a font program that get Liberation Sans embedded in their place. */
        val fontsToEmbed: Int,
        /** Pages that cannot be made to conform and become pictures (other unembedded fonts, CMYK colour, unreadable). */
        val pagesToPictures: Int
    )

    /** Reads [doc] the way [convert] does, but only counts; an unreadable page counts as one that becomes a picture. */
    fun survey(doc: PDDocument): Survey {
        val substitute: MutableSet<COSDictionary> = Collections.newSetFromMap(IdentityHashMap())
        var pictures = 0
        for (i in 0 until doc.numberOfPages) {
            val scan = PageScan()
            runCatching { scanPage(doc.getPage(i), scan) }.onFailure { scan.unreadable = true }
            if (scan.unreadable || scan.cmyk || scan.badFonts) pictures++ else substitute += scan.substitute
        }
        return Survey(doc.numberOfPages, substitute.size, pictures)
    }

    /**
     * A rough size for the copy from the original's [originalBytes]: embedding fonts adds a little, and each page turned
     * into a picture at 200 dpi (about 250 kB of JPEG) replaces its share of the file. Only an estimate, said as one.
     */
    fun estimateBytes(originalBytes: Long, survey: Survey): Long {
        val perPage = if (survey.pages > 0) originalBytes / survey.pages else 0L
        val picture = 250_000L
        val fonts = if (survey.fontsToEmbed > 0) 350_000L else 0L
        return (originalBytes - perPage * survey.pagesToPictures + picture * survey.pagesToPictures + fonts).coerceAtLeast(1L)
    }

    // ------------------------------------------------------------------ entry point

    suspend fun export(
        context: Context,
        uri: Uri,
        outputFile: File,
        producer: String,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        outputFile.parentFile?.mkdirs()
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "pdfa_in_${UUID.randomUUID()}.pdf")
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        var open: PdfRenderer.Page? = null
        var flatCopy: File? = null
        try {
            val originalSize = temp.length()
            var restrictionsRemoved = false
            val (pages, report) = PdfToolsEngine.loadPdf(temp).use { doc ->
                // A file that needs a password fails in loadPdf (and reaches PDF/A as an unlocked copy). One with only
                // print or copy restrictions opens without one, as in every other tool, and is saved without them:
                // PDF/A does not allow protection, and the message says they were removed.
                restrictionsRemoved = doc.isEncrypted
                userRequire(!doc.isEncrypted || doc.isAllSecurityToBeRemoved, R.string.pdfa_err_encrypted)
                userRequire(doc.numberOfPages > 0, R.string.tools_err_no_pages)
                // The page as the system's renderer shows it: opened only when a page has to become a picture.
                val draw: (Int, Bitmap) -> Unit = { index, target ->
                    val r = renderer ?: run {
                        // Android's renderer draws no annotations: form values, stamps, comments and signatures on a
                        // page turned into a picture would be in neither the picture nor the file. The picture is drawn
                        // from a copy with them flattened into the pages (review of F305).
                        val source = PdfToolsEngine.renderableCopy(temp)?.also { flatCopy = it } ?: temp
                        PdfToolsEngine.openRenderer(ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY).also { pfd = it }, source)
                    }.also { renderer = it }
                    userRequire(index < r.pageCount, R.string.pdfa_err_failed)
                    val page = open?.takeIf { it.index == index } ?: run { open?.close(); open = null; r.openPage(index).also { open = it } }
                    page.render(target, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                }
                val label = AppStrings.get(R.string.pdfa_progress)
                val report = convert(doc, draw, producer, Calendar.getInstance()) { i, total -> onProgress(i, total, label) }
                outputFile.deleteIfFails { doc.save(outputFile) }
                doc.numberOfPages to report
            }
            PdfToolResult(
                outputFile = outputFile,
                pageCount = pages,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = message(report, restrictionsRemoved)
            )
        } finally {
            runCatching { open?.close() }
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            temp.delete()
            flatCopy?.delete()
        }
    }

    private fun message(report: Report, restrictionsRemoved: Boolean = false): String {
        val parts = ArrayList<String>()
        parts += AppStrings.get(R.string.pdfa_done)
        if (report.fontsEmbedded > 0) parts += AppStrings.plural(R.plurals.pdfa_done_fonts, report.fontsEmbedded, report.fontsEmbedded)
        if (report.pagesRasterised > 0) parts += AppStrings.plural(R.plurals.pdfa_done_pages, report.pagesRasterised, report.pagesRasterised)
        if (report.itemsRemoved > 0) parts += AppStrings.plural(R.plurals.pdfa_done_removed, report.itemsRemoved, report.itemsRemoved)
        if (restrictionsRemoved) parts += AppStrings.get(R.string.pdfa_done_restrictions_removed)
        return parts.joinToString(" ")
    }

    /**
     * Makes [doc] (already open; not encrypted, or set to be saved without its security) a PDF/A-2b candidate in place. [draw] renders page i as displayed into
     * the bitmap given (white background added here); it is called only for pages that must become pictures.
     */
    internal suspend fun convert(
        doc: PDDocument,
        draw: (Int, Bitmap) -> Unit,
        producer: String,
        now: Calendar,
        onPage: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): Report {
        userRequire(!doc.isEncrypted || doc.isAllSecurityToBeRemoved, R.string.pdfa_err_encrypted)
        var removed = 0
        removed += cleanCatalog(doc)
        val total = doc.numberOfPages
        val rasterise = ArrayList<Int>()
        // Fonts to replace (by their dictionary) and every font resource dictionary that names them.
        val substitutes = IdentityHashMap<COSDictionary, COSDictionary?>()
        val holders = HashSet<Pair<COSDictionary, COSName>>()
        for (i in 0 until total) {
            currentCoroutineContext().ensureActive()
            onPage(i + 1, total * 2)
            val page = doc.getPage(i)
            removed += cleanPage(page)
            val scan = PageScan()
            runCatching { scanPage(page, scan) }.onFailure { scan.unreadable = true }
            if (scan.unreadable || scan.cmyk || scan.badFonts) rasterise += i
            else scan.substitute.forEach { substitutes[it] = null }
            holders += scan.holders
        }
        // Liberation Sans for Helvetica and Arial, one copy of the font program for the whole file.
        var embedded = 0
        if (substitutes.isNotEmpty()) {
            val program = PDFBoxResourceLoader.getStream(LIBERATION_SANS).use { it.readBytes() }
            var sharedDescriptor: COSBase? = null
            val byEncoding = HashMap<String, COSDictionary>()
            for (original in substitutes.keys.toList()) {
                val font = runCatching { PDFontFactory.createFont(original) as? PDSimpleFont }.getOrNull() ?: continue
                val encoding = winAnsiFor(font.encoding)
                val key = encodingKey(encoding)
                val made = byEncoding[key] ?: PDTrueTypeFont.load(doc, ByteArrayInputStream(program), encoding).cosObject.also { dict ->
                    sharedDescriptor?.let { dict.setItem(COSName.FONT_DESC, it) } ?: run { sharedDescriptor = dict.getItem(COSName.FONT_DESC) }
                    byEncoding[key] = dict
                    embedded++
                }
                substitutes[original] = made
            }
            for ((fonts, name) in holders) {
                val current = fonts.getDictionaryObject(name) as? COSDictionary ?: continue
                substitutes[current]?.let { fonts.setItem(name, it) }
            }
        }
        // Pages that cannot be made to conform keep their look as a picture.
        if (rasterise.isNotEmpty()) {
            var bitmap: Bitmap? = null
            try {
                for ((n, i) in rasterise.withIndex()) {
                    currentCoroutineContext().ensureActive()
                    onPage(total + (n + 1) * total / rasterise.size, total * 2)
                    bitmap = rasterisePage(doc, doc.getPage(i), i, draw, bitmap)
                }
            } finally {
                bitmap?.recycle()
            }
            removed += pruneForm(doc)
        }
        onPage(total * 2, total * 2)
        fixObjects(doc)
        writeIdentity(doc, producer, now)
        return Report(fontsEmbedded = embedded, pagesRasterised = rasterise.size, itemsRemoved = removed)
    }

    // ------------------------------------------------------------------ document level

    /** Scripts, automatic actions, attached files and XFA out of the catalogue; returns how many items went. */
    private fun cleanCatalog(doc: PDDocument): Int {
        var removed = 0
        val catalog = doc.documentCatalog.cosObject
        if (catalog.containsKey(COSName.AA)) { catalog.removeItem(COSName.AA); removed++ }
        catalog.removeItem(COSName.getPDFName("NeedsRendering"))
        when (val open = catalog.getDictionaryObject(COSName.OPEN_ACTION)) {
            is COSDictionary -> if (!actionAllowed(open)) { catalog.removeItem(COSName.OPEN_ACTION); removed++ }
            else -> Unit
        }
        (catalog.getDictionaryObject(COSName.NAMES) as? COSDictionary)?.let { names ->
            names.getDictionaryObject(COSName.JAVA_SCRIPT)?.let { removed += max(1, countNames(it)); names.removeItem(COSName.JAVA_SCRIPT) }
            names.getDictionaryObject(COSName.EMBEDDED_FILES)?.let { removed += max(1, countNames(it)); names.removeItem(COSName.EMBEDDED_FILES) }
        }
        if (catalog.containsKey(COSName.getPDFName("Collection"))) catalog.removeItem(COSName.getPDFName("Collection"))
        (catalog.getDictionaryObject(COSName.getPDFName("Perms")) as? COSDictionary)?.let { perms ->
            perms.keySet().toList().filter { it.name != "DocMDP" && it.name != "UR3" }.forEach(perms::removeItem)
        }
        // Bookmarks: an action PDF/A forbids is dropped (a /Dest, if any, still leads somewhere).
        (catalog.getDictionaryObject(COSName.OUTLINES) as? COSDictionary)?.let { removed += cleanOutline(it, 0, Collections.newSetFromMap(IdentityHashMap())) }
        val form = catalog.getDictionaryObject(COSName.ACRO_FORM) as? COSDictionary
        if (form != null) {
            if (form.containsKey(COSName.getPDFName("XFA"))) { form.removeItem(COSName.getPDFName("XFA")); removed++ }
            if (form.getBoolean(COSName.NEED_APPEARANCES, false)) {
                // Appearances drawn now, so every field keeps a look of its own once the flag is off.
                runCatching { doc.documentCatalog.acroForm?.refreshAppearances() }
                form.setBoolean(COSName.NEED_APPEARANCES, false)
            }
            (form.getDictionaryObject(COSName.FIELDS) as? COSArray)?.let { removed += cleanFields(it, 0) }
        }
        (catalog.getDictionaryObject(COSName.OCPROPERTIES) as? COSDictionary)?.let(::fixOptionalContent)
        return removed
    }

    private fun countNames(tree: COSBase, depth: Int = 0): Int {
        val dict = tree as? COSDictionary ?: return 0
        if (depth > MAX_DEPTH) return 0
        val names = dict.getDictionaryObject(COSName.NAMES) as? COSArray
        var n = (names?.size() ?: 0) / 2
        (dict.getDictionaryObject(COSName.KIDS) as? COSArray)?.forEach { kid -> n += countNames(deref(kid) ?: return@forEach, depth + 1) }
        return n
    }

    private fun cleanOutline(node: COSDictionary, depth: Int, seen: MutableSet<COSBase>): Int {
        if (depth > MAX_DEPTH) return 0
        var removed = 0
        var child = node.getDictionaryObject(COSName.FIRST) as? COSDictionary
        var guard = 0
        while (child != null && seen.add(child) && guard++ < 10_000) {
            (child.getDictionaryObject(COSName.A) as? COSDictionary)?.let { if (!actionAllowed(it)) { child.removeItem(COSName.A); removed++ } }
            removed += cleanOutline(child, depth + 1, seen)
            child = child.getDictionaryObject(COSName.NEXT) as? COSDictionary
        }
        return removed
    }

    private fun cleanFields(fields: COSArray, depth: Int): Int {
        if (depth > MAX_DEPTH) return 0
        var removed = 0
        for (k in 0 until fields.size()) {
            val field = fields.getObject(k) as? COSDictionary ?: continue
            if (field.containsKey(COSName.AA)) { field.removeItem(COSName.AA); removed++ }
            // ISO 19005-2, 6.4.1: no A key on a field dictionary either.
            if (field.containsKey(COSName.A)) { field.removeItem(COSName.A); removed++ }
            (field.getDictionaryObject(COSName.KIDS) as? COSArray)?.let { removed += cleanFields(it, depth + 1) }
        }
        return removed
    }

    private fun fixOptionalContent(oc: COSDictionary) {
        val configs = ArrayList<COSDictionary>()
        (oc.getDictionaryObject(COSName.D) as? COSDictionary)?.let(configs::add)
        (oc.getDictionaryObject(COSName.getPDFName("Configs")) as? COSArray)?.forEach { c -> (deref(c) as? COSDictionary)?.let(configs::add) }
        configs.forEachIndexed { i, config ->
            if (config.getDictionaryObject(COSName.NAME) == null) config.setString(COSName.NAME, if (i == 0) "Default" else "Configuration $i")
            config.removeItem(COSName.getPDFName("AS"))
        }
    }

    /** True when [action] and every action chained after it are ones PDF/A-2 allows. */
    internal fun actionAllowed(action: COSDictionary, depth: Int = 0): Boolean {
        if (depth > MAX_DEPTH) return false
        val type = action.getNameAsString(COSName.S) ?: return false
        if (type !in ALLOWED_ACTIONS) return false
        if (type == "Named" && action.getNameAsString(COSName.N) !in ALLOWED_NAMED) return false
        return when (val next = action.getDictionaryObject(COSName.NEXT)) {
            is COSDictionary -> actionAllowed(next, depth + 1)
            is COSArray -> (0 until next.size()).all { (next.getObject(it) as? COSDictionary)?.let { a -> actionAllowed(a, depth + 1) } ?: true }
            else -> true
        }
    }

    // ------------------------------------------------------------------ pages and annotations

    /** The page's automatic actions and the annotations PDF/A forbids go; the rest are made printable. */
    private fun cleanPage(page: PDPage): Int {
        var removed = 0
        val dict = page.cosObject
        if (dict.containsKey(COSName.AA)) { dict.removeItem(COSName.AA); removed++ }
        val annots = dict.getDictionaryObject(COSName.ANNOTS) as? COSArray ?: return removed
        val kept = COSArray()
        for (k in 0 until annots.size()) {
            val base = annots.get(k)
            val annot = deref(base) as? COSDictionary ?: continue
            val subtype = annot.getNameAsString(COSName.SUBTYPE) ?: ""
            if (annot.containsKey(COSName.AA)) { annot.removeItem(COSName.AA); removed++ }
            // ISO 19005-2, 6.4.1: a widget (form field) has no A key at all, even an allowed action (review of F305).
            if (subtype == "Widget" && annot.containsKey(COSName.A)) { annot.removeItem(COSName.A); removed++ }
            (annot.getDictionaryObject(COSName.A) as? COSDictionary)?.let { if (!actionAllowed(it)) { annot.removeItem(COSName.A); removed++ } }
            if (subtype == "Popup") { kept.add(base); continue }
            val flags = annot.getInt(COSName.F, 0)
            val hidden = flags and (FLAG_HIDDEN or FLAG_NO_VIEW) != 0
            val ap = annot.getDictionaryObject(COSName.AP) as? COSDictionary
            val normal = ap?.getDictionaryObject(COSName.N)
            val rect = annot.getDictionaryObject(COSName.RECT) as? COSArray
            val zeroArea = rect == null || rect.toFloatArray().let { it.size < 4 || abs(it[2] - it[0]) < 0.01f || abs(it[3] - it[1]) < 0.01f }
            val needsLook = subtype != "Link" && !zeroArea
            if (subtype in FORBIDDEN_ANNOTATIONS || hidden || (needsLook && normal == null)) {
                removed++
                continue
            }
            annot.setInt(COSName.F, (flags or FLAG_PRINT) and (FLAG_INVISIBLE or FLAG_TOGGLE_NO_VIEW).inv())
            ap?.removeItem(COSName.D)
            ap?.removeItem(COSName.R)
            kept.add(base)
        }
        if (kept.size() != annots.size()) dict.setItem(COSName.ANNOTS, kept)
        return removed
    }

    /** What a page draws that matters for PDF/A, read from its content, forms, patterns, Type 3 glyphs and annotations. */
    private class PageScan {
        var cmyk = false
        var unreadable = false
        var badFonts = false
        /** Helvetica-like fonts without a font program, to replace with Liberation Sans. */
        val substitute: MutableSet<COSDictionary> = Collections.newSetFromMap(IdentityHashMap())
        val holders = HashSet<Pair<COSDictionary, COSName>>()
        val seen: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
    }

    private fun scanPage(page: PDPage, scan: PageScan) {
        val resources = page.resources
        val bytes = page.contents?.use { it.readBytes() } ?: ByteArray(0)
        groupCmyk(page.cosObject, scan)
        scanContent(bytes, resources?.cosObject, scan, 0)
        val annots = page.cosObject.getDictionaryObject(COSName.ANNOTS) as? COSArray ?: return
        for (k in 0 until annots.size()) {
            val annot = annots.getObject(k) as? COSDictionary ?: continue
            val normal = (annot.getDictionaryObject(COSName.AP) as? COSDictionary)?.getDictionaryObject(COSName.N) ?: continue
            val streams = when (normal) {
                is COSStream -> listOf(normal)
                is COSDictionary -> normal.values.mapNotNull { deref(it) as? COSStream }
                else -> emptyList()
            }
            streams.forEach { scanForm(it, null, scan, 1) }
        }
    }

    private fun scanForm(form: COSStream, inherited: COSDictionary?, scan: PageScan, depth: Int) {
        if (depth > MAX_DEPTH || !scan.seen.add(form)) return
        groupCmyk(form, scan)
        val resources = form.getDictionaryObject(COSName.RESOURCES) as? COSDictionary ?: inherited
        scanContent(form.createInputStream().use { it.readBytes() }, resources, scan, depth)
    }

    private fun groupCmyk(dict: COSDictionary, scan: PageScan) {
        val group = dict.getDictionaryObject(COSName.GROUP) as? COSDictionary ?: return
        if (dependsOnCmyk(group.getDictionaryObject(COSName.CS), null, 0)) scan.cmyk = true
    }

    private fun scanContent(bytes: ByteArray, resources: COSDictionary?, scan: PageScan, depth: Int) {
        if (depth > MAX_DEPTH) return
        val fonts = resources?.getDictionaryObject(COSName.FONT) as? COSDictionary
        val xobjects = resources?.getDictionaryObject(COSName.XOBJECT) as? COSDictionary
        // Every colour space, shading and pattern the resources offer (a conservative check: used or not).
        (resources?.getDictionaryObject(COSName.COLORSPACE) as? COSDictionary)?.let { spaces ->
            for (key in spaces.keySet()) if (key.name != "DefaultCMYK" && dependsOnCmyk(spaces.getDictionaryObject(key), resources, 0)) scan.cmyk = true
        }
        (resources?.getDictionaryObject(COSName.SHADING) as? COSDictionary)?.let { shadings ->
            for (key in shadings.keySet()) if (shadingCmyk(shadings.getDictionaryObject(key), resources)) scan.cmyk = true
        }
        (resources?.getDictionaryObject(COSName.PATTERN) as? COSDictionary)?.let { patterns ->
            for (key in patterns.keySet()) {
                when (val p = patterns.getDictionaryObject(key)) {
                    is COSStream -> scanForm(p, resources, scan, depth + 1)
                    is COSDictionary -> if (shadingCmyk(p.getDictionaryObject(COSName.SHADING), resources)) scan.cmyk = true
                    else -> Unit
                }
            }
        }
        val parser = PDFStreamParser(bytes)
        val operands = ArrayList<COSBase>()
        while (true) {
            val token = parser.parseNextToken() ?: break
            if (token is COSBase) { operands += token; continue }
            val op = token as? Operator ?: continue
            when (op.name) {
                "k", "K" -> if (!hasDefaultCmyk(resources)) scan.cmyk = true
                "cs", "CS" -> if (dependsOnCmyk(operands.lastOrNull(), resources, 0)) scan.cmyk = true
                "Tf" -> {
                    val name = operands.firstOrNull() as? COSName
                    val dict = name?.let { fonts?.getDictionaryObject(it) as? COSDictionary }
                    if (name != null && dict != null && fonts != null) {
                        scan.holders += fonts to name
                        checkFont(dict, scan, depth)
                    }
                }
                "Do" -> {
                    val name = operands.lastOrNull() as? COSName
                    when (val x = name?.let { xobjects?.getDictionaryObject(it) }) {
                        is COSStream -> when (x.getNameAsString(COSName.SUBTYPE)) {
                            "Form" -> scanForm(x, resources, scan, depth + 1)
                            "Image" -> if (dependsOnCmyk(x.getDictionaryObject(COSName.COLORSPACE), resources, 0)) scan.cmyk = true
                            else -> Unit
                        }
                        else -> Unit
                    }
                }
                "BI" -> {
                    val params = op.imageParameters
                    val cs = params?.getDictionaryObject(COSName.CS) ?: params?.getDictionaryObject(COSName.COLORSPACE)
                    if (cs != null && dependsOnCmyk(cs, resources, 0)) scan.cmyk = true
                }
            }
            operands.clear()
        }
    }

    private fun checkFont(dict: COSDictionary, scan: PageScan, depth: Int) {
        val font: PDFont = runCatching { PDFontFactory.createFont(dict) }.getOrNull() ?: run { scan.badFonts = true; return }
        when {
            font is PDType3Font -> {
                val charProcs = dict.getDictionaryObject(COSName.CHAR_PROCS) as? COSDictionary ?: return
                val own = dict.getDictionaryObject(COSName.RESOURCES) as? COSDictionary
                for (key in charProcs.keySet()) (charProcs.getDictionaryObject(key) as? COSStream)?.let { scanForm(it, own, scan, depth + 1) }
            }
            font is PDType0Font -> if (!font.descendantFont.isEmbedded) scan.badFonts = true
            font.isEmbedded -> Unit
            font is PDSimpleFont && helveticaLike(font) -> scan.substitute += dict
            else -> scan.badFonts = true
        }
    }

    /** Helvetica or Arial in its regular weight and slope, not embedded: Liberation Sans has the same widths. */
    internal fun helveticaLike(font: PDSimpleFont): Boolean {
        val name = (font.name ?: return false).substringAfter('+').lowercase().replace(Regex("[^a-z]"), "")
        if (name !in HELVETICA_LIKE) return false
        val descriptor = font.fontDescriptor
        if (descriptor != null && (descriptor.isForceBold || descriptor.isItalic || descriptor.fontWeight >= 600f)) return false
        return font.encoding != null
    }

    /** The font's own codes, given as WinAnsi plus differences (PDF/A's rule for non-symbolic TrueType fonts). */
    private fun winAnsiFor(encoding: Encoding?): Encoding {
        if (encoding == null || encoding is WinAnsiEncoding) return WinAnsiEncoding.INSTANCE
        val differences = COSArray()
        for (code in 0..255) {
            val name = encoding.getName(code)
            if (name == ".notdef") continue
            if (name != WinAnsiEncoding.INSTANCE.getName(code)) {
                differences.add(COSInteger.get(code.toLong()))
                differences.add(COSName.getPDFName(name))
            }
        }
        return if (differences.size() == 0) WinAnsiEncoding.INSTANCE else DictionaryEncoding(COSName.WIN_ANSI_ENCODING, differences)
    }

    private fun encodingKey(encoding: Encoding): String =
        if (encoding is DictionaryEncoding) encoding.differences.entries.sortedBy { it.key }.joinToString(",") { "${it.key}=${it.value}" } else "WinAnsi"

    private fun hasDefaultCmyk(resources: COSDictionary?): Boolean =
        (resources?.getDictionaryObject(COSName.COLORSPACE) as? COSDictionary)?.getDictionaryObject(COSName.getPDFName("DefaultCMYK")) != null

    private fun shadingCmyk(shading: COSBase?, resources: COSDictionary?): Boolean =
        (shading as? COSDictionary)?.let { dependsOnCmyk(it.getDictionaryObject(COSName.COLORSPACE), resources, 0) } ?: false

    /** True when the colour space [cs] is, or falls back to, device CMYK (PDF/A needs a CMYK output intent for that). */
    internal fun dependsOnCmyk(cs: COSBase?, resources: COSDictionary?, depth: Int): Boolean {
        if (depth > 8) return false
        return when (val space = deref(cs)) {
            is COSName -> when (space.name) {
                "DeviceCMYK", "CMYK" -> !hasDefaultCmyk(resources)
                "DeviceRGB", "RGB", "DeviceGray", "G", "Pattern" -> false
                else -> {
                    val named = (resources?.getDictionaryObject(COSName.COLORSPACE) as? COSDictionary)?.getDictionaryObject(space)
                    named != null && dependsOnCmyk(named, resources, depth + 1)
                }
            }
            is COSArray -> when ((space.getObject(0) as? COSName)?.name) {
                "Indexed", "I" -> dependsOnCmyk(space.getObject(1), resources, depth + 1)
                "Separation", "DeviceN" -> dependsOnCmyk(space.getObject(2), resources, depth + 1)
                "Pattern" -> space.size() > 1 && dependsOnCmyk(space.getObject(1), resources, depth + 1)
                else -> false
            }
            else -> false
        }
    }

    /**
     * Replaces [page]'s content with a picture of it as displayed (crop box, /Rotate kept, so links still land in the
     * right place). Annotations other than links are part of the picture and are removed.
     */
    private fun rasterisePage(doc: PDDocument, page: PDPage, index: Int, draw: (Int, Bitmap) -> Unit, reuse: Bitmap?): Bitmap {
        val shape = PdfAnnotateTools.Shape.of(page)
        val scale = min(RASTER_DPI / 72f, RASTER_MAX_SIDE / max(shape.displayWidth, shape.displayHeight).coerceAtLeast(1f))
        val w = (shape.displayWidth * scale).roundToInt().coerceAtLeast(1)
        val h = (shape.displayHeight * scale).roundToInt().coerceAtLeast(1)
        val bitmap = reuse?.takeIf { it.width == w && it.height == h } ?: createBitmap(w, h).also { reuse?.recycle() }
        bitmap.eraseColor(Color.WHITE)
        draw(index, bitmap)
        val buffer = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, RASTER_JPEG_QUALITY, buffer)
        val image = JPEGFactory.createFromByteArray(doc, buffer.toByteArray())
        // The unit square of the picture, its top edge at the top of the page as shown.
        val (ox, oy) = shape.toUser(0f, 1f)
        val (ux, uy) = shape.toUser(1f, 1f)
        val (vx, vy) = shape.toUser(0f, 0f)
        page.resources = PDResources()
        page.cosObject.removeItem(COSName.GROUP)
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.OVERWRITE, true).use { cs ->
            cs.drawImage(image, Matrix(ux - ox, uy - oy, vx - ox, vy - oy, ox, oy))
        }
        val annots = page.cosObject.getDictionaryObject(COSName.ANNOTS) as? COSArray
        if (annots != null) {
            val links = COSArray()
            for (k in 0 until annots.size()) {
                val a = annots.getObject(k) as? COSDictionary ?: continue
                if (a.getNameAsString(COSName.SUBTYPE) == "Link" || a.getNameAsString(COSName.SUBTYPE) == "Popup") links.add(annots.get(k))
            }
            page.cosObject.setItem(COSName.ANNOTS, links)
        }
        return bitmap
    }

    /** Form fields whose widgets all went with pictured pages leave the form; returns how many. */
    private fun pruneForm(doc: PDDocument): Int {
        val form = doc.documentCatalog.cosObject.getDictionaryObject(COSName.ACRO_FORM) as? COSDictionary ?: return 0
        val fields = form.getDictionaryObject(COSName.FIELDS) as? COSArray ?: return 0
        val onPages: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
        doc.pages.forEach { p -> (p.cosObject.getDictionaryObject(COSName.ANNOTS) as? COSArray)?.forEach { a -> deref(a)?.let(onPages::add) } }
        var removed = 0
        fun keep(field: COSDictionary, depth: Int): Boolean {
            if (depth > MAX_DEPTH) return true
            val kids = field.getDictionaryObject(COSName.KIDS) as? COSArray ?: return field in onPages
            val left = COSArray()
            for (k in 0 until kids.size()) {
                val kid = kids.getObject(k) as? COSDictionary ?: continue
                val isField = kid.containsKey(COSName.T) || kid.containsKey(COSName.KIDS)
                if (if (isField) keep(kid, depth + 1) else kid in onPages) left.add(kids.get(k))
            }
            if (left.size() != kids.size()) field.setItem(COSName.KIDS, left)
            return left.size() > 0
        }
        val left = COSArray()
        for (k in 0 until fields.size()) {
            val field = fields.getObject(k) as? COSDictionary ?: continue
            if (keep(field, 0)) left.add(fields.get(k)) else removed++
        }
        if (left.size() != fields.size()) form.setItem(COSName.FIELDS, left)
        return removed
    }

    // ------------------------------------------------------------------ object fixes

    /** Walks every object reachable from the trailer and applies the small PDF/A fixes listed on the object. */
    private fun fixObjects(doc: PDDocument) {
        val seen: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
        val stack = ArrayDeque<COSBase>()
        stack.addLast(doc.documentCatalog.cosObject)
        doc.documentInformation?.cosObject?.let(stack::addLast)
        while (stack.isNotEmpty()) {
            val item = deref(stack.removeLast()) ?: continue
            if (!seen.add(item)) continue
            when (item) {
                is COSArray -> for (k in 0 until item.size()) item.get(k)?.let(stack::addLast)
                is COSDictionary -> {
                    fixDictionary(item)
                    for (value in item.values) value?.let(stack::addLast)
                }
                else -> Unit
            }
        }
    }

    private fun fixDictionary(dict: COSDictionary) {
        if (dict is COSStream) {
            dict.removeItem(COSName.F)
            dict.removeItem(COSName.getPDFName("FFilter"))
            dict.removeItem(COSName.getPDFName("FDecodeParms"))
            when (dict.getNameAsString(COSName.SUBTYPE)) {
                "Image" -> {
                    if (dict.getBoolean(COSName.INTERPOLATE, false)) dict.setBoolean(COSName.INTERPOLATE, false)
                    dict.removeItem(COSName.getPDFName("Alternates"))
                    dict.removeItem(COSName.getPDFName("OPI"))
                }
                "Form" -> {
                    dict.removeItem(COSName.getPDFName("OPI"))
                    dict.removeItem(COSName.getPDFName("Ref"))
                }
            }
            recompressLzw(dict)
        } else {
            val isGState = dict.getNameAsString(COSName.TYPE) == "ExtGState" ||
                (dict.containsKey(COSName.getPDFName("TR")) && dict.keySet().all { it.name in GSTATE_KEYS })
            if (isGState) {
                dict.removeItem(COSName.getPDFName("TR"))
                val tr2 = dict.getDictionaryObject(COSName.getPDFName("TR2"))
                if (tr2 != null && (tr2 as? COSName)?.name != "Default") dict.setItem(COSName.getPDFName("TR2"), COSName.getPDFName("Default"))
            }
        }
    }

    /** LZW is not allowed in PDF/A-2: such a stream is decoded and stored with Flate (only for plain data filters). */
    private fun recompressLzw(stream: COSStream) {
        val filters = when (val f = stream.getDictionaryObject(COSName.FILTER)) {
            is COSName -> listOf(f)
            is COSArray -> (0 until f.size()).mapNotNull { f.getObject(it) as? COSName }
            else -> return
        }
        if (filters.none { it == LZW || it.name == "LZW" }) return
        if (!filters.all { it.name in SIMPLE_FILTERS }) return
        val data = runCatching { stream.createInputStream().use { it.readBytes() } }.getOrNull() ?: return
        stream.removeItem(COSName.DECODE_PARMS)
        stream.removeItem(COSName.getPDFName("DP"))
        stream.createOutputStream(COSName.FLATE_DECODE).use { it.write(data) }
    }

    // ------------------------------------------------------------------ identity: output intent, metadata, ID

    private fun writeIdentity(doc: PDDocument, producer: String, now: Calendar) {
        val catalog = doc.documentCatalog
        // ISO 19005-2, 6.1.2: the header says 1.0 to 1.7. A PDF 2.0 source kept "%PDF-2.0" (review of F305);
        // setVersion refuses to go down, so the header and the catalogue's own entry are set directly.
        if (doc.document.version > 1.7f) doc.document.version = 1.7f
        catalog.cosObject.getNameAsString(COSName.VERSION)?.toFloatOrNull()?.let { if (it > 1.7f) catalog.cosObject.removeItem(COSName.VERSION) }
        // One output intent, sRGB: other intents (a CMYK press profile from PDF/X) would conflict with it.
        val intent = PDOutputIntent(doc, ByteArrayInputStream(srgbIccProfile()))
        intent.info = "sRGB IEC61966-2.1"
        intent.outputCondition = "sRGB IEC61966-2.1"
        intent.outputConditionIdentifier = "sRGB IEC61966-2.1"
        intent.registryName = "http://www.color.org"
        intent.destOutputIntent?.setInt(COSName.N, 3)
        catalog.cosObject.setItem(COSName.OUTPUT_INTENTS, COSArray().apply { add(intent) })

        // The document information and the XMP say the same things (PDF/A checks they agree).
        val info = doc.documentInformation
        val dict = info.cosObject
        dict.removeItem(COSName.TRAPPED)
        for (key in listOf(COSName.TITLE, COSName.AUTHOR, COSName.SUBJECT, COSName.KEYWORDS, COSName.CREATOR)) {
            val raw = dict.getString(key) ?: continue
            val clean = xmlSafe(raw).trim()
            if (clean.isEmpty()) dict.removeItem(key) else if (clean != raw) dict.setString(key, clean)
        }
        info.producer = xmlSafe(producer)
        val created = runCatching { info.creationDate }.getOrNull() ?: now
        info.creationDate = created
        info.modificationDate = now
        doc.documentInformation = info

        val documentId = UUID.nameUUIDFromBytes(digest(doc, now))
        val instanceId = UUID.randomUUID()
        val xmp = xmpPacket(
            title = info.title, author = info.author, subject = info.subject, keywords = info.keywords,
            creatorTool = info.creator, producer = info.producer, created = created, modified = now,
            documentId = documentId, instanceId = instanceId
        )
        val metadata = PDMetadata(doc)
        metadata.importXMPMetadata(xmp)
        catalog.metadata = metadata

        // A document ID: the first part kept when the file has one, the second new for this version.
        val oldId = (doc.document.trailer.getDictionaryObject(COSName.ID) as? COSArray)?.getObject(0) as? COSString
        val first = oldId?.bytes?.takeIf { it.isNotEmpty() } ?: uuidBytes(documentId)
        doc.document.trailer.setItem(COSName.ID, COSArray().apply { add(COSString(first)); add(COSString(uuidBytes(instanceId))) })
    }

    private fun digest(doc: PDDocument, now: Calendar): ByteArray = MessageDigest.getInstance("MD5").run {
        update((doc.documentInformation.title ?: "").toByteArray())
        update(doc.numberOfPages.toString().toByteArray())
        update(now.timeInMillis.toString().toByteArray())
        digest()
    }

    private fun uuidBytes(id: UUID): ByteArray = ByteBuffer.allocate(16).putLong(id.mostSignificantBits).putLong(id.leastSignificantBits).array()

    /** [text] without characters XML 1.0 cannot carry (control characters, unpaired surrogates). */
    internal fun xmlSafe(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                Character.isHighSurrogate(c) && i + 1 < text.length && Character.isLowSurrogate(text[i + 1]) -> { out.append(c).append(text[i + 1]); i++ }
                Character.isSurrogate(c) -> Unit
                c == '\t' || c == '\n' || c == '\r' -> out.append(c)
                c < ' ' || c == '￾' || c == '￿' -> Unit
                else -> out.append(c)
            }
            i++
        }
        return out.toString()
    }

    private fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** An XMP date with the time zone of [calendar], the same instant the document information holds. */
    internal fun xmpDate(calendar: Calendar): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = calendar.timeZone }
        val offsetMinutes = (calendar.get(Calendar.ZONE_OFFSET) + calendar.get(Calendar.DST_OFFSET)) / 60_000
        val zone = if (offsetMinutes == 0) "Z" else String.format(Locale.US, "%s%02d:%02d", if (offsetMinutes < 0) "-" else "+", abs(offsetMinutes) / 60, abs(offsetMinutes) % 60)
        return format.format(calendar.time) + zone
    }

    internal fun xmpPacket(
        title: String?, author: String?, subject: String?, keywords: String?, creatorTool: String?, producer: String?,
        created: Calendar, modified: Calendar, documentId: UUID, instanceId: UUID
    ): ByteArray {
        val sb = StringBuilder()
        sb.append("<?xpacket begin=\"").append('\uFEFF').append("\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>\n")
        sb.append("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">\n")
        sb.append(" <rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">\n")
        sb.append("  <rdf:Description rdf:about=\"\"\n")
        sb.append("    xmlns:pdfaid=\"http://www.aiim.org/pdfa/ns/id/\"\n")
        sb.append("    xmlns:dc=\"http://purl.org/dc/elements/1.1/\"\n")
        sb.append("    xmlns:xmp=\"http://ns.adobe.com/xap/1.0/\"\n")
        sb.append("    xmlns:pdf=\"http://ns.adobe.com/pdf/1.3/\"\n")
        sb.append("    xmlns:xmpMM=\"http://ns.adobe.com/xap/1.0/mm/\">\n")
        sb.append("   <pdfaid:part>2</pdfaid:part>\n")
        sb.append("   <pdfaid:conformance>B</pdfaid:conformance>\n")
        sb.append("   <dc:format>application/pdf</dc:format>\n")
        title?.takeIf { it.isNotEmpty() }?.let { sb.append("   <dc:title><rdf:Alt><rdf:li xml:lang=\"x-default\">${escape(it)}</rdf:li></rdf:Alt></dc:title>\n") }
        author?.takeIf { it.isNotEmpty() }?.let { sb.append("   <dc:creator><rdf:Seq><rdf:li>${escape(it)}</rdf:li></rdf:Seq></dc:creator>\n") }
        subject?.takeIf { it.isNotEmpty() }?.let { sb.append("   <dc:description><rdf:Alt><rdf:li xml:lang=\"x-default\">${escape(it)}</rdf:li></rdf:Alt></dc:description>\n") }
        keywords?.takeIf { it.isNotEmpty() }?.let { sb.append("   <pdf:Keywords>${escape(it)}</pdf:Keywords>\n") }
        producer?.takeIf { it.isNotEmpty() }?.let { sb.append("   <pdf:Producer>${escape(it)}</pdf:Producer>\n") }
        creatorTool?.takeIf { it.isNotEmpty() }?.let { sb.append("   <xmp:CreatorTool>${escape(it)}</xmp:CreatorTool>\n") }
        sb.append("   <xmp:CreateDate>${xmpDate(created)}</xmp:CreateDate>\n")
        sb.append("   <xmp:ModifyDate>${xmpDate(modified)}</xmp:ModifyDate>\n")
        sb.append("   <xmp:MetadataDate>${xmpDate(modified)}</xmp:MetadataDate>\n")
        sb.append("   <xmpMM:DocumentID>uuid:$documentId</xmpMM:DocumentID>\n")
        sb.append("   <xmpMM:InstanceID>uuid:$instanceId</xmpMM:InstanceID>\n")
        sb.append("  </rdf:Description>\n")
        sb.append(" </rdf:RDF>\n")
        sb.append("</x:xmpmeta>\n")
        // Room for an editor to grow the packet in place, as the XMP specification suggests.
        repeat(20) { sb.append(" ".repeat(99)).append('\n') }
        sb.append("<?xpacket end=\"w\"?>")
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    // ------------------------------------------------------------------ the sRGB ICC profile

    /**
     * A small ICC version 2.1 display profile for sRGB, built here from the published sRGB definition (IEC 61966-2-1:
     * its primaries adapted to the D50 profile connection space, and its tone curve as a 1024-point table), so no
     * third-party profile file is bundled. Primaries: Bradford-adapted sRGB, as tabulated by B. Lindbloom.
     */
    fun srgbIccProfile(): ByteArray = SRGB_PROFILE.copyOf()

    private val SRGB_PROFILE: ByteArray by lazy { buildSrgbProfile() }

    private fun buildSrgbProfile(): ByteArray {
        fun s15(v: Double) = (v * 65536.0).roundToInt()
        fun xyz(x: Double, y: Double, z: Double): ByteArray = ByteBuffer.allocate(20).put("XYZ ".toByteArray()).putInt(0).putInt(s15(x)).putInt(s15(y)).putInt(s15(z)).array()
        fun desc(text: String): ByteArray {
            val ascii = text.toByteArray(Charsets.US_ASCII)
            val b = ByteBuffer.allocate(4 + 4 + 4 + ascii.size + 1 + 4 + 4 + 2 + 1 + 67)
            b.put("desc".toByteArray()).putInt(0).putInt(ascii.size + 1).put(ascii).put(0).putInt(0).putInt(0).putShort(0).put(0)
            return b.array()
        }
        fun text(t: String): ByteArray {
            val ascii = t.toByteArray(Charsets.US_ASCII)
            return ByteBuffer.allocate(8 + ascii.size + 1).put("text".toByteArray()).putInt(0).put(ascii).put(0).array()
        }
        val points = 1024
        val curve = ByteBuffer.allocate(12 + points * 2).put("curv".toByteArray()).putInt(0).putInt(points)
        for (i in 0 until points) {
            val v = i / (points - 1.0)
            val linear = if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
            curve.putShort((linear * 65535.0).roundToInt().coerceIn(0, 65535).toShort())
        }
        val tags = listOf(
            "desc" to desc("sRGB IEC61966-2.1 (ScanAnyTime)"),
            "cprt" to text("No copyright claimed. Made by ScanAnyTime from the sRGB definition (IEC 61966-2-1)."),
            "wtpt" to xyz(0.9642, 1.0, 0.8249),
            "rXYZ" to xyz(0.4360747, 0.2225045, 0.0139322),
            "gXYZ" to xyz(0.3850649, 0.7168786, 0.0971045),
            "bXYZ" to xyz(0.1430804, 0.0606169, 0.7141733),
            "rTRC" to curve.array()
        )
        // gTRC and bTRC share rTRC's data, as the ICC format allows.
        val entries = tags.size + 2
        var offset = 128 + 4 + entries * 12
        val table = ByteBuffer.allocate(4 + entries * 12).putInt(entries)
        val body = ByteArrayOutputStream()
        var curveOffset = 0
        for ((sig, data) in tags) {
            table.put(sig.toByteArray()).putInt(offset).putInt(data.size)
            if (sig == "rTRC") curveOffset = offset
            body.write(data)
            var padded = data.size
            while (padded % 4 != 0) { body.write(0); padded++ }
            offset += padded
        }
        for (sig in listOf("gTRC", "bTRC")) table.put(sig.toByteArray()).putInt(curveOffset).putInt(tags.last().second.size)
        val size = offset
        val header = ByteBuffer.allocate(128)
        header.putInt(size)                                   // 0: profile size
        header.putInt(0)                                      // 4: preferred CMM
        header.putInt(0x02100000)                             // 8: version 2.1
        header.put("mntr".toByteArray())                      // 12: display device profile
        header.put("RGB ".toByteArray())                      // 16: data colour space
        header.put("XYZ ".toByteArray())                      // 20: profile connection space
        header.putShort(2026).putShort(1).putShort(1)         // 24: date and time created
        header.putShort(0).putShort(0).putShort(0)
        header.put("acsp".toByteArray())                      // 36: profile file signature
        header.putInt(0)                                      // 40: primary platform
        header.putInt(0)                                      // 44: flags
        header.putInt(0)                                      // 48: device manufacturer
        header.putInt(0)                                      // 52: device model
        header.putLong(0)                                     // 56: device attributes
        header.putInt(0)                                      // 64: rendering intent: perceptual
        header.putInt(s15(0.9642)).putInt(s15(1.0)).putInt(s15(0.8249)) // 68: illuminant D50
        header.putInt(0)                                      // 80: creator
        val out = ByteArrayOutputStream(size)
        out.write(header.array())
        out.write(table.array())
        out.write(body.toByteArray())
        return out.toByteArray().also { check(it.size == size) }
    }

    private fun deref(base: COSBase?): COSBase? = if (base is COSObject) base.getObject() else base
}
