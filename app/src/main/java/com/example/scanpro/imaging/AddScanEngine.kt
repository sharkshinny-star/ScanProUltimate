package com.example.scanpro.imaging

import android.content.Context
import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.userRequire
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Add scan to PDF: pages scanned with the camera go after the last page of an existing PDF. The pictures (already drawn
 * with the crop and filter chosen on the review screen) become pages the way Images to PDF makes them, then follow the
 * PDF's own pages. Always writes a new file; the PDF it reads is untouched.
 */
object AddScanEngine {
    suspend fun appendImages(
        context: Context,
        baseUri: Uri,
        images: List<Uri>,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        /**
         * The pages in the order to write them, with a turn each: an index below the PDF's own page count is one of its
         * pages, above that the scanned picture at (index - page count). Null: the PDF's pages, then the scan's.
         * A page left out of the list is left out of the PDF.
         */
        order: List<PageSpec>? = null
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        userRequire(images.isNotEmpty(), R.string.tools_err_no_images)
        outputFile.parentFile?.mkdirs()
        val scanFile = File(context.cacheDir, "add_scan_${UUID.randomUUID()}.pdf")
        val baseFile = PdfToolsEngine.copyUriToTemp(context, baseUri, "add_scan_base_${UUID.randomUUID()}.pdf")
        // Pages read from a source document are written from it when the result is saved, so both stay open until then.
        var base: PDDocument? = null
        var scan: PDDocument? = null
        val result = PDDocument()
        try {
            PdfToolsEngine.imagesToPdf(context, images, outputFile = scanFile, onProgress = onProgress)
            val opened = PdfToolsEngine.loadPdf(baseFile).also { base = it }
            val scanned = PdfToolsEngine.loadPdf(scanFile).also { scan = it }
            InsertPagesEngine.requireWithinLimit(opened.numberOfPages, scanned.numberOfPages)
            PdfStructureCarry.resolveNamedLinks(opened)
            // Only the scanned pages kept on the placement screen are counted: a removed one is not inserted.
            var added = 0
            with(PdfToolsEngine) {
                val all = opened.pages.toList() + scanned.pages.toList()
                for (spec in order ?: all.indices.map { PageSpec(it) }) {
                    currentCoroutineContext().ensureActive()
                    val page = all.getOrNull(spec.originalIndex) ?: continue
                    if (spec.rotationDegrees != 0) page.rotation = Math.floorMod(page.rotation + spec.rotationDegrees, 360)
                    result.addImportedPage(page)
                    if (spec.originalIndex >= opened.numberOfPages) added++
                }
            }
            userRequire(result.numberOfPages > 0, R.string.tools_err_no_pages)
            // Bookmarks and form fields of the PDF come along, as in Insert pages. Best effort.
            runCatching { PdfStructureCarry.appendOutline(result, opened) }
            PdfStructureCarry.appendLayers(result, opened)
            runCatching { PdfStructureCarry.appendForm(result, opened) }
            PdfStructureCarry.appendAttachments(result, opened)
            with(PdfToolsEngine) { result.dropLinksToMissingPages() }
            PdfStructureCarry.copyInformation(result, opened)
            result.save(outputFile)
            val total = result.numberOfPages
            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = total,
                originalSizeBytes = baseFile.length(),
                outputSizeBytes = outputFile.length(),
                message = AppStrings.plural(R.plurals.tools_result_inserted, added, added, total)
            )
        } catch (error: Throwable) {
            // Nothing half-written is left behind.
            outputFile.delete()
            throw error
        } finally {
            runCatching { result.close() }
            base?.let { runCatching { it.close() } }
            scan?.let { runCatching { it.close() } }
            baseFile.delete()
            scanFile.delete()
        }
    }
}
