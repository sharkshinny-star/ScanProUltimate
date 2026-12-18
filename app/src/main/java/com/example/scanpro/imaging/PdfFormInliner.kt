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
 * BDC/EMC), and forms that draw themselves. The form objects are never changed, so another page that uses the same
 * form looks exactly as it did; the page gets its own copy of its resources before anything is added to them.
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

    /**
     * Draws into [page]'s content the forms its own `Do` instructions number [ops] draw (counted as the Edit PDF engine
     * counts the page's instructions, from 0); null draws in every form the page's content draws. Returns how many forms
     * were drawn in (0 leaves the page exactly as it was).
     */
    fun inline(doc: PDDocument, page: PDPage, ops: Set<Int>? = null): Int {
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
        if (gone.isNotEmpty()) {
            val xobjects = pageResources.writable(XOBJECT)
            gone.forEach(xobjects::removeItem)
        }
        val stream = PDStream(doc)
        stream.createOutputStream(COSName.FLATE_DECODE).use { ContentStreamWriter(it).writeTokens(out) }
        page.setContents(stream)
        return count
    }

    /** Instructions that stand for one `Do`, and how many forms they draw in. */
    private class Drawn(val tokens: List<Any>, val forms: Int)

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
                }
                if (token.name == "Do") {
                    val inner = operands.lastOrNull() as? COSName
                    val drawn = inner?.let { expand(it, formNames, page, depth + 1, path) }
                    if (drawn != null) {
                        body.addAll(drawn.tokens)
                        forms += drawn.forms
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
            return Drawn(out, forms)
        } catch (_: Exception) {
            return null
        } finally {
            path.remove(stream)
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
