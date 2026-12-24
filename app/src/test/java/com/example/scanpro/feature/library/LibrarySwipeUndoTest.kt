package com.example.scanpro.feature.library

import androidx.lifecycle.SavedStateHandle
import androidx.work.Configuration
import androidx.work.WorkManager
import com.example.scanpro.R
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
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * What a swipe to the left on a Files row calls ([LibraryViewModel.moveManyToTrash] with that one document; see
 * [FilesRowGesturesTest]): the document goes to the recycle bin, its pages and PDF stay on disk, the message offers
 * Undo, and Undo puts it back.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LibrarySwipeUndoTest : RepositoryTestBase() {
    private lateinit var scope: CoroutineScope
    private lateinit var operations: OperationRunner
    private lateinit var viewModel: LibraryViewModel

    @Before fun setUpViewModel() {
        runCatching { WorkManager.initialize(context, Configuration.Builder().setExecutor { it.run() }.build()) }
        Dispatchers.setMain(Dispatchers.Unconfined)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val settings = SettingsStore(context)
        val library = DocumentLibrary(repository, scope)
        operations = OperationRunner(context, library, scope, AppNotifications(context, settings))
        viewModel = LibraryViewModel(
            context, repository, operations, library, settings, SavedStateHandle(), FolderLock(settings, scope),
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
            check(System.currentTimeMillis() < deadline) { "timed out: $what" }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(25))
            Thread.sleep(25)
        }
    }

    private fun trashed(id: String): Boolean? = runBlocking { repository.loadDocument(id)?.isTrashed }

    @Test fun theSwipedDocumentGoesToTheBinAndUndoRestoresIt() {
        val doc = newDocument(2, title = "Swiped receipt")
        val other = newDocument(1, title = "Left alone")
        assertTrue(viewModel.moveManyToTrash(setOf(doc.id)))
        waitUntil("in the bin") { trashed(doc.id) == true }
        // Binned, not deleted: the record, the PDF and the pages are all still there.
        val binned = runBlocking { repository.loadDocument(doc.id) }!!
        assertEquals(2, binned.pages.size)
        assertTrue(java.io.File(doc.pdfPath).exists())
        assertEquals(false, trashed(other.id))

        waitUntil("the message with Undo") { operations.message.value?.actionLabel == context.getString(R.string.common_undo) }
        val message = operations.message.value!!
        assertEquals(context.getString(R.string.msg_moved_to_recycle_bin), message.text)
        message.onAction!!.invoke()
        waitUntil("restored") { trashed(doc.id) == false }
        assertEquals(2, runBlocking { repository.loadDocument(doc.id) }!!.pages.size)
    }

    private fun folderOf(id: String): String? = runBlocking { repository.loadDocument(id)?.folderName }

    private fun field(owner: Any, name: String): Any = owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner)!!

    /**
     * Runs [start] and taps Stop while its first document is being saved: the test holds the lock that write needs, so
     * that one document is saved after the Stop and the next is never begun.
     */
    private fun stopDuringTheFirstSave(start: () -> Unit) {
        val lock = field(field(field(repository, "store"), "metadataLock"), "lock") as java.util.concurrent.locks.ReentrantLock
        lock.lock()
        try {
            start()
            waitUntil("the first save") { lock.hasQueuedThreads() }
            viewModel.stopCurrent()
        } finally {
            lock.unlock()
        }
        waitUntil("stopped") { !operations.busy.value }
    }

    @Test fun aMoveStoppedPartWayOffersUndoForWhatMoved() {
        val docs = listOf("Home", "Bills", "").map { folder ->
            newDocument(1, title = "From $folder").also { runBlocking { repository.setFolder(it.id, folder) } }
        }
        stopDuringTheFirstSave { viewModel.moveToFolder(docs.map { it.id }.toSet(), "Old") }
        assertEquals(listOf("Old", "Bills", ""), docs.map { folderOf(it.id) })

        val message = operations.message.value!!
        assertEquals(context.getString(R.string.common_stopped), message.text)
        assertEquals(context.getString(R.string.common_undo), message.actionLabel)
        message.onAction!!.invoke()
        waitUntil("back where they were") { docs.map { folderOf(it.id) } == listOf("Home", "Bills", "") }
    }

    @Test fun aMoveStoppedBeforeAnythingChangedJustSaysStopped() {
        // The first document is already in the folder, so the only save before the Stop changes nothing.
        val docs = listOf("Old", "Bills").map { folder ->
            newDocument(1, title = "From $folder").also { runBlocking { repository.setFolder(it.id, folder) } }
        }
        stopDuringTheFirstSave { viewModel.moveToFolder(docs.map { it.id }.toSet(), "Old") }
        assertEquals(listOf("Old", "Bills"), docs.map { folderOf(it.id) })
        assertEquals(context.getString(R.string.common_stopped), operations.message.value!!.text)
        assertEquals(null, operations.message.value!!.actionLabel)
    }

    @Test fun aDeleteStoppedPartWayCountsWhatWasBinnedAndOffersUndo() {
        val docs = List(3) { newDocument(1, title = "Doc $it") }
        stopDuringTheFirstSave { viewModel.moveManyToTrash(docs.map { it.id }.toSet()) }
        assertEquals(listOf(true, false, false), docs.map { trashed(it.id) })

        val message = operations.message.value!!
        assertEquals(context.resources.getQuantityString(R.plurals.msg_documents_moved_to_recycle_bin, 1, 1), message.text)
        assertEquals(context.getString(R.string.common_undo), message.actionLabel)
        message.onAction!!.invoke()
        waitUntil("restored") { docs.none { trashed(it.id) == true } }
    }

    @Test fun theDeleteMessageCountsOnlyWhatWentToTheBin() {
        val docs = List(2) { newDocument(1, title = "Doc $it") }
        val already = newDocument(1, title = "Binned before", trashedAt = System.currentTimeMillis())
        viewModel.moveManyToTrash((docs + already).map { it.id }.toSet())
        waitUntil("the message") { operations.message.value != null }
        assertEquals(context.resources.getQuantityString(R.plurals.msg_documents_moved_to_recycle_bin, 2, 2), operations.message.value!!.text)
        operations.message.value!!.onAction!!.invoke()
        waitUntil("restored") { docs.none { trashed(it.id) == true } }
        assertEquals(true, trashed(already.id))
    }
}
