package com.example.scanpro.imaging

import android.content.Context
import android.net.Uri
import com.example.scanpro.core.concurrent.BackgroundWork
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.util.ArrayDeque
import java.util.Collections
import java.util.IdentityHashMap
import java.util.UUID
import kotlinx.coroutines.withContext

/**
 * The two Split modes that need the PDF itself to know where the cuts go (E9): by chapter, from the bookmarks, and by
 * file size, so each part fits under an attachment limit.
 */
object PdfSplitPlans {

    /** One file Split will make: [pages] counted from 1, and the chapter's [title] (null for pages before the first). */
    data class Part(val title: String?, val pages: IntRange)

    // ------------------------------------------------------------------ by bookmarks

    /**
     * One part per chapter: each starts on its bookmark's page and runs to the page before the next chapter's. The top
     * level of the outline is used, unless it makes fewer than two parts (a single "Document" bookmark with the chapters
     * under it): then the next level down, to [PdfBookmarkTools.MAX_LEVEL]. Pages before the first chapter make a first
     * part of their own. Bookmarks that lead nowhere in this file, or several on one page, count once. Empty when the
     * bookmarks cannot cut the file in two.
     */
    fun bookmarkParts(bookmarks: List<PdfBookmarkTools.Bookmark>, pageCount: Int): List<Part> {
        if (pageCount < 2) return emptyList()
        for (level in 0..PdfBookmarkTools.MAX_LEVEL) {
            val starts = bookmarks
                .filter { it.level == level && it.page in 0 until pageCount }
                .sortedBy { it.page } // stable: the outline's order where two start on the same page
                .distinctBy { it.page }
            if (starts.isEmpty()) continue
            val parts = ArrayList<Part>()
            if (starts.first().page > 0) parts += Part(null, 1..starts.first().page)
            starts.forEachIndexed { index, mark ->
                val end = starts.getOrNull(index + 1)?.page ?: pageCount
                parts += Part(mark.title.trim().ifBlank { null }, (mark.page + 1)..end)
            }
            if (parts.size >= 2) return parts
        }
        return emptyList()
    }

    /** [bookmarkParts] of the PDF at [uri], read off the main thread; empty when it has no usable bookmarks. */
    suspend fun readBookmarkParts(context: Context, uri: Uri): List<Part> = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "split_bm_${UUID.randomUUID()}.pdf")
        try {
            PdfToolsEngine.loadPdf(temp).use { doc -> bookmarkParts(PdfBookmarkTools.read(doc).bookmarks, doc.numberOfPages) }
        } finally {
            temp.delete()
        }
    }

    // ------------------------------------------------------------------ by size

    /** Bytes every part costs before its first page: header, catalogue, page tree, cross-reference table and trailer. */
    internal const val PART_OVERHEAD = 1_500L

    /** Roughly what one object adds besides its contents: "n 0 obj", "endobj" and its cross-reference line. */
    private const val OBJECT_OVERHEAD = 40L

    /**
     * Cuts the pages of [doc] into runs whose saved files should each stay under [limitBytes]. A page costs what it
     * draws with (content, pictures, fonts) that the run does not hold yet, so a font used on every page counts once
     * per part, as it is saved. A page larger than the limit on its own gets a part to itself. Ranges count from 1.
     */
    internal fun planBySize(doc: PDDocument, limitBytes: Long, isActive: () -> Boolean = { true }): List<IntRange> {
        val pageCount = doc.numberOfPages
        if (pageCount == 0) return emptyList()
        val parts = ArrayList<IntRange>()
        var start = 0
        var used = PART_OVERHEAD
        var held: MutableSet<COSBase> = identitySet()
        for (index in 0 until pageCount) {
            if (!isActive()) throw InterruptedException("Split operation cancelled")
            val page = doc.getPage(index).cosObject
            var cost = newBytes(page, held, commit = false)
            if (index > start && used + cost > limitBytes) {
                parts += (start + 1)..index
                start = index
                used = PART_OVERHEAD
                held = identitySet()
                cost = newBytes(page, held, commit = false)
            }
            newBytes(page, held, commit = true)
            used += cost
        }
        parts += (start + 1)..pageCount
        return parts
    }

    /**
     * Bytes of the objects reachable from [page] that are not in [held] (added to it when [commit]). Other pages and
     * the page tree are not followed: a link to another page, or /Parent, would otherwise count the whole document.
     */
    internal fun newBytes(page: COSDictionary, held: MutableSet<COSBase>, commit: Boolean): Long {
        val visited: MutableSet<COSBase> = identitySet()
        val queue = ArrayDeque<COSBase>()
        queue += page
        var bytes = 0L
        while (queue.isNotEmpty()) {
            val base = queue.removeFirst().let { if (it is COSObject) it.getObject() ?: continue else it }
            if (base in held || !visited.add(base)) continue
            when (base) {
                is COSDictionary -> {
                    if (base !== page && isPageNode(base)) continue
                    bytes += OBJECT_OVERHEAD + DICT_ENTRY_BYTES * base.size()
                    if (base is COSStream) bytes += runCatching { base.length }.getOrDefault(0L).coerceAtLeast(0L)
                    for (key in base.keySet()) {
                        if (key == COSName.PARENT || key == COSName.P) continue
                        base.getItem(key)?.let(queue::add)
                    }
                }
                is COSArray -> {
                    bytes += OBJECT_OVERHEAD + ARRAY_ITEM_BYTES * base.size()
                    for (i in 0 until base.size()) base.get(i)?.let(queue::add)
                }
                is COSString -> bytes += base.bytes.size.toLong()
                else -> Unit // names, numbers and booleans: counted with the entry that holds them
            }
        }
        if (commit) held.addAll(visited)
        return bytes
    }

    private fun isPageNode(dict: COSDictionary): Boolean {
        val type = dict.getCOSName(COSName.TYPE)
        return type == COSName.PAGE || type == COSName.PAGES
    }

    private const val DICT_ENTRY_BYTES = 18L
    private const val ARRAY_ITEM_BYTES = 8L

    private fun identitySet(): MutableSet<COSBase> = Collections.newSetFromMap(IdentityHashMap())

    /** "1.5 MB" in the units the size field takes: whole megabytes as typed, with at most one decimal. */
    fun megabytesToBytes(megabytes: Double): Long = (megabytes * 1_000_000.0).toLong()
}
