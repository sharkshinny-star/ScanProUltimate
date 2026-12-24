package com.example.scanpro.imaging

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import com.tom_roush.pdfbox.pdmodel.PDDocument

/**
 * Saves an edited PDF over the file the person opened (PLAN-edit-3), without ever losing the original:
 * 1. the edited file is opened again and checked (it reads, has pages, and is still protected when the source was);
 * 2. the original as it is now is copied, and the caller's `secure` moves the copy where the person can find it
 *    ([Outcome.safetyCopy]), before anything is written to the original: the app or phone may stop during the write;
 * 3. the edited file is written over the original ("wt", truncating) and read back, and its hash must match;
 * 4. if the write fails part-way, or the read-back differs, the safety copy is written back.
 * The safety copy is kept either way, so the version before the edits can always be found.
 * Plain streams only, so the steps are tested on the JVM without a content provider.
 */
object OriginalPdfReplace {

    sealed interface Outcome {
        val safetyCopy: File?
        /** The original now holds the edited PDF. */
        data class Replaced(override val safetyCopy: File) : Outcome
        /** Nothing was written to the original (the edited file failed its check, or the original could not be read). */
        data class Untouched(override val safetyCopy: File?, val cause: Throwable) : Outcome
        /** The write failed and the original was put back from the safety copy. */
        data class Restored(override val safetyCopy: File, val cause: Throwable) : Outcome
        /** The write failed and putting the original back failed too: only the safety copy holds it now. */
        data class RestoreFailed(override val safetyCopy: File, val cause: Throwable) : Outcome
    }

    fun replace(
        edited: File,
        password: String?,
        expectProtected: Boolean,
        safetyCopy: File,
        readOriginal: () -> InputStream?,
        writeOriginal: () -> OutputStream?,
        /** Moves the finished safety copy somewhere lasting and listed, and returns where it now is. */
        secure: (File) -> File = { it }
    ): Outcome {
        try {
            check(edited, password, expectProtected)
        } catch (error: Exception) {
            return Outcome.Untouched(null, error)
        }
        try {
            (readOriginal() ?: error("cannot read the original")).use { input -> safetyCopy.outputStream().use { input.copyTo(it) } }
            if (safetyCopy.length() == 0L) error("the original is empty")
        } catch (error: Exception) {
            safetyCopy.delete()
            return Outcome.Untouched(null, error)
        }
        val secured = try {
            secure(safetyCopy).also(::flushToDisk)
        } catch (error: Exception) {
            return Outcome.Untouched(safetyCopy, error)
        }
        return writeOver(edited, secured, readOriginal, writeOriginal)
    }

    private fun writeOver(edited: File, safetyCopy: File, readOriginal: () -> InputStream?, writeOriginal: () -> OutputStream?): Outcome {
        var started = false
        try {
            (writeOriginal() ?: error("cannot write the original")).use { out ->
                started = true
                edited.inputStream().use { it.copyTo(out) }
            }
            val written = (readOriginal() ?: error("cannot read the original back")).use(::sha256)
            if (!written.contentEquals(edited.inputStream().use(::sha256))) error("the saved file differs from the edited one")
            return Outcome.Replaced(safetyCopy)
        } catch (error: Exception) {
            if (!started) return Outcome.Untouched(safetyCopy, error)
            return try {
                (writeOriginal() ?: error("cannot write the original")).use { out -> safetyCopy.inputStream().use { it.copyTo(out) } }
                val back = (readOriginal() ?: error("cannot read the original back")).use(::sha256)
                if (back.contentEquals(safetyCopy.inputStream().use(::sha256))) Outcome.Restored(safetyCopy, error)
                else Outcome.RestoreFailed(safetyCopy, error)
            } catch (_: Exception) {
                Outcome.RestoreFailed(safetyCopy, error)
            }
        }
    }

    /** The copy's bytes reach the storage before the original is cut off, so a battery that dies loses only one of them. */
    private fun flushToDisk(file: File) {
        runCatching { RandomAccessFile(file, "rw").use { it.fd.sync() } }
    }

    /** The edited file opens (with [password] when protected), has pages, and is protected exactly when the source was. */
    private fun check(edited: File, password: String?, expectProtected: Boolean) {
        if (!edited.isFile || edited.length() == 0L) error("the edited file is missing")
        PdfToolsEngine.openPdf(edited, password.orEmpty()).use { doc ->
            if (doc.numberOfPages <= 0) error("the edited file has no pages")
            if (doc.isEncrypted != expectProtected) error("the edited file's protection does not match the original")
        }
    }

    internal fun sha256(input: InputStream): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest()
    }
}

/**
 * True when [uri] is a PDF the person opened from another app or the file picker that ScanPro may write back to:
 * a content URI from another provider, with a write grant, and (for a document) a provider that says it supports
 * writing. Read-only providers, files inside ScanPro and plain file paths are offered Save a copy only.
 * Queries the provider: call it off the main thread.
 */
fun canWriteOriginal(context: Context, uri: Uri): Boolean = runCatching {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) return false
    val authority = uri.authority ?: return false
    if (authority.startsWith(context.packageName)) return false
    val granted = context.checkCallingOrSelfUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    if (granted != PackageManager.PERMISSION_GRANTED) return false
    if (!DocumentsContract.isDocumentUri(context, uri)) return true
    context.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_FLAGS), null, null, null)?.use { cursor ->
        cursor.moveToFirst() && (cursor.getInt(0) and DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0
    } ?: false
}.getOrDefault(false)

/** True when the PDF at [uri] carries a digital signature; false when it cannot be read. Call it off the main thread. */
fun isDigitallySigned(context: Context, uri: Uri): Boolean = signatureState(context, uri) == SignatureState.SIGNED

/** What the signed-PDF check before Save found (m-c): [UNKNOWN] when it could not tell (a password, or too slow). */
enum class SignatureState { SIGNED, NOT_SIGNED, UNKNOWN }

/** How long Save waits for the signed-PDF check (m-c) before it warns that the PDF might be signed. */
const val SIGNATURE_CHECK_TIMEOUT_MS = 5_000L

/**
 * Whether the PDF at [uri] carries a digital signature. A PDF that needs a password to open can't be checked, so the
 * answer is [SignatureState.UNKNOWN] and Save warns as for a signed one; one that can't be read at all is
 * [SignatureState.NOT_SIGNED]. [password] opens it when it is known. Call it off the main thread.
 */
fun signatureState(context: Context, uri: Uri, password: String? = null): SignatureState = try {
    context.contentResolver.openInputStream(uri)?.use { input ->
        PDDocument.load(input, password.orEmpty(), MemoryUsageSetting.setupTempFileOnly()).use {
            if (it.signatureDictionaries.isNotEmpty()) SignatureState.SIGNED else SignatureState.NOT_SIGNED
        }
    } ?: SignatureState.NOT_SIGNED
} catch (_: InvalidPasswordException) {
    SignatureState.UNKNOWN
} catch (_: Exception) {
    SignatureState.NOT_SIGNED
}

/**
 * [signatureState] for the note on a page tool's result: true only when the PDF is known to be signed, and never a reason
 * for the tool to fail. A usable signature names its /ByteRange in plain bytes (it is never inside a compressed object
 * stream), so a file without the word is not parsed at all.
 */
internal fun isKnownSigned(context: Context, uri: Uri, password: String? = null): Boolean = try {
    context.contentResolver.openInputStream(uri)?.use { PdfSecurity.mentions(it, "/ByteRange") } == true &&
        signatureState(context, uri, password) == SignatureState.SIGNED
} catch (interrupted: InterruptedException) {
    throw interrupted
} catch (_: Exception) {
    false
} catch (_: OutOfMemoryError) {
    false
}

/** Whether [file] is byte for byte the PDF at [uri], whose signature then still holds; false when it cannot be read. */
internal fun isExactCopy(context: Context, uri: Uri, file: File): Boolean = try {
    context.contentResolver.openInputStream(uri)?.use(OriginalPdfReplace::sha256)
        .contentEquals(file.inputStream().use(OriginalPdfReplace::sha256))
} catch (interrupted: InterruptedException) {
    throw interrupted
} catch (_: Exception) {
    false
}

/**
 * [check] run on [dispatcher], or [fallback] when it has not answered within [timeoutMs] (m-c: a slow provider kept
 * Save disabled for as long as it took) or failed. A check still running is cancelled and its answer dropped; a
 * blocking read finishes in the background.
 */
suspend fun <T> answerWithin(timeoutMs: Long, fallback: T, dispatcher: CoroutineDispatcher = Dispatchers.IO, check: () -> T): T {
    val answer = CoroutineScope(dispatcher).async { runCatching(check).getOrNull() }
    return withTimeoutOrNull(timeoutMs) { answer.await() } ?: run { answer.cancel(); fallback }
}

/**
 * True when the PDF at [uri] is encrypted (an open password or only an owner password with restrictions), or cannot be
 * read. Edit PDF saves without the encryption, so such a file is never written over in place: its restrictions would
 * be lost without a word. Call it off the main thread.
 */
fun isEncryptedOrUnreadable(context: Context, uri: Uri): Boolean = runCatching {
    context.contentResolver.openInputStream(uri)?.use { input ->
        PDDocument.load(input, MemoryUsageSetting.setupTempFileOnly())
            .use { it.isEncrypted }
    } ?: true
}.getOrDefault(true)
