package com.example.scanpro.feature.tools

import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import android.net.Uri
import android.os.Looper
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RecentPdfStore
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.imaging.PageInsertion
import com.example.scanpro.imaging.PageSpec
import com.example.scanpro.imaging.PdfLimits
import com.example.scanpro.imaging.PdfProtection
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.PdfToolsEngine
import com.example.scanpro.imaging.SplitMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.zip.ZipFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asExecutor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * F601: tools on a password-protected PDF. Its split parts are locked again (they used to leave open inside a zip), and
 * "Try again" keeps the unlocked working copy (it used to be deleted just before the tool ran on it).
 */
class ProtectedSourceToolsTest : RepositoryTestBase() {
    private val password = "open-sesame-42"
    /** The protected PDF the unlocked copies here stand for. */
    private val origin = Uri.parse("content://files/contract.pdf")

    private lateinit var operations: OperationRunner

    private fun viewModel(): PdfToolsViewModel {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val notifications = AppNotifications(context, SettingsStore(context))
        operations = OperationRunner(context, DocumentLibrary(repository, scope), scope, notifications)
        return PdfToolsViewModel(context, RecentPdfStore(context), ToolResultsStore(context), ocr, operations, notifications)
    }

    private fun waitFor(what: String, done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 30_000
        while (!done() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(20)
        }
        assertTrue("timed out waiting for $what", done())
    }

    private fun field(name: String) = PdfToolsViewModel::class.java.getDeclaredField(name).apply { isAccessible = true }

    /**
     * Puts [vm] where it is after the user typed the password of a protected PDF: an unlocked working copy and the
     * password to lock results with again. Set directly, because Robolectric's stand-in PdfRenderer opens any file, so
     * the app's own check never asks for a password here.
     */
    private fun unlock(vm: PdfToolsViewModel, pages: Int): Uri {
        val dir = File(context.cacheDir, "protected_${System.nanoTime()}").apply { mkdirs() }
        val copy = File(dir, "contract.pdf")
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage()) }; doc.save(copy) }
        field("unlocked").set(vm, UnlockedSource(copy, origin, password, PdfLimits.NONE))
        return Uri.fromFile(copy)
    }

    @Test fun splitPartsOfAProtectedPdfAreLockedAgain() {
        val vm = viewModel()
        val copy = unlock(vm, pages = 3)
        vm.split(copy, SplitMode.SINGLE_PAGES, "", 1)
        val deadline = System.currentTimeMillis() + 60_000
        while (vm.result.value == null && vm.failure.value == null && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(20)
        }
        assertTrue(
            "no split result: progress=${vm.progress.value} message=${vm.message.value} failure=${vm.failure.value}",
            vm.result.value != null || vm.failure.value != null
        )
        assertEquals(null, vm.failure.value)
        val zip = vm.result.value!!.outputFile
        assertTrue("three parts leave as a zip: ${zip.name}", zip.name.endsWith(".zip"))
        val out = File(context.cacheDir, "unzipped_${System.nanoTime()}").apply { mkdirs() }
        val parts = ZipFile(zip).use { z ->
            z.entries().toList().map { entry -> File(out, File(entry.name).name).also { f -> z.getInputStream(entry).use { i -> f.outputStream().use(i::copyTo) } } }
        }
        assertEquals(3, parts.size)
        parts.forEach { assertEquals("${it.name} must need the password", PdfProtection.PASSWORD_REQUIRED, PdfSecurity.protection(it)) }
    }

    /** A PDF that needs a password and also forbids printing or copying: a result made from it does both again. */
    @Test fun aResultFromAProtectedPdfWithLimitsIsLockedAndLimitedAgain() {
        val vm = viewModel()
        val open = File(context.filesDir, "open_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> repeat(2) { doc.addPage(PDPage()) }; doc.save(open) }
        val source = File(context.filesDir, "limited_${System.nanoTime()}.pdf")
        PdfSecurity.protect(open, source, com.example.scanpro.imaging.ProtectRequest(openPassword = password, permissionsPassword = "owner-secret-1"))
        // The password question itself cannot come up here (see unlock), so its answer is given directly.
        PdfToolsViewModel::class.java.getDeclaredMethod("unlockForTool", String::class.java, Uri::class.java, String::class.java)
            .apply { isAccessible = true }.invoke(vm, "rotate", Uri.fromFile(source), password)
        // It forbids changes: the password that opens it is not enough (protect-2).
        waitFor("the permissions question") { vm.sourcePassword.value?.purpose == com.example.scanpro.feature.tools.edit.PasswordPurpose.PERMISSIONS && vm.progress.value == null }
        assertEquals(null, vm.toolReady.value)
        vm.submitSourcePassword("owner-secret-1")
        waitFor("the unlocked copy") { vm.toolReady.value != null && vm.progress.value == null }
        val copy = vm.toolReady.value!!.uri
        assertEquals("its own permissions password could not be put back", null, vm.originalToOverwrite(copy, locked = true))

        vm.organize("rotate", copy, emptyList(), emptyList(), mapOf(0 to 90))
        waitFor("the result") { vm.progress.value == null && (vm.result.value != null || vm.failure.value != null) }
        assertEquals(null, vm.failure.value)
        val made = vm.result.value!!.outputFile
        assertEquals(PdfProtection.PASSWORD_REQUIRED, PdfSecurity.protection(made))
        PDDocument.load(made, password).use { doc ->
            assertEquals(90, doc.getPage(0).rotation)
            assertTrue("still limited", !doc.currentAccessPermission.isOwnerPermission)
            PDDocument.load(source, password).use { assertEquals(it.currentAccessPermission.permissionBytes, doc.currentAccessPermission.permissionBytes) }
        }
    }

    @Test fun tryAgainKeepsTheUnlockedCopy() {
        val vm = viewModel()
        val copy = unlock(vm, pages = 2)
        val file = File(copy.path!!)
        assertTrue(file.exists())
        // What the failure dialog's "Try again" does: the same tool on the working copy itself.
        vm.prepareTool("compress", copy)
        waitFor("the tool to be ready again") { vm.toolReady.value?.uri == copy && vm.sourcePassword.value == null }
        assertTrue("the unlocked copy must still be there", file.exists())
        assertEquals("its password must still be kept to lock the result again", origin to password, vm.protectedSource(copy))
    }

    private fun waitForTheEnd(vm: PdfToolsViewModel) =
        waitFor("the run to end") { vm.progress.value == null && vm.currentJob.value == null && (vm.result.value != null || vm.failure.value != null) }

    /** F883: with the tool in the background another file is opened (File info, Repair, Compare): its result came out open. */
    @Test fun anotherFileOpenedMeanwhileDoesNotLeaveTheResultWithoutItsPassword() {
        val vm = viewModel()
        val copy = unlock(vm, pages = 2)
        whileToolRunsAreHeld {
            vm.organize("rotate", copy, emptyList(), emptyList(), mapOf(0 to 90))
            vm.forgetUnlockedSource()
            assertTrue("the run still has to read it", File(copy.path!!).exists())
        }
        waitForTheEnd(vm)
        assertNull(vm.failure.value)
        assertEquals(PdfProtection.PASSWORD_REQUIRED, PdfSecurity.protection(vm.result.value!!.outputFile))
        assertTrue("the open copy goes with its run", !File(copy.path!!).exists())
    }

    @Test fun norItsSplitParts() {
        val vm = viewModel()
        val copy = unlock(vm, pages = 2)
        whileToolRunsAreHeld {
            vm.split(copy, SplitMode.SINGLE_PAGES, "", 1, output = com.example.scanpro.imaging.SplitOutput.SEPARATE)
            vm.forgetUnlockedSource()
        }
        waitForTheEnd(vm)
        assertNull(vm.failure.value)
        assertEquals(2, vm.result.value!!.parts.size)
        vm.result.value!!.parts.forEach { assertEquals(it.name, PdfProtection.PASSWORD_REQUIRED, PdfSecurity.protection(it)) }
    }

    /** Try again needs a file: the open copy is gone by then, so it is the protected PDF, whose password is asked again. */
    @Test fun aFailedRunWhoseCopyWasLetGoNamesTheProtectedPdf() {
        val vm = viewModel()
        val copy = unlock(vm, pages = 1)
        File(copy.path!!).writeText("no PDF any more")
        var open = OpenedTool("rotate", copy)
        vm.openedTool = { open }
        whileToolRunsAreHeld {
            vm.organize("rotate", copy, emptyList(), emptyList(), mapOf(0 to 90))
            open = OpenedTool("compress_img", Uri.parse("content://files/photo.jpg"))
            vm.forgetUnlockedSource()
        }
        waitForTheEnd(vm)
        assertNotNull(vm.failure.value)
        assertEquals("not the tool opened since", OpenedTool("rotate", origin), vm.ranTool.value)
    }

    @Test fun aToolThatNeverReadsTheOpenedPdfIsNotLockedWithItsPassword() {
        val vm = viewModel()
        val copy = unlock(vm, pages = 1)
        val other = File(context.cacheDir, "other_${System.nanoTime()}.pdf").also { file -> PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(file) } }
        vm.repair(Uri.fromFile(other))
        waitForTheEnd(vm)
        assertNull(vm.failure.value)
        assertEquals(PdfProtection.NONE, PdfSecurity.protection(vm.result.value!!.outputFile))
        assertTrue("and that PDF is closed", !File(copy.path!!).exists())
    }

    /** F883: Cancel on the password of the PDF to insert used to close the arranged one, with its unlocked copy. */
    @Test fun cancellingTheInsertedPdfsPasswordKeepsTheArrangedOneOpen() {
        val vm = viewModel()
        val copy = unlock(vm, pages = 2)
        val other = File(context.cacheDir, "locked_${System.nanoTime()}.pdf").also { file ->
            PDDocument().use { doc ->
                doc.addPage(PDPage())
                doc.protect(StandardProtectionPolicy("pw", "pw", AccessPermission()).apply { encryptionKeyLength = 128 })
                doc.save(file)
            }
        }
        vm.insertPages(copy, listOf(PageSpec(0), PageSpec(1)), PageInsertion(Uri.fromFile(other), null, 1))
        waitFor("the question") { vm.sourcePassword.value != null && vm.currentJob.value == null }
        vm.cancelSourcePassword()
        assertTrue(File(copy.path!!).exists())
        assertTrue("and can still be saved locked", vm.isUnlockedCopy(copy))
    }

    /** F884: a slow check left in the background kept its banner, with a Stop that did nothing. */
    @Test fun aCheckLeftInTheBackgroundTakesItsBannerWithIt() {
        val vm = viewModel()
        val file = File(context.cacheDir, "locked_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(file) }
        PdfToolsViewModel::class.java.getDeclaredMethod("unlockForTool", String::class.java, Uri::class.java, String::class.java)
            .apply { isAccessible = true }.invoke(vm, "rotate", Uri.fromFile(file), password)
        vm.keepUsingTheApp()
        assertTrue(vm.minimised.value)
        waitFor("the check") { vm.currentJob.value == null && vm.toolReady.value != null }
        assertTrue(!vm.minimised.value)
        assertNull(operations.backgroundTool.value)
    }

    /** A one-page PDF with one text field, "name", saved as the working copy of [vm] (see [unlock]). */
    private fun unlockForm(vm: PdfToolsViewModel): Uri {
        val dir = File(context.cacheDir, "protected_form_${System.nanoTime()}").apply { mkdirs() }
        val copy = File(dir, "form_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            val page = PDPage().also { doc.addPage(it) }
            val form = PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }
            form.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }
            form.defaultAppearance = "/Helv 0 Tf 0 g"
            val textField = PDTextField(form).apply { partialName = "name"; defaultAppearance = "/Helv 12 Tf 0 g" }
            val widget = textField.widgets.first().apply { rectangle = PDRectangle(50f, 700f, 200f, 20f); this.page = page }
            page.annotations = listOf<PDAnnotation>(widget)
            form.fields.add(textField)
            doc.save(copy)
        }
        field("unlocked").set(vm, UnlockedSource(copy, origin, password, PdfLimits.NONE))
        return Uri.fromFile(copy)
    }

    /** Opens the form on [uri] and types a name into it, as the user would. */
    private fun openAndType(vm: PdfToolsViewModel, uri: Uri) {
        vm.openForm(uri)
        waitFor("the form to open") { vm.form.value != null && vm.progress.value == null }
        vm.updateFormValue("name", "Ada Lovelace")
    }

    /**
     * Runs [check] while no tool can start its work: every thread the tools pool can have is kept busy, and the pool
     * takes its work in order, so a run started in [check] waits behind them until [check] is over.
     */
    private fun whileToolRunsAreHeld(check: () -> Unit) {
        val release = CountDownLatch(1)
        val mostThreads = BackgroundWork.toolThreads(cores = Int.MAX_VALUE, lowMemory = false)
        repeat(mostThreads) { BackgroundWork.tools.asExecutor().execute { release.await() } }
        try { check() } finally { release.countDown() }
    }

    /**
     * B5: the fill itself works but locking the result again fails. The failure must bring the form back with what the
     * user typed (it used to come back only when the fill itself failed, so the entries were lost here).
     */
    @Test fun formEntriesComeBackWhenLockingTheResultAgainFails() {
        val vm = viewModel()
        val uri = unlockForm(vm)
        openAndType(vm, uri)
        // Where the filled result will be written, and beside it the staged locked copy. A folder that cannot be removed
        // in the staged copy's place makes locking again fail after the fill has worked.
        val output = PdfToolsEngine.outputLocation(context, "${PdfToolsEngine.sourceBaseName(context, uri)} filled.pdf")
        File(output.parentFile, output.name + ".protecting").apply { mkdirs() }.resolve("blocker").writeText("x")

        // Held until the check below has run: a run that fails before saveForm has even returned brings the form back
        // inside that call, which is right for the app but leaves nothing to see here (flaky in a full suite, R403).
        whileToolRunsAreHeld {
            vm.saveForm(flatten = false)
            assertNull("the form window closes while the fill runs", vm.form.value)
        }
        waitFor("the run to fail") { vm.failure.value != null && vm.progress.value == null }

        assertNull(vm.result.value)
        val restored = vm.form.value
        assertNotNull("the form must come back after a failed save", restored)
        assertEquals("Ada Lovelace", restored!!.values["name"])
        assertTrue("the result must never be kept unlocked", !output.exists())
    }

    /** A save that keeps its result does not bring the form back, and a later run cannot bring the old one back. */
    @Test fun aKeptResultDoesNotBringTheFormBack() {
        val vm = viewModel()
        val uri = unlockForm(vm)
        openAndType(vm, uri)

        vm.saveForm(flatten = false)
        waitFor("the result") { (vm.result.value != null || vm.failure.value != null) && vm.progress.value == null }
        assertNull("failure=${vm.failure.value}", vm.failure.value)
        assertNull(vm.form.value)

        // Another tool that fails afterwards must not resurrect the form that was saved.
        vm.openForm(Uri.fromFile(File(context.cacheDir, "missing_${System.nanoTime()}.pdf")))
        waitFor("the second run to fail") { vm.progress.value == null && vm.failure.value != null }
        assertNull(vm.form.value)
    }

    /** F934: a notice never names a document, also when a locked PDF stops a run while another app is open. */
    @Test fun theNoticeForALockedPdfDoesNotNameIt() {
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val dir = File(context.cacheDir, "locked_${System.nanoTime()}").apply { mkdirs() }
        fun pdf(name: String, locked: Boolean) = File(dir, name).also { file ->
            PDDocument().use { doc ->
                doc.addPage(PDPage())
                if (locked) doc.protect(StandardProtectionPolicy(password, password, AccessPermission()).apply { encryptionKeyLength = 128 })
                doc.save(file)
            }
        }.let { Uri.fromFile(it) }
        val open = pdf("letter.pdf", locked = false)
        val secret = pdf("Divorce papers.pdf", locked = true)
        val manager = shadowOf(context.getSystemService(android.app.NotificationManager::class.java))
        fun notice(run: (PdfToolsViewModel) -> Unit): String {
            manager.setNotificationsEnabled(true)
            context.getSystemService(android.app.NotificationManager::class.java).cancelAll()
            run(viewModel())
            waitFor("the notice") { manager.allNotifications.isNotEmpty() }
            val extras = manager.allNotifications.single().extras
            return listOf("android.title", "android.text", "android.bigText").joinToString(" ") { extras.getCharSequence(it)?.toString().orEmpty() }
        }
        val asked = context.getString(com.example.scanpro.R.string.notify_password_needed)
        val merged = notice { it.merge(listOf(open, secret)) }
        assertTrue(merged, asked in merged && "Divorce" !in merged)
        val inserted = notice { it.insertPages(open, listOf(PageSpec(0)), PageInsertion(secret, null, 1)) }
        assertTrue(inserted, asked in inserted && "Divorce" !in inserted)
    }
}
