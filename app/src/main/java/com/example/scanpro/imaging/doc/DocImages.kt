package com.example.scanpro.imaging.doc

import android.graphics.BitmapFactory
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/**
 * The pictures of a PDF page as the editor takes hold of them: each one the page's own content draws, with where it is
 * ([scan]), and the changes the person made written into the page ([apply]): a picture moved or resized gets a new
 * transformation (`q … cm /Name Do Q`), a deleted one's instruction is taken out, a replaced one is drawn from a new
 * image. A picture's data that nothing draws any more is taken out of the page's resources, so a whole save leaves it
 * out of the file; it stays only while another page (or another place on this one, or a drawing that uses the page's
 * resources) still draws it.
 *
 * Left alone ([ImageLock]): pictures inside a drawing (a form XObject), inline pictures, ones cut by a clip, ones set at
 * a slant, stencil masks, and the photo that is a scanned page.
 */
internal object DocImages {
    /** Makes the image of a replacement picture file for [PDDocument]; null when it cannot be read. */
    fun interface Source {
        fun load(doc: PDDocument, file: File): PDImageXObject?
    }

    /** The phone's: a JPEG is stored as it is, anything else without loss (its see-through parts kept). */
    object AndroidSource : Source {
        override fun load(doc: PDDocument, file: File): PDImageXObject? = runCatching {
            val head = file.inputStream().use { s -> ByteArray(3).also { s.read(it) } }
            val jpeg = head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte() && head[2] == 0xFF.toByte()
            if (jpeg) file.inputStream().use { JPEGFactory.createFromStream(doc, it) }
            else BitmapFactory.decodeFile(file.path)?.let { bitmap -> try { LosslessFactory.createFromImage(doc, bitmap) } finally { bitmap.recycle() } }
        }.getOrNull()
    }

    /** What [apply] did: pictures changed, and the ids of those it could not change. */
    class Result(val changed: Int, val failed: List<Int>)

    /**
     * The pictures on page [pageIndex], in drawing order: those of the page's own content carry their number among
     * them as [DocImage.id] (what [apply] finds them by); those of [fixed] that are inside a drawing come after, with
     * ids below zero.
     */
    fun scan(doc: PDDocument, pageIndex: Int, fixed: List<FixedItem> = emptyList()): List<DocImage> {
        val page = doc.getPage(pageIndex)
        val objects = runCatching { DocObjects.scan(doc, pageIndex) }.getOrDefault(emptyList()).filter { it.kind == DocObjects.Kind.IMAGE }
        val out = ArrayList<DocImage>()
        objects.forEachIndexed { k, o ->
            val name = o.name
            val lock = when {
                name == null -> ImageLock.INLINE
                o.clipped -> ImageLock.CLIPPED
                !upright(o) -> ImageLock.TURNED
                // A stencil, or anything that is not a picture this can read: left alone.
                runCatching { (page.resources?.getXObject(name) as? PDImageXObject)?.isStencil }.getOrNull() != false -> ImageLock.MASK
                o.rect.width < 1f || o.rect.height < 1f -> ImageLock.MASK
                else -> null
            }
            out += DocImage(k, o.rect, lock)
        }
        var inner = -1
        for (f in fixed) if (f is FixedItem.Image && out.none { near(it.rect, f.rect) }) out += DocImage(inner--, f.rect, ImageLock.IN_DRAWING)
        return out
    }

    private fun near(a: DocRect, b: DocRect) = abs(a.left - b.left) < 1f && abs(a.top - b.top) < 1f && abs(a.right - b.right) < 1f && abs(a.bottom - b.bottom) < 1f

    /** Drawn level: its sides along the page's (turned by quarter turns or mirrored is level too). */
    private fun upright(o: DocObjects.PageObject): Boolean {
        val m = o.ctm
        val size = max(max(abs(m.scaleX), abs(m.scaleY)), max(abs(m.shearX), abs(m.shearY)))
        if (size <= 0f) return false
        val slack = 0.002f * size
        return (abs(m.shearX) <= slack && abs(m.shearY) <= slack) || (abs(m.scaleX) <= slack && abs(m.scaleY) <= slack)
    }

    /**
     * Writes [changes] (pictures of page [pageIndex] as they are to be: moved, resized, [DocImage.deleted] or with a
     * [DocImage.replacement]) into the page. Locked pictures and ones the page no longer has are reported as failed.
     */
    fun apply(doc: PDDocument, pageIndex: Int, changes: List<DocImage>, source: Source = AndroidSource): Result {
        if (changes.isEmpty()) return Result(0, emptyList())
        val page = doc.getPage(pageIndex)
        val objects = DocObjects.scan(doc, pageIndex).filter { it.kind == DocObjects.Kind.IMAGE }
        val parser = PDFStreamParser(page)
        parser.parse()
        val tokens = parser.tokens
        val opAt = ArrayList<Int>()
        tokens.forEachIndexed { i, t -> if (t is Operator) opAt += i }
        val shape = DocObjects.Shape(page)
        val before = HashMap<Int, List<Any>>()
        val after = HashSet<Int>()
        val dropped = HashSet<Int>()
        val renamed = HashMap<Int, COSName>()
        val gone = LinkedHashSet<COSName>()
        val failed = ArrayList<Int>()
        var changed = 0
        for (c in changes) {
            val o = objects.getOrNull(c.id)
            val name = o?.name
            val at = o?.let { opAt.getOrNull(it.firstOp) }
            if (o == null || name == null || at == null || at < 1 || c.lock != null || tokens[at - 1] != name || (tokens[at] as? Operator)?.name != "Do") { failed += c.id; continue }
            if (c.deleted) {
                dropped += at - 1; dropped += at
                gone += name; changed++
                continue
            }
            val old = floatArrayOf(o.ctm.scaleX, o.ctm.shearY, o.ctm.shearX, o.ctm.scaleY, o.ctm.translateX, o.ctm.translateY)
            val inverse = inverse(old)
            if (inverse == null || c.rect.width < 0.5f || c.rect.height < 0.5f) { failed += c.id; continue }
            var placed = old
            val file = c.replacement?.let(::File)
            if (file != null) {
                val image = runCatching { source.load(doc, file) }.getOrNull()
                if (image == null) { failed += c.id; continue }
                val resources = page.resources ?: com.tom_roush.pdfbox.pdmodel.PDResources().also { page.resources = it }
                renamed[at - 1] = resources.add(image)
                gone += name
                // The new picture stands as it was chosen, whatever way round the old one was drawn.
                val (bx, by) = shape.page(c.rect.left, c.rect.bottom)
                val (rx, ry) = shape.page(c.rect.right, c.rect.bottom)
                val (tx, ty) = shape.page(c.rect.left, c.rect.top)
                placed = floatArrayOf(rx - bx, ry - by, tx - bx, ty - by, bx, by)
            } else if (abs(c.rect.left - o.rect.left) > 0.01f || abs(c.rect.top - o.rect.top) > 0.01f || abs(c.rect.right - o.rect.right) > 0.01f || abs(c.rect.bottom - o.rect.bottom) > 0.01f) {
                placed = multiply(old, pageMap(shape, o.rect, c.rect))
            }
            if (!placed.contentEquals(old)) {
                val m = multiply(placed, inverse)
                before[at - 1] = listOf<Any>(Operator.getOperator("q"), *Array<COSBase>(6) { COSFloat(m[it]) }, Operator.getOperator("cm"))
                after += at
            }
            changed++
        }
        if (changed == 0) return Result(0, failed)
        val out = ArrayList<Any>(tokens.size + 16)
        tokens.forEachIndexed { i, t ->
            before[i]?.let(out::addAll)
            if (i !in dropped) out += renamed[i] ?: t
            if (i in after) out += Operator.getOperator("Q")
        }
        val stream = PDStream(doc)
        stream.createOutputStream(COSName.FLATE_DECODE).use { ContentStreamWriter(it).writeTokens(out) }
        page.setContents(stream)
        forget(doc, page, gone)
        return Result(changed, failed)
    }

    /**
     * Takes each of [names] out of [page]'s pictures when nothing draws it any more: not this page, and no other page
     * that shares the same resources. A whole save then leaves its data out of the file.
     */
    private fun forget(doc: PDDocument, page: PDPage, names: Collection<COSName>) {
        val resources = page.resources ?: return
        val xobjects = resources.cosObject.getCOSDictionary(COSName.XOBJECT) ?: return
        val sharing = doc.pages.filter { it.resources?.cosObject === resources.cosObject }
        fun draws(tokens: List<Any>, name: COSName) = tokens.indices.any { i -> i > 0 && (tokens[i] as? Operator)?.name == "Do" && tokens[i - 1] == name }
        // A drawing with no resources of its own draws with the page's: a picture it draws must stay. One that cannot be
        // read keeps them all.
        var unreadable = false
        val bare = xobjects.keySet().mapNotNull { key ->
            val form = xobjects.getDictionaryObject(key) as? COSStream ?: return@mapNotNull null
            if (form.getCOSName(COSName.SUBTYPE) != COSName.FORM || form.getDictionaryObject(COSName.RESOURCES) != null) return@mapNotNull null
            runCatching { PDFStreamParser(PDFormXObject(form)).also { it.parse() }.tokens }.getOrElse { unreadable = true; null }
        }
        for (name in names) {
            val drawn = unreadable || bare.any { draws(it, name) } ||
                sharing.any { p -> runCatching { draws(PDFStreamParser(p).also { it.parse() }.tokens, name) }.getOrDefault(true) }
            if (!drawn) xobjects.removeItem(name)
        }
    }

    // ---- transformations: `[x y 1] × [a b 0; c d 0; e f 1]`, as six numbers a b c d e f ---------------------------------

    private fun multiply(m: FloatArray, n: FloatArray) = floatArrayOf(
        m[0] * n[0] + m[1] * n[2], m[0] * n[1] + m[1] * n[3],
        m[2] * n[0] + m[3] * n[2], m[2] * n[1] + m[3] * n[3],
        m[4] * n[0] + m[5] * n[2] + n[4], m[4] * n[1] + m[5] * n[3] + n[5]
    )

    private fun inverse(m: FloatArray): FloatArray? {
        val det = m[0] * m[3] - m[1] * m[2]
        if (abs(det) < 1e-9f) return null
        return floatArrayOf(m[3] / det, -m[1] / det, -m[2] / det, m[0] / det, (m[2] * m[5] - m[3] * m[4]) / det, (m[1] * m[4] - m[0] * m[5]) / det)
    }

    /** In page coordinates, what takes the display box [from] to [to] (a move and a stretch). */
    private fun pageMap(shape: DocObjects.Shape, from: DocRect, to: DocRect): FloatArray {
        val sx = to.width / from.width
        val sy = to.height / from.height
        fun moved(x: Float, y: Float): Pair<Float, Float> {
            val (dx, dy) = shape.point(x, y)
            return shape.page(to.left + (dx - from.left) * sx, to.top + (dy - from.top) * sy)
        }
        val (ox, oy) = moved(0f, 0f)
        val (ax, ay) = moved(1f, 0f)
        val (bx, by) = moved(0f, 1f)
        return floatArrayOf(ax - ox, ay - oy, bx - ox, by - oy, ox, oy)
    }
}
