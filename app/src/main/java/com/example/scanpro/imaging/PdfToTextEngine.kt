package com.example.scanpro.imaging

import com.example.scanpro.core.concurrent.BackgroundWork
import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.annotation.StringRes
import com.example.scanpro.R
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.isAppMessage
import com.example.scanpro.core.text.userRequire
import com.example.scanpro.model.OcrScript
import com.example.scanpro.imaging.doc.DocExtractor
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocTextWriter
import com.example.scanpro.imaging.doc.DocXlsxWriter
import com.example.scanpro.imaging.doc.DocxWriter
import com.example.scanpro.imaging.doc.FixedItem
import com.example.scanpro.imaging.doc.BlockKind
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import com.example.scanpro.intelligence.OcrLayout
import com.example.scanpro.model.OcrWord
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException

/** What "PDF to text" writes. */
enum class TextExportFormat(val extension: String) {
    TEXT("txt"),
    WORD("docx"),
    /** One sheet per page; tables are rebuilt from where each word sits on the page (as iLovePDF's PDF to Excel). */
    EXCEL("xlsx"),
    /** One slide per page (long pages continue on further slides); text only, as the Word output. */
    POWERPOINT("pptx")
}

/** Where a page's text came from. */
enum class PageTextSource { TEXT_LAYER, OCR, NONE }

/** A page's text; [words] are its words with their boxes (fractions of the page), read only for the Excel output. */
data class PdfTextPage(val text: String, val source: PageTextSource, val words: List<OcrWord> = emptyList())

/** What "PDF to text" did. Page numbers in the lists start at 1. */
data class PdfTextOutcome(
    val outputFile: File,
    val pageCount: Int,
    val textLayerPages: Int,
    val ocrPages: List<Int>,
    val emptyPages: List<Int>,
    val originalSizeBytes: Long,
    /** What the converted file holds (Word, Excel and text; null for PowerPoint). */
    val summary: ConvertSummary? = null,
    /** Why pages could not be read by text recognition (its model or Play services is missing); null when it could run. */
    val ocrProblem: String? = null
)

/** "3 pages · 2 tables · 14 paragraphs · 1 image", shown after converting. */
data class ConvertSummary(val pages: Int, val tables: Int, val paragraphs: Int, val images: Int) {
    companion object {
        internal fun of(model: DocModel) = ConvertSummary(
            pages = model.pages.size,
            tables = model.tableCount,
            paragraphs = model.pages.sumOf { p -> p.textBlocks.filter { it.kind != BlockKind.HEADER_FOOTER }.sumOf { it.paragraphs.size } },
            images = model.pages.sumOf { p -> p.fixed.count { it is FixedItem.Image && !(p.hasText && it.rect.width * it.rect.height >= p.width * p.height * 0.6f) } }
        )
    }
}

/**
 * Turns a PDF into plain text or a Word document. A page with a text layer is read with PDFBox's text stripper; a
 * page without one (a scan) is drawn, one page at a time, and read with the on-device OCR. The output has no
 * password, whatever the PDF had.
 */
object PdfToTextEngine {
    /**
     * Reads every page of [document]: its text layer when it has text, otherwise whatever [ocrPage] (given the
     * 0-based page index) reads from it. [ocrPage] is called only for pages without text, one at a time.
     */
    internal suspend fun readPages(
        document: PDDocument,
        ocrPage: suspend (index: Int) -> String,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): List<PdfTextPage> = readPagesDetailed(document, { index -> OcrResult(ocrPage(index), emptyList()) }, withWords = false, onProgress = onProgress)

    /**
     * As [readPages], and with [withWords] each page also carries its words and where they sit: from the text layer
     * when there is one, otherwise from the OCR result. Tables are rebuilt from those positions.
     */
    internal suspend fun readPagesDetailed(
        document: PDDocument,
        ocrPage: suspend (index: Int) -> OcrResult,
        withWords: Boolean,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): List<PdfTextPage> {
        val total = document.numberOfPages
        val stripper = PDFTextStripper()
        val pages = ArrayList<PdfTextPage>(total)
        for (index in 0 until total) {
            currentCoroutineContext().ensureActive()
            onProgress(index + 1, total, AppStrings.get(R.string.tools_progress_reading_text, index + 1, total))
            stripper.startPage = index + 1
            stripper.endPage = index + 1
            val layer = runCatching { stripper.getText(document) }.getOrDefault("").trim()
            val visible = PageTextRules.usableVisible(layer)
            // A stray line of text over a picture (a scanning app's stamp) is not the page's text: read the picture too.
            val sparse = visible in 1 until PageTextRules.SPARSE_TEXT_CHARS && PageTextRules.pageHasImage(document.getPage(index))
            fun layerPage(): PdfTextPage {
                val words = if (withWords) runCatching { WordPositionStripper.words(document, index) }.getOrDefault(emptyList()) else emptyList()
                return PdfTextPage(layer, PageTextSource.TEXT_LAYER, words)
            }
            if (visible > 0 && !sparse) {
                pages += layerPage()
            } else if (visible == 0) {
                // One page that cannot be drawn or read no longer fails the whole export (F290): it is left empty,
                // as the sparse-page path below already does.
                val read = try {
                    ocrPage(index)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                if (read == null) {
                    pages += PdfTextPage("", PageTextSource.NONE, emptyList())
                    continue
                }
                val text = read.text.trim()
                pages += PdfTextPage(text, if (text.isEmpty()) PageTextSource.NONE else PageTextSource.OCR, read.words)
            } else {
                // The OCR result is used only when it reads more than the layer holds; if OCR fails, the layer stays.
                val read = try {
                    ocrPage(index)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                val text = read?.text?.trim().orEmpty()
                pages += if (read != null && PageTextRules.countVisible(text) > visible) {
                    PdfTextPage(text, PageTextSource.OCR, read.words)
                } else layerPage()
            }
        }
        return pages
    }

    /** The text of a page as shown in the output: a heading, then its text (or a note that there was none). */
    internal fun pageBlock(number: Int, page: PdfTextPage): String {
        val body = if (page.source == PageTextSource.NONE) AppStrings.get(R.string.tools_text_page_empty) else page.text
        return AppStrings.get(R.string.tools_text_page_heading, number) + "\n" + body
    }

    /** One block per page, a blank line between them. */
    internal fun plainText(pages: List<PdfTextPage>): String =
        pages.mapIndexed { index, page -> pageBlock(index + 1, page) }.joinToString("\n\n") + "\n"

    /**
     * Writes [pages] as [format]. For Excel, [oneSheet] puts every page on a single sheet named after [title], each
     * page's rows under a "Page n" row, so a statement that runs over many pages is one table to filter and sum.
     */
    internal fun write(title: String, pages: List<PdfTextPage>, format: TextExportFormat, outputFile: File, oneSheet: Boolean = false) {
        outputFile.parentFile?.mkdirs()
        when (format) {
            TextExportFormat.TEXT -> outputFile.writeText(plainText(pages), Charsets.UTF_8)
            // The Word writer puts one paragraph per line and a page break between pages.
            TextExportFormat.WORD -> DocxExporter.export(title, pages.mapIndexed { index, page -> pageBlock(index + 1, page) }, outputFile)
            TextExportFormat.POWERPOINT -> PptxExporter.export(
                pages.flatMapIndexed { index, page ->
                    PptxExporter.paginate(
                        AppStrings.get(R.string.tools_text_page_heading, index + 1),
                        if (page.source == PageTextSource.NONE) "" else page.text,
                        AppStrings.get(R.string.tools_text_page_empty)
                    )
                },
                outputFile
            )
            TextExportFormat.EXCEL -> XlsxExporter.export(
                if (oneSheet) listOf(XlsxExporter.Sheet(title, oneSheetRows(pages)))
                else pages.mapIndexed { index, page -> XlsxExporter.Sheet(AppStrings.get(R.string.tools_text_page_heading, index + 1), sheetRows(page)) },
                outputFile
            )
        }
    }

    /**
     * The document model of the read pages (plan R1): a page with a text layer from its own text, drawing and links; a
     * page read by OCR from where its words sit; a page with no text empty. [withImages] reads image files for Word.
     */
    internal fun buildModel(document: PDDocument, pages: List<PdfTextPage>, withImages: Boolean, formCells: Boolean = false): DocModel {
        val options = DocExtractor.Options(withImageData = withImages, formCells = formCells)
        val raws = pages.mapIndexed { index, page ->
            val pdPage = document.getPage(index)
            val turned = ((pdPage.rotation % 360) + 360) % 360 in setOf(90, 270)
            val width = if (turned) pdPage.cropBox.height else pdPage.cropBox.width
            val height = if (turned) pdPage.cropBox.width else pdPage.cropBox.height
            when (page.source) {
                PageTextSource.TEXT_LAYER -> DocExtractor.raw(document, index, options).takeIf { raw -> raw.lines.isNotEmpty() }
                    ?: DocExtractor.rawFromText(index, width, height, page.text)
                PageTextSource.OCR -> if (page.words.isNotEmpty()) DocExtractor.rawFromWords(index, width, height, page.words)
                    else DocExtractor.rawFromText(index, width, height, page.text)
                PageTextSource.NONE -> DocExtractor.Raw(index, width, height, 0, emptyList(), emptyList())
            }
        }
        return DocExtractor.build(raws, options)
    }

    /** Writes [model] as [format] (not PowerPoint); [stacked] and [tablesOnly] are the Excel choices. */
    internal fun writeModel(model: DocModel, format: TextExportFormat, outputFile: File, stacked: Boolean = false, tablesOnly: Boolean = false) {
        outputFile.parentFile?.mkdirs()
        when (format) {
            TextExportFormat.TEXT -> outputFile.writeText(DocTextWriter.text(model), Charsets.UTF_8)
            TextExportFormat.WORD -> outputFile.outputStream().use { DocxWriter.write(model, it) }
            TextExportFormat.EXCEL -> outputFile.outputStream().use {
                DocXlsxWriter.write(
                    model, it,
                    DocXlsxWriter.Options(
                        stacked = stacked, tablesOnly = tablesOnly,
                        tableName = { n -> AppStrings.get(R.string.cvt_xlsx_sheet_table, n) },
                        otherText = AppStrings.get(R.string.cvt_xlsx_sheet_other),
                        stackedName = AppStrings.get(R.string.cvt_xlsx_sheet_tables)
                    )
                )
            }
            TextExportFormat.POWERPOINT -> error("PowerPoint is written from the page texts")
        }
    }

    /** A page as spreadsheet rows: a table rebuilt from word positions when known, else one row per line of text. */
    internal fun sheetRows(page: PdfTextPage): List<List<String>> = when {
        page.source == PageTextSource.NONE -> listOf(listOf(AppStrings.get(R.string.tools_text_page_empty)))
        page.words.isNotEmpty() -> OcrLayout.table(page.words).ifEmpty { textRows(page.text) }
        else -> textRows(page.text)
    }

    /** Every page's rows in turn, each under a "Page n" row (an empty page keeps its one note row). */
    internal fun oneSheetRows(pages: List<PdfTextPage>): List<List<String>> = pages.flatMapIndexed { index, page ->
        listOf(listOf(AppStrings.get(R.string.tools_text_page_heading, index + 1))) + sheetRows(page)
    }

    private fun textRows(text: String): List<List<String>> = text.lines().filter { it.isNotBlank() }.map { listOf(it.trim()) }

    /** "3, 4, 9", cut short with an ellipsis when long. */
    fun pageList(pages: List<Int>, limit: Int = 20): String =
        pages.take(limit).joinToString(", ") + if (pages.size > limit) "…" else ""

    /**
     * Converts [inputUri] to [format] in [outputFile]. A protected PDF is opened with [password]; when it has none, or
     * it is wrong, this stops with [PdfPasswordNeededException] so the user can be asked.
     */
    suspend fun convert(
        context: Context,
        inputUri: Uri,
        format: TextExportFormat,
        script: OcrScript,
        ocr: OcrEngine,
        title: String,
        outputFile: File,
        password: String? = null,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        oneSheet: Boolean = false,
        tablesOnly: Boolean = false
    ): PdfTextOutcome = withContext(BackgroundWork.tools) {
        val input = PdfToolsEngine.copyUriToTemp(context, inputUri, "pdftext_in_${UUID.randomUUID()}.pdf")
        // PdfRenderer cannot draw a protected file, so pages that need reading are drawn from an unprotected copy.
        val plainCopy = File(context.cacheDir, "pdftext_plain_${UUID.randomUUID()}.pdf")
        val pageImage = File(context.cacheDir, "pdftext_page_${UUID.randomUUID()}.jpg")
        try {
            val document = try {
                PdfToolsEngine.openPdf(input, password.orEmpty())
            } catch (locked: InvalidPasswordException) {
                throw PdfPasswordNeededException(inputUri, wrongPassword = password != null, cause = locked)
            }
            document.use {
                val total = document.numberOfPages
                userRequire(total > 0, R.string.tools_err_no_pages)
                val wasEncrypted = document.isEncrypted
                val pageOcr = PageOcr(
                    renderSource = {
                        if (!wasEncrypted) input
                        else {
                            if (!plainCopy.exists()) document.save(plainCopy)
                            plainCopy
                        }
                    },
                    script = script,
                    ocr = ocr,
                    pageImage = pageImage
                )
                val withWords = format == TextExportFormat.EXCEL
                val pages = pageOcr.use { reader -> readPagesDetailed(document, { index -> reader.read(index) }, withWords, onProgress) }

                pageOcr.requireText(pages, R.string.tools_err_pdf_text_none)
                onProgress(total, total, AppStrings.get(R.string.tools_progress_saving_text))
                // Word, Excel and text are written from the document model; PowerPoint from the page texts.
                val model = if (format == TextExportFormat.POWERPOINT) null else buildModel(document, pages, withImages = format == TextExportFormat.WORD)
                try {
                    if (model != null) writeModel(model, format, outputFile, oneSheet, tablesOnly) else write(title, pages, format, outputFile, oneSheet)
                } catch (error: Throwable) {
                    outputFile.delete()
                    throw error
                }
                PdfTextOutcome(
                    outputFile = outputFile,
                    pageCount = total,
                    textLayerPages = pages.count { it.source == PageTextSource.TEXT_LAYER },
                    ocrPages = pages.withIndex().filter { it.value.source == PageTextSource.OCR }.map { it.index + 1 },
                    emptyPages = pages.withIndex().filter { it.value.source == PageTextSource.NONE }.map { it.index + 1 },
                    originalSizeBytes = input.length(),
                    summary = model?.let { ConvertSummary.of(it) },
                    ocrProblem = pageOcr.problem
                )
            }
        } finally {
            input.delete()
            plainCopy.delete()
            pageImage.delete()
        }
    }

    /** Reads pages with the on-device OCR, drawing one page at a time (never all page images at once). */
    internal class PageOcr(
        private val renderSource: () -> File,
        private val script: OcrScript,
        private val ocr: OcrEngine,
        private val pageImage: File
    ) : Closeable {
        private var descriptor: ParcelFileDescriptor? = null
        private var renderer: PdfRenderer? = null
        private var prepared = false
        private var modelError: Exception? = null

        /** Why text recognition could not start, in words for people; null when it could or was never needed. */
        val problem: String? get() = modelError?.takeIf(::isAppMessage)?.message

        /** Stops when no page of [pages] has text: with the reason recognition could not start, otherwise [noText]. */
        fun requireText(pages: List<PdfTextPage>, @StringRes noText: Int) {
            if (pages.any { it.source != PageTextSource.NONE }) return
            modelError?.let { throw it }
            userRequire(false, noText)
        }

        suspend fun read(index: Int): OcrResult {
            // Fetch the text model first (once), so a missing download is one clear error, not a minute's wait per page.
            modelError?.let { throw it }
            if (!prepared) {
                try {
                    ocr.prepare(script)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    modelError = error
                    throw error
                }
                prepared = true
            }
            val active = renderer ?: run {
                val opened = ParcelFileDescriptor.open(renderSource(), ParcelFileDescriptor.MODE_READ_ONLY)
                descriptor = opened
                PdfRenderer(opened).also { renderer = it }
            }
            PdfOcrEngine.renderPage(active, index, pageImage)
            return ocr.recognizeDetailed(pageImage, script)
        }

        override fun close() {
            runCatching { renderer?.close() }
            runCatching { descriptor?.close() }
            pageImage.delete()
        }
    }

    /**
     * Words of one page with their boxes as fractions of the page, from the text layer. PDFBox hands over one word at a
     * time with the position of every character, so each word's box is the span of its characters.
     */
    private class WordPositionStripper private constructor() : PDFTextStripper() {
        private val found = mutableListOf<OcrWord>()

        init { sortByPosition = true }

        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            var current = mutableListOf<TextPosition>()
            fun flush() {
                // Reading order with plain letters (R94): an Arabic or Hebrew word was written into its cell backwards.
                val word = VisualText.logical(current.joinToString("") { it.unicode.orEmpty() }.trim())
                if (word.isNotEmpty()) {
                    val first = current.first()
                    // The box is measured along the text's own direction; on a turned page that runs along the page's
                    // height, so the page's sides swap (R94: fractions above 1 scrambled the rebuilt table).
                    val turned = first.dir == 90f || first.dir == 270f
                    val width = (if (turned) first.pageHeight else first.pageWidth).coerceAtLeast(1f)
                    val height = (if (turned) first.pageWidth else first.pageHeight).coerceAtLeast(1f)
                    found += OcrWord(
                        word,
                        current.minOf { it.xDirAdj } / width,
                        current.minOf { it.yDirAdj - it.heightDir } / height,
                        current.maxOf { it.xDirAdj + it.widthDirAdj } / width,
                        current.maxOf { it.yDirAdj } / height
                    )
                }
                current = mutableListOf()
            }
            textPositions.forEach { position -> if (position.unicode.isNullOrBlank()) flush() else current += position }
            flush()
            super.writeString(text, textPositions)
        }

        companion object {
            fun words(document: PDDocument, index: Int): List<OcrWord> {
                val stripper = WordPositionStripper()
                stripper.startPage = index + 1
                stripper.endPage = index + 1
                stripper.getText(document)
                return stripper.found
            }
        }
    }
}
