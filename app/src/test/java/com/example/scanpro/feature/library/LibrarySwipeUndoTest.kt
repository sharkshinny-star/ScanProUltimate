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
}
