package com.example.scanpro.ui

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.scanpro.AppViewModel
import com.example.scanpro.R
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.imaging.FakePdfRenderer
import com.example.scanpro.imaging.FakePdfRendererPage
import com.example.scanpro.navigation.ScanProDestinations
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A PDF import that ends while the camera, the photo review or a document is open is only announced; from a tab its
 * document opens by itself. The real import, view model and shell effect run on a NavHost of the real routes.
 */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, shadows = [FakePdfRenderer::class, FakePdfRendererPage::class])
class ImportFinishedElsewhereTest : RepositoryTestBase() {
    // Not the default unconfined dispatcher: it resumes the shell's effect on the database's thread, where navigating fails.
    @get:Rule val rule = createComposeRule(StandardTestDispatcher())

    private lateinit var scope: CoroutineScope
    private lateinit var operations: OperationRunner
    private lateinit var viewModel: AppViewModel
    private lateinit var nav: NavHostController

    @Before fun setUpShell() {
        FakePdfRenderer.reset(1)
        repository.importPdfWriter = { _, destination, _ -> destination.writeText("%PDF fake") }
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val settings = SettingsStore(context)
        val library = DocumentLibrary(repository, scope)
        operations = OperationRunner(context, library, scope, AppNotifications(context, settings))
        viewModel = AppViewModel(FolderLock(settings, scope), context, repository, settings, operations, library)
        rule.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = ScanProDestinations.HOME) {
                composable(ScanProDestinations.HOME) { Text("home") }
                composable(ScanProDestinations.CAMERA_ROUTE) { Text("camera") }
                composable(ScanProDestinations.DOCUMENT) { Text("document") }
            }
            ImportedPdfHost(viewModel, nav)
        }
        rule.waitForIdle()
    }

    @After fun tearDownShell() = scope.cancel()

    private fun importedId() = runBlocking(Dispatchers.IO) { db.loadAll().single().id }
    private fun route() = nav.currentBackStackEntry?.destination?.route
    private fun shownDocument() = nav.currentBackStackEntry?.arguments?.getString(ScanProDestinations.DOCUMENT_ID_ARG)

    /** Imports a one-page PDF and waits until the shell has said so. */
    private fun importPdf() {
        val pdf = File(context.cacheDir, "import_${System.nanoTime()}.pdf")
        PDDocument().use { it.addPage(PDPage()); it.save(pdf) }
        rule.runOnUiThread { viewModel.importPdf(Uri.fromFile(pdf)) }
        val deadline = System.currentTimeMillis() + 20_000
        while (operations.message.value == null) {
            check(System.currentTimeMillis() < deadline) { "the import never finished" }
            shadowOf(Looper.getMainLooper()).idle()
            rule.mainClock.advanceTimeByFrame()
            rule.waitForIdle()
            Thread.sleep(20)
        }
        rule.waitForIdle()
        assertEquals(context.getString(R.string.msg_pdf_imported), operations.message.value?.text)
    }

    @Test fun overTheCameraItIsAnnouncedAndOpenAsksForTheDocument() {
        rule.runOnUiThread { nav.navigate(ScanProDestinations.CAMERA) }
        rule.waitForIdle()
        importPdf()
        assertEquals("the camera stays", ScanProDestinations.CAMERA_ROUTE, route())
        assertNull("nothing asks the shell to open it", operations.openDocumentRequest.value)
        assertNull("no pending sheet holds back the other prompts", operations.scanSaved.value)
        assertNull("handled once, so it does not open later by itself", operations.openImportedRequest.value)

        val message = operations.message.value!!
        assertEquals(context.getString(R.string.msg_open), message.actionLabel)
        message.onAction!!.invoke()
        assertEquals(importedId(), operations.openDocumentRequest.value)
    }

    @Test fun fromATabTheDocumentOpensByItself() {
        importPdf()
        assertEquals(ScanProDestinations.DOCUMENT, route())
        assertEquals(importedId(), shownDocument())
        assertEquals("the saved sheet comes with the document", shownDocument(), operations.scanSaved.value)
        assertNull("it is already open", operations.message.value?.actionLabel)
    }

    @Test fun onlyTabsAreLeftForAnImport() {
        ScanProDestinations.topLevel.forEach { assertTrue(it, opensImportedPdfFrom(it)) }
        assertFalse(opensImportedPdfFrom(ScanProDestinations.CAMERA_ROUTE))
        assertFalse(opensImportedPdfFrom(ScanProDestinations.DOCUMENT))
        assertFalse("the person waits for a scan there", opensImportedPdfFrom(ScanProDestinations.SAVING_SCAN_ROUTE))
    }
}
