package com.example.scanpro.scanner

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.ScanHistoryStore
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.feature.qr.QrScanViewModel
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ReviewMode
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.ui.CameraScannerScreen
import com.example.scanpro.scanner.ui.FolderSuggestionViewModel
import com.example.scanpro.scanner.ui.REVIEW_ACTION_DELETE_TAG
import com.example.scanpro.work.GoogleScanStaging
import com.example.scanpro.work.ImportRequest
import com.example.scanpro.work.ImportScanWorker
import com.example.scanpro.work.KeptScanStore
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F886: a scan picked up again on the real camera screen, and what "Save now" would save of it if the app were closed there. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xxhdpi", application = Application::class)
class ResumedScanTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temp = TemporaryFolder()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val sessionId = GoogleScanStaging.GALLERY_PREFIX + UUID.randomUUID()
    private val session get() = File(scannerSessionRoot(app), sessionId)

    // OpenCV cannot be loaded here: the page check finds nothing wrong.
    @Before fun soundPages() { PageInspector.testInspect = { CropQuad.DEFAULT to emptySet() } }
    @After fun tidy() { PageInspector.testInspect = null; scannerSessionRoot(app).deleteRecursively() }

    private fun photos(count: Int): List<File> {
        session.mkdirs()
        return (0 until count).map { i ->
            File(session, "page_00$i.jpg").also { file ->
                val bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            }
        }
    }

    private fun open() {
        val qrScans = QrScanViewModel(ScanHistoryStore(File(temp.root, "history.bin")), SettingsStore(app))
        val folders = FolderSuggestionViewModel { emptyList() }
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                CameraScannerScreen(
                    initialMode = ScanMode.DOCUMENT.name, reviewMode = ReviewMode.ALWAYS, onClose = {}, onFallbackScanner = {},
                    onComplete = { _, _, _, _, _, _, _, _ -> }, resumeSessionId = sessionId, qrScans = qrScans, folderSuggestions = folders,
                    compatScannerAvailable = false
                )
            }
        }
        compose.waitForReviewPage()
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 30_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "timed out waiting for $what" }
            compose.mainClock.advanceTimeBy(100)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    /** The request "Save now" sends for what is in the session folder at this moment. */
    private fun saveNow(): ImportRequest = KeptScanStore.collect(scannerSessionRoot(app), emptySet()).single().let { KeptScanStore.retryInput(session, it.photos) }
    private fun ImportRequest.names() = getNullableStringArray(ImportScanWorker.KEY_URIS)!!.map { File(Uri.parse(it!!).path!!).name }

    @Test fun picturesWhoseCopyingWasCutShortOpenWithTheirLooksAndLaterPagesAreSavedToo() {
        val photos = photos(2)
        val waiting = ImportRequest.Builder()
            .putStringArray(ImportScanWorker.KEY_URIS, photos.map { Uri.fromFile(it).toString() }.toTypedArray())
            .putString(ImportScanWorker.KEY_MODE, ScanMode.DOCUMENT.name).putString(ImportScanWorker.KEY_FOLDER, "Bills")
            .putStringArray(ImportScanWorker.KEY_FILTERS, arrayOf(PageFilter.BW.name, PageFilter.BW.name)).build()
        File(session, SESSION_IMPORT_REQUEST).writeText(waiting.toJson())
        open()
        waitFor("the scan to be the camera's") { !File(session, SESSION_IMPORT_REQUEST).exists() }
        // A photo taken after Continue, as the shutter leaves it, and the app is closed.
        photos[0].copyTo(File(session, "raw_new.jpg"))
        val saved = saveNow()
        assertEquals(listOf("page_000.jpg", "page_001.jpg", "raw_new.jpg"), saved.names())
        assertEquals("Bills", saved.getString(ImportScanWorker.KEY_FOLDER))
        assertEquals(PageFilter.BW.name, saved.getNullableStringArray(ImportScanWorker.KEY_FILTERS)!!.first())
    }

    @Test fun aPageTakenOutStaysOutWhileItsPhotoWaitsForUndo() {
        val photos = photos(3)
        writeSessionPageOrder(session, photos.map { it.name })
        open()
        compose.onNodeWithTag(REVIEW_ACTION_DELETE_TAG).performClick()
        waitFor("the page to go") { sessionRemovedPhotos(session).isNotEmpty() && sessionPhotos(session).size == 2 }
        assertTrue("its photo is still there for Undo", photos[0].isFile)
        assertEquals(listOf("page_001.jpg", "page_002.jpg"), saveNow().names())
        assertFalse(compose.onAllNodes(hasTestTag(REVIEW_ACTION_DELETE_TAG)).fetchSemanticsNodes().isEmpty())
    }
}
