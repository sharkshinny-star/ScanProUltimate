package com.example.scanpro.feature.document

import androidx.lifecycle.SavedStateHandle
import androidx.work.Configuration
import androidx.work.WorkManager
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.navigation.ScanProDestinations
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Merge with another document offers the whole library, not only the documents changed last. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MergeOffersEveryDocumentTest : RepositoryTestBase() {
    private lateinit var scope: CoroutineScope
    private lateinit var settings: SettingsStore
    private lateinit var folderLock: FolderLock

    @Before fun setUpScope() {
        runCatching { WorkManager.initialize(context, Configuration.Builder().setExecutor { it.run() }.build()) }
        Dispatchers.setMain(Dispatchers.Unconfined)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        settings = SettingsStore(context)
        folderLock = FolderLock(settings, scope)
    }

    @After fun tearDownScope() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "timed out: $what" }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(25))
            Thread.sleep(25)
        }
    }

    private fun document(title: String, updatedAt: Long, folder: String = ""): ScanDocument {
        val doc = newDocument(1, title = title).copy(updatedAt = updatedAt, folderName = folder)
        runBlocking(Dispatchers.IO) { db.saveDocument(doc) }
        return doc
    }

    /** The titles offered for merging into [doc], once [ready]. */
    private fun offered(doc: ScanDocument, ready: (List<String>) -> Boolean): List<String> {
        val library = DocumentLibrary(repository, scope)
        val operations = OperationRunner(context, library, scope, AppNotifications(context, settings))
        val viewModel = DocumentViewModel(
            folderLock, SavedStateHandle(mapOf(ScanProDestinations.DOCUMENT_ID_ARG to doc.id)), context, repository, operations,
            library, SignatureLibrary(context), DocumentEditor(context, repository, operations, scope), settings, ToolResultsStore(context)
        )
        val job = scope.launch { viewModel.otherDocuments.collect { } }
        fun titles() = viewModel.otherDocuments.value.map { it.title }
        waitUntil("offered") { ready(titles()) }
        job.cancel()
        return titles()
    }

    @Test fun theOldestDocumentIsOffered() {
        val open = document("Open", 1_000L)
        document("Rent agreement 2021", 1L)
        repeat(19) { document("Doc $it", 100L + it) }
        val titles = offered(open) { it.isNotEmpty() }
        assertEquals(20, titles.size)
        assertEquals("newest first", "Doc 18", titles.first())
        assertEquals("Rent agreement 2021", titles.last())
    }

    @Test fun newerDocumentsInAClosedLockedFolderDoNotCrowdOutTheRest() {
        val open = document("Open", 1_000L)
        document("Rent agreement 2021", 1L)
        repeat(12) { document("Secret $it", 100L + it, folder = "MergeVault") }
        folderLock.setLocked("MergeVault", true)
        waitUntil("locked") { FolderLock.key("MergeVault") in folderLock.locked.value }
        folderLock.relockAll()
        waitUntil("hidden") { folderLock.isHidden("MergeVault") }
        assertEquals(listOf("Rent agreement 2021"), offered(open) { it.isNotEmpty() })
    }
}
