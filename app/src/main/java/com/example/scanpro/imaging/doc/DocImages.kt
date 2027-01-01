package com.example.scanpro.imaging.doc

import android.graphics.BitmapFactory
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDMetadata
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap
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
 * Left alone ([ImageLock]): pictures inside a drawing (a form XObject), inline pictures, ones under a clip that is not
 * their own or under a soft mask, ones set at a slant, stencil masks, and the photo that is a scanned page.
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

    /**
     * What [apply] did: pictures changed, the ids of those it could not change, and for the ones taken off or replaced
     * the numbers (MCID) of the marked content that held them, whose descriptions [unlabel] takes out.
     */
    class Result(val changed: Int, val failed: List<Int>, val marked: List<Int> = emptyList(), val gone: Int = 0)

    /**
     * The pictures on page [pageIndex], in drawing order: those of the page's own content carry their number among
     * them as [DocImage.id] (what [apply] finds them by); those inside a drawing come after, with ids below zero.
     */
    fun scan(doc: PDDocument, pageIndex: Int): List<DocImage> {
        val page = doc.getPage(pageIndex)
        val inner = ArrayList<DocRect>()
        val objects = runCatching { DocObjects.scan(doc, pageIndex, inner) }.getOrDefault(emptyList()).filter { it.kind == DocObjects.Kind.IMAGE }
        // The page's instructions, read only when a picture has a clip of its own to check.
        val content by lazy { runCatching { Content(page) }.getOrNull() }
        val out = ArrayList<DocImage>()
        objects.forEachIndexed { k, o ->
            val name = o.name
            val lock = when {
                name == null -> ImageLock.INLINE
                o.clipped -> ImageLock.CLIPPED
                o.group != null && content?.group(o) == null -> ImageLock.CLIPPED
                !upright(o) -> ImageLock.TURNED
                // A stencil, or anything that is not a picture this can read: left alone.
                runCatching { (page.resources?.getXObject(name) as? PDImageXObject)?.isStencil }.getOrNull() != false -> ImageLock.MASK
                o.rect.width < 1f || o.rect.height < 1f -> ImageLock.MASK
                else -> null
            }
            out += DocImage(k, o.rect, lock)
        }
        inner.forEachIndexed { k, rect -> if (rect.width >= 2f && rect.height >= 2f) out += DocImage(-1 - k, rect, ImageLock.IN_DRAWING) }
        return out
    }

    /** A page's instructions as the parser gives them, and where each instruction is among them. */
    private class Content(page: PDPage) {
        val tokens: MutableList<Any> = PDFStreamParser(page).also { it.parse() }.tokens
        val opAt = ArrayList<Int>().also { at -> tokens.forEachIndexed { i, t -> if (t is Operator) at += i } }

        /**
         * Where the `q` and the `Q` of [o]'s own clip group are, when the group holds nothing but that clip and this
         * one picture (`q … re W n … cm … /Name Do … Q`, groups inside it allowed); else null.
         */
        fun group(o: DocObjects.PageObject): Pair<Int, Int>? {
            val open = o.group?.let { opAt.getOrNull(it.qOp) } ?: return null
            if ((tokens[open] as? Operator)?.name != "q") return null
            var depth = 0
            var boxes = 0; var clips = 0; var ends = 0; var draws = 0
            for (i in open + 1 until tokens.size) {
                when ((tokens[i] as? Operator)?.name ?: continue) {
                    "q" -> depth++
                    "Q" -> {
                        if (depth == 0) return if (boxes == 1 && clips == 1 && ends == 1 && draws == 1) open to i else null
                        depth--
                    }
                    "re" -> boxes++
                    "W", "W*" -> clips++
                    "n" -> ends++
                    "Do" -> draws++
                    "cm", "BMC", "BDC", "EMC" -> Unit
                    else -> return null
                }
            }
            return null
        }

        /** The property list of the marked content that most closely holds the instruction at token [at] (`… BDC`), or null. */
        fun marked(at: Int, resources: PDResources?): COSDictionary? {
            val open = ArrayList<Int>()
            for (i in 0 until at) when ((tokens[i] as? Operator)?.name) {
                "BDC", "BMC" -> open += i
                "EMC" -> open.removeLastOrNull()
            }
            val i = open.lastOrNull()?.takeIf { (tokens[it] as Operator).name == "BDC" && it > 0 } ?: return null
            return when (val list = tokens[i - 1]) {
                is COSDictionary -> list
                is COSName -> (resources?.cosObject?.getDictionaryObject(COSName.PROPERTIES) as? COSDictionary)?.getDictionaryObject(list) as? COSDictionary
                else -> null
            }
        }
    }

    private val WORDS = listOf(COSName.ALT, COSName.ACTUAL_TEXT, COSName.E)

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
     * A picture with a clip of its own ([DocObjects.ClipGroup]) is moved and resized together with that clip. The
     * descriptions written beside a picture taken off or replaced (/Alt, /ActualText, /E in the property list round
     * it) go too; the caller clears those of its structure element with [unlabel].
     */
    fun apply(doc: PDDocument, pageIndex: Int, changes: List<DocImage>, source: Source = AndroidSource): Result {
        if (changes.isEmpty()) return Result(0, emptyList())
        val page = doc.getPage(pageIndex)
        val objects = DocObjects.scan(doc, pageIndex).filter { it.kind == DocObjects.Kind.IMAGE }
        val content = Content(page)
        val tokens = content.tokens
        val shape = DocObjects.Shape(page)
        val before = HashMap<Int, MutableList<Any>>()
        val after = HashMap<Int, Int>()
        val dropped = HashSet<Int>()
        val renamed = HashMap<Int, COSName>()
        val gone = LinkedHashSet<COSName>()
        val marked = ArrayList<Int>()
        val failed = ArrayList<Int>()
        var changed = 0
        var removed = 0
        /** `q m cm` before token [from] and `Q` after token [to]. */
        fun wrap(from: Int, to: Int, m: FloatArray) {
            before.getOrPut(from) { ArrayList() }.addAll(listOf<Any>(Operator.getOperator("q"), *Array<COSBase>(6) { COSFloat(m[it]) }, Operator.getOperator("cm")))
            after[to] = (after[to] ?: 0) + 1
        }
        /** The picture drawn at token [at] is gone from the page: so are the words that described it. */
        fun described(at: Int) {
            removed++
            val list = content.marked(at, page.resources) ?: return
            list.getInt(COSName.MCID, -1).takeIf { it >= 0 }?.let { marked += it }
            for (key in WORDS) list.removeItem(key)
        }
        for (c in changes) {
            val o = objects.getOrNull(c.id)
            val name = o?.name
            val at = o?.let { content.opAt.getOrNull(it.firstOp) }
            val group = o?.group?.let { content.group(o) }
            if (o == null || name == null || at == null || at < 1 || c.lock != null || o.clipped || (o.group != null && group == null) ||
                tokens[at - 1] != name || (tokens[at] as? Operator)?.name != "Do"
            ) { failed += c.id; continue }
            if (c.deleted) {
                dropped += at - 1; dropped += at
                gone += name; changed++
                described(at)
                continue
            }
            val old = floatArrayOf(o.ctm.scaleX, o.ctm.shearY, o.ctm.shearX, o.ctm.scaleY, o.ctm.translateX, o.ctm.translateY)
            val inverse = inverse(old)
            if (inverse == null || c.rect.width < 0.5f || c.rect.height < 0.5f) { failed += c.id; continue }
            // What is put before the picture's own instruction: for a replacement, what stands it upright in the old
            // picture's box, whatever way round that one was drawn.
            var atPicture = IDENTITY
            val file = c.replacement?.let(::File)
            if (file != null) {
                val image = runCatching { source.load(doc, file) }.getOrNull()
                if (image == null) { failed += c.id; continue }
                val resources = page.resources ?: PDResources().also { page.resources = it }
                renamed[at - 1] = resources.add(image)
                gone += name
                described(at)
                val (bx, by) = shape.page(o.rect.left, o.rect.bottom)
                val (rx, ry) = shape.page(o.rect.right, o.rect.bottom)
                val (tx, ty) = shape.page(o.rect.left, o.rect.top)
                atPicture = multiply(floatArrayOf(rx - bx, ry - by, tx - bx, ty - by, bx, by), inverse)
            }
            if (abs(c.rect.left - o.rect.left) > 0.01f || abs(c.rect.top - o.rect.top) > 0.01f || abs(c.rect.right - o.rect.right) > 0.01f || abs(c.rect.bottom - o.rect.bottom) > 0.01f) {
                // The move and stretch, as seen on the page, said in the coordinates in force where it is written.
                val map = pageMap(shape, o.rect, c.rect)
                val base = o.group?.ctm?.let { floatArrayOf(it.scaleX, it.shearY, it.shearX, it.scaleY, it.translateX, it.translateY) }
                val baseInverse = base?.let(::inverse)
                if (group != null && base != null && baseInverse != null) wrap(group.first, group.second, multiply(multiply(base, map), baseInverse))
                else if (group != null) { failed += c.id; continue }
                else atPicture = multiply(atPicture, multiply(multiply(old, map), inverse))
            }
            if (!atPicture.contentEquals(IDENTITY)) wrap(at - 1, at, atPicture)
            changed++
        }
        if (changed == 0) return Result(0, failed)
        val out = ArrayList<Any>(tokens.size + 16)
        tokens.forEachIndexed { i, t ->
            before[i]?.let(out::addAll)
            if (i !in dropped) out += renamed[i] ?: t
            repeat(after[i] ?: 0) { out += Operator.getOperator("Q") }
        }
        val stream = PDStream(doc)
        stream.createOutputStream(COSName.FLATE_DECODE).use { ContentStreamWriter(it).writeTokens(out) }
        page.setContents(stream)
        forget(doc, page, gone)
        return Result(changed, failed, marked, removed)
    }

    /** Draws [made], pictures the person put on [page], over everything it has; gives how many could not be read. */
    fun add(doc: PDDocument, page: PDPage, made: List<DocImage>, source: Source = AndroidSource): Int {
        val shape = DocObjects.Shape(page)
        var failed = 0
        com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page, com.tom_roush.pdfbox.pdmodel.PDPageContentStream.AppendMode.APPEND, true, true).use { stream ->
            for (m in made) {
                val image = m.replacement?.let { runCatching { source.load(doc, File(it)) }.getOrNull() }
                if (image == null || m.rect.width < 0.5f || m.rect.height < 0.5f) { failed++; continue }
                val (bx, by) = shape.page(m.rect.left, m.rect.bottom)
                val (rx, ry) = shape.page(m.rect.right, m.rect.bottom)
                val (tx, ty) = shape.page(m.rect.left, m.rect.top)
                stream.drawImage(image, com.tom_roush.pdfbox.util.Matrix(rx - bx, ry - by, tx - bx, ty - by, bx, by))
            }
        }
        return failed
    }

    private val IDENTITY = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)

    private fun xobjectsOf(resources: COSDictionary?): COSDictionary? = resources?.getDictionaryObject(COSName.XOBJECT) as? COSDictionary

    /** The names [tokens] draw: what stands before each `Do`. */
    internal fun drawnNames(tokens: List<Any>): Set<COSName> {
        val names = HashSet<COSName>()
        for (i in 1 until tokens.size) if ((tokens[i] as? Operator)?.name == "Do") (tokens[i - 1] as? COSName)?.let { names += it }
        return names
    }

    /**
     * Takes each of [names] out of [page]'s pictures when nothing draws it any more: no page and no drawing whose names
     * are looked up in the same list of pictures (the same /XObject dictionary, however many resources point at it),
     * and no drawing without resources of its own (which uses its caller's). Then the same picture listed, but not
     * drawn, under other pages' or drawings' names goes from those lists too: an entry nothing draws would alone keep
     * the picture's data in the file. A whole save then leaves it out.
     */
    private fun forget(doc: PDDocument, page: PDPage, names: Collection<COSName>) {
        if (names.isEmpty()) return
        val own = xobjectsOf(page.resources?.cosObject) ?: return
        // Everything that draws by name: the names it draws (null when its instructions cannot be read: it may draw
        // anything) and the list they are looked up in (null for a drawing without resources of its own). Only the names
        // are kept, never the instructions: those of every page of a long document together could fill the memory.
        class User(val drawn: Set<COSName>?, val names: COSDictionary?)
        val users = ArrayList<User>()
        val lists = Collections.newSetFromMap(IdentityHashMap<COSDictionary, Boolean>())
        val seen = Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>())
        val empty = COSDictionary()
        fun visit(list: COSDictionary?) {
            if (list == null || !lists.add(list)) return
            for (key in list.keySet().toList()) {
                val form = list.getDictionaryObject(key) as? COSStream ?: continue
                if (form.getCOSName(COSName.SUBTYPE) != COSName.FORM || !seen.add(form)) continue
                val resources = form.getDictionaryObject(COSName.RESOURCES) as? COSDictionary
                val inner = xobjectsOf(resources)
                users += User(runCatching { drawnNames(PDFStreamParser(PDFormXObject(form)).also { it.parse() }.tokens) }.getOrNull(), if (resources == null) null else inner ?: empty)
                visit(inner)
            }
        }
        for (p in doc.pages) {
            val list = xobjectsOf(p.resources?.cosObject)
            users += User(runCatching { drawnNames(PDFStreamParser(p).also { it.parse() }.tokens) }.getOrNull(), list ?: empty)
            visit(list)
        }
        fun drawn(list: COSDictionary, name: COSName) = users.any { u -> (u.names === list || u.names == null) && (u.drawn == null || name in u.drawn) }
        for (name in names) {
            val data = own.getDictionaryObject(name)
            if (drawn(own, name)) continue
            own.removeItem(name)
            if (data !is COSStream) continue
            for (other in lists) {
                if (other === own) continue
                for (key in other.keySet().toList()) if (other.getDictionaryObject(key) === data && !drawn(other, key)) other.removeItem(key)
            }
        }
    }

    /**
     * Takes the descriptions (/Alt, /ActualText, /E) off the structure elements that hold the marked content [mcids]
     * of [page]: the words that said what a picture showed, once the picture is taken off or replaced.
     */
    fun unlabel(doc: PDDocument, page: PDPage, mcids: Collection<Int>): Int {
        if (mcids.isEmpty()) return 0
        val root = doc.documentCatalog.structureTreeRoot?.cosObject ?: return 0
        var removed = 0
        val seen = Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>())
        val stack = ArrayDeque<COSBase>()
        stack += root
        fun onPage(d: COSDictionary?) = d?.getDictionaryObject(COSName.PG) === page.cosObject
        while (stack.isNotEmpty() && seen.size < 200_000) {
            val node = stack.removeLast().let { if (it is COSObject) it.`object` else it } ?: continue
            if (!seen.add(node)) continue
            when (node) {
                is COSArray -> for (k in 0 until node.size()) node.getObject(k)?.let { stack += it }
                is COSDictionary -> {
                    val kids = node.getDictionaryObject(COSName.K)
                    val list = if (kids is COSArray) (0 until kids.size()).mapNotNull { kids.getObject(it) } else listOfNotNull(kids)
                    // Its own content: a bare number, or a reference that may name the page itself.
                    val holds = node !== root && list.any { kid ->
                        when (kid) {
                            is COSInteger -> kid.intValue() in mcids && onPage(node)
                            is COSDictionary -> kid.getDictionaryObject(COSName.MCID)?.let { it is COSInteger && it.intValue() in mcids } == true &&
                                (onPage(kid) || (kid.getDictionaryObject(COSName.PG) == null && onPage(node)))
                            else -> false
                        }
                    }
                    if (holds) for (key in WORDS) if (node.getDictionaryObject(key) != null) { node.removeItem(key); removed++ }
                    kids?.let { stack += it }
                }
                else -> Unit
            }
        }
        return removed
    }

    private val XMP_THUMBNAILS = Regex("<(xmp|xap):Thumbnails>.*?</\\1:Thumbnails>", RegexOption.DOT_MATCHES_ALL)

    /** Takes the page pictures some programs keep in the document's XMP details (`xmp:Thumbnails`) out: they show the pages as they were. */
    fun dropXmpThumbnails(doc: PDDocument): Boolean = runCatching {
        val metadata = doc.documentCatalog.metadata ?: return false
        // Byte for byte as Latin-1, so nothing else in the packet changes whatever its encoding.
        val text = metadata.createInputStream().use { it.readBytes() }.toString(Charsets.ISO_8859_1)
        val cut = XMP_THUMBNAILS.replace(text, "")
        if (cut == text) return false
        doc.documentCatalog.metadata = PDMetadata(doc, ByteArrayInputStream(cut.toByteArray(Charsets.ISO_8859_1)))
        true
    }.getOrDefault(false)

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
