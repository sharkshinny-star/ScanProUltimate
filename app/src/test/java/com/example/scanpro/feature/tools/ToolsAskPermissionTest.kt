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
import com.example.scanpro.feature.tools.edit.PasswordPurpose
import com.example.scanpro.feature.viewer.PdfPermissionGate
import com.example.scanpro.feature.viewer.PdfRight
import com.example.scanpro.imaging.PageInsertion
import com.example.scanpro.imaging.PageSpec
import com.example.scanpro.imaging.PdfLimits
import com.example.scanpro.imaging.PdfProtection
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.PermissionsPasswordNeededException
import com.example.scanpro.imaging.ProtectRequest
import com.example.scanpro.imaging.TextExportFormat
import com.example.scanpro.model.OcrScript
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * protect-2: a PDF that opens but "can't be printed, copied or edited" was edited by the app's own tools, and unlocked by
 * Unlock, without its permissions password. Both ask for it now; a right the PDF does give is not asked about.
 */
class ToolsAskPermissionTest : RepositoryTestBase() {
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

    private fun file(name: String) = File(context.filesDir, "${name}_${System.nanoTime()}.pdf")

    private fun plain(): File {
        vm
        return file("open").also { made -> PDDocument().use { doc -> repeat(2) { doc.addPage(PDPage()) }; doc.save(made) } }
    }

    private fun restricted(open: String? = null, owner: String = OWNER): File =
        plain().let { source -> file("contract").also { PdfSecurity.protect(source, it, ProtectRequest(openPassword = open, permissionsPassword = owner)) } }

    private fun limited(limit: AccessPermission.() -> Unit): File =
        plain().let { source -> file("limited").also { PdfSecurity.restrict(source, it, AccessPermission().apply(limit).permissionBytes) } }

    /** Needs [OPEN] to open and forbids nothing. */
    private fun openOnly(): File = plain().let { source ->
        file("statement").also { made ->
            PDDocument.load(source).use { it.protect(StandardProtectionPolicy(OWNER, OPEN, AccessPermission()).apply { encryptionKeyLength = 128 }); it.save(made) }
        }
    }

    private fun waitFor(what: String, done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 30_000
        while (!done() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(20)
        }
        assertTrue("timed out waiting for $what, failure: ${vm.failure.value}", done())
    }

    private fun prepare(tool: String, uri: Uri) {
        vm.clearToolReady()
        vm.prepareTool(tool, uri)
        waitFor("$tool or its question") { vm.progress.value == null && (vm.toolReady.value != null || vm.sourcePassword.value != null) }
    }

    private fun answer(password: String) {
        val attempt = vm.sourcePassword.value!!.attempt
        vm.submitSourcePassword(password)
        waitFor("the answer") { vm.progress.value == null && (vm.toolReady.value != null || (vm.sourcePassword.value?.attempt ?: attempt) != attempt) }
    }

    private fun result(): File {
        waitFor("the result") { vm.progress.value == null && (vm.result.value != null || vm.failure.value != null) }
        assertNull(vm.failure.value)
        return vm.result.value!!.outputFile
    }

    // ---- Tools that change the PDF -------------------------------------------------------------------------------------

    @Test fun editMarkUpSignAndPageToolsStartOnlyWithThePermissionsPassword() {
        for (tool in listOf("edit_pdf", "annotate", "sign", "fill", "rotate", "compress", "protect")) {
            val uri = Uri.fromFile(restricted())
            prepare(tool, uri)
            assertNull("$tool waits for the password", vm.toolReady.value)
            assertEquals(PasswordPurpose.PERMISSIONS, vm.sourcePassword.value!!.purpose)
            assertFalse(vm.sourcePassword.value!!.wrongPassword)

            answer("not-the-password")
            assertNull("$tool: a wrong password opens nothing", vm.toolReady.value)
            assertTrue(vm.sourcePassword.value!!.wrongPassword)

            answer(OWNER)
            assertEquals(tool, vm.toolReady.value!!.tool)
            assertEquals(uri, vm.toolReady.value!!.uri)
            assertNull(vm.sourcePassword.value)

            prepare(tool, uri)
            assertNotNull("$tool: Try again on the same file does not ask twice", vm.toolReady.value)
            vm.forgetUnlockedSource()
            prepare(tool, uri)
            assertNull("$tool: opened anew, it asks again", vm.toolReady.value)
            vm.cancelSourcePassword()
        }
    }

    @Test fun fileInfoDoesNotAsk() {
        prepare("pdf_info", Uri.fromFile(restricted()))
        assertNotNull(vm.toolReady.value)
    }

    // ---- Tools that take text or pictures out (limit-1) ----------------------------------------------------------------

    @Test fun convertingToolsStartOnlyWithThePermissionsPassword() {
        for (tool in CONVERTING) {
            val uri = Uri.fromFile(restricted())
            prepare(tool, uri)
            assertNull("$tool waits for the password", vm.toolReady.value)
            assertEquals("it says copying, not changes", PasswordPurpose.COPY, vm.sourcePassword.value!!.purpose)
            vm.cancelSourcePassword()
            assertNull("$tool: cancelled, nothing opens", vm.toolReady.value)

            prepare(tool, uri)
            answer("not-the-password")
            assertNull("$tool: a wrong password opens nothing", vm.toolReady.value)
            assertTrue(vm.sourcePassword.value!!.wrongPassword)
            assertNull("nothing was made", vm.result.value)

            answer(OWNER)
            assertEquals(uri, vm.toolReady.value!!.uri)
            prepare(tool, uri)
            assertNotNull("$tool: Try again on the same file does not ask twice", vm.toolReady.value)
            vm.forgetUnlockedSource()
        }
    }

    @Test fun aPdfThatAllowsCopyingIsConvertedAtOnce() {
        val noChanges = limited { setCanModify(false); setCanPrint(false); setCanAssembleDocument(false) }
        for (file in listOf(noChanges, plain())) for (tool in CONVERTING) {
            prepare(tool, Uri.fromFile(file))
            assertNotNull(tool, vm.toolReady.value)
        }
    }

    /** [file] unlocked for [tool] with [OPEN]. Called directly: Robolectric's PdfRenderer opens any file, so the first question cannot come up here. */
    private fun unlockFor(tool: String, file: File) {
        PdfToolsViewModel::class.java.getDeclaredMethod("unlockForTool", String::class.java, Uri::class.java, String::class.java)
            .apply { isAccessible = true }.invoke(vm, tool, Uri.fromFile(file), OPEN)
        waitFor("$tool or its question") { vm.progress.value == null && (vm.toolReady.value != null || vm.sourcePassword.value != null) }
    }

    /** The password that opens it is not enough to take the text out, and the text says that it is no longer protected. */
    @Test fun aPdfWithAnOpenPasswordIsAskedAboutTooAndItsTextSaysItIsUnprotected() {
        vm
        val words = file("words").also { made ->
            PDDocument().use { doc ->
                val page = PDPage().also(doc::addPage)
                PDPageContentStream(doc, page).use { it.beginText(); it.setFont(PDType1Font.HELVETICA, 12f); it.newLineAtOffset(72f, 700f); it.showText("Quarterly figures for the board"); it.endText() }
                doc.save(made)
            }
        }
        val source = file("report").also { PdfSecurity.protect(words, it, ProtectRequest(openPassword = OPEN, permissionsPassword = OWNER)) }
        unlockFor("pdf2text", source)
        assertNull(vm.toolReady.value)
        assertEquals(PasswordPurpose.COPY, vm.sourcePassword.value!!.purpose)
        answer(OWNER)
        vm.pdfToText(vm.toolReady.value!!.uri, TextExportFormat.TEXT, OcrScript.LATIN)
        val made = result()
        assertTrue(made.readText().contains("Quarterly figures"))
        assertTrue(vm.result.value!!.message.contains(context.getString(R.string.msg_pdf_text_unprotected)))
    }

    /** Make searchable works on an unlocked copy, which has no limits: a word is copied under those of the PDF it came from. */
    @Test fun copyingAWordInMakeSearchableAsksAboutThePdfTheCopyCameFrom() {
        val source = plain().let { open ->
            file("no_copy").also { made ->
                PDDocument.load(open).use {
                    it.protect(StandardProtectionPolicy(OWNER, OPEN, AccessPermission().apply { setCanExtractContent(false) }).apply { encryptionKeyLength = 128 })
                    it.save(made)
                }
            }
        }
        unlockFor("ocr", source)
        val copy = vm.toolReady.value!!.uri
        val (from, password) = vm.protectedSource(copy)
        assertEquals(Uri.fromFile(source) to OPEN, from to password)

        val gate = PdfPermissionGate(context, from, password, CoroutineScope(Dispatchers.Unconfined), vm.forbiddenOn(copy))
        var copied = 0
        gate.run(PdfRight.COPY) { copied++ }
        assertNotNull("it asks", gate.question)
        assertFalse(runBlocking { gate.submit(OPEN) })
        assertEquals(0, copied)
        assertTrue(runBlocking { gate.submit(OWNER) })
        assertEquals(1, copied)

        val free = Uri.fromFile(plain())
        assertEquals("a PDF that is no copy is its own", free to null, vm.protectedSource(free))
    }

    @Test fun aPdfThatOnlyForbidsPrintingIsEditedAtOnce() {
        val uri = Uri.fromFile(limited { setCanPrint(false) })
        for (tool in listOf("edit_pdf", "annotate", "fill", "rotate", "compress")) {
            prepare(tool, uri)
            assertNotNull(tool, vm.toolReady.value)
        }
    }

    @Test fun theFinerRightsAreHonoured() {
        fun opens(uri: Uri, tool: String): Boolean { prepare(tool, uri); return (vm.toolReady.value != null).also { vm.cancelSourcePassword() } }
        val form = Uri.fromFile(limited { setCanModify(false); setCanModifyAnnotations(false); setCanAssembleDocument(false) })
        assertTrue(opens(form, "fill") && opens(form, "sign"))
        assertFalse(opens(form, "annotate") || opens(form, "rotate") || opens(form, "edit_pdf"))
        val comments = Uri.fromFile(limited { setCanModify(false); setCanAssembleDocument(false) })
        assertTrue(opens(comments, "annotate") && opens(comments, "fill"))
        assertFalse(opens(comments, "edit_pdf"))
        val pages = Uri.fromFile(limited { setCanModify(false); setCanModifyAnnotations(false); setCanFillInForm(false) })
        assertTrue(opens(pages, "organize"))
        assertFalse(opens(pages, "crop_pdf") || opens(pages, "fill"))
    }

    /** The result keeps the limits, and the password that was typed lifts them there too (a random one would shut its maker out). */
    @Test fun aResultKeepsTheLimitsUnderTheSamePassword() {
        val source = restricted()
        prepare("rotate", Uri.fromFile(source))
        answer(OWNER)
        vm.organize("rotate", Uri.fromFile(source), emptyList(), emptyList(), mapOf(0 to 90))
        val made = result()
        assertEquals(PdfSecurity.restrictionFlags(source), PdfSecurity.restrictionFlags(made))
        assertTrue(PdfSecurity.isPermissionsPassword(context, Uri.fromFile(made), OWNER))
    }

    /** ... but not when pages of another limited PDF were put in: that one's limits are not this password's to lift. */
    @Test fun anotherPdfsLimitsAreNotLiftedByThisOnesPassword() {
        val source = Uri.fromFile(restricted())
        prepare("organize", source)
        answer(OWNER)
        vm.insertPages(source, listOf(PageSpec(0, 0), PageSpec(1, 0)), PageInsertion(Uri.fromFile(restricted(owner = "someone-else-1")), null, 1))
        val made = result()
        assertNotNull(PdfSecurity.restrictionFlags(made))
        assertFalse(PdfSecurity.isPermissionsPassword(context, Uri.fromFile(made), OWNER))
    }

    /** The other PDF's limits are unknown until its open password is typed: only known ones may drop this PDF's password. */
    @Test fun aPdfThatNeedsAPasswordToOpenDoesNotLoseThePermissionsPassword() {
        for ((other, lifts) in listOf(openOnly() to true, restricted(OPEN, owner = "someone-else-1") to false)) {
            val source = Uri.fromFile(restricted())
            prepare("organize", source)
            answer(OWNER)
            vm.insertPages(source, listOf(PageSpec(0, 0), PageSpec(1, 0)), PageInsertion(Uri.fromFile(other), null, 1))
            waitFor("the other PDF's question") { vm.progress.value == null && vm.sourcePassword.value?.purpose == PasswordPurpose.INSERT }
            vm.submitSourcePassword(OPEN)
            val made = result()
            assertNotNull("the limits are kept", PdfSecurity.restrictionFlags(made))
            assertEquals(lifts, PdfSecurity.isPermissionsPassword(context, Uri.fromFile(made), OWNER))
            vm.clearResult()
        }
    }

    // ---- Unlock --------------------------------------------------------------------------------------------------------

    @Test fun unlockNeedsThePermissionsPassword() {
        for ((open, typed) in listOf(null to "", OPEN to OPEN)) {
            val source = restricted(open)
            val out = file("unlocked")
            assertThrows(PermissionsPasswordNeededException::class.java) { PdfSecurity.unlock(source, out, typed, removesLimits = true) }
            assertFalse("nothing is left behind", out.exists())

            val uri = Uri.fromFile(source)
            vm.unlock(uri, typed)
            waitFor("the question") { vm.progress.value == null && vm.passwordNeeded.value == uri }
            assertNull(vm.result.value)
            assertNull("a question, not an error", vm.failure.value)
            assertEquals(uri, vm.permissionsNeeded.value)
            assertEquals(typed.isNotEmpty(), vm.wrongPassword.value)
            vm.clearPasswordNeeded()

            vm.unlock(uri, OWNER)
            assertEquals(PdfProtection.NONE, PdfSecurity.protection(result()))
            vm.clearResult()
        }
    }

    /** Many files only need a password to open and forbid nothing: that password still unlocks them. */
    @Test fun aPdfWithEveryRightIsUnlockedWithItsOpenPassword() {
        vm.unlock(Uri.fromFile(openOnly()), OPEN)
        assertEquals(PdfProtection.NONE, PdfSecurity.protection(result()))
    }

    @Test fun everyToolThatOpensPagesHasItsRight() {
        (OPENS_PAGES - "pdf_info").forEach { assertNotNull(it, changeRightOf(it)) }
        assertTrue("each goes through the check", OPENS_PAGES.containsAll(CONVERTING))
        assertNull(changeRightOf("unlock"))
        assertTrue("not known: as before", PdfRight.entries.all { it.givenBy(PdfLimits.UNKNOWN) && it.givenBy(PdfLimits.NONE) })
    }

    private companion object {
        const val OWNER = "owner-secret-1"
        const val OPEN = "open-secret-1"
        val CONVERTING = listOf("pdf2img", "extract_images", "pdf2text", "pdf2excel", "translate")
    }
}
