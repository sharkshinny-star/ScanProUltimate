package com.example.scanpro.imaging

import android.content.Context
import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.userRequire
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PageMode
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageXYZDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Bookmarks editor (N5): reads a PDF's outline as a flat list with nesting levels, edits it (add, rename, delete, move,
 * indent, outdent, target page), suggests a table of contents from the text's headings, and writes a fresh outline.
 * Everything else in the file (pages, form, annotations, metadata) is left as it is.
 *
 * The tree is held as a list in reading order where each entry has a [Bookmark.level]: an entry's children are the
 * entries straight after it with a higher level. [normalise] keeps that well formed (the first entry at level 0, no
 * entry more than one level deeper than the one before it).
 */
object PdfBookmarkTools {

    /**
     * One bookmark. [page] is 0-based, or -1 when the file's bookmark leads somewhere this editor cannot show (another
     * file, a web address, a broken link); such an entry keeps its original action when saved, through [sourceIndex]
     * (its place in the file's own outline, in reading order). [top] is the height on the page (in PDF points from the
     * page's foot) the bookmark scrolls to, or null for the whole page.
     */
    data class Bookmark(
        val title: String,
        val page: Int,
        val level: Int = 0,
        val top: Float? = null,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val sourceIndex: Int = -1
    )

    /** What the editor opens with: the file's bookmarks and its page count. */
    data class Outline(val bookmarks: List<Bookmark>, val pageCount: Int)

    /** Deepest nesting the editor offers (and reads); deeper bookmarks are kept at this level. */
    const val MAX_LEVEL = 8

    /** Guards against a damaged outline that loops back on itself. */
    private const val MAX_ITEMS = 5_000

    // ------------------------------------------------------------------ reading

    suspend fun read(context: Context, uri: Uri): Outline = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "bm_read_${UUID.randomUUID()}.pdf")
        try {
            PdfToolsEngine.loadPdf(temp).use { read(it) }
        } finally {
            temp.delete()
        }
    }

    internal fun read(doc: PDDocument): Outline {
        val pageIndex = pageIndex(doc)
        val out = ArrayList<Bookmark>()
        val outline = runCatching { doc.documentCatalog.documentOutline }.getOrNull()
        if (outline != null) {
            var counter = 0
            val seen: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
            fun walk(item: PDOutlineItem, level: Int) {
                if (out.size >= MAX_ITEMS || !seen.add(item.cosObject)) return
                val index = counter++
                val page = runCatching { item.findDestinationPage(doc) }.getOrNull()?.let { pageIndex[it.cosObject] } ?: -1
                val top = runCatching { (item.destination as? PDPageXYZDestination)?.top }.getOrNull()?.takeIf { it >= 0 }?.toFloat()
                out += Bookmark(
                    title = (item.title ?: "").trim(),
                    page = page,
                    level = level.coerceAtMost(MAX_LEVEL),
                    top = top,
                    bold = item.isBold,
                    italic = item.isItalic,
                    sourceIndex = index
                )
                runCatching { item.children().toList() }.getOrDefault(emptyList()).forEach { walk(it, level + 1) }
            }
            runCatching { outline.children().toList() }.getOrDefault(emptyList()).forEach { walk(it, 0) }
        }
        return Outline(normalise(out), doc.numberOfPages)
    }

    private fun pageIndex(doc: PDDocument): Map<COSBase, Int> {
        val map = IdentityHashMap<COSBase, Int>()
        doc.pages.forEachIndexed { i, page -> map[page.cosObject] = i }
        return map
    }

    /** The file's own outline items in reading order (the order [Bookmark.sourceIndex] counts in). */
    private fun sourceItems(doc: PDDocument): List<PDOutlineItem> {
        val out = ArrayList<PDOutlineItem>()
        val outline = runCatching { doc.documentCatalog.documentOutline }.getOrNull() ?: return out
        val seen: MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())
        fun walk(item: PDOutlineItem) {
            if (out.size >= MAX_ITEMS || !seen.add(item.cosObject)) return
            out += item
            runCatching { item.children().toList() }.getOrDefault(emptyList()).forEach(::walk)
        }
        runCatching { outline.children().toList() }.getOrDefault(emptyList()).forEach(::walk)
        return out
    }

    // ------------------------------------------------------------------ editing (pure list operations)

    /** Makes [list] a well-formed tree: the first entry at level 0 and each entry at most one level below the one before. */
    fun normalise(list: List<Bookmark>): List<Bookmark> {
        var previous = -1
        return list.map { b ->
            val level = b.level.coerceIn(0, minOf(previous + 1, MAX_LEVEL))
            previous = level
            if (level == b.level) b else b.copy(level = level)
        }
    }

    /** The index just past [index]'s last descendant. */
    fun subtreeEnd(list: List<Bookmark>, index: Int): Int {
        var end = index + 1
        while (end < list.size && list[end].level > list[index].level) end++
        return end
    }

    /** Moves [index] (with its children) above its previous sibling; returns the list and the entry's new index. */
    fun moveUp(list: List<Bookmark>, index: Int): Pair<List<Bookmark>, Int> {
        if (index !in list.indices) return list to index
        val level = list[index].level
        var prev = index - 1
        while (prev >= 0 && list[prev].level > level) prev--
        if (prev < 0 || list[prev].level != level) return list to index
        val end = subtreeEnd(list, index)
        val moved = list.subList(index, end)
        val result = ArrayList<Bookmark>(list.size)
        result.addAll(list.subList(0, prev)); result.addAll(moved); result.addAll(list.subList(prev, index)); result.addAll(list.subList(end, list.size))
        return result to prev
    }

    /** Moves [index] (with its children) below its next sibling; returns the list and the entry's new index. */
    fun moveDown(list: List<Bookmark>, index: Int): Pair<List<Bookmark>, Int> {
        if (index !in list.indices) return list to index
        val end = subtreeEnd(list, index)
        if (end >= list.size || list[end].level != list[index].level) return list to index
        val nextEnd = subtreeEnd(list, end)
        val result = ArrayList<Bookmark>(list.size)
        result.addAll(list.subList(0, index)); result.addAll(list.subList(end, nextEnd)); result.addAll(list.subList(index, end)); result.addAll(list.subList(nextEnd, list.size))
        return result to (index + nextEnd - end)
    }

    /** True when [index] can be nested under the bookmark above it. */
    fun canIndent(list: List<Bookmark>, index: Int): Boolean =
        index in 1 until list.size && list[index].level <= list[index - 1].level && list[index].level < MAX_LEVEL

    /** Nests [index] (with its children) one level deeper, under the bookmark above it. */
    fun indent(list: List<Bookmark>, index: Int): List<Bookmark> {
        if (!canIndent(list, index)) return list
        val end = subtreeEnd(list, index)
        return list.mapIndexed { i, b -> if (i in index until end) b.copy(level = minOf(b.level + 1, MAX_LEVEL)) else b }
    }

    fun canOutdent(list: List<Bookmark>, index: Int): Boolean = index in list.indices && list[index].level > 0

    /**
     * Moves [index] (with its children) one level up. Siblings that came after it become its children, so the order
     * on screen does not change.
     */
    fun outdent(list: List<Bookmark>, index: Int): List<Bookmark> {
        if (!canOutdent(list, index)) return list
        val end = subtreeEnd(list, index)
        return normalise(list.mapIndexed { i, b -> if (i in index until end) b.copy(level = b.level - 1) else b })
    }

    /** Removes [index]; its children move up a level into its place. */
    fun delete(list: List<Bookmark>, index: Int): List<Bookmark> {
        if (index !in list.indices) return list
        val end = subtreeEnd(list, index)
        val result = ArrayList<Bookmark>(list.size - 1)
        list.forEachIndexed { i, b ->
            when {
                i == index -> Unit
                i in index + 1 until end -> result += b.copy(level = b.level - 1)
                else -> result += b
            }
        }
        return normalise(result)
    }

    /** Inserts [bookmark] after [after]'s subtree, as its sibling (or at the end when [after] is -1). */
    fun insertAfter(list: List<Bookmark>, after: Int, bookmark: Bookmark): Pair<List<Bookmark>, Int> {
        val at = if (after in list.indices) subtreeEnd(list, after) else list.size
        val level = if (after in list.indices) list[after].level else 0
        val result = ArrayList(list)
        result.add(at, bookmark.copy(level = level))
        return normalise(result) to at
    }

    // ------------------------------------------------------------------ headings

    /** One line of text with the size and weight it is set in. */
    internal data class TextLine(val page: Int, val text: String, val size: Float, val bold: Boolean, val top: Float?)

    private val NUMBERED = Regex("""^(\d{1,2}(?:\.\d{1,2}){0,3})\.?\s+(\p{L}.*)$""")

    suspend fun suggestHeadings(context: Context, uri: Uri): List<Bookmark> = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "bm_head_${UUID.randomUUID()}.pdf")
        try {
            PdfToolsEngine.loadPdf(temp).use { doc ->
                val lines = ArrayList<TextLine>()
                for (i in 0 until doc.numberOfPages) {
                    currentCoroutineContext().ensureActive()
                    lines += textLines(doc, i)
                }
                suggestHeadings(lines, doc.numberOfPages)
            }
        } finally {
            temp.delete()
        }
    }

    /** The lines of text on page [index], each with its most common glyph size and whether it is all bold. */
    internal fun textLines(doc: PDDocument, index: Int): List<TextLine> {
        val page = doc.getPage(index)
        val upright = page.rotation % 360 == 0
        val cropTop = page.cropBox.upperRightY
        val lines = ArrayList<TextLine>()
        val stripper = object : PDFTextStripper() {
            override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
                val glyphs = textPositions.filter { it.unicode?.isNotBlank() == true }
                if (glyphs.isEmpty()) return
                val sizes = glyphs.groupingBy { (PdfTextEditor.sizeOf(it) * 2f).roundToInt() / 2f }.eachCount()
                val size = sizes.maxByOrNull { it.value }?.key ?: return
                val bold = glyphs.all { isBold(it) }
                val first = glyphs.first()
                // The heading's top edge, a little above it, so the reader lands with the heading in view.
                val top = if (upright) (cropTop - first.yDirAdj + first.heightDir + 6f).coerceIn(page.cropBox.lowerLeftY, cropTop) else null
                lines += TextLine(index, text.trim().replace(Regex("\\s+"), " "), size, bold, top)
            }
        }
        stripper.sortByPosition = true
        stripper.startPage = index + 1
        stripper.endPage = index + 1
        runCatching { stripper.getText(doc) }
        return lines
    }

    private fun isBold(position: TextPosition): Boolean {
        val font = position.font ?: return false
        val name = (font.name ?: "").lowercase()
        if ("bold" in name || "black" in name || "heavy" in name || "semibold" in name || "demi" in name) return true
        val descriptor = font.fontDescriptor ?: return false
        return descriptor.isForceBold || descriptor.fontWeight >= 600f
    }

    /**
     * Suggested bookmarks from [lines]: lines set noticeably larger than the body text, or all bold and short, or
     * numbered like "1.2 Title". Each band of heading sizes is one level (largest first); a numbered heading takes its
     * level from its number. Lines repeated on most pages (running heads, footers) and bare numbers are left out.
     */
    internal fun suggestHeadings(lines: List<TextLine>, pageCount: Int): List<Bookmark> {
        if (lines.isEmpty()) return emptyList()
        // The body size: the size most characters are set in.
        val weights = HashMap<Float, Int>()
        lines.forEach { weights[it.size] = (weights[it.size] ?: 0) + it.text.length }
        val body = weights.maxByOrNull { it.value }?.key ?: return emptyList()
        val repeated = lines.groupBy { it.text.lowercase().replace(Regex("\\d+"), "#") }
            .filter { (_, same) -> pageCount >= 3 && same.map { it.page }.distinct().size > pageCount / 2 }.keys

        fun plausible(line: TextLine): Boolean {
            val t = line.text
            if (t.length < 2 || t.length > 90) return false
            if (t.none { it.isLetter() }) return false
            if (t.lowercase().replace(Regex("\\d+"), "#") in repeated) return false
            return true
        }

        val candidates = lines.filter { line ->
            if (!plausible(line)) return@filter false
            val larger = line.size >= body * 1.15f
            val boldLine = line.bold && line.size >= body * 0.95f && line.text.length <= 70 && !line.text.endsWith(".")
            val numbered = NUMBERED.matches(line.text) && line.text.length <= 70 && !line.text.endsWith(".") &&
                !line.text.endsWith(",") && (line.bold || line.size > body)
            larger || boldLine || numbered
        }
        if (candidates.isEmpty()) return emptyList()

        // Size bands, largest first: sizes within 8% of each other share a band.
        val bands = ArrayList<Float>()
        candidates.map { it.size }.distinct().sortedDescending().forEach { s ->
            if (bands.none { abs(it - s) <= it * 0.08f }) bands += s
        }
        fun bandOf(size: Float): Int = bands.indexOfFirst { abs(it - size) <= it * 0.08f }.coerceAtLeast(0)

        val out = candidates.take(400).map { line ->
            val number = NUMBERED.matchEntire(line.text)?.groupValues?.get(1)
            val level = number?.split('.')?.size?.minus(1) ?: bandOf(line.size)
            Bookmark(title = line.text, page = line.page, level = level.coerceIn(0, 3), top = line.top)
        }
        return normalise(out)
    }

    // ------------------------------------------------------------------ writing

    suspend fun save(
        context: Context,
        uri: Uri,
        bookmarks: List<Bookmark>,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        outputFile.parentFile?.mkdirs()
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "bm_in_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = temp.length()
            val pages = PdfToolsEngine.loadPdf(temp).use { doc ->
                userRequire(doc.numberOfPages > 0, R.string.tools_err_no_pages)
                onProgress(1, 2, AppStrings.get(R.string.bookmarks_progress))
                writeOutline(doc, bookmarks)
                currentCoroutineContext().ensureActive()
                onProgress(2, 2, AppStrings.get(R.string.bookmarks_progress))
                outputFile.deleteIfFails { doc.save(outputFile) }
                doc.numberOfPages
            }
            PdfToolResult(
                outputFile = outputFile,
                pageCount = pages,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = if (bookmarks.isEmpty()) AppStrings.get(R.string.bookmarks_done_none)
                else AppStrings.plural(R.plurals.bookmarks_done, bookmarks.size, bookmarks.size)
            )
        } finally {
            temp.delete()
        }
    }

    /**
     * Replaces [doc]'s outline with [bookmarks]. A bookmark with a page opens that page (at [Bookmark.top] when given,
     * else the whole page); one without keeps the action of the file's own bookmark it came from, or opens the page of
     * its first child (or the first page).
     */
    internal fun writeOutline(doc: PDDocument, bookmarks: List<Bookmark>) {
        val catalog = doc.documentCatalog
        val list = normalise(bookmarks.filter { it.title.isNotBlank() })
        val sources = sourceItems(doc)
        if (list.isEmpty()) {
            catalog.cosObject.removeItem(COSName.OUTLINES)
            if (catalog.pageMode == PageMode.USE_OUTLINES) catalog.pageMode = PageMode.USE_NONE
            return
        }
        val pages = doc.pages.toList()
        val pageIndex = pageIndex(doc)
        val outline = PDDocumentOutline()
        val stack = ArrayList<PDOutlineItem>()
        val built = ArrayList<Pair<PDOutlineItem, PDOutlineItem?>>()
        list.forEachIndexed { i, b ->
            val item = PDOutlineItem()
            item.title = b.title.take(500)
            item.isBold = b.bold
            item.isItalic = b.italic
            val page = pages.getOrNull(b.page)
            val source = sources.getOrNull(b.sourceIndex)
            // A bookmark from the file that still leads to the same page and height keeps its own target, whatever
            // form it takes (a named destination, a GoTo action, a zoom): rebuilding it as "the whole page" lost
            // where LaTeX and other makers' bookmarks scroll to, even for bookmarks nobody touched (review of F303).
            val sameTarget = source != null && page != null &&
                runCatching { source.findDestinationPage(doc) }.getOrNull()?.let { pageIndex[it.cosObject] } == b.page &&
                b.top == runCatching { (source.destination as? PDPageXYZDestination)?.top }.getOrNull()?.takeIf { it >= 0 }?.toFloat()
            when {
                sameTarget -> copyAction(source!!, item)
                page != null -> item.destination = destination(page, b.top)
                source != null -> copyAction(source, item)
                else -> {
                    // A heading without a page of its own opens its first child's page.
                    val childPage = list.drop(i + 1).takeWhile { it.level > b.level }.firstOrNull { pages.getOrNull(it.page) != null }?.page
                    item.destination = destination(pages[childPage ?: 0], null)
                }
            }
            // Its colour comes along too.
            source?.cosObject?.getDictionaryObject(COSName.C)?.let { item.cosObject.setItem(COSName.C, it) }
            while (stack.size > b.level) stack.removeAt(stack.size - 1)
            if (stack.isEmpty()) outline.addLast(item) else stack.last().addLast(item)
            stack += item
            built += item to source
        }
        // Headings that were open in the reader's bookmark panel stay open (new items start closed).
        built.forEach { (item, source) -> if (source != null && runCatching { source.isNodeOpen }.getOrDefault(false) && item.hasChildren()) item.openNode() }
        catalog.documentOutline = outline
        if (catalog.pageMode == PageMode.USE_NONE && !catalog.cosObject.containsKey(COSName.PAGE_MODE)) {
            catalog.pageMode = PageMode.USE_OUTLINES
        }
    }

    private fun destination(page: PDPage, top: Float?): PDPageDestination =
        if (top != null) PDPageXYZDestination().apply { this.page = page; this.top = top.roundToInt(); this.left = -1; this.zoom = -1f }
        else PDPageFitDestination().apply { this.page = page }

    /** Carries the original bookmark's target (/Dest or /A) over unchanged. */
    private fun copyAction(source: PDOutlineItem, item: PDOutlineItem) {
        val dict: COSDictionary = source.cosObject
        dict.getItem(COSName.DEST)?.let { item.cosObject.setItem(COSName.DEST, it) }
        dict.getItem(COSName.A)?.let { item.cosObject.setItem(COSName.A, it) }
    }
}
