package com.example.scanpro.core.ui

import com.example.scanpro.core.util.COPY_BUFFER
import com.example.scanpro.core.util.FileLimits
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.core.util.findActivity
import android.app.Activity
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.outOfSpaceMessageRes
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.example.scanpro.R
import com.example.scanpro.core.util.MimeTypes
import com.example.scanpro.data.DEFAULT_TRASH_RETENTION_DAYS
import com.example.scanpro.model.ScanDocument
import java.io.File
import kotlinx.coroutines.launch
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalDensity
import com.example.scanpro.core.util.fileSafeName
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Every document's PDF is stored as "document.pdf", and the receiving app names the attachment after the
 * file. So a copy named after the title is made in the shareable export cache first, off the main thread.
 * A copy that fails (a full phone) is thrown, and no copies are left behind.
 */
private fun namedPdfCopies(context: Context, documents: List<ScanDocument>, copyFile: (File, File) -> Unit): List<File> =
    inShareFolder(context) { exports ->
        val used = HashSet<String>()
        documents.mapNotNull { document ->
            val source = File(document.pdfPath)
            if (!source.isFile) return@mapNotNull null
            var name = "${fileSafeName(document.title)}.pdf"
            var n = 2
            while (!used.add(name.lowercase())) { name = "${fileSafeName(document.title)} ($n).pdf"; n++ }
            File(exports, name).also { copyFile(source, it) }
        }
    }

/**
 * A folder of its own for one share, under the shareable export cache (F293). Copies used to share one name per title
 * and were overwritten in place by the next share: an app still reading the first (an upload, a draft) then got the
 * other file or a half-written one. Folders older than a day are removed here.
 */
private fun shareFolder(context: Context): File {
    val exports = File(context.cacheDir, "exports").apply { mkdirs() }
    val dayAgo = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
    exports.listFiles { f -> f.isDirectory && f.name.startsWith("share_") && f.lastModified() < dayAgo }
        ?.forEach { it.deleteRecursively() }
    return File(exports, "share_${UUID.randomUUID()}").apply { mkdirs() }
}

/** Runs [block] with a new [shareFolder], and removes the folder if it fails: half a share must not keep a full phone full. */
private inline fun <T> inShareFolder(context: Context, block: (File) -> T): T {
    val folder = shareFolder(context)
    try {
        return block(folder)
    } catch (error: Throwable) {
        folder.deleteRecursively()
        throw error
    }
}

/** Says why the copies for a share could not be made: a full phone in plain words, else [otherwise]. */
private fun showShareError(context: Context, error: Throwable, otherwise: Int) {
    val reason = outOfSpaceMessageRes(error)
    Toast.makeText(context, context.getString(reason ?: otherwise), if (reason != null) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
}

private val copyOver: (File, File) -> Unit = { source, target -> source.copyTo(target, overwrite = true) }

fun sharePdf(context: Context, document: ScanDocument) = sharePdfs(context, listOf(document))

fun sharePdfs(context: Context, documents: List<ScanDocument>) = sharePdfs(context, documents, copyOver)

/** [copyFile] is there for tests, which make it fail. */
internal fun sharePdfs(context: Context, documents: List<ScanDocument>, copyFile: (File, File) -> Unit) {
    CoroutineScope(Dispatchers.Main.immediate).launch {
        val notAvailable = if (documents.size == 1) R.string.core_pdf_not_available_yet else R.string.core_no_pdfs_to_share
        val files = try {
            withContext(Dispatchers.IO) { namedPdfCopies(context, documents, copyFile) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            showShareError(context, error, notAvailable)
            return@launch
        }
        if (files.isEmpty()) {
            Toast.makeText(context, context.getString(notAvailable), Toast.LENGTH_SHORT).show()
            return@launch
        }
        val uris = files.map { FileProvider.getUriForFile(context, "${context.packageName}.files", it) }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = MimeTypes.PDF
                putExtra(Intent.EXTRA_STREAM, uris.single())
                putExtra(Intent.EXTRA_TITLE, files.single().name)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = MimeTypes.PDF
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
        }
        intent.grantReadTo(uris)
        context.startActivity(Intent.createChooser(intent, context.getString(if (uris.size == 1) R.string.core_share_pdf else R.string.core_share_pdfs)))
    }
}

/**
 * Shares the document's pages as JPGs named [title]: the name the user just typed in the saved sheet, which may not have
 * reached [document] yet (the rename is saved in the background), so the old name was used (after-scan audit, 2026-12-16).
 */
fun shareImages(context: Context, document: ScanDocument, title: String = document.title) =
    shareImages(context, document, title, copyOver)

/** [copyFile] is there for tests, which make it fail. */
internal fun shareImages(context: Context, document: ScanDocument, title: String, copyFile: (File, File) -> Unit) {
    CoroutineScope(Dispatchers.Main.immediate).launch {
        val uris = try {
            withContext(Dispatchers.IO) {
                ArrayList(copyPagesForShare(context, document, title, copyFile).mapNotNull { copy ->
                    runCatching { FileProvider.getUriForFile(context, "${context.packageName}.files", copy) }.getOrNull()
                })
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            showShareError(context, error, R.string.core_jpg_not_available)
            return@launch
        }
        if (uris.isEmpty()) {
            Toast.makeText(context, context.getString(R.string.core_jpg_not_available), Toast.LENGTH_SHORT).show()
            return@launch
        }
        val single = uris.size == 1
        val intent = Intent(if (single) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/jpeg"
            if (single) putExtra(Intent.EXTRA_STREAM, uris.first())
            else putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        intent.grantReadTo(uris)
        context.startActivity(Intent.createChooser(intent, context.getString(if (single) R.string.core_share_jpg else R.string.core_share_jpg_pages)))
    }
}

/**
 * Copies of the document's page pictures named after [title], in a folder of this share's own (F293): the live page files
 * were shared, with names like page_000_<id>.jpg, and a later edit or page delete changed or removed what was being read.
 * A blank [title] uses the document's own. Pages whose picture is missing are left out. A copy that fails (a
 * full phone) is thrown and no copies are left behind: a share with pages missing must not pass for the whole document.
 */
internal fun copyPagesForShare(
    context: Context, document: ScanDocument, title: String, copyFile: (File, File) -> Unit = copyOver
): List<File> = inShareFolder(context) { folder ->
    val base = fileSafeName(title.ifBlank { document.title })
    val pages = document.pages.sortedBy { it.position }.filter { File(it.imagePath).isFile }
    pages.mapIndexed { index, page ->
        val name = if (pages.size == 1) "$base.jpg" else "$base - ${index + 1}.jpg"
        File(folder, name).also { copyFile(File(page.imagePath), it) }
    }
}

/**
 * Text longer than this is not put in an intent extra or on the clipboard. Strings cross the binder as UTF-16, and a
 * transaction over about 1 MB throws TransactionTooLargeException, so a long OCR'd book would close the app.
 */
internal const val MAX_INLINE_TEXT_CHARS = 100_000

fun shareOcrText(context: Context, document: ScanDocument) = shareOcrText(context, document) { file, text -> file.writeText(text) }

/** [writeText] is there for tests, which make it fail. */
internal fun shareOcrText(context: Context, document: ScanDocument, writeText: (File, String) -> Unit) {
    val text = document.ocrText
    if (text.isBlank()) {
        Toast.makeText(context, context.getString(R.string.core_no_text_to_share), Toast.LENGTH_SHORT).show()
        return
    }
    val chooserTitle = context.getString(R.string.core_share_recognized_text)
    if (text.length > MAX_INLINE_TEXT_CHARS) {
        // Too long for an extra: share it as a .txt file in the export cache instead (a few MB at most).
        val file = try {
            inShareFolder(context) { folder -> File(folder, "${fileSafeName(document.title)}.txt").also { writeText(it, text) } }
        } catch (error: Throwable) {
            showShareError(context, error, R.string.core_no_app_can_share)
            return
        }
        shareFile(context, file.path, "text/plain", chooserTitle)
        return
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, document.title)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    try {
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    } catch (_: RuntimeException) {
        Toast.makeText(context, context.getString(R.string.core_no_app_can_share), Toast.LENGTH_SHORT).show()
    }
}

fun openPdf(context: Context, document: ScanDocument) {
    val file = File(document.pdfPath)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, MimeTypes.PDF)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, context.getString(R.string.core_install_pdf_viewer), Toast.LENGTH_LONG).show()
    }
}

/**
 * A text clip marked sensitive: scans and codes often hold IDs, account numbers and Wi-Fi passwords, so Android 13+
 * keeps the words out of its clipboard preview.
 */
fun sensitiveClip(label: String, text: String): ClipData = ClipData.newPlainText(label, text).apply {
    description.extras = PersistableBundle().apply {
        putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
    }
}

fun copyText(context: Context, text: String) {
    if (text.length > MAX_INLINE_TEXT_CHARS) {
        Toast.makeText(context, context.getString(R.string.core_text_too_long_to_copy), Toast.LENGTH_LONG).show()
        return
    }
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = sensitiveClip(context.getString(R.string.core_clip_recognized_text), text)
    val copied = try {
        clipboard.setPrimaryClip(clip)
        true
    } catch (_: RuntimeException) {
        false
    }
    Toast.makeText(context, context.getString(if (copied) R.string.core_text_copied else R.string.core_text_too_long_to_copy), Toast.LENGTH_SHORT).show()
}

fun pagesLabel(context: Context, count: Int): String = context.resources.getQuantityString(R.plurals.core_pages, count, count)

/**
 * Bytes in the "kB" that [formatBytes] shows: the system formatter is decimal from Android 8 (API 26) and binary
 * before. A typed target must use the same unit, or "170 KB" is rejected for a file the dialog calls 171 kB.
 */
fun displayedKiloByte(): Double = if (Build.VERSION.SDK_INT >= 26) 1000.0 else 1024.0

/** How long a trashed document has left before it is deleted for good, in the largest whole unit. */
sealed class TrashCountdown(val isUrgent: Boolean) {
    object Soon : TrashCountdown(isUrgent = true)
    data class Days(val days: Int) : TrashCountdown(isUrgent = false)
    data class Hours(val hours: Int) : TrashCountdown(isUrgent = true)
    data class Minutes(val minutes: Int) : TrashCountdown(isUrgent = true)
}

/** Pure part of [formatTrashCountdown], without resources, so it stays testable in a plain JUnit test. */
fun trashCountdown(
    trashedAt: Long,
    nowMs: Long = System.currentTimeMillis(),
    retentionDays: Int = DEFAULT_TRASH_RETENTION_DAYS
): TrashCountdown {
    val retentionMs = retentionDays * 24L * 60L * 60L * 1000L
    val expirationMs = trashedAt + retentionMs
    val remainingMs = expirationMs - nowMs

    if (remainingMs <= 0) return TrashCountdown.Soon

    val hourMs = 60L * 60L * 1000L
    val dayMs = 24L * hourMs
    val minMs = 60L * 1000L

    return when {
        remainingMs >= dayMs -> TrashCountdown.Days(ceil(remainingMs.toDouble() / dayMs.toDouble()).toInt().coerceAtLeast(1))
        remainingMs >= hourMs -> TrashCountdown.Hours(ceil(remainingMs.toDouble() / hourMs.toDouble()).toInt().coerceAtLeast(1))
        remainingMs >= minMs -> TrashCountdown.Minutes(ceil(remainingMs.toDouble() / minMs.toDouble()).toInt().coerceAtLeast(1))
        else -> TrashCountdown.Soon
    }
}

fun formatTrashCountdown(
    context: Context,
    trashedAt: Long,
    nowMs: Long = System.currentTimeMillis(),
    retentionDays: Int = DEFAULT_TRASH_RETENTION_DAYS
): Pair<String, Boolean> {
    val countdown = trashCountdown(trashedAt, nowMs, retentionDays)
    val resources = context.resources
    val text = when (countdown) {
        TrashCountdown.Soon -> context.getString(R.string.core_trash_auto_deletes_soon)
        is TrashCountdown.Days -> resources.getQuantityString(R.plurals.core_trash_auto_deletes_days, countdown.days, countdown.days)
        is TrashCountdown.Hours -> resources.getQuantityString(R.plurals.core_trash_auto_deletes_hours, countdown.hours, countdown.hours)
        is TrashCountdown.Minutes -> resources.getQuantityString(R.plurals.core_trash_auto_deletes_minutes, countdown.minutes, countdown.minutes)
    }
    return Pair(text, countdown.isUrgent)
}

/**
 * Opens [path] in another app ("Open with"), as a result's Open button should: a share sheet would offer people to
 * send it to instead. Falls back to sharing if the chooser itself cannot start.
 */
fun openFile(context: Context, path: String, mimeType: String, chooserTitle: String) {
    val file = File(path)
    if (!file.isFile) {
        Toast.makeText(context, context.getString(R.string.core_export_file_missing), Toast.LENGTH_SHORT).show()
        return
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val view = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    // The chooser lists the apps that can open it (asking the package manager first would need <queries> on Android 11+).
    try {
        context.startActivity(Intent.createChooser(view, chooserTitle).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (_: ActivityNotFoundException) {
        shareFile(context, path, mimeType, chooserTitle)
    }
}

fun shareFile(context: Context, path: String, mimeType: String, chooserTitle: String, extraPaths: List<String> = emptyList()) {
    val files = (listOf(path) + extraPaths).map(::File).filter { it.isFile }
    if (files.isEmpty()) {
        Toast.makeText(context, context.getString(R.string.core_export_file_missing), Toast.LENGTH_SHORT).show()
        return
    }
    val uris = files.map { FileProvider.getUriForFile(context, "${context.packageName}.files", it) }
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uris.single())
            putExtra(Intent.EXTRA_TITLE, files.single().name)
        }
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = mimeType
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
    }
    intent.grantReadTo(uris)
    try {
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    } catch (_: android.content.ActivityNotFoundException) {
        Toast.makeText(context, context.getString(R.string.core_no_app_can_share), Toast.LENGTH_SHORT).show()
    }
}

/**
 * Lets the share sheet itself, and the app picked in it, read [uris]. The links also go in the clip data: some
 * system share sheets read the files for their previews from there and are refused ("requires the provider be
 * exported, or grantUriPermission()") when only the extras carry them.
 */
private fun Intent.grantReadTo(uris: List<Uri>) {
    if (uris.isNotEmpty()) {
        clipData = ClipData.newRawUri(null, uris.first()).also { clip -> uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) } }
    }
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

/** Shares a content link ScanPro can read, such as a PDF picked from another app, passing on read access. */
fun shareUri(context: Context, uri: Uri, mimeType: String, chooserTitle: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(chooserTitle, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, context.getString(R.string.core_no_app_can_share), Toast.LENGTH_SHORT).show()
    }
}

/**
 * Hands the file straight to the Google Drive app's "Save to Drive" screen. Returns false when Drive isn't
 * installed, so the caller can fall back to the system file picker (which also lists Drive, Dropbox, OneDrive…).
 * Nothing leaves the device unless the user confirms the upload in Drive.
 */
fun saveToGoogleDrive(context: Context, path: String, mimeType: String, title: String = File(path).name): Boolean {
    val file = File(path)
    if (!file.isFile) {
        Toast.makeText(context, context.getString(R.string.core_export_file_missing), Toast.LENGTH_SHORT).show()
        return true
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        setPackage(GOOGLE_DRIVE_PACKAGE)
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TITLE, title)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

private const val GOOGLE_DRIVE_PACKAGE = "com.google.android.apps.docs"

fun printPdf(context: Context, document: ScanDocument) = printPdfFile(context, File(document.pdfPath), document.title)

/** Hands a PDF on disk to the system print dialog, which also offers "Save as PDF". */
fun printPdfFile(context: Context, file: File, title: String) {
    if (!file.exists()) {
        Toast.makeText(context, context.getString(R.string.core_pdf_not_found), Toast.LENGTH_SHORT).show()
        return
    }
    val activity = context.findActivity() ?: (context as? Activity)
    if (activity == null) {
        Toast.makeText(context, context.getString(R.string.print_err_failed), Toast.LENGTH_SHORT).show()
        return
    }
    val manager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager
    if (manager == null) {
        Toast.makeText(context, context.getString(R.string.print_err_failed), Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        manager.print(
            title,
            PdfFilePrintAdapter(file),
            PrintAttributes.Builder().build()
        )
    }.onFailure {
        Toast.makeText(context, context.getString(R.string.print_err_failed), Toast.LENGTH_SHORT).show()
    }
}

/**
 * Copies each of [files] into the folder [tree] (a tree link from the system folder picker) under its own name; the provider
 * numbers a name already taken rather than replacing it. Returns how many were written; a failed one is removed again.
 */
fun copyFilesToTree(context: Context, files: List<File>, tree: Uri): Int = files.count { copyFileToTree(context, it, tree) != null }

/** [copyFilesToTree] for one [file]: the new document it was written to, or null when it failed (nothing of it is left). */
fun copyFileToTree(context: Context, file: File, tree: Uri): Uri? {
    val resolver = context.contentResolver
    val target = runCatching {
        val parent = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, android.provider.DocumentsContract.getTreeDocumentId(tree))
        android.provider.DocumentsContract.createDocument(resolver, parent, mimeForFile(file), file.name)
    }.getOrNull() ?: return null
    if (copyFileToUri(context, file.absolutePath, target)) return target
    runCatching { android.provider.DocumentsContract.deleteDocument(resolver, target) }
    return null
}

private fun mimeForFile(file: File): String = when (file.extension.lowercase()) {
    "pdf" -> "application/pdf"
    "jpg", "jpeg" -> "image/jpeg"
    else -> "application/octet-stream"
}

fun copyFileToUri(context: Context, sourcePath: String, destination: Uri): Boolean = runCatching {
    // The source is opened first, so a missing one never empties a file the person chose to replace.
    File(sourcePath).inputStream().use { input ->
        // "wt" truncates: plain "w" can leave the tail of a larger old file behind and corrupt the PDF.
        context.contentResolver.openOutputStream(destination, "wt").use { output ->
            requireNotNull(output) { "Could not open export destination" }
            input.copyTo(output)
        }
    }
    true
}.onFailure { com.example.scanpro.core.diagnostics.SafeLog.w("UiUtils", "Copy to the chosen file failed; it may be incomplete", it) }
    .getOrDefault(false)

/**
 * True when the document the save dialog returned already holds something: the person chose to replace an existing file, so
 * a save that fails must not delete it. Ask before writing. A size of 0 or one the provider does not give counts as new.
 */
fun hadContent(context: Context, destination: Uri): Boolean = (FileLimits.sizeOf(context, destination) ?: 0L) > 0L

/**
 * [copyFileToUri] into the document the system save dialog returned; when the copy fails and the dialog had just created
 * that document, it is deleted ([delete]), so no empty or half-written file is left where the user chose. An existing
 * file the person chose to replace is never deleted ([hadContent]).
 */
fun copyFileToPickedUri(
    context: Context,
    sourcePath: String,
    destination: Uri,
    delete: (Uri) -> Unit = { runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, it) } }
): Boolean {
    val replacing = hadContent(context, destination)
    val ok = copyFileToUri(context, sourcePath, destination)
    if (!ok && !replacing) delete(destination)
    return ok
}

private class PdfFilePrintAdapter(
    private val file: File
) : PrintDocumentAdapter() {
    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes?,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        callback.onLayoutFinished(
            PrintDocumentInfo.Builder(file.name)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                // The print framework reads the real count from the PDF; the page list can be empty
                // for a document built from the scanner's fallback PDF.
                .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                .build(),
            true
        )
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor?,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback
    ) {
        if (destination == null) {
            callback.onWriteFailed(AppStrings.get(R.string.print_err_failed))
            return
        }
        if (cancellationSignal?.isCanceled == true) {
            callback.onWriteCancelled()
            return
        }
        // onWrite is called on the main thread; copy a large PDF in the background to avoid an ANR.
        val mainHandler = Handler(Looper.getMainLooper())
        Thread {
            val result = runCatching {
                FileOutputStream(destination.fileDescriptor).buffered(COPY_BUFFER).use { output ->
                    file.inputStream().buffered(COPY_BUFFER).use { input -> input.copyTo(output, COPY_BUFFER) }
                }
            }
            mainHandler.post {
                result.onSuccess { callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) }
                    .onFailure { callback.onWriteFailed(it.message ?: AppStrings.get(R.string.print_err_failed)) }
            }
        }.start()
    }
}

/** The app's Play Store package, the release applicationId (debug builds add a ".debug" suffix). */
const val PLAY_STORE_PACKAGE = "com.scanpro.android"

/** Hands the Play listing link to the share sheet, for recommending the app. */
fun sharePlayStoreListing(context: Context) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.core_recommend_app_subject))
        putExtra(Intent.EXTRA_TEXT, context.getString(R.string.core_recommend_app_text, "https://play.google.com/store/apps/details?id=$PLAY_STORE_PACKAGE"))
    }
    try {
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.core_share_app)))
    } catch (_: ActivityNotFoundException) {
        openPlayStoreListing(context)
    }
}

/** Opens ScanPro's listing in the Play Store app, or on the Play website if the Store isn't installed. */
fun openPlayStoreListing(context: Context) {
    val storeApp = Intent(Intent.ACTION_VIEW, "market://details?id=$PLAY_STORE_PACKAGE".toUri())
        .setPackage("com.android.vending")
    val website = Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/details?id=$PLAY_STORE_PACKAGE".toUri())
    try {
        context.startActivity(storeApp)
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(website)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, context.getString(R.string.core_google_play_unavailable), Toast.LENGTH_SHORT).show()
        }
    }
}

/**
 * Lines a document name may take on a card: two, or three once the system text size is large. At 1.5x text a card
 * half or a third of the screen wide fits about nine characters a line, so two lines of "Scan 2026-11-16 16-13" ended
 * at "Scan 2026-11-1…" and every scan of the month read the same (seen on the emulator, 2026-11-16).
 */
@Composable
@ReadOnlyComposable
fun cardTitleLines(): Int = if (LocalDensity.current.fontScale >= 1.3f) 3 else 2
