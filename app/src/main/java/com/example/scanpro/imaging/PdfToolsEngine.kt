package com.example.scanpro.imaging

import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.text.takeWhole
import com.example.scanpro.core.text.userRequire
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.UserFacingPluralException
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.util.formatBytes
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanPage
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import com.example.scanpro.R
import com.example.scanpro.core.util.FileLimits
import android.os.Build
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSNull
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Collections
import java.util.IdentityHashMap
import java.util.zip.Deflater

private const val ERR_SPLIT_CANCELLED = "Split operation cancelled"

object PdfToolsEngine {

    /**
     * Tells whether a PDF needs a password to open (PASSWORD_REQUIRED), opens freely but has editing or
     * copying restrictions (RESTRICTED_ONLY), or has no protection at all (NONE).
     */
    suspend fun inspectProtection(context: Context, inputUri: Uri): PdfProtection = withContext(BackgroundWork.tools) {
        val tempFile = copyUriToTemp(context, inputUri, "inspect_${UUID.randomUUID()}.pdf")
        try {
            PdfSecurity.protection(tempFile)
        } finally {
            tempFile.delete()
        }
    }

    /**
     * Where tool results go: under cache/exports/, the only cache folder the FileProvider shares,
     * and which DocumentRepository clears of anything older than a day.
     */
    fun outputLocation(context: Context, name: String): File {
        val dir = File(context.cacheDir, "exports").also { it.mkdirs() }
        // A second run on the same file gets " (2)", not a silently replaced result.
        return uniqueFile(dir, name)
    }

    /** [name] in [dir], or "name (2).ext" and so on when a file of that name is already there. */
    fun uniqueFile(dir: File, name: String): File {
        val plain = File(dir, name)
        if (!plain.exists()) return plain
        val base = name.substringBeforeLast('.')
        val extension = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        var n = 2
        while (File(dir, "$base ($n)$extension").exists()) n++
        return File(dir, "$base ($n)$extension")
    }

    /**
     * True when [uri] can't be opened without its password. The system renderer answers in milliseconds for a file it
     * can open; anything else (a protected file, or a provider that gives no seekable file) is settled by PDFBox, whose
     * answer does not depend on the Android version. A file neither can read is left to the tool, which explains it.
     */
    suspend fun needsOpenPassword(context: Context, uri: Uri): Boolean = withContext(BackgroundWork.tools) {
        val opens = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { PdfRenderer(it).close(); true }
        }.getOrNull() == true
        !opens && runCatching { inspectProtection(context, uri) == PdfProtection.PASSWORD_REQUIRED }.getOrDefault(false)
    }

    /**
     * Writes [uri] without its protection to [destination], opened with [password]. False when the password is wrong;
     * nothing is left behind then.
     */
    suspend fun decryptCopy(context: Context, uri: Uri, password: String, destination: File): Boolean = withContext(BackgroundWork.tools) {
        val tempFile = copyUriToTemp(context, uri, "open_in_${UUID.randomUUID()}.pdf")
        try {
            PdfSecurity.unlock(tempFile, destination, password)
            true
        } catch (wrong: InvalidPasswordException) {
            destination.delete()
            false
        } catch (error: Throwable) {
            destination.delete()
            throw error
        } finally {
            tempFile.delete()
        }
    }

    /** The picked file's own name without its extension, safe for a file name, or [fallback]. */
    fun sourceBaseName(context: Context, uri: Uri, fallback: String = "PDF"): String {
        val shown = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
        val base = shown.orEmpty().substringAfterLast('/').substringBeforeLast('.').trim()
        return com.example.scanpro.core.util.fileSafeName(base.ifBlank { fallback })
    }

    /**
     * Merges [inputUris] in order. A file that needs a password to open is opened with its entry in [passwords]; when
     * it has none, or that one is wrong, the merge stops with [MergePasswordNeededException] so the user can be asked.
     * The merged PDF itself has no password. [options] can interleave the files' pages instead (front and back scans).
     */
    suspend fun mergePdfs(
        context: Context,
        inputUris: List<Uri>,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        passwords: Map<Uri, String> = emptyMap(),
        options: MergeOptions = MergeOptions()
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        userRequire(inputUris.size >= 2, R.string.tools_err_merge_two)
        outputFile.parentFile?.mkdirs()

        val mergedDoc = PDDocument()
        // Pages added from a source document still read from it when the merged file is saved, so the
        // sources (and the files behind them) must stay open until after the save. Closing each one as
        // soon as its pages were copied is what produced "COSStream has been closed".
        val sources = mutableListOf<PDDocument>()
        val tempFiles = mutableListOf<File>()
        var totalPagesMerged = 0
        var originalSizeSum = 0L

        try {
            inputUris.forEachIndexed { index, uri ->
                if (!coroutineContext.isActive) throw InterruptedException("Merge operation cancelled")
                onProgress(index + 1, inputUris.size, AppStrings.get(R.string.tools_progress_merging, index + 1, inputUris.size))

                val tempFile = copyUriToTemp(context, uri, "merge_in_${UUID.randomUUID()}.pdf")
                tempFiles += tempFile
                originalSizeSum += tempFile.length()
                val password = passwords[uri]
                val doc = try {
                    openPdf(tempFile, password.orEmpty())
                } catch (locked: InvalidPasswordException) {
                    throw MergePasswordNeededException(index, uri, wrongPassword = password != null, cause = locked)
                } catch (error: IllegalArgumentException) {
                    throw UserFacingException(R.string.tools_err_file_reason, index + 1, error.message.orEmpty(), cause = error)
                } catch (error: Exception) {
                    throw UserFacingException(R.string.tools_err_file_unreadable, index + 1, cause = error)
                }
                sources += doc
            }
            sources.forEach(PdfStructureCarry::resolveNamedLinks)
            // Every file is open before a page is added, so the files can also take turns (MergeOptions.interleave).
            for ((file, page) in MergeOptions.pageOrder(sources.map { it.numberOfPages }, options)) {
                mergedDoc.addImportedPage(sources[file].getPage(page))
                val imported = mergedDoc.getPage(mergedDoc.numberOfPages - 1)
                val turn = options.rotations[file]?.get(page) ?: 0
                if (turn % 360 != 0) imported.rotation = (((imported.rotation + turn) % 360) + 360) % 360
                totalPagesMerged++
            }
            // Each file's bookmarks and form come along (R94); best effort, a damaged outline never stops a merge. Pages
            // are matched by identity, so a bookmark still finds its page when the files' pages are interleaved.
            sources.forEach { doc ->
                runCatching { PdfStructureCarry.appendOutline(mergedDoc, doc) }
                PdfStructureCarry.appendLayers(mergedDoc, doc)
                runCatching { PdfStructureCarry.appendForm(mergedDoc, doc) }
                PdfStructureCarry.appendAttachments(mergedDoc, doc)
            }
            userRequire(totalPagesMerged > 0, R.string.tools_err_merge_no_pages)
            // Last, so the bookmarks and form fields just carried over move with their pages.
            val keptTheirSize = PdfPageFit.apply(mergedDoc, options.pageSize)
            // The first file names the merged document (#26).
            sources.firstOrNull()?.let { PdfStructureCarry.copyInformation(mergedDoc, it) }
            // Links and form fields on the kept pages must not carry the left-out pages into the file. After the forms
            // are added: the sweep reads whether the merged file has one.
            mergedDoc.dropLinksToMissingPages()

            onProgress(inputUris.size, inputUris.size, AppStrings.get(R.string.tools_progress_saving_merged))
            outputFile.deleteIfFails { mergedDoc.save(outputFile) }
            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = totalPagesMerged,
                originalSizeBytes = originalSizeSum,
                outputSizeBytes = outputFile.length(),
                message = AppStrings.plural(R.plurals.tools_result_merged, totalPagesMerged, inputUris.size, totalPagesMerged) +
                    if (keptTheirSize > 0) ". " + AppStrings.plural(R.plurals.merge_size_pages_left, keptTheirSize, keptTheirSize) else ""
            )
        } finally {
            runCatching { mergedDoc.close() }
            sources.forEach { runCatching { it.close() } }
            tempFiles.forEach { it.delete() }
        }
    }

    suspend fun splitPdf(
        context: Context,
        inputUri: Uri,
        mode: SplitMode,
        customRangesText: String = "",
        everyNPages: Int = 1,
        outputDir: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        /** The largest a part may be, for [SplitMode.BY_SIZE]. */
        maxPartBytes: Long = 0L
    ): List<File> = withContext(BackgroundWork.tools) {
        outputDir.mkdirs()
        val tempFile = copyUriToTemp(context, inputUri, "split_in_${UUID.randomUUID()}.pdf")
        val outputFiles = mutableListOf<File>()
        val base = sourceBaseName(context, inputUri)

        try {
            loadPdf(tempFile).use { doc ->
                val totalPages = doc.numberOfPages
                userRequire(totalPages > 0, R.string.tools_err_no_pages)
                userRequire(totalPages > 1, R.string.tools_split_single_page_desc)
                PdfStructureCarry.resolveNamedLinks(doc)

                when (mode) {
                    SplitMode.SINGLE_PAGES -> {
                        for (i in 0 until totalPages) {
                            if (!coroutineContext.isActive) throw InterruptedException(ERR_SPLIT_CANCELLED)
                            onProgress(i + 1, totalPages, AppStrings.get(R.string.tools_progress_splitting_page, i + 1, totalPages))
                            val outFile = File(outputDir, AppStrings.get(R.string.tools_split_name_page, base, (i + 1).toString().padStart(pageNumberWidth(totalPages), '0')) + ".pdf")
                            outputFiles.add(outFile) // listed before it is written, so a failed or cancelled run removes it
                            PDDocument().use { singleDoc ->
                                singleDoc.addImportedPage(doc.getPage(i))
                                // Bookmarks only: one form's fields are shared by every part, and each part's clean-up
                                // would trim them for the next.
                                runCatching { PdfStructureCarry.appendOutline(singleDoc, doc) }
                                PdfStructureCarry.carryUsedLayers(singleDoc, doc, panel = true)
                                singleDoc.dropLinksToMissingPages()
                                PdfStructureCarry.copyInformation(singleDoc, doc)
                                singleDoc.save(outFile)
                            }
                        }
                    }
                    SplitMode.EVERY_N_PAGES -> {
                        val chunkSize = everyNPages.coerceAtLeast(1)
                        var chunkIndex = 1
                        var pageIndex = 0
                        while (pageIndex < totalPages) {
                            if (!coroutineContext.isActive) throw InterruptedException(ERR_SPLIT_CANCELLED)
                            val end = (pageIndex + chunkSize).coerceAtMost(totalPages)
                            onProgress(chunkIndex, ((totalPages + chunkSize) - 1) / chunkSize, AppStrings.get(R.string.tools_progress_splitting_chunk, chunkIndex))
                            val outFile = File(outputDir, AppStrings.get(R.string.tools_split_name_part, base, chunkIndex, pageIndex + 1, end) + ".pdf")
                            outputFiles.add(outFile) // listed before it is written, so a failed or cancelled run removes it
                            PDDocument().use { chunkDoc ->
                                for (i in pageIndex until end) chunkDoc.addImportedPage(doc.getPage(i))
                                runCatching { PdfStructureCarry.appendOutline(chunkDoc, doc) }
                                PdfStructureCarry.carryUsedLayers(chunkDoc, doc, panel = true)
                                chunkDoc.dropLinksToMissingPages()
                                PdfStructureCarry.copyInformation(chunkDoc, doc)
                                chunkDoc.save(outFile)
                            }
                            chunkIndex++
                            pageIndex = end
                        }
                    }
                    SplitMode.BY_BOOKMARKS -> {
                        val parts = PdfSplitPlans.bookmarkParts(PdfBookmarkTools.read(doc).bookmarks, totalPages)
                        userRequire(parts.isNotEmpty(), R.string.tools_split_no_bookmarks)
                        val digits = parts.size.toString().length.coerceAtLeast(2)
                        parts.forEachIndexed { idx, part ->
                            if (!coroutineContext.isActive) throw InterruptedException("Split operation cancelled")
                            onProgress(idx + 1, parts.size, AppStrings.get(R.string.tools_progress_extracting_range, idx + 1, parts.size))
                            val title = part.title?.let { com.example.scanpro.core.util.fileSafeName(it).takeWhole(60).trim() }
                            val number = (idx + 1).toString().padStart(digits, '0')
                            val outFile = File(outputDir, if (title != null) "$base $number $title.pdf" else AppStrings.get(R.string.tools_split_name_chapter, base, number, part.pages.first, part.pages.last) + ".pdf")
                            outputFiles.add(outFile) // listed before it is written, so a failed or cancelled run removes it
                            writePart(doc, part.pages, outFile)
                        }
                    }
                    SplitMode.BY_SIZE -> {
                        userRequire(maxPartBytes > 0L, R.string.tools_split_enter_size)
                        val planned = PdfSplitPlans.planBySize(doc, maxPartBytes) { coroutineContext.isActive }
                        // The plan is an estimate: a part that still comes out too large is cut in two until it fits
                        // or holds a single page.
                        val pending = ArrayDeque(planned)
                        var written = 0
                        while (pending.isNotEmpty()) {
                            if (!coroutineContext.isActive) throw InterruptedException("Split operation cancelled")
                            val range = pending.removeFirst()
                            written++
                            onProgress(written, written + pending.size, AppStrings.get(R.string.tools_progress_splitting_chunk, written))
                            val outFile = File(outputDir, AppStrings.get(R.string.tools_split_name_part, base, written, range.first, range.last) + ".pdf")
                            outputFiles.add(outFile) // listed before it is written, so a failed or cancelled run removes it
                            writePart(doc, range, outFile)
                            if (outFile.length() > maxPartBytes && range.first < range.last) {
                                outFile.delete()
                                outputFiles.remove(outFile)
                                written--
                                val middle = (range.first + range.last) / 2
                                pending.addFirst((middle + 1)..range.last)
                                pending.addFirst(range.first..middle)
                            }
                        }
                    }
                    SplitMode.PAGE_RANGES -> {
                        val ranges = parsePageRanges(customRangesText, totalPages)
                        userRequire(ranges.isNotEmpty(), R.string.tools_err_no_ranges)
                        // Pages are shared with the source, and a part's link clean-up edits them in place (R104). A range
                        // that holds a page an earlier part already used is cut from a fresh load of the file instead.
                        val used = HashSet<Int>()
                        ranges.forEachIndexed { idx, range ->
                            if (!coroutineContext.isActive) throw InterruptedException(ERR_SPLIT_CANCELLED)
                            val overlaps = range.any { it in used }
                            used.addAll(range)
                            onProgress(idx + 1, ranges.size, AppStrings.get(R.string.tools_progress_extracting_range, idx + 1, ranges.size))
                            val outFile = File(outputDir, AppStrings.get(R.string.tools_split_name_range, base, idx + 1, range.first, range.last) + ".pdf")
                            outputFiles.add(outFile) // listed before it is written, so a failed or cancelled run removes it
                            val source = if (overlaps) loadPdf(tempFile) else doc
                            try {
                                if (overlaps) PdfStructureCarry.resolveNamedLinks(source)
                                PDDocument().use { rangeDoc ->
                                    for (pageNum in range) {
                                        if ((pageNum in 1..totalPages)) rangeDoc.addImportedPage(source.getPage(pageNum - 1))
                                    }
                                    runCatching { PdfStructureCarry.appendOutline(rangeDoc, source) }
                                    PdfStructureCarry.carryUsedLayers(rangeDoc, source, panel = true)
                                    rangeDoc.dropLinksToMissingPages()
                                    PdfStructureCarry.copyInformation(rangeDoc, source)
                                    rangeDoc.save(outFile)
                                }
                            } finally {
                                if (overlaps) runCatching { source.close() }
                            }
                        }
                    }
                }
            }
            return@withContext outputFiles
        } catch (error: Throwable) {
            // Failed or cancelled: no part of a half-finished split is left in the output folder.
            outputFiles.forEach { it.delete() }
            throw error
        } finally {
            tempFile.delete()
        }
    }

    /** Saves pages [pages] (from 1) of [doc] as [outFile], with the bookmarks that point into them. */
    private fun writePart(doc: PDDocument, pages: IntRange, outFile: File) {
        PDDocument().use { partDoc ->
            for (pageNum in pages) partDoc.addImportedPage(doc.getPage(pageNum - 1))
            runCatching { PdfStructureCarry.appendOutline(partDoc, doc) }
            PdfStructureCarry.carryUsedLayers(partDoc, doc, panel = true)
            partDoc.dropLinksToMissingPages()
            PdfStructureCarry.copyInformation(partDoc, doc)
            partDoc.save(outFile)
        }
    }

    /** G1: chosen pages that are not in the file are skipped; the result says how many. */
    private fun skippedNote(skipped: Int): String =
        if (skipped > 0) " " + AppStrings.plural(R.plurals.tools_result_pages_skipped, skipped, skipped) else ""

    suspend fun extractPages(
        context: Context,
        inputUri: Uri,
        selectedPageIndices: List<Int>,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        /** Quarter turns chosen on the Extract screen, by 0-based page index (A01: "Rotate all" turned only the thumbnails). */
        rotations: Map<Int, Int> = emptyMap()
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        userRequire(selectedPageIndices.isNotEmpty(), R.string.tools_err_extract_none)
        outputFile.parentFile?.mkdirs()
        val tempFile = copyUriToTemp(context, inputUri, "extract_in_${UUID.randomUUID()}.pdf")

        try {
            val originalSize = tempFile.length()
            var added = 0
            PDDocument().use { extractedDoc -> loadPdf(tempFile).use { doc ->
                userRequire(doc.numberOfPages > 1, R.string.tools_extract_single_page_desc)
                PdfStructureCarry.resolveNamedLinks(doc)
                selectedPageIndices.forEachIndexed { index, pageIdx ->
                    if (!coroutineContext.isActive) throw InterruptedException("Extract operation cancelled")
                    onProgress(index + 1, selectedPageIndices.size, AppStrings.get(R.string.tools_progress_extracting_page, index + 1, selectedPageIndices.size))
                    if (pageIdx in 0 until doc.numberOfPages) {
                        val page = doc.getPage(pageIdx)
                        val turn = rotations[pageIdx] ?: 0
                        if (turn != 0) page.rotation = Math.floorMod(page.rotation + turn, 360)
                        extractedDoc.addImportedPage(page)
                        added++
                    }
                }
                // Pages chosen from a different file (or one that changed) must not produce an empty PDF.
                userRequire(added > 0, R.string.tools_err_extract_none)
                runCatching { PdfStructureCarry.appendOutline(extractedDoc, doc) }
                runCatching { PdfStructureCarry.appendForm(extractedDoc, doc) }
                PdfStructureCarry.carryUsedLayers(extractedDoc, doc, panel = true) // after the form: a field can be in a layer too
                extractedDoc.dropLinksToMissingPages()
                PdfStructureCarry.copyInformation(extractedDoc, doc)
                outputFile.deleteIfFails { extractedDoc.save(outputFile) }
            } }
            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = added,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = AppStrings.plural(R.plurals.tools_result_extracted, added, added) + skippedNote(selectedPageIndices.size - added)
            )
        } finally {
            tempFile.delete()
        }
    }

    suspend fun rotatePages(
        context: Context,
        inputUri: Uri,
        rotationsMap: Map<Int, Int>,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        // PDF pages turn only in quarter turns; and a copy with nothing turned would be a duplicate, not a result.
        userRequire(rotationsMap.values.all { it % 90 == 0 }, R.string.tools_err_rotate_quarter_turns)
        userRequire(rotationsMap.values.any { Math.floorMod(it, 360) != 0 }, R.string.pages_org_turn_one)
        outputFile.parentFile?.mkdirs()
        val tempFile = copyUriToTemp(context, inputUri, "rotate_in_${UUID.randomUUID()}.pdf")

        try {
            val originalSize = tempFile.length()
            var totalPages = 0
            loadPdf(tempFile).use { doc ->
                totalPages = doc.numberOfPages
                for (i in 0 until totalPages) {
                    if (!coroutineContext.isActive) throw InterruptedException("Rotation operation cancelled")
                    onProgress(i + 1, totalPages, AppStrings.get(R.string.tools_progress_rotating, i + 1, totalPages))
                    val addDegrees = rotationsMap[i] ?: 0
                    if (addDegrees != 0) {
                        val page = doc.getPage(i)
                        page.rotation = Math.floorMod(page.rotation + addDegrees, 360)
                    }
                }
                outputFile.deleteIfFails { doc.save(outputFile) }
            }
            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = totalPages,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = AppStrings.get(R.string.tools_result_rotated)
            )
        } finally {
            tempFile.delete()
        }
    }

    suspend fun organizePages(
        context: Context,
        inputUri: Uri,
        pageSpecs: List<PageSpec>,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        userRequire(pageSpecs.isNotEmpty(), R.string.tools_err_keep_one_page)
        outputFile.parentFile?.mkdirs()
        val tempFile = copyUriToTemp(context, inputUri, "organize_in_${UUID.randomUUID()}.pdf")

        try {
            val originalSize = tempFile.length()
            var added = 0
            PDDocument().use { newDoc -> loadPdf(tempFile).use { doc ->
                userRequire(doc.numberOfPages > 1, R.string.tools_organize_single_page_desc)
                PdfStructureCarry.resolveNamedLinks(doc)
                pageSpecs.forEachIndexed { index, spec ->
                    if (!coroutineContext.isActive) throw InterruptedException("Organize operation cancelled")
                    onProgress(index + 1, pageSpecs.size, AppStrings.get(R.string.tools_progress_processing_page, index + 1, pageSpecs.size))
                    if (spec.originalIndex in 0 until doc.numberOfPages) {
                        val page = doc.getPage(spec.originalIndex)
                        if (spec.rotationDegrees != 0) {
                            page.rotation = Math.floorMod(page.rotation + spec.rotationDegrees, 360)
                        }
                        newDoc.addImportedPage(page)
                        added++
                    }
                }
                userRequire(added > 0, R.string.tools_err_keep_one_page)
                runCatching { PdfStructureCarry.appendOutline(newDoc, doc) }
                runCatching { PdfStructureCarry.appendForm(newDoc, doc) }
                PdfStructureCarry.carryUsedLayers(newDoc, doc, panel = true) // after the form: a field can be in a layer too
                PdfStructureCarry.appendAttachments(newDoc, doc)
                newDoc.dropLinksToMissingPages()
                PdfStructureCarry.copyInformation(newDoc, doc)
                outputFile.deleteIfFails { newDoc.save(outputFile) }
            } }
            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = added,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = AppStrings.plural(R.plurals.tools_result_organized, added, added) + skippedNote(pageSpecs.size - added)
            )
        } finally {
            tempFile.delete()
        }
    }

    suspend fun imagesToPdf(
        context: Context,
        imageUris: List<Uri>,
        pageSize: PdfPageSize = PdfPageSize.AUTO,
        quality: PdfQuality = PdfQuality.BALANCED,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        /** The white border around each picture, in points. */
        margin: Float = PdfExporter.MARGIN
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        userRequire(imageUris.isNotEmpty(), R.string.tools_err_no_images)
        outputFile.parentFile?.mkdirs()

        val tempDir = File(context.cacheDir, "img2pdf_${UUID.randomUUID()}").apply { mkdirs() }
        val pages = mutableListOf<ScanPage>()
        var originalSize = 0L

        try {
            imageUris.forEachIndexed { index, uri ->
                if (!coroutineContext.isActive) throw InterruptedException("Images to PDF operation cancelled")
                onProgress(index + 1, imageUris.size, AppStrings.get(R.string.tools_progress_loading_image, index + 1, imageUris.size))
                // If the URI is already a local file (e.g. from the ordering staging folder), use it directly
                // to avoid duplicating hundreds of megabytes of image bytes on disk.
                val localFile = if (uri.scheme == "file") uri.path?.let(::File)?.takeIf { it.exists() && it.isFile && isOrderStagingFile(it, context) } else null
                if (localFile == null) FileLimits.check(context, uri, MAX_TOOL_INPUT_BYTES)
                val imgFile = localFile ?: File(tempDir, "img_$index").also { target ->
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(target).buffered(COPY_BUFFER).use { output -> copyCapped(input, output, MAX_TOOL_INPUT_BYTES) }
                    } ?: userError(R.string.tools_err_image_unreadable, index + 1)
                }
                // Only the header is read here: a file that is not a picture is named before any page is drawn.
                ImageProcessor.imageAspect(imgFile.absolutePath) ?: userError(R.string.tools_err_image_undecodable, index + 1)
                originalSize += imgFile.length()

                pages.add(
                    ScanPage(
                        id = "img2pdf-$index",
                        documentId = "img2pdf",
                        position = index,
                        sourcePath = imgFile.absolutePath,
                        imagePath = imgFile.absolutePath
                    )
                )
            }

            val creating = AppStrings.get(R.string.tools_progress_creating_pdf)
            var current = 0
            PdfExporter.export(
                pages = pages,
                destination = outputFile,
                quality = quality,
                pageSize = pageSize,
                searchable = false,
                pageNumbers = false,
                // Only the header was checked above: a picture whose pixels can't be read is still named as a picture.
                decode = { path, max -> PdfExporter.decodePicture(path, max) ?: userError(R.string.tools_err_image_undecodable, current) },
                beforePage = { number, total ->
                    current = number
                    // Decoding is the slow part, so Cancel is honoured between pages here too.
                    if (!coroutineContext.isActive) throw InterruptedException("Images to PDF operation cancelled")
                    onProgress(number, total, creating)
                },
                margin = margin
            )

            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = imageUris.size,
                // What the user picked, not a copy made along the way.
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = AppStrings.plural(R.plurals.tools_result_images_to_pdf, imageUris.size, imageUris.size)
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    suspend fun pdfToImages(
        context: Context,
        inputUri: Uri,
        format: ImageExportFormat = ImageExportFormat.JPEG,
        outputDir: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        /** 1-based pages to export; null for every page. */
        pages: List<Int>? = null,
        /** Render scale over the PDF's 72 dpi: 2 is about 150 dpi, 2.5 is sharp on screen, 4 is print quality. */
        scale: Float = 2.5f
    ): List<File> = withContext(BackgroundWork.tools) {
        outputDir.mkdirs()
        val tempFile = copyUriToTemp(context, inputUri, "pdf2img_in_${UUID.randomUUID()}.pdf")
        val imageFiles = mutableListOf<File>()
        val base = sourceBaseName(context, inputUri)
        // Pages of one PDF are mostly the same size: one bitmap is drawn over again instead of a new one per page.
        var bitmap: Bitmap? = null
        var flatCopy: File? = null

        try {
            // Android's own renderer goes first: it draws files PDFBox cannot parse at all (Repair's last resort depends
            // on that). PDFBox is asked only when the renderer refuses, to tell a password from a broken file; asking it
            // first meant parsing every PDF twice.
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            try {
                pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = openRenderer(pfd, tempFile)
                // Only once the renderer has accepted the file: form values and annotations, which it does not draw,
                // are drawn into a copy, and the pictures come from that copy.
                flatCopy = renderableCopy(tempFile)?.also { copy ->
                    renderer?.close(); renderer = null
                    pfd?.close(); pfd = null
                    pfd = ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY)
                    renderer = openRenderer(pfd!!, copy)
                }
                renderer!!.let { renderer ->
                        val totalPages = renderer.pageCount
                        val chosen = PdfToImagesMath.chosenPages(pages, totalPages)
                        userRequire(chosen.isNotEmpty(), R.string.tools_err_pages_missing)
                        chosen.forEachIndexed { step, pageNumber ->
                            val i = pageNumber - 1
                            if (!coroutineContext.isActive) throw InterruptedException("PDF to images operation cancelled")
                            onProgress(step + 1, chosen.size, AppStrings.get(R.string.tools_progress_exporting_page, pageNumber, format.extension.uppercase()))

                            renderer.openPage(i).use { page ->
                                // Capped so a poster-sized page can't run out of memory; the tool page shows the same sizes.
                                val (width, height) = PdfToImagesMath.pixelSize(page.width, page.height, scale)
                                val canvas = bitmap?.takeIf { it.width == width && it.height == height }
                                    ?: createBitmap(width, height).also { bitmap?.recycle(); bitmap = it }
                                // PdfRenderer draws onto what is there: transparent pixels turn black in a JPEG, and a
                                // reused bitmap still holds the previous page.
                                canvas.eraseColor(Color.WHITE)
                                page.render(canvas, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                                val imgFile = File(outputDir, PdfToImagesMath.fileName(base, i + 1, totalPages, format.extension))
                                imageFiles.add(imgFile) // listed before it is written, so a failed run removes it too
                                // compress() answers false instead of throwing for some failures: a cut-off picture is not a result.
                                val encoded = FileOutputStream(imgFile).buffered().use { out ->
                                    if (format == ImageExportFormat.JPEG) {
                                        canvas.compress(Bitmap.CompressFormat.JPEG, PdfToImagesMath.JPEG_QUALITY, out)
                                    } else if (format == ImageExportFormat.PNG) {
                                        canvas.compress(Bitmap.CompressFormat.PNG, 100, out)
                                    } else {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                            canvas.compress(Bitmap.CompressFormat.WEBP_LOSSY, PdfToImagesMath.WEBP_QUALITY, out)
                                        } else {
                                            @Suppress("DEPRECATION")
                                            canvas.compress(Bitmap.CompressFormat.WEBP, PdfToImagesMath.WEBP_QUALITY, out)
                                        }
                                    }
                                }
                                if (!encoded) throw IOException("Could not write page ${i + 1}")
                            }
                        }
                }
            } catch (securityEx: SecurityException) {
                userError(R.string.tools_err_password_protected, cause = securityEx)
            } finally {
                runCatching { renderer?.close() }
                runCatching { pfd?.close() }
            }
            return@withContext imageFiles
        } catch (error: Throwable) {
            imageFiles.forEach { it.delete() }
            throw error
        } finally {
            bitmap?.recycle()
            tempFile.delete()
            flatCopy?.delete()
        }
    }

    suspend fun protectPdf(
        context: Context,
        inputUri: Uri,
        password: String,
        outputFile: File
    ): PdfToolResult = protectPdf(context, inputUri, ProtectRequest(openPassword = password), outputFile)

    /** T8: Protect with a password to open, restrictions (an owner password), or both; see [PdfSecurity.protect]. */
    suspend fun protectPdf(
        context: Context,
        inputUri: Uri,
        request: ProtectRequest,
        outputFile: File
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val tempFile = copyUriToTemp(context, inputUri, "protect_in_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = tempFile.length()
            if (PdfSecurity.protection(tempFile) == PdfProtection.PASSWORD_REQUIRED) {
                userError(R.string.tools_err_already_protected)
            }
            // The page count comes back from the write itself: reopening and parsing the finished file just to count
            // its pages used to cost a second full read of a large PDF (F172).
            val pageCount = outputFile.deleteIfFails { PdfSecurity.protect(tempFile, outputFile, request) }
            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = pageCount,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = AppStrings.get(R.string.tools_result_protected)
            )
        } finally {
            tempFile.delete()
        }
    }

    /** Unlock: a PDF with limits needs its permissions password, else [PermissionsPasswordNeededException]. */
    suspend fun unlockPdf(
        context: Context,
        inputUri: Uri,
        password: String,
        outputFile: File
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        val tempFile = copyUriToTemp(context, inputUri, "unlock_in_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = tempFile.length()
            val before = PdfSecurity.protection(tempFile)
            val pageCount = outputFile.deleteIfFails { PdfSecurity.unlock(tempFile, outputFile, password, removesLimits = true) }
            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = pageCount,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputFile.length(),
                message = if (before == PdfProtection.PASSWORD_REQUIRED) AppStrings.get(R.string.tools_result_password_removed)
                else AppStrings.get(R.string.tools_result_restrictions_removed)
            )
        } finally {
            tempFile.delete()
        }
    }

    /**
     * Adds a page taken from another document. Resources, page size, crop box and rotation may be
     * inherited from the source's page tree, which does not travel with the page, so they are copied
     * onto the page itself first. Without this such pages come out blank or the wrong size.
     */
    internal fun PDDocument.addImportedPage(page: PDPage) {
        page.resources = prunedResources(page) ?: page.resources
        page.mediaBox = page.mediaBox
        page.cropBox = page.cropBox
        page.rotation = page.rotation
        addPage(page)
    }

    /**
     * The resources of [page], cut down to the pictures and forms the page draws (#29). Some producers keep one /Resources
     * on the /Pages root, others (FPDF, TCPDF, mPDF) point every page at one shared list: copied whole, either carried the
     * pictures of pages that were left out into the file. A copy, so the shared list stays whole for the pages after this
     * one. Null (nothing changes, the list is used as it is) when there is no picture, the drawing instructions cannot be
     * read, or something the page draws could rely on the full list: a form without resources of its own, or a Type 3
     * font without them.
     */
    private fun prunedResources(page: PDPage): PDResources? = try {
        val resources = page.resources
        val xobjects = resources?.cosObject?.getDictionaryObject(COSName.XOBJECT) as? COSDictionary
        if (resources == null || xobjects == null || xobjects.size() == 0) null
        else if (relies(resources, xobjects, PdfRedactTools.usedXObjects(page))) null
        else PdfRedactTools.cleanResources(resources, page, Collections.newSetFromMap(IdentityHashMap()))
    } catch (_: Exception) {
        null
    }

    private fun relies(resources: PDResources, xobjects: COSDictionary, used: Set<String>): Boolean {
        val fonts = resources.cosObject.getDictionaryObject(COSName.FONT) as? COSDictionary
        if (fonts != null) {
            for (name in fonts.keySet()) {
                val font = fonts.getDictionaryObject(name) as? COSDictionary ?: continue
                if (font.getCOSName(COSName.SUBTYPE)?.name == "Type3" && !font.containsKey(COSName.RESOURCES)) return true
            }
        }
        val seen = Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>())
        return used.any { name -> formRelies(xobjects.getDictionaryObject(COSName.getPDFName(name)) as? COSStream, seen) }
    }

    /**
     * Whether [form], or a form drawn inside it at any depth, has no resources of its own and so takes its parent's:
     * pruning would then drop what it draws (review batch 3, m5). Anything unexpected counts as relying, so nothing is pruned.
     */
    private fun formRelies(form: COSStream?, seen: MutableSet<COSBase>, depth: Int = 0): Boolean {
        if (form == null || form.getCOSName(COSName.SUBTYPE) != COSName.FORM) return false
        if (!seen.add(form)) return false
        if (depth > 16) return true
        val own = form.getDictionaryObject(COSName.RESOURCES) as? COSDictionary ?: return true
        val inner = own.getDictionaryObject(COSName.XOBJECT) as? COSDictionary ?: return false
        return inner.keySet().any { key -> formRelies(inner.getDictionaryObject(key) as? COSStream, seen, depth + 1) }
    }

    /**
     * Pages are added to a new document as they are, links and all. A link (or a form widget's /P) on a kept page that
     * points at a page left out pulled that page, and through its /Parent the whole source page tree, into the output:
     * a one-page Split or Extract came out nearly as large as the original. Such references are cut, as PDFBox's own
     * Splitter does; links between pages that are both kept still work.
     */
    internal fun PDDocument.dropLinksToMissingPages() {
        val kept = Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>())
        pages.forEach { kept.add(it.cosObject) }
        pages.forEach { page ->
            val annotations = runCatching { page.annotations }.getOrNull() ?: return@forEach
            annotations.forEach { annotation ->
                if (annotation is PDAnnotationLink) {
                    val destination = runCatching { annotation.destination }.getOrNull()
                        ?: (runCatching { annotation.action }.getOrNull() as? PDActionGoTo)
                            ?.let { runCatching { it.destination }.getOrNull() }
                    if (destination is PDPageDestination) {
                        val target = destination.cosObject.getObject(0)
                        if (target is COSDictionary && target !in kept) destination.setPage(null)
                    }
                }
                val owner = annotation.cosObject.getDictionaryObject(COSName.P)
                if (owner != null && owner !in kept) annotation.cosObject.removeItem(COSName.P)
            }
        }
        sweepForeignPages(kept)
    }

    /**
     * Cuts every other way a left-out page stays reachable (F290). A form widget's /Parent field lists the widgets on
     * every other page, each with its /P page and that page's /Parent tree, so a one-page Split of a form came out with
     * every page in it; bookmarks, named destinations and /OpenAction kept removed pages in a Remove pages result.
     * Walking everything reachable from the trailer: a page not in [kept] is cut (a destination's page slot is set to
     * null, as above), an annotation that belongs to such a page is dropped, and a widget's field is cut when the
     * output has no form (a new document from Split, Extract or Organise) so its appearance is what shows.
     */
    private fun PDDocument.sweepForeignPages(kept: Set<COSBase>) {
        val n = COSName.P
        val noForm = documentCatalog.cosObject.getDictionaryObject(COSName.ACRO_FORM) == null
        fun deref(v: COSBase?) = if (v is COSObject) v.getObject() else v
        fun foreignPage(v: COSBase?) =
            v is COSDictionary && v.getCOSName(COSName.TYPE) == COSName.PAGE && v !in kept
        fun foreign(v: COSBase?) =
            foreignPage(v) || (v is COSDictionary && v.containsKey(COSName.SUBTYPE) && foreignPage(deref(v.getItem(n))))
        val seen = Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>())
        val stack = ArrayDeque<COSBase>()
        stack.addLast(document.trailer)
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            if (!seen.add(node)) continue
            when (node) {
                is COSDictionary -> {
                    val widget = node.getCOSName(COSName.SUBTYPE)?.name == "Widget"
                    for (key in ArrayList(node.keySet())) {
                        val value = deref(node.getItem(key)) ?: continue
                        when {
                            foreign(value) -> node.removeItem(key)
                            widget && noForm && key == COSName.PARENT -> node.removeItem(key)
                            value is COSDictionary || value is COSArray -> stack.addLast(value)
                        }
                    }
                }
                is COSArray -> for (k in node.size() - 1 downTo 0) {
                    val value = deref(node.get(k)) ?: continue
                    when {
                        // A destination is [page /XYZ ...]: its page slot is emptied, not removed, so it stays well formed.
                        foreignPage(value) && k == 0 -> node.set(0, COSNull.NULL)
                        foreign(value) -> node.remove(k)
                        value is COSDictionary || value is COSArray -> stack.addLast(value)
                    }
                }
                else -> Unit
            }
        }
    }

    /** One file is returned as it is; several are bundled into a single zip so they can be shared together. */
    /**
     * Moves each of [files] (made in a scratch folder that is about to be removed) into the outputs folder, keeping its name and
     * never replacing a file already there; the files of a "separate PDF files" result.
     */
    suspend fun moveOutputs(
        context: Context,
        files: List<File>,
        freeName: (File, String) -> File,
    ): List<File> = withContext(BackgroundWork.tools) {
        files.map { file ->
            currentCoroutineContext().ensureActive()
            val exportsDir = outputLocation(context, file.name).parentFile
            if (exportsDir == null || file.parentFile == exportsDir) return@map file
            val target = freeName(exportsDir, file.name)
            if (!file.renameTo(target)) {
                file.copyTo(target, overwrite = true)
                file.delete()
            }
            target
        }
    }

    suspend fun bundleOutputs(context: Context, files: List<File>, name: String): File = withContext(BackgroundWork.tools) {
        if (files.size == 1) {
            val single = files.first()
            val exportsDir = outputLocation(context, single.name).parentFile
            if (exportsDir != null && single.parentFile != exportsDir) {
                val moved = outputLocation(context, single.name)
                if (single.renameTo(moved)) {
                    single.parentFile?.delete()
                    return@withContext moved
                }
                single.copyTo(moved, overwrite = true)
                single.delete()
                single.parentFile?.delete()
                return@withContext moved
            }
            return@withContext single
        }
        val zip = outputLocation(context, "$name.zip")
        // Cancelled or failed while zipping: no half-written zip is left in the output folder (F290).
        zip.deleteIfFails { ZipOutputStream(FileOutputStream(zip).buffered()).use { out ->
            // JPEG, PNG, WebP and PDF are compressed already: deflating them again cost time at the very end of a
            // long run (the progress sat at 100%) and saved almost nothing.
            out.setLevel(Deflater.NO_COMPRESSION)
            files.forEach { file ->
                currentCoroutineContext().ensureActive()
                out.putNextEntry(ZipEntry(file.name))
                file.inputStream().buffered(COPY_BUFFER).use { it.copyTo(out, COPY_BUFFER) }
                out.closeEntry()
            }
        } }
        // The zip is the result; keeping the loose pages beside it would use the space twice.
        files.forEach { it.delete() }
        files.firstOrNull()?.parentFile?.takeIf { it != zip.parentFile }?.delete()
        zip
    }

    /** Opens a PDF, turning "wrong password" on a protected file into a message that says what to do. */
    internal fun loadPdf(file: File): PDDocument = try {
        openPdf(file)
    } catch (error: InvalidPasswordException) {
        throw UserFacingException(R.string.tools_err_password_protected, cause = error)
    }

    /**
     * Whether [doc] has form fields or visible annotations that Android's renderer would leave out of a page drawn as a
     * picture (links and popups draw nothing of their own). Unreadable structures count as nothing to draw.
     */
    internal fun needsFlatten(doc: PDDocument): Boolean = runCatching {
        val form = doc.documentCatalog.acroForm
        if (form != null && form.fieldTree.any { it.widgets.isNotEmpty() }) return@runCatching true
        doc.pages.any { shownAnnotations(it).isNotEmpty() }
    }.getOrDefault(false)

    /** The annotations a reader sees on [page] that Android's renderer leaves out: stamps, comments, form fields (not links or pop-ups). */
    internal fun shownAnnotations(page: PDPage): List<PDAnnotation> = runCatching { page.annotations }.getOrNull().orEmpty().filter {
        it !is PDAnnotationLink && it !is PDAnnotationPopup && !it.isHidden && !it.isNoView
    }

    /**
     * A copy of [source] with its form values and visible annotations drawn into the pages (the Flatten tool's own
     * rules), for tools that turn pages into pictures with Android's renderer, which draws no annotations. Null when
     * there is nothing to draw in or PDFBox cannot read or flatten the file: the caller then draws [source] as before.
     * The caller deletes the copy.
     */
    internal fun renderableCopy(source: File): File? {
        val out = File(source.parentFile, source.nameWithoutExtension + "_flat_${UUID.randomUUID()}.pdf")
        return try {
            val made = loadPdf(source).use { doc ->
                if (!needsFlatten(doc)) return@use false
                PdfCleanupTools.flattenDocument(doc)
                doc.save(out)
                true
            }
            if (made) out else null
        } catch (error: Exception) {
            out.delete()
            null
        } catch (error: OutOfMemoryError) {
            // A huge damaged file: fall back to the original, which the renderer alone handled before the flatten step.
            out.delete()
            null
        }
    }

    /**
     * Applies a text watermark across selected pages of a PDF document with custom angle, colour, opacity and size.
     */
    suspend fun watermarkPdf(
        context: Context,
        inputUri: Uri,
        config: WatermarkConfig,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        password: String = ""
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        userRequire(config.text.isNotBlank(), R.string.tools_err_watermark)
        outputFile.parentFile?.mkdirs()
        val tempFile = copyUriToTemp(context, inputUri, "wm_in_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = tempFile.length()
            // use {}: a failure part-way (cancel, a glyph the font lacks) must still close the document.
            val (totalPages, watermarkedCount) = openPdf(tempFile, password).use { doc ->
                val totalPages = doc.numberOfPages
                userRequire(totalPages > 0, R.string.tools_err_no_pages)

                val targetRanges = if (config.pageRange.isBlank()) listOf(1..totalPages)
                else parsePageRanges(config.pageRange, totalPages)
                val targetPages = targetRanges.flatMap { it.toList() }.map { it - 1 }.toSet()

                val font = PDType1Font.HELVETICA_BOLD
                // The size chosen for A4; each page gets it grown or shrunk to its own size (B08).
                val baseSize = config.fontSizePt.coerceIn(12f, 120f)
                // Helvetica writes Latin text only; anything else (an Indian script, emoji) is drawn as a picture (F139),
                // made once per size used, so a large page gets a sharp picture rather than a stretched one.
                val picturesNeeded = !PdfTextImage.canEncode(font, config.text)
                val pictures = HashMap<Int, PdfTextImage.Stamp>()
                fun pictureAt(size: Float) = pictures.getOrPut(size.roundToInt().coerceAtLeast(1)) {
                    PdfTextImage.create(doc, config.text, size.roundToInt().coerceAtLeast(1).toFloat(), (config.colorRgb and 0xFFFFFF) or (0xFF shl 24))
                }
                val widthPerPoint = if (picturesNeeded) pictureAt(baseSize).width / baseSize.roundToInt().coerceAtLeast(1)
                else font.getStringWidth(config.text) / 1000f
                val alpha = (config.opacityPercent.coerceIn(5, 100) / 100f)
                val r = Color.red(config.colorRgb) / 255f
                val g = Color.green(config.colorRgb) / 255f
                val b = Color.blue(config.colorRgb) / 255f

                val gState = PDExtendedGraphicsState().apply {
                    nonStrokingAlphaConstant = alpha
                }

                var watermarkedCount = 0
                val label = AppStrings.get(R.string.tools_progress_watermarking)
                for (i in 0 until totalPages) {
                    if (!coroutineContext.isActive) throw InterruptedException("Watermark cancelled")
                    onProgress(i + 1, totalPages, label)

                    if (i in targetPages) {
                        val page = doc.getPage(i)
                        // The earlier labelled watermark on this page goes first when the user chose to replace it.
                        if (config.replaceExisting) PdfStampTools.removeLabelledWatermarks(doc, page)
                        val rotation = page.rotation
                        // The visible box (crop box) is what the reader sees; it need not start at 0,0 on scanned PDFs.
                        val visible = page.cropBox
                        val (seenW, seenH) = WatermarkGeometry.seenSize(visible.width, visible.height, rotation)
                        // Grown with the page, and a single mark kept on it; a tiled mark runs over the edges by design.
                        val grown = PageTextSize.scaled(baseSize, seenW, seenH)
                        val fontSize = if (config.tiled) grown else PageTextSize.fitted(grown, widthPerPoint, config.effectiveAngle, seenW, seenH)
                        val pictureStamp = if (picturesNeeded) pictureAt(fontSize) else null
                        val textWidth = pictureStamp?.width ?: (widthPerPoint * fontSize)
                        val stamps = WatermarkGeometry.stamps(config, textWidth, fontSize, visible.width, visible.height, rotation)
                        PdfStampTools.markStream(doc, page, config.behind).use { cs ->
                            // Labelled as a watermark (F295), so Remove watermark can take it out exactly later.
                            with(PdfStampTools) { cs.beginStamp(watermark = true) }
                            cs.saveGraphicsState()
                            cs.setGraphicsStateParameters(gState)
                            cs.setNonStrokingColor(r, g, b)
                            stamps.forEach { stamp ->
                                if (pictureStamp != null) {
                                    // Opacity comes from the graphics state, which applies to pictures as it does to text.
                                    cs.drawImage(
                                        pictureStamp.image,
                                        PdfTextImage.placement(pictureStamp, visible.lowerLeftX + stamp.x, visible.lowerLeftY + stamp.y, stamp.angleRad)
                                    )
                                    return@forEach
                                }
                                val cos = Math.cos(stamp.angleRad).toFloat()
                                val sin = Math.sin(stamp.angleRad).toFloat()
                                // Half the cap height of Helvetica, so the text is centred on the point rather than sitting on it.
                                val halfCap = fontSize * 0.36f
                                val tx = visible.lowerLeftX + stamp.x - (textWidth / 2f * cos) + (halfCap * sin)
                                val ty = visible.lowerLeftY + stamp.y - (textWidth / 2f * sin) - (halfCap * cos)
                                cs.beginText()
                                cs.setFont(font, fontSize)
                                cs.setTextMatrix(Matrix(cos, sin, -sin, cos, tx, ty))
                                cs.showText(config.text)
                                cs.endText()
                            }
                            cs.restoreGraphicsState()
                            cs.endMarkedContent()
                        }
                        watermarkedCount++
                    }
                }

                outputFile.deleteIfFails { doc.save(outputFile) }
                totalPages to watermarkedCount
            }

            val outputSize = outputFile.length()
            val msg = AppStrings.plural(R.plurals.tools_watermark_success, watermarkedCount, watermarkedCount)
            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = totalPages,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputSize,
                message = msg
            )
        } finally {
            tempFile.delete()
        }
    }

    /** Smallest and largest page-number size offered (points, on an A4 page). */
    const val MIN_PAGE_NUMBER_PT = 6f
    const val MAX_PAGE_NUMBER_PT = 36f
    /** The underline sits this far below the baseline and is this thick, as fractions of the font size. */
    internal const val UNDERLINE_DROP = 0.14f
    internal const val UNDERLINE_THICKNESS = 0.06f

    /**
     * The font page numbers are written in (F242): a standard PDF font for Sans (Helvetica), Serif (Times) and Mono
     * (Courier), or one the app carries, embedded (only the letters used). Helvetica if a carried font cannot be read.
     */
    private fun pageNumberFont(context: Context, doc: PDDocument, config: PageNumbersConfig): PDFont {
        val b = config.bold
        val i = config.italic
        fun standard(regular: PDType1Font, bold: PDType1Font, italic: PDType1Font, boldItalic: PDType1Font) =
            if (b && i) boldItalic else if (b) bold else if (i) italic else regular
        val helvetica = standard(PDType1Font.HELVETICA, PDType1Font.HELVETICA_BOLD, PDType1Font.HELVETICA_OBLIQUE, PDType1Font.HELVETICA_BOLD_OBLIQUE)
        return when (config.font) {
            PageNumberFont.SERIF -> standard(PDType1Font.TIMES_ROMAN, PDType1Font.TIMES_BOLD, PDType1Font.TIMES_ITALIC, PDType1Font.TIMES_BOLD_ITALIC)
            PageNumberFont.MONO -> standard(PDType1Font.COURIER, PDType1Font.COURIER_BOLD, PDType1Font.COURIER_OBLIQUE, PDType1Font.COURIER_BOLD_OBLIQUE)
            PageNumberFont.SANS -> helvetica
            else -> runCatching { CarriedFonts(context).load(doc, config.font.editorFamily, b, i) }.getOrNull() ?: helvetica
        }
    }

    private fun pageNumberSize(config: PageNumbersConfig) = config.fontSizePt.coerceIn(MIN_PAGE_NUMBER_PT, MAX_PAGE_NUMBER_PT)
    private fun pageNumberMargin(config: PageNumbersConfig) = config.marginPt.coerceIn(12f, 100f)

    /** What [preparePageNumberRoom] works out: the plan for the document and, per numbered page, how much larger than on A4 its number is. */
    private class PageNumberRoom(val plan: RoomPlan, val grows: Map<Int, Float>)

    /**
     * Takes out the numbers already on the pages when they are to be replaced (F295), so they do not count as text in
     * the way, then finds out whether the text left collides with the new numbers and what [PdfMakeRoom] would do about it.
     * Nothing is moved here.
     */
    private suspend fun preparePageNumberRoom(doc: PDDocument, config: PageNumbersConfig): PageNumberRoom {
        val job = currentCoroutineContext()
        if (config.replaceExisting) {
            PdfStampTools.scanPageNumbers(doc, isActive = { job.isActive })?.let { PdfStampTools.removePageNumbers(doc, it) }
        }
        val atTop = config.position.name.startsWith("TOP")
        val grows = HashMap<Int, Float>()
        val inputs = ArrayList<PageRoomInput>()
        for (i in 0 until doc.numberOfPages) {
            if (!job.isActive) throw InterruptedException("Page numbers cancelled")
            if (config.skipFirstPage && i == 0) continue
            val page = doc.getPage(i)
            val (w, h) = WatermarkGeometry.seenSize(page.cropBox.width, page.cropBox.height, page.rotation)
            val grow = PageNumberGeometry.sizeScale(w, h)
            grows[i] = grow
            if (config.roomMode == RoomMode.OVERLAY) continue
            val zone = PdfMakeRoom.zone(pageNumberMargin(config) * grow, pageNumberSize(config) * grow)
            inputs.add(PageRoomInput(h, PdfMakeRoom.textBoxes(doc, i), if (atTop) zone else null, if (atTop) null else zone))
        }
        return PageNumberRoom(PdfMakeRoom.plan(config.roomMode, inputs), grows)
    }

    /** What [addPageNumbers] would do to the pages of the PDF at [inputUri] to make room (read only), for the screen's notice. Null if it cannot be read. */
    suspend fun planPageNumberRoom(context: Context, inputUri: Uri, config: PageNumbersConfig, password: String = ""): RoomPlan? = withContext(BackgroundWork.tools) {
        if (config.roomMode == RoomMode.OVERLAY) return@withContext RoomPlan()
        var temp: File? = null
        try {
            temp = copyUriToTemp(context, inputUri, "num_plan_${UUID.randomUUID()}.pdf")
            openPdf(temp, password).use { doc -> preparePageNumberRoom(doc, config).plan }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        } finally {
            temp?.delete()
        }
    }

    /**
     * Adds page numbers to pages of a PDF document with position and formatting controls.
     */
    suspend fun addPageNumbers(
        context: Context,
        inputUri: Uri,
        config: PageNumbersConfig,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        password: String = ""
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        outputFile.parentFile?.mkdirs()
        val tempFile = copyUriToTemp(context, inputUri, "num_in_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = tempFile.length()
            var roomUsed = RoomPlan()
            val (totalPages, numberedCount) = openPdf(tempFile, password).use { doc ->
                val totalPages = doc.numberOfPages
                userRequire(totalPages > 0, R.string.tools_err_no_pages)

                val font = pageNumberFont(context, doc, config)
                val baseFontSize = pageNumberSize(config)
                val red = ((config.colourArgb shr 16) and 0xFF) / 255f
                val green = ((config.colourArgb shr 8) and 0xFF) / 255f
                val blue = (config.colourArgb and 0xFF) / 255f
                val baseMargin = pageNumberMargin(config)

                // Text already where the numbers go is moved out of the way first ("make room"), the same for every page.
                val room = preparePageNumberRoom(doc, config)
                val grows = room.grows
                val roomPlan = room.plan
                roomUsed = roomPlan
                if (roomPlan.any) for (i in grows.keys) PdfMakeRoom.apply(doc, doc.getPage(i), roomPlan)

                var numberedCount = 0
                val label = AppStrings.get(R.string.tools_progress_page_numbers)

                for (i in 0 until totalPages) {
                    if (!coroutineContext.isActive) throw InterruptedException("Page numbers cancelled")
                    onProgress(i + 1, totalPages, label)

                    if (config.skipFirstPage && i == 0) continue

                    val page = doc.getPage(i)
                    // The visible box: it need not start at 0,0 and can be smaller than the media box on cropped PDFs.
                    val box = page.cropBox

                    val (pageNum, shownTotal) = PageNumberGeometry.numberFor(i, totalPages, config.skipFirstPage, config.countCover)
                    val text = config.bates?.label(numberedCount) ?: PageNumberGeometry.text(config.format, pageNum, shownTotal, config.pageOf)

                    // Sized to the page as seen (F210), and never wider than the page between its margins.
                    val (seenW, _) = WatermarkGeometry.seenSize(box.width, box.height, page.rotation)
                    // From the page as it was, before a strip was added to it.
                    val grow = grows.getValue(i)
                    val margin = baseMargin * grow
                    // A number the PDF font cannot write (the Hindi or Tamil words of "Page N of M") is drawn as a picture.
                    val asPicture = !PdfTextImage.canEncode(font, text)
                    val widthPerPoint = if (asPicture) {
                        (PdfTextImage.widthPt(text, 10f, config.bold) - 2f) / 10f
                    } else font.getStringWidth(text) / 1000f
                    val fontSize = PageNumberGeometry.fittedFontSize(baseFontSize * grow, widthPerPoint, margin, seenW)
                    val textWidth = widthPerPoint * fontSize

                    // Placed on the page as seen, so a page turned with /Rotate gets an upright number on the edge the reader sees.
                    val spot = PageNumberGeometry.place(config.position, textWidth, fontSize, margin, box.width, box.height, page.rotation)
                    val cos = Math.cos(spot.angleRad).toFloat()
                    val sin = Math.sin(spot.angleRad).toFloat()

                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        // Labelled as a page number (F295), so a later run can find and replace it exactly.
                        with(PdfStampTools) { cs.beginStamp(watermark = false) }
                        // Drawn in a frame turned and moved to the number's spot, so the underline turns with it.
                        cs.saveGraphicsState()
                        cs.transform(Matrix(cos, sin, -sin, cos, box.lowerLeftX + spot.x, box.lowerLeftY + spot.y))
                        cs.setNonStrokingColor(red, green, blue)
                        if (asPicture) {
                            val stamp = PdfTextImage.create(doc, text, fontSize, config.colourArgb or 0xFF000000.toInt(), config.bold)
                            cs.drawImage(stamp.image, -stamp.padPt, -stamp.baselinePt, stamp.width, stamp.height)
                        } else {
                            cs.beginText()
                            cs.setFont(font, fontSize)
                            cs.newLineAtOffset(0f, 0f)
                            cs.showText(text)
                            cs.endText()
                        }
                        if (config.underline) {
                            val y = -fontSize * UNDERLINE_DROP
                            cs.setStrokingColor(red, green, blue)
                            cs.setLineWidth(fontSize * UNDERLINE_THICKNESS)
                            cs.moveTo(0f, y)
                            cs.lineTo(textWidth, y)
                            cs.stroke()
                        }
                        cs.restoreGraphicsState()
                        cs.endMarkedContent()
                    }
                    numberedCount++
                }

                outputFile.deleteIfFails { doc.save(outputFile) }
                totalPages to numberedCount
            }

            val outputSize = outputFile.length()
            val bates = config.bates
            val msg = if (bates != null && numberedCount > 0) AppStrings.get(R.string.pn_bates_success, bates.label(0), bates.label(numberedCount - 1))
            else AppStrings.plural(R.plurals.tools_page_numbers_success, numberedCount, numberedCount)
            val roomNote = if (roomUsed.shrinks) " " + AppStrings.get(R.string.tools_room_shrunk, ((1f - roomUsed.scale) * 100f).toInt().coerceAtLeast(1))
            else if (roomUsed.extends) " " + AppStrings.get(R.string.tools_room_extended, Math.ceil(roomUsed.extendPt.toDouble()).toInt()) else ""
            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = totalPages,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputSize,
                message = msg + roomNote
            )
        } finally {
            tempFile.delete()
        }
    }

    /**
     * Extracts all selectable text from a PDF document into a UTF-8 text file.
     */
    suspend fun extractText(
        context: Context,
        inputUri: Uri,
        outputFile: File,
        onProgress: (current: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
        password: String = ""
    ): PdfToolResult = withContext(BackgroundWork.tools) {
        outputFile.parentFile?.mkdirs()
        val tempFile = copyUriToTemp(context, inputUri, "txt_in_${UUID.randomUUID()}.pdf")
        try {
            val originalSize = tempFile.length()
            onProgress(1, 2, AppStrings.get(R.string.tools_progress_extracting_text))

            val (totalPages, text, wordCount) = openPdf(tempFile, password).use { doc ->
                val totalPages = doc.numberOfPages
                userRequire(totalPages > 0, R.string.tools_err_no_pages)

                val stripper = PDFTextStripper()
                val text = stripper.getText(doc).trim()
                val wordCount = if (text.isBlank()) 0 else text.split("\\s+".toRegex()).count { it.isNotBlank() }
                Triple(totalPages, text, wordCount)
            }
            outputFile.deleteIfFails { outputFile.writeText(text, Charsets.UTF_8) }
            val outputSize = outputFile.length()

            onProgress(2, 2, AppStrings.get(R.string.tools_progress_extracting_text))
            val msg = if (wordCount > 0) {
                AppStrings.plural(R.plurals.tools_pdf2text_success, totalPages, AppStrings.plural(R.plurals.tools_pdf2text_words, wordCount, wordCount), totalPages, formatBytes(context, outputSize))
            } else {
                AppStrings.get(R.string.tools_pdf2text_empty_warning)
            }

            return@withContext PdfToolResult(
                outputFile = outputFile,
                pageCount = totalPages,
                originalSizeBytes = originalSize,
                outputSizeBytes = outputSize,
                message = msg
            )
        } finally {
            tempFile.delete()
        }
    }

    /** Opens a PDF with [password] ("" when there is none); a missing or wrong one throws [InvalidPasswordException]. */
    internal fun openPdf(file: File, password: String = ""): PDDocument =
        // Streams go to a scratch file rather than the heap, so a 200-page scan doesn't take 200 pages of memory.
        // The scratch file is capped (F215): a small file built to inflate without end (a "decompression bomb") now
        // fails with an error at the cap instead of filling the phone's storage.
        PDDocument.load(file, password, MemoryUsageSetting.setupTempFileOnly(scratchLimit(file.length()))).editable()

    /**
     * The most scratch storage a PDF of [fileBytes] may use while a tool works on it: eight times its own size, and
     * never less than [MIN_SCRATCH_BYTES], so an honest file (even a small one of tightly packed scans) is never
     * refused.
     */
    /**
     * Digits a single-page split pads its page numbers to: at least 3, and more for a document of 1,000 pages or more,
     * so the names sort in page order ("page 0999" before "page 1000").
     */
    internal fun pageNumberWidth(total: Int): Int = maxOf(3, total.toString().length)

    internal fun scratchLimit(fileBytes: Long): Long = maxOf(MIN_SCRATCH_BYTES, fileBytes.coerceAtLeast(0L) * 8L)

    internal const val MIN_SCRATCH_BYTES = 1024L * 1024L * 1024L

    /**
     * A PDF that opens without a password can still carry an owner-password encryption dictionary (print or copy
     * restrictions). PDFBox refuses to save such a document as it is, so every tool that edits one in place
     * (rotate, fill form, make searchable, compress) would fail at the very end. Dropping the dictionary writes
     * the file unrestricted, as the Unlock tool does.
     */
    internal fun PDDocument.editable(): PDDocument = apply { if (isEncrypted) isAllSecurityToBeRemoved = true }

    /**
     * Opens [pfd] in the system renderer. Its error for a protected file differs between Android versions (and it may
     * not open the file at all), so on any failure PDFBox tells a password from a broken file.
     */
    internal fun openRenderer(pfd: ParcelFileDescriptor, file: File): PdfRenderer = try {
        PdfRenderer(pfd)
    } catch (refused: Throwable) {
        if (runCatching { PdfSecurity.protection(file) }.getOrNull() == PdfProtection.PASSWORD_REQUIRED) {
            userError(R.string.tools_err_password_protected, cause = refused)
        }
        throw refused
    }

    /** A `file:` picture is read in place only from the ordering staging folder (`img2pdf_order_*`) directly under the cache. */
    private fun isOrderStagingFile(file: File, context: Context): Boolean = runCatching {
        val parent = file.canonicalFile.parentFile ?: return@runCatching false
        parent.name.startsWith("img2pdf_order_") && parent.parentFile?.canonicalPath == context.cacheDir.canonicalPath
    }.getOrDefault(false)

    /** Larger than the 8 KB default: picked PDFs are often tens of megabytes from a cloud provider. */
    private const val COPY_BUFFER = 64 * 1024

    /** Largest file a tool copies in to work on, so a huge (or endless) source can't fill the phone (code-scanning #5). */
    internal const val MAX_TOOL_INPUT_BYTES = 1L * 1024 * 1024 * 1024

    internal fun copyUriToTemp(context: Context, uri: Uri, fileName: String, maxBytes: Long = MAX_TOOL_INPUT_BYTES): File {
        val tempFile = File(context.cacheDir, fileName)
        FileLimits.copy(context, uri, tempFile, maxBytes, R.string.tools_err_unreadable_location)
        return tempFile
    }

    /** Copies [input] to [output], stopping with the "too large" message once more than [maxBytes] have been read. */
    internal fun copyCapped(input: InputStream, output: OutputStream, maxBytes: Long) {
        val buffer = ByteArray(COPY_BUFFER)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > maxBytes) userError(R.string.err_file_too_large_to_open, (maxBytes / (1024 * 1024)).toInt())
            output.write(buffer, 0, n)
        }
    }

    private fun parsePageRanges(rangeStr: String, maxPages: Int): List<IntRange> =
        PageRanges.parse(rangeStr, maxPages).getOrElse {
            // PageRanges explains what is wrong in the user's language; anything else gets the general message.
            if (it is UserFacingException || it is UserFacingPluralException) throw it
            userError(R.string.tools_err_invalid_ranges, cause = it)
        }
}
