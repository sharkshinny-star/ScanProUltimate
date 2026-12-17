package com.example.scanpro.imaging

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDNonTerminalField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTerminalField
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Merge, Split, Extract and Organise build a new document and copy pages into it, which left the bookmarks and the
 * form behind (R94): a merged report lost its table of contents, and filled fields could no longer be edited. Pages
 * are moved across as the same page objects, so a source's bookmarks and widgets still point at the right pages.
 */
internal object PdfStructureCarry {

    /**
     * Copies [source]'s Title, Author, Subject and Keywords into [target], which Merge, Split, Extract and Organise
     * build from an empty document and so left blank (#26). Only fields that are set are copied, and [target]'s own
     * are kept when the source has none. Creator, Producer, dates and XMP are not carried: they describe how the
     * source was made, not the document. Best effort, a damaged information dictionary never stops the tool.
     */
    fun copyInformation(target: PDDocument, source: PDDocument) {
        runCatching {
            val from = source.documentInformation
            val to = target.documentInformation
            from.title?.let { to.title = it }
            from.author?.let { to.author = it }
            from.subject?.let { to.subject = it }
            from.keywords?.let { to.keywords = it }
            target.documentInformation = to
        }
    }

    /**
     * Appends [source]'s bookmarks to [target]'s, each pointing at its page in [target] (zoom kept). A bookmark whose
     * page was left out is dropped, unless bookmarks under it lead to kept pages: it then opens the first of those.
     */
    fun appendOutline(target: PDDocument, source: PDDocument) {
        val sourceOutline = runCatching { source.documentCatalog.documentOutline }.getOrNull() ?: return
        val kept = keptPages(target)
        val items = sourceOutline.children().mapNotNull { copyItem(it, source, kept, depth = 0) }
        if (items.isEmpty()) return
        val outline = target.documentCatalog.documentOutline ?: PDDocumentOutline().also { target.documentCatalog.documentOutline = it }
        items.forEach(outline::addLast)
    }

    /**
     * Adds [source]'s form fields that show on a page kept in [target] to [target]'s form (made from the source's
     * look settings when [target] has none). A field whose name is taken already gets a number added, so two merged
     * copies of the same form stay two sets of fields instead of one field shown twice.
     */
    fun appendForm(target: PDDocument, source: PDDocument) {
        val sourceForm = runCatching { source.documentCatalog.acroForm }.getOrNull() ?: return
        val fields = runCatching { sourceForm.fields }.getOrNull().orEmpty()
        if (fields.isEmpty()) return
        val keptAnnotations: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
        target.pages.forEach { page -> runCatching { page.annotations }.getOrNull()?.forEach { keptAnnotations += it.cosObject } }
        val shown = fields.filter { field -> widgetsOf(field).any { it.cosObject in keptAnnotations } }
        if (shown.isEmpty()) return
        val form = target.documentCatalog.acroForm ?: PDAcroForm(target).also { created ->
            sourceForm.defaultAppearance?.let { created.defaultAppearance = it }
            runCatching { sourceForm.defaultResources }.getOrNull()?.let { created.defaultResources = it }
            created.needAppearances = runCatching { sourceForm.needAppearances }.getOrDefault(false)
            target.documentCatalog.acroForm = created
        }
        val taken = form.fields.mapNotNull { it.partialName }.toMutableSet()
        val added = ArrayList(form.fields)
        for (field in shown) {
            val base = field.partialName ?: "field"
            var name = base
            var n = 2
            while (name in taken) name = "${base}_${n++}"
            if (name != base) field.partialName = name
            taken += name
            added += field
        }
        form.fields = added
    }

    private fun keptPages(doc: PDDocument): Set<COSBase> =
        Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>()).also { set -> doc.pages.forEach { set += it.cosObject } }

    private fun copyItem(src: PDOutlineItem, source: PDDocument, kept: Set<COSBase>, depth: Int): PDOutlineItem? {
        if (depth > MAX_DEPTH) return null
        val children = runCatching { src.children().toList() }.getOrDefault(emptyList()).mapNotNull { copyItem(it, source, kept, depth + 1) }
        val page: PDPage? = runCatching { src.findDestinationPage(source) }.getOrNull()?.takeIf { it.cosObject in kept }
        if (page == null && children.isEmpty()) return null
        val item = PDOutlineItem()
        item.title = src.title ?: ""
        runCatching { item.textColor = src.textColor }
        item.isBold = src.isBold
        item.isItalic = src.isItalic
        item.destination = when {
            page != null -> destinationFor(src, page)
            else -> children.first().destination
        }
        children.forEach(item::addLast)
        if (src.isNodeOpen) item.openNode()
        return item
    }

    /** The bookmark's own place on [page] (position and zoom) when it has one, else the whole page. */
    private fun destinationFor(src: PDOutlineItem, page: PDPage): PDDestination {
        val own = runCatching { src.destination as? PDPageDestination }.getOrNull()
        if (own != null) {
            val copy = COSArray()
            for (i in 0 until own.cosObject.size()) copy.add(own.cosObject.get(i))
            copy.set(0, page.cosObject)
            runCatching { return PDDestination.create(copy) }
        }
        return PDPageFitDestination().apply { this.page = page }
    }

    private fun widgetsOf(field: PDField, depth: Int = 0): List<PDAnnotationWidget> = when {
        depth > MAX_DEPTH -> emptyList()
        field is PDTerminalField -> runCatching { field.widgets }.getOrDefault(emptyList())
        field is PDNonTerminalField -> runCatching { field.children }.getOrDefault(emptyList()).flatMap { widgetsOf(it, depth + 1) }
        else -> emptyList()
    }

    /** Guards against a damaged file whose bookmarks or fields loop back on themselves. */
    private const val MAX_DEPTH = 32
}
