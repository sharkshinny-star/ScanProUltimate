package com.example.scanpro.imaging

import com.example.scanpro.model.PdfPageSize
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.util.Matrix
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * Puts a PDF's pages on paper of one size (Merge's "make all pages A4"): a page is scaled to fit and centred, never
 * cropped or stretched, and a page wider than tall gets the paper on its side. The page's drawing instructions are
 * transformed, not redrawn as a picture, so text stays text, and links, form fields, notes and bookmark places move
 * with it. The preview uses the same [placement].
 */
internal object PdfPageFit {
    /** Where a page goes on its new paper, in points from the paper's bottom left corner. */
    data class Placement(val paperWidth: Float, val paperHeight: Float, val scale: Float, val left: Float, val bottom: Float)

    /** The paper of [size], upright, in points; null for [PdfPageSize.AUTO] (each page keeps its own size). */
    fun paper(size: PdfPageSize): PDRectangle? = when (size) {
        PdfPageSize.AUTO -> null
        PdfPageSize.A4 -> PDRectangle.A4
        PdfPageSize.LETTER -> PDRectangle.LETTER
        PdfPageSize.LEGAL -> PDRectangle.LEGAL
    }

    /** A page [width] by [height] on [size]; null when the size is kept. Any unit does for the page: only its shape counts. */
    fun placement(size: PdfPageSize, width: Float, height: Float): Placement? {
        val paper = paper(size) ?: return null
        if (!(width > 0f) || !(height > 0f)) return null
        val wide = width > height
        val pw = if (wide) paper.height else paper.width
        val ph = if (wide) paper.width else paper.height
        val scale = min(pw / width, ph / height)
        return Placement(pw, ph, scale, (pw - width * scale) / 2f, (ph - height * scale) / 2f)
    }

    /**
     * Puts every page of [doc] on [size]. Call it once the document's bookmarks and form are in place, so their places
     * move too. Returns how many pages were left as they were because their instructions cannot be read safely.
     */
    fun apply(doc: PDDocument, size: PdfPageSize): Int {
        if (paper(size) == null) return 0
        val moved = IdentityHashMap<COSBase, Matrix>()
        val done: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
        var left = 0
        for (page in doc.pages) {
            val box = page.cropBox
            // The paper is turned the way the page is seen; the page's own numbers are those before its rotation.
            val turned = page.rotation % 180 != 0
            val seen = if (turned) placement(size, box.height, box.width) else placement(size, box.width, box.height)
            if (seen == null) { left++; continue }
            val place = if (turned) Placement(seen.paperHeight, seen.paperWidth, seen.scale, seen.bottom, seen.left) else seen
            val unit = page.cosObject.getFloat(USER_UNIT, 1f)
            val fits = abs(place.paperWidth - box.width) < 1f && abs(place.paperHeight - box.height) < 1f && abs(unit - 1f) < 0.001f
            if (fits) continue
            val matrix = Matrix(place.scale, 0f, 0f, place.scale, place.left - box.lowerLeftX * place.scale, place.bottom - box.lowerLeftY * place.scale)
            val ok = try {
                resize(doc, page, box, place, matrix, done)
                true
            } catch (error: InterruptedException) {
                throw error
            } catch (_: Exception) {
                false
            }
            if (ok) moved[page.cosObject] = matrix else left++
        }
        if (moved.isNotEmpty()) moveDestinations(doc, moved)
        return left
    }

    private fun resize(doc: PDDocument, page: PDPage, box: PDRectangle, place: Placement, matrix: Matrix, done: MutableSet<COSBase>) {
        // Everything that can fail comes first, so a page is changed completely or not at all.
        val (unopened, open) = stackBalance(page)
        val resources = movedPatterns(doc, page.resources, matrix)
        val s = place.scale
        // The old page's edge is the clip: what the old page hid outside it must not appear in the new margin.
        val before = buildString {
            append("q\n").append(num(s)).append(" 0 0 ").append(num(s)).append(' ').append(num(matrix.translateX)).append(' ').append(num(matrix.translateY)).append(" cm\n")
            append(num(box.lowerLeftX)).append(' ').append(num(box.lowerLeftY)).append(' ').append(num(box.width)).append(' ').append(num(box.height)).append(" re W n\n")
            repeat(unopened) { append("q\n") }
        }
        val after = "\n" + "Q\n".repeat(open + 1)
        val first = PDStream(doc, before.toByteArray(Charsets.US_ASCII).inputStream())
        val last = PDStream(doc, after.toByteArray(Charsets.US_ASCII).inputStream())
        val contents = COSArray().apply {
            add(first.cosObject)
            when (val old = page.cosObject.getDictionaryObject(COSName.CONTENTS)) {
                is COSArray -> for (i in 0 until old.size()) add(old.get(i))
                is COSStream -> add(old)
                else -> Unit
            }
            add(last.cosObject)
        }
        if (resources != null) page.resources = resources
        page.cosObject.setItem(COSName.CONTENTS, contents)
        // The inner boxes (trim, bleed, art) describe the old paper; without them they are the new page.
        listOf(COSName.TRIM_BOX, COSName.BLEED_BOX, COSName.ART_BOX, USER_UNIT).forEach { page.cosObject.removeItem(it) }
        // The clip does not reach notes, links and fields: those the old page hid stay hidden.
        PdfMakeRoom.hideCroppedOffAnnotations(page)
        val paper = PDRectangle(place.paperWidth, place.paperHeight)
        page.mediaBox = paper
        page.cropBox = paper
        (page.cosObject.getDictionaryObject(COSName.ANNOTS) as? COSArray)?.let { list ->
            for (i in 0 until list.size()) (list.getObject(i) as? COSDictionary)?.let { moveAnnotation(it, matrix, done) }
        }
    }

    /**
     * How the page's own q and Q operators balance: the Q without a q before them (a page may not undo the move with
     * them), and the states still open at its end counted from the bottom of the stack.
     */
    private fun stackBalance(page: PDPage): Pair<Int, Int> {
        if (!page.hasContents()) return 0 to 0
        var depth = 0
        var lowest = 0
        val parser = PDFStreamParser(page)
        var token = parser.parseNextToken()
        while (token != null) {
            if (token is Operator) when (token.name) {
                "q" -> depth++
                "Q" -> { depth--; lowest = min(lowest, depth) }
            }
            token = parser.parseNextToken()
        }
        return -lowest to depth - lowest
    }

    /** [stackBalance], or 0 to 0 when the page's instructions cannot be read (the page is then taken as balanced). */
    internal fun stackBalanceOrNone(page: PDPage): Pair<Int, Int> = try {
        stackBalance(page)
    } catch (_: Exception) {
        0 to 0
    }

    /** [resources] with its patterns moved by [matrix] (a page's patterns ignore the page's own transform), or null when it has none. */
    private fun movedPatterns(doc: PDDocument, resources: PDResources?, matrix: Matrix): PDResources? {
        val all = resources?.cosObject ?: return null
        val patterns = all.getDictionaryObject(COSName.PATTERN) as? COSDictionary ?: return null
        if (patterns.size() == 0) return null
        val moved = COSDictionary()
        for (name in patterns.keySet()) {
            // Copies: another page may use the same pattern at another scale.
            val copy = when (val pattern = patterns.getDictionaryObject(name)) {
                is COSStream -> doc.document.createCOSStream().also { to ->
                    to.addAll(pattern)
                    pattern.createRawInputStream().use { from -> to.createRawOutputStream().use { from.copyTo(it) } }
                }
                is COSDictionary -> COSDictionary(pattern)
                else -> continue
            }
            val own = (copy.getDictionaryObject(COSName.MATRIX) as? COSArray)?.let(Matrix::createMatrix) ?: Matrix()
            copy.setItem(COSName.MATRIX, own.multiply(matrix).toCOSArray())
            moved.setItem(name, copy)
        }
        return PDResources(COSDictionary(all).apply { setItem(COSName.PATTERN, moved) })
    }

    /** Moves one annotation (link, note, form field, drawing): its appearance follows its rectangle. */
    private fun moveAnnotation(annotation: COSDictionary, matrix: Matrix, done: MutableSet<COSBase>) {
        if (!done.add(annotation)) return
        points(annotation, COSName.RECT, matrix, done)
        for (key in POINT_KEYS) points(annotation, key, matrix, done)
        (annotation.getDictionaryObject(COSName.INKLIST) as? COSArray)?.let { strokes ->
            for (i in 0 until strokes.size()) (strokes.getObject(i) as? COSArray)?.let { points(it, matrix, done) }
        }
        val s = matrix.scalingFactorX
        (annotation.getDictionaryObject(COSName.RD) as? COSArray)?.takeIf { done.add(it) }?.let { insets ->
            for (i in 0 until insets.size()) (insets.getObject(i) as? COSNumber)?.let { insets.set(i, COSFloat(it.floatValue() * s)) }
        }
    }

    private fun points(owner: COSDictionary, key: COSName, matrix: Matrix, done: MutableSet<COSBase>) {
        (owner.getDictionaryObject(key) as? COSArray)?.let { points(it, matrix, done) }
    }

    /** Every x, y pair of [array] through [matrix]; an array that is not all numbers stays as it is. */
    private fun points(array: COSArray, matrix: Matrix, done: MutableSet<COSBase>) {
        if (array.size() % 2 != 0 || (0 until array.size()).any { array.getObject(it) !is COSNumber } || !done.add(array)) return
        for (i in 0 until array.size() step 2) {
            val x = (array.getObject(i) as COSNumber).floatValue()
            val y = (array.getObject(i + 1) as COSNumber).floatValue()
            val to = matrix.transformPoint(x, y)
            array.set(i, COSFloat(to.x))
            array.set(i + 1, COSFloat(to.y))
        }
    }

    /** The places that bookmarks and links open: they name a point on a page, which has moved with its page. */
    private fun moveDestinations(doc: PDDocument, moved: Map<COSBase, Matrix>) {
        val done: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
        fun destinationsOf(item: COSDictionary) {
            (item.getDictionaryObject(COSName.DEST) as? COSArray)?.let { moveDestination(it, moved, done) }
            val action = item.getDictionaryObject(COSName.A) as? COSDictionary ?: return
            (action.getDictionaryObject(COSName.D) as? COSArray)?.let { moveDestination(it, moved, done) }
        }
        for (page in doc.pages) (page.cosObject.getDictionaryObject(COSName.ANNOTS) as? COSArray)?.let { list ->
            for (i in 0 until list.size()) (list.getObject(i) as? COSDictionary)?.let(::destinationsOf)
        }
        val waiting = ArrayDeque<COSDictionary>()
        val seen: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
        doc.documentCatalog.documentOutline?.cosObject?.let { waiting += it }
        while (waiting.isNotEmpty()) {
            val item = waiting.removeFirst()
            if (!seen.add(item)) continue
            destinationsOf(item)
            listOf(COSName.FIRST, COSName.NEXT).forEach { key -> (item.getDictionaryObject(key) as? COSDictionary)?.let { waiting += it } }
        }
    }

    private fun moveDestination(target: COSArray, moved: Map<COSBase, Matrix>, done: MutableSet<COSBase>) {
        val matrix = moved[if (target.size() > 0) target.getObject(0) else return] ?: return
        if (!done.add(target)) return
        fun x(at: Int) = (at < target.size()).let { if (it) target.getObject(at) as? COSNumber else null }?.let { target.set(at, COSFloat(it.floatValue() * matrix.scalingFactorX + matrix.translateX)) }
        fun y(at: Int) = (at < target.size()).let { if (it) target.getObject(at) as? COSNumber else null }?.let { target.set(at, COSFloat(it.floatValue() * matrix.scalingFactorY + matrix.translateY)) }
        when ((target.getObject(1) as? COSName)?.name) {
            "XYZ" -> { x(2); y(3) }
            "FitH", "FitBH" -> y(2)
            "FitV", "FitBV" -> x(2)
            "FitR" -> { x(2); y(3); x(4); y(5) }
        }
    }

    /** A number as PDF writes it: a full stop for the decimals in every language, and no exponent. */
    internal fun num(value: Float): String = String.format(Locale.ROOT, "%.5f", value)

    private val USER_UNIT = COSName.getPDFName("UserUnit")
    private val POINT_KEYS = listOf(COSName.QUADPOINTS, COSName.getPDFName("Vertices"), COSName.L, COSName.getPDFName("CL"))
}
