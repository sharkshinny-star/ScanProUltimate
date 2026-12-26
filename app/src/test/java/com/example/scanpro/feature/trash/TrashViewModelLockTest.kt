package com.example.scanpro.feature.trash

import androidx.work.Configuration
import androidx.work.WorkManager
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.FileRecycleBin
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.ToolResultsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * document-library-3: Delete permanently and Restore of one trashed document skip it while its locked folder is closed
 * (the bin hides it), as Empty and Restore all already did; once the folder is opened again they act on it.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class TrashViewModelLockTest : RepositoryTestBase() {
    private lateinit var scope: CoroutineScope
    private lateinit var folderLock: FolderLock
    private lateinit var library: DocumentLibrary
    private lateinit var operations: OperationRunner
    private lateinit var viewModel: TrashViewModel

    @Before fun setUpViewModel() {
        runCatching { WorkManager.initialize(context, Configuration.Builder().setExecutor { it.run() }.build()) }
        Dispatchers.setMain(Dispatchers.Unconfined)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val settings = SettingsStore(context)
        folderLock = FolderLock(settings, scope)
        library = DocumentLibrary(repository, scope)
        operations = OperationRunner(context, library, scope, AppNotifications(context, settings))
        viewModel = TrashViewModel(
            context, repository, operations, library, folderLock, settings, FileRecycleBin(context), ToolResultsStore(context)
        )
    }

    @After fun tearDownViewModel() {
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

    private fun inTrash(id: String) = runBlocking { library.refresh(); library.trash.value.any { it.id == id } }

    @Test fun oneHiddenDocumentIsNeitherDeletedNorRestored() {
        val secret = newDocument(1, title = "Secret")
        runBlocking { repository.setFolder(secret.id, "VaultTrash"); repository.moveToTrash(secret.id); library.refresh() }
        waitUntil("visible") { viewModel.listing.value.documents.any { it.id == secret.id } }
        folderLock.setLocked("VaultTrash", true)
        waitUntil("locked") { FolderLock.key("VaultTrash") in folderLock.locked.value }
        folderLock.relockAll()
        waitUntil("hidden") { viewModel.listing.value.documents.none { it.id == secret.id } }

        val before = operations.message.value
        viewModel.deleteForever(secret.id)
        viewModel.restore(secret.id)
        waitUntil("idle") { !operations.busy.value }
        Thread.sleep(200)
        waitUntil("idle again") { !operations.busy.value }
        assertTrue("still in the bin", inTrash(secret.id))
        assertEquals("no success message", before, operations.message.value)

        // Opened again: the same delete goes through.
        folderLock.unlockForSession("VaultTrash")
        waitUntil("visible again") { viewModel.listing.value.documents.any { it.id == secret.id } }
        viewModel.deleteForever(secret.id)
        waitUntil("deleted") { !inTrash(secret.id) }
    }

    /** small-2: an empty list that was not read yet says so, so a restored dialog can wait; an empty bin that was read does not. */
    @Test fun theListSaysWhetherTheBinHasBeenRead() {
        val doc = newDocument(1, title = "Scan")
        runBlocking { repository.moveToTrash(doc.id) }
        // A library whose own first read never runs: only refresh() below loads it.
        val idle = CoroutineScope(SupervisorJob()).also { it.cancel() }
        val unread = DocumentLibrary(repository, idle)
        val settings = SettingsStore(context)
        val model = TrashViewModel(
            context, repository, operations, unread, folderLock, settings, FileRecycleBin(context), ToolResultsStore(context)
        )
        waitUntil("folder locks read") { FolderLock.isKnown(folderLock.hidden.value) }
        assertEquals(TrashViewModel.Listing(emptyList(), loaded = false), model.listing.value)

        runBlocking { unread.refresh() }
        waitUntil("read") { model.listing.value.loaded }
        assertEquals(listOf(doc.id), model.listing.value.documents.map { it.id })

        runBlocking { repository.deleteForever(doc.id); unread.refresh() }
        waitUntil("empty") { model.listing.value.documents.isEmpty() }
        assertTrue("read and empty", model.listing.value.loaded)
    }
}
