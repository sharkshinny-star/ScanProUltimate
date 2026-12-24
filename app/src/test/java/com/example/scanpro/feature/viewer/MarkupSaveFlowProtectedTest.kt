package com.example.scanpro.feature.viewer

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfProtection
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.ProtectRequest
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The viewer's markup "Save as copy" of a protected PDF: the kept copy has the same password (the one typed to open the
 * PDF), or the same limits for a PDF that opens freely but forbids printing, copying or editing, as Share (M6, F765) and
 * Sign (F760) keep them. A copy that cannot be protected is deleted, never kept open.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MarkupSaveFlowProtectedTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    private fun plain(name: String): File {
        PDFBoxResourceLoader.init(ctx)
        val file = folder.newFile(name)
        PDDocument().use { doc -> repeat(2) { doc.addPage(PDPage()) }; doc.save(file) }
        return file
    }

    private fun annotations() = ViewerMarkup().run {
        add(newStroke(0, listOf(0.1f, 0.1f, 0.3f, 0.2f, 0.5f, 0.1f)))
        toAnnotations { 612f to 792f }
    }

    @Test
    fun aCopyMarkedUpFromAPasswordProtectedPdfKeepsThePassword() = runBlocking {
        val opened = plain("statement unlocked.pdf")
        val original = File(folder.root, "statement.pdf")
        PdfSecurity.protect(opened, original, "pw", enforceMinimum = false)
        val kept = mutableListOf<File>()
        val saver = ViewerMarkupSaver(ctx, { it.also(kept::add) })

        val copy = saver.saveAsCopy(Uri.fromFile(opened), "statement marked up", annotations(), flatten = false, author = "ScanPro") {
            lockMarkedUpCopy(ctx, it, Uri.fromFile(original), protectedPdf = true, password = "pw")
        }

        assertEquals(listOf(copy), kept)
        try {
            PDDocument.load(copy).close()
            fail("the marked-up copy opened without the password")
        } catch (_: InvalidPasswordException) {
        }
        PDDocument.load(copy, "pw").use { doc ->
            assertEquals(listOf("Ink"), doc.getPage(0).annotations.map { it.subtype })
        }
    }

    @Test
    fun aCopyMarkedUpFromARestrictedPdfKeepsTheSameLimits() = runBlocking {
        val original = File(folder.root, "contract.pdf")
        PdfSecurity.protect(plain("open.pdf"), original, ProtectRequest(permissionsPassword = "owner-secret-1"))
        val flags = PdfSecurity.restrictionFlags(original)
        assertNotNull(flags)
        val saver = ViewerMarkupSaver(ctx, { it })

        val copy = saver.saveAsCopy(Uri.fromFile(original), "contract marked up", annotations(), flatten = false, author = "ScanPro") {
            lockMarkedUpCopy(ctx, it, Uri.fromFile(original), protectedPdf = true, password = null)
        }

        assertEquals("opens without a password, with limits", PdfProtection.RESTRICTED_ONLY, PdfSecurity.protection(copy))
        assertEquals(flags, PdfSecurity.restrictionFlags(copy))
    }

    @Test
    fun aCopyMarkedUpFromAPdfWithAPasswordAndLimitsKeepsBoth() = runBlocking {
        val opened = plain("report unlocked.pdf")
        val original = File(folder.root, "report.pdf")
        PdfSecurity.protect(opened, original, ProtectRequest(openPassword = "pw", permissionsPassword = "owner-secret-1"), enforceMinimum = false)
        val flags = PDDocument.load(original, "pw").use { it.currentAccessPermission.permissionBytes }
        val saver = ViewerMarkupSaver(ctx, { it })

        val copy = saver.saveAsCopy(Uri.fromFile(opened), "report marked up", annotations(), flatten = false, author = "ScanPro") {
            lockMarkedUpCopy(ctx, it, Uri.fromFile(original), protectedPdf = true, password = "pw")
        }

        try {
            PDDocument.load(copy).close()
            fail("the marked-up copy opened without the password")
        } catch (_: InvalidPasswordException) {
        }
        PDDocument.load(copy, "pw").use { doc ->
            val rights = doc.currentAccessPermission
            assertFalse("the open password does not give every right", rights.isOwnerPermission)
            assertFalse("no printing, as in the source", rights.canPrint())
            assertFalse("no copying, as in the source", rights.canExtractContent())
            assertFalse("no editing, as in the source", rights.canModify())
            assertEquals(flags, rights.permissionBytes)
            assertEquals(listOf("Ink"), doc.getPage(0).annotations.map { it.subtype })
        }
    }

    @Test
    fun aCopyThatCannotBeProtectedIsDeletedAndNotKept() = runBlocking {
        val opened = plain("unlocked.pdf")
        val kept = mutableListOf<File>()
        val saver = ViewerMarkupSaver(ctx, { it.also(kept::add) })
        var written: File? = null

        try {
            saver.saveAsCopy(Uri.fromFile(opened), "broken marked up", annotations(), flatten = false, author = "ScanPro") { file ->
                written = file
                // The original cannot be read for its limits: the save fails rather than keep an unprotected copy.
                lockMarkedUpCopy(ctx, file, Uri.fromFile(File(folder.root, "gone.pdf")), protectedPdf = true, password = null)
            }
            fail("an unprotected copy was kept")
        } catch (_: Exception) {
        }

        assertTrue("nothing was kept", kept.isEmpty())
        assertFalse("the unprotected copy is deleted", written!!.exists())
    }

    @Test
    fun anUnprotectedPdfIsSavedAsItIs() = runBlocking {
        val opened = plain("notes.pdf")
        val copy = ViewerMarkupSaver(ctx, { it }).saveAsCopy(Uri.fromFile(opened), "notes marked up", annotations(), flatten = false, author = "ScanPro") {
            lockMarkedUpCopy(ctx, it, Uri.fromFile(opened), protectedPdf = false, password = null)
        }
        assertEquals(PdfProtection.NONE, PdfSecurity.protection(copy))
    }
}
