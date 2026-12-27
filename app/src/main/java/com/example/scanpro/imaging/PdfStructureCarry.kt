package com.example.scanpro.imaging

import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentNameDictionary
import com.tom_roush.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification
import com.tom_roush.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentProperties
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDNamedDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDNonTerminalField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTerminalField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDVariableText
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Merge, Split, Extract and Organise build a new document and copy pages into it, which left the bookmarks and the
 * form behind (R94): a merged report lost its table of contents, and filled fields could no longer be edited. Pages
 * are moved across as the same page objects, so a source's bookmarks and widgets still point at the right pages.
 */
internal object PdfStructureCarry {
    private val PANEL_LISTS = listOf(COSName.ORDER, COSName.getPDFName("RBGroups"), COSName.getPDFName("Locked"))
    private const val MAX_PANEL_DEPTH = 32


    /**
     * Copies [source]'s Title, Author, Subject and Keywords into [target], which Merge, Split, Extract, Organise,
     * Insert pages and Add scan build from an empty document and so left blank (#26). Only fields that are set
     * are copied, and [target]'s own are kept when the source has none. Creator, Producer, dates and XMP are not
     * carried: they describe how the source was made, not the document. Best effort, a damaged information dictionary
     * never stops the tool.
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
     * Points [source]'s links that go to a place by its name (LaTeX contents pages do) straight at that place. The names
     * are listed in the source's catalogue, which a new document does not get, so such links went nowhere after Merge,
     * Split, Extract, Organise, Insert pages and Add scan. Call it before [source]'s pages are added elsewhere; a name
     * that is not in the list is left as it is. Best effort, a damaged link never stops the tool.
     */
    fun resolveNamedLinks(source: PDDocument) {
        val catalog = source.documentCatalog
        val hasNames = runCatching { catalog.names?.dests != null }.getOrDefault(false) ||
            runCatching { catalog.dests != null }.getOrDefault(false)
        if (!hasNames) return
        // Each name is looked up once: a search through the source's list of names is slow, and links repeat names.
        // An empty place stands for a name that is not there.
        val places = HashMap<String, COSArray>()
        fun placeOf(named: PDNamedDestination): PDDestination? {
            val place = places.getOrPut(named.namedDestination ?: return null) {
                runCatching { catalog.findNamedDestinationPage(named) }.getOrNull()?.cosObject ?: COSArray()
            }
            if (place.size() == 0) return null
            // A copy for each link: cutting or moving one link's place must not change another's.
            val copy = COSArray()
            for (i in 0 until place.size()) copy.add(place.get(i))
            // Some producers give the page's number, which would mean another page in the new document.
            (copy.getObject(0) as? COSNumber)?.let { copy.set(0, source.getPage(it.intValue()).cosObject) }
            return PDDestination.create(copy)
        }
        // A damaged page elsewhere in the source must not stop a tool that does not use it.
        runCatching { source.pages.forEach { page ->
            runCatching { page.annotations }.getOrNull()?.forEach { annotation ->
                if (annotation is PDAnnotationLink) runCatching {
                    val own = annotation.destination
                    if (own is PDNamedDestination) {
                        placeOf(own)?.let { annotation.destination = it }
                    } else if (own == null) {
                        val action = annotation.action as? PDActionGoTo
                        (action?.destination as? PDNamedDestination)?.let(::placeOf)?.let { action.destination = it }
                    }
                }
            }
        } }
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
     * copies of the same form stay two sets of fields instead of one field shown twice. When [target] has a form already,
     * [source]'s look settings are added to it ([addLookSettings]).
     */
    fun appendForm(target: PDDocument, source: PDDocument) {
        val sourceForm = runCatching { source.documentCatalog.acroForm }.getOrNull() ?: return
        val fields = runCatching { sourceForm.fields }.getOrNull().orEmpty()
        if (fields.isEmpty()) return
        val keptAnnotations: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
        target.pages.forEach { page -> runCatching { page.annotations }.getOrNull()?.forEach { keptAnnotations += it.cosObject } }
        val shown = fields.filter { field -> widgetsOf(field).any { it.cosObject in keptAnnotations } }
        if (shown.isEmpty()) return
        // Read as it is: PDFBox's usual fix-up redraws every answer when the form asks for that, and can blank the ones
        // drawn as pictures.
        val present = target.documentCatalog.getAcroForm(null)
        if (present != null) addLookSettings(present, sourceForm, shown)
        val form = present ?: PDAcroForm(target).also { created ->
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

    /**
     * Gives [target], a form made from an earlier file, what the [added] fields of [source] took from their own form:
     * its fonts (a name that is taken keeps [target]'s font), its default text style, written on each text or choice field
     * without one, and its "draw the answers" flag. The flag makes readers redraw every field, the earlier files' too, so
     * it is set only when an added answer has no look of its own.
     */
    private fun addLookSettings(target: PDAcroForm, source: PDAcroForm, added: List<PDField>) {
        val fields = added.flatMap { terminalsOf(it) }
        runCatching {
            if (source.needAppearances && fields.any(::hasUndrawnAnswer)) target.needAppearances = true
        }
        runCatching {
            val from = source.defaultResources?.cosObject?.getCOSDictionary(COSName.FONT) ?: return@runCatching
            val resources = target.defaultResources ?: PDResources().also { target.defaultResources = it }
            val to = resources.cosObject.getCOSDictionary(COSName.FONT)
                ?: COSDictionary().also { resources.cosObject.setItem(COSName.FONT, it) }
            from.keySet().filterNot(to::containsKey).forEach { to.setItem(it, from.getItem(it)) }
        }
        runCatching {
            val style = source.defaultAppearance.takeIf { it.isNotEmpty() } ?: return@runCatching
            for (field in fields.filterIsInstance<PDVariableText>()) {
                val styled = generateSequence<PDField>(field) { it.parent }.any { it.cosObject.containsKey(COSName.DA) }
                if (!styled) field.defaultAppearance = style
            }
        }
    }

    /** True when [field] has an answer that one of its visible widgets does not draw. */
    private fun hasUndrawnAnswer(field: PDTerminalField): Boolean = runCatching {
        val widgets = field.widgets.filter { !it.isHidden && !it.isNoView }
        when (field) {
            is PDVariableText -> field.valueAsString.isNotBlank() && widgets.any { !drawsAnswer(it) }
            is PDButton -> field.valueAsString !in listOf("", COSName.Off.name) && widgets.any { it.appearance?.normalAppearance == null }
            else -> false
        }
    }.getOrDefault(false)

    /**
     * Whether [widget]'s look shows text or a picture. PDFBox leaves a look with only the field's background and border
     * behind when it cannot draw the answer, so having one is not enough.
     */
    private fun drawsAnswer(widget: PDAnnotationWidget): Boolean {
        val look = widget.normalAppearanceStream ?: return false
        return runCatching { PDFStreamParser(look).also { it.parse() }.tokens.any { (it as? Operator)?.name in SHOWING } }.getOrDefault(true)
    }

    /**
     * Carries [source]'s layers into [target]. Which layers are switched off is stored only in the catalogue, which a new
     * document does not get, so a hidden layer (draft notes on a plan) was drawn over the page. The first file's list
     * is used as it is; a later file's layers are added to it, off or on as they were. Best effort, a damaged list
     * never stops the tool.
     */
    fun appendLayers(target: PDDocument, source: PDDocument) {
        runCatching {
            val from = source.documentCatalog.cosObject.getCOSDictionary(COSName.OCPROPERTIES) ?: return
            val to = target.documentCatalog.cosObject.getCOSDictionary(COSName.OCPROPERTIES)
            if (to == null) {
                target.documentCatalog.ocProperties = PDOptionalContentProperties(from)
                return
            }
            val fromConfig = from.getCOSDictionary(COSName.D)
            val toConfig = to.getCOSDictionary(COSName.D) ?: COSDictionary().also { to.setItem(COSName.D, it) }
            val groups = entries(from, COSName.OCGS)
            val off = entries(fromConfig, COSName.OFF)
            // With /BaseState /OFF every layer is off unless /ON names it; otherwise it is on unless /OFF names it.
            val hidden = if (startsOff(fromConfig)) {
                val on = entries(fromConfig, COSName.ON).map(::resolved)
                groups.filter { group -> on.none { it === resolved(group) } }
            } else {
                off
            }
            addMissing(to, COSName.OCGS, groups)
            addMissing(toConfig, COSName.OFF, hidden)
            if (startsOff(toConfig)) {
                addMissing(toConfig, COSName.ON, groups.filter { group -> hidden.none { resolved(it) === resolved(group) } })
            }
            for (key in listOf(COSName.ORDER, COSName.AS)) addMissing(toConfig, key, entries(fromConfig, key))
        }
    }

    /**
     * Carries only the layers [target]'s own pages use from [source]'s list, with whether they are off, and nothing else
     * of the list: a redacted copy must stay without the names of layers that only its removed pages had. Call it once
     * [target] holds its final pages. [panel]: also what a reader's layer panel shows of those layers, for a part of a PDF
     * that is still the same plan (F910: a part used to list the layers of the pages left out by name). Best effort, a
     * damaged list never stops the tool.
     */
    fun carryUsedLayers(target: PDDocument, source: PDDocument, panel: Boolean = false) {
        runCatching {
            val from = source.documentCatalog.cosObject.getCOSDictionary(COSName.OCPROPERTIES) ?: return
            val config = from.getCOSDictionary(COSName.D)
            val used = layersIn(target.documentCatalog.cosObject)
            fun kept(dictionary: COSDictionary?, key: COSName) = COSArray().apply {
                entries(dictionary, key).forEach { if (resolved(it) in used) add(it) }
            }
            val groups = kept(from, COSName.OCGS)
            if (groups.size() == 0) return
            val keptConfig = COSDictionary()
            config?.getCOSName(COSName.BASE_STATE)?.let { keptConfig.setItem(COSName.BASE_STATE, it) }
            for (key in listOf(COSName.ON, COSName.OFF)) keptConfig.setItem(key, kept(config, key))
            // The rules that switch layers by themselves, for example off on screen and on in print.
            val rules = COSArray()
            for (rule in entries(config, COSName.AS)) {
                val asked = resolved(rule) as? COSDictionary ?: continue
                val layers = kept(asked, COSName.OCGS)
                if (layers.size() > 0) rules.add(COSDictionary(asked).apply { setItem(COSName.OCGS, layers) })
            }
            if (rules.size() > 0) keptConfig.setItem(COSName.AS, rules)
            if (panel) for (key in PANEL_LISTS) {
                (config?.getDictionaryObject(key) as? COSArray)?.let { list -> usedPart(list, used, 0) }?.let { keptConfig.setItem(key, it) }
            }
            target.documentCatalog.cosObject.setItem(COSName.OCPROPERTIES, COSDictionary().apply {
                setItem(COSName.OCGS, groups)
                setItem(COSName.D, keptConfig)
            })
        }
    }

    /**
     * [list] (the panel's order, with its headings and nesting; the groups of which one shows at a time; the locked ones)
     * with only the [used] layers, or null when none of them is in it: a heading goes with the last layer under it.
     */
    private fun usedPart(list: COSArray, used: Set<COSBase?>, depth: Int): COSArray? {
        if (depth > MAX_PANEL_DEPTH) return null
        val part = COSArray()
        var layers = false
        for (i in 0 until list.size()) {
            when (val item = list.getObject(i)) {
                is COSArray -> usedPart(item, used, depth + 1)?.let { part.add(it); layers = true }
                is COSString -> if (i == 0) part.add(item)
                else -> if (item in used) { part.add(list.get(i)); layers = true }
            }
        }
        return part.takeIf { layers }
    }

    /** The layers named anywhere under [root]. */
    private fun layersIn(root: COSBase): Set<COSBase?> {
        val layers: MutableSet<COSBase?> = Collections.newSetFromMap(IdentityHashMap())
        val seen: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
        val stack = ArrayDeque<COSBase>().apply { add(root) }
        while (stack.isNotEmpty()) {
            val node = resolved(stack.removeLast()) ?: continue
            if (node is COSDictionary && seen.add(node)) {
                if (node.getCOSName(COSName.TYPE) == COSName.OCG) layers += node
                node.keySet().forEach { key -> node.getItem(key)?.let(stack::addLast) }
            } else if (node is COSArray && seen.add(node)) {
                for (i in 0 until node.size()) node.get(i)?.let(stack::addLast)
            }
        }
        return layers
    }

    /**
     * Adds the files attached to [source] (an invoice's XML, a tender's spreadsheets) to [target]'s. They are listed in the
     * catalogue, which a new document does not get, so they were lost without a word. A file whose name in the list is
     * taken already gets a number added. Split and Extract leave them out: a part holds only its pages. Best effort, a
     * damaged list never stops the tool.
     */
    fun appendAttachments(target: PDDocument, source: PDDocument) {
        runCatching { addMissing(target.documentCatalog.cosObject, ASSOCIATED_FILES, associatedFiles(source)) }
        runCatching {
            val found = attachments(source)
            if (found.isEmpty()) return
            val all = LinkedHashMap<String, PDComplexFileSpecification>()
            for ((base, file) in attachments(target) + found) {
                var name = base
                var n = 2
                while (name in all) name = "${base}_${n++}"
                all[name] = PDComplexFileSpecification(file)
            }
            val catalog = target.documentCatalog
            val names = catalog.names ?: PDDocumentNameDictionary(catalog).also { catalog.names = it }
            names.embeddedFiles = PDEmbeddedFilesNameTreeNode().apply { this.names = all }
        }
    }

    /** The attached files of [doc] with their names in its list, read entry by entry so a damaged one loses only itself. */
    private fun attachments(doc: PDDocument): List<Pair<String, COSDictionary>> {
        val found = ArrayList<Pair<String, COSDictionary>>()
        val seen: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
        fun walk(node: COSDictionary, depth: Int) {
            if (depth > MAX_DEPTH || !seen.add(node)) return
            node.getCOSArray(COSName.NAMES)?.let { names ->
                for (i in 0 until names.size() - 1 step 2) {
                    val name = names.getObject(i) as? COSString ?: continue
                    val file = names.getObject(i + 1) as? COSDictionary ?: continue
                    found += name.string to file
                }
            }
            node.getCOSArray(COSName.KIDS)?.let { kids ->
                for (i in 0 until kids.size()) (kids.getObject(i) as? COSDictionary)?.let { walk(it, depth + 1) }
            }
        }
        doc.documentCatalog.cosObject.getCOSDictionary(COSName.NAMES)?.getCOSDictionary(COSName.EMBEDDED_FILES)?.let { walk(it, 0) }
        return found
    }

    /**
     * The files the catalogue of [doc] marks as belonging to the document (/AF), by which e-invoice readers find the XML.
     * They are the same objects as in the list of attached files, so the saved file holds each once and its
     * /AFRelationship stays. An entry without a file in it is damaged and left out.
     */
    private fun associatedFiles(doc: PDDocument): List<COSBase> =
        entries(doc.documentCatalog.cosObject, ASSOCIATED_FILES).map(::resolved)
            .filterIsInstance<COSDictionary>().filter { it.getCOSDictionary(COSName.EF) != null }

    private fun startsOff(config: COSDictionary?): Boolean = config?.getCOSName(COSName.BASE_STATE) == COSName.OFF

    private fun resolved(item: COSBase): COSBase? = if (item is COSObject) item.`object` else item

    /** The array [key] of [dictionary] as stored, so references stay references. */
    private fun entries(dictionary: COSDictionary?, key: COSName): List<COSBase> =
        dictionary?.getCOSArray(key)?.let { array -> (0 until array.size()).mapNotNull(array::get) }.orEmpty()

    /** Adds [items] to the array [key] of [dictionary] (made when missing), leaving out those it holds already. */
    private fun addMissing(dictionary: COSDictionary, key: COSName, items: List<COSBase>) {
        if (items.isEmpty()) return
        val array = dictionary.getCOSArray(key) ?: COSArray().also { dictionary.setItem(key, it) }
        val held: MutableSet<COSBase?> = Collections.newSetFromMap(IdentityHashMap())
        entries(dictionary, key).forEach { held += resolved(it) }
        items.forEach { if (held.add(resolved(it))) array.add(it) }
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

    private fun widgetsOf(field: PDField): List<PDAnnotationWidget> =
        terminalsOf(field).flatMap { runCatching { it.widgets }.getOrDefault(emptyList()) }

    /** [field] itself, or the fields that hold the answers under it. */
    private fun terminalsOf(field: PDField, depth: Int = 0): List<PDTerminalField> = when {
        depth > MAX_DEPTH -> emptyList()
        field is PDTerminalField -> listOf(field)
        field is PDNonTerminalField -> runCatching { field.children }.getOrDefault(emptyList()).flatMap { terminalsOf(it, depth + 1) }
        else -> emptyList()
    }

    /** The instructions that show text or a picture. */
    private val SHOWING = setOf("Tj", "TJ", "'", "\"", "Do")

    private val ASSOCIATED_FILES = COSName.getPDFName("AF")

    /** Guards against a damaged file whose bookmarks, fields or attached files loop back on themselves. */
    private const val MAX_DEPTH = 32
}
