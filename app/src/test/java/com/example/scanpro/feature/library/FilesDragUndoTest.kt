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
 * What a file dropped on a folder calls ([LibraryViewModel.moveToFolder] with the dragged documents and the folder; the
 * gesture itself is in [FilesDragToFolderTest]): the documents are in the folder, nothing else moves, the message
 * offers Undo, and Undo puts each one back where it was.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class FilesDragUndoTest : RepositoryTestBase() {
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

    private fun folderOf(id: String): String? = runBlocking { repository.loadDocument(id)?.folderName }

    @Test fun theDroppedDocumentsAreInTheFolderAndUndoPutsEachBack() {
        val loose = newDocument(2, title = "Dropped receipt")
        val filed = newDocument(1, title = "Dropped from Home")
        val other = newDocument(1, title = "Left alone")
        runBlocking { repository.setFolder(filed.id, "Home") }

        viewModel.moveToFolder(setOf(loose.id, filed.id), "Work")
        waitUntil("moved") { folderOf(loose.id) == "Work" && folderOf(filed.id) == "Work" }
        assertEquals("", folderOf(other.id))
        // Moved, not copied or rewritten: the pages and the PDF are the same files.
        assertEquals(2, runBlocking { repository.loadDocument(loose.id) }!!.pages.size)
        assertTrue(java.io.File(loose.pdfPath).exists())

        waitUntil("the message with Undo") { operations.message.value?.actionLabel == context.getString(R.string.common_undo) }
        val message = operations.message.value!!
        assertEquals(context.getString(R.string.lib_msg_moved_to_folder, "Work"), message.text)
        message.onAction!!.invoke()
        waitUntil("back where they were") { folderOf(loose.id) == "" && folderOf(filed.id) == "Home" }
        assertEquals("", folderOf(other.id))
    }
}
