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

    /** [restrictionFlags] of the PDF at [uri]; null also when it needs a password or cannot be read. */
    fun restrictionFlags(context: android.content.Context, uri: android.net.Uri): Int? = try {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            PDDocument.load(stream, SCRATCH()).use { document -> restrictionsOf(document) }
        }
    } catch (interrupted: InterruptedException) {
        throw interrupted
    } catch (_: Exception) {
        null
    }

    private fun restrictionsOf(document: PDDocument): Int? =
        if (!document.isEncrypted) null else document.currentAccessPermission.takeIf { !it.isOwnerPermission }?.permissionBytes

    /** Puts the restrictions [permissionFlags] on [file] itself (see [restrict]); false, with [file] unchanged, when that fails. */
    fun restrictInPlace(file: File, permissionFlags: Int): Boolean {
        val staged = File(file.parentFile, file.name + ".protecting")
        return try {
            restrict(file, staged, permissionFlags)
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
     */
    fun restrict(source: File, destination: File, permissionFlags: Int): Int {
        val random = ByteArray(24).also { java.security.SecureRandom().nextBytes(it) }
        val owner = random.joinToString("") { "%02x".format(it) }
        return encrypt(source, destination, owner, "") { AccessPermission(permissionFlags) }
    }

    private fun encrypt(source: File, destination: File, ownerPassword: String, userPassword: String, permissions: () -> AccessPermission): Int {
        destination.parentFile?.mkdirs()
        // AES-256 first; a device whose crypto provider rejects it still gets AES-128 rather than a failure.
        var failure: Exception? = null
        for (keyLength in intArrayOf(256, 128)) {
            try {
                PDDocument.load(source, SCRATCH()).use { document ->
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

    /** Writes [destination] without any protection and returns its page count, so callers need not reopen it. */
    fun unlock(source: File, destination: File, password: String): Int {
        destination.parentFile?.mkdirs()
        return PDDocument.load(source, password, SCRATCH()).use { document ->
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
