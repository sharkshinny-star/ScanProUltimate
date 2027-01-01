package com.example.scanpro.imaging.doc

import android.content.Context
import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.imaging.CarriedFonts
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.imaging.PdfToolResult
import com.example.scanpro.imaging.PdfToolsEngine
import com.example.scanpro.imaging.PhoneTextShaper
import com.example.scanpro.imaging.RenderedBackground
import com.example.scanpro.imaging.phoneUnicodeFont
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import java.util.UUID
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Document mode on the phone (R3): writes the Word-like editor's [DocModel] into a PDF with [DocSaver] and the phone's
 * fonts, shaper and page background, and draws a page of it as it will be saved.
 */
internal object DocEditTool {
    fun options(context: Context, scrubMentions: Boolean) =
        DocSaver.Options(::phoneUnicodeFont, PhoneTextShaper, CarriedFonts(context), RenderedBackground, scrubMentions)

    /** The notes a save leaves for the person (text that could not move, new pages, links dropped); empty when none. */
    fun notes(report: DocSaver.Report): List<String> = buildList {
        for (stop in report.stops.distinctBy { it.page to it.reason }) add(stopNote(stop))
        if (report.newPages.isNotEmpty()) add(AppStrings.get(R.string.doc_note_new_pages))
        if (report.linksDropped > 0 || report.annotationsDropped > 0) add(AppStrings.get(R.string.doc_note_links))
        for (p in report.scanTooLong.map { it.page }.distinct()) add(AppStrings.get(R.string.doc_scan_too_long, p + 1))
        for (p in report.scanFailed.map { it.page }.distinct()) add(AppStrings.get(R.string.doc_scan_failed, p + 1))
        for (p in report.imagesFailed.distinct()) add(AppStrings.get(R.string.doc_image_failed, p + 1))
        for (p in report.hiddenWordsLeft.distinct()) add(AppStrings.get(R.string.doc_image_hidden_left, p + 1))
    }

    fun stopNote(stop: DocSaver.FlowStop): String = AppStrings.get(stopRes(stop.reason), stop.page + 1)

    fun stopRes(reason: DocSaver.StopReason): Int = when (reason) {
        DocSaver.StopReason.FILLED_BOX -> R.string.doc_note_stop_box
        DocSaver.StopReason.FORM_FIELD -> R.string.doc_note_stop_form
        DocSaver.StopReason.SCANNED_TEXT -> R.string.doc_note_stop_scan
        DocSaver.StopReason.TABLE_OVERFLOW -> R.string.doc_note_stop_table
        DocSaver.StopReason.TABLE_SHAPE -> R.string.doc_note_stop_table_shape
        else -> R.string.doc_note_stop_drawing
    }

    /** Saves [model]'s changes on the PDF at [uri] into [out]; [onReport] gets what the save said. */
    suspend fun save(
        context: Context, uri: Uri, model: DocModel, original: DocModel, scrubMentions: Boolean, out: File,
        onReport: (DocSaver.Report) -> Unit = {}
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "pdfedit_in_${UUID.randomUUID()}.pdf")
        val parent = out.parentFile ?: context.cacheDir
        parent.mkdirs()
        val staging = File(parent, "${out.name}.tmp_${UUID.randomUUID()}")
        try {
            val report = DocSaver.saveTo(temp, model.withoutEmptyNewBlocks(original), staging, options(context, scrubMentions), original)
            onReport(report)
            ensureActive()
            if (!staging.renameTo(out)) staging.copyTo(out, overwrite = true)
            val warnings = notes(report).joinToString(" ")
            val pages = PDDocument.load(out).use { it.numberOfPages }
            PdfToolResult(
                outputFile = out, pageCount = pages, originalSizeBytes = temp.length(), outputSizeBytes = out.length(),
                message = warnings, warnings = warnings
            )
        } finally {
            staging.delete()
            temp.delete()
        }
    }

    /** A page as the save makes it, and how far down each block of it (by block id) and each picture that went with the text (by picture id) moved. */
    class Preview(
        val picture: android.graphics.Bitmap, val moved: Map<Int, Float>, val movedImages: Map<Int, Float> = emptyMap(),
        /** The pages inserted after it for text that no longer fits, in order, and where each block's column goes on to them. */
        val more: List<android.graphics.Bitmap> = emptyList(), val jumps: Map<Int, List<DocSaver.PageJump>> = emptyMap()
    )

    /** The most inserted pages drawn for one page of the editor: each is a picture as wide as the screen. */
    const val MOST_MORE = 12

    /**
     * A page of [file] with the model's changes drawn, for the screen: the page alone is copied out of the PDF, the
     * changed blocks are cut and laid out again by the same save, and it is rendered [widthPx] wide, with the pages the save
     * inserts after it for text that no longer fits. Null when anything fails; the screen then draws the blocks itself.
     */
    suspend fun previewPage(context: Context, file: File, page: Int, model: DocModel, original: DocModel, widthPx: Int): Preview? = withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching {
        val one = File(context.cacheDir, "pdfedit_doc/page_${page}_${UUID.randomUUID()}.pdf").also { it.parentFile?.mkdirs() }
        val out = File(one.parentFile, "out_${UUID.randomUUID()}.pdf")
        try {
            PDDocument.load(file).use { doc ->
                for (i in doc.numberOfPages - 1 downTo 0) if (i != page) doc.removePage(i)
                doc.save(one)
            }
            fun only(m: DocModel) = DocModel(m.pages.filter { it.index == page }.map { it.copy(index = 0) })
            val report = DocSaver.saveTo(one, only(model), out, options(context, true), only(original), DocSaver.bottomMargin(model))
            PdfPreviewSession.open(context, Uri.fromFile(out)).use { s ->
                s.render(0, widthPx)?.let { first ->
                    val more = (1..report.newPages.size.coerceAtMost(MOST_MORE)).mapNotNull { s.render(it, widthPx) }
                    Preview(first, report.moved[0].orEmpty(), report.movedImages[0].orEmpty(), more, report.jumps[0].orEmpty())
                }
            }
        } finally {
            one.delete(); out.delete()
        }
    }.getOrNull() }
}
