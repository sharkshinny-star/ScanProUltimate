package com.example.scanpro.imaging

import android.content.Context
import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.userRequire
import com.example.scanpro.core.concurrent.BackgroundWork
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.documentinterchange.markedcontent.PDPropertyList
import java.io.File
import java.util.IdentityHashMap
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.ByteArrayOutputStream
import java.util.Collections

/**
 * Finding and removing watermarks and page numbers already in a PDF (owner's request, F295).
 *
 * What ScanPro draws is marked as the PDF standard asks: a watermark as `/Artifact <</Type /Pagination /Subtype
 * /Watermark>>`, page numbers as `/Artifact <</Type /Pagination /Subtype /PageNum>>` (marked content around the
 * drawing). Those are found and removed exactly, underline and all; Acrobat and Word mark theirs the same way or put
 * them on an optional-content layer named "Watermark", or as Watermark annotations, which are found too.
 *
 * Marks from other apps that are not labelled are recognised by their pattern:
 *  - a watermark is the same text (or the same picture) drawn on most pages, turned at an angle or see-through;
 *  - page numbers are a line on its own in the top or bottom eighth of the page that reads as a page number ("7",
 *    "Page 7", "Page 7 of 12", "7 / 12", "- 7 -") and counts up with the pages.
 * Text on scanned pages is part of the picture and cannot be taken out; the finder then reports nothing.
 */
object PdfStampTools {

    // ------------------------------------------------------------------ labelling what ScanPro draws

    private val PAGINATION = COSName.getPDFName("Pagination")
    private val WATERMARK = COSName.getPDFName("Watermark")
    private val PAGE_NUM = COSName.getPDFName("PageNum")
    private val HEADER = COSName.getPDFName("Header")
    private val FOOTER = COSName.getPDFName("Footer")
    /** Set on the header and footer lines ScanPro draws: Word and Acrobat label theirs the same way otherwise. */
    private val OWN = COSName.getPDFName("ScanPro")

    /**
     * The stream a mark is drawn in: after [page]'s content, or [behind] it. A mark behind comes first in the page's own
     * coordinates, so the content needs no reset; the mark must save and restore the graphics state itself.
     */
    internal fun markStream(doc: PDDocument, page: PDPage, behind: Boolean): PDPageContentStream =
        if (behind) PDPageContentStream(doc, page, PDPageContentStream.AppendMode.PREPEND, true, false)
        else PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true)

    /** Starts marked content around a watermark ([watermark] true) or page number, as the PDF standard labels them. */
    internal fun PDPageContentStream.beginStamp(watermark: Boolean) {
        val props = COSDictionary()
        props.setItem(COSName.TYPE, PAGINATION)
        props.setItem(COSName.SUBTYPE, if (watermark) WATERMARK else PAGE_NUM)
        beginMarkedContent(COSName.ARTIFACT, PDPropertyList.create(props))
    }

    /** Starts marked content around a header ([top]) or footer line, as the PDF standard labels them (A07). */
    internal fun PDPageContentStream.beginEdgeStamp(top: Boolean) {
        val props = COSDictionary()
        props.setItem(COSName.TYPE, PAGINATION)
        props.setItem(COSName.SUBTYPE, if (top) HEADER else FOOTER)
        props.setBoolean(OWN, true)
        beginMarkedContent(COSName.ARTIFACT, PDPropertyList.create(props))
    }

    /**
     * Takes out of [page] the header ([header]) and/or footer ([footer]) lines a previous Header and footer run labelled,
     * so running the tool again replaces them instead of printing a second line over the first (A07). Only lines with
     * ScanPro's own mark are touched: the header or footer the PDF had before, which Word and Acrobat label the same way,
     * is left alone. So is a line an older ScanPro stamped without the mark, as it cannot be told apart. Returns whether
     * such a line stays on the page, so the person can be told that the new one was added to it.
     */
    internal fun removeEdgeStamps(doc: PDDocument, page: PDPage, header: Boolean, footer: Boolean): Boolean {
        val analysis = runCatching { analyse(page) }.getOrNull() ?: return false
        val (own, others) = analysis.marked.filter { (header && it.kind == Kind.HEADER) || (footer && it.kind == Kind.FOOTER) }.partition { it.own }
        if (own.isNotEmpty()) rewrite(doc, page, analysis.tokens, own.map { it.range })
        // Word labels an empty header too: only one that draws something is worth a word.
        return others.any { line -> line.range.any { (analysis.tokens[it] as? Operator)?.name in DRAWS_TEXT_OR_PICTURE } }
    }

    private val DRAWS_TEXT_OR_PICTURE = setOf("Tj", "TJ", "'", "\"", "Do")

    /**
     * Takes out of [page] only the watermarks labelled as such (ScanPro's own, or a labelled Acrobat or Word layer), so
     * running Watermark again replaces its earlier mark. Unlabelled look-alikes are never touched here. Returns whether
     * anything was taken out.
     */
    internal fun removeLabelledWatermarks(doc: PDDocument, page: PDPage): Boolean {
        val analysis = runCatching { analyse(page) }.getOrNull() ?: return false
        val drop = analysis.marked.filter { it.kind == Kind.WATERMARK }.map { it.range }
        if (drop.isEmpty()) return false
        rewrite(doc, page, analysis.tokens, drop)
        return true
    }

    // ------------------------------------------------------------------ what was found

    /**
     * A watermark found in a PDF: on how many pages, and its words when they can be read. [labelledPages] counts the
     * pages whose watermark is labelled as one, which Watermark can replace.
     */
    data class WatermarkFinding(val pages: Int, val sample: String?, val labelledPages: Int = 0)

    /**
     * Page numbers found in a PDF: on how many pages, where, what they look like, and how to take them out.
     * [firstNumberedPage] is 1-based; [startsAt] the number written on it.
     */
    internal data class PageNumberFinding(
        val pages: Int,
        val position: PageNumberPosition,
        val format: PageNumberFormat?,
        val sample: String,
        val firstNumberedPage: Int,
        val startsAt: Int,
        val tagged: Boolean,
        val spans: Map<Int, List<PdfTextEditor.Span>> = emptyMap(),
        val remainders: Map<Pair<Int, Int>, String> = emptyMap()
    )

    // ------------------------------------------------------------------ files

    /** The watermark in the PDF at [uri], or null (read only). */
    suspend fun inspectWatermark(context: Context, uri: Uri, password: String = ""): WatermarkFinding? =
        inspect(context, uri, password) { scanWatermarks(it) }

    /** The page numbers in the PDF at [uri], or null (read only). */
    internal suspend fun inspectPageNumbers(context: Context, uri: Uri, password: String = ""): PageNumberFinding? =
        inspect(context, uri, password) { scanPageNumbers(it) }

    private suspend fun <T> inspect(context: Context, uri: Uri, password: String, read: (PDDocument) -> T?): T? = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "stamp_scan_${UUID.randomUUID()}.pdf")
        try {
            PdfToolsEngine.openPdf(temp, password).use { doc -> runCatching { read(doc) }.getOrNull() }
        } finally {
            temp.delete()
        }
    }

    /** Writes a copy of the PDF at [uri] without its watermark; fails with a message when none is found. */
    suspend fun removeWatermarkFile(
        context: Context,
        uri: Uri,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        password: String = ""
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        outputFile.parentFile?.mkdirs()
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "wm_rm_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = temp.length()
            val (total, changed) = PdfToolsEngine.openPdf(temp, password).use { doc ->
                val label = AppStrings.get(R.string.tools_progress_removing_watermark)
                // One step per page read, so a long PDF shows it moving and Cancel stops it between pages.
                val changed = removeWatermarks(doc) { page, pages -> onProgress(page, pages, label) }
                userRequire(changed > 0, R.string.tools_watermark_none_found)
                outputFile.deleteIfFails { doc.save(outputFile) }
                doc.numberOfPages to changed
            }
            PdfToolResult(
                outputFile = outputFile,
                pageCount = total,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = AppStrings.plural(R.plurals.tools_watermark_removed, changed, changed)
            )
        } finally {
            temp.delete()
        }
    }

    /** Writes a copy of the PDF at [uri] with its page numbers taken out; fails with a message when none are found. */
    suspend fun removePageNumbersFile(
        context: Context,
        uri: Uri,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        password: String = ""
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        outputFile.parentFile?.mkdirs()
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "num_rm_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = temp.length()
            val (total, changed) = PdfToolsEngine.openPdf(temp, password).use { doc ->
                val label = AppStrings.get(R.string.tools_progress_page_numbers)
                val job = coroutineContext
                // One step per page read, so a long PDF shows it moving and Cancel stops it between pages.
                val finding = scanPageNumbers(doc, onPage = { page, pages -> onProgress(page, pages, label) }, isActive = { job.isActive })
                userRequire(finding != null, R.string.tools_page_numbers_none_found)
                val changed = removePageNumbers(doc, finding!!)
                outputFile.deleteIfFails { doc.save(outputFile) }
                doc.numberOfPages to changed
            }
            PdfToolResult(
                outputFile = outputFile,
                pageCount = total,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = AppStrings.plural(R.plurals.tools_page_numbers_removed, changed, changed)
            )
        } finally {
            temp.delete()
        }
    }

    // ------------------------------------------------------------------ watermarks

    /** A watermark in [doc], or null. */
    fun scanWatermarks(doc: PDDocument): WatermarkFinding? {
        val plan = planWatermarks(doc)
        return if (plan.pagesTouched == 0) null else WatermarkFinding(plan.pagesTouched, plan.sample, plan.labelledPages)
    }

    /** Takes every watermark out of [doc] (in memory) and returns on how many pages one was. */
    suspend fun removeWatermarks(doc: PDDocument, onPage: (page: Int, pages: Int) -> Unit = { _, _ -> }): Int {
        val job = currentCoroutineContext()
        val plan = planWatermarks(doc, onPage) { job.isActive }
        var changed = 0
        doc.pages.forEachIndexed { index, page ->
            currentCoroutineContext().ensureActive()
            var touched = false
            val annotations = runCatching { page.annotations }.getOrNull()
            if (annotations != null && annotations.any { it.subtype == "Watermark" }) {
                page.annotations = annotations.filterNot { it.subtype == "Watermark" }
                touched = true
            }
            val analysis = plan.pages[index]
            if (analysis != null) {
                val drop = ArrayList<IntRange>()
                drop += analysis.marked.filter { it.kind == Kind.WATERMARK }.map { it.range }
                drop += analysis.blocks.filter { it.key in plan.textKeys && it.marking == null && it.looksLikeWatermark }.map { it.range }
                // The same picture drawn solid (the logo of a letterhead whose faded copy is the watermark) is not the watermark.
                drop += analysis.images.filter { it.key in plan.imageKeys && it.marking == null && it.seeThrough }.map { it.range }
                if (drop.isNotEmpty()) {
                    rewrite(doc, page, analysis.tokens, drop)
                    touched = true
                }
            }
            if (touched) changed++
        }
        return changed
    }

    private class WatermarkPlan(
        val pages: Map<Int, PageTokens>,
        val textKeys: Set<String>,
        val imageKeys: Set<COSBase>,
        val pagesTouched: Int,
        val sample: String?,
        val labelledPages: Int
    )

    /** Reports [onPage] after each page read; stops with an InterruptedException once [isActive] turns false. */
    private fun planWatermarks(
        doc: PDDocument,
        onPage: (page: Int, pages: Int) -> Unit = { _, _ -> },
        isActive: () -> Boolean = { true }
    ): WatermarkPlan {
        val total = doc.numberOfPages
        val pages = HashMap<Int, PageTokens>()
        val textPages = HashMap<String, MutableSet<Int>>()
        val imagePages = IdentityHashMap<COSBase, MutableSet<Int>>()
        val touched = HashSet<Int>()
        var labelled = 0
        var sample: String? = null
        doc.pages.forEachIndexed { index, page ->
            if (!isActive()) throw InterruptedException("Watermark scan cancelled")
            onPage(index + 1, total)
            if (runCatching { page.annotations }.getOrNull()?.any { it.subtype == "Watermark" } == true) touched += index
            val analysis = runCatching { analyse(page) }.getOrNull() ?: return@forEachIndexed
            pages[index] = analysis
            val marked = analysis.marked.filter { it.kind == Kind.WATERMARK }
            if (marked.isNotEmpty()) {
                touched += index
                labelled++
                if (sample == null) sample = analysis.blocks.firstOrNull { b -> marked.any { b.range.first in it.range } }?.text
            }
            // A watermark is turned or see-through on the pages it is on.
            analysis.blocks.filter { it.marking == null && it.looksLikeWatermark }.forEach { block ->
                textPages.getOrPut(block.key) { HashSet() } += index
            }
            analysis.images.filter { it.marking == null && it.seeThrough }.forEach { use ->
                imagePages.getOrPut(use.key) { HashSet() } += index
            }
        }
        // On most pages (at least two); a one-page PDF needs both a turn and transparency to be sure.
        val needed = if (total <= 1) 1 else maxOf(2, (total + 1) / 2)
        val textKeys = textPages.filter { (key, onPages) ->
            onPages.size >= needed && (total > 1 || pages.values.any { p -> p.blocks.any { it.key == key && it.turned && it.seeThrough } })
        }.keys
        val imageKeys = imagePages.filter { (_, onPages) -> total > 1 && onPages.size >= needed }.keys
        textKeys.forEach { key -> touched += textPages.getValue(key) }
        imageKeys.forEach { key -> touched += imagePages.getValue(key) }
        if (sample == null) sample = pages.values.asSequence().flatMap { it.blocks.asSequence() }.firstOrNull { it.key in textKeys }?.text
        return WatermarkPlan(pages, textKeys, imageKeys.toCollection(Collections.newSetFromMap(IdentityHashMap())), touched.size, sample, labelled)
    }

    // ------------------------------------------------------------------ page numbers

    private val NUMBER_PATTERNS = listOf(
        Regex("""^(?:page|pg\.?|p\.)?\s*(\d{1,4})$""", RegexOption.IGNORE_CASE) to PageNumberFormat.SIMPLE,
        Regex("""^page\s+(\d{1,4})\s+of\s+(\d{1,4})$""", RegexOption.IGNORE_CASE) to PageNumberFormat.PAGE_N_OF_M,
        Regex("""^(\d{1,4})\s*/\s*(\d{1,4})$""") to PageNumberFormat.N_SLASH_M,
        Regex("""^[-–—]\s*(\d{1,4})\s*[-–—]$""") to PageNumberFormat.DASH,
    )

    /** Page numbers in [doc], or null. Reports [onPage] after each page read; stops with an InterruptedException once [isActive] turns false. */
    internal fun scanPageNumbers(
        doc: PDDocument,
        onPage: (page: Int, pages: Int) -> Unit = { _, _ -> },
        isActive: () -> Boolean = { true }
    ): PageNumberFinding? {
        val total = doc.numberOfPages
        if (total < 1) return null
        // ScanPro's own (and other apps' labelled ones): exact.
        val taggedPages = ArrayList<Int>()
        val read = ArrayList<Reading>()
        for (i in 0 until total) {
            if (!isActive()) throw InterruptedException("Page number scan cancelled")
            onPage(i + 1, total)
            if (runCatching { analyse(doc.getPage(i)).marked.any { it.kind == Kind.PAGE_NUMBER } }.getOrDefault(false)) taggedPages += i
            readNumbersOn(doc, i, read)
        }
        if (taggedPages.isNotEmpty()) {
            val best = read.bestGroup()
            return PageNumberFinding(
                pages = taggedPages.size,
                position = best?.position ?: PageNumberPosition.BOTTOM_CENTER,
                format = best?.format,
                sample = best?.sample ?: "",
                firstNumberedPage = taggedPages.first() + 1,
                startsAt = best?.let { taggedPages.first() + 1 + it.offset } ?: (taggedPages.first() + 1),
                tagged = true,
                spans = best?.spans ?: emptyMap(),
                remainders = best?.remainders ?: emptyMap()
            )
        }
        if (total < 2) return null
        val best = read.bestGroup() ?: return null
        // Counting up on at least half the pages (two at least): a lone "3" at the foot of a page is not enough.
        if (best.spans.size < maxOf(2, (total + 1) / 2)) return null
        val first = best.spans.keys.min()
        return PageNumberFinding(
            pages = best.spans.size,
            position = best.position,
            format = best.format,
            sample = best.sample,
            firstNumberedPage = first + 1,
            startsAt = first + 1 + best.offset,
            tagged = false,
            spans = best.spans,
            remainders = best.remainders
        )
    }

    /** Takes the page numbers [finding] describes out of [doc] (in memory); returns on how many pages. */
    internal fun removePageNumbers(doc: PDDocument, finding: PageNumberFinding): Int {
        val changed = HashSet<Int>()
        if (finding.tagged) {
            doc.pages.forEachIndexed { index, page ->
                val analysis = runCatching { analyse(page) }.getOrNull() ?: return@forEachIndexed
                val drop = analysis.marked.filter { it.kind == Kind.PAGE_NUMBER }.map { it.range }
                if (drop.isNotEmpty()) {
                    rewrite(doc, page, analysis.tokens, drop)
                    changed += index
                }
            }
        }
        // The rest, read from the text: deleted line by line as Edit PDF text deletes a line (glyphs cut out; a white
        // cover only where they cannot be). Pages already cleared above are read afresh, so nothing is cut twice.
        val group = if (finding.tagged) readNumbers(doc).bestGroup() else null
        val remaining = if (finding.tagged) group?.spans.orEmpty().filterKeys { it !in changed } else finding.spans
        val keep = if (finding.tagged) group?.remainders.orEmpty() else finding.remainders
        // A number alone on its line is deleted; one inside a footer leaves the rest of the line in place.
        val edits = remaining.flatMap { (page, spans) ->
            spans.map { PdfTextEditor.Edit(page, it.index, keep[page to it.index].orEmpty(), bold = it.bold, italic = it.italic, size = it.fontSize) }
        }
        if (edits.isNotEmpty()) {
            PdfTextEditor.apply(doc, edits)
            changed += remaining.keys
        }
        return changed.size
    }

    /** [remainder]: the line without its page number ("" when the line is only the number). */
    private class Reading(
        val page: Int, val span: PdfTextEditor.Span, val number: Int, val format: PageNumberFormat, val top: Boolean, val column: Int,
        val remainder: String = ""
    )

    private class NumberGroup(
        val offset: Int, val top: Boolean, val column: Int, val format: PageNumberFormat?,
        val sample: String, val spans: Map<Int, List<PdfTextEditor.Span>>,
        /** Per span (page to index), the words of its line that are not the page number, kept when it is removed. */
        val remainders: Map<Pair<Int, Int>, String> = emptyMap()
    ) {
        val position: PageNumberPosition get() = when (column) {
            0 -> if (top) PageNumberPosition.TOP_LEFT else PageNumberPosition.BOTTOM_LEFT
            2 -> if (top) PageNumberPosition.TOP_RIGHT else PageNumberPosition.BOTTOM_RIGHT
            else -> if (top) PageNumberPosition.TOP_CENTER else PageNumberPosition.BOTTOM_CENTER
        }
    }

    private fun List<Reading>.bestGroup(): NumberGroup? {
        if (isEmpty()) return null
        val groups = groupBy { Triple(it.page - it.number + 1 /* offset */, it.top, it.column) }
        val (key, readings) = groups.maxByOrNull { (_, list) -> list.distinctBy { it.page }.size } ?: return null
        val formats = readings.groupingBy { it.format }.eachCount()
        return NumberGroup(
            offset = -key.first,
            top = key.second,
            column = key.third,
            format = formats.maxByOrNull { it.value }?.key,
            sample = readings.first().span.text,
            spans = readings.groupBy { it.page }.mapValues { (_, list) -> list.map { it.span } },
            remainders = readings.filter { it.remainder.isNotEmpty() }.associate { (it.page to it.span.index) to it.remainder }
        )
    }

    private fun readNumbers(doc: PDDocument): List<Reading> {
        val out = ArrayList<Reading>()
        for (i in 0 until doc.numberOfPages) readNumbersOn(doc, i, out)
        return out
    }

    /** Adds the page numbers read on page [i] (0-based) to [out]. */
    private fun readNumbersOn(doc: PDDocument, i: Int, out: MutableList<Reading>) {
        val page = doc.getPage(i)
        val (seenW, seenH) = WatermarkGeometry.seenSize(page.cropBox.width, page.cropBox.height, page.rotation)
        if (seenW <= 0f || seenH <= 0f) return
        val spans = runCatching { PdfTextEditor.spans(doc, i) }.getOrDefault(emptyList())
        for (span in spans) {
            val top = span.bottom < seenH * EDGE_BAND
            val bottom = span.top > seenH * (1f - EDGE_BAND)
            if (!top && !bottom) continue
            val text = span.text.trim()
            val whole = NUMBER_PATTERNS.firstNotNullOfOrNull { (pattern, format) ->
                pattern.matchEntire(text)?.let { m -> m.groupValues[1].toIntOrNull()?.let { Triple(it, format, "") } }
            }
            // E2: Roman numerals on their own ("iv", "Page xii"), and a page number inside a longer footer
            // ("Confidential – Page 3 of 12"), where only the number is taken out and the rest stays.
            val (number, format, remainder) = whole ?: romanNumber(text) ?: numberInLine(text) ?: continue
            val centre = (span.left + span.right) / 2f / seenW
            val column = when {
                centre < 0.36f -> 0
                centre > 0.64f -> 2
                else -> 1
            }
            out += Reading(i, span, number, format, top, column, remainder)
        }
    }

    private val ROMAN_LINE = Regex("""^(?:page\s+)?([ivxlcdm]{1,8})$""", RegexOption.IGNORE_CASE)
    private val NUMBER_IN_LINE = Regex(
        """(?:^|(?<=[\s|•·–—-]))(?:page|pg\.?|p\.)\s*(\d{1,4})(?:\s*(of|/)\s*(\d{1,4}))?(?=$|[\s|•·–—-])""",
        RegexOption.IGNORE_CASE
    )
    private val SEPARATOR = """[|•·–—-]"""

    private fun romanNumber(text: String): Triple<Int, PageNumberFormat, String>? {
        val m = ROMAN_LINE.matchEntire(text) ?: return null
        return romanValue(m.groupValues[1])?.let { Triple(it, PageNumberFormat.SIMPLE, "") }
    }

    /** A strictly formed Roman numeral's value (i to mmmcmxcix), or null. */
    internal fun romanValue(raw: String): Int? {
        val r = raw.lowercase()
        if (!Regex("""^m{0,3}(cm|cd|d?c{0,3})(xc|xl|l?x{0,3})(ix|iv|v?i{0,3})$""").matches(r) || r.isEmpty()) return null
        val values = mapOf('i' to 1, 'v' to 5, 'x' to 10, 'l' to 50, 'c' to 100, 'd' to 500, 'm' to 1000)
        var total = 0
        for (k in r.indices) {
            val v = values.getValue(r[k])
            total += if (k + 1 < r.length && values.getValue(r[k + 1]) > v) -v else v
        }
        return total
    }

    private fun numberInLine(text: String): Triple<Int, PageNumberFormat, String>? {
        val m = NUMBER_IN_LINE.find(text) ?: return null
        // The whole line would have matched above; this is only for a number with other words around it.
        if (m.range.first == 0 && m.range.last == text.lastIndex) return null
        val number = m.groupValues[1].toIntOrNull() ?: return null
        val format = when {
            m.groupValues[2].equals("of", ignoreCase = true) -> PageNumberFormat.PAGE_N_OF_M
            m.groupValues[2] == "/" -> PageNumberFormat.N_SLASH_M
            else -> PageNumberFormat.SIMPLE
        }
        val rest = (text.substring(0, m.range.first) + " " + text.substring(m.range.last + 1))
            .replace(Regex("""\s*$SEPARATOR\s*$SEPARATOR\s*"""), " - ")
            .replace(Regex("""^\s*$SEPARATOR\s*|\s*$SEPARATOR\s*$"""), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
        return if (rest.isEmpty()) null else Triple(number, format, rest)
    }

    /** The top and bottom part of the page where page numbers are looked for. */
    private const val EDGE_BAND = 0.125f

    // ------------------------------------------------------------------ reading a page's drawing

    private enum class Kind { WATERMARK, PAGE_NUMBER, HEADER, FOOTER, OTHER }

    /** [own]: a header or footer line with ScanPro's own mark on it. */
    private class Marked(val range: IntRange, val kind: Kind, val own: Boolean)
    private class TextBlock(val range: IntRange, val key: String, val text: String?, val turned: Boolean, val seeThrough: Boolean, val marking: Kind?) {
        /** Turned or see-through, as a watermark is; a plain copy of the same words is ordinary text. */
        val looksLikeWatermark: Boolean get() = turned || seeThrough
    }
    private class ImageUse(val range: IntRange, val key: COSBase, val seeThrough: Boolean, val marking: Kind?)
    private class PageTokens(val tokens: List<Any>, val marked: List<Marked>, val blocks: List<TextBlock>, val images: List<ImageUse>)

    private class GState(var turned: Boolean = false, var seeThrough: Boolean = false)

    private fun analyse(page: PDPage): PageTokens {
        val parser = PDFStreamParser(page)
        parser.parse()
        val tokens: List<Any> = parser.tokens
        val resources = page.resources
        val marked = ArrayList<Marked>()
        val blocks = ArrayList<TextBlock>()
        val images = ArrayList<ImageUse>()
        val markStack = ArrayList<Triple<Int, Kind, Boolean>>()
        val states = ArrayList<GState>().apply { add(GState()) }
        var operandsFrom = 0
        var blockStart = -1
        var blockTurned = false
        var blockSeeThrough = false
        val blockBytes = ByteArrayOutputStream()
        fun state() = states.last()
        fun marking(): Kind? = markStack.lastOrNull { it.second != Kind.OTHER }?.second
        for ((i, token) in tokens.withIndex()) {
            if (token !is Operator) continue
            val operands = tokens.subList(operandsFrom, i)
            when (token.name) {
                "q" -> states += GState(state().turned, state().seeThrough)
                "Q" -> if (states.size > 1) states.removeAt(states.lastIndex)
                "cm" -> if (operands.size >= 4 && (abs(num(operands[1])) > 0.01f || abs(num(operands[2])) > 0.01f)) state().turned = true
                "gs" -> {
                    val name = operands.lastOrNull() as? COSName
                    val alpha = name?.let { runCatching { resources?.getExtGState(it)?.nonStrokingAlphaConstant }.getOrNull() }
                    // Set back to solid too: without q and Q around it, a see-through shape made all that follows look see-through.
                    if (alpha != null) state().seeThrough = alpha < 0.99f
                }
                "BDC", "BMC" -> {
                    val tag = operands.firstOrNull() as? COSName
                    val props: COSDictionary? = when (val p = operands.getOrNull(1)) {
                        is COSDictionary -> p
                        is COSName -> runCatching { resources?.getProperties(p)?.cosObject }.getOrNull()
                        else -> null
                    }
                    markStack += Triple(operandsFrom, kindOf(tag, props), props?.getBoolean(OWN, false) == true)
                }
                "EMC" -> if (markStack.isNotEmpty()) {
                    val (start, kind, own) = markStack.removeAt(markStack.lastIndex)
                    if (kind != Kind.OTHER) marked += Marked(start..i, kind, own)
                }
                "BT" -> { blockStart = operandsFrom; blockTurned = false; blockSeeThrough = false; blockBytes.reset() }
                "Tm" -> if (operands.size >= 6 && (abs(num(operands[1])) > 0.01f || abs(num(operands[2])) > 0.01f)) blockTurned = true
                "Tj", "'", "\"" -> (operands.lastOrNull() as? COSString)?.let { blockBytes.write(it.bytes); if (state().seeThrough) blockSeeThrough = true }
                "TJ" -> (operands.lastOrNull() as? COSArray)?.forEach { if (it is COSString) { blockBytes.write(it.bytes); if (state().seeThrough) blockSeeThrough = true } }
                "ET" -> if (blockStart >= 0) {
                    val bytes = blockBytes.toByteArray()
                    if (bytes.isNotEmpty()) {
                        val readable = String(bytes, Charsets.ISO_8859_1).takeIf { s -> s.all { it.code in 32..126 } }?.trim()
                        blocks += TextBlock(blockStart..i, bytes.joinToString("") { "%02x".format(it) }, readable, blockTurned || state().turned, blockSeeThrough, marking())
                    }
                    blockStart = -1
                }
                "Do" -> {
                    val name = operands.lastOrNull() as? COSName
                    val xobject = name?.let { runCatching { resources?.getXObject(it) }.getOrNull() }
                    if (xobject is PDImageXObject) {
                        images += ImageUse(operandsFrom..i, xobject.cosObject, state().seeThrough, marking())
                    }
                }
            }
            operandsFrom = i + 1
        }
        return PageTokens(tokens, marked, blocks, images)
    }

    private fun kindOf(tag: COSName?, props: COSDictionary?): Kind {
        if (props == null) return Kind.OTHER
        if (tag == COSName.ARTIFACT) {
            return when (props.getCOSName(COSName.SUBTYPE)) {
                WATERMARK -> Kind.WATERMARK
                PAGE_NUM -> Kind.PAGE_NUMBER
                HEADER -> Kind.HEADER
                FOOTER -> Kind.FOOTER
                else -> Kind.OTHER
            }
        }
        // An optional-content layer named as a watermark (Acrobat and Word).
        if (tag == COSName.OC && props.getCOSName(COSName.TYPE) == COSName.OCG) {
            if (props.getString(COSName.NAME)?.contains("watermark", ignoreCase = true) == true) return Kind.WATERMARK
        }
        return Kind.OTHER
    }

    private fun num(token: Any?): Float = (token as? COSNumber)?.floatValue() ?: 0f

    /** Writes [page]'s drawing back without the tokens in [drop]. */
    private fun rewrite(doc: PDDocument, page: PDPage, tokens: List<Any>, drop: List<IntRange>) {
        val skip = BooleanArray(tokens.size)
        drop.forEach { range -> for (k in range) if (k in skip.indices) skip[k] = true }
        val kept = tokens.filterIndexed { k, _ -> !skip[k] }
        val stream = PDStream(doc)
        stream.createOutputStream(COSName.FLATE_DECODE).use { ContentStreamWriter(it).writeTokens(kept) }
        page.setContents(stream)
    }
}
