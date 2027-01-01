package com.example.scanpro.data

import com.example.scanpro.model.PdfQuality
import com.example.scanpro.core.util.fileSafeName
import com.example.scanpro.model.ScanDocument
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.scanpro.R
import com.example.scanpro.backup.EncryptedDocumentPackage
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.userRequire
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.imaging.DocxExporter
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.SpecialExporters
import com.example.scanpro.imaging.IdShare
import com.example.scanpro.imaging.XlsxExporter
import com.example.scanpro.imaging.ScanDocx
import com.example.scanpro.intelligence.PageRows
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.graphics.Bitmap
import com.example.scanpro.core.text.isOutOfSpace
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.util.StorageSpace
import com.example.scanpro.imaging.PdfShare
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext

/**
 * Everything that turns a stored document into a file to share or keep: PNG, PDF selections, ID copy, long
 * image, text, Word, Excel, password-protected PDF and encrypted backups (R9: split out of [DocumentRepository]).
 * It only reads documents; [ensurePdf] returns the document with an up-to-date PDF on disk.
 */
internal class DocumentExporter(
    private val context: Context,
    private val db: DocumentDatabase,
    private val ensurePdf: (String) -> ScanDocument,
) {
    private val exportDir: File by lazy { File(context.cacheDir, "exports").apply { mkdirs() } }
    private val encryptedPackages = EncryptedDocumentPackage(context)

    /** Every page as a lossless PNG, for apps and forms that reject JPG. */
    suspend fun exportPng(id: String): List<File> = withContext(Dispatchers.IO) {
        val doc = requireDocument(id)
        val pages = doc.pages.sortedBy { it.position }
        val base = safeName(doc.title)
        pages.mapIndexed { index, page ->
            val bitmap = ImageProcessor.decodeScaled(page.imagePath, 4000) ?: userError(R.string.err_page_could_not_be_read, index + 1)
            try {
                val file = freshExportFile(if (pages.size == 1) base else "${base}_p${(index + 1).toString().padStart(2, '0')}", "png")
                file.outputStream().buffered().use { out ->
                    userRequire(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out), R.string.err_png_not_written)
                }
                file
            } finally {
                bitmap.recycle()
            }
        }
    }

    /** Share PDF card (R28): estimated size per quality for [pageIds] (all pages when empty), from a trial render. */
    suspend fun estimatePdfSizes(id: String, pageIds: Set<String>): Map<PdfQuality, Long> = withContext(Dispatchers.IO) {
        val doc = requireDocument(id)
        val pages = doc.pages.sortedBy { it.position }.filter { pageIds.isEmpty() || it.id in pageIds }
        PdfQuality.entries.associateWith { quality ->
            // A newer page choice cancels this one: stop between qualities instead of building every test PDF.
            currentCoroutineContext().ensureActive()
            val scratch = freshExportFile("estimate", "pdf")
            PdfShare.estimate(pages, quality, doc.pdfPageSize, doc.searchablePdf, doc.pageNumbers, scratch)
        }
    }

    /** Share PDF card (R28): [pageIds] (all when empty) at [quality], shrunk to fit under [maxBytes] when set. */
    suspend fun exportPdfSelection(id: String, pageIds: Set<String>, quality: PdfQuality, maxBytes: Long?): File = withContext(Dispatchers.IO) {
        val doc = requireDocument(id)
        val pages = doc.pages.sortedBy { it.position }.filter { pageIds.isEmpty() || it.id in pageIds }
        val file = freshExportFile(safeName(doc.title), "pdf")
        PdfShare.build(pages, file, quality, doc.pdfPageSize, doc.searchablePdf, doc.pageNumbers, maxBytes).file
    }

    suspend fun exportIdCopy(id: String): File = withContext(Dispatchers.IO) {
        val doc = requireDocument(id)
        val file = freshExportFile("${safeName(doc.title)}_ID", "pdf")
        SpecialExporters.exportIdCopy(doc.pages, file, doc.pdfQuality)
        file
    }

    /**
     * D4: the ID copy as previewed (layout, boxes over numbers, watermark). Named "ID_copy" unless the user kept every
     * detail, because a document's title can hold the very number that was covered.
     */
    suspend fun exportIdShare(id: String, request: IdShare.Request): File = withContext(Dispatchers.IO) {
        val doc = requireDocument(id)
        val sides = doc.pages.sortedBy { it.position }.take(2)
        userRequire(sides.isNotEmpty(), R.string.export_err_id_copy_no_pages)
        val private = request.stripDetails || request.masks.any { it.isNotEmpty() }
        val file = freshExportFile(if (private) "ID_copy" else "${safeName(doc.title)}_ID", "pdf")
        IdShare.export(sides.map { it.imagePath }, request, file)
        file
    }

    suspend fun exportLongImage(id: String): File = withContext(Dispatchers.IO) {
        val doc = requireDocument(id)
        val file = freshExportFile("${safeName(doc.title)}_long", "jpg")
        SpecialExporters.exportLongImage(doc.pages, file)
        file
    }

    suspend fun exportOcrText(id: String): File = withContext(Dispatchers.IO) {
        val doc = requireDocument(id)
        userRequire(doc.ocrText.isNotBlank(), R.string.err_no_text_to_export)
        val file = freshExportFile(safeName(doc.title), "txt")
        file.writeText(doc.ocrText, Charsets.UTF_8)
        file
    }

    /** The recognised text as an editable Word document, one Word page per scanned page. */
    suspend fun exportWord(id: String): File = withContext(Dispatchers.IO) {
        val doc = requireDocument(id)
        userRequire(doc.ocrText.isNotBlank(), R.string.err_no_text_to_export)
        val file = freshExportFile(safeName(doc.title), "docx")
        val pages = doc.pages.sortedBy { it.position }.map { ScanDocx.Page(it.ocrWords, pictureAspect(it.imagePath), it.ocrText) }
        DocxExporter.exportScan(pages, file) {
            // In the app's language: this line is written into the file, so a fixed English one would show up in a Hindi document.
            AppStrings.get(R.string.doc_no_text_recognized)
        }
        file
    }

    /** Width over height of a page's picture; A4's when it cannot be read. */
    private fun pictureAspect(path: String): Float {
        val size = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(path, size)
        return if (size.outWidth > 0 && size.outHeight > 0) size.outWidth.toFloat() / size.outHeight else 210f / 297f
    }

    /**
     * Tables in the scan as an Excel workbook, one sheet per page. Columns are rebuilt from where each word sits
     * on the page; pages whose text was corrected by hand use that text, one row per line.
     */
    suspend fun exportExcel(id: String): File = withContext(Dispatchers.IO) {
        val doc = requireDocument(id)
        userRequire(doc.ocrText.isNotBlank(), R.string.err_no_text_to_export)
        val sheets = doc.pages.sortedBy { it.position }.mapIndexed { index, page ->
            val grid = PageRows.grid(PageRows.of(page.ocrWords))
            val rows = grid.rows.ifEmpty { page.ocrText.lines().filter { it.isNotBlank() }.map { listOf(it.trim()) } }
            XlsxExporter.Sheet("Page ${index + 1}", rows, grid.widths)
        }
        val file = freshExportFile(safeName(doc.title), "xlsx")
        XlsxExporter.export(sheets, file)
        file
    }

    suspend fun exportPasswordProtectedPdf(id: String, password: String): File = withContext(Dispatchers.IO) {
        val doc = requireDocument(id)
        val file = freshExportFile("${safeName(doc.title)}_protected", "pdf")
        PdfSecurity.protect(File(ensurePdf(id).pdfPath), file, password)
        file
    }

    /** The backup file, and whether the original photos are in it: they are left out when they make it too large. */
    suspend fun exportEncryptedBackup(id: String, password: String): Pair<File, Boolean> = withContext(Dispatchers.IO) {
        userRequire(
            password.length >= EncryptedDocumentPackage.MIN_NEW_PASSWORD_LENGTH,
            R.string.err_backup_password_too_short, EncryptedDocumentPackage.MIN_NEW_PASSWORD_LENGTH
        )
        val doc = requireDocument(id)
        val file = freshExportFile("${safeName(doc.title)}_backup", "scanpro")
        file to encryptedPackages.export(doc, password.toCharArray(), file)
    }

    /**
     * Writes every document (recycle bin excluded) as its own encrypted ".scanpro" package into the folder the
     * user picked, one at a time, so a library larger than the free space on the device never has to be
     * staged whole. [onProgress] gets (done, total) after each document. Returns how many were written.
     */
    suspend fun backupAll(
        treeUri: Uri,
        password: String,
        subfolder: String? = null,
        /** F632: the scheduled backup's record of a run in progress, so a run the system stopped goes on where it was. */
        resume: BackupResume? = null,
        /** The folders made with "New folder", written as one more package so empty ones come back after a restore. */
        listedFolders: List<String> = emptyList(),
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): BackupOutcome = withContext(Dispatchers.IO) {
        userRequire(
            password.length >= EncryptedDocumentPackage.MIN_NEW_PASSWORD_LENGTH,
            R.string.err_backup_password_too_short, EncryptedDocumentPackage.MIN_NEW_PASSWORD_LENGTH
        )
        // One key for the whole run: deriving it per document cost about a second each (see prepareKey).
        // Before the dated folder is made, so a run that cannot make its key leaves no empty folder behind.
        val key = password.toCharArray().let { chars ->
            try { EncryptedDocumentPackage.prepareKey(chars) } finally { chars.fill('\u0000') }
        }
        val root = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        // The scheduled backup (R152) writes each run into its own dated folder so a run never mixes with the last one.
        // F632: a run that was stopped goes on in its own folder, if that folder is still there; else a new one is made
        // and the record of finished documents starts again.
        val resumed = resume?.folder?.takeIf { folderExists(it) }
        val parent = resumed ?: if (subfolder == null) root else
            DocumentsContract.createDocument(context.contentResolver, root, DocumentsContract.Document.MIME_TYPE_DIR, subfolder)
                ?: userError(R.string.err_could_not_create_file_in_folder)
        if (resume != null && resumed == null) resume.started(parent)
        // F633: the file that was being written when the run was stopped (a kill leaves it cut off) is removed; its
        // document is not marked done, so it is written again below.
        if (resumed != null) resume?.writing?.let { cutOff ->
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, cutOff) }
            resume?.writing(null)
        }
        val alreadyDone: Set<String> = if (resumed != null) resume?.done.orEmpty() else emptySet()
        // Only the ids up front: loading every document first would hold all pages with their recognised text and word
        // positions in memory at once. Each one is read when its turn comes and released after it is written.
        val summaries = db.loadSummaries()
        val ids = summaries.map { it.id }
        // H12: what the run holds, for the summary package written last.
        val inBackup = ArrayList<EncryptedDocumentPackage.BackupIndexEntry>()
        val byId = summaries.associateBy { it.id }
        fun listed(id: String) { byId[id]?.let { inBackup += EncryptedDocumentPackage.BackupIndexEntry(it.title, it.createdAt, it.pageCount) } }
        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now()))
        // U32: the files the tools made go in too, in packages of their own after the documents (see toolResultBundles).
        val (bundles, tooLarge) = toolResultBundles(toolResultFiles())
        val folderNames = listedFolders.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        val total = ids.size + bundles.size + if (folderNames.isEmpty()) 0 else 1
        // Documents written before the stop count towards this run's total.
        var written = ids.count { it in alreadyDone }
        var skipped = tooLarge.size
        val tooLargeNames = tooLarge.mapTo(ArrayList()) { it.name }
        // Of this attempt only: a resumed run is a scheduled one, which shows no such count.
        var withoutOriginals = 0
        ids.forEachIndexed { index, id ->
            if (id in alreadyDone) {
                listed(id)
                onProgress(index + 1, total)
                return@forEachIndexed
            }
            // Deleted or moved to the recycle bin while the backup was running: nothing to write.
            val doc = db.loadDocument(id)?.takeIf { it.trashedAt == 0L }
            if (doc == null) {
                onProgress(index + 1, total)
                return@forEachIndexed
            }
            val temp = File(context.cacheDir, "backup_${UUID.randomUUID()}.scanpro")
            try {
                // One document whose page files are gone or unreadable used to end the whole run, and every document
                // after it was never backed up (F293): it is skipped and counted. A full phone or folder still stops it.
                val withOriginals = try {
                    encryptedPackages.export(doc, key, temp)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (isOutOfSpace(error)) throw error
                    skipped++
                    if (error is EncryptedDocumentPackage.Companion.BackupTooLargeException) tooLargeNames += doc.title
                    onProgress(index + 1, total)
                    return@forEachIndexed
                }
                copyIntoFolder(temp, parent, "${safeName(doc.title)}_$stamp.scanpro", resume)
                written++
                if (!withOriginals) { withoutOriginals++; resume?.leftOutOriginals() }
                inBackup += EncryptedDocumentPackage.BackupIndexEntry(doc.title, doc.createdAt, doc.pages.size)
                // Only once the package is whole in the folder: a document that was being written at a stop is written again.
                resume?.finished(id)
            } finally {
                temp.delete()
            }
            onProgress(index + 1, total)
        }
        var toolResults = 0
        bundles.forEachIndexed { index, bundle ->
            // A bundle is known by its files (names, sizes, times), so a resumed run writes again any bundle whose files changed.
            val bundleId = bundleId(bundle)
            if (bundleId in alreadyDone) {
                toolResults += bundle.size
                onProgress(ids.size + index + 1, total)
                return@forEachIndexed
            }
            val temp = File(context.cacheDir, "backup_${UUID.randomUUID()}.scanpro")
            try {
                // The package is staged in the cache like a document's: room for it is checked first, so a full phone
                // stops the run with the backup's own message instead of a half-written file.
                try {
                    StorageSpace.requireFree(context.cacheDir, bundle.sumOf { it.length() })
                } catch (full: UserFacingException) {
                    throw UserFacingException(R.string.err_backup_no_space, cause = full)
                }
                try {
                    encryptedPackages.exportToolResults(bundle, key, temp)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (isOutOfSpace(error)) throw error
                    // A result deleted while the backup ran: counted as skipped, like an unreadable document.
                    skipped++
                    onProgress(ids.size + index + 1, total)
                    return@forEachIndexed
                }
                val base = safeName(context.getString(R.string.toolbackup_ux3_file_name)) + if (index == 0) "" else " ${index + 1}"
                copyIntoFolder(temp, parent, "${base}_$stamp.scanpro", resume)
                toolResults += bundle.size
                resume?.finished(bundleId)
            } finally {
                temp.delete()
            }
            onProgress(ids.size + index + 1, total)
        }
        // The folder names go last, in a package of their own; a resumed run that already wrote the same list skips it.
        var folders = 0
        if (folderNames.isNotEmpty()) {
            val folderId = foldersId(folderNames)
            if (folderId in alreadyDone) folders = folderNames.size
            else {
                val temp = File(context.cacheDir, "backup_${UUID.randomUUID()}.scanpro")
                try {
                    try {
                        encryptedPackages.exportLibraryState(folderNames, key, temp)
                        copyIntoFolder(temp, parent, "${safeName(context.getString(R.string.r4x_folders_file_name))}_$stamp.scanpro", resume)
                        folders = folderNames.size
                        resume?.finished(folderId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        if (isOutOfSpace(error)) throw error
                        skipped++
                    }
                } finally {
                    temp.delete()
                }
            }
            onProgress(total, total)
        }
        // H12: the summary goes last, once everything it lists is in the folder. It is a help for the restore, not part
        // of the backup's content: if it cannot be written the backup is still whole (a restore then counts afterwards).
        if (inBackup.isNotEmpty()) {
            val temp = File(context.cacheDir, "backup_${UUID.randomUUID()}.scanpro")
            try {
                val index = EncryptedDocumentPackage.BackupIndex(now(), inBackup, toolResults, folders)
                encryptedPackages.exportBackupIndex(index, key, temp)
                copyIntoFolder(temp, parent, "$BACKUP_INDEX_PREFIX$stamp.scanpro", resume)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (isOutOfSpace(error)) throw error
            } finally {
                temp.delete()
            }
        }
        BackupOutcome(written, skipped, toolResults, folders, withoutOriginals, tooLargeNames)
    }

    /** Copies a finished package from the cache into the picked folder; a failed copy leaves nothing behind there. */
    private fun copyIntoFolder(temp: File, parent: Uri, name: String, resume: BackupResume?) {
        val target = DocumentsContract.createDocument(context.contentResolver, parent, "application/octet-stream", name)
            ?: userError(R.string.err_could_not_create_file_in_folder)
        resume?.writing(target)
        try {
            context.contentResolver.openOutputStream(target, "wt")?.use { out -> temp.inputStream().use { it.copyTo(out) } }
                ?: userError(R.string.err_could_not_write_to_folder)
        } catch (error: Throwable) {
            // Don't leave an empty or partial package in the user's folder.
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, target) }.onSuccess { resume?.writing(null) }
            throw EncryptedDocumentPackage.asUserFacing(error)
        }
    }

    /** The files the tools made (ToolResultsStore's folder), oldest name first; hidden working files are left out. */
    private fun toolResultFiles(): List<File> =
        File(context.filesDir, ToolResultsStore.DIR).listFiles { f -> f.isFile && !f.name.startsWith(".") }.orEmpty().sortedBy { it.name }

    suspend fun hasToolResults(): Boolean = withContext(Dispatchers.IO) { toolResultFiles().isNotEmpty() }

    private fun folderExists(folder: Uri): Boolean = runCatching {
        context.contentResolver.query(folder, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { it.moveToFirst() } ?: false
    }.getOrDefault(false)

    private fun freshExportFile(base: String, extension: String): File {
        // "Clear cache" or the system can remove the folder while the app runs; the text export writes straight into it.
        exportDir.mkdirs()
        // Day-old exports are removed by CacheCleaner alone (same rule): sweeping here as well could take an export
        // away while another app was still reading it, in the middle of a new export.
        val plain = File(exportDir, "$base.$extension")
        if (!plain.exists()) return plain
        var n = 2
        while (File(exportDir, "$base ($n).$extension").exists()) n++
        return File(exportDir, "$base ($n).$extension")
    }

    private fun requireDocument(id: String) = db.loadDocument(id) ?: userError(R.string.err_document_not_found)
    private fun safeName(value: String): String = fileSafeName(value)
}

/**
 * F632: where a scheduled backup run keeps what it has done, so a run stopped by the system (the ten-minute limit on
 * background work) goes on in the same folder instead of starting again. [folder] is the run's dated folder, null when
 * no run is in progress; [done] the ids of the documents already written into it.
 */
interface BackupResume {
    /** One document of this run was written without its original photos. */
    fun leftOutOriginals() {}
    val folder: Uri?
    val done: Set<String>
    /** F633: the package file being written when the run stopped, if any: it may be cut off and is removed before going on. */
    val writing: Uri?
    /** [file] is about to be written (null: no longer). */
    fun writing(file: Uri?)
    /** A new run began in [folder]: forget the last run's record. */
    fun started(folder: Uri)
    /** The document [id] is written. */
    fun finished(id: String)
}

/**
 * Back up all: documents written, and those skipped because their pages could not be read (or, U32, tool results that
 * could not be packed); [toolResults] is how many files the tools had made went in too.
 */
/**
 * H12: the name the backup summary starts with in the backup folder. Not translated: a restore finds the summary by
 * this name, whatever language the phone was in when the backup was made.
 */
const val BACKUP_INDEX_PREFIX = "ScanPro backup summary_"

data class BackupOutcome(
    val written: Int,
    val skipped: Int,
    val toolResults: Int = 0,
    val folders: Int = 0,
    /** How many of the [written] documents went in without their original photos, which made them too large. */
    val withoutOriginals: Int = 0,
    /** Titles and file names left out because they are too large to restore; each is counted in [skipped] too. */
    val tooLarge: List<String> = emptyList()
) {
    /** Documents and tool results together: a backup of tool results alone is a backup too. */
    val items: Int get() = written + toolResults
}

/** Largest set of tool results put in one package: a restore stages about four times a package in the cache. */
internal const val TOOL_BUNDLE_MAX_BYTES = 256L * 1024 * 1024

/** A single file larger than this cannot be restored (the restore's unpacked limit), so it is not backed up but counted. */
internal const val TOOL_RESULT_MAX_BYTES = 2L * 1024 * 1024 * 1024 - 64L * 1024 * 1024

/**
 * Most tool results put in one package (review B3): a restore refuses a package of more than 20,000 entries
 * ([EncryptedDocumentPackage.MAX_ENTRIES]), so a package of many small files must stay well below it, with room for the
 * manifest.
 */
internal const val TOOL_BUNDLE_MAX_FILES = 5_000

/**
 * Splits tool results into packages of at most [maxBytes] and [maxFiles] files each (a larger file gets one of its own),
 * in order. Returns the packages and the files that were left out because they are too large to restore.
 */
internal fun toolResultBundles(
    files: List<File>,
    maxBytes: Long = TOOL_BUNDLE_MAX_BYTES,
    maxFiles: Int = TOOL_BUNDLE_MAX_FILES,
): Pair<List<List<File>>, List<File>> {
    val bundles = mutableListOf<MutableList<File>>()
    var size = 0L
    val tooLarge = mutableListOf<File>()
    for (file in files) {
        val length = file.length()
        if (length > TOOL_RESULT_MAX_BYTES) { tooLarge += file; continue }
        if (bundles.isEmpty() || bundles.last().size >= maxFiles || (size + length > maxBytes && bundles.last().isNotEmpty())) {
            bundles += mutableListOf<File>()
            size = 0L
        }
        bundles.last() += file
        size += length
    }
    return bundles to tooLarge
}

/** How a resumed scheduled run recognises a tool-results package it already wrote: by the files in it. */
internal fun bundleId(bundle: List<File>): String =
    "tool_results:" + java.security.MessageDigest.getInstance("SHA-256")
        .digest(bundle.joinToString("\n") { "${it.name}:${it.length()}:${it.lastModified()}" }.toByteArray(Charsets.UTF_8))
        .take(12).joinToString("") { "%02x".format(it) }

/** How a resumed scheduled run recognises the folder-names package it already wrote: by the names in it. */
internal fun foldersId(names: List<String>): String =
    "folders:" + java.security.MessageDigest.getInstance("SHA-256")
        .digest(names.sortedBy { it.lowercase() }.joinToString("\n").toByteArray(Charsets.UTF_8))
        .take(12).joinToString("") { "%02x".format(it) }
