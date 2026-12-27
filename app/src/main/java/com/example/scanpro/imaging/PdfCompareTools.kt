package com.example.scanpro.imaging

import android.content.Context
import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.userError
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext

/**
 * Compare PDFs (F296): what text changed between an original and a changed version of a document.
 *
 * Both PDFs are read into words with their place on the page. The documents are matched line by line first (a Myers
 * diff over whole lines, which is quick when most of the text is the same), and only the blocks of lines that differ
 * are matched again word by word, so a re-wrapped paragraph shows the one word that changed rather than every line.
 * Words are split on white space, so differences in spacing alone never count; case can be ignored as well.
 *
 * The result is the changed PDF with real annotations (a green highlight over added words, a red note carrying the
 * removed ones) and a summary in front of it. When the documents differ too much to match line by line within the
 * work cap, each pair of pages is compared on its own instead, and pages that still differ too much are marked whole.
 */
object PdfCompareTools {
    /** Edit-distance caps: past these the matching stops and the coarser comparison takes over. */
    private const val LINE_MAX_EDITS = 2_000
    private const val WORD_MAX_EDITS = 1_200
    private const val PAGE_MAX_EDITS = 600

    /** How much of a change the summary quotes, and how many changes it lists. */
    private const val QUOTE_CHARS = 160
    private const val LISTED_CHANGES = 400
    private const val LISTED_PAGES = 60

    private val ADDED_COLOUR = floatArrayOf(0.30f, 0.85f, 0.35f)
    private val REMOVED_COLOUR = floatArrayOf(0.90f, 0.15f, 0.15f)

    /**
     * One word as found on a page: its text, the key it is compared by, its page (0-based), the line it sits on
     * (numbered across the whole document) and its outline as quad points in PDF user space (upper left, upper right,
     * lower left, lower right).
     */
    internal class Word(val text: String, val key: Int, val page: Int, val line: Int, val quad: FloatArray)

    /** A document's words in reading order, and where each line starts in [words] (one extra entry at the end). */
    internal class Extracted(
        val words: List<Word>,
        val lineStarts: IntArray,
        val pageCount: Int,
        /** F925: pages (counted from 1) that are pictures without readable text, so nothing on them is compared. */
        val unreadPages: List<Int> = emptyList()
    ) {
        val lineCount: Int get() = lineStarts.size - 1
    }

    /**
     * One change: words [removedFrom] until [removedTo] of the original were removed, words [addedFrom] until [addedTo]
     * of the changed document added, at position [at] in the changed document's words.
     */
    internal class Hunk(val removedFrom: Int, val removedTo: Int, val addedFrom: Int, val addedTo: Int, val at: Int, val page: Int)

    internal class Comparison(
        val original: Extracted,
        val changed: Extracted,
        val hunks: List<Hunk>,
        /** True when the documents differed too much for a line-by-line match and pages were compared one by one. */
        val coarse: Boolean
    ) {
        val wordsAdded: Int get() = hunks.sumOf { it.addedTo - it.addedFrom }
        val wordsRemoved: Int get() = hunks.sumOf { it.removedTo - it.removedFrom }
        /** Pages of the changed document with a change, 0-based and in order. */
        val changedPages: List<Int> get() = hunks.map { it.page }.distinct().sorted()
    }

    // ------------------------------------------------------------------------------------------------------------
    // The tool
    // ------------------------------------------------------------------------------------------------------------

    suspend fun compare(
        context: Context,
        originalUri: Uri,
        changedUri: Uri,
        ignoreCase: Boolean,
        outputFile: File,
        originalName: String,
        changedName: String,
        originalPassword: String? = null,
        changedPassword: String? = null,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val job = coroutineContext[Job]
        val cancelled = { job?.isActive == false }
        val originalTemp = PdfToolsEngine.copyUriToTemp(context, originalUri, "compare_a_${UUID.randomUUID()}.pdf")
        try {
            val changedTemp = PdfToolsEngine.copyUriToTemp(context, changedUri, "compare_b_${UUID.randomUUID()}.pdf")
            try {
                open(originalTemp, originalUri, originalPassword).use { original ->
                    open(changedTemp, changedUri, changedPassword).use { changed ->
                        val total = original.numberOfPages + changed.numberOfPages
                        val progress = { done: Int -> onProgress(done, total, AppStrings.get(R.string.tools_new_progress_page, done, total)) }
                        val comparison = compareDocuments(
                            original, changed, ignoreCase, cancelled,
                            onPage = { index, ofChanged -> progress(if (ofChanged) original.numberOfPages + index + 1 else index + 1) }
                        )
                        if (comparison.original.words.isEmpty()) userError(R.string.tools_compare_err_no_text, originalName)
                        if (comparison.changed.words.isEmpty()) userError(R.string.tools_compare_err_no_text, changedName)
                        annotate(changed, comparison, cancelled)
                        writeSummary(changed, comparison, originalName, changedName)
                        outputFile.parentFile?.mkdirs()
                        // Written without the file's own protection: the screen locks the result again with the password
                        // typed for it, so it is protected once and the caller decides which password applies.
                        if (changed.isEncrypted) changed.isAllSecurityToBeRemoved = true
                        outputFile.deleteIfFails { changed.save(outputFile) }
                        val pages = comparison.changedPages.size
                        val unread = unreadNotes(comparison, originalName, changedName)
                        val message = if (comparison.hunks.isEmpty()) (listOf(sameText(comparison)) + unread).joinToString(" ")
                        else AppStrings.get(
                            R.string.tools_compare_done,
                            AppStrings.plural(R.plurals.tools_compare_done_changes, comparison.hunks.size, comparison.hunks.size),
                            AppStrings.plural(R.plurals.tools_compare_done_pages, pages, pages)
                        ) + unread.joinToString("") { ". " + it.trimEnd('.', '।') }
                        PdfToolResult(
                            outputFile = outputFile,
                            pageCount = changed.numberOfPages,
                            originalSizeBytes = changedTemp.length(),
                            outputSizeBytes = outputFile.length(),
                            message = message
                        )
                    }
                }
            } finally {
                changedTemp.delete()
            }
        } catch (error: Throwable) {
            outputFile.delete()
            throw error
        } finally {
            originalTemp.delete()
        }
    }

    /**
     * Opens [file], the copy of [uri], with [password] ("" when none was given). A protected file with no password, or a
     * wrong one, stops the run with [PdfPasswordNeededException] so the screen can ask for it and run the tool again.
     */
    /** F925: "the same text" only when every page was read; otherwise it is said of the words that could be read. */
    private fun sameText(comparison: Comparison): String = AppStrings.get(
        if (comparison.original.unreadPages.isEmpty() && comparison.changed.unreadPages.isEmpty()) R.string.tools_compare_same
        else R.string.tools_compare_same_read
    )

    /** F925: one sentence per file that has picture pages without text, naming the pages that were not compared. */
    private fun unreadNotes(comparison: Comparison, originalName: String, changedName: String): List<String> =
        listOf(originalName to comparison.original.unreadPages, changedName to comparison.changed.unreadPages)
            .filter { it.second.isNotEmpty() }
            .map { (name, pages) -> AppStrings.plural(R.plurals.tools_compare_unread_pages, pages.size, name, PdfToTextEngine.pageList(pages)) }

    private fun open(file: File, uri: Uri, password: String?): PDDocument =
        try {
            PdfToolsEngine.openPdf(file, password.orEmpty())
        } catch (locked: InvalidPasswordException) {
            throw PdfPasswordNeededException(uri, wrongPassword = password != null, cause = locked)
        }

    // ------------------------------------------------------------------------------------------------------------
    // Reading words
    // ------------------------------------------------------------------------------------------------------------

    /** Reads [doc]'s words; [keys] turns compared text into small numbers, shared by both documents. */
    internal fun extract(
        doc: PDDocument,
        ignoreCase: Boolean,
        keys: HashMap<String, Int>,
        cancelled: () -> Boolean = { false },
        onPage: (Int) -> Unit = {}
    ): Extracted {
        val stripper = WordStripper(ignoreCase, keys, cancelled, onPage)
        stripper.sortByPosition = true
        stripper.getText(doc)
        stripper.flushLine()
        val starts = IntArray(stripper.lineStarts.size + 1)
        stripper.lineStarts.forEachIndexed { i, s -> starts[i] = s }
        starts[starts.size - 1] = stripper.words.size
        val visible = IntArray(doc.numberOfPages)
        stripper.words.forEach { if (it.page in visible.indices) visible[it.page] += it.text.length }
        val unread = visible.indices.filter { PageTextRules.needsOcr(visible[it], hasImage = true) && PageTextRules.pageHasImage(doc.getPage(it)) }
        return Extracted(stripper.words, starts, doc.numberOfPages, unread.map { it + 1 })
    }

    private class WordStripper(
        val ignoreCase: Boolean,
        val keys: HashMap<String, Int>,
        val cancelled: () -> Boolean,
        val onPage: (Int) -> Unit
    ) : PDFTextStripper() {
        val words = ArrayList<Word>()
        val lineStarts = ArrayList<Int>()
        private var lineOpen = false
        private var pageIndex = 0
        private var llx = 0f
        private var lly = 0f

        override fun startPage(page: PDPage) {
            if (cancelled()) throw InterruptedException("Compare cancelled")
            flushLine()
            pageIndex = currentPageNo - 1
            val crop = page.cropBox
            llx = crop.lowerLeftX
            lly = crop.lowerLeftY
            onPage(pageIndex)
            super.startPage(page)
        }

        override fun endPage(page: PDPage) {
            flushLine()
            super.endPage(page)
        }

        override fun writeLineSeparator() = flushLine()

        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            val run = ArrayList<TextPosition>()
            for (position in textPositions) {
                val unicode = position.unicode ?: continue
                if (unicode.isBlank()) {
                    addWord(run); run.clear()
                } else run += position
            }
            addWord(run)
        }

        fun flushLine() {
            lineOpen = false
        }

        private fun addWord(glyphs: List<TextPosition>) {
            if (glyphs.isEmpty()) return
            val text = glyphs.joinToString("") { it.unicode }.trim()
            if (text.isEmpty()) return
            if (!lineOpen) {
                lineStarts += words.size
                lineOpen = true
            }
            val compared = if (ignoreCase) text.lowercase() else text
            val key = keys.getOrPut(compared) { keys.size }
            words += Word(text, key, pageIndex, lineStarts.size - 1, quadOf(glyphs))
        }

        /** The word's outline in user space, along the text's own direction (so turned text is outlined correctly). */
        private fun quadOf(glyphs: List<TextPosition>): FloatArray {
            val first = glyphs.first()
            val last = glyphs.last()
            val m = first.textMatrix
            // The text's direction (u) and its "up" (v), as unit vectors; plain upright text when the matrix is degenerate.
            val uLen = hypot(m.scaleX, m.shearY)
            val vLen = hypot(m.shearX, m.scaleY)
            val ux = if (uLen > 1e-4f) m.scaleX / uLen else 1f
            val uy = if (uLen > 1e-4f) m.shearY / uLen else 0f
            val vx = if (vLen > 1e-4f) m.shearX / vLen else 0f
            val vy = if (vLen > 1e-4f) m.scaleY / vLen else 1f
            val ox = m.translateX + llx
            val oy = m.translateY + lly
            val lastM = last.textMatrix
            val along = (lastM.translateX + llx - ox) * ux + (lastM.translateY + lly - oy) * uy
            val length = max(along + last.widthDirAdj, glyphs.sumOf { it.widthDirAdj.toDouble() }.toFloat() * 0.5f).coerceAtLeast(1f)
            // The letters' height on the page: the "up" side of each glyph's rendering matrix. fontSizeInPt leaves
            // out the page's own scaling and adds the text's horizontal stretch (review of F296: boxes several lines tall).
            val size = glyphs.maxOf { g ->
                hypot(g.textMatrix.shearX, g.textMatrix.scaleY).takeIf { it > 0.01f } ?: (g.heightDir * 1.4f)
            }.coerceIn(2f, 400f)
            val ascent = size * 0.85f
            val descent = size * 0.25f
            fun px(a: Float, b: Float) = ox + ux * a + vx * b
            fun py(a: Float, b: Float) = oy + uy * a + vy * b
            return floatArrayOf(
                px(0f, ascent), py(0f, ascent),
                px(length, ascent), py(length, ascent),
                px(0f, -descent), py(0f, -descent),
                px(length, -descent), py(length, -descent)
            )
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // Matching
    // ------------------------------------------------------------------------------------------------------------

    internal fun compareDocuments(
        original: PDDocument,
        changed: PDDocument,
        ignoreCase: Boolean,
        cancelled: () -> Boolean = { false },
        onPage: (index: Int, ofChanged: Boolean) -> Unit = { _, _ -> }
    ): Comparison {
        val keys = HashMap<String, Int>()
        val a = extract(original, ignoreCase, keys, cancelled) { onPage(it, false) }
        val b = extract(changed, ignoreCase, keys, cancelled) { onPage(it, true) }
        return compareExtracted(a, b, cancelled)
    }

    internal fun compareExtracted(a: Extracted, b: Extracted, cancelled: () -> Boolean = { false }): Comparison {
        val aWordKeys = IntArray(a.words.size) { a.words[it].key }
        val bWordKeys = IntArray(b.words.size) { b.words[it].key }
        // Each line as one number: the same words in the same order give the same number.
        val lineKeys = HashMap<List<Int>, Int>()
        fun lineKeysOf(doc: Extracted, wordKeys: IntArray) = IntArray(doc.lineCount) { line ->
            lineKeys.getOrPut(wordKeys.slice(doc.lineStarts[line] until doc.lineStarts[line + 1])) { lineKeys.size }
        }
        val aLines = lineKeysOf(a, aWordKeys)
        val bLines = lineKeysOf(b, bWordKeys)
        val hunks = ArrayList<Hunk>()
        val lineMatches = Myers.matches(aLines, 0, aLines.size, bLines, 0, bLines.size, LINE_MAX_EDITS, cancelled)
        if (lineMatches != null) {
            forEachGap(lineMatches, aLines.size, bLines.size) { a1, a2, b1, b2 ->
                wordBlock(a, b, aWordKeys, bWordKeys, a.lineStarts[a1], a.lineStarts[a2], b.lineStarts[b1], b.lineStarts[b2], WORD_MAX_EDITS, cancelled, hunks)
            }
            return Comparison(a, b, hunks, coarse = false)
        }
        // Too different to match line by line: compare each pair of pages on its own.
        val aPages = pageStarts(a)
        val bPages = pageStarts(b)
        for (page in 0 until max(a.pageCount, b.pageCount)) {
            if (cancelled()) throw InterruptedException("Compare cancelled")
            val a1 = aPages[min(page, a.pageCount)]
            val a2 = aPages[min(page + 1, a.pageCount)]
            val b1 = bPages[min(page, b.pageCount)]
            val b2 = bPages[min(page + 1, b.pageCount)]
            wordBlock(a, b, aWordKeys, bWordKeys, a1, a2, b1, b2, PAGE_MAX_EDITS, cancelled, hunks)
        }
        return Comparison(a, b, hunks, coarse = true)
    }

    /** Where each page's words start in the word list (one extra entry at the end). */
    private fun pageStarts(doc: Extracted): IntArray {
        val starts = IntArray(doc.pageCount + 1) { doc.words.size }
        for (i in doc.words.indices.reversed()) starts[doc.words[i].page] = i
        for (p in doc.pageCount - 1 downTo 0) if (starts[p] > starts[p + 1]) starts[p] = starts[p + 1]
        return starts
    }

    /** Calls [block] for each stretch between matched pairs: original [a1, a2) against changed [b1, b2). */
    private inline fun forEachGap(matches: Myers.Matches, aSize: Int, bSize: Int, block: (Int, Int, Int, Int) -> Unit) {
        var prevA = -1
        var prevB = -1
        for (i in 0..matches.size) {
            val ai = if (i < matches.size) matches.a[i] else aSize
            val bi = if (i < matches.size) matches.b[i] else bSize
            if (ai > prevA + 1 || bi > prevB + 1) block(prevA + 1, ai, prevB + 1, bi)
            prevA = ai
            prevB = bi
        }
    }

    /** Matches words [a1, a2) of the original against [b1, b2) of the changed document and adds the differences. */
    private fun wordBlock(
        a: Extracted, b: Extracted, aKeys: IntArray, bKeys: IntArray,
        a1: Int, a2: Int, b1: Int, b2: Int, maxEdits: Int, cancelled: () -> Boolean, out: MutableList<Hunk>
    ) {
        if (a1 >= a2 && b1 >= b2) return
        val matches = Myers.matches(aKeys, a1, a2, bKeys, b1, b2, maxEdits, cancelled)
        if (matches == null) {
            addHunk(b, a1, a2, b1, b2, out)
            return
        }
        var prevA = a1 - 1
        var prevB = b1 - 1
        for (i in 0..matches.size) {
            val ai = if (i < matches.size) matches.a[i] else a2
            val bi = if (i < matches.size) matches.b[i] else b2
            if (ai > prevA + 1 || bi > prevB + 1) addHunk(b, prevA + 1, ai, prevB + 1, bi, out)
            prevA = ai
            prevB = bi
        }
    }

    /** One change, split where its added words run onto another page (the removed words stay with the first part). */
    private fun addHunk(b: Extracted, r1: Int, r2: Int, ad1: Int, ad2: Int, out: MutableList<Hunk>) {
        if (ad1 >= ad2) {
            // The page of the word before the gap, unless the gap starts a page: then the page it starts.
            val words = b.words
            val anchor = when {
                ad1 < words.size && (ad1 == 0 || words[ad1 - 1].page != words[ad1].page) -> words[ad1].page
                ad1 > 0 -> words[ad1 - 1].page
                else -> 0
            }
            out += Hunk(r1, r2, ad1, ad1, ad1, anchor)
            return
        }
        var start = ad1
        var removedFrom = r1
        var removedTo = r2
        for (i in ad1 + 1..ad2) {
            if (i == ad2 || b.words[i].page != b.words[start].page) {
                out += Hunk(removedFrom, removedTo, start, i, start, b.words[start].page)
                removedFrom = r2
                removedTo = r2
                start = i
            }
        }
    }

    /**
     * Myers' O((N+M)·D) difference algorithm, stopping at [maxEdits] edits (null then). The common start and end are
     * matched before it runs, so near-identical documents cost almost nothing. Only the frontier of each step is kept
     * for the walk back, so memory grows with D² rather than with the length of the documents.
     */
    internal object Myers {
        class Matches(val a: IntArray, val b: IntArray, val size: Int)

        fun matches(a: IntArray, aFrom: Int, aTo: Int, b: IntArray, bFrom: Int, bTo: Int, maxEdits: Int, cancelled: () -> Boolean = { false }): Matches? {
            var start = 0
            while (aFrom + start < aTo && bFrom + start < bTo && a[aFrom + start] == b[bFrom + start]) start++
            var end = 0
            while (aTo - end - 1 >= aFrom + start && bTo - end - 1 >= bFrom + start && a[aTo - end - 1] == b[bTo - end - 1]) end++
            val n = aTo - aFrom - start - end
            val m = bTo - bFrom - start - end
            val outA = ArrayList<Int>()
            val outB = ArrayList<Int>()
            for (i in 0 until start) { outA += aFrom + i; outB += bFrom + i }
            if (n > 0 && m > 0) {
                val middle = core(a, aFrom + start, n, b, bFrom + start, m, maxEdits, cancelled) ?: return null
                for (i in 0 until middle.size) { outA += middle.a[i]; outB += middle.b[i] }
            }
            for (i in end - 1 downTo 0) { outA += aTo - i - 1; outB += bTo - i - 1 }
            return Matches(outA.toIntArray(), outB.toIntArray(), outA.size)
        }

        private fun core(a: IntArray, aOff: Int, n: Int, b: IntArray, bOff: Int, m: Int, maxEdits: Int, cancelled: () -> Boolean): Matches? {
            val limit = min(n + m, maxEdits)
            val offset = limit + 1
            val v = IntArray(2 * limit + 3)
            val trace = ArrayList<IntArray>()
            var found = -1
            outer@ for (d in 0..limit) {
                if (d % 64 == 0 && cancelled()) throw InterruptedException("Compare cancelled")
                // The frontier before step d, for k in -d..d (only k±1 of the previous step is read on the way back).
                trace += IntArray(2 * d + 1) { v[offset + it - d] }
                var k = -d
                while (k <= d) {
                    var x = if (k == -d || (k != d && v[offset + k - 1] < v[offset + k + 1])) v[offset + k + 1] else v[offset + k - 1] + 1
                    var y = x - k
                    while (x < n && y < m && a[aOff + x] == b[bOff + y]) { x++; y++ }
                    v[offset + k] = x
                    if (x >= n && y >= m) { found = d; break@outer }
                    k += 2
                }
            }
            if (found < 0) return null
            val matchedA = ArrayList<Int>()
            val matchedB = ArrayList<Int>()
            var x = n
            var y = m
            for (d in found downTo 0) {
                val frontier = trace[d]
                fun at(k: Int) = frontier[k + d]
                val k = x - y
                val prevK = if (k == -d || (k != d && at(k - 1) < at(k + 1))) k + 1 else k - 1
                val prevX = if (d == 0) 0 else at(prevK)
                val prevY = if (d == 0) 0 else prevX - prevK
                while (x > prevX && y > prevY) {
                    x--; y--
                    matchedA += aOff + x
                    matchedB += bOff + y
                }
                x = prevX
                y = prevY
            }
            matchedA.reverse()
            matchedB.reverse()
            return Matches(matchedA.toIntArray(), matchedB.toIntArray(), matchedA.size)
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // Marking the changed PDF
    // ------------------------------------------------------------------------------------------------------------

    private fun annotate(doc: PDDocument, comparison: Comparison, cancelled: () -> Boolean) {
        val b = comparison.changed
        val a = comparison.original
        for (hunk in comparison.hunks) {
            if (cancelled()) throw InterruptedException("Compare cancelled")
            if (hunk.page !in 0 until doc.numberOfPages) continue
            val page = doc.getPage(hunk.page)
            val added = b.words.subList(hunk.addedFrom, hunk.addedTo)
            val removedText = quote(a.words.subList(hunk.removedFrom, hunk.removedTo))
            val annotations = ArrayList<PDAnnotation>()
            if (added.isNotEmpty()) {
                val quads = mergedQuads(added)
                val highlight = PDAnnotationTextMarkup(PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT)
                highlight.quadPoints = quads
                highlight.rectangle = boundsOf(quads, 1f)
                highlight.color = PDColor(ADDED_COLOUR, PDDeviceRGB.INSTANCE)
                highlight.contents = AppStrings.get(R.string.tools_compare_note_added, quote(added))
                highlight.titlePopup = AppStrings.get(R.string.tools_card_compare)
                highlight.isPrinted = true
                highlight.constructAppearances(doc)
                annotations += highlight
            }
            if (hunk.removedTo > hunk.removedFrom) {
                // Where the removed words were: just above the first added word, or after the word before the gap.
                val spot: Pair<Float, Float> = when {
                    added.isNotEmpty() -> added.first().quad.let { it[0] - 4f to it[1] }
                    hunk.at > 0 && b.words[hunk.at - 1].page == hunk.page -> b.words[hunk.at - 1].quad.let { it[2] to it[3] }
                    hunk.at < b.words.size && b.words[hunk.at].page == hunk.page -> b.words[hunk.at].quad.let { it[0] - 4f to it[1] }
                    else -> page.cropBox.let { it.lowerLeftX + 18f to it.upperRightY - 36f }
                }
                val crop = page.cropBox
                val x = spot.first.coerceIn(crop.lowerLeftX, max(crop.lowerLeftX, crop.upperRightX - NOTE_SIZE))
                val y = spot.second.coerceIn(crop.lowerLeftY, max(crop.lowerLeftY, crop.upperRightY - NOTE_SIZE))
                val note = PDAnnotationText()
                note.name = PDAnnotationText.NAME_COMMENT
                note.rectangle = PDRectangle(x, y, NOTE_SIZE, NOTE_SIZE)
                note.color = PDColor(REMOVED_COLOUR, PDDeviceRGB.INSTANCE)
                note.contents = AppStrings.get(R.string.tools_compare_note_removed, removedText)
                note.titlePopup = AppStrings.get(R.string.tools_card_compare)
                note.isPrinted = true
                note.isNoZoom = true
                note.isNoRotate = true
                note.constructAppearances(doc)
                annotations += note
            }
            if (annotations.isNotEmpty()) {
                val list = page.annotations
                list.addAll(annotations)
                page.annotations = list
            }
        }
    }

    private const val NOTE_SIZE = 18f

    /** Quad points for [words], one quad per run of neighbouring words on the same line. */
    internal fun mergedQuads(words: List<Word>): FloatArray {
        val quads = ArrayList<FloatArray>()
        words.forEachIndexed { index, word ->
            val last = quads.lastOrNull()
            if (last != null && index > 0 && words[index - 1].line == word.line) {
                // Extend to this word's right edge.
                last[2] = word.quad[2]; last[3] = word.quad[3]
                last[6] = word.quad[6]; last[7] = word.quad[7]
            } else quads += word.quad.copyOf()
        }
        val out = FloatArray(quads.size * 8)
        quads.forEachIndexed { i, q -> q.copyInto(out, i * 8) }
        return out
    }

    private fun boundsOf(quads: FloatArray, pad: Float): PDRectangle {
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (i in quads.indices step 2) {
            minX = min(minX, quads[i]); maxX = max(maxX, quads[i])
            minY = min(minY, quads[i + 1]); maxY = max(maxY, quads[i + 1])
        }
        return PDRectangle(minX - pad, minY - pad, maxX - minX + 2 * pad, maxY - minY + 2 * pad)
    }

    /** The words as one short quotation, cut with an ellipsis past [QUOTE_CHARS] characters. */
    private fun quote(words: List<Word>): String {
        val text = StringBuilder()
        for (word in words) {
            if (text.isNotEmpty()) text.append(' ')
            text.append(word.text)
            if (text.length > QUOTE_CHARS) return text.substring(0, QUOTE_CHARS).trimEnd() + "…"
        }
        return text.toString()
    }

    // ------------------------------------------------------------------------------------------------------------
    // The summary pages
    // ------------------------------------------------------------------------------------------------------------

    private class Paragraph(val text: String, val size: Float, val bold: Boolean, val spaceBefore: Float, val colour: Int = 0xFF202020.toInt())

    /** Writes the summary pages in front of the changed document's first page; returns how many there are. */
    private fun writeSummary(doc: PDDocument, comparison: Comparison, originalName: String, changedName: String): Int {
        val paragraphs = ArrayList<Paragraph>()
        fun body(text: String, before: Float = 2f) { paragraphs += Paragraph(text, 10.5f, false, before) }
        paragraphs += Paragraph(AppStrings.get(R.string.tools_compare_report_title), 17f, true, 0f)
        body(AppStrings.get(R.string.tools_compare_report_original, originalName), 10f)
        body(AppStrings.get(R.string.tools_compare_report_changed, changedName))
        if (comparison.hunks.isEmpty()) {
            paragraphs += Paragraph(sameText(comparison), 12f, true, 14f)
            unreadNotes(comparison, originalName, changedName).forEach { body(it, 8f) }
        } else {
            body(AppStrings.get(R.string.tools_compare_report_added, comparison.wordsAdded), 10f)
            body(AppStrings.get(R.string.tools_compare_report_removed, comparison.wordsRemoved))
            val pages = comparison.changedPages.map { it + 1 }
            val pageList = pages.take(LISTED_PAGES).joinToString(", ") + if (pages.size > LISTED_PAGES) ", …" else ""
            body(AppStrings.get(R.string.tools_compare_report_pages, pageList))
            unreadNotes(comparison, originalName, changedName).forEach { body(it, 8f) }
            if (comparison.coarse) body(AppStrings.get(R.string.tools_compare_report_coarse), 8f)
            paragraphs += Paragraph(AppStrings.get(R.string.tools_compare_report_key), 9.5f, false, 8f, 0xFF555555.toInt())
            paragraphs += Paragraph(AppStrings.get(R.string.tools_compare_report_changes), 12.5f, true, 14f)
            val a = comparison.original.words
            val b = comparison.changed.words
            comparison.hunks.take(LISTED_CHANGES).forEach { hunk ->
                val removed = quote(a.subList(hunk.removedFrom, hunk.removedTo))
                val added = quote(b.subList(hunk.addedFrom, hunk.addedTo))
                val line = when {
                    removed.isNotEmpty() && added.isNotEmpty() -> AppStrings.get(R.string.tools_compare_summary_both, hunk.page + 1, removed, added)
                    removed.isNotEmpty() -> AppStrings.get(R.string.tools_compare_summary_removed, hunk.page + 1, removed)
                    else -> AppStrings.get(R.string.tools_compare_summary_added, hunk.page + 1, added)
                }
                body(line, 5f)
            }
            if (comparison.hunks.size > LISTED_CHANGES) {
                body(AppStrings.get(R.string.tools_compare_report_more, comparison.hunks.size - LISTED_CHANGES), 8f)
            }
        }
        return layOut(doc, paragraphs)
    }

    private const val MARGIN = 56f

    /** Lays [paragraphs] out on A4 pages put before the document's first page; returns the page count. */
    private fun layOut(doc: PDDocument, paragraphs: List<Paragraph>): Int {
        val pageSize = PDRectangle.A4
        val width = pageSize.width - 2 * MARGIN
        val firstOriginal = if (doc.numberOfPages > 0) doc.getPage(0) else null
        var pages = 0
        var stream: PDPageContentStream? = null
        var y = 0f
        fun newPage() {
            stream?.close()
            val page = PDPage(pageSize)
            if (firstOriginal != null) doc.pages.insertBefore(page, firstOriginal) else doc.addPage(page)
            pages++
            stream = PDPageContentStream(doc, page)
            y = pageSize.height - MARGIN
        }
        try {
            newPage()
            for (paragraph in paragraphs) {
                val text = paragraph.text.map { if (it.isISOControl() || it.isWhitespace()) ' ' else it }.joinToString("").trim()
                if (text.isEmpty()) continue
                val font: PDFont = if (paragraph.bold) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA
                val latin = PdfTextImage.canEncode(font, text)
                val measure: (String) -> Float = if (latin) { s -> font.getStringWidth(s) / 1000f * paragraph.size }
                else { s -> runCatching { PdfTextImage.widthPt(s, paragraph.size, paragraph.bold) }.getOrDefault(s.length * paragraph.size * 0.6f) }
                val leading = paragraph.size * 1.35f
                y -= paragraph.spaceBefore
                for (line in wrap(text, width, measure)) {
                    if (y - leading < MARGIN) newPage()
                    y -= leading
                    val cs = stream!!
                    if (latin) {
                        cs.beginText()
                        cs.setFont(font, paragraph.size)
                        val c = paragraph.colour
                        cs.setNonStrokingColor(((c shr 16) and 0xFF) / 255f, ((c shr 8) and 0xFF) / 255f, (c and 0xFF) / 255f)
                        cs.newLineAtOffset(MARGIN, y + paragraph.size * 0.25f)
                        cs.showText(line)
                        cs.endText()
                    } else {
                        // Other scripts: a picture of the line drawn with the phone's fonts; skipped if that fails.
                        runCatching {
                            val stamp = PdfTextImage.create(doc, line, paragraph.size, paragraph.colour, paragraph.bold)
                            cs.drawImage(stamp.image, MARGIN, y, stamp.width, stamp.height)
                        }
                    }
                }
            }
        } finally {
            stream?.close()
        }
        return pages
    }

    /** Splits [text] into lines no wider than [width]; a word too long for a line is cut between characters. */
    internal fun wrap(text: String, width: Float, measure: (String) -> Float): List<String> {
        val lines = ArrayList<String>()
        var current = ""
        for (word in text.split(' ').filter { it.isNotEmpty() }) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (measure(candidate) <= width) {
                current = candidate
                continue
            }
            if (current.isNotEmpty()) lines += current
            current = word
            while (measure(current) > width && current.length > 1) {
                var cut = current.length - 1
                while (cut > 1 && measure(current.substring(0, cut)) > width) cut--
                lines += current.substring(0, cut)
                current = current.substring(cut)
            }
        }
        if (current.isNotEmpty()) lines += current
        return lines
    }
}
