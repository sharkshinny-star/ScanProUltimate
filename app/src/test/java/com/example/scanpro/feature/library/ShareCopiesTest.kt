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
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test

/** F885: a PDF sent from Files was written over the one sent just before, which the other app could still be reading. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ShareCopiesTest : RepositoryTestBase() {
    private lateinit var scope: CoroutineScope
    private lateinit var viewModel: LibraryViewModel

    @Before fun setUpViewModel() {
        runCatching { WorkManager.initialize(context, Configuration.Builder().setExecutor { it.run() }.build()) }
        Dispatchers.setMain(Dispatchers.Unconfined)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val settings = SettingsStore(context)
        val library = DocumentLibrary(repository, scope)
        viewModel = LibraryViewModel(
            context, repository, OperationRunner(context, library, scope, AppNotifications(context, settings)), library, settings,
            SavedStateHandle(), FolderLock(settings, scope), RecentPdfStore(context), ToolResultsStore(context), KeptScanStore(context)
        )
    }

    @After fun tearDownViewModel() { scope.cancel(); Dispatchers.resetMain() }

    private fun share(id: String): File {
        var ready: File? = null
        viewModel.combinePdfs(listOf(id)) { ready = it }
        val deadline = System.currentTimeMillis() + 10_000
        while (ready == null) {
            check(System.currentTimeMillis() < deadline) { "nothing was shared" }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(25))
            Thread.sleep(25)
        }
        return ready!!
    }

    @Test fun twoDocumentsOfOneNameAreTwoFiles() = runBlocking {
        val first = newDocument(1, title = "Invoice")
        val second = newDocument(1, title = "Invoice")
        val sent = share(first.id)
        sent.writeText("what the other app reads")
        val next = share(second.id)
        assertEquals("both keep their name", listOf("Invoice.pdf", "Invoice.pdf"), listOf(sent.name, next.name))
        assertNotEquals(sent.path, next.path)
        assertEquals("what the other app reads", sent.readText())
    }
}
