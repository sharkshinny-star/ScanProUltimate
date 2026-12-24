package com.example.scanpro.feature.library

import androidx.lifecycle.SavedStateHandle
import androidx.work.Configuration
import androidx.work.WorkManager
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RecentPdfStore
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.work.KeptScanStore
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * Review round 4, m2 and m3: Export expenses reads no document of a closed locked folder, and the "still being read" count
 * of one search leaves those documents out.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LibraryLockedFoldersTest : RepositoryTestBase() {
    private lateinit var scope: CoroutineScope
    private lateinit var folderLock: FolderLock
    private lateinit var operations: OperationRunner
    private lateinit var viewModel: LibraryViewModel

    @Before fun setUpViewModel() {
        runCatching { WorkManager.initialize(context, Configuration.Builder().setExecutor { it.run() }.build()) }
        Dispatchers.setMain(Dispatchers.Unconfined)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val settings = SettingsStore(context)
        folderLock = FolderLock(settings, scope)
        val library = DocumentLibrary(repository, scope)
        operations = OperationRunner(context, library, scope, AppNotifications(context, settings))
        viewModel = LibraryViewModel(
            context, repository, operations, library, settings, SavedStateHandle(), folderLock,
            RecentPdfStore(context), ToolResultsStore(context), KeptScanStore(context)
        )
    }

    @After fun tearDownViewModel() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "timed out: $what hidden=${folderLock.hidden.value} locked=${folderLock.locked.value}" }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(25))
            Thread.sleep(25)
        }
    }

    private fun lockAndClose(name: String) {
        folderLock.setLocked(name, true)
        waitUntil("locked") { FolderLock.key(name) in folderLock.locked.value }
        folderLock.relockAll()
        waitUntil("hidden") { folderLock.isHidden(name) }
    }

    @Test fun exportReadsNoDocumentOfAClosedLockedFolder() = runBlocking {
        val secret = newDocument(1, title = "Secret receipt")
        val plain = newDocument(1, title = "Plain receipt")
        repository.setFolder(secret.id, "VaultOne")
        // Until the saved lock list has loaded every folder counts as locked.
        waitUntil("loaded") { !folderLock.isHidden("VaultOne") }
        assertNotNull(viewModel.loadForExport(secret.id))
        lockAndClose("VaultOne")
        assertNull(viewModel.loadForExport(secret.id))
        assertNotNull(viewModel.loadForExport(plain.id))
        // Opened again for the session: readable again.
        folderLock.unlockForSession("VaultOne")
        waitUntil("open") { !folderLock.isHidden("VaultOne") }
        assertNotNull(viewModel.loadForExport(secret.id))
    }

    /** Select all on Files: past the pages loaded so far, in the list's own order, and nothing of a closed locked folder. */
    @Test fun selectAllListsTheWholeFolderButNoClosedLockedOne() = runBlocking {
        val receipts = (1..150).map { newDocument(0, title = "Paper $it").id }.toSet()
        val plain = (1..3).map { newDocument(0, title = "Plain $it").id }.toSet()
        val secret = newDocument(0, title = "Secret").id
        receipts.forEach { repository.setFolder(it, "Receipts") }
        repository.setFolder(secret, "VaultFive")
        lockAndClose("VaultFive")
        waitUntil("receipts open") { !folderLock.isHidden("Receipts") }
        val order = repository.loadOtherSummaries("", 1_000).sortedWith(compareByDescending<com.example.scanpro.data.DocumentSummary> { it.updatedAt }.thenBy { it.id }).map { it.id }
        assertEquals(order.filter { it != secret }, viewModel.allListed().map { it.id })
        assertEquals(153, viewModel.allListed().size)
        viewModel.setFolder("receipts")
        assertEquals(order.filter { it in receipts }, viewModel.allListed().map { it.id })
        assertEquals(plain, order.toSet() - receipts - secret)
    }

    @Test fun theStillReadingCountLeavesOutDocumentsOfAClosedLockedFolder() = runBlocking {
        val secret = newDocument(1, title = "Secret")
        val plain = newDocument(1, title = "Plain")
        repository.setFolder(secret.id, "VaultTwo")
        lockAndClose("VaultTwo")
        operations.setTextReading(secret.id, true)
        operations.setTextReading(plain.id, true)
        viewModel.setQuery("receipt")
        val job = scope.launch { viewModel.oneSearch.collect { } }
        waitUntil("count") { viewModel.oneSearch.value.scansStillReading == 1 }
        assertEquals(1, viewModel.oneSearch.value.scansStillReading)
        job.cancel()
    }

    private fun undo() = context.getString(com.example.scanpro.R.string.common_undo)
    private fun folderOf(id: String) = runBlocking { repository.loadDocument(id)!!.folderName }

    /** A name typed for a closed locked folder joins it: Undo could not reach the document there, so it is not offered. */
    @Test fun aMoveIntoAClosedLockedFolderOffersNoUndo() {
        val doc = newDocument(1, title = "Receipt")
        val other = newDocument(1, title = "Secret")
        runBlocking { repository.setFolder(other.id, "VaultThree") }
        lockAndClose("VaultThree")
        viewModel.moveToFolder(setOf(doc.id), "vaultthree")
        waitUntil("moved message") { operations.message.value != null && folderOf(doc.id) == "VaultThree" }
        assertNull(operations.message.value!!.actionLabel)
        assertNull(operations.message.value!!.onAction)
    }

    /** Undo after the target folder was locked and closed moves nothing, and does not say "Move undone". */
    @Test fun anUndoThatCannotReachTheDocumentSaysSo() {
        val doc = newDocument(1, title = "Receipt")
        waitUntil("loaded") { !folderLock.isHidden("VaultFour") }
        viewModel.moveToFolder(setOf(doc.id), "VaultFour")
        waitUntil("the message with Undo") { operations.message.value?.actionLabel == undo() }
        val message = operations.message.value!!
        lockAndClose("VaultFour")
        message.onAction!!.invoke()
        val locked = context.getString(com.example.scanpro.R.string.lib_msg_move_undo_locked)
        waitUntil("an answer") { operations.message.value !== message }
        assertEquals(locked, operations.message.value?.text)
        assertEquals("VaultFour", folderOf(doc.id))
        // Opened again, the same Undo works and says so.
        folderLock.unlockForSession("VaultFour")
        waitUntil("open") { !folderLock.isHidden("VaultFour") }
        message.onAction!!.invoke()
        waitUntil("undone") { operations.message.value?.text == context.getString(com.example.scanpro.R.string.lib_msg_move_undone) }
        assertEquals("", folderOf(doc.id))
    }
}
