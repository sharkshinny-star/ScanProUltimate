package com.example.scanpro.backup

import android.content.Context
import android.net.Uri
import androidx.annotation.VisibleForTesting
import com.example.scanpro.core.text.takeWhole
import com.example.scanpro.model.OcrWord
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.CropQuad
import com.example.scanpro.data.JsonCodec
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.ScanPage
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.bouncycastle.crypto.PBEParametersGenerator
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.PKCS5S2ParametersGenerator
import org.bouncycastle.crypto.params.KeyParameter
import org.json.JSONArray
import org.json.JSONObject
import com.example.scanpro.R
import com.example.scanpro.core.util.StorageSpace
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.userRequire

/**
 * Password-encrypted, portable ScanPro package. Stores each page's rendered output, OCR text, original source
 * image, and edit settings (filter, rotation, crop, adjustments, annotations + signature images) so a restored
 * document stays fully editable. Older packages without the extra fields still restore as flattened pages.
 */
class EncryptedDocumentPackage(private val context: Context) {
    /** What a package holds once unpacked: one document (every package before U32), or the tool results of a backup. */
    sealed interface Restored { val tempDir: File }

    /** One file the tools had made, unpacked into the restore folder; [name] is safe to use as a file name. */
    data class RestoredToolResult(val file: File, val name: String, val modifiedAt: Long)

    /** U32: a tool-results package (manifest version 2, kind "toolResults"); see [writeToolResults]. */
    data class RestoredToolResults(val files: List<RestoredToolResult>, override val tempDir: File) : Restored

    /**
     * A library-state package (kind "libraryState"): the names of the folders made with "New folder", so empty ones come back
     * after a restore. Documents keep carrying their own folder; this only adds the names no document names.
     */
    data class RestoredLibraryState(val listedFolders: List<String>, override val tempDir: File) : Restored

    /** H12: the summary of a whole backup run (kind "backupIndex"), read before a folder is restored. */
    data class RestoredBackupIndex(val index: BackupIndex, override val tempDir: File) : Restored

    /** One document as the backup summary lists it: enough to say how many there are and which are already here. */
    data class BackupIndexEntry(val title: String, val createdAt: Long, val pages: Int)

    /** H12: what one backup run wrote, written last into the run's folder as its own encrypted package. */
    data class BackupIndex(
        val createdAt: Long,
        val documents: List<BackupIndexEntry>,
        val toolResults: Int = 0,
        val folders: Int = 0
    )

    data class RestoredPage(
        val file: File,
        val ocrText: String,
        /** True when the text was corrected by hand; older backups don't record it. */
        val ocrEdited: Boolean = false,
        val ocrWords: List<OcrWord> = emptyList(),
        /** Original source image, or null for older backups that only contain the rendered page. */
        val sourceFile: File? = null,
        val filter: PageFilter = PageFilter.ORIGINAL,
        val rotationDegrees: Int = 0,
        val crop: CropQuad = CropQuad.DEFAULT,
        val adjustments: PageAdjustments = PageAdjustments.DEFAULT,
        /** Signature annotations point at extracted files inside the restore temp dir. */
        val annotations: List<PageAnnotation> = emptyList(),
    )
    data class RestoredDocument(
        val title: String,
        val folderName: String,
        val tags: List<String>,
        val quality: PdfQuality,
        val pageSize: PdfPageSize,
        val searchablePdf: Boolean,
        val pageNumbers: Boolean,
        val scanMode: ScanMode,
        val ocrScript: OcrScript,
        val pages: List<RestoredPage>,
        override val tempDir: File,
        /** From the manifest; 0 for backups made before they were stored. */
        val createdAt: Long = 0L,
        val updatedAt: Long = 0L,
        val favorite: Boolean = false
    ) : Restored

    /**
     * Like [export], with a key prepared once for a whole run of packages (see [prepareKey]). False when the original
     * photos were left out because the package would have been too large with them.
     */
    fun export(document: ScanDocument, key: PreparedKey, destination: File): Boolean {
        return try {
            writePackage(document, key, destination)
        } catch (error: Throwable) {
            destination.delete()
            throw asUserFacing(error)
        }
    }

    fun export(document: ScanDocument, password: CharArray, destination: File): Boolean {
        val existedBefore = destination.exists()
        return try {
            write(document, password, destination)
        } catch (error: Throwable) {
            if (!existedBefore) {
                destination.delete()
            }
            throw asUserFacing(error)
        } finally {
            password.fill('\u0000')
        }
    }

    /** Like [export], for the tool results of a backup run (U32): same key, same encryption, a package of its own. */
    fun exportToolResults(files: List<File>, key: PreparedKey, destination: File) {
        try {
            writeToolResults(files, key, destination)
        } catch (error: Throwable) {
            destination.delete()
            throw asUserFacing(error)
        }
    }

    /** H12: like [exportToolResults], for the backup's summary (see [BackupIndex]). */
    fun exportBackupIndex(index: BackupIndex, key: PreparedKey, destination: File) {
        try {
            writeBackupIndex(index, key, destination)
        } catch (error: Throwable) {
            destination.delete()
            throw asUserFacing(error)
        }
    }

    /** Like [exportToolResults], for the names of the empty "New folder" folders (see [RestoredLibraryState]). */
    fun exportLibraryState(listedFolders: List<String>, key: PreparedKey, destination: File) {
        try {
            writeLibraryState(listedFolders, key, destination)
        } catch (error: Throwable) {
            destination.delete()
            throw asUserFacing(error)
        }
    }

    /** A document package, as before U32; a tool-results package is refused here (callers that take both use [importAny]). */
    fun import(source: Uri, password: CharArray): RestoredDocument = when (val restored = importAny(source, password)) {
        is RestoredDocument -> restored
        is RestoredToolResults, is RestoredLibraryState, is RestoredBackupIndex -> {
            restored.tempDir.deleteRecursively()
            userError(R.string.err_ux3_backup_not_a_document)
        }
    }

    /** Copies, decrypts and unpacks any package: a document or (U32) a backup's tool results. */
    fun importAny(source: Uri, password: CharArray): Restored {
        userRequire(password.size >= MIN_RESTORE_PASSWORD_LENGTH, R.string.err_backup_password_too_short, MIN_RESTORE_PASSWORD_LENGTH)
        val encrypted = File(context.cacheDir, "import_${UUID.randomUUID()}.scanpro")
        try {
            // Refused up front when the package cannot fit (S11): the copy, the unpacked pages and the rebuilt PDF peak at
            // several times its size, and a full phone otherwise fails only after minutes of work.
            val declared = runCatching { context.contentResolver.openAssetFileDescriptor(source, "r")?.use { it.length } }.getOrNull() ?: -1L
            if (declared > 0) requireRoom(StorageSpace.restoreNeed(declared))
            context.contentResolver.openInputStream(source).use { input ->
                if (input == null) userError(R.string.err_could_not_open_backup)
                FileOutputStream(encrypted).buffered(64 * 1024).use { output -> copyCapped(input, output, MAX_PACKAGE_BYTES) }
            }
            // The size was not declared, or the copy is bigger than said: the rest of the work still has to fit.
            requireRoom(StorageSpace.restoreNeed(encrypted.length()) - encrypted.length())
        } catch (error: Throwable) {
            encrypted.delete()
            // read() wipes the password on every path of its own; this one never reaches it.
            password.fill('\u0000')
            throw asUserFacing(error)
        }
        val outDir = File(context.cacheDir, "restore_${UUID.randomUUID()}")
        return readAny(encrypted, outDir, password)
    }

    /** Refuses with the backup's own "not enough free space" message when [needed] bytes do not fit on the phone (S11). */
    private fun requireRoom(needed: Long) {
        try {
            StorageSpace.requireFree(context.cacheDir, needed)
        } catch (full: UserFacingException) {
            throw UserFacingException(R.string.err_backup_no_space, cause = full)
        }
    }

    /** A backup key derived from the password with [salt]; see [prepareKey]. */
    class PreparedKey internal constructor(internal val salt: ByteArray, internal val key: SecretKeySpec)

    companion object {
        private val MAGIC = byteArrayOf('S'.code.toByte(), 'P'.code.toByte(), 'K'.code.toByte(), '1'.code.toByte())
        private val MAGIC_CHUNKED = byteArrayOf('S'.code.toByte(), 'P'.code.toByte(), 'K'.code.toByte(), '2'.code.toByte())
        /**
         * New backups need at least this many characters. The package can be attacked offline, so every
         * character counts; restore still accepts [MIN_RESTORE_PASSWORD_LENGTH] for backups made before.
         */
        const val MIN_NEW_PASSWORD_LENGTH = 8
        /** Backups written by versions up to 4.2.0 could use six characters; they must keep restoring. */
        const val MIN_RESTORE_PASSWORD_LENGTH = 6
        /**
         * PBKDF2-HMAC-SHA256 rounds for new backups (OWASP 2023 figure). Readers accept 100k to 1M, so
         * backups made with 210k still restore, and older app versions can restore these.
         */
        internal const val ITERATIONS = 600_000
        private const val KEY_BITS = 256
        private const val MAX_RESTORE_BYTES = 2L * 1024 * 1024 * 1024
        /**
         * Most file bytes put in one document package: what a restore unpacks, less 64 MB for the manifest (the same rule
         * as TOOL_RESULT_MAX_BYTES), so a backup that was written can always be restored.
         */
        private const val MAX_DOCUMENT_BYTES = MAX_RESTORE_BYTES - 64L * 1024 * 1024
        /** The encrypted file itself: the unpacked limit plus room for chunk tags and zip headers. */
        private const val MAX_PACKAGE_BYTES = MAX_RESTORE_BYTES + (MAX_RESTORE_BYTES / 16)
        /**
         * Largest version 1 (single-stream) package this phone will decrypt. Android's GCM holds the whole
         * ciphertext and its plaintext in memory before it releases any of it, roughly twice the file size, so the
         * limit follows the heap the app was given: a third of it, never below 32 MB or above 512 MB. Version 2
         * packages are read in chunks and have no such limit.
         */
        internal fun legacyPackageLimit(): Long =
            (Runtime.getRuntime().maxMemory() / 3).coerceIn(32L * 1024 * 1024, 512L * 1024 * 1024)
        /** A 300-page document with sources and signatures needs a few thousand; millions of empty entries would exhaust the file system. */
        internal const val MAX_ENTRIES = 20_000
        /** OCR text and edit settings of the largest documents fit in a few MB; the manifest is read into memory whole. */
        private const val MAX_MANIFEST_BYTES = 64L * 1024 * 1024

        /**
         * Writes [document] as an encrypted package at [destination]; wipes [password] afterwards. [maxBytes] is only
         * lowered by tests.
         */
        internal fun write(document: ScanDocument, password: CharArray, destination: File, maxBytes: Long = MAX_DOCUMENT_BYTES): Boolean {
            return try {
                writePackage(document, prepareKey(password), destination, maxBytes)
            } finally {
                password.fill('\u0000')
            }
        }

        /**
         * Derives the package key once (600,000 PBKDF2 rounds, about a second on a phone). "Back up all" used to pay
         * that for every document; it now prepares one key and salt per run. Every package still gets its own random
         * nonce prefix (56 bits; the chunk counter fills the rest), so no nonce repeats under the shared key, and all
         * packages of a run share one password anyway, so a shared salt gives a guesser nothing extra.
         */
        fun prepareKey(password: CharArray): PreparedKey {
            userRequire(password.size >= MIN_NEW_PASSWORD_LENGTH, R.string.err_backup_password_too_short, MIN_NEW_PASSWORD_LENGTH)
            val salt = ByteArray(16).also(SecureRandom()::nextBytes)
            return PreparedKey(salt, deriveKey(password, salt, ITERATIONS))
        }

        /**
         * The encrypted envelope every package shares (format 2): magic, rounds, salt, a fresh random nonce prefix, then
         * the zip written by [body] through chunked AES-GCM. Written to a temporary file and renamed into place.
         */
        private fun writeEnvelope(prepared: PreparedKey, destination: File, body: (ZipOutputStream) -> Unit) {
            val parent = destination.parentFile ?: destination.canonicalFile.parentFile
            parent?.mkdirs()
            val tmp = File(parent, "${destination.name}.tmp_${UUID.randomUUID()}")
            val salt = prepared.salt
            val noncePrefix = ByteArray(ChunkedAead.PREFIX_BYTES).also(SecureRandom()::nextBytes)
            val key = prepared.key
            try {
                FileOutputStream(tmp).use { raw ->
                    val header = DataOutputStream(BufferedOutputStream(raw))
                    header.write(MAGIC_CHUNKED)
                    header.writeInt(ITERATIONS)
                    header.write(salt)
                    header.write(noncePrefix)
                    header.flush()

                    // Chunked AES-GCM: a single GCM stream is buffered whole in memory on Android.
                    ChunkedAead.Writer(raw, key, noncePrefix).use { encrypted ->
                        ZipOutputStream(BufferedOutputStream(encrypted)).use(body)
                    }
                    raw.flush()
                    runCatching { raw.fd.sync() }
                }
                if (!tmp.renameTo(destination)) {
                    tmp.copyTo(destination, overwrite = true)
                    tmp.delete()
                }
            } catch (error: Throwable) {
                tmp.delete()
                throw error
            }
        }

        /**
         * U32 (audit R334): the files the tools made (filesDir/tool_results), as a package of their own in the same
         * encrypted envelope and with the same key as the run's documents. The manifest is version 2 with kind
         * "toolResults" and has no "pages", so a document package (version 1, no kind) is read exactly as before,
         * and an older app given this package refuses it with its usual "could not read the backup" message
         * instead of making a document of it.
         */
        fun writeToolResults(files: List<File>, prepared: PreparedKey, destination: File) {
            require(files.isNotEmpty()) { "No tool results to write" }
            fun entry(index: Int) = "results/${index.toString().padStart(4, '0')}"
            writeEnvelope(prepared, destination) { zip ->
                val manifest = JSONObject().apply {
                    put("version", TOOL_RESULTS_VERSION)
                    put("kind", KIND_TOOL_RESULTS)
                    put("files", JSONArray().apply {
                        files.forEachIndexed { index, file ->
                            put(JSONObject().apply {
                                put("entry", entry(index))
                                put("name", file.name)
                                put("modifiedAt", file.lastModified())
                                put("size", file.length())
                            })
                        }
                    })
                }
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                files.forEachIndexed { index, file ->
                    zip.putNextEntry(ZipEntry(entry(index)))
                    FileInputStream(file).use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }

        /**
         * The folder names of the library as a package of their own (manifest version 2, kind "libraryState", no "pages"):
         * every document package is written and read exactly as before, and an app that does not know this kind refuses
         * the file with its usual "newer backup / could not read" message instead of making a document of it.
         */
        fun writeLibraryState(listedFolders: List<String>, prepared: PreparedKey, destination: File) {
            require(listedFolders.isNotEmpty()) { "No folders to write" }
            writeEnvelope(prepared, destination) { zip ->
                val manifest = JSONObject().apply {
                    put("version", LIBRARY_STATE_VERSION)
                    put("kind", KIND_LIBRARY_STATE)
                    put("listedFolders", JSONArray().apply { listedFolders.forEach { put(it) } })
                }
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }

        /**
         * H12: the summary of a backup run (manifest version 1, kind "backupIndex", no "pages"), so a restore can say
         * "Restore 42 documents (180 MB) from 12 Dec 2026" before it reads every file. Every other package is written
         * and read as before; an app that does not know this kind refuses the file with its "newer backup" message, and
         * a backup made before the summary existed is restored without one (the counts are then given afterwards).
         */
        fun writeBackupIndex(index: BackupIndex, prepared: PreparedKey, destination: File) {
            writeEnvelope(prepared, destination) { zip ->
                val manifest = JSONObject().apply {
                    put("version", BACKUP_INDEX_VERSION)
                    put("kind", KIND_BACKUP_INDEX)
                    put("createdAt", index.createdAt)
                    put("toolResults", index.toolResults)
                    put("folders", index.folders)
                    put("documents", JSONArray().apply {
                        index.documents.forEach { entry ->
                            put(JSONObject().apply {
                                put("title", entry.title)
                                put("createdAt", entry.createdAt)
                                put("pages", entry.pages)
                            })
                        }
                    })
                }
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }

        /** The picture a page is backed up with: the finished page, or its original photo when that one is missing (F293). */
        private fun pageFile(page: ScanPage): File {
            val rendered = File(page.imagePath)
            val source = File(page.sourcePath)
            return if (rendered.isFile || !source.isFile) rendered else source
        }

        /**
         * True when the original photos fit in the package next to the pages. A restore refuses a package of more than
         * [MAX_RESTORE_BYTES], so a larger document is written without its originals (its pages come back as they look,
         * without their edit settings); one whose pages alone are over [maxBytes] is refused before anything is written.
         */
        private fun originalsFit(pages: List<ScanPage>, maxBytes: Long): Boolean {
            val signatures = pages.sumOf { page ->
                page.annotations.filter { it.type == AnnotationType.SIGNATURE }.sumOf { File(it.assetPath).length() }
            }
            val needed = signatures + pages.sumOf { pageFile(it).length() }
            if (needed > maxBytes) throw BackupTooLargeException()
            return needed + pages.sumOf { File(it.sourcePath).length() } <= maxBytes
        }

        /** Returns whether the original photos went in too (see [originalsFit]). */
        private fun writePackage(document: ScanDocument, prepared: PreparedKey, destination: File, maxBytes: Long = MAX_DOCUMENT_BYTES): Boolean {
            val sortedPages = document.pages.sortedBy(ScanPage::position)
            val withOriginals = originalsFit(sortedPages, maxBytes)
            fun pageEntry(index: Int) = "pages/${index.toString().padStart(4, '0')}.jpg"
            fun sourceEntry(index: Int) = "sources/${index.toString().padStart(4, '0')}"
            // Without the originals, a photo that stands in for a missing page picture is still named as the original, so
            // that page keeps its edit settings; it is stored once.
            fun originalEntry(index: Int, page: ScanPage): String? = when {
                !File(page.sourcePath).isFile -> null
                withOriginals -> sourceEntry(index)
                !File(page.imagePath).isFile -> pageEntry(index)
                else -> null
            }
            fun assetEntry(index: Int, annotation: Int) = "assets/${index.toString().padStart(4, '0')}_$annotation.png"
            // Signature images live in app storage, so annotations are rewritten to point at the package entries.
            fun portableAnnotations(index: Int, page: ScanPage): List<PageAnnotation> =
                page.annotations.mapIndexedNotNull { k, annotation ->
                    if (annotation.type != AnnotationType.SIGNATURE) annotation
                    else if (File(annotation.assetPath).isFile) annotation.copy(assetPath = assetEntry(index, k))
                    else null
                }

            writeEnvelope(prepared, destination) { zip ->
                val manifest = JSONObject().apply {
                    // Document packages stay version 1 with no "kind", so every app version reads them alike.
                    put("version", 1)
                    put("title", document.title)
                    put("folder", document.folderName)
                    put("tags", JSONArray(document.tags))
                    put("quality", document.pdfQuality.name)
                    put("pageSize", document.pdfPageSize.name)
                    put("searchablePdf", document.searchablePdf)
                    put("pageNumbers", document.pageNumbers)
                    put("scanMode", document.scanMode.name)
                    put("ocrScript", document.ocrScript.name)
                    put("createdAt", document.createdAt)
                    put("updatedAt", document.updatedAt)
                    put("favorite", document.isFavorite)
                    put("pages", JSONArray().apply {
                        sortedPages.forEachIndexed { index, page ->
                            put(
                                JSONObject().apply {
                                put("file", pageEntry(index))
                                put("ocr", page.ocrText)
                                // Without these a restored correction is overwritten by the next edit, and
                                // the PDF text layer and Excel export lose word positions.
                                put("ocrEdited", page.ocrEdited)
                                if (page.ocrWords.isNotEmpty()) put("words", JsonCodec.encodeWords(page.ocrWords))
                                originalEntry(index, page)?.let { put("source", it) }
                                put("filter", page.filter.name)
                                put("rotation", page.rotationDegrees)
                                put("crop", JsonCodec.encodeCrop(page.crop))
                                put("adjustments", JsonCodec.encodeAdjustments(page.adjustments))
                                put("annotations", JsonCodec.encodeAnnotations(portableAnnotations(index, page)))
                            },
                        )
                        }
                    })
                }
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()

                fun addFile(name: String, file: File) {
                    zip.putNextEntry(ZipEntry(name))
                    FileInputStream(file).use { it.copyTo(zip) }
                    zip.closeEntry()
                }
                sortedPages.forEachIndexed { index, page ->
                    // A page whose finished picture is missing is backed up from its original photo instead,
                    // rather than failing the whole document (F293); with neither, the document is skipped.
                    addFile(pageEntry(index), pageFile(page))
                    val source = File(page.sourcePath)
                    if (withOriginals && source.isFile) addFile(sourceEntry(index), source)
                    page.annotations.forEachIndexed { k, annotation ->
                        if ((annotation.type == AnnotationType.SIGNATURE) && File(annotation.assetPath).isFile) {
                            addFile(assetEntry(index, k), File(annotation.assetPath))
                        }
                    }
                }
            }
            return withOriginals
        }


        /**
         * Decrypts and unpacks a package file into [outDir] and describes it. Needs no Android context, so the unit tests
         * run it directly. On any failure [outDir] is removed; [encrypted] is always deleted and [password] wiped.
         * [maxBytes] is only lowered by tests.
         */
        internal fun read(encrypted: File, outDir: File, password: CharArray, maxBytes: Long = MAX_RESTORE_BYTES): RestoredDocument =
            when (val restored = readAny(encrypted, outDir, password, maxBytes)) {
                is RestoredDocument -> restored
                is RestoredToolResults, is RestoredLibraryState, is RestoredBackupIndex -> {
                    restored.tempDir.deleteRecursively()
                    userError(R.string.err_ux3_backup_not_a_document)
                }
            }

        /** Like [read], for any package: a document, or (U32) a backup's tool results. */
        internal fun readAny(encrypted: File, outDir: File, password: CharArray, maxBytes: Long = MAX_RESTORE_BYTES): Restored {
            userRequire(password.size >= MIN_RESTORE_PASSWORD_LENGTH, R.string.err_backup_password_too_short, MIN_RESTORE_PASSWORD_LENGTH)
            outDir.mkdirs()
            var rawInput: FileInputStream? = null
            // Set once the header is read: a version 1 package fails authentication differently (see the catch below).
            var legacyFormat = false
            try {
                rawInput = FileInputStream(encrypted)
                val input = DataInputStream(BufferedInputStream(rawInput))
                val magic = ByteArray(MAGIC.size)
                input.readFully(magic)
                val chunked = magic.contentEquals(MAGIC_CHUNKED)
                require(chunked || magic.contentEquals(MAGIC)) { "Not a ScanPro encrypted package" }
                legacyFormat = !chunked
                // Refused here, before the key is derived, so an oversized file costs nothing.
                if (!chunked && (encrypted.length() > legacyPackageLimit())) throw BackupTooLargeException()
                val iterations = input.readInt()
                require(iterations in (100_000..1_000_000)) { "Invalid backup header" }
                val salt = ByteArray(16).also(input::readFully)
                val key = deriveKey(password, salt, iterations)
                val decryptedStream = if (chunked) {
                    val noncePrefix = ByteArray(ChunkedAead.PREFIX_BYTES).also(input::readFully)
                    ChunkedAead.Reader(input, key, noncePrefix)
                } else {
                    // Version 1 packages: one GCM stream (kept so older backups still restore); the size was
                    // checked against legacyPackageLimit() above.
                    val iv = ByteArray(12).also(input::readFully)
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                        init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                    }
                    CipherInputStream(input, cipher)
                }

                decryptedStream.use { decrypted ->
                    val buffered = BufferedInputStream(decrypted)
                    ZipInputStream(buffered).let { zip ->
                        var entry = zip.nextEntry
                        var extractedBytes = 0L
                        var entries = 0
                        while (entry != null) {
                            if (++entries > MAX_ENTRIES) throw BackupTooLargeException()
                            val safe = File(outDir, entry.name).canonicalFile
                            // Keep rejection explicit so static analysis can follow the guard to every file operation.
                            if (!safe.canonicalPath.startsWith(outDir.canonicalPath + File.separator)) {
                                throw IllegalArgumentException("Unsafe backup entry")
                            }
                            if (entry.isDirectory) {
                                safe.mkdirs()
                            } else {
                                safe.parentFile?.mkdirs()
                                FileOutputStream(safe).buffered(64 * 1024).use { out ->
                                    // Cap total unpacked size so a crafted backup cannot fill the device (zip bomb).
                                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                                    while (true) {
                                        val read = zip.read(buffer)
                                        if (read < 0) break
                                        extractedBytes += read
                                        if (extractedBytes > maxBytes) throw BackupTooLargeException()
                                        out.write(buffer, 0, read)
                                    }
                                }
                            }
                            zip.closeEntry()
                            entry = zip.nextEntry
                        }
                        // ZipInputStream stops at the central directory; read the rest so the final
                        // chunk's tag and the "nothing after the end" check are verified too.
                        val drain = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (buffered.read(drain) >= 0) { /* discard: only the authentication matters */ }
                        zip.close()
                    }
                }

                val manifestFile = File(outDir, "manifest.json")
                require(manifestFile.exists()) { "Backup manifest is missing" }
                require(manifestFile.length() <= MAX_MANIFEST_BYTES) { "Backup manifest is too large" }
                val manifest = JSONObject(manifestFile.readText())
                when (manifest.optString("kind", "")) {
                    // Every package before U32 has no kind: a document, read exactly as it always was.
                    "" -> Unit
                    KIND_TOOL_RESULTS -> return readToolResults(manifest, outDir)
                    KIND_LIBRARY_STATE -> return readLibraryState(manifest, outDir)
                    KIND_BACKUP_INDEX -> return readBackupIndex(manifest, outDir)
                    // A kind this version does not know: made by a newer app. Said plainly, never read as a document.
                    else -> throw NewerBackupException()
                }
                val pageArray = manifest.getJSONArray("pages")
                val pages = buildList {
                    for (index in 0 until pageArray.length()) {
                        val pageJson = pageArray.getJSONObject(index)
                        val file = safeBackupFile(outDir, pageJson.getString("file"))
                        require(file.isFile) { "Backup page is missing" }
                        // Everything below is optional so backups made before editable restore still import.
                        val sourceFile = pageJson.optString("source").takeIf { it.isNotBlank() }
                            ?.let { safeBackupFile(outDir, it) }?.takeIf { it.isFile }
                        val annotations = JsonCodec.decodeAnnotations(pageJson.optString("annotations"))
                            .mapNotNull { annotation ->
                                // Only signatures use a file; a path in any other annotation could only point
                                // outside the backup, so it is dropped.
                                if (annotation.type != AnnotationType.SIGNATURE) annotation.copy(assetPath = "")
                                else runCatching { safeBackupFile(outDir, annotation.assetPath) }.getOrNull()
                                    ?.takeIf { it.isFile }
                                    ?.let { annotation.copy(assetPath = it.absolutePath) }
                            }
                        add(
                            RestoredPage(
                                file = file,
                                ocrText = pageJson.optString("ocr"),
                                ocrEdited = pageJson.optBoolean("ocrEdited", false),
                                ocrWords = JsonCodec.decodeWords(pageJson.optString("words")),
                                sourceFile = sourceFile,
                                filter = enumOrDefault(pageJson.optString("filter"), PageFilter.ORIGINAL),
                                // Only quarter turns: a damaged or crafted backup could ask for any angle (F293).
                                rotationDegrees = pageJson.optInt("rotation", 0).let { r -> ((r % 360) + 360) % 360 }.takeIf { it % 90 == 0 } ?: 0,
                                crop = JsonCodec.decodeCrop(pageJson.optString("crop")),
                                adjustments = JsonCodec.decodeAdjustments(pageJson.optString("adjustments")),
                                annotations = annotations
                            )
                        )
                    }
                }
                require(pages.isNotEmpty()) { "Backup contains no pages" }
                return RestoredDocument(
                    title = manifest.optString("title", "Restored scan"),
                    folderName = manifest.optString("folder", ""),
                    tags = buildList {
                        val array = manifest.optJSONArray("tags") ?: JSONArray()
                        for (index in 0 until array.length()) add(array.optString(index))
                    }.filter { it.isNotBlank() },
                    quality = enumOrDefault(manifest.optString("quality"), PdfQuality.BALANCED),
                    pageSize = enumOrDefault(manifest.optString("pageSize"), PdfPageSize.A4),
                    searchablePdf = manifest.optBoolean("searchablePdf", true),
                    pageNumbers = manifest.optBoolean("pageNumbers", false),
                    scanMode = enumOrDefault(manifest.optString("scanMode"), ScanMode.DOCUMENT),
                    ocrScript = enumOrDefault(manifest.optString("ocrScript"), OcrScript.LATIN),
                    pages = pages,
                    tempDir = outDir,
                    createdAt = manifest.optLong("createdAt", 0L).coerceAtLeast(0L),
                    updatedAt = manifest.optLong("updatedAt", 0L).coerceAtLeast(0L),
                    favorite = manifest.optBoolean("favorite", false)
                )
            } catch (error: BackupTooLargeException) {
                outDir.deleteRecursively()
                throw error
            } catch (error: NewerBackupException) {
                outDir.deleteRecursively()
                throw error
            } catch (error: Throwable) {
                outDir.deleteRecursively()
                // A full phone is not a bad password or a bad file, and the user cannot fix it by retyping.
                if (isOutOfSpace(error)) throw asUserFacing(error)
                // A version 2 package names a wrong key itself (its first chunk fails). A version 1 package is one GCM
                // stream whose tag is checked before any plaintext is released, so a wrong password (or a damaged
                // file, which the message also allows for) surfaces as the authentication error. In version 2 that
                // same error after the first chunk means damage, so it is not read as a wrong password there.
                val wrongPassword = generateSequence(error) { it.cause }.any {
                    (it is ChunkedAead.WrongKeyException) || (legacyFormat && (it is AEADBadTagException))
                }
                throw UserFacingException(
                    if (wrongPassword) R.string.err_backup_wrong_password else R.string.err_could_not_decrypt_backup,
                    cause = error,
                )
            } finally {
                runCatching { rawInput?.close() }
                encrypted.delete()
                password.fill('\u0000')
            }
        }

        internal class BackupTooLargeException : UserFacingException(R.string.err_backup_too_large)
        private class NewerBackupException : UserFacingException(R.string.err_ux3_backup_newer)

        /** The manifest "kind" of a tool-results package, and its manifest version (document packages stay at 1). */
        const val KIND_TOOL_RESULTS = "toolResults"
        const val TOOL_RESULTS_VERSION = 2
        const val KIND_LIBRARY_STATE = "libraryState"
        const val LIBRARY_STATE_VERSION = 2
        const val KIND_BACKUP_INDEX = "backupIndex"
        const val BACKUP_INDEX_VERSION = 1
        /** Most documents a summary lists; the counts of a larger one are given after the restore instead. */
        private const val MAX_INDEX_DOCUMENTS = 100_000

        private fun readBackupIndex(manifest: JSONObject, outDir: File): RestoredBackupIndex {
            if (manifest.optInt("version", 0) > BACKUP_INDEX_VERSION) throw NewerBackupException()
            val array = manifest.optJSONArray("documents") ?: JSONArray()
            val documents = buildList {
                for (index in 0 until minOf(array.length(), MAX_INDEX_DOCUMENTS)) {
                    val item = array.optJSONObject(index) ?: continue
                    add(
                        BackupIndexEntry(
                            title = item.optString("title", "").takeWhole(MAX_INDEX_TITLE),
                            createdAt = item.optLong("createdAt", 0L).coerceAtLeast(0L),
                            pages = item.optInt("pages", 0).coerceAtLeast(0)
                        )
                    )
                }
            }
            val index = BackupIndex(
                createdAt = manifest.optLong("createdAt", 0L).coerceAtLeast(0L),
                documents = documents,
                toolResults = manifest.optInt("toolResults", 0).coerceAtLeast(0),
                folders = manifest.optInt("folders", 0).coerceAtLeast(0)
            )
            return RestoredBackupIndex(index, outDir)
        }

        private const val MAX_INDEX_TITLE = 500

        /** Longest folder name and most folder names a restore takes from a package (the app itself allows 80 characters). */
        private const val MAX_FOLDER_NAME = 80
        private const val MAX_LISTED_FOLDERS = 1000

        private fun readLibraryState(manifest: JSONObject, outDir: File): RestoredLibraryState {
            if (manifest.optInt("version", 0) > LIBRARY_STATE_VERSION) throw NewerBackupException()
            val array = manifest.optJSONArray("listedFolders") ?: JSONArray()
            val names = buildList {
                for (index in 0 until minOf(array.length(), MAX_LISTED_FOLDERS)) {
                    val name = array.optString(index, "").filter { it >= ' ' && it != '\u007f' }.trim().takeWhole(MAX_FOLDER_NAME)
                    if (name.isNotBlank()) add(name)
                }
            }.distinctBy { it.lowercase() }
            return RestoredLibraryState(names, outDir)
        }

        /**
         * The files of a tool-results package. Every entry must be inside the restore folder; a stored name is reduced to
         * a plain file name (no folders, no leading dot, which the results list would hide), else a numbered one is used.
         */
        private fun readToolResults(manifest: JSONObject, outDir: File): RestoredToolResults {
            if (manifest.optInt("version", 0) > TOOL_RESULTS_VERSION) throw NewerBackupException()
            val array = manifest.getJSONArray("files")
            val files = buildList {
                for (index in 0 until array.length()) {
                    val item = array.getJSONObject(index)
                    val file = safeBackupFile(outDir, item.getString("entry"))
                    require(file.isFile) { "Backup file is missing" }
                    add(
                        RestoredToolResult(
                            file = file,
                            name = safeResultName(item.optString("name"), index),
                            modifiedAt = item.optLong("modifiedAt", 0L).coerceAtLeast(0L)
                        )
                    )
                }
            }
            require(files.isNotEmpty()) { "Backup contains no files" }
            return RestoredToolResults(files, outDir)
        }

        internal fun safeResultName(stored: String, index: Int): String {
            val plain = stored.substringAfterLast('/').substringAfterLast('\\').trimStart('.').trim()
                .filter { it >= ' ' && it != '\u007f' }.takeWhole(MAX_RESULT_NAME)
            return plain.ifBlank { "result_${index + 1}" }
        }

        private const val MAX_RESULT_NAME = 200

        /** Whether [error] is the phone being full; the one rule shared with the tools and background jobs. */
        internal fun isOutOfSpace(error: Throwable): Boolean = com.example.scanpro.core.text.isOutOfSpace(error)

        /** [error] as it is, or a plain "not enough free space" message when that is what it was. */
        internal fun asUserFacing(error: Throwable): Throwable =
            if ((error !is UserFacingException) && isOutOfSpace(error)) UserFacingException(R.string.err_backup_no_space, cause = error) else error

        /** Copies at most [limit] bytes, so a huge or endless file picked by mistake can't fill the device. */
        internal fun copyCapped(input: InputStream, output: OutputStream, limit: Long) {
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > limit) throw BackupTooLargeException()
                output.write(buffer, 0, read)
            }
        }

        /** Resolves a manifest-relative path and refuses anything that escapes the restore directory. */
        private fun safeBackupFile(outDir: File, relative: String): File {
            val file = File(outDir, relative).canonicalFile
            require(file.path.startsWith(outDir.canonicalPath + File.separator)) { "Unsafe backup path" }
            return file
        }

        private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
            val bytes = try {
                val factory = platformKeyFactory()
                val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
                try { factory.generateSecret(spec).encoded } finally { spec.clearPassword() }
            } catch (missing: NoSuchAlgorithmException) {
                deriveKeyBytesWithoutPlatform(password, salt, iterations)
            }
            // SecretKeySpec keeps its own copy; don't leave a second one of the key on the heap.
            return SecretKeySpec(bytes, "AES").also { bytes.fill(0) }
        }

        /** The phone's own key derivation; a test replaces it to act as Android 7, which does not have this algorithm. */
        @VisibleForTesting
        internal var platformKeyFactory: () -> SecretKeyFactory = { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256") }

        /**
         * The same PBKDF2-HMAC-SHA256 bytes from the bundled Bouncy Castle: Android has the algorithm only from 8.0, so
         * on 7.0 and 7.1 no backup could be made or restored. The classes are called directly, because the provider named
         * "BC" on Android is the system's own cut-down copy.
         */
        internal fun deriveKeyBytesWithoutPlatform(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
            val passwordBytes = PBEParametersGenerator.PKCS5PasswordToUTF8Bytes(password)
            try {
                val generator = PKCS5S2ParametersGenerator(SHA256Digest())
                generator.init(passwordBytes, salt, iterations)
                return (generator.generateDerivedMacParameters(KEY_BITS) as KeyParameter).key
            } finally {
                passwordBytes.fill(0)
            }
        }

        private inline fun <reified T : Enum<T>> enumOrDefault(value: String, default: T): T =
            runCatching { enumValueOf<T>(value) }.getOrDefault(default)
    }
}
