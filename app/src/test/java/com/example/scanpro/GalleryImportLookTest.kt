package com.example.scanpro

import android.net.Uri
import android.os.Looper
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ReviewMode
import com.example.scanpro.model.ScanDocument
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * Owner's decision (2026-12-16): photos imported from the gallery, and shared photos saved without the review, start
 * with the default filter and the Enhance setting like camera pages, not Original.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class GalleryImportLookTest : RepositoryTestBase() {
    private lateinit var vmScope: CoroutineScope
    private lateinit var appViewModel: AppViewModel
    private lateinit var settings: SettingsStore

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
    }

    @After
    fun tearDownViewModel() {
        vmScope.cancel()
        Dispatchers.resetMain()
    }

    private fun photos(vararg names: String): List<Uri> = names.map { Uri.fromFile(File(context.cacheDir, it).apply { writeText("photo $it") }) }

    private fun savedDocument(): ScanDocument {
        val deadline = System.currentTimeMillis() + 10_000
        while (true) {
            val docs = runBlocking(Dispatchers.IO) { db.loadAll(includeTrashed = true) }
            if (docs.isNotEmpty()) return docs.single()
            check(System.currentTimeMillis() < deadline) { "nothing was saved" }
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(50)
        }
    }

    @Test
    fun `gallery photos start with Document's own look and Enhance, not Original`() {
        appViewModel.importImages(photos("a.jpg", "b.jpg"))
        val pages = savedDocument().pages
        assertEquals(List(2) { PageFilter.AUTO }, pages.map { it.filter })
        assertTrue(pages.all { it.adjustments.enhance })
    }

    @Test
    fun `the chosen default filter and Enhance off are followed`() {
        runBlocking { settings.setDefaultFilter(PageFilter.BW); settings.setEnhanceNewPages(false) }
        appViewModel.importImages(photos("c.jpg"))
        val page = savedDocument().pages.single()
        assertEquals(PageFilter.BW, page.filter)
        assertFalse(page.adjustments.enhance)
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
        assertEquals(PageFilter.AUTO, savedDocument().pages.single().filter)
    }
}
