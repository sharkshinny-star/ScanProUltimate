package com.example.scanpro

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.OpenableColumns
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.core.ui.isForeignContentUri
import com.example.scanpro.core.util.MimeTypes
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/**
 * R95 (1): opening an external PDF with Intent.ACTION_VIEW must open the viewer without importing it into the
 * library; images opened with ACTION_VIEW still import.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ActionViewPdfRoutingTest : RepositoryTestBase() {
    private lateinit var vmScope: CoroutineScope
    private lateinit var appViewModel: AppViewModel
    private var unsupported = 0

    @Before
    fun setUpViewModel() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val settings = SettingsStore(context)
        val library = DocumentLibrary(repository, vmScope)
        val notifications = AppNotifications(context, settings)
        val operations = OperationRunner(context, library, vmScope, notifications)
        val folderLock = FolderLock(settings, vmScope)
        appViewModel = AppViewModel(folderLock, context, repository, settings, operations, library)
    }

    @After
    fun tearDownViewModel() {
        vmScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `action view pdf queues external viewer request with display name and does not import`() {
        val authority = "com.other.files.provider"
        val provider = Robolectric.buildContentProvider(FakeDisplayNameProvider::class.java).create(authority).get()
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(authority, provider)
        val pdfUri = Uri.parse("content://$authority/docs/42")

        var openedUri: Uri? = null
        val importedImages = mutableListOf<List<Uri>>()
        dispatchExternalViewIntent(
            uri = pdfUri,
            isAllowed = { isForeignContentUri(it, context.packageName) },
            typeOf = { MimeTypes.PDF },
            onOpenPdf = { openedUri = it; appViewModel.requestExternalPdfView(it) },
            onImportImages = { importedImages += it },
            onUnsupported = { unsupported++ }
        )

        assertEquals(pdfUri, openedUri)
        assertTrue("image importer must not run for a PDF", importedImages.isEmpty())

        val deadline = System.currentTimeMillis() + 3_000L
        while (appViewModel.externalPdfViewRequest.value == null && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(100)
        }

        val request = appViewModel.externalPdfViewRequest.value
        assertNotNull("external PDF viewer request must be emitted", request)
        assertEquals(pdfUri, request?.uri)
        assertEquals("Quarterly Report.pdf", request?.title)
        assertNull("not started for this PDF here: the full app shows it", appViewModel.standalonePdf.value)
        val isEmpty = runBlocking(Dispatchers.IO) {
            db.loadAll(includeTrashed = true).isEmpty()
        }
        assertTrue("ACTION_VIEW PDF must not copy into the library", isEmpty)

        appViewModel.clearExternalPdfViewRequest()
        assertNull(appViewModel.externalPdfViewRequest.value)
    }

    @Test
    fun `a pdf that started the app is shown on its own, at once`() {
        val authority = "com.other.files.provider"
        val provider = Robolectric.buildContentProvider(FakeDisplayNameProvider::class.java).create(authority).get()
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(authority, provider)
        val pdfUri = Uri.parse("content://$authority/docs/7")

        appViewModel.queueExternalPdfView(pdfUri, closeAppOnBack = true)
        // Set before any frame, so the first frame is already the viewer (no Home flash).
        assertEquals(pdfUri, appViewModel.standalonePdf.value?.uri)
        assertNull("the full app's navigation is not asked to open it", appViewModel.externalPdfViewRequest.value)
        assertEquals("kept for a restart before it is shown", pdfUri, appViewModel.pendingExternalPdfView)

        val deadline = System.currentTimeMillis() + 3_000L
        while (appViewModel.standalonePdf.value?.title.isNullOrEmpty() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(100)
        }
        assertEquals("Quarterly Report.pdf", appViewModel.standalonePdf.value?.title)

        // Another PDF sent while it is up replaces it in the same screen.
        val second = Uri.parse("content://$authority/docs/8")
        appViewModel.queueExternalPdfView(second)
        assertEquals(second, appViewModel.standalonePdf.value?.uri)

        appViewModel.leaveStandalonePdf()
        assertNull(appViewModel.standalonePdf.value)
        assertNull(appViewModel.pendingExternalPdfView)
    }

    /** F885: Scan, Tools or a finished document asked for from outside was built unseen behind the PDF that started the app. */
    @Test
    fun `the viewer-only screen gives way to whatever is asked for next`() {
        val pdf = Uri.parse("content://com.other.files.provider/docs/3")
        val asks = mapOf<String, () -> Unit>(
            "the widget's Scan" to { appViewModel.requestScan() },
            "the Tools shortcut" to { appViewModel.requestDestination("tools") },
            "a notification's document" to { appViewModel.requestOpenDocument("d1") }
        )
        for ((what, ask) in asks) {
            appViewModel.queueExternalPdfView(pdf, closeAppOnBack = true)
            assertNotNull(appViewModel.standalonePdf.value)
            ask()
            assertNull(what, appViewModel.standalonePdf.value)
        }
    }

    @Test
    fun `photos from another app wait for the scan review, once`() {
        val photos = listOf(Uri.parse("content://com.other.files.provider/photos/1"), Uri.parse("content://com.other.files.provider/photos/2"))
        appViewModel.queueExternalPdfView(Uri.parse("content://com.other.files.provider/docs/3"), closeAppOnBack = true)
        appViewModel.reviewExternalPhotos(photos)
        assertEquals(photos, appViewModel.photosToReview.value)
        assertNull("the viewer-only screen gives way to the review", appViewModel.standalonePdf.value)
        assertEquals(photos, appViewModel.takePhotosToReview())
        assertNull(appViewModel.photosToReview.value)
        assertTrue("taken once", appViewModel.takePhotosToReview().isEmpty())
        val isEmpty = runBlocking(Dispatchers.IO) { db.loadAll(includeTrashed = true).isEmpty() }
        assertTrue("nothing is saved before the review", isEmpty)
    }

    @Test
    fun `one shared file is routed like open with`() {
        val pdf = Uri.parse("content://com.other.files.provider/docs/1")
        val photo = Uri.parse("content://com.other.files.provider/photos/2")
        val opened = mutableListOf<Uri>()
        val imported = mutableListOf<List<Uri>>()
        for ((uri, type) in listOf(pdf to MimeTypes.PDF, photo to "image/jpeg")) {
            dispatchExternalViewIntent(uri, { isForeignContentUri(it, context.packageName) }, { type }, { opened += it }, { imported += it }, { unsupported++ })
        }
        assertEquals(listOf(pdf), opened)
        assertEquals(listOf(listOf(photo)), imported)
        // ScanPro's own files are never opened for another app.
        dispatchExternalViewIntent(Uri.parse("content://${context.packageName}.fileprovider/x.pdf"), { isForeignContentUri(it, context.packageName) }, { MimeTypes.PDF }, { opened += it }, { imported += it }, { unsupported++ })
        assertEquals(1, opened.size)
    }

    @Test
    fun `action view image still queues image import and refuses own-package uris`() {
        val imageUri = Uri.parse("content://com.other.gallery/photos/9")
        val ownUri = Uri.parse("content://${context.packageName}.fileprovider/docs/secret.pdf")
        val fileUri = Uri.parse("file:///sdcard/Download/secret.pdf")

        var openedPdf: Uri? = null
        val importedImages = mutableListOf<List<Uri>>()
        val allow: (Uri) -> Boolean = { isForeignContentUri(it, context.packageName) }

        dispatchExternalViewIntent(imageUri, allow, { MimeTypes.JPEG }, { openedPdf = it }, { importedImages += it }, { unsupported++ })
        assertNull(openedPdf)
        assertEquals(listOf(listOf(imageUri)), importedImages)

        dispatchExternalViewIntent(ownUri, allow, { MimeTypes.PDF }, { openedPdf = it }, { importedImages += it }, { unsupported++ })
        dispatchExternalViewIntent(fileUri, allow, { MimeTypes.PDF }, { openedPdf = it }, { importedImages += it }, { unsupported++ })
        assertNull("own-package and file:// URIs must be ignored", openedPdf)
        assertEquals(0, unsupported)
    }

    @Test
    fun `a file that is neither a pdf nor a photo is reported, a refused one is not`() {
        val allow: (Uri) -> Boolean = { isForeignContentUri(it, context.packageName) }
        val nothing: (Any) -> Unit = { throw AssertionError("nothing opens or imports") }
        dispatchExternalViewIntent(Uri.parse("content://com.other.files.provider/docs/5"), allow, { MimeTypes.XLSX }, nothing, nothing, { unsupported++ })
        assertEquals(1, unsupported)
        dispatchExternalViewIntent(Uri.parse("content://${context.packageName}.fileprovider/x.xlsx"), allow, { MimeTypes.XLSX }, nothing, nothing, { unsupported++ })
        assertEquals("ScanPro's own files stay ignored", 1, unsupported)
    }

    class FakeDisplayNameProvider : ContentProvider() {
        override fun onCreate(): Boolean = true
        override fun getType(uri: Uri): String = MimeTypes.PDF
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply {
            addRow(arrayOf("Quarterly Report.pdf"))
        }
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
