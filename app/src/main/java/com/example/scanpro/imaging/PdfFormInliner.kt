package com.example.scanpro.imaging

import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Draws nested drawings (form XObjects) straight into a page's own content (W2-A, audit problem 1), so the Edit PDF
 * engine can cut letters out of them like any other: a letterhead, a stamp or a whole page wrapped as a form by an
 * overlay or N-up tool. Before this, text inside one could only be covered with a box, and the old words stayed in the
 * file.
 *
 * Each `Do` asked for is replaced by `q <form matrix> cm <bounding box> re W n … Q` and the form's own instructions,
 * so it draws exactly as before. Names the form's instructions use (fonts, images, graphics states, colour spaces,
 * patterns, shadings, marked-content properties) are added to the page's resources, under new names where the page
 * already uses the name for something else. Forms drawn inside the form are drawn in too, to [MAX_DEPTH] levels.
 *
 * Left as they are (the caller then covers what it can't cut): transparency groups (blending would change), forms in
 * an optional-content group (a layer that can be hidden), forms whose instructions are not balanced (q/Q, BT/ET,
 * BDC/EMC), forms that paint with a pattern (a pattern is placed in the form's space, so drawn in it would move and
 * change size, M3) and forms that draw themselves. What a form draws is never changed, so another page that uses the
 * same form looks exactly as it did; the page gets its own copy of its resources before anything is added to them.
 *
 * A form drawn in can stay in the file through resources other pages share or inherit ([forget], M2): pages that list
 * it without drawing it get their own resources without it; pages that draw it keep it, and the caller says so.
 */
internal object PdfFormInliner {
    /** How many levels of forms inside forms are drawn in. */
    const val MAX_DEPTH = 8

    private val FONT = COSName.getPDFName("Font")
    private val XOBJECT = COSName.getPDFName("XObject")
    private val EXT_G_STATE = COSName.getPDFName("ExtGState")
    private val COLOR_SPACE = COSName.getPDFName("ColorSpace")
    private val PATTERN = COSName.getPDFName("Pattern")
    private val SHADING = COSName.getPDFName("Shading")
    private val PROPERTIES = COSName.getPDFName("Properties")
    private val OC = COSName.getPDFName("OC")
    private val GROUP = COSName.getPDFName("Group")

    /** The page's content and resources as they were, to put back when drawing forms in went wrong. */
    class Snapshot(private val page: PDPage) {
        private val contents: COSBase? = page.cosObject.getItem(COSName.CONTENTS)
        private val resources: COSBase? = page.cosObject.getItem(COSName.RESOURCES)

        fun restore() {
            if (contents == null) page.cosObject.removeItem(COSName.CONTENTS) else page.cosObject.setItem(COSName.CONTENTS, contents)
            if (resources == null) page.cosObject.removeItem(COSName.RESOURCES) else page.cosObject.setItem(COSName.RESOURCES, resources)
        }
    }

    /** What [inline] drew in, for [forget] and for telling the user (M2). */
    class Report {
        /** The page's names (in its resources) of the forms its own content drew that were drawn in. */
        val names = HashSet<String>()
        /** Every form drawn in, at any depth. */
        val forms: MutableSet<COSStream> = Collections.newSetFromMap(IdentityHashMap())
        /** Those of [forms] whose own instructions show text: the ones that can hold the words cut. */
        val withText: MutableSet<COSStream> = Collections.newSetFromMap(IdentityHashMap())
    }

    /** Where forms drawn in are still used after [forget]: other pages that draw them (0-based), or [elsewhere] in the file. */
    data class Shared(val pages: Set<Int>, val elsewhere: Boolean)

    /**
     * Draws into [page]'s content the forms its own `Do` instructions number [ops] draw (counted as the Edit PDF engine
     * counts the page's instructions, from 0); null draws in every form the page's content draws. Returns how many forms
     * were drawn in (0 leaves the page exactly as it was); [report], when given, is told which.
     */
    fun inline(doc: PDDocument, page: PDPage, ops: Set<Int>? = null, report: Report? = null): Int {
        if (ops != null && ops.isEmpty()) return 0
        val parser = PDFStreamParser(page)
        parser.parse()
        val tokens = parser.tokens
        val before = Snapshot(page)
        val pageResources = Target(ownResources(page))
        val pageNames = Names(pageResources.resources, pageResources)
        val out = ArrayList<Any>(tokens.size)
        val operands = ArrayList<Any>()
        var opIndex = -1
        var count = 0
        val drawnIn = HashSet<COSName>()
        val streams = ArrayList<Pair<COSStream, Boolean>>()
        for (token in tokens) {
            if (token !is Operator) { operands += token; continue }
            opIndex++
            val drawn = if (token.name == "Do" && (ops == null || opIndex in ops)) {
                val name = operands.lastOrNull() as? COSName
                name?.let { expand(it, pageNames, pageResources, 1, Collections.newSetFromMap(IdentityHashMap())) }
            } else null
            if (drawn != null) {
                out.addAll(drawn.tokens)
                count += drawn.forms
                drawnIn += operands.last() as COSName
                streams += drawn.streams
            } else {
                out.addAll(operands)
                out.add(token)
            }
            operands.clear()
        }
        out.addAll(operands)
        if (count == 0) { before.restore(); return 0 }
        // A form the page no longer draws leaves its resources: else its words (the very ones cut out) stayed in the file.
        val stillDrawn = HashSet<COSName>()
        for (i in out.indices) if ((out[i] as? Operator)?.name == "Do") (out.getOrNull(i - 1) as? COSName)?.let(stillDrawn::add)
        val gone = drawnIn - stillDrawn
        report?.let { r ->
            drawnIn.mapTo(r.names) { it.name }
            for ((stream, text) in streams) { r.forms += stream; if (text) r.withText += stream }
        }
        if (gone.isNotEmpty()) {
            val xobjects = pageResources.writable(XOBJECT)
            gone.forEach(xobjects::removeItem)
        }
        val stream = PDStream(doc)
        stream.createOutputStream(COSName.FLATE_DECODE).use { ContentStreamWriter(it).writeTokens(out) }
        page.setContents(stream)
        return count
    }

    /** Instructions that stand for one `Do`, how many forms they draw in, and those forms (with whether each shows text). */
    private class Drawn(val tokens: List<Any>, val forms: Int, val streams: List<Pair<COSStream, Boolean>>)

    /** The page's own resources, and the categories of them already copied for the page alone. */
    private class Target(val resources: COSDictionary) {
        private val copied = HashSet<COSName>()

        /** [category] as a dictionary of the page's own, copied the first time it is written to. */
        fun writable(category: COSName): COSDictionary {
            val current = resources.getDictionaryObject(category) as? COSDictionary
            if (current != null && category in copied) return current
            val copy = COSDictionary()
            current?.let { for (key in it.keySet()) copy.setItem(key, it.getItem(key)) }
            resources.setItem(category, copy)
            copied += category
            return copy
        }
    }

    /**
     * The names an instruction list uses, and where they now are in the page's resources: [source] is where the list
     * looks them up (its form's resources, or its caller's when it has none); [page] is the page's own copy.
     */
    private class Names(val source: COSDictionary, val page: Target) {
        private val renamed = HashMap<Pair<COSName, COSName>, COSName>()

        /** What [name] of [category] is called in the page's resources (added there first when it is not yet). */
        fun of(category: COSName, name: COSName): COSName {
            if (source === page.resources) return name
            renamed[category to name]?.let { return it }
            val from = source.getDictionaryObject(category) as? COSDictionary
            val item = from?.getItem(name) ?: return name
            val to = page.writable(category)
            val target = to.getItem(name)
            val result = if (target == null || same(target, item)) {
                if (target == null) to.setItem(name, item)
                name
            } else {
                var n = 1
                var candidate: COSName
                do { candidate = COSName.getPDFName("${name.name}_f$n"); n++ } while (to.containsKey(candidate))
                to.setItem(candidate, item)
                candidate
            }
            renamed[category to name] = result
            return result
        }

        /** Whether [name] of [category] is one of the list's own resources (not a colour space family such as DeviceRGB). */
        fun has(category: COSName, name: COSName): Boolean =
            (source.getDictionaryObject(category) as? COSDictionary)?.containsKey(name) == true
    }

    private fun same(a: COSBase, b: COSBase): Boolean =
        a === b || (a is COSObject && b is COSObject && a.objectNumber == b.objectNumber && a.generationNumber == b.generationNumber) ||
            (a is COSObject && a.`object` === b) || (b is COSObject && b.`object` === a)

    /**
     * The page's resources as a dictionary of its own: a shallow copy of what it had (or inherited), so names added for
     * drawn-in forms never reach another page that shares the dictionary.
     */
    private fun ownResources(page: PDPage): COSDictionary {
        val current = page.resources?.cosObject
        val copy = COSDictionary()
        current?.let { for (key in it.keySet()) copy.setItem(key, it.getItem(key)) }
        page.cosObject.setItem(COSName.RESOURCES, copy)
        return copy
    }

    /**
     * The instructions that draw the form called [name] in [names]' resources, or null when it is not a form that can be
     * drawn in (see the class notes).
     */
    private fun expand(name: COSName, names: Names, page: Target, depth: Int, path: MutableSet<COSStream>): Drawn? {
        if (depth > MAX_DEPTH) return null
        val xobjects = names.source.getDictionaryObject(XOBJECT) as? COSDictionary ?: return null
        val stream = xobjects.getDictionaryObject(name) as? COSStream ?: return null
        if (stream.getCOSName(COSName.SUBTYPE) != COSName.FORM) return null
        if (stream.containsKey(GROUP) || stream.containsKey(OC)) return null
        if (!path.add(stream)) return null
        try {
            val form = PDFormXObject(stream)
            val own = stream.getDictionaryObject(COSName.RESOURCES) as? COSDictionary
            // A form with no resources of its own uses its caller's.
            val formNames = if (own == null) names else Names(own, page)
            val parser = PDFStreamParser(form)
            parser.parse()
            val body = ArrayList<Any>()
            val operands = ArrayList<Any>()
            var forms = 1
            val streams = ArrayList<Pair<COSStream, Boolean>>()
            var text = false
            var saves = 0
            var texts = 0
            var marks = 0
            for (token in parser.tokens) {
                if (token !is Operator) { operands += token; continue }
                when (token.name) {
                    "q" -> saves++
                    "Q" -> if (--saves < 0) return null
                    "BT" -> texts++
                    "ET" -> if (--texts < 0) return null
                    "BDC", "BMC" -> marks++
                    "EMC" -> if (--marks < 0) return null
                    "Tj", "TJ", "'", "\"" -> text = true
                    // A pattern is placed in the form's own space: drawn into the page it would move and change size (M3).
                    "scn", "SCN" -> if (operands.lastOrNull() is COSName) return null
                }
                if (token.name == "Do") {
                    val inner = operands.lastOrNull() as? COSName
                    val drawn = inner?.let { expand(it, formNames, page, depth + 1, path) }
                    if (drawn != null) {
                        body.addAll(drawn.tokens)
                        forms += drawn.forms
                        streams += drawn.streams
                        operands.clear()
                        continue
                    }
                }
                rename(token, operands, formNames)
                body.addAll(operands)
                body.add(token)
                operands.clear()
            }
            if (saves != 0 || texts != 0 || marks != 0) return null
            body.addAll(operands)
            val out = ArrayList<Any>(body.size + 16)
            out += Operator.getOperator("q")
            val matrix = stream.getDictionaryObject(COSName.MATRIX) as? COSArray
            if (matrix != null && matrix.size() == 6 && (0 until 6).all { matrix.getObject(it) is COSNumber }) {
                for (i in 0 until 6) out += matrix.getObject(i)
                out += Operator.getOperator("cm")
            }
            val box = stream.getDictionaryObject(COSName.BBOX) as? COSArray
            if (box != null && box.size() == 4 && (0 until 4).all { box.getObject(it) is COSNumber }) {
                val v = (0 until 4).map { (box.getObject(it) as COSNumber).floatValue() }
                out.addAll(listOf(COSFloat(minOf(v[0], v[2])), COSFloat(minOf(v[1], v[3])), COSFloat(kotlin.math.abs(v[2] - v[0])), COSFloat(kotlin.math.abs(v[3] - v[1]))))
                out += Operator.getOperator("re")
                out += Operator.getOperator("W")
                out += Operator.getOperator("n")
            }
            out.addAll(body)
            out += Operator.getOperator("Q")
            streams += stream to text
            return Drawn(out, forms, streams)
        } catch (_: Exception) {
            return null
        } finally {
            path.remove(stream)
        }
    }

    /**
     * After [inline] on [edited] (and the caller kept the result): the forms it drew in that nothing else draws are made
     * unreachable, so their words leave the file on a full save (M2). A page, a form, a pattern or an appearance whose
     * resources list one without drawing it gets its own copy of its resources without it (copy on write: a dictionary
     * shared with others is never changed); a /Pages node whose pages all have resources of their own loses it the same
     * way. Returns where the forms that show text are still drawn.
     */
    fun forget(doc: PDDocument, edited: PDPage, report: Report): Shared {
        val forms = identitySet<COSStream>()
        forms += report.forms
        // A form the edited page still draws (another `Do` of it, not drawn in) is not gone.
        forms -= drawnForms(edited, edited.resources?.cosObject)
        if (forms.isEmpty()) return Shared(emptySet(), false)
        val pages = HashSet<Int>()
        for (index in 0 until doc.numberOfPages) {
            val page = doc.getPage(index)
            val resources = page.resources?.cosObject ?: continue
            val xobjects = resources.getDictionaryObject(XOBJECT) as? COSDictionary ?: continue
            val listed = xobjects.keySet().filter { (xobjects.getDictionaryObject(it) as? COSStream)?.let(forms::contains) == true }
            if (listed.isEmpty()) continue
            val drawn = drawnForms(page, resources)
            if (drawn.any { it in report.withText && it in forms }) pages += index
            val unused = listed.filter { xobjects.getDictionaryObject(it) !in drawn }
            if (unused.isNotEmpty()) page.cosObject.setItem(COSName.RESOURCES, without(resources, xobjects, unused))
        }
        // Everything else that lists one: forms, patterns, appearances, /Pages nodes.
        for ((owner, names) in owners(doc, forms)) {
            if (owner.getCOSName(COSName.TYPE) == COSName.PAGE) continue
            val resources = owner.getDictionaryObject(COSName.RESOURCES) as? COSDictionary ?: continue
            val xobjects = resources.getDictionaryObject(XOBJECT) as? COSDictionary ?: continue
            val unused = when {
                owner is COSStream -> {
                    val used = runCatching { doNames(PDFStreamParser(PDFormXObject(owner)).also { it.parse() }.tokens) }.getOrNull() ?: continue
                    names.filter { it !in used }
                }
                owner.getCOSName(COSName.TYPE) == COSName.PAGES && !anyInherits(owner) -> names
                else -> emptyList()
            }
            if (unused.isNotEmpty()) owner.setItem(COSName.RESOURCES, without(resources, xobjects, unused))
        }
        val texty = identitySet<COSStream>()
        texty += forms.filter { it in report.withText }
        val elsewhere = pages.isEmpty() && texty.isNotEmpty() && reachable(doc, texty)
        return Shared(pages, elsewhere)
    }

    /**
     * For an editor that shows one page alone: the other pages of [doc] (0-based) that draw a form showing text that the
     * forms called [names] on page [pageIndex] draw (themselves or inside them). [cache] keeps each page's forms between calls.
     */
    fun pagesSharing(doc: PDDocument, pageIndex: Int, names: Set<String>, cache: MutableMap<Int, Set<COSStream>>): Set<Int> {
        if (names.isEmpty() || pageIndex !in 0 until doc.numberOfPages) return emptySet()
        val page = doc.getPage(pageIndex)
        val resources = page.resources?.cosObject ?: return emptySet()
        val xobjects = resources.getDictionaryObject(XOBJECT) as? COSDictionary ?: return emptySet()
        val mine = identitySet<COSStream>()
        for (name in names) {
            val stream = xobjects.getDictionaryObject(COSName.getPDFName(name)) as? COSStream ?: continue
            if (stream.getCOSName(COSName.SUBTYPE) != COSName.FORM) continue
            mine += stream
            mine += drawnForms(PDFormXObject(stream), stream.getDictionaryObject(COSName.RESOURCES) as? COSDictionary ?: resources)
        }
        val texty = mine.filter { showsText(it) }
        if (texty.isEmpty()) return emptySet()
        val out = HashSet<Int>()
        for (index in 0 until doc.numberOfPages) {
            if (index == pageIndex) continue
            val drawn = cache.getOrPut(index) {
                runCatching { doc.getPage(index).let { drawnForms(it, it.resources?.cosObject) } }.getOrDefault(emptySet())
            }
            if (texty.any { it in drawn }) out += index
        }
        return out
    }

    private fun <T> identitySet(): MutableSet<T> = Collections.newSetFromMap(IdentityHashMap())

    private fun showsText(stream: COSStream): Boolean = runCatching {
        PDFStreamParser(PDFormXObject(stream)).also { it.parse() }.tokens.any { (it as? Operator)?.name in TEXT_SHOWING }
    }.getOrDefault(true)

    private val TEXT_SHOWING = setOf("Tj", "TJ", "'", "\"")

    /** The names the instructions [tokens] draw with `Do`. */
    private fun doNames(tokens: List<Any>): Set<COSName> {
        val out = HashSet<COSName>()
        for (i in tokens.indices) if ((tokens[i] as? Operator)?.name == "Do") (tokens.getOrNull(i - 1) as? COSName)?.let(out::add)
        return out
    }

    /** Every form [content] draws, with [resources], and those they draw in turn (to [MAX_DEPTH] levels). */
    private fun drawnForms(content: com.tom_roush.pdfbox.contentstream.PDContentStream, resources: COSDictionary?): Set<COSStream> {
        val out = identitySet<COSStream>()
        fun walk(content: com.tom_roush.pdfbox.contentstream.PDContentStream, resources: COSDictionary?, depth: Int) {
            if (depth > MAX_DEPTH + 2) return
            val xobjects = resources?.getDictionaryObject(XOBJECT) as? COSDictionary ?: return
            val names = runCatching { doNames(PDFStreamParser(content).also { it.parse() }.tokens) }.getOrDefault(emptySet())
            for (name in names) {
                val stream = xobjects.getDictionaryObject(name) as? COSStream ?: continue
                if (stream.getCOSName(COSName.SUBTYPE) != COSName.FORM || !out.add(stream)) continue
                walk(PDFormXObject(stream), stream.getDictionaryObject(COSName.RESOURCES) as? COSDictionary ?: resources, depth + 1)
            }
        }
        walk(content, resources, 0)
        return out
    }

    /** A copy of [resources] whose /XObject (a copy of [xobjects]) lacks [names]. */
    private fun without(resources: COSDictionary, xobjects: COSDictionary, names: List<COSName>): COSDictionary {
        val copy = COSDictionary()
        for (key in resources.keySet()) copy.setItem(key, resources.getItem(key))
        val list = COSDictionary()
        for (key in xobjects.keySet()) if (key !in names) list.setItem(key, xobjects.getItem(key))
        copy.setItem(XOBJECT, list)
        return copy
    }

    /** Whether a page under the /Pages node [node] takes its resources from it (has none of its own on the way down). */
    private fun anyInherits(node: COSDictionary): Boolean {
        val kids = node.getDictionaryObject(COSName.KIDS) as? COSArray ?: return false
        for (i in 0 until kids.size()) {
            val kid = kids.getObject(i) as? COSDictionary ?: continue
            if (kid.containsKey(COSName.RESOURCES)) continue
            if (kid.getCOSName(COSName.TYPE) == COSName.PAGES) { if (anyInherits(kid)) return true } else return true
        }
        return false
    }

    /** Each object reachable in [doc] whose /Resources list one of [forms] as an XObject, with the names it lists them by. */
    private fun owners(doc: PDDocument, forms: Set<COSStream>): List<Pair<COSDictionary, List<COSName>>> {
        val out = ArrayList<Pair<COSDictionary, List<COSName>>>()
        visit(doc) { dict ->
            val xobjects = (dict.getDictionaryObject(COSName.RESOURCES) as? COSDictionary)?.getDictionaryObject(XOBJECT) as? COSDictionary
            val names = xobjects?.keySet()?.filter { (xobjects.getDictionaryObject(it) as? COSStream)?.let(forms::contains) == true }.orEmpty()
            if (names.isNotEmpty()) out += dict to names
            false
        }
        return out
    }

    /** Whether any of [forms] can still be reached from the document's trailer (so a full save writes it). */
    private fun reachable(doc: PDDocument, forms: Set<COSStream>): Boolean {
        var found = false
        visit(doc) { dict -> (dict is COSStream && dict in forms).also { if (it) found = true } }
        return found
    }

    /** Calls [onDict] for each dictionary and stream reachable from [doc]'s trailer, once; stops when it answers true. */
    private fun visit(doc: PDDocument, onDict: (COSDictionary) -> Boolean) {
        val seen = identitySet<COSBase>()
        val stack = ArrayDeque<COSBase>()
        stack += doc.document.trailer
        while (stack.isNotEmpty()) {
            val node = stack.removeLast().let { if (it is COSObject) it.getObject() else it } ?: continue
            if (!seen.add(node)) continue
            when (node) {
                is COSDictionary -> {
                    if (onDict(node)) return
                    for (value in node.values) value?.let { stack += it }
                }
                is COSArray -> for (i in 0 until node.size()) node.get(i)?.let { stack += it }
                else -> Unit
            }
        }
    }

    /** Puts the page's names for the resources [operator] uses in place of the form's, in [operands]. */
    private fun rename(operator: Operator, operands: MutableList<Any>, names: Names) {
        fun at(index: Int, category: COSName, onlyOwn: Boolean = false) {
            val name = operands.getOrNull(index) as? COSName ?: return
            if (onlyOwn && !names.has(category, name)) return
            operands[index] = names.of(category, name)
        }
        when (operator.name) {
            "Tf" -> at(0, FONT)
            "Do" -> at(operands.lastIndex, XOBJECT)
            "gs" -> at(0, EXT_G_STATE)
            "sh" -> at(0, SHADING)
            "cs", "CS" -> at(0, COLOR_SPACE, onlyOwn = true)
            "scn", "SCN" -> at(operands.lastIndex, PATTERN, onlyOwn = true)
            "BDC", "DP" -> at(1, PROPERTIES, onlyOwn = true)
            "BI" -> {
                val parameters = operator.imageParameters ?: return
                for (key in listOf(COSName.CS, COSName.COLORSPACE)) {
                    val name = parameters.getItem(key) as? COSName ?: continue
                    if (names.has(COLOR_SPACE, name)) parameters.setItem(key, names.of(COLOR_SPACE, name))
                }
            }
        }
    }
}
