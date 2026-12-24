package com.example.scanpro.imaging

import android.content.Context
import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.userRequire
import com.tom_roush.pdfbox.contentstream.PDContentStream
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDNonTerminalField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDSignatureField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.RandomAccessFile

/**
 * Remove hidden data (N7): finds what a PDF carries besides its visible pages (document details and XMP metadata,
 * attached files, scripts, hidden layers, comments, typed form answers, page thumbnails, editing-program data and the
 * earlier versions an incremental save leaves behind), counts each kind, and removes the kinds the person ticks.
 *
 * The result is always written in full, never as an incremental update, so the earlier versions kept at the end of
 * the file are dropped whatever is ticked. A protected PDF is refused here: the tools screen unlocks it into a working
 * copy first and locks the result again with the same password (F260), so nothing is ever saved less protected.
 */
object PdfSanitiseTools {

    /** What can be removed, in the order the page lists it. */
    enum class Category { METADATA, ATTACHMENTS, SCRIPTS, LINKS, HIDDEN_LAYERS, COMMENTS, FORM_DATA, THUMBNAILS, PIECE_INFO }

    /** Ticked by default: invisible to the reader and never part of what the PDF is for. */
    val DEFAULT_ON: Set<Category> = setOf(
        Category.METADATA, Category.ATTACHMENTS, Category.SCRIPTS, Category.HIDDEN_LAYERS, Category.THUMBNAILS, Category.PIECE_INFO
    )

    /**
     * What a scan found: a count per kind, how many earlier versions the file still holds, and how many digital
     * signatures it carries (saving the file afresh makes them no longer valid, so the page warns first).
     */
    data class Findings(
        val counts: Map<Category, Int>,
        val earlierVersions: Int,
        val pageCount: Int,
        val signatures: Int = 0,
        /** T24: up to [MAX_EXAMPLES] real values per kind, so the person sees what goes ("Author: J. Smith"). */
        val examples: Map<Category, List<Example>> = emptyMap()
    ) {
        fun count(category: Category) = counts[category] ?: 0
        fun examples(category: Category): List<Example> = examples[category].orEmpty()
    }

    /**
     * One value found in the file. [key] is the Info entry's name for document details ("Author", "Creator"), which the
     * screen names in the phone's language when it knows it; empty for other kinds, where [value] says it all.
     */
    data class Example(val key: String, val value: String)

    /** Examples shown per kind, and how long each value may be before it is cut with an ellipsis. */
    const val MAX_EXAMPLES = 3
    private const val MAX_EXAMPLE_CHARS = 40

    private val JAVASCRIPT = COSName.getPDFName("JavaScript")
    private val EMBEDDED_FILES = COSName.getPDFName("EmbeddedFiles")
    private val LAUNCH = COSName.getPDFName("Launch")
    private val PIECE_INFO = COSName.getPDFName("PieceInfo")
    private val RICH_VALUE = COSName.getPDFName("RV")
    private val THUMB = COSName.getPDFName("Thumb")
    private val AF = COSName.getPDFName("AF")
    private val COLLECTION = COSName.getPDFName("Collection")
    private val XFA = COSName.getPDFName("XFA")
    private val OCMD = COSName.getPDFName("OCMD")
    private val BASE_STATE = COSName.getPDFName("BaseState")
    private val ORDER = COSName.getPDFName("Order")
    private val RB_GROUPS = COSName.getPDFName("RBGroups")
    private val LOCKED = COSName.getPDFName("Locked")
    private val CONFIGS = COSName.getPDFName("Configs")
    private val ON = COSName.getPDFName("ON")
    private val OFF = COSName.getPDFName("OFF")
    private val ALL_ON = COSName.getPDFName("AllOn")
    private val ANY_ON = COSName.getPDFName("AnyOn")
    private val NEXT = COSName.getPDFName("Next")
    private val LINK = COSName.getPDFName("Link")
    private val POPUP = COSName.getPDFName("Popup")
    private val LINK_ACTIONS = setOf("URI", "GoToR", "GoToE", "SubmitForm", "ImportData").map(COSName::getPDFName).toSet()
    // JavaScript and Launch, plus the media actions that can run scripts or programs (C14).
    private val SCRIPT_ACTIONS = setOf(JAVASCRIPT, LAUNCH, COSName.getPDFName("Rendition"), COSName.getPDFName("RichMediaExecute"))

    /** Annotation kinds that are comments (mark-up a reviewer adds), not links, form widgets or attachments. */
    private val COMMENT_SUBTYPES = setOf(
        "Text", "FreeText", "Line", "Square", "Circle", "Polygon", "PolyLine", "Highlight", "Underline", "Squiggly",
        "StrikeOut", "Stamp", "Caret", "Ink", "Sound", "Redact"
    )

    // ---- Reading ---------------------------------------------------------------------------------------------------

    /** Scans [uri] for hidden data; a protected PDF is refused with a message. */
    suspend fun inspect(context: Context, uri: Uri): Findings = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "sanitise_scan_${UUID.randomUUID()}.pdf")
        try {
            val versions = earlierVersions(temp)
            PdfToolsEngine.loadPdf(temp).use { doc ->
                requireOpen(doc)
                Findings(scan(doc), versions, doc.numberOfPages, signatureCount(doc), runCatching { examples(doc) }.getOrDefault(emptyMap()))
            }
        } finally {
            temp.delete()
        }
    }

    /** Signed signature fields: any change saved to the file breaks them, whatever is removed. */
    internal fun signatureCount(doc: PDDocument): Int = runCatching { doc.signatureDictionaries.size }.getOrDefault(0)

    /** An owner password (restrictions) is refused too: removing data must not quietly drop the restrictions. */
    private fun requireOpen(doc: PDDocument) = userRequire(!doc.isEncrypted, R.string.sanitise_err_protected)

    /** How many each kind [doc] holds. */
    internal fun scan(doc: PDDocument): Map<Category, Int> {
        val counts = Category.values().associateWith { 0 }.toMutableMap()
        val catalog = doc.documentCatalog.cosObject
        // Document details: every filled entry of the Info dictionary, plus each XMP packet.
        val info = doc.documentInformation.cosObject
        counts[Category.METADATA] = info.keySet().count { key -> info.getDictionaryObject(key).let { it != null && !(it is COSString && it.string.isBlank()) } } +
            (if (catalog.containsKey(COSName.METADATA)) 1 else 0) +
            doc.pages.count { it.cosObject.containsKey(COSName.METADATA) } +
            xObjectsWithMetadata(doc).size +
            jpegsWithPersonalData(doc).size
        val names = catalog.getCOSDictionary(COSName.NAMES)
        counts[Category.ATTACHMENTS] = nameTreeSize(names?.getCOSDictionary(EMBEDDED_FILES)) +
            doc.pages.sumOf { page -> annotations(page).count { it.getCOSName(COSName.SUBTYPE)?.name == "FileAttachment" } } +
            associatedFileHolders(doc).size
        var scripts = nameTreeSize(names?.getCOSDictionary(JAVASCRIPT))
        var links = 0
        forEachAction(doc) { action ->
            if (holds(action, SCRIPT_ACTIONS)) scripts++ else if (holds(action, LINK_ACTIONS)) links++
        }
        // An XFA form carries its own scripts (C03).
        if (catalog.getCOSDictionary(COSName.ACRO_FORM)?.containsKey(XFA) == true) scripts++
        counts[Category.SCRIPTS] = scripts
        counts[Category.LINKS] = links
        counts[Category.HIDDEN_LAYERS] = hiddenGroups(doc).size
        counts[Category.COMMENTS] = doc.pages.sumOf { page -> annotations(page).count { it.getCOSName(COSName.SUBTYPE)?.name in COMMENT_SUBTYPES } }
        val form = catalog.getCOSDictionary(COSName.ACRO_FORM)
        counts[Category.FORM_DATA] = (doc.documentCatalog.acroForm?.fieldTree?.count { it !is PDNonTerminalField && it !is PDSignatureField && hasValue(it) } ?: 0) +
            (if (form?.containsKey(XFA) == true) 1 else 0)
        counts[Category.THUMBNAILS] = doc.pages.count { it.cosObject.containsKey(THUMB) }
        counts[Category.PIECE_INFO] = (if (catalog.containsKey(PIECE_INFO)) 1 else 0) + doc.pages.count { it.cosObject.containsKey(PIECE_INFO) } +
            placedObjects(doc).count { it.containsKey(PIECE_INFO) }
        return counts
    }

    /** T24: a few real values for each kind that has readable ones; only shown on the screen, never written anywhere. */
    internal fun examples(doc: PDDocument): Map<Category, List<Example>> {
        fun clip(text: String): String {
            val flat = text.replace(Regex("\\s+"), " ").trim()
            return if (flat.length <= MAX_EXAMPLE_CHARS) flat else flat.take(MAX_EXAMPLE_CHARS - 1).trimEnd() + "\u2026"
        }
        val found = LinkedHashMap<Category, MutableList<Example>>()
        fun add(category: Category, key: String, value: String?) {
            val text = value?.let(::clip).orEmpty()
            if (text.isEmpty()) return
            val list = found.getOrPut(category) { mutableListOf() }
            if (list.size < MAX_EXAMPLES && list.none { it.key == key && it.value == text }) list += Example(key, text)
        }
        // Document details: the people and programs first, as they say most about where the file came from.
        val info = doc.documentInformation.cosObject
        val order = listOf("Author", "Creator", "Producer", "Title", "Subject", "Keywords")
        val keys = info.keySet().map { it.name }.sortedBy { order.indexOf(it).let { i -> if (i < 0) order.size else i } }
        for (key in keys) {
            if (key in setOf("CreationDate", "ModDate", "Trapped")) continue
            (info.getDictionaryObject(COSName.getPDFName(key)) as? COSString)?.let { add(Category.METADATA, key, it.string) }
        }
        // Attachments: their file names.
        fun names(node: COSDictionary?, depth: Int = 0) {
            if (node == null || depth > 8) return
            node.getCOSArray(COSName.NAMES)?.let { array ->
                for (i in 0 until array.size() step 2) (array.getObject(i) as? COSString)?.let { add(Category.ATTACHMENTS, "", it.string) }
            }
            val kids = node.getCOSArray(COSName.KIDS) ?: return
            for (i in 0 until kids.size()) names(kids.getObject(i) as? COSDictionary, depth + 1)
        }
        names(doc.documentCatalog.cosObject.getCOSDictionary(COSName.NAMES)?.getCOSDictionary(EMBEDDED_FILES))
        for (page in doc.pages) for (annotation in annotations(page)) {
            when (annotation.getCOSName(COSName.SUBTYPE)?.name) {
                "FileAttachment" -> (annotation.getDictionaryObject(COSName.getPDFName("FS")) as? COSDictionary)?.let { fs ->
                    add(Category.ATTACHMENTS, "", (fs.getDictionaryObject(COSName.UF) as? COSString)?.string ?: fs.getString(COSName.F))
                }
                in COMMENT_SUBTYPES -> add(Category.COMMENTS, "", annotation.getString(COSName.CONTENTS))
            }
        }
        // Links: where they go.
        forEachAction(doc) { action -> if (action.getCOSName(COSName.S)?.name == "URI") add(Category.LINKS, "", action.getString(COSName.URI)) }
        // Hidden layers: their names.
        hiddenGroups(doc).forEach { add(Category.HIDDEN_LAYERS, "", it.getString(COSName.NAME)) }
        // Form data: "Field: value".
        doc.documentCatalog.acroForm?.fieldTree?.forEach { field ->
            if (field !is PDNonTerminalField && field !is PDSignatureField && hasValue(field)) {
                val value = runCatching { field.valueAsString }.getOrNull()
                if (!value.isNullOrBlank()) add(Category.FORM_DATA, field.partialName.orEmpty(), value)
            }
        }
        return found
    }

    /**
     * Earlier versions an incremental save left in [file]: one per extra end-of-file marker. A linearised ("fast web
     * view") file has a second marker of its own, which is not a version.
     */
    internal fun earlierVersions(file: File): Int {
        val marker = "%%EOF".toByteArray(Charsets.ISO_8859_1)
        var found = 0
        // Read in chunks (a 200 MB scan read whole ran out of memory, review of F302); the last few bytes of each
        // chunk are kept in front of the next, so a marker split across two chunks is still found, and found once.
        file.inputStream().use { input ->
            val window = ByteArray(EOF_CHUNK + marker.size - 1)
            var kept = 0
            while (true) {
                val read = input.read(window, kept, EOF_CHUNK)
                if (read <= 0) break
                val end = kept + read
                var i = 0
                outer@ while (i <= end - marker.size) {
                    for (k in marker.indices) if (window[i + k] != marker[k]) { i++; continue@outer }
                    found++
                    i += marker.size
                }
                val carryFrom = maxOf(i, end - (marker.size - 1))
                kept = end - carryFrom
                System.arraycopy(window, carryFrom, window, 0, kept)
            }
        }
        val head = RandomAccessFile(file, "r").use { raf ->
            val bytes = ByteArray(minOf(raf.length(), 1024L).toInt())
            raf.readFully(bytes)
            String(bytes, Charsets.ISO_8859_1)
        }
        val linearised = head.contains("/Linearized")
        return (found - 1 - (if (linearised) 1 else 0)).coerceAtLeast(0)
    }

    private const val EOF_CHUNK = 64 * 1024

    /**
     * Pictures and drawn forms that carry an XMP packet of their own (the creator tool, dates and edit history a
     * layout program writes into each placed image; review of F302): found through the pages' resources, inside forms,
     * and in the looks of annotations. Each one once; a damaged file that loops is cut off by the seen-set.
     */
    private fun xObjectsWithMetadata(doc: PDDocument): List<COSStream> =
        placedObjects(doc).filterIsInstance<COSStream>().filter { it.containsKey(COSName.METADATA) }

    /**
     * Every picture, drawn form and font a page, form or annotation look reaches (R104: PieceInfo is written onto these
     * by layout programs too): each once, through the resources inherited from the page tree as well.
     */
    private fun placedObjects(doc: PDDocument): List<COSDictionary> {
        val found = ArrayList<COSDictionary>()
        val seen = Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>())
        fun resources(res: COSDictionary?, depth: Int) {
            if (res == null || depth > 12 || !seen.add(res)) return
            (res.getDictionaryObject(COSName.FONT) as? COSDictionary)?.let { fonts ->
                for (key in fonts.keySet()) {
                    val font = fonts.getDictionaryObject(key) as? COSDictionary ?: continue
                    if (seen.add(font)) found += font
                }
            }
            val xobjects = res.getDictionaryObject(COSName.XOBJECT) as? COSDictionary ?: return
            for (key in xobjects.keySet()) {
                val stream = xobjects.getDictionaryObject(key) as? COSStream ?: continue
                if (!seen.add(stream)) continue
                found += stream
                resources(stream.getDictionaryObject(COSName.RESOURCES) as? COSDictionary, depth + 1)
            }
        }
        fun appearance(base: COSBase?, depth: Int) {
            when (base) {
                is COSStream -> if (seen.add(base)) {
                    found += base
                    resources(base.getDictionaryObject(COSName.RESOURCES) as? COSDictionary, depth + 1)
                }
                is COSDictionary -> if (depth < 3) base.keySet().forEach { appearance(base.getDictionaryObject(it), depth + 1) }
                else -> Unit
            }
        }
        for (page in doc.pages) {
            // Through PDPage, so resources inherited from the page tree are looked at too.
            resources(runCatching { page.resources?.cosObject }.getOrNull(), 0)
            annotations(page).forEach { annotation -> appearance(annotation.getDictionaryObject(COSName.AP), 0) }
        }
        return found
    }

    private fun hasValue(field: PDField): Boolean {
        val value = field.cosObject.getDictionaryObject(COSName.V) ?: return false
        return when (value) {
            is COSString -> value.string.isNotEmpty()
            is COSName -> value != COSName.Off
            is COSArray -> value.size() > 0
            else -> true
        }
    }

    private fun nameTreeSize(node: COSDictionary?, depth: Int = 0): Int {
        if (node == null || depth > 32) return 0
        val names = node.getCOSArray(COSName.NAMES)?.size()?.div(2) ?: 0
        val kids = node.getCOSArray(COSName.KIDS) ?: return names
        return names + (0 until kids.size()).sumOf { nameTreeSize(kids.getObject(it) as? COSDictionary, depth + 1) }
    }

    private fun annotations(page: PDPage): List<COSDictionary> {
        val array = page.cosObject.getCOSArray(COSName.ANNOTS) ?: return emptyList()
        return (0 until array.size()).mapNotNull { array.getObject(it) as? COSDictionary }
    }

    /** True when [action] or any action chained after it is one of [kinds]. */
    private fun holds(action: COSDictionary, kinds: Set<COSName>, depth: Int = 0): Boolean {
        if (depth > 16) return false
        if (action.getCOSName(COSName.S) in kinds) return true
        return when (val next = action.getDictionaryObject(NEXT)) {
            is COSDictionary -> holds(next, kinds, depth + 1)
            is COSArray -> (0 until next.size()).any { (next.getObject(it) as? COSDictionary)?.let { a -> holds(a, kinds, depth + 1) } == true }
            else -> false
        }
    }

    /** Every action the document runs by itself or on a click, with a way to remove it from where it sits. */
    private fun forEachAction(doc: PDDocument, visit: (COSDictionary) -> Unit) = actionSlots(doc).forEach { visit(it.action) }

    /** Bookmarks looked at for actions, at most: guards against an outline that loops or is absurdly long. */
    private const val MAX_OUTLINE_ITEMS = 20_000

    private class ActionSlot(val owner: COSDictionary, val key: COSName, val action: COSDictionary, val annotation: COSDictionary?, val page: PDPage?)

    private fun actionSlots(doc: PDDocument): List<ActionSlot> {
        val slots = ArrayList<ActionSlot>()
        fun additional(owner: COSDictionary, annotation: COSDictionary?, page: PDPage?) {
            val aa = owner.getCOSDictionary(COSName.AA) ?: return
            for (key in aa.keySet().toList()) (aa.getDictionaryObject(key) as? COSDictionary)?.let { slots += ActionSlot(aa, key, it, annotation, page) }
        }
        val catalog = doc.documentCatalog.cosObject
        (catalog.getDictionaryObject(COSName.OPEN_ACTION) as? COSDictionary)?.let { slots += ActionSlot(catalog, COSName.OPEN_ACTION, it, null, null) }
        additional(catalog, null, null)
        for (page in doc.pages) {
            additional(page.cosObject, null, page)
            for (annotation in annotations(page)) {
                (annotation.getDictionaryObject(COSName.A) as? COSDictionary)?.let { slots += ActionSlot(annotation, COSName.A, it, annotation, page) }
                additional(annotation, annotation, page)
            }
        }
        // Bookmarks run actions too: a script or a launch hidden behind a heading (review of F302). Walked with a
        // seen-set and a cap, as a damaged outline can loop.
        val outlineSeen = Collections.newSetFromMap(IdentityHashMap<COSDictionary, Boolean>())
        val pending = ArrayDeque<COSDictionary>()
        (catalog.getDictionaryObject(COSName.OUTLINES) as? COSDictionary)?.let { pending += it }
        while (pending.isNotEmpty() && outlineSeen.size < MAX_OUTLINE_ITEMS) {
            val item = pending.removeFirst()
            if (!outlineSeen.add(item)) continue
            (item.getDictionaryObject(COSName.A) as? COSDictionary)?.let { slots += ActionSlot(item, COSName.A, it, null, null) }
            (item.getDictionaryObject(COSName.FIRST) as? COSDictionary)?.let { pending += it }
            (item.getDictionaryObject(COSName.NEXT) as? COSDictionary)?.let { pending += it }
        }
        // Fields that are not merged with their widget keep their own triggers (keystroke, format, calculate).
        val seen = Collections.newSetFromMap(IdentityHashMap<COSDictionary, Boolean>())
        doc.documentCatalog.pages.forEach { page -> annotations(page).forEach { seen += it } }
        doc.documentCatalog.acroForm?.fieldTree?.forEach { field -> if (seen.add(field.cosObject)) additional(field.cosObject, null, null) }
        return slots
    }

    /** The optional-content groups (layers) hidden when the PDF opens. */
    private fun hiddenGroups(doc: PDDocument): MutableSet<COSDictionary> {
        val hidden = Collections.newSetFromMap(IdentityHashMap<COSDictionary, Boolean>())
        val properties = doc.documentCatalog.cosObject.getCOSDictionary(COSName.OCPROPERTIES) ?: return hidden
        val all = dictionaries(properties.getCOSArray(COSName.OCGS))
        val config = properties.getCOSDictionary(COSName.D)
        if (config?.getCOSName(BASE_STATE) == OFF) {
            val on = dictionaries(config.getCOSArray(ON)).toIdentitySet()
            all.filterTo(hidden) { it !in on }
        } else {
            val known = all.toIdentitySet()
            dictionaries(config?.getCOSArray(OFF)).filterTo(hidden) { it in known }
        }
        return hidden
    }

    private fun dictionaries(array: COSArray?): List<COSDictionary> =
        if (array == null) emptyList() else (0 until array.size()).mapNotNull { array.getObject(it) as? COSDictionary }

    private fun List<COSDictionary>.toIdentitySet(): Set<COSDictionary> = Collections.newSetFromMap(IdentityHashMap<COSDictionary, Boolean>()).also { it.addAll(this) }

    /** True when content marked with [props] is hidden because its layer (or every layer a membership names) is off. */
    private fun isHidden(props: COSDictionary?, hidden: Set<COSDictionary>): Boolean {
        if (props == null) return false
        if (props in hidden) return true
        if (props.getCOSName(COSName.TYPE) != OCMD) return false
        val groups = when (val g = props.getDictionaryObject(COSName.OCGS)) {
            is COSDictionary -> listOf(g)
            is COSArray -> dictionaries(g)
            else -> return false
        }
        if (groups.isEmpty()) return false
        return when (props.getCOSName(COSName.P) ?: ANY_ON) {
            ALL_ON -> groups.any { it in hidden }
            ANY_ON -> groups.all { it in hidden }
            else -> false
        }
    }

    // ---- Removing --------------------------------------------------------------------------------------------------

    /** Removes the [chosen] kinds from [doc]; returns how many of each were removed (as [scan] counted them). */
    internal fun remove(doc: PDDocument, chosen: Set<Category>): Map<Category, Int> {
        val before = scan(doc)
        val catalog = doc.documentCatalog.cosObject
        val names = catalog.getCOSDictionary(COSName.NAMES)
        if (Category.METADATA in chosen) removeMetadata(doc)
        if (Category.ATTACHMENTS in chosen) {
            names?.removeItem(EMBEDDED_FILES)
            catalog.removeItem(AF)
            associatedFileHolders(doc).forEach { it.removeItem(AF) }
            catalog.removeItem(COLLECTION)
            removeAnnotations(doc) { it.getCOSName(COSName.SUBTYPE)?.name == "FileAttachment" }
        }
        // Hidden layers before scripts and comments: their annotations are looked at by layer, not by kind.
        if (Category.HIDDEN_LAYERS in chosen) removeHiddenLayers(doc)
        if (Category.SCRIPTS in chosen || Category.LINKS in chosen) {
            if (Category.SCRIPTS in chosen) {
                names?.removeItem(JAVASCRIPT)
                // The XFA form's scripts live in its XML; the plain form underneath stays (C03).
                catalog.getCOSDictionary(COSName.ACRO_FORM)?.removeItem(XFA)
            }
            val kinds = (if (Category.SCRIPTS in chosen) SCRIPT_ACTIONS else emptySet()) + (if (Category.LINKS in chosen) LINK_ACTIONS else emptySet())
            val deadLinks = Collections.newSetFromMap(IdentityHashMap<COSDictionary, Boolean>())
            for (slot in actionSlots(doc)) {
                if (!holds(slot.action, kinds)) continue
                slot.owner.removeItem(slot.key)
                // A link whose only job was that action is removed with it, not left as a dead area to tap.
                if (slot.key == COSName.A && slot.annotation?.getCOSName(COSName.SUBTYPE) == LINK) deadLinks += slot.annotation
            }
            catalog.getCOSDictionary(COSName.AA)?.let { if (it.size() == 0) catalog.removeItem(COSName.AA) }
            if (deadLinks.isNotEmpty()) removeAnnotations(doc) { it in deadLinks }
        }
        if (Category.COMMENTS in chosen) {
            val removed = Collections.newSetFromMap(IdentityHashMap<COSDictionary, Boolean>())
            removeAnnotations(doc) { (it.getCOSName(COSName.SUBTYPE)?.name in COMMENT_SUBTYPES).also { gone -> if (gone) removed += it } }
            // The pop-up windows of the removed comments (and orphaned ones) go too.
            removeAnnotations(doc) { annotation ->
                annotation.getCOSName(COSName.SUBTYPE) == POPUP &&
                    (annotation.getDictionaryObject(COSName.PARENT) as? COSDictionary).let { parent -> parent == null || parent in removed }
            }
        }
        if (Category.FORM_DATA in chosen) clearFormData(doc)
        if (Category.THUMBNAILS in chosen) doc.pages.forEach { it.cosObject.removeItem(THUMB) }
        if (Category.PIECE_INFO in chosen) {
            catalog.removeItem(PIECE_INFO)
            doc.pages.forEach { it.cosObject.removeItem(PIECE_INFO) }
            placedObjects(doc).forEach { it.removeItem(PIECE_INFO) }
        }
        if (names != null && names.size() == 0) catalog.removeItem(COSName.NAMES)
        val after = scan(doc)
        return chosen.associateWith { ((before[it] ?: 0) - (after[it] ?: 0)).coerceAtLeast(0) }
    }

    /**
     * Takes the annotations [drop] picks off every page and out of the form. In a tagged PDF the structure tree can still
     * point at them, so its references are cut too and each one is emptied: nothing of them is left in the saved copy.
     */
    private fun removeAnnotations(doc: PDDocument, drop: (COSDictionary) -> Boolean) {
        val gone = Collections.newSetFromMap(IdentityHashMap<COSDictionary, Boolean>())
        for (page in doc.pages) {
            val array = page.cosObject.getCOSArray(COSName.ANNOTS) ?: continue
            val kept = COSArray()
            var changed = false
            for (i in 0 until array.size()) {
                val annotation = array.getObject(i) as? COSDictionary
                if (annotation != null && drop(annotation)) { changed = true; gone += annotation } else kept.add(array.get(i))
            }
            if (changed) {
                if (kept.size() == 0) page.cosObject.removeItem(COSName.ANNOTS) else page.cosObject.setItem(COSName.ANNOTS, kept)
            }
        }
        // A removed widget must not linger in the form's field list.
        doc.documentCatalog.cosObject.getCOSDictionary(COSName.ACRO_FORM)?.let { form ->
            val onPages = Collections.newSetFromMap(IdentityHashMap<COSDictionary, Boolean>())
            doc.pages.forEach { page -> annotations(page).forEach { onPages += it } }
            prune(form.getCOSArray(COSName.FIELDS), onPages, drop)
        }
        if (gone.isEmpty()) return
        doc.documentCatalog.cosObject.getDictionaryObject(COSName.STRUCT_TREE_ROOT)?.let { PdfAnnotateTools.restructure(it, gone) }
        gone.forEach(PdfAnnotateTools::scrub)
    }

    private fun prune(fields: COSArray?, onPages: Set<COSDictionary>, drop: (COSDictionary) -> Boolean, depth: Int = 0) {
        if (fields == null || depth > 32) return
        var i = 0
        while (i < fields.size()) {
            val field = fields.getObject(i) as? COSDictionary
            if (field != null && field.getCOSName(COSName.SUBTYPE) == COSName.WIDGET && field !in onPages && drop(field)) fields.remove(i)
            else {
                prune(field?.getCOSArray(COSName.KIDS), onPages, drop, depth + 1)
                i++
            }
        }
    }

    /**
     * Everything "remove metadata" means, in one place so File info and this tool agree (C04, C15): the information
     * dictionary, the XMP packets of the document, pages, pictures and forms, and the Exif / IPTC / comment segments
     * inside embedded JPEG pictures (camera, date and GPS of the photo).
     */
    internal fun removeMetadata(doc: PDDocument) {
        doc.documentInformation = PDDocumentInformation()
        doc.documentCatalog.cosObject.removeItem(COSName.METADATA)
        doc.pages.forEach { it.cosObject.removeItem(COSName.METADATA) }
        xObjectsWithMetadata(doc).forEach { it.removeItem(COSName.METADATA) }
        for (image in jpegsWithPersonalData(doc)) {
            val stripped = runCatching { JpegSegments.strip(image.createRawInputStream().use { it.readBytes() }) }.getOrNull() ?: continue
            // Written back with the same filter: the dictionary (size, colour space, mask) is not touched.
            runCatching { image.createRawOutputStream().use { it.write(stripped) } }
        }
    }

    /** Pictures stored as plain JPEG whose file holds Exif, IPTC or comment segments. */
    private fun jpegsWithPersonalData(doc: PDDocument): List<COSStream> =
        placedObjects(doc).filterIsInstance<COSStream>().filter { stream ->
            stream.getCOSName(COSName.SUBTYPE)?.name == "Image" && isPlainJpeg(stream) &&
                runCatching { JpegSegments.hasPersonalData(stream.createRawInputStream().use(::readHead)) }.getOrDefault(false)
        }

    /** The first 256 KB of [input]: every segment before the picture data is in there; a scan need not read it all. */
    private fun readHead(input: InputStream): ByteArray {
        val buffer = ByteArray(256 * 1024)
        var filled = 0
        while (filled < buffer.size) {
            val n = input.read(buffer, filled, buffer.size - filled)
            if (n < 0) break
            filled += n
        }
        return buffer.copyOf(filled)
    }

    private fun isPlainJpeg(stream: COSStream): Boolean {
        val filter = stream.getDictionaryObject(COSName.FILTER)
        return filter == COSName.DCT_DECODE || (filter is COSArray && filter.size() == 1 && filter.getObject(0) == COSName.DCT_DECODE)
    }

    /** Pages, annotations, pictures and forms that hold a PDF 2.0 associated file (/AF), each once. */
    private fun associatedFileHolders(doc: PDDocument): List<COSDictionary> {
        val holders = ArrayList<COSDictionary>()
        for (page in doc.pages) {
            if (page.cosObject.containsKey(AF)) holders += page.cosObject
            annotations(page).filterTo(holders) { it.containsKey(AF) }
        }
        placedObjects(doc).filterTo(holders) { it.containsKey(AF) }
        return holders
    }

    /** Empties typed answers, ticks and choices, and drops an XFA form's data; signatures are left alone. */
    private fun clearFormData(doc: PDDocument) {
        val form = doc.documentCatalog.acroForm ?: return
        form.cosObject.removeItem(XFA)
        var needsAppearances = false
        for (field in form.fieldTree) {
            if (field is PDNonTerminalField || field is PDSignatureField || !hasValue(field)) continue
            when (field) {
                is PDTextField -> {
                    // The rich-text copy of the answer (/RV) holds the typed words too: cleared with the plain value.
                    field.cosObject.removeItem(RICH_VALUE)
                    field.widgets.forEach { it.cosObject.removeItem(RICH_VALUE) }
                    // An answer drawn as a picture would stay in the look PDFBox rebuilds, so that look goes first.
                    PdfFormEngine.dropDrawnLook(field)
                    val rebuilt = runCatching { field.value = "" }.isSuccess
                    if (!rebuilt) {
                        field.cosObject.removeItem(COSName.V)
                        field.widgets.forEach { it.cosObject.removeItem(COSName.AP) }
                        needsAppearances = true
                    }
                }
                is PDButton -> {
                    field.cosObject.removeItem(COSName.V)
                    field.widgets.forEach { it.setAppearanceState("Off") }
                }
                else -> {
                    field.cosObject.removeItem(COSName.V)
                    field.cosObject.removeItem(COSName.I)
                    field.widgets.forEach { it.cosObject.removeItem(COSName.AP) }
                    needsAppearances = true
                }
            }
        }
        if (needsAppearances) form.needAppearances = true
    }

    /**
     * Takes out what hidden layers draw (marked content and pictures tagged with an off layer, on pages, inside their
     * pictures, tiling patterns, Type 3 letters and soft masks, and inside annotation appearances), the annotations that belong to them, and then the layers themselves.
     */
    private fun removeHiddenLayers(doc: PDDocument) {
        val hidden = hiddenGroups(doc)
        if (hidden.isEmpty()) return
        val walk = LayerWalk(hidden)
        removeAnnotations(doc) { isHidden(it.getDictionaryObject(COSName.OC) as? COSDictionary, hidden) }
        for (page in doc.pages) {
            walk.strip(page, page.resources, concealed = false) { kept ->
                val stream = PDStream(doc)
                stream.createOutputStream(COSName.FLATE_DECODE).use { ContentStreamWriter(it).writeTokens(kept) }
                page.setContents(stream)
            }
            for (annotation in page.annotations) {
                appearanceForms(annotation).forEach { form -> walk.stripForm(form, null, concealed = false) }
            }
        }
        walk.finish()
        val properties = doc.documentCatalog.cosObject.getCOSDictionary(COSName.OCPROPERTIES) ?: return
        fun prune(array: COSArray?, depth: Int = 0) {
            if (array == null || depth > 16) return
            var i = 0
            while (i < array.size()) {
                when (val item = array.getObject(i)) {
                    is COSDictionary -> if (item in hidden) { array.remove(i); continue }
                    is COSArray -> prune(item, depth + 1)
                    else -> Unit
                }
                i++
            }
        }
        prune(properties.getCOSArray(COSName.OCGS))
        val configs = listOfNotNull(properties.getCOSDictionary(COSName.D)) + dictionaries(properties.getCOSArray(CONFIGS))
        configs.forEach { config -> listOf(ON, OFF, ORDER, LOCKED, RB_GROUPS).forEach { key -> prune(config.getCOSArray(key)) } }
        if ((properties.getCOSArray(COSName.OCGS)?.size() ?: 0) == 0) doc.documentCatalog.cosObject.removeItem(COSName.OCPROPERTIES)
    }

    private fun appearanceForms(annotation: PDAnnotation): List<PDFormXObject> {
        val appearance = annotation.appearance ?: return emptyList()
        return listOfNotNull(appearance.normalAppearance, appearance.rolloverAppearance, appearance.downAppearance).flatMap { entry ->
            if (entry.isStream) listOfNotNull(entry.appearanceStream) else entry.subDictionary.values.toList()
        }
    }

    /**
     * One pass over everything the document draws, looking for what the [hidden] layers draw. It also notes which pictures
     * and forms each resource list still draws and which it only drew inside hidden layers (R104): the second kind would
     * stay in the file as unused resources unless taken out. Nothing is changed before [finish], so a form drawn from
     * several places is read in its original state each time.
     */
    private class LayerWalk(private val hidden: Set<COSDictionary>) {
        private class Place(val form: COSBase, val resources: COSDictionary?, val concealed: Boolean) {
            override fun hashCode() = System.identityHashCode(form)
            override fun equals(other: Any?) =
                other is Place && other.form === form && other.resources === resources && other.concealed == concealed
        }

        /** The content of a tiling pattern or a Type 3 letter, read without building the pattern or the font. */
        private class Cell(val stream: COSStream) : PDContentStream {
            override fun getContents(): InputStream = stream.createInputStream()
            override fun getResources(): PDResources? = null
            override fun getBBox(): PDRectangle? = null
            override fun getMatrix(): Matrix = Matrix()
        }

        private val dropped = IdentityHashMap<COSDictionary, MutableSet<COSName>>()
        private val used = IdentityHashMap<COSDictionary, MutableSet<COSName>>()
        private val visited = HashSet<Place>()
        private val verdicts = IdentityHashMap<COSBase, BooleanArray>()
        private val writes = ArrayList<() -> Unit>()

        /** Rewrites the streams that lose something, then takes out the pictures only hidden content drew. */
        fun finish() {
            writes.forEach { it() }
            for ((resources, names) in dropped) {
                val xobjects = resources.getDictionaryObject(COSName.XOBJECT) as? COSDictionary ?: continue
                val stillUsed = used[resources].orEmpty()
                names.filter { it !in stillUsed }.forEach { xobjects.removeItem(it) }
            }
        }

        /** F787: a form without resources of its own draws from the list of whatever draws it ([inherited]). */
        fun stripForm(form: PDFormXObject, inherited: PDResources?, concealed: Boolean) {
            val resources = form.resources ?: inherited
            if (!visited.add(Place(form.cosObject, resources?.cosObject, concealed))) return
            strip(form, resources, concealed) { kept -> rewrite(form.cosObject, kept) }
        }

        /** R374: the same for a tiling pattern's cell or a Type 3 letter, which draw like a form but are not one. */
        private fun stripCell(stream: COSStream, inherited: PDResources?, concealed: Boolean) {
            val resources = stream.getCOSDictionary(COSName.RESOURCES)?.let { PDResources(it) } ?: inherited
            if (!visited.add(Place(stream, resources?.cosObject, concealed))) return
            strip(Cell(stream), resources, concealed) { kept -> rewrite(stream, kept) }
        }

        private fun rewrite(stream: COSStream, kept: List<Any>) {
            // The old settings (a predictor, say) belong to the old data; the new data is plain Flate.
            stream.removeItem(COSName.DECODE_PARMS)
            stream.createOutputStream(COSName.FLATE_DECODE).use { ContentStreamWriter(it).writeTokens(kept) }
        }

        /**
         * R374: tiling patterns, Type 3 letters and soft masks draw content of their own but are not drawn with `Do`, so
         * every one that [resources] lists is looked at, whether or not an operator names it.
         */
        private fun stripListed(resources: PDResources, concealed: Boolean) {
            val lists = resources.cosObject
            if (!visited.add(Place(lists, null, concealed))) return
            fun listed(kind: COSName): List<COSDictionary> {
                val entries = lists.getCOSDictionary(kind) ?: return emptyList()
                return entries.keySet().toList().mapNotNull { entries.getDictionaryObject(it) as? COSDictionary }
            }
            for (pattern in listed(COSName.PATTERN)) {
                if (pattern is COSStream && pattern.getInt(COSName.PATTERN_TYPE) == 1) stripCell(pattern, resources, concealed)
            }
            for (font in listed(COSName.FONT)) {
                if (font.getCOSName(COSName.SUBTYPE) != COSName.TYPE3) continue
                val letters = font.getCOSDictionary(COSName.CHAR_PROCS) ?: continue
                val fontResources = font.getCOSDictionary(COSName.RESOURCES)?.let { PDResources(it) } ?: resources
                for (name in letters.keySet().toList()) {
                    (letters.getDictionaryObject(name) as? COSStream)?.let { stripCell(it, fontResources, concealed) }
                }
            }
            for (state in listed(COSName.EXT_G_STATE)) {
                // /SMask can also be the name None, which is no mask.
                val mask = state.getCOSDictionary(COSName.SMASK)?.getDictionaryObject(COSName.G) as? COSStream ?: continue
                stripForm(PDFormXObject(mask), resources, concealed)
            }
        }

        /**
         * Finds the parts of [content] drawn in hidden layers, and does the same inside the forms it draws. [concealed]:
         * the content itself is only drawn from inside a hidden layer, so nothing it draws counts as still used.
         */
        fun strip(content: PDContentStream, resources: PDResources?, concealed: Boolean, write: (List<Any>) -> Unit) {
            // Fails closed: with its layers deleted, hidden content left in an unreadable stream would be reported as
            // removed, and would even be shown.
            val tokens: List<Any> = runCatching { PDFStreamParser(content).also { it.parse() }.tokens }.getOrNull()
                ?: userError(R.string.sanitise_err_layers)
            val drop = BooleanArray(tokens.size)
            val stack = ArrayList<Pair<Int, Boolean>>()
            val resourceDictionary = resources?.cosObject
            val drawn = ArrayList<Pair<Int, COSName>>()
            var operandsFrom = 0
            for ((i, token) in tokens.withIndex()) {
                if (token !is Operator) continue
                val operands = tokens.subList(operandsFrom, i)
                when (token.name) {
                    "BDC", "BMC" -> {
                        val tag = operands.firstOrNull() as? COSName
                        val props: COSDictionary? = if (tag != COSName.OC) null else when (val p = operands.getOrNull(1)) {
                            is COSDictionary -> p
                            is COSName -> runCatching { resources?.getProperties(p)?.cosObject }.getOrNull()
                            else -> null
                        }
                        stack += operandsFrom to isHidden(props, hidden)
                    }
                    "EMC" -> if (stack.isNotEmpty()) {
                        val (start, hide) = stack.removeAt(stack.lastIndex)
                        if (hide) drop.fill(true, start, i + 1)
                    }
                    "Do" -> {
                        val name = operands.lastOrNull() as? COSName
                        if (name != null) drawn += i to name
                        val stream = name?.let { resourceDictionary?.getCOSDictionary(COSName.XOBJECT)?.getDictionaryObject(it) } as? COSStream
                        if (stream != null) {
                            if (isHidden(stream.getDictionaryObject(COSName.OC) as? COSDictionary, hidden)) {
                                drop.fill(true, operandsFrom, i + 1)
                            }
                            if (stream.getCOSName(COSName.SUBTYPE) == COSName.FORM) {
                                stripForm(PDFormXObject(stream), resources, concealed || drop[i] || stack.any { it.second })
                            }
                        }
                    }
                }
                operandsFrom = i + 1
            }
            // A hidden part that is never closed is hidden to the end of the stream.
            stack.firstOrNull { it.second }?.let { drop.fill(true, it.first, drop.size) }
            if (resourceDictionary != null) {
                for ((k, name) in drawn) {
                    (if (concealed || drop[k]) dropped else used).getOrPut(resourceDictionary) { HashSet() }.add(name)
                }
            }
            // Before the early return below: another resource list can list other patterns, letters and masks.
            if (resources != null) stripListed(resources, concealed)
            // The same form read with another resource list must lose the same parts, or neither answer can be trusted.
            val earlier = verdicts.put(content.cosStreamKey(), drop)
            if (earlier != null) {
                if (!earlier.contentEquals(drop)) userError(R.string.sanitise_err_layers)
                return
            }
            if (drop.any { it }) writes += { write(tokens.filterIndexed { k, _ -> !drop[k] }) }
        }

        private fun PDContentStream.cosStreamKey(): COSBase = when (this) {
            is PDFormXObject -> cosObject
            is PDPage -> cosObject
            is Cell -> stream
            else -> error("Unexpected content")
        }
    }

    // ---- The tool --------------------------------------------------------------------------------------------------

    /** Removes the [chosen] kinds from [uri] and writes the whole file afresh to [outputFile]. */
    suspend fun sanitise(
        context: Context,
        uri: Uri,
        chosen: Set<Category>,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        outputFile.parentFile?.mkdirs()
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "sanitise_in_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = temp.length()
            val versions = earlierVersions(temp)
            val label = AppStrings.get(R.string.sanitise_progress)
            val (pages, removed) = PdfToolsEngine.loadPdf(temp).use { doc ->
                requireOpen(doc)
                userRequire(doc.numberOfPages > 0, R.string.tools_err_no_pages)
                onProgress(1, 3, label)
                val removed = remove(doc, chosen)
                currentCoroutineContext().ensureActive()
                onProgress(2, 3, label)
                // A full save (never incremental): the earlier versions and every unused object are left behind.
                outputFile.deleteIfFails { doc.save(outputFile) }
                onProgress(3, 3, label)
                doc.numberOfPages to removed
            }
            PdfToolResult(
                outputFile = outputFile,
                pageCount = pages,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = summary(removed, versions)
            )
        } finally {
            temp.delete()
        }
    }

    /** "Removed: document details (5), attachments (1). 2 earlier versions dropped." */
    internal fun summary(removed: Map<Category, Int>, versions: Int): String {
        val parts = Category.values().filter { (removed[it] ?: 0) > 0 }.map { AppStrings.get(R.string.sanitise_removed_item, AppStrings.get(labelOf(it)), removed.getValue(it)) }
        val main = if (parts.isEmpty()) AppStrings.get(R.string.sanitise_done_nothing) else AppStrings.get(R.string.sanitise_done, parts.joinToString(", "))
        return if (versions > 0) main + " " + AppStrings.plural(R.plurals.sanitise_versions_dropped, versions, versions) else main
    }

    fun labelOf(category: Category): Int = when (category) {
        Category.METADATA -> R.string.sanitise_cat_metadata
        Category.ATTACHMENTS -> R.string.sanitise_cat_attachments
        Category.SCRIPTS -> R.string.sanitise_cat_scripts
        Category.LINKS -> R.string.sanitise_cat_links
        Category.HIDDEN_LAYERS -> R.string.sanitise_cat_layers
        Category.COMMENTS -> R.string.sanitise_cat_comments
        Category.FORM_DATA -> R.string.sanitise_cat_form
        Category.THUMBNAILS -> R.string.sanitise_cat_thumbnails
        Category.PIECE_INFO -> R.string.sanitise_cat_piece_info
    }

    fun hintOf(category: Category): Int = when (category) {
        Category.METADATA -> R.string.sanitise_hint_metadata
        Category.ATTACHMENTS -> R.string.sanitise_hint_attachments
        Category.SCRIPTS -> R.string.sanitise_hint_scripts
        Category.LINKS -> R.string.sanitise_hint_links
        Category.HIDDEN_LAYERS -> R.string.sanitise_hint_layers
        Category.COMMENTS -> R.string.sanitise_hint_comments
        Category.FORM_DATA -> R.string.sanitise_hint_form
        Category.THUMBNAILS -> R.string.sanitise_hint_thumbnails
        Category.PIECE_INFO -> R.string.sanitise_hint_piece_info
    }
}
