package com.example.scanpro.imaging

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import java.io.File
import com.example.scanpro.R
import com.example.scanpro.core.text.UserFacingPluralException
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.userRequire
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException

/**
 * T8: how Protect locks a file. [openPassword]: needed to open it; [permissionsPassword]: set to restrict printing,
 * copying and editing (an owner password). At least one is set; with both they must differ.
 */
data class ProtectRequest(val openPassword: String? = null, val permissionsPassword: String? = null) {
    override fun toString() = "ProtectRequest(open=${openPassword != null}, restrict=${permissionsPassword != null})"
}

/**
 * What a PDF that opens forbids: nothing ([NONE]), the permission bits in [flags], or [unknown] when it could not be read.
 * Unknown is never taken for "no limits": the person is told instead.
 */
data class PdfLimits(val flags: Int? = null, val unknown: Boolean = false) {
    /** False only when the PDF is known to forbid printing. */
    val canPrint: Boolean get() = flags == null || AccessPermission(flags).canPrint()

    /** False only when the PDF is known to forbid copying its text and pictures. */
    val canCopy: Boolean get() = flags == null || AccessPermission(flags).canExtractContent()

    /** False only when the PDF is known to forbid changing its contents. */
    val canChange: Boolean get() = flags == null || AccessPermission(flags).canModify()

    /** Adding, removing, turning and ordering pages, and bookmarks: a right of its own, also part of [canChange]. */
    val canArrangePages: Boolean get() = canChange || AccessPermission(flags!!).canAssembleDocument()

    /** Notes and marks on the pages: a right of their own, also part of [canChange]. */
    val canMarkUp: Boolean get() = canChange || AccessPermission(flags!!).canModifyAnnotations()

    /** Filling in and signing a form: a right of its own, also part of [canMarkUp]. */
    val canFillIn: Boolean get() = canMarkUp || AccessPermission(flags!!).canFillInForm()

    /** Whether it is known to forbid anything at all (an open password alone can come with every right). */
    val limited: Boolean
        get() = flags != null && AccessPermission(flags).run {
            !(canPrint() && canPrintFaithful() && canExtractContent() && canModify() && canAssembleDocument() && canModifyAnnotations() && canFillInForm())
        }

    /** The strictest of both: a right stays only where both PDFs give it. */
    operator fun plus(other: PdfLimits) = PdfLimits(
        flags = if (flags != null && other.flags != null) flags and other.flags else flags ?: other.flags,
        unknown = unknown || other.unknown
    )

    companion object {
        val NONE = PdfLimits()
        val UNKNOWN = PdfLimits(unknown = true)
    }
}

/** The password opens the PDF, but only its permissions (owner) password may take its limits off. */
class PermissionsPasswordNeededException : Exception()

object PdfSecurity {
    /**
     * PDF passwords can be attacked offline, and the PDF key derivation is far cheaper to guess against than
     * the backup's PBKDF2, so short ones offer little protection.
     */
    const val MIN_PASSWORD_LENGTH = 8

    /** Writes [destination] encrypted with [password] and returns its page count, so callers need not reopen it. */
    fun protect(source: File, destination: File, password: String, enforceMinimum: Boolean = true): Int =
        protect(source, destination, ProtectRequest(openPassword = password), enforceMinimum)

    /**
     * T8: writes [destination] protected as [request] asks and returns its page count.
     *
     * - A password to open only: that password is also the owner password, so whoever has it can print, copy, edit and
     *   fill the file (a random owner password would make the restrictions impossible for the user to lift later).
     * - Restrictions only: the file opens without a password; printing, copying, editing, commenting, form filling and
     *   page assembly are denied, and the permissions password lifts them.
     * - Both: the open password opens the file with those restrictions; the (different) permissions password lifts them.
     */
    fun protect(source: File, destination: File, request: ProtectRequest, enforceMinimum: Boolean = true): Int {
        val open = request.openPassword
        val owner = request.permissionsPassword
        require(open != null || owner != null) { "Nothing to protect with" }
        // Re-protecting a result with the password the user already typed to open the file must not refuse a short one.
        if (enforceMinimum && listOfNotNull(open, owner).any { it.length < MIN_PASSWORD_LENGTH }) {
            throw UserFacingPluralException(R.plurals.err_pdf_password_too_short, MIN_PASSWORD_LENGTH, MIN_PASSWORD_LENGTH)
        }
        // With both, the same word for both would open the file with every right: the restrictions would mean nothing.
        userRequire(open == null || owner == null || open != owner, R.string.r7_protect_err_same_passwords)
        return encrypt(source, destination, owner ?: open.orEmpty(), open.orEmpty()) { if (owner == null) AccessPermission() else restrictedPermissions() }
    }

    /**
     * The permission flags (the P entry) of a PDF that opens without a password but carries restrictions, or null when it
     * has none (not encrypted, or opened with every right). A PDF that needs a password throws [InvalidPasswordException].
     */
    fun restrictionFlags(file: File): Int? = PDDocument.load(file, SCRATCH()).use(::restrictionsOf)

    /**
     * The limits of the PDF at [uri], opened with [password] when it needs one. [PdfLimits.UNKNOWN] when it cannot be read
     * or the password does not fit. A protected PDF always says /Encrypt in its trailer or cross-reference stream, neither
     * of which is ever compressed, so a file without the word has no limits: most files are not parsed at all, and a
     * damaged one that PDFBox cannot parse (Repair) is not reported as limited.
     */
    fun limits(context: android.content.Context, uri: android.net.Uri, password: String? = null): PdfLimits = try {
        fun open() = context.contentResolver.openInputStream(uri) ?: throw java.io.FileNotFoundException()
        if (!open().use { mentions(it, "/Encrypt") }) PdfLimits.NONE
        else open().use { stream ->
            PDDocument.load(stream, password.orEmpty(), SCRATCH()).use { document -> PdfLimits(flags = restrictionsOf(document)) }
        }
    } catch (interrupted: InterruptedException) {
        throw interrupted
    } catch (_: Exception) {
        PdfLimits.UNKNOWN
    }

    /** Whether [password] is the permissions (owner) password of the PDF at [uri]: it opens it with every right. */
    fun isPermissionsPassword(context: android.content.Context, uri: android.net.Uri, password: String): Boolean = try {
        (context.contentResolver.openInputStream(uri) ?: throw java.io.FileNotFoundException()).use { stream ->
            PDDocument.load(stream, password, SCRATCH()).use { document -> restrictionsOf(document) == null }
        }
    } catch (_: InvalidPasswordException) {
        false
    }

    /** Whether the bytes of [stream] hold the PDF name [name] (with its "/"). */
    internal fun mentions(stream: java.io.InputStream, name: String): Boolean {
        val word = name.toByteArray(Charsets.US_ASCII)
        val buffer = ByteArray(64 * 1024)
        var matched = 0
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) return false
            for (i in 0 until read) {
                // "/" is only the first byte of the word, so a mismatch can restart nowhere else.
                matched = if (buffer[i] == word[matched]) matched + 1 else if (buffer[i] == word[0]) 1 else 0
                if (matched == word.size) return true
            }
        }
    }

    private fun restrictionsOf(document: PDDocument): Int? =
        if (!document.isEncrypted) null else document.currentAccessPermission.takeIf { !it.isOwnerPermission }?.permissionBytes

    /**
     * Puts the restrictions [permissionFlags] on [file] itself (see [restrict]); false, with [file] unchanged, when that
     * fails. [openPassword] is the password [file] is already locked with: it still opens the file, now with the limits.
     * [permissionsPassword]: as in [restrict].
     */
    fun restrictInPlace(file: File, permissionFlags: Int, openPassword: String? = null, permissionsPassword: String? = null): Boolean {
        val staged = File(file.parentFile, file.name + ".protecting")
        return try {
            restrict(file, staged, permissionFlags, openPassword.orEmpty(), permissionsPassword)
            // A rename only: a copy that stopped half way would leave a damaged file behind.
            staged.renameTo(file)
        } catch (error: Exception) {
            if (error is InterruptedException || error is kotlinx.coroutines.CancellationException) throw error
            false
        } finally {
            staged.delete()
        }
    }

    /**
     * Writes [destination] with the restrictions [permissionFlags] (as [restrictionFlags] read them from another PDF) and
     * no password to open, and returns its page count. For a copy made from a restricted PDF whose permissions password
     * is not known: the owner password is fresh and random and kept nowhere, so the copy stays as restricted as its source
     * (readers honour the same "no printing, copying or editing") and nobody, the user included, can lift them.
     * [openPassword] opens [source], and then [destination] too; empty when no password is needed.
     * [permissionsPassword] is set when the person did type the source's: it lifts the limits of the copy too.
     */
    fun restrict(source: File, destination: File, permissionFlags: Int, openPassword: String = "", permissionsPassword: String? = null): Int {
        val owner = permissionsPassword ?: ByteArray(24).also { java.security.SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        return encrypt(source, destination, owner, openPassword, sourcePassword = openPassword) { AccessPermission(permissionFlags) }
    }

    private fun encrypt(
        source: File, destination: File, ownerPassword: String, userPassword: String, sourcePassword: String = "",
        permissions: () -> AccessPermission
    ): Int {
        destination.parentFile?.mkdirs()
        // AES-256 first; a device whose crypto provider rejects it still gets AES-128 rather than a failure.
        var failure: Exception? = null
        for (keyLength in intArrayOf(256, 128)) {
            try {
                PDDocument.load(source, sourcePassword, SCRATCH()).use { document ->
                    val policy = StandardProtectionPolicy(ownerPassword, userPassword, permissions()).apply {
                        encryptionKeyLength = keyLength
                        isPreferAES = true
                    }
                    document.protect(policy)
                    document.save(destination)
                    return document.numberOfPages
                }
            } catch (error: Exception) {
                failure = error
                destination.delete()
            }
        }
        // The library's own message is English parser text, so the user gets the plain translated reason and the
        // detail stays in the cause.
        userError(R.string.err_could_not_protect_pdf_unsupported, cause = failure)
    }

    /** Opens, but cannot be printed, copied or edited: every right off, except reading with assistive technology. */
    private fun restrictedPermissions() = AccessPermission().apply {
        setCanPrint(false)
        setCanPrintFaithful(false)
        setCanExtractContent(false)
        setCanModify(false)
        setCanModifyAnnotations(false)
        setCanFillInForm(false)
        setCanAssembleDocument(false)
        // Screen readers may still read the text aloud (accessibility is not a way to copy the file).
        setCanExtractForAccessibility(true)
    }

    /**
     * How a PDF is protected, found with PDFBox rather than the system renderer: the renderer's errors
     * for protected files differ between Android versions, but this answer does not.
     */
    fun protection(file: File): PdfProtection = try {
        PDDocument.load(file, SCRATCH()).use { if (it.isEncrypted) PdfProtection.RESTRICTED_ONLY else PdfProtection.NONE }
    } catch (error: InvalidPasswordException) {
        PdfProtection.PASSWORD_REQUIRED
    }

    /**
     * Writes [destination] without any protection and returns its page count, so callers need not reopen it.
     * [removesLimits]: the copy is for the person to keep (Unlock), not a working copy of the app's own, so a PDF with
     * limits needs its permissions password; one that only opens it throws [PermissionsPasswordNeededException] and
     * nothing is written.
     */
    fun unlock(source: File, destination: File, password: String, removesLimits: Boolean = false): Int {
        destination.parentFile?.mkdirs()
        return PDDocument.load(source, password, SCRATCH()).use { document ->
            if (removesLimits && PdfLimits(restrictionsOf(document)).limited) throw PermissionsPasswordNeededException()
            document.isAllSecurityToBeRemoved = true
            document.save(destination)
            document.numberOfPages
        }
    }

    /**
     * Streams go to a scratch file rather than the heap (as PdfToolsEngine.openPdf does): Protect and Unlock read and
     * rewrite the whole file, and a 50 MB PDF held in memory twice ran the app out of memory.
     */
    @Suppress("FunctionName")
    private fun SCRATCH() = MemoryUsageSetting.setupTempFileOnly()
}
