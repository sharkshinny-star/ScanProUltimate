package com.example.scanpro.imaging

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.UUID

/**
 * What the Share sheet does with a PDF before it is sent (E19, Delight 1): a copy with only some pages, a smaller copy,
 * or one picture per page. Each call uses an engine the Tools already have, so the result is the same as there.
 */
object ViewerShareEngine {
    /** Over this many bytes a file is too big for most chat apps (decimal megabytes, as Android shows sizes). */
    const val LARGE_BYTES = 16_000_000L

    /** What the size guard offers to make the file: "about 3 MB". */
    const val SMALL_TARGET = 3_000_000L

    fun isLarge(bytes: Long): Boolean = bytes > LARGE_BYTES

    /** 1-based pages for [text] such as "1-3, 5": sorted, without repeats, all inside [pageCount]. */
    fun pagesFromRanges(text: String, pageCount: Int): Result<List<Int>> =
        PageRanges.parse(text, pageCount).map { ranges -> ranges.flatMap { it.toList() }.distinct().sorted() }

    /** A PDF holding exactly [pages] (1-based), in page order. A one-page PDF cannot be cut; share it whole. */
    suspend fun selectedPages(context: Context, source: Uri, pages: Collection<Int>, name: String = "pages.pdf"): File {
        val out = PdfToolsEngine.outputLocation(context, name)
        PdfToolsEngine.extractPages(context, source, pages.distinct().sorted().map { it - 1 }, out)
        return out
    }

    /** A copy shrunk towards [targetBytes] with the Compress tool's engine; the original is untouched. */
    suspend fun smallerCopy(context: Context, source: Uri, name: String = "smaller.pdf", targetBytes: Long = SMALL_TARGET): CompressionResult =
        CompressPdfEngine.compressPdf(
            context, source, CompressionPreset.BALANCED, PdfToolsEngine.outputLocation(context, name),
            customTargetBytes = targetBytes
        )

    /** One JPEG per page (only [pages] when given, 1-based) with the PDF to images engine. */
    suspend fun asImages(context: Context, source: Uri, pages: List<Int>? = null): List<File> =
        PdfToolsEngine.pdfToImages(
            context, source, ImageExportFormat.JPEG,
            outputDir = File(context.cacheDir, "exports/share_images_${UUID.randomUUID()}"), pages = pages
        )
}
