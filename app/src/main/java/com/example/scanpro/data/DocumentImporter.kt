package com.example.scanpro.data

import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.example.scanpro.core.util.DeviceMemory
import com.example.scanpro.core.util.FileLimits
import com.example.scanpro.core.util.StorageSpace
import com.example.scanpro.core.util.queryDisplayName
import com.example.scanpro.model.MAX_PAGES
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.ScanPage
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import com.example.scanpro.R
import com.example.scanpro.backup.EncryptedDocumentPackage
import com.example.scanpro.core.text.takeWhole
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.userRequire
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.text.isOutOfSpace
import com.example.scanpro.core.diagnostics.SafeLog
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.PdfExporter
import com.example.scanpro.imaging.PdfProtection
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.PermissionsPasswordNeededException
import com.example.scanpro.imaging.SmartTitle
import com.example.scanpro.scanner.OpenCvScanProcessor
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import com.example.scanpro.core.concurrent.BackgroundWork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.example.scanpro.imaging.ScanTitle

private const val PDF_FILE_NAME = "document.pdf"

/** The long side of the first page as the name preview reads it: enough for ML Kit to read body text, far below a full page. */
private const val TITLE_PREVIEW_MAX_SIDE = 1600

/** Whether the naming rule looks at the page text at all: automatic titles on, and no pattern or one with `{text}`. */
internal fun titleReadsPageText(autoTitle: Boolean, pattern: String): Boolean =
    autoTitle && (pattern.isBlank() || pattern.contains("{text}", ignoreCase = true))

/** Creating documents from scans, photos, PDFs and encrypted backups (R9). */
internal class DocumentImporter(private val store: DocumentStore) {
    private val context get() = store.context
    private val db get() = store.db
    private val settings get() = store.settings
    private val rootDir get() = store.rootDir
    private fun regenerateAndSave(document: ScanDocument, touch: Boolean = true) = store.regenerateAndSave(document, touch)
    private suspend fun renderAndOcr(page: ScanPage, runOcr: Boolean = true, redactionChanged: Boolean = false, script: OcrScript? = null, onTextFailure: ((Exception) -> Unit)? = null) =
        store.renderAndOcr(page, runOcr, redactionChanged, script, onTextFailure = onTextFailure)
    private suspend fun copyUri(source: Uri, destination: File) = FileLimits.stoppable { store.copyUri(source, destination) }

    private val encryptedPackages = EncryptedDocumentPackage(context)

    /** Test seam: writes the finished PDF; null uses [PdfExporter]. */
    internal var pdfWriter: ((pages: List<ScanPage>, destination: File, quality: PdfQuality) -> Unit)? = null

    /** Whether the phone has room now to draw two pages of a scan at the same time ([hd]: with an HD photo among them); replaced in tests. */
    internal var twoPagesAtOnce: (hd: Boolean) -> Boolean = { hd -> DeviceMemory.roomForTwoPages(context, hd) }

    suspend fun importScan(
        pdfUri: Uri?,
        imageUris: List<Uri>,
        quality: PdfQuality,
        autoTitle: Boolean,
        mode: ScanMode = ScanMode.DOCUMENT,
        /** The look for each page, as for camera pages; a page without one stays as the scanner delivered it. */
        filters: List<PageFilter> = emptyList(),
        /** The starting adjustments for each page (Settings' "Enhance photos automatically" decides the enhance switch). */
        adjustments: List<PageAdjustments?> = emptyList(),
    ): ScanDocument = withContext(Dispatchers.IO) {
        // The pages the compatibility scanner returns are stored as the raw source, exactly as camera pages are: the look is an
        // instruction on top of it, so Original and Undo bring the delivered picture back (T51).
        createDocument(pdfUri, imageUris, quality, autoTitle, mode, filters = filters, adjustments = adjustments)
    }

    suspend fun importImages(
        imageUris: List<Uri>,
        quality: PdfQuality,
        autoTitle: Boolean,
        mode: ScanMode = ScanMode.DOCUMENT,
        crops: List<CropQuad?> = emptyList(),
        filters: List<PageFilter> = emptyList(),
        /** The review screen's brightness, contrast and saturation for each page; null or missing keeps the page as is. */
        adjustments: List<PageAdjustments?> = emptyList(),
        /** A name the user typed before saving; null or blank uses the automatic title. */
        title: String? = null,
        /** The folder chosen before saving; null or blank leaves the document outside any folder. */
        folder: String? = null,
        /** Called before each page is drawn and read, with its number (from 1) and the page count, so the wait can say where it is. */
        onPage: (suspend (page: Int, of: Int) -> Unit)? = null,
        /**
         * Save as soon as the pages and the PDF are on disk and read the text afterwards (see [finishScanText]); the work that
         * called this then runs that second step. False reads the text page by page before the document exists.
         */
        deferText: Boolean = false,
        /** Outline pages that have no entry in [crops]: a kept scan saved with no record of its outlines. Gallery imports leave it false. */
        detectCrops: Boolean = false,
        /**
         * Told how many photos could not be read and were left out, when the others were saved (S2). When none can be
         * read the save fails instead, and the photos stay where they are.
         */
        onPagesSkipped: ((Int) -> Unit)? = null,
        /**
         * Told once, when the document is saved, why text could not be read from a page (only without [deferText], whose
         * later read has its own result). For a model still downloading, the text-pending note is left as well, so
         * [readScanText] reads those pages later.
         */
        onTextFailure: ((TextFailure) -> Unit)? = null
    ): ScanDocument = withContext(Dispatchers.IO) {
        userRequire(imageUris.isNotEmpty(), R.string.err_choose_at_least_one_image)
        // Camera scans arrive with the outline the user confirmed; gallery and shared photos preserve the full image.
        createDocument(null, imageUris, quality, autoTitle, mode, crops, filters, adjustments, detectCrops = detectCrops, userTitle = title, userFolder = folder, onPage = onPage, deferText = deferText, onPagesSkipped = onPagesSkipped, onTextFailure = onTextFailure)
    }

    /** Test seam: cuts the page out of [source] at preview size into [destination] for the name preview; null uses [ImageProcessor]. */
    internal var titlePreviewRenderer: ((source: File, crop: CropQuad, destination: File) -> Unit)? = null

    /**
     * The name a new scan would get if it were saved now, for the review's Name row (shown before saving, as Adobe Scan,
     * Google Drive and Genius Scan show theirs). The rule is [newScanTitle], the one saving uses, so an ID document is
     * still named by its type only. Where the rule reads the page, the text comes from [firstPage] alone, cut out with
     * [crop] at preview size: one small picture, drawn on the previews' single thread, never a full-size page.
     */
    suspend fun suggestScanTitle(firstPage: File?, crop: CropQuad, mode: ScanMode, autoTitle: Boolean): String = withContext(Dispatchers.IO) {
        val pattern = settings.namePattern.first()
        val text = if (firstPage != null && firstPage.isFile && titleReadsPageText(autoTitle, pattern)) titlePreviewText(firstPage, crop) else ""
        newScanTitle(pattern, autoTitle, text, mode, now())
    }

    /** The words on the cut-out first page, or nothing when it cannot be drawn or read (the name then falls back to mode and date). */
    private suspend fun titlePreviewText(photo: File, crop: CropQuad): String {
        val scratch = File(File(context.cacheDir, "name-preview").apply { mkdirs() }, "${UUID.randomUUID()}.jpg")
        return try {
            val standIn = titlePreviewRenderer
            if (standIn != null) standIn(photo, crop, scratch)
            // On the previews' one thread: it waits its turn behind the review's own previews instead of running beside them.
            else withContext(BackgroundWork.previews) {
                val page = ImageProcessor.preparePreviewBase(photo, 0, crop, maxDimension = TITLE_PREVIEW_MAX_SIDE)
                try { ImageProcessor.saveBitmapJpeg(page, scratch, 90) } finally { page.recycle() }
            }
            store.ocr.recognizeDetailed(scratch, settings.defaultOcrScript.first()).text
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            ""
        } finally {
            scratch.delete()
        }
    }

    /**
     * The one naming rule for a new scan, used when it is saved and for the name shown before saving: the smart title
     * from the page text (when automatic titles are on) through the name pattern (R34), else the mode and date.
     */
    private fun newScanTitle(pattern: String, autoTitle: Boolean, allText: String, mode: ScanMode, created: Long): String {
        // Named after the mode when it says something ("Receipt 2026-11-05 10-31", "ID card …"), as Adobe Scan does;
        // used only when no title comes from the page text.
        val stamp = SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.getDefault()).format(Date(created))
        val fallbackTitle = when (mode) {
            ScanMode.DOCUMENT, ScanMode.TEXT -> context.getString(R.string.doc_title_scan, stamp)
            else -> "${context.getString(mode.labelRes)} $stamp"
        }
        val smart = SmartTitle.forScan(allText, mode, autoTitle)
        return ScanTitle.build(pattern, smart, context.getString(mode.labelRes), created, fallbackTitle)
    }

    suspend fun importPdf(
        pdfUri: Uri,
        quality: PdfQuality,
        autoTitle: Boolean,
        password: String? = null,
    ): ScanDocument = withContext(Dispatchers.IO) {
        val defaultScript = settings.defaultOcrScript.first()
        val created = now()
        val id = UUID.randomUUID().toString()
        val folder = File(rootDir, id).apply { mkdirs() }
        ImportMarker.start(folder)
        val sourceDir = File(folder, "source").apply { mkdirs() }
        val renderedDir = File(folder, "rendered").apply { mkdirs() }
        val tempPdf = File(context.cacheDir, "pdf_import_${UUID.randomUUID()}.pdf")
        val unlockedPdf = File(context.cacheDir, "pdf_unlocked_${UUID.randomUUID()}.pdf")
        try {
            copyUri(pdfUri, tempPdf)
            // The pages drawn from the PDF need room beside the copy (R170).
            StorageSpace.requireFree(rootDir, StorageSpace.importNeed(tempPdf.length()))
            // The system PDF renderer cannot open protected files, so decrypt a copy with the password first.
            // The library's copy has no limits on printing, copying or changes, so a PDF that has them needs its
            // permissions password, as Unlock does (R413, owner's decision of 2026-12-26).
            val readable = if (password != null) {
                try {
                    PdfSecurity.unlock(tempPdf, unlockedPdf, password, removesLimits = true)
                } catch (error: InvalidPasswordException) {
                    // Only a refused password is "wrong password"; a damaged file or a full phone keeps its own message.
                    val opensWithout = PdfSecurity.protection(tempPdf) == PdfProtection.RESTRICTED_ONLY
                    throw PdfPasswordRequiredException(wrongPassword = true, permissions = opensWithout)
                } catch (error: PermissionsPasswordNeededException) {
                    throw PdfPasswordRequiredException(wrongPassword = false, permissions = true)
                }
                unlockedPdf
            } else when (runCatching { PdfSecurity.protection(tempPdf) }.getOrDefault(PdfProtection.NONE)) {
                PdfProtection.PASSWORD_REQUIRED -> throw PdfPasswordRequiredException(wrongPassword = false)
                PdfProtection.RESTRICTED_ONLY -> {
                    // Opens freely but with restrictions the system renderer may refuse.
                    try {
                        PdfSecurity.unlock(tempPdf, unlockedPdf, "", removesLimits = true)
                    } catch (error: PermissionsPasswordNeededException) {
                        throw PdfPasswordRequiredException(wrongPassword = false, permissions = true)
                    }
                    unlockedPdf
                }
                PdfProtection.NONE -> tempPdf
            }
            val pages = mutableListOf<ScanPage>()
            ParcelFileDescriptor.open(readable, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                val opened = try {
                    PdfRenderer(descriptor)
                } catch (error: SecurityException) {
                    throw PdfPasswordRequiredException(wrongPassword = false)
                }
                opened.use { renderer ->
                    userRequire(renderer.pageCount in (1..MAX_PAGES), R.string.err_pdf_page_count_range, 1, MAX_PAGES)
                    for (index in 0 until renderer.pageCount) {
                        coroutineContext.ensureActive()
                        renderer.openPage(index).use { page ->
                            val maxDimension = 2400f
                            val scale = minOf(maxDimension / page.width.toFloat(), maxDimension / page.height.toFloat(), 2.5f)
                            val width = (page.width * scale).toInt().coerceAtLeast(1)
                            val height = (page.height * scale).toInt().coerceAtLeast(1)
                            val bitmap = createBitmap(width, height)
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val pageId = UUID.randomUUID().toString()
                            val source = File(sourceDir, "source_${index.toString().padStart(3, '0')}_$pageId.jpg")
                            val rendered = File(renderedDir, "page_${index.toString().padStart(3, '0')}_$pageId.jpg")
                            ImageProcessor.saveBitmapJpeg(bitmap, source, 98)
                            bitmap.recycle()
                            pages += renderAndOcr(
                                script = defaultScript,
                                page = ScanPage(
                                    id = pageId,
                                    documentId = id,
                                    position = index,
                                    sourcePath = source.absolutePath,
                                    imagePath = rendered.absolutePath
                                )
                            )
                        }
                    }
                }
            }
            // Without usable text the file keeps its own name; the date only when the sender gives none.
            val fallbackTitle = queryDisplayName(context, pdfUri)?.let(::importedPdfTitle)
                ?: context.getString(R.string.doc_title_imported, SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.getDefault()).format(Date(created)))
            val allText = pages.joinToString("\n", transform = ScanPage::ocrText)
            val smart = if (autoTitle) SmartTitle.fromOcr(allText, "").takeIf { it.isNotBlank() } else null
            val title = ScanTitle.build(settings.namePattern.first(), smart, context.getString(ScanMode.DOCUMENT.labelRes), created, fallbackTitle)
            val pdf = File(folder, PDF_FILE_NAME)
            val doc = ScanDocument(
                id = id,
                title = title,
                createdAt = created,
                updatedAt = created,
                pdfPath = pdf.absolutePath,
                pages = pages,
                sizeBytes = 0L,
                pdfQuality = quality,
                pdfPageSize = PdfPageSize.AUTO,
                searchablePdf = true,
                ocrScript = defaultScript
            )
            // The value of the try block: the saved document. The marker goes only once the record is saved.
            regenerateAndSave(doc).also { ImportMarker.finish(folder) }
        } catch (error: Throwable) {
            folder.deleteRecursively()
            throw error
        } finally {
            tempPdf.delete()
            unlockedPdf.delete()
        }
    }

    /**
     * Restore from Settings: a document package becomes a new document, as before; a tool-results package (U32) puts
     * its files back among the tool results.
     */
    suspend fun restoreBackup(source: Uri, password: String): RestoreOutcome = withContext(Dispatchers.IO) {
        userRequire(
            password.length >= EncryptedDocumentPackage.MIN_RESTORE_PASSWORD_LENGTH,
            R.string.err_backup_password_too_short, EncryptedDocumentPackage.MIN_RESTORE_PASSWORD_LENGTH
        )
        when (val restored = encryptedPackages.importAny(source, password.toCharArray())) {
            is EncryptedDocumentPackage.RestoredDocument -> RestoreOutcome.Document(restoreDocument(restored))
            is EncryptedDocumentPackage.RestoredToolResults -> restoreToolResults(restored)
            // The names of the empty folders: nothing is written here (the list lives in the settings), the caller adds them.
            is EncryptedDocumentPackage.RestoredLibraryState -> {
                restored.tempDir.deleteRecursively()
                RestoreOutcome.Folders(restored.listedFolders)
            }
            // H12: the summary alone restores nothing; the whole folder is what the person wants.
            is EncryptedDocumentPackage.RestoredBackupIndex -> {
                restored.tempDir.deleteRecursively()
                userError(R.string.r7_restore_err_summary_file)
            }
        }
    }

    /**
     * H12: what a backup folder holds, read before anything is restored. The size is the folder's own; the date, the
     * document count and how many are already in the library come from the summary package when the backup has one
     * (made by this version on). An older backup has none: the counts are then given once the restore has read it.
     */
    suspend fun previewBackupFolder(files: List<BackupFile>, password: String): BackupPreview = withContext(Dispatchers.IO) {
        userRequire(
            password.length >= EncryptedDocumentPackage.MIN_RESTORE_PASSWORD_LENGTH,
            R.string.err_backup_password_too_short, EncryptedDocumentPackage.MIN_RESTORE_PASSWORD_LENGTH
        )
        val packages = files.filter { it.name.endsWith(".scanpro", ignoreCase = true) }
        userRequire(packages.isNotEmpty(), R.string.r7_restore_err_no_backup)
        val (summaries, contents) = packages.partition { it.name.startsWith(BACKUP_INDEX_PREFIX) }
        val bytes = contents.sumOf { it.size.coerceAtLeast(0L) }
        // The newest summary, if the folder holds more than one run or a resumed run left two.
        val summary = summaries.minWithOrNull(newestBackupFirst)
            ?: return@withContext BackupPreview(contents, bytes, createdAt = 0L, documents = -1, duplicates = -1)
        val index = when (val restored = encryptedPackages.importAny(summary.uri, password.toCharArray())) {
            is EncryptedDocumentPackage.RestoredBackupIndex -> restored.also { it.tempDir.deleteRecursively() }.index
            else -> {
                restored.tempDir.deleteRecursively()
                return@withContext BackupPreview(contents, bytes, createdAt = 0L, documents = -1, duplicates = -1)
            }
        }
        val library = db.loadSummaries()
        val duplicates = index.documents.count { entry -> library.any { sameDocument(it.title, it.createdAt, entry.title, entry.createdAt) } }
        BackupPreview(contents, bytes, index.createdAt, index.documents.size, duplicates)
    }

    /**
     * H12: restores every package of a backup folder. A document already in the library (same name, made at the same
     * moment) is skipped with [DuplicateChoice.SKIP]; with [DuplicateChoice.REPLACE] the backup's copy is restored first
     * and only then the one in the library goes to the Recycle bin through [moveToTrash], so it can still be brought
     * back and nothing is lost if the restore fails half-way. A folder can hold several backups of one document: the
     * packages are read newest first and only the newest version comes back, counted once. A full
     * phone stops the run with the no-space message (what came back stays, and a second run skips it); a package that is
     * only too big for the space left is counted ([FolderRestoreOutcome.noRoom]) and the smaller ones after it still come
     * back. A package that is damaged, has another password or cannot be rebuilt is counted as failed and the rest go on.
     * Only when no package opened at all is the password reported as wrong; until one opens, at most
     * [WRONG_PASSWORD_TRIES] packages of each backup day are tried, so a typo does not copy and unlock a whole folder.
     */
    suspend fun restoreBackupFolder(
        files: List<BackupFile>,
        password: String,
        choice: DuplicateChoice,
        moveToTrash: suspend (String) -> Unit,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): FolderRestoreOutcome = withContext(Dispatchers.IO) {
        userRequire(
            password.length >= EncryptedDocumentPackage.MIN_RESTORE_PASSWORD_LENGTH,
            R.string.err_backup_password_too_short, EncryptedDocumentPackage.MIN_RESTORE_PASSWORD_LENGTH
        )
        val packages = files.filter { it.name.endsWith(".scanpro", ignoreCase = true) && !it.name.startsWith(BACKUP_INDEX_PREFIX) }
            .sortedWith(newestBackupFirst)
        userRequire(packages.isNotEmpty(), R.string.r7_restore_err_no_backup)
        var restoredCount = 0
        var skipped = 0
        var replaced = 0
        var failed = 0
        var toolResults = 0
        val folders = LinkedHashSet<String>()
        val handled = mutableListOf<HandledDocument>()
        var opened = false
        var wrongPassword: Exception? = null
        var tooBig: Exception? = null
        var noRoom = 0
        val queue = ArrayDeque(packages)
        // Not read yet, because the first few of their backup day had another password. They are read once any package opens.
        val putOff = mutableListOf<BackupFile>()
        val wrongPerDay = HashMap<String, Int>()
        var done = 0
        while (queue.isNotEmpty()) {
            val file = queue.removeFirst()
            val day = backupStamp(file.name).first
            if (!opened && (wrongPerDay[day] ?: 0) >= WRONG_PASSWORD_TRIES) {
                putOff += file
                continue
            }
            // The library's copy that this package replaced, for the Recycle bin once the new one is saved.
            var replacedId: String? = null
            try {
                val restored = encryptedPackages.importAny(file.uri, password.toCharArray())
                opened = true
                when (restored) {
                    is EncryptedDocumentPackage.RestoredDocument -> {
                        val earlier = handled.firstOrNull { sameDocument(it.title, it.createdAt, restored.title, restored.createdAt) }
                        if (earlier != null) {
                            // Another backup of a document this run has dealt with: already counted, and used only when it is
                            // newer after all (the names cannot tell when the phone's clock was changed between the backups).
                            val ownCopy = earlier.restoredId
                            if (ownCopy == null || restored.updatedAt <= earlier.updatedAt) restored.tempDir.deleteRecursively()
                            else {
                                earlier.restoredId = restoreDocument(restored).id
                                earlier.updatedAt = restored.updatedAt
                                replacedId = ownCopy
                            }
                        } else {
                            val existing = db.loadSummaries().firstOrNull { sameDocument(it.title, it.createdAt, restored.title, restored.createdAt) }
                            val restoredId = when {
                                existing == null -> restoreDocument(restored).id.also { restoredCount++ }
                                choice == DuplicateChoice.SKIP -> { restored.tempDir.deleteRecursively(); skipped++; null }
                                else -> restoreDocument(restored).id.also { replacedId = existing.id; replaced++ }
                            }
                            handled += HandledDocument(restored.title, restored.createdAt, restored.updatedAt, restoredId)
                        }
                    }
                    is EncryptedDocumentPackage.RestoredToolResults -> toolResults += restoreToolResults(restored).added
                    is EncryptedDocumentPackage.RestoredLibraryState -> { restored.tempDir.deleteRecursively(); folders += restored.listedFolders }
                    is EncryptedDocumentPackage.RestoredBackupIndex -> restored.tempDir.deleteRecursively()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (isOutOfSpace(error)) throw error
                if (refusedForSpace(error)) {
                    // Refused by the size check before the work. With no head-room left nothing else fits either.
                    if (StorageSpace.availableBytes(context.cacheDir) < StorageSpace.MARGIN_BYTES) throw error
                    if (tooBig == null) tooBig = error
                    noRoom++
                } else {
                    if ((error as? UserFacingException)?.messageRes == R.string.err_backup_wrong_password) {
                        if (wrongPassword == null) wrongPassword = error
                        wrongPerDay[day] = (wrongPerDay[day] ?: 0) + 1
                    }
                    failed++
                }
            }
            // Outside the catch: a failure here is not a file that could not be read.
            replacedId?.let { moveToTrash(it) }
            if (opened && putOff.isNotEmpty()) {
                queue.addAll(0, putOff)
                putOff.clear()
            }
            onProgress(++done, packages.size)
        }
        if (!opened) (wrongPassword ?: tooBig)?.let { throw it }
        FolderRestoreOutcome(restoredCount, skipped, replaced, failed, toolResults, folders.toList(), noRoom)
    }

    /** The app's own no-space message: an up-front size check, unless [isOutOfSpace] finds the system's error behind it. */
    private fun refusedForSpace(error: Exception): Boolean =
        (error as? UserFacingException)?.messageRes.let { it == R.string.err_backup_no_space || it == R.string.err_no_space }

    /**
     * Puts restored tool results into filesDir/tool_results. A file already there with the same bytes under the same name
     * or a numbered copy of it ("x (2).pdf", review B4) is not copied again, so restoring one backup twice adds nothing;
     * any other name clash gets " (2)", so nothing that is there is ever replaced. Each file is moved in under a hidden
     * name (renamed from the cache on the same disc, copied only when that fails: B5) and renamed when whole.
     */
    private fun restoreToolResults(restored: EncryptedDocumentPackage.RestoredToolResults): RestoreOutcome.ToolResults {
        val dir = File(context.filesDir, ToolResultsStore.DIR).apply { mkdirs() }
        // Listed once: a restore of thousands of files must not list the folder again for each one.
        val present = dir.list().orEmpty().toHashSet()
        val byUnnumbered = HashMap<String, MutableList<String>>()
        fun note(name: String) { present += name; byUnnumbered.getOrPut(unnumberedName(name)) { mutableListOf() } += name }
        present.toList().forEach(::note)
        var added = 0
        var alreadyThere = 0
        try {
            for (item in restored.files) {
                val copies = restoredCopies(byUnnumbered, present, item.name).map { File(dir, it) }
                if (copies.any { it.length() == item.file.length() && sameBytes(it, item.file) }) {
                    alreadyThere++
                    continue
                }
                val partial = File(dir, ".restoring_${UUID.randomUUID()}")
                try {
                    moveOrCopy(item.file, partial)
                    // B1: the name is claimed first (an empty file nobody else can take), then the whole file goes over
                    // that claim, so nothing that appears meanwhile can be replaced.
                    val target = ToolResultsStore.claimFreeName(dir, item.name)
                    var placed = false
                    try {
                        if (!partial.renameTo(target)) partial.copyTo(target, overwrite = true)
                        placed = true
                    } finally {
                        if (!placed) target.delete()
                    }
                    if (item.modifiedAt > 0) target.setLastModified(item.modifiedAt)
                    note(target.name)
                    added++
                } finally {
                    partial.delete()
                }
            }
        } finally {
            restored.tempDir.deleteRecursively()
        }
        return RestoreOutcome.ToolResults(added = added, alreadyThere = alreadyThere)
    }

    private fun sameBytes(a: File, b: File): Boolean {
        if (!a.isFile) return false
        if (a.length() != b.length()) return false
        a.inputStream().use { x ->
            b.inputStream().use { y ->
                val bx = ByteArray(64 * 1024)
                val by = ByteArray(64 * 1024)
                while (true) {
                    val n = x.readNBytesCompat(bx)
                    if (n != y.readNBytesCompat(by)) return false
                    if (n <= 0) return true
                    if (!bx.copyOf(n).contentEquals(by.copyOf(n))) return false
                }
            }
        }
    }

    /** Fills [buffer] as far as the stream allows; returns how many bytes were read (0 at the end). */
    private fun java.io.InputStream.readNBytesCompat(buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = read(buffer, total, buffer.size - total)
            if (read < 0) break
            total += read
        }
        return total
    }

    private fun restoreDocument(restored: EncryptedDocumentPackage.RestoredDocument): ScanDocument {
        val created = now()
        val id = UUID.randomUUID().toString()
        val folder = File(rootDir, id).apply { mkdirs() }
        ImportMarker.start(folder)
        val sourceDir = File(folder, "source").apply { mkdirs() }
        val renderedDir = File(folder, "rendered").apply { mkdirs() }
        return try {
            val pages = restored.pages.mapIndexed { index, restoredPage ->
                val pageId = UUID.randomUUID().toString()
                val sourceFile = File(sourceDir, "source_${index.toString().padStart(3, '0')}_$pageId.jpg")
                val renderedFile = File(renderedDir, "page_${index.toString().padStart(3, '0')}_$pageId.jpg")
                // Keep the original image and edit settings when the backup has them, so the restored page
                // stays editable. Older backups only hold the rendered page, which becomes the source.
                val original = restoredPage.sourceFile
                (original ?: restoredPage.file).copyTo(sourceFile, overwrite = true)
                restoredPage.file.copyTo(renderedFile, overwrite = true)
                val editable = original != null
                val annotations = if (editable) {
                    restoredPage.annotations.map { annotation ->
                        if (annotation.type != AnnotationType.SIGNATURE) annotation else {
                            val signatureDir = File(folder, "signatures").apply { mkdirs() }
                            val asset = File(signatureDir, "sig_${UUID.randomUUID()}.png")
                            File(annotation.assetPath).copyTo(asset, overwrite = true)
                            annotation.copy(assetPath = asset.absolutePath)
                        }
                    }
                } else emptyList()
                ScanPage(
                    id = pageId,
                    documentId = id,
                    position = index,
                    sourcePath = sourceFile.absolutePath,
                    imagePath = renderedFile.absolutePath,
                    ocrText = restoredPage.ocrText,
                    ocrEdited = restoredPage.ocrEdited,
                    ocrWords = restoredPage.ocrWords,
                    filter = if (editable) restoredPage.filter else PageFilter.ORIGINAL,
                    rotationDegrees = if (editable) restoredPage.rotationDegrees else 0,
                    crop = if (editable) restoredPage.crop else CropQuad.DEFAULT,
                    adjustments = if (editable) restoredPage.adjustments else PageAdjustments.DEFAULT,
                    annotations = annotations
                )
            }
            val pdf = File(folder, PDF_FILE_NAME)
            val doc = ScanDocument(
                id = id,
                // The same limits as every other way in: a damaged or crafted backup's title, folder or tags could
                // be megabytes long (F293). Dates from the backup when it has them, never in the future.
                title = restored.title.trim().takeWhole(MAX_TITLE_LENGTH).ifBlank { "Restored scan" },
                createdAt = restored.createdAt.takeIf { it in 1..created } ?: created,
                updatedAt = restored.updatedAt.takeIf { it in 1..created } ?: created,
                isFavorite = restored.favorite,
                pdfPath = pdf.absolutePath,
                pages = pages,
                sizeBytes = 0L,
                tags = restored.tags.map { it.trim().takeWhole(MAX_TAG_LENGTH) }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.take(MAX_TAGS),
                folderName = restored.folderName.trim().takeWhole(MAX_FOLDER_LENGTH),
                pdfQuality = restored.quality,
                pdfPageSize = restored.pageSize,
                searchablePdf = restored.searchablePdf,
                pageNumbers = restored.pageNumbers,
                scanMode = restored.scanMode,
                ocrScript = restored.ocrScript
            )
            // The value of the try block: the saved document. The marker goes only once the record is saved.
            // A restore is not an edit, so the document keeps the "last changed" date set above.
            regenerateAndSave(doc, touch = false).also { ImportMarker.finish(folder) }
        } catch (error: Throwable) {
            folder.deleteRecursively()
            throw EncryptedDocumentPackage.asUserFacing(error)
        } finally {
            restored.tempDir.deleteRecursively()
        }
    }

    private suspend fun createDocument(
        fallbackPdfUri: Uri?,
        imageUris: List<Uri>,
        quality: PdfQuality,
        autoTitle: Boolean,
        mode: ScanMode,
        crops: List<CropQuad?> = emptyList(),
        /** The look chosen for each page on the review screen; pages without one stay as photographed. */
        filters: List<PageFilter> = emptyList(),
        /** The review sliders for each page, when they were moved. */
        adjustments: List<PageAdjustments?> = emptyList(),
        /** Find the page in each photo, as the camera does, when no outline was given. */
        detectCrops: Boolean = false,
        /** Typed by the user; wins over the automatic title when it has any text. */
        userTitle: String? = null,
        /** Chosen by the user; the document is filed there (blank: no folder). */
        userFolder: String? = null,
        /** See [importImages]. */
        onPage: (suspend (page: Int, of: Int) -> Unit)? = null,
        /** See [importImages]. */
        deferText: Boolean = false,
        /** See [importImages]. */
        onPagesSkipped: ((Int) -> Unit)? = null,
        /** See [importImages]. */
        onTextFailure: ((TextFailure) -> Unit)? = null
    ): ScanDocument {
        val defaultScript = settings.defaultOcrScript.first()
        val created = now()
        val id = UUID.randomUUID().toString()
        val folder = File(rootDir, id).apply { mkdirs() }
        ImportMarker.start(folder)
        val sourceDir = File(folder, "source").apply { mkdirs() }
        val renderedDir = File(folder, "rendered").apply { mkdirs() }
        val pdf = File(folder, PDF_FILE_NAME)

        try {
            // Read once, not once per page.
            val startingAdjustments = settings.newPageAdjustments()
            val pages = mutableListOf<ScanPage>()
            var skipped = 0
            var firstFailure: Throwable? = null
            var textFailure: TextFailure? = null
            coroutineScope {
                // Pages being drawn, oldest first: one, or two when the phone has room (F1031).
                val underway = ArrayDeque<Triple<File, File, Deferred<Result<ScanPage>>>>()
                var hdUnderway = false
                suspend fun finishUntil(left: Int) {
                    while (underway.size > left) {
                        val (source, rendered, work) = underway.removeFirst()
                        val result = work.await()
                        // Counted over the pages kept, so a skipped photo leaves no gap in the order.
                        result.onSuccess { pages += it.copy(position = pages.size) }.onFailure { error ->
                            // One photo Android cannot decode (S2) must not fail the whole scan, for ever on Retry. Anything that
                            // may pass (out of memory, a read error, a stop, a full phone) still fails the scan, so it is retried
                            // and stays under "Unsaved scans" with every page (review batch 3, M1).
                            if (!isUnreadablePhoto(error)) throw error
                            SafeLog.w("ScanProImport", "Skipped an unreadable photo", error)
                            rendered.delete()
                            // No page points at it, so it would only sit in the folder unseen.
                            source.delete()
                            skipped++
                            if (firstFailure == null) firstFailure = error
                        }
                    }
                }
                imageUris.forEachIndexed { index, uri ->
                    coroutineContext.ensureActive()
                    // Text read page by page, or outlines still to be found: one at a time, as those steps share one reader.
                    val mayBeTwo = deferText && !detectCrops && twoPagesAtOnce(false)
                    finishUntil(if (mayBeTwo) 1 else 0)
                    onPage?.invoke(index + 1, imageUris.size)
                    val pageId = UUID.randomUUID().toString()
                    val source = File(sourceDir, "source_${index.toString().padStart(3, '0')}_$pageId.jpg")
                    val rendered = File(renderedDir, "page_${index.toString().padStart(3, '0')}_$pageId.jpg")
                    val copied = try {
                        copyUri(uri, source)
                        // Mirrored orientations (2, 4, 5, 7) are baked into the pixels: the page pipeline only reads the turn.
                        Result.success(ImageProcessor.bakeMirroredOrientation(source))
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Throwable) {
                        Result.failure(error)
                    }
                    val hd = mayBeTwo && ImageProcessor.isHdPhoto(source)
                    // An HD page beside another needs more room than two ordinary ones.
                    if (underway.isNotEmpty() && (hd || hdUnderway) && !twoPagesAtOnce(true)) finishUntil(0)
                    hdUnderway = hd
                    val work = async {
                        try {
                            copied.getOrThrow()
                            val crop = crops.getOrNull(index)
                                ?: if (detectCrops) runCatching { OpenCvScanProcessor.detectCrop(source, OpenCvScanProcessor.minAreaFor(mode), mode) }.getOrDefault(CropQuad.DEFAULT)
                                else CropQuad.DEFAULT
                            Result.success(renderAndOcr(
                                script = defaultScript,
                                // Deferred: the page is drawn now and read later, so the document exists as soon as the PDF does.
                                runOcr = !deferText,
                                onTextFailure = { error ->
                                    // The first cause, except that a model still downloading wins: only that one is worth waiting for.
                                    val cause = textFailureOf(error)
                                    if (textFailure == null || cause == TextFailure.MODEL_NOT_READY) textFailure = cause
                                },
                                page = ScanPage(
                                    id = pageId,
                                    documentId = id,
                                    position = index,
                                    sourcePath = source.absolutePath,
                                    imagePath = rendered.absolutePath,
                                    // The original stays untouched; the crop is an instruction that can be widened later.
                                    crop = crop,
                                    filter = filters.getOrNull(index) ?: PageFilter.ORIGINAL,
                                    adjustments = adjustments.getOrNull(index)?.normalized() ?: startingAdjustments
                                )
                            ))
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Throwable) {
                            Result.failure(error)
                        }
                    }
                    underway += Triple(source, rendered, work)
                }
                finishUntil(0)
            }
            // Every photo failed: nothing to save, so the scan fails as before and stays under "Unsaved scans".
            if (pages.isEmpty() && skipped > 0) throw firstFailure ?: IllegalStateException("no readable photo")
            if (skipped > 0) onPagesSkipped?.invoke(skipped)

            if (pages.isEmpty()) {
                // A document without pages can't be opened or edited. When the fallback scanner returned only a
                // PDF, import that instead: it renders a page per PDF page like any other PDF import.
                folder.deleteRecursively()
                if (fallbackPdfUri != null) return importPdf(fallbackPdfUri, quality, autoTitle)
                userError(R.string.err_no_scan_pages_returned)
            }
            // One past the last page: every page is done and the PDF is being made.
            onPage?.invoke(imageUris.size + 1, imageUris.size)
            (pdfWriter ?: { p, d, q -> PdfExporter.export(p, d, q, PdfPageSize.A4, searchable = true, pageNumbers = false) })(pages, pdf, quality)

            val allText = pages.joinToString("\n", transform = ScanPage::ocrText)
            // The typed name (or the one the review showed) wins; otherwise the naming rule, from every page's text.
            val typedTitle = userTitle?.trim()?.takeIf { it.isNotEmpty() }?.takeWhole(MAX_TITLE_LENGTH)
            val pattern = settings.namePattern.first()
            // Deferred, the text is not there yet: the date-based name stands in and is replaced once the text is read.
            val title = typedTitle ?: newScanTitle(pattern, autoTitle, allText, mode, created)
            val doc = ScanDocument(
                id = id,
                title = title,
                createdAt = created,
                updatedAt = created,
                pdfPath = pdf.absolutePath,
                pages = pages,
                sizeBytes = pdf.length(),
                pdfQuality = quality,
                searchablePdf = pages.isNotEmpty(),
                scanMode = mode,
                ocrScript = defaultScript,
                folderName = userFolder?.trim().orEmpty().takeWhole(80)
            )
            // Before the record, so a document is never listed without the note that its text is still to be read.
            // The same note when the text was to be read now but its model is still downloading: it is read once that arrives.
            if (deferText || textFailure == TextFailure.MODEL_NOT_READY) TextPending.write(folder, TextPending(title, rename = typedTitle == null && titleReadsPageText(autoTitle, pattern), autoTitle = autoTitle))
            db.saveDocument(doc)
            ImportMarker.finish(folder)
            textFailure?.let { onTextFailure?.invoke(it) }
            return doc
        } catch (error: Throwable) {
            folder.deleteRecursively()
            throw error
        }
    }

    /**
     * Whether a failure on one photo of a scan means that photo cannot be decoded at all (a damaged or unsupported file),
     * the only case in which the scan is saved without it. Out of memory, read errors, a stop or a full phone may pass on
     * a retry, so they fail the scan instead and no page is lost (review batch 3, M1).
     */
    internal fun isUnreadablePhoto(error: Throwable): Boolean =
        error is UserFacingException && error.messageRes == R.string.err_could_not_decode_image

    /** Whether [documentId] was saved before its text was read and is still waiting for [finishScanText]. */
    fun hasPendingText(documentId: String): Boolean = TextPending.read(File(rootDir, documentId)) != null

    /** Stops waiting for the text of [documentId] (the work gave up); the pages stay as saved and "Run OCR again" reads them. */
    fun giveUpPendingText(documentId: String) = TextPending.clear(File(rootDir, documentId))

    /**
     * The second step of a scan saved with [deferText]: reads the text of every page, then saves it into the document as it
     * is now (a rename, folder move or edit made meanwhile stays, and a page redrawn meanwhile keeps its own result),
     * replaces the date-based name with the one the text gives only if nobody changed the name since, and rewrites the PDF
     * with its text layer (built beside the old file and renamed over it, so there is never a half-written PDF).
     * The document is complete and shareable throughout; a failure here never touches it. Returns how many pages could not
     * be read (0 when done); those are left for another try. One document at a time, so reading never adds to the memory
     * of another read.
     */
    suspend fun finishScanText(documentId: String): Int = readScanText(documentId).failed

    /**
     * [finishScanText] with the reason pages could not be read, so the work can tell a model that is still downloading or
     * missing Play services (waited for, or reported at once) from an ordinary failure. The text read so far is saved
     * every [TEXT_CHECKPOINT_PAGES] pages, so a stop (the job time limit, the app killed) keeps those pages and the next
     * run carries on from the first page without text. The name is replaced only by the last save of a run that read every page.
     */
    internal suspend fun readScanText(documentId: String): TextReadResult = withContext(Dispatchers.IO) {
        val folder = File(rootDir, documentId)
        val pending = TextPending.read(folder) ?: return@withContext TextReadResult(0)
        textReading.withLock {
            val doc = db.loadDocument(documentId)
            if (doc == null) {
                TextPending.clear(folder)
                return@withLock TextReadResult(0)
            }
            val pattern = settings.namePattern.first()
            var changes = mutableListOf<DocumentStore.PageChange>()
            var failed = 0
            var modelNotReady = false
            var needsPlayServices = false
            var playServicesOff = false
            var saved = false

            /** Saves [changes] into the document as it is now; [rename] also gives it the name the text suggests. Returns false if the document is gone. */
            fun save(rename: Boolean): Boolean {
                val byId = changes.associateBy { it.snapshot.id }
                try {
                    val commit = store.commitPages(documentId, changes) { current ->
                        if (!rename || !pending.rename || current.title != pending.title) return@commitPages current
                        val allText = current.pages.sortedBy { it.position }.joinToString("\n") { byId[it.id]?.updated?.ocrText ?: it.ocrText }
                        current.copy(title = newScanTitle(pattern, pending.autoTitle, allText, current.scanMode, current.createdAt))
                    }
                    // A page drawn anew while it was read (signed, filtered) keeps none of this text. Still without any, it is read
                    // again by the next try; the scan counted as done, and the page had no text for good (F965).
                    failed += commit.saved.pages.count { it.id in commit.dropped && it.ocrText.isBlank() && !it.ocrEdited }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (db.loadDocument(documentId) != null) throw error
                    TextPending.clear(folder)
                    return false
                }
                saved = true
                changes = mutableListOf()
                return true
            }

            for (page in doc.pages.sortedBy { it.position }) {
                coroutineContext.ensureActive()
                // Text already there (read by an edit meanwhile, corrected by the user, or saved by an earlier run) is never replaced.
                if (page.ocrEdited || page.ocrText.isNotBlank()) continue
                val read = try {
                    store.ocr.recognizeDetailed(File(page.imagePath), doc.ocrScript)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    when (textFailureOf(error)) {
                        TextFailure.MODEL_NOT_READY -> modelNotReady = true
                        TextFailure.NO_PLAY_SERVICES -> needsPlayServices = true
                        TextFailure.PLAY_SERVICES_OFF -> playServicesOff = true
                        TextFailure.OTHER -> Unit
                    }
                    null
                }
                // The same model serves every page: when it is not there (or Play services is), the rest would fail too.
                if (modelNotReady || needsPlayServices || playServicesOff) { failed++; break }
                when {
                    read == null -> failed++
                    read.text.isNotBlank() || read.words.isNotEmpty() -> {
                        changes += DocumentStore.PageChange(page, page.copy(ocrText = read.text, ocrWords = read.words), imageEdit = false)
                        if (changes.size >= TEXT_CHECKPOINT_PAGES && !save(rename = false)) return@withLock TextReadResult(0)
                    }
                }
            }
            // The last save also renames. It runs with nothing new to save when earlier saves (of this run, or of one that
            // was stopped) took every page, so the name is still replaced by the one the text gives.
            val nameStillToGive = pending.rename && failed == 0 && doc.title == pending.title && doc.pages.any { it.ocrText.isNotBlank() }
            if (changes.isNotEmpty() || (saved && pending.rename) || nameStillToGive) {
                if (!save(rename = true)) return@withLock TextReadResult(0)
            }
            if (saved) {
                // The text layer: the commit marked the old PDF out of date; build the new one beside it and rename it into place.
                runCatching { store.ensurePdfNow(documentId) }
            }
            if (failed == 0) TextPending.clear(folder)
            TextReadResult(failed, modelNotReady, needsPlayServices, playServicesOff)
        }
    }

    private companion object {
        val textReading = kotlinx.coroutines.sync.Mutex()
    }
}

/** Pages whose text is saved at once, then again every this many pages (see [DocumentImporter.readScanText]). */
internal const val TEXT_CHECKPOINT_PAGES = 5

/** How the text of a saved scan was read: [failed] pages could not be read, and whether the cause was the model or Play services (missing, or only turned off or out of date). */
internal class TextReadResult(
    val failed: Int,
    val modelNotReady: Boolean = false,
    val needsPlayServices: Boolean = false,
    val playServicesOff: Boolean = false
)

/** Why a page's text could not be read; see [textFailureOf]. */
enum class TextFailure { MODEL_NOT_READY, NO_PLAY_SERVICES, PLAY_SERVICES_OFF, OTHER }

/** What a failed read of one page says about the cause, looking through wrapped errors. */
internal fun textFailureOf(error: Throwable): TextFailure {
    val messages = generateSequence(error) { it.cause }.filterIsInstance<com.example.scanpro.core.text.UserFacingException>().map { it.messageRes }.toList()
    return when {
        R.string.msg_ocr_needs_play_services in messages -> TextFailure.NO_PLAY_SERVICES
        R.string.msg_ocr_play_services_off in messages -> TextFailure.PLAY_SERVICES_OFF
        R.string.msg_ocr_model_downloading in messages -> TextFailure.MODEL_NOT_READY
        else -> TextFailure.OTHER
    }
}

/**
 * The note in a document's folder from the moment a scan is saved before its text is read until the text is saved: the
 * name the document was given ([title]) and whether the text may replace it ([rename]: false when the user chose it).
 */
internal class TextPending(val title: String, val rename: Boolean, val autoTitle: Boolean) {
    companion object {
        const val NAME = ".text_pending"
        fun write(folder: File, note: TextPending) {
            val json = org.json.JSONObject().put("title", note.title).put("rename", note.rename).put("autoTitle", note.autoTitle)
            File(folder, NAME).writeText(json.toString())
        }
        fun read(folder: File): TextPending? {
            val file = File(folder, NAME).takeIf { it.isFile } ?: return null
            return runCatching {
                val json = org.json.JSONObject(file.readText())
                TextPending(json.getString("title"), json.optBoolean("rename", false), json.optBoolean("autoTitle", true))
            }.getOrElse { TextPending("", rename = false, autoTitle = true) }
        }
        fun clear(folder: File) { File(folder, NAME).delete() }
    }
}

/** H12: one file in a backup folder, as the folder lists it (nothing is read from it yet). */
data class BackupFile(val uri: Uri, val name: String, val size: Long)

private val BACKUP_STAMP = Regex("""_(\d{4}-\d{2}-\d{2})(?: ?\((\d+)\))?\.scanpro$""", RegexOption.IGNORE_CASE)

/**
 * The day in a backup file's name, and the number the folder added when that name was already taken that day
 * ("Lease_2026-12-24 (1).scanpro"); an empty day when the name has none.
 */
internal fun backupStamp(name: String): Pair<String, Int> {
    val match = BACKUP_STAMP.find(name) ?: return "" to 0
    return match.groupValues[1] to (match.groupValues[2].toIntOrNull() ?: 0)
}

/** Backup files of the latest run first; files without a day in their name last. */
internal val newestBackupFirst: Comparator<BackupFile> =
    compareByDescending<BackupFile> { backupStamp(it.name).first }.thenByDescending { backupStamp(it.name).second }

/** How many packages of one backup day a folder restore tries with a password that has opened nothing yet. */
private const val WRONG_PASSWORD_TRIES = 3

/** A document a folder restore has dealt with; [restoredId] is null when the library's own copy was kept. */
private class HandledDocument(val title: String, val createdAt: Long, var updatedAt: Long, var restoredId: String?)

/** H12: what to do with a backed-up document that is already in the library. */
enum class DuplicateChoice { SKIP, REPLACE }

/**
 * H12: a backup folder before it is restored. [files] are its packages (the summary left out) and [bytes] their size.
 * [createdAt], [documents] and [duplicates] come from the backup's summary; 0, -1 and -1 when it has none (a backup
 * made before the summary existed), in which case the counts are given after the restore.
 */
data class BackupPreview(val files: List<BackupFile>, val bytes: Long, val createdAt: Long, val documents: Int, val duplicates: Int) {
    val hasSummary: Boolean get() = documents >= 0
}

/** H12: what a folder restore did, counted, for the message at the end. [noRoom] packages were too big for the free space. */
data class FolderRestoreOutcome(
    val restored: Int,
    val skippedDuplicates: Int,
    val replaced: Int,
    val failed: Int,
    val toolResults: Int,
    val folders: List<String>,
    val noRoom: Int = 0
)

/**
 * H12: the same document in the library and in a backup: the same name (ignoring case and spaces at the ends) and made
 * at the same moment. A restore keeps the date a document was made, so restoring one backup twice finds them all.
 */
internal fun sameDocument(titleA: String, createdA: Long, titleB: String, createdB: Long): Boolean =
    createdA > 0 && createdA == createdB && titleA.trim().equals(titleB.trim(), ignoreCase = true)

/** What Restore brought back: a document, or (U32) files the tools had made. */
sealed interface RestoreOutcome {
    data class Document(val document: ScanDocument) : RestoreOutcome
    /** [added] files put back; [alreadyThere] were on the phone already, byte for byte, and were not copied again. */
    data class ToolResults(val added: Int, val alreadyThere: Int) : RestoreOutcome
    /** The folder names of a library-state package; the caller lists the ones that are new. */
    data class Folders(val names: List<String>) : RestoreOutcome
}

/**
 * The name a numbered copy made by [ToolResultsStore.freeName] for a clash was made from: "Report (2).pdf" becomes
 * "Report.pdf"; any other name is returned as it is.
 */
internal fun unnumberedName(name: String): String {
    val base = name.substringBeforeLast('.')
    val extension = name.substringAfterLast('.', "").let { if (it.isEmpty() || it == name) "" else ".$it" }
    val match = NUMBERED_COPY.matchEntire(base) ?: return name
    return match.groupValues[1] + extension
}

private val NUMBERED_COPY = Regex("(.+) \\(([2-9]|[1-9][0-9]+)\\)")

/**
 * Where a restored tool result called [name] may already be among the file names [byUnnumbered] (grouped by
 * [unnumberedName]): [name] itself and the numbered copies a clash made ("Report (2).pdf", "Report (3).pdf"), so a backup
 * restored again finds the copy an earlier restore put beside a different file of that name (review B4).
 */
internal fun restoredCopies(byUnnumbered: Map<String, Collection<String>>, present: Set<String>, name: String): List<String> =
    (listOfNotNull(name.takeIf { it in present }) + byUnnumbered[name].orEmpty()).distinct()

/**
 * Moves [from] to [to] with a rename (the cache and the app's files are on the same disc, so a large restore does not
 * need its space twice: review B5), and copies it when the rename fails. [rename] is for tests.
 */
internal fun moveOrCopy(from: File, to: File, rename: (File, File) -> Boolean = { a, b -> a.renameTo(b) }) {
    if (!rename(from, to)) from.copyTo(to)
}

/** A document title from the PDF's file name: without ".pdf", on one line, as long as a title may be; null when nothing is left. */
internal fun importedPdfTitle(fileName: String): String? =
    fileName.replace(Regex("\\s+"), " ").trim().replace(Regex("\\.pdf$", RegexOption.IGNORE_CASE), "").trim()
        .takeWhole(MAX_TITLE_LENGTH).takeIf { it.isNotBlank() }
