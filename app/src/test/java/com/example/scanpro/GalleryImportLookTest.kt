package com.example.scanpro

import android.net.Uri
import android.os.Looper
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.core.util.StorageSpace
import com.example.scanpro.data.JsonCodec
import com.example.scanpro.model.MAX_IMPORT_IMAGES
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ReviewMode
import com.example.scanpro.scanner.SESSION_ROOT
import com.example.scanpro.scanner.scannerSessionRoot
import com.example.scanpro.work.ImportRequest
import com.example.scanpro.work.ImportScanWorker
import com.example.scanpro.work.KeptScanStore
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * Owner's decision (2026-12-16): photos imported from the gallery, and shared photos saved without the review, start
 * with the default filter and the Enhance setting like camera pages, not Original. Since R332 they are first copied into
 * a scanner session of the app's own and saved by [ImportScanWorker], so a kill part-way through loses nothing; these
 * tests read the staged copies and the request handed to the worker (no WorkManager runs in unit tests).
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class GalleryImportLookTest : RepositoryTestBase() {
    private lateinit var vmScope: CoroutineScope
    private lateinit var appViewModel: AppViewModel
    private lateinit var settings: SettingsStore
    private val handedOn = java.util.Collections.synchronizedList(mutableListOf<ImportRequest>())

    @Before
    fun setUpViewModel() {
        repository.importPdfWriter = { _, destination, _ -> destination.writeText("%PDF fake") }
        Dispatchers.setMain(Dispatchers.Unconfined)
        vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        settings = SettingsStore(context)
        runBlocking { settings.setDefaultFilter(null); settings.setEnhanceNewPages(true) }
        val library = DocumentLibrary(repository, vmScope)
        val operations = OperationRunner(context, library, vmScope, AppNotifications(context, settings))
        appViewModel = AppViewModel(FolderLock(settings, vmScope), context, repository, settings, operations, library)
        appViewModel.scanHandOff = { handedOn += it }
        scannerSessionRoot(context).deleteRecursively()
    }

    @After
    fun tearDownViewModel() {
        vmScope.cancel()
        StorageSpace.availableBytes = { Long.MAX_VALUE }
        scannerSessionRoot(context).deleteRecursively()
        Dispatchers.resetMain()
    }

    private fun photos(vararg names: String): List<Uri> = names.map { Uri.fromFile(File(context.cacheDir, it).apply { writeText("photo $it") }) }

    /** Waits for the staging coroutine (it copies on the IO dispatcher) to hand a request on. */
    private fun handedOnRequest(): ImportRequest {
        val deadline = System.currentTimeMillis() + 10_000
        while (handedOn.isEmpty()) {
            check(System.currentTimeMillis() < deadline) { "nothing was handed to the saving work" }
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(50)
        }
        return handedOn.single()
    }

    private fun ImportRequest.filters() = getNullableStringArray(ImportScanWorker.KEY_FILTERS)!!.map { PageFilter.valueOf(it!!) }
    private fun ImportRequest.enhance() = getNullableStringArray(ImportScanWorker.KEY_ADJUSTMENTS)!!.map { JsonCodec.decodeAdjustments(it!!).enhance }
    private fun ImportRequest.files() = getNullableStringArray(ImportScanWorker.KEY_URIS)!!.map { File(Uri.parse(it!!).path!!) }

    @Test
    fun `gallery photos start with Document's own look and Enhance, not Original`() {
        appViewModel.importImages(photos("a.jpg", "b.jpg"))
        val request = handedOnRequest()
        assertEquals(List(2) { PageFilter.AUTO }, request.filters())
        assertEquals(List(2) { true }, request.enhance())
    }

    @Test
    fun `the photos are copied into a gallery session of the app's own, in order, and the sources are left alone`() {
        val picked = photos("p1.jpg", "p2.jpg", "p3.jpg")
        appViewModel.importImages(picked)
        val files = handedOnRequest().files()
        assertEquals(3, files.size)
        val session = files.map { it.parentFile }.distinct().single()!!
        assertEquals(SESSION_ROOT, session.parentFile!!.name)
        assertTrue(session.name.startsWith("gallery_"))
        assertEquals(listOf("photo p1.jpg", "photo p2.jpg", "photo p3.jpg"), files.map { it.readText() })
        assertTrue("the picked files are not touched", picked.all { File(it.path!!).isFile })
    }

    @Test
    fun `the chosen default filter and Enhance off are followed`() {
        runBlocking { settings.setDefaultFilter(PageFilter.BW); settings.setEnhanceNewPages(false) }
        appViewModel.importImages(photos("c.jpg"))
        val request = handedOnRequest()
        assertEquals(listOf(PageFilter.BW), request.filters())
        assertEquals(listOf(false), request.enhance())
    }

    @Test
    fun `a folder is kept and none leaves the scan outside any folder`() {
        appViewModel.importImages(photos("f.jpg"), folder = "Receipts")
        assertEquals("Receipts", handedOnRequest().getString(ImportScanWorker.KEY_FOLDER))
        handedOn.clear()
        appViewModel.importImages(photos("g.jpg"))
        assertNull(handedOnRequest().getString(ImportScanWorker.KEY_FOLDER))
    }

    @Test
    fun `more than the limit is refused and nothing is copied`() {
        appViewModel.importImages(photos(*Array(MAX_IMPORT_IMAGES + 1) { "m$it.jpg" }))
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300))
        Thread.sleep(300)
        assertTrue(handedOn.isEmpty())
        assertTrue(scannerSessionRoot(context).listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `a photo that cannot be read keeps the others under Unsaved scans and nothing is saved unasked`() {
        val good = photos("k1.jpg")
        val missing = Uri.fromFile(File(context.cacheDir, "gone.jpg"))
        appViewModel.importImages(good + missing + photos("k3.jpg"))
        val root = scannerSessionRoot(context)
        val deadline = System.currentTimeMillis() + 10_000
        while (KeptScanStore.collect(root, emptySet()).singleOrNull()?.failure.isNullOrBlank() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); Thread.sleep(50)
        }
        val kept = KeptScanStore.collect(root, emptySet()).single()
        assertEquals(1, kept.photos.size)
        assertFalse("a partial import is not saved without asking", kept.failure.isNullOrBlank())
        assertTrue(handedOn.isEmpty())
    }

    @Test
    fun `a nearly full phone stops the copy with the no-space reason and keeps what was copied`() {
        StorageSpace.availableBytes = { 1L }
        appViewModel.importImages(photos("s1.jpg"))
        val root = scannerSessionRoot(context)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300))
        Thread.sleep(500)
        assertTrue(handedOn.isEmpty())
        assertTrue("nothing was copied, so no empty folder is left", root.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `shared photos saved without the review get the same look`() {
        runBlocking { settings.setReviewMode(ReviewMode.NEVER) }
        val deadline = System.currentTimeMillis() + 5_000
        while (appViewModel.reviewMode.value != ReviewMode.NEVER && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
            Thread.sleep(20)
        }
        appViewModel.reviewExternalPhotos(photos("d.jpg"))
        assertEquals(listOf(PageFilter.AUTO), handedOnRequest().filters())
    }
}
