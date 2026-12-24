package com.example.scanpro.feature.tools

import android.net.Uri
import android.os.Looper
import com.example.scanpro.R
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RecentPdfStore
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.imaging.BatchStep
import com.example.scanpro.imaging.PageInsertion
import com.example.scanpro.imaging.PageSpec
import com.example.scanpro.imaging.PdfLimits
import com.example.scanpro.imaging.PdfProtection
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.PdfToolResult
import com.example.scanpro.imaging.ProtectRequest
import com.example.scanpro.imaging.SplitMode
import com.example.scanpro.imaging.SplitOutput
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * A PDF that opens without a password but limits printing, copying or editing: a tool's result keeps those limits (it
 * used to come out without them, and nothing said so). Unlock still removes them, with the permissions password (ToolsAskPermissionTest).
 */
class ToolsKeepLimitsTest : RepositoryTestBase() {
    private val vm by lazy {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val notifications = AppNotifications(context, SettingsStore(context))
        PdfToolsViewModel(
            context, RecentPdfStore(context), ToolResultsStore(context), ocr,
            OperationRunner(context, DocumentLibrary(repository, scope), scope, notifications), notifications
        )
    }

    private fun restricted(pages: Int = 3): File {
        vm
        val open = File(context.filesDir, "open_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage()) }; doc.save(open) }
        return File(context.filesDir, "contract_${System.nanoTime()}.pdf").also {
            PdfSecurity.protect(open, it, ProtectRequest(permissionsPassword = "owner-secret-1"))
        }
    }

    private fun result(): PdfToolResult {
        val deadline = System.currentTimeMillis() + 30_000
        while ((vm.progress.value != null || (vm.result.value == null && vm.failure.value == null)) && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(20)
        }
        assertNull(vm.failure.value)
        return vm.result.value!!
    }

    private fun assertLimited(source: File, made: File) {
        assertEquals("opens without a password, with limits", PdfProtection.RESTRICTED_ONLY, PdfSecurity.protection(made))
        assertEquals(PdfSecurity.restrictionFlags(source), PdfSecurity.restrictionFlags(made))
    }

    @Test fun rotatedPagesKeepTheLimits() {
        val source = restricted()
        assertNotNull(PdfSecurity.restrictionFlags(source))
        vm.organize("rotate", Uri.fromFile(source), emptyList(), emptyList(), mapOf(0 to 90))
        val made = result()
        assertLimited(source, made.outputFile)
        PDDocument.load(made.outputFile).use { assertEquals(90, it.getPage(0).rotation); assertEquals(3, it.numberOfPages) }
        assertFalse(made.message.contains(context.getString(R.string.tools_limits_not_kept)))
    }

    @Test fun everySplitPartKeepsTheLimits() {
        val source = restricted()
        vm.split(Uri.fromFile(source), SplitMode.EVERY_N_PAGES, "", 1, output = SplitOutput.SEPARATE)
        val made = result()
        assertEquals(3, made.parts.size)
        made.parts.forEach { assertLimited(source, it) }
    }

    /** Save a copy with nothing left to write copies the opened file as it is, limits and all. */
    @Test fun aCopySavedFromEditPdfKeepsTheLimits() {
        val source = restricted()
        vm.saveEditSession(Uri.fromFile(source), null, "copy", locked = false, notes = "", write = { _, _, _ -> error("nothing to write") }, source = Uri.fromFile(source))
        assertLimited(source, result().outputFile)
    }

    @Test fun batchFilesKeepTheLimits() {
        val source = restricted()
        vm.batch(listOf(Uri.fromFile(source)), listOf(BatchStep.Rotate(90)), null)
        assertLimited(source, result().outputFile)
    }

    @Test fun unlockStillRemovesThem() {
        vm.unlock(Uri.fromFile(restricted()), "owner-secret-1")
        assertEquals(PdfProtection.NONE, PdfSecurity.protection(result().outputFile))
    }

    /** Limits that cannot be put back leave the file as it was. */
    @Test fun aFileThatCannotBeLimitedStaysAsItIs() {
        vm
        val broken = File(context.filesDir, "broken.pdf").apply { writeText("not a pdf") }
        assertFalse(PdfSecurity.restrictInPlace(broken, -3904))
        assertEquals("not a pdf", broken.readText())
        assertTrue(File(broken.parentFile, broken.name + ".protecting").exists().not())
    }

    // ---- Several sources: the strictest of their limits ----------------------------------------------------------------

    private fun plain(pages: Int = 1, words: String = "Clause one"): File {
        vm
        return File(context.filesDir, "plain_${System.nanoTime()}.pdf").also { file ->
            PDDocument().use { doc ->
                repeat(pages) {
                    val page = PDPage().also(doc::addPage)
                    PDPageContentStream(doc, page).use { it.beginText(); it.setFont(PDType1Font.HELVETICA, 12f); it.newLineAtOffset(72f, 700f); it.showText(words); it.endText() }
                }
                doc.save(file)
            }
        }
    }

    private fun limited(words: String = "Clause one", limit: AccessPermission.() -> Unit) = File(context.filesDir, "limited_${System.nanoTime()}.pdf").also {
        PdfSecurity.restrict(plain(words = words), it, AccessPermission().apply(limit).permissionBytes)
    }

    private val note get() = context.getString(R.string.tools_limits_not_kept)

    @Test fun aMergedFileKeepsTheLimitsOfARestrictedSource() {
        val source = restricted()
        vm.merge(listOf(plain(), source).map(Uri::fromFile))
        val made = result()
        assertLimited(source, made.outputFile)
        assertFalse(made.message.contains(note))
    }

    @Test fun aMergedFileForbidsWhatAnyOfItsSourcesForbids() {
        val noPrinting = limited { setCanPrint(false) }
        val noCopying = limited { setCanExtractContent(false) }
        vm.merge(listOf(noPrinting, noCopying).map(Uri::fromFile))
        PDDocument.load(result().outputFile).use { doc ->
            val rights = doc.currentAccessPermission
            assertFalse(rights.isOwnerPermission)
            assertFalse(rights.canPrint()); assertFalse(rights.canExtractContent())
            assertTrue("a right both give stays", rights.canModify())
        }
    }

    @Test fun pagesInsertedFromARestrictedFileBringItsLimits() {
        val source = restricted()
        vm.insertPages(Uri.fromFile(plain(2)), listOf(PageSpec(0), PageSpec(1)), PageInsertion(Uri.fromFile(source), null, 1))
        val made = result()
        assertEquals(5, made.pageCount)
        assertLimited(source, made.outputFile)
    }

    @Test fun aComparisonKeepsTheLimitsOfEitherFile() {
        val source = limited("Clause two") { setCanExtractContent(false) }
        vm.compare(Uri.fromFile(source), Uri.fromFile(plain(words = "Clause three")), ignoreCase = false)
        val made = result()
        assertLimited(source, made.outputFile)
        assertFalse(made.message.contains(note))
    }

    // ---- Limits that are not known --------------------------------------------------------------------------------------

    @Test fun limitsAreKnownNoneOrUnknown() {
        val source = restricted()
        fun of(file: File) = PdfSecurity.limits(context, Uri.fromFile(file))
        assertEquals(PdfLimits(PdfSecurity.restrictionFlags(source)), of(source))
        assertEquals(PdfLimits.NONE, of(plain()))
        assertEquals("gone", PdfLimits.UNKNOWN, of(File(context.filesDir, "gone.pdf")))
        assertEquals("damaged, but never protected", PdfLimits.NONE, of(File(context.filesDir, "damaged.pdf").apply { writeText("%PDF-1.4 nothing more") }))
        assertEquals("damaged and protected", PdfLimits.UNKNOWN, of(File(context.filesDir, "damaged2.pdf").apply { writeText("%PDF-1.4 trailer << /Encrypt 5 0 R >>") }))
        assertEquals(PdfLimits(0b0100, unknown = true), PdfLimits(0b0110) + PdfLimits(0b1100) + PdfLimits.UNKNOWN + PdfLimits.NONE)
    }

    /** The original was deleted or moved while it was being edited: the limits read when it was opened still hold. */
    @Test fun aCopySavedAfterTheOriginalIsGoneKeepsTheLimitsReadAtTheStart() {
        val source = restricted()
        val flags = PdfSecurity.restrictionFlags(source)
        val limits = PdfSecurity.limits(context, Uri.fromFile(source))
        val copy = plain(3)
        assertTrue(source.delete())
        vm.saveEditSession(Uri.fromFile(copy), null, "copy", locked = false, notes = "", write = { _, _, _ -> error("nothing to write") }, source = Uri.fromFile(source), limitsAtOpen = limits)
        assertEquals(flags, PdfSecurity.restrictionFlags(result().outputFile))
    }

    @Test fun limitsThatCannotBeReadAreSaid() {
        val copy = plain(3)
        val gone = Uri.fromFile(File(context.filesDir, "gone.pdf"))
        vm.saveEditSession(Uri.fromFile(copy), null, "copy", locked = false, notes = "", write = { _, _, _ -> error("nothing to write") }, source = gone)
        assertTrue(result().message.contains(note))
    }
}
