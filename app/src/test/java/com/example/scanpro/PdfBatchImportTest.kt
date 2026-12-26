package com.example.scanpro

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.ContentProvider
import android.content.ContentValues
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.operations.UiMessage
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.importedPdfTitle
import com.example.scanpro.imaging.FakePdfRenderer
import com.example.scanpro.imaging.FakePdfRendererPage
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.ProtectRequest
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Several PDFs imported together end with one message that names the files that did not come in; a PDF without usable
 * text is called what its file is called. The real queue, view model and import run on files of another app's provider.
 */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, shadows = [FakePdfRenderer::class, FakePdfRendererPage::class])
class PdfBatchImportTest : RepositoryTestBase() {
    private lateinit var scope: CoroutineScope
    private lateinit var operations: OperationRunner
    private lateinit var viewModel: AppViewModel
    private lateinit var notifications: AppNotifications

    @Before fun setUpQueue() {
        AppStrings.init(context)
        PDFBoxResourceLoader.init(context)
        FakePdfRenderer.reset(1)
        ocr.text = ""
        repository.importPdfWriter = { _, destination, _ -> destination.writeText("%PDF fake") }
        SharedPdfProvider.dir = File(context.cacheDir, "shared_${System.nanoTime()}").apply { mkdirs() }
        Robolectric.setupContentProvider(SharedPdfProvider::class.java, "test.shared.pdf")
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val settings = SettingsStore(context)
        val library = DocumentLibrary(repository, scope)
        // In view unless a test leaves the app: the notices are only for someone who is elsewhere.
        notifications = AppNotifications(context, settings).apply { appVisible = true }
        operations = OperationRunner(context, library, scope, notifications)
        viewModel = AppViewModel(FolderLock(settings, scope), context, repository, settings, operations, library)
    }

    @After fun tearDownQueue() = scope.cancel()

    private fun uri(name: String) = Uri.Builder().scheme("content").authority("test.shared.pdf").appendPath(name).build()

    private fun good(name: String): Uri {
        PDDocument().use { it.addPage(PDPage()); it.save(File(SharedPdfProvider.dir, name)) }
        return uri(name)
    }

    private fun empty(name: String): Uri = uri(name).also { File(SharedPdfProvider.dir, name).createNewFile() }

    private fun protectedPdf(name: String): Uri {
        good("plain.pdf")
        PdfSecurity.protect(File(SharedPdfProvider.dir, "plain.pdf"), File(SharedPdfProvider.dir, name), "securepass123")
        return uri(name)
    }

    /** Opens freely (or with [open]) but forbids printing, copying and changes. */
    private fun limitedPdf(name: String, open: String? = null): Uri {
        good("plain.pdf")
        PdfSecurity.protect(File(SharedPdfProvider.dir, "plain.pdf"), File(SharedPdfProvider.dir, name), ProtectRequest(open, "ownerpass123"))
        return uri(name)
    }

    private fun importOne(uri: Uri, password: String?): AppViewModel.PdfPasswordRequest? {
        viewModel.importPdf(uri, password)
        waitForQueue()
        return viewModel.pdfPasswordRequest.value
    }

    private fun importAll(vararg uris: Uri, leftOut: Int = 0): UiMessage? {
        viewModel.importPdfs(uris.toList(), leftOut)
        return waitForQueue()
    }

    private fun waitForQueue(): UiMessage? {
        val deadline = System.currentTimeMillis() + 30_000
        while (operations.busy.value) {
            check(System.currentTimeMillis() < deadline) { "the import never finished" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle()
        return operations.message.value
    }

    private fun titles() = runBlocking(Dispatchers.IO) { db.loadAll().map { it.title }.toSet() }

    @Test fun aFailedFileIsNamedAfterTheLastOne() {
        val message = importAll(good("good.pdf"), empty("bad.pdf"), good("good2.pdf"))!!
        assertTrue(message.isError)
        assertEquals("2 of 3 PDFs imported. Could not import: bad.pdf\n" + context.getString(R.string.err_file_empty), message.text)
        assertEquals(setOf("good", "good2"), titles())
        assertNull("several documents: none opens by itself", operations.openImportedRequest.value)
    }

    @Test fun allImportedIsSaidOnce() {
        val message = importAll(good("a.pdf"), good("b.pdf"))!!
        assertFalse(message.isError)
        assertEquals("2 PDFs imported", message.text)
    }

    @Test fun aProtectedFileAsksForItsPasswordAndIsNotAFailure() {
        val locked = protectedPdf("locked.pdf")
        assertEquals("1 PDF imported", importAll(good("a.pdf"), locked)!!.text)
        assertEquals(locked, viewModel.pdfPasswordRequest.value?.uri)
    }

    /** R413: the library's copy has no limits, so only the permissions password may make one. */
    @Test fun aPdfThatForbidsCopyingAsksForItsPermissionsPassword() {
        val limited = limitedPdf("limited.pdf")
        assertEquals(AppViewModel.PdfPasswordRequest(limited, wrongPassword = false, permissions = true), importOne(limited, null))
        assertEquals(AppViewModel.PdfPasswordRequest(limited, wrongPassword = true, permissions = true), importOne(limited, "not-the-one"))
        assertEquals("nothing is added without it", emptySet<String>(), titles())
        assertNull(importOne(limited, "ownerpass123"))
        assertEquals(setOf("limited"), titles())
    }

    @Test fun thePasswordThatOnlyOpensAPdfDoesNotLiftItsLimits() {
        val both = limitedPdf("both.pdf", open = "openpass123")
        assertEquals(AppViewModel.PdfPasswordRequest(both, wrongPassword = false, permissions = false), importOne(both, null))
        assertEquals(AppViewModel.PdfPasswordRequest(both, wrongPassword = false, permissions = true), importOne(both, "openpass123"))
        assertEquals("typed again, it is a wrong one", AppViewModel.PdfPasswordRequest(both, wrongPassword = true, permissions = true), importOne(both, "openpass123"))
        assertEquals(emptySet<String>(), titles())
        assertNull(importOne(both, "ownerpass123"))
        assertEquals(setOf("both"), titles())
    }

    @Test fun aPdfWithOnlyAnOpenPasswordIsImportedWithIt() {
        val locked = protectedPdf("locked.pdf")
        assertNull(importOne(locked, "securepass123"))
        assertEquals(setOf("locked"), titles())
    }

    @Test fun stoppingTheLastFileStillNamesTheOneThatFailed() {
        ocr.gate = CompletableDeferred()
        ocr.beforeRead = { operations.cancelCurrent() }
        val message = importAll(empty("bad.pdf"), good("stopped.pdf"))!!
        assertEquals("0 of 1 PDF imported. Could not import: bad.pdf\n" + context.getString(R.string.err_file_empty), message.text)
        assertTrue(message.isError)
        assertEquals(emptySet<String>(), titles())
    }

    private val leftOutText = "1 file was left out. PDFs and photos can be shared here; open Word, Excel and other files from Tools"

    @Test fun onePdfSharedWithASpreadsheetIsImportedAndTheSpreadsheetIsMentioned() {
        val message = importAll(good("contract.pdf"), leftOut = 1)!!
        assertEquals("1 PDF imported\n$leftOutText", message.text)
        assertTrue("shown long enough to read", message.isError)
        assertEquals(setOf("contract"), titles())
        assertNull("its document would cover the message", operations.openImportedRequest.value)
    }

    @Test fun leftOutFilesAreMentionedWhenThePdfWaitsForItsPasswordToo() {
        assertEquals(leftOutText, importAll(protectedPdf("locked.pdf"), leftOut = 1)!!.text)
    }

    @Test fun leftOutFilesFollowTheTooManyMessage() {
        viewModel.showSharedFilesLeftOut(2, "Only the first 200")
        assertEquals(
            "Only the first 200\n2 files were left out. PDFs and photos can be shared here; open Word, Excel and other files from Tools",
            operations.message.value?.text
        )
    }

    @Test fun oneFileIsImportedAndOpenedAsBeforeUnderItsOwnName() {
        assertNull("the shell says it", importAll(good("Rent agreement.pdf")))
        assertEquals(setOf("Rent agreement"), titles())
        assertEquals(runBlocking(Dispatchers.IO) { db.loadAll().single().id }, operations.openImportedRequest.value)
    }

    /** Title and text of the notices left after an import that ran while the app was out of sight. */
    private fun noticesAfter(vararg uris: Uri, leftOut: Int = 0): List<Pair<String, String?>> {
        shadowOf(context.applicationContext as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifications.appVisible = false
        importAll(*uris, leftOut = leftOut)
        return shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications
            .filter { it.extras.getCharSequence(Notification.EXTRA_TITLE) != null && it.flags and Notification.FLAG_ONGOING_EVENT == 0 }
            .map { "${it.extras.getCharSequence(Notification.EXTRA_TITLE)}" to it.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() }
    }

    private val done get() = context.getString(R.string.notify_finished_title)
    private val couldNotFinish get() = context.getString(R.string.notify_failed_title)

    @Test fun aBatchWithAFailedFileIsNoticedOnceAsNotFinishedWithoutNamingTheFile() {
        assertEquals(
            listOf(couldNotFinish to context.getString(R.string.err_file_empty)),
            noticesAfter(good("good.pdf"), empty("bad.pdf"), good("good2.pdf"))
        )
    }

    @Test fun aBatchThatWentWellIsNoticedOnceAsDone() {
        assertEquals(listOf(done to "2 PDFs imported"), noticesAfter(good("a.pdf"), good("b.pdf")))
    }

    @Test fun aBatchStoppedAtItsLastFileStillNoticesTheFailure() {
        ocr.gate = CompletableDeferred()
        ocr.beforeRead = { operations.cancelCurrent() }
        assertEquals(listOf(couldNotFinish to context.getString(R.string.err_file_empty)), noticesAfter(empty("bad.pdf"), good("stopped.pdf")))
    }

    @Test fun oneFileIsNoticedAsImported() {
        assertEquals(listOf(done to context.getString(R.string.msg_pdf_imported)), noticesAfter(good("a.pdf")))
    }

    @Test fun oneFileThatFailsIsNoticedAsNotFinished() {
        assertEquals(listOf(couldNotFinish to context.getString(R.string.err_file_empty)), noticesAfter(empty("bad.pdf")))
    }

    @Test fun failuresWithDifferentReasonsPointToTheApp() {
        val tally = PdfBatchTally()
        tally.failed("1.pdf", "Reason")
        tally.failed("2.pdf", null)
        assertTrue(tally.notice(context).failed)
        assertEquals(context.getString(R.string.notify_open_to_see), tally.notice(context).detail)
    }

    @Test fun manyFailuresNameTheFirstFewAndCountTheRest() {
        val tally = PdfBatchTally()
        (1..5).forEach { tally.failed("$it.pdf", if (it == 1) "Reason" else null) }
        assertEquals("0 of 5 PDFs imported. Could not import: 1.pdf, 2.pdf, 3.pdf and 2 more", tally.message(context)!!.text)
        assertNull("every file waits for its password", PdfBatchTally().message(context))
    }

    @Test fun titlesFromFileNames() {
        assertEquals("Lease 2026", importedPdfTitle(" Lease\n2026.PDF "))
        assertEquals("notes.v2", importedPdfTitle("notes.v2"))
        assertNull(importedPdfTitle(".pdf"))
        assertEquals(120, importedPdfTitle("x".repeat(300) + ".pdf")!!.length)
    }
}

/** Another app's files, each under its own name. */
class SharedPdfProvider : ContentProvider() {
    private fun file(uri: Uri) = File(dir, uri.lastPathSegment!!)
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?) =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf(file(uri).name)) }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    override fun getType(uri: Uri) = "application/pdf"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object { lateinit var dir: File }
}
