package com.example.scanpro.imaging

import android.content.Context
import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.userRequire
import com.example.scanpro.imaging.doc.DocEditTool
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocSaver
import com.example.scanpro.imaging.doc.DocTextWriter
import com.example.scanpro.imaging.doc.DocTranslate
import com.example.scanpro.imaging.doc.PageKind
import com.example.scanpro.model.OcrScript
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** What Translate PDF makes. */
enum class TranslationOutput(val extension: String) { PDF("pdf"), WORD("docx"), TEXT("txt") }

/** The translated document: its file, its words (for Copy text) and what the person should know. */
class TranslatedPdf(val file: File, val pages: Int, val text: String, val notes: List<String>)

/**
 * Translate PDF: reads the pages as PDF to Word does (scanned pages by text recognition), hands every paragraph to the
 * translator, and writes the result. A PDF with its own text keeps its pages: the words are replaced in place by Edit
 * PDF's engine, so pictures, tables and lines stay and no original words are left behind. Scanned pages are pictures of
 * words, so a PDF with those is set again as new pages.
 */
object PdfTranslateTool {
    /** Gets some of the document's words, to find its language from, and returns the paragraph translator. */
    fun interface Opener { suspend fun open(sample: String): suspend (String) -> String }

    suspend fun translate(
        context: Context, uri: Uri, output: TranslationOutput, script: OcrScript, ocr: OcrEngine, title: String, out: File,
        report: (current: Int, total: Int, label: String) -> Unit, opener: Opener
    ): TranslatedPdf = withContext(BackgroundWork.tools) {
        val input = PdfToolsEngine.copyUriToTemp(context, uri, "translate_in_${UUID.randomUUID()}.pdf")
        val pageImage = File(context.cacheDir, "translate_page_${UUID.randomUUID()}.jpg")
        try {
            var needsNewPages = false
            var count = 0
            val pageOcr = PdfToTextEngine.PageOcr({ input }, script, ocr, pageImage)
            val original = PdfToolsEngine.openPdf(input, "").use { document ->
                count = document.numberOfPages
                userRequire(count > 0, R.string.tools_err_no_pages)
                val pages = pageOcr.use { reader ->
                    PdfToTextEngine.readPagesDetailed(document, { reader.read(it) }, withWords = false, onProgress = report)
                }
                pageOcr.requireText(pages, R.string.err_translation_no_text)
                val read = PdfToTextEngine.buildModel(document, pages, withImages = output != TranslationOutput.TEXT)
                needsNewPages = pages.any { it.source == PageTextSource.OCR } || read.pages.any { it.kind == PageKind.SCANNED && it.hasText }
                read
            }
            report(0, count, AppStrings.get(R.string.tools_translate_getting_ready))
            val translate = opener.open(DocTranslate.sample(original))
            val model = DocTranslate.translate(
                original, onPage = { report(it, count, AppStrings.get(R.string.tools_translate_page, it + 1, count)) }
            ) { text -> ensureActive(); translate(text) }
            report(count, count, AppStrings.get(R.string.tools_progress_saving_text))
            val notes = ArrayList<String>()
            pageOcr.problem?.let { notes += it }
            var file = out
            try {
                when (output) {
                    TranslationOutput.TEXT -> PdfToTextEngine.writeModel(model, TextExportFormat.TEXT, out)
                    TranslationOutput.WORD -> PdfToTextEngine.writeModel(model, TextExportFormat.WORD, out)
                    TranslationOutput.PDF -> if (!needsNewPages) {
                        // Details and bookmarks still quote the original's words on purpose: only the pages are translated.
                        notes += DocEditTool.notes(DocSaver.saveTo(input, model, out, DocEditTool.options(context, scrubMentions = false), original))
                    } else if (newPages(context, model, title, out)) {
                        notes += AppStrings.get(R.string.tools_translate_new_pages)
                    } else {
                        file = File(out.parentFile, out.nameWithoutExtension + ".docx")
                        PdfToTextEngine.writeModel(model, TextExportFormat.WORD, file)
                        notes += AppStrings.get(R.string.tools_translate_word_instead)
                    }
                }
            } catch (error: Throwable) {
                out.delete(); file.delete()
                throw error
            }
            TranslatedPdf(file, count, DocTextWriter.text(model).trim(), notes)
        } finally {
            input.delete()
            pageImage.delete()
        }
    }

    /** Sets [model] as new pages through the same steps as Word to PDF; false when this phone cannot do it by itself. */
    private suspend fun newPages(context: Context, model: DocModel, title: String, out: File): Boolean {
        val word = File(context.cacheDir, "translate_word_${UUID.randomUUID()}.docx")
        return try {
            PdfToTextEngine.writeModel(model, TextExportFormat.WORD, word)
            val html = word.inputStream().use { OfficeToHtml.convert(OfficeToHtml.Kind.DOCX, it, title) }
            HtmlToPdf.write(context, html, out)
            out.length() > 0
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: HtmlToPdf.DirectPrintUnavailable) {
            false
        } catch (_: HtmlToPdf.RendererGone) {
            false
        } finally {
            word.delete()
        }
    }
}
