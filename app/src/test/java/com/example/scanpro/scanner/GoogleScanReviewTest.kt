package com.example.scanpro.scanner

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.data.ScanHistoryStore
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.feature.qr.QrScanViewModel
import com.example.scanpro.googleScanOpensReview
import com.example.scanpro.googlePagesReviewMode
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.ReviewMode
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.navigation.ScanProDestinations
import com.example.scanpro.scanner.ui.CameraScannerScreen
import com.example.scanpro.scanner.ui.LAST_SAVE_AS_IMAGES_KEY
import com.example.scanpro.scanner.ui.REVIEW_SAVE_BUTTON_TAG
import com.example.scanpro.core.designsystem.ScanProTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

/**
 * Owner's decision (2026-12-16): the Google AI Scanner's pages follow "Check pages before saving" like camera pages.
 * Always and When needed open them in the camera's review (with the scanner's crop as the starting crop), Never saves
 * them at once.
 */
class GoogleScanRoutingTest {
    @Test fun alwaysAndWhenNeededGoToTheReviewNeverSavesAtOnce() {
        assertTrue(googleScanOpensReview(ReviewMode.ALWAYS))
        assertTrue(googleScanOpensReview(ReviewMode.WHEN_NEEDED))
        assertFalse(googleScanOpensReview(ReviewMode.NEVER))
        // Owner, 2026-12-17: Google pages open the review only when a page looks wrong, even with Always.
        assertEquals(ReviewMode.WHEN_NEEDED, googlePagesReviewMode(ReviewMode.ALWAYS))
        assertEquals(ReviewMode.WHEN_NEEDED, googlePagesReviewMode(ReviewMode.WHEN_NEEDED))
        assertEquals(ReviewMode.NEVER, googlePagesReviewMode(ReviewMode.NEVER))
    }

    @Test fun theScannersCropCountsAsAnOutlineSoOnlyTheQualityCheckAsksForALook() {
        val whole = listOf(CropQuad.DEFAULT, CropQuad.DEFAULT)
        val issues = listOf(emptySet<PageIssue>(), setOf(PageIssue.NOT_CHECKED))
        // A camera photo with no outline found needs a look; a page the Google scanner cut out does not.
        assertEquals(listOf(0, 1), FastSave.pagesNeedingReview(whole, issues))
        assertEquals(listOf(1), FastSave.pagesNeedingReview(whole, issues, outlineGiven = setOf(0, 1)))
    }

    /** Back on the review of Google pages asks before discarding; it opens the camera only once a page was shot there. */
    @Test fun backOnTheGoogleReviewDoesNotOpenACameraThatWasNeverUsed() {
        assertFalse(reviewBackOpensCamera(cameraAllowed = true, fromGoogle = true, onlyGooglePages = true))
        assertTrue("a page was added with the camera", reviewBackOpensCamera(cameraAllowed = true, fromGoogle = true, onlyGooglePages = false))
        assertTrue("camera pages, as before", reviewBackOpensCamera(cameraAllowed = true, fromGoogle = false, onlyGooglePages = false))
        assertFalse("no camera to go back to, as before", reviewBackOpensCamera(cameraAllowed = false, fromGoogle = false, onlyGooglePages = false))
    }

    /** The Google scanner's pages exist nowhere else in the app: Back waits for their copy instead of dropping them. */
    @Test fun backWaitsWhileTheGoogleScannersPagesAreCopiedIn() {
        assertTrue(backWaitsForIncomingCopy(copying = true, fromGoogle = true))
        assertFalse("copied: Back asks before discarding", backWaitsForIncomingCopy(copying = false, fromGoogle = true))
        assertFalse("shared photos are still in the app that sent them", backWaitsForIncomingCopy(copying = true, fromGoogle = false))
    }

    /**
     * Between "copied in" and "review shown or handed on", the Google scanner's pages show a progress screen, not the
     * ScanAnyTime camera; once the review has opened, leaving it for Add page shows the camera as usual.
     */
    @Test fun theGoogleScannersPagesShowProgressNotTheCameraWhileTheyAreChecked() {
        assertTrue(googlePagesSettling(fromGoogle = true, settling = true, reviewing = false))
        assertFalse("the review has opened", googlePagesSettling(fromGoogle = true, settling = true, reviewing = true))
        assertFalse("left the review to add a page", googlePagesSettling(fromGoogle = true, settling = false, reviewing = false))
        assertFalse("camera pages", googlePagesSettling(fromGoogle = false, settling = true, reviewing = false))
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xxhdpi", application = Application::class)
class GoogleScanReviewTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temp = TemporaryFolder()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    // No OpenCV here: it is loaded by the plain imaging tests in the same JVM, and a Robolectric sandbox cannot load it again.

    /** Two JPEGs as the scanner returns them, already cut out to the page. */
    private var scans = 0
    private fun scannerPages(): List<Uri> {
        val folder = temp.newFolder("mlkit_docscan${scans++}")
        return (0 until 2).map { i ->
            val bitmap = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
            val file = File(folder, "scan_$i.jpg")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            Uri.fromFile(file)
        }
    }

    private class Saved(val uris: List<Uri>, val crops: List<CropQuad>, val folder: String?, val name: String? = null)

    private val googleResult = androidx.compose.runtime.mutableStateOf<GoogleReviewResult?>(null)
    private val googleRequests = mutableListOf<GoogleReviewRequest>()
    private val discards = mutableListOf<Pair<String, Int>>()
    private var closed = false

    private fun render(mode: ReviewMode, suggestedName: String? = null, askGoogle: Boolean = true, picker: ActivityResultRegistryOwner? = null, onSaved: (Saved) -> Unit = {}) {
        val pages = scannerPages()
        // Made outside the composition: the camera's QR history is not part of what is tested here.
        val qrScans = QrScanViewModel(ScanHistoryStore(File(temp.root, "history.bin")), SettingsStore(app))
        val folderSuggestions = com.example.scanpro.scanner.ui.FolderSuggestionViewModel { emptyList() }
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides (picker ?: checkNotNull(LocalActivityResultRegistryOwner.current))) {
                CameraScannerScreen(
                    initialMode = "DOCUMENT",
                    incomingPhotos = pages,
                    incomingFromGoogle = true,
                    reviewMode = mode,
                    initialFolder = "Bills",
                    onClose = { closed = true },
                    onComplete = { uris, _, crops, _, _, name, folder, _ -> onSaved(Saved(uris, crops, folder, name)) },
                    onDiscardForUndo = { id, count -> discards += id to count },
                    onGoogleScanForReview = if (askGoogle) ({ googleRequests += it }) else null,
                    googleReviewResult = googleResult.value,
                    onGoogleReviewResultTaken = { googleResult.value = null },
                    suggestName = suggestedName?.let { name -> { _, _, _ -> name } },
                    onFallbackScanner = { error("no Google button in this review") },
                    offerGoogleScanner = false,
                    qrScans = qrScans,
                    folderSuggestions = folderSuggestions,
                    compatScannerAvailable = false
                )
                }
            }
        }
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        // Generous: the page check runs OpenCV, slow on a busy test machine.
        val deadline = System.currentTimeMillis() + 60_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "timed out waiting for $what" }
            compose.mainClock.advanceTimeBy(200)
            // The save comes back from a background thread through the main looper, which Robolectric runs only when
            // asked: without this the hand-over could sit there until the test gave up.
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(50)
        }
    }

    /** Runs [test] with the page check finding [issues] in every page (OpenCV cannot be loaded here). */
    private fun withPagesFound(issues: Set<PageIssue>, test: () -> Unit) {
        PageInspector.testInspect = { CropQuad.DEFAULT to issues }
        try { test() } finally { PageInspector.testInspect = null }
    }

    /** F907: "Always" is for camera scans; Google showed its pages itself, so good ones are saved without the review. */
    @Test fun withAlwaysGoodPagesAreSavedWithoutTheReview() = withPagesFound(emptySet()) {
        var saved: Saved? = null
        render(ReviewMode.ALWAYS) { saved = it }
        waitFor("the save") { saved != null }
        assertEquals(2, saved!!.uris.size)
        assertEquals("Bills", saved!!.folder)
        assertEquals("the review never opened", 0, compose.reviewPages(2))
    }

    /** Glare is a reason to look; blur is not, as Google keeps only frames it focused on. */
    @Test fun withAlwaysAPageWithGlareStillOpensTheReview() = withPagesFound(setOf(PageIssue.GLARE)) {
        var saved: Saved? = null
        render(ReviewMode.ALWAYS) { saved = it }
        waitFor("the review") { compose.reviewPages(2) > 0 }
        assertNull(saved)
    }

    @Test fun withAlwaysPagesThatCouldNotBeCheckedOpenInTheReview() {
        render(ReviewMode.ALWAYS)
        waitFor("the review") { compose.reviewPages(2) > 0 }
        compose.onNodeWithTag(com.example.scanpro.scanner.ui.REVIEW_NEXT_BUTTON_TAG).assertExists()
        // Its arrow is a plain Back (it asks before discarding), not "Back to camera": no camera was used for these pages.
        compose.onNodeWithContentDescription(app.getString(R.string.common_back)).assertExists()
        compose.onNodeWithContentDescription(app.getString(R.string.scan_review_back_to_camera)).assertDoesNotExist()
        compose.onNodeWithContentDescription(app.getString(R.string.common_back)).performClick()
        waitFor("the discard question") { compose.onAllNodesWithTextCount(app.getString(R.string.scan_quit_title)) > 0 }
        compose.onNodeWithContentDescription("Close sheet").performClick()
        waitFor("the review again, pages kept") { compose.onAllNodesWithTextCount(app.getString(R.string.scan_quit_title)) == 0 }
        compose.onNodeWithTag(com.example.scanpro.scanner.ui.REVIEW_NEXT_BUTTON_TAG).assertExists()
    }

    /** The Google AI Scanner's pages get the same Name row as camera pages: the automatic name is shown, and saved as shown. */
    @Test fun theReviewShowsTheAutomaticNameAndSavesItAsShown() {
        var saved: Saved? = null
        render(ReviewMode.ALWAYS, suggestedName = "Invoice – Acme Traders") { saved = it }
        waitFor("the review") { compose.reviewPages(2) > 0 }
        // The summary line above Save names what will be saved, and opens the Save step.
        compose.onNodeWithTag(com.example.scanpro.scanner.ui.REVIEW_NEXT_BUTTON_TAG).performClick()
        waitFor("the automatic name in the Name row") { compose.onAllNodesWithTextCount("Invoice – Acme Traders") > 0 }
        compose.onNodeWithText(app.getString(R.string.scan_review_name_auto)).assertDoesNotExist()
        // The review is up because the pages could not be checked, so the button says so.
        compose.onNodeWithText(app.getString(R.string.scan_review_save_anyway, 2)).performClick()
        waitFor("the save") { saved != null }
        assertEquals("Invoice – Acme Traders", saved!!.name)
        assertEquals("Bills", saved!!.folder)
    }

    /** Saved without the review (nothing shown): no name travels, and the scan is named from every page when it is saved. */
    @Test fun aScanSavedWithoutTheReviewCarriesNoPreviewName() {
        var saved: Saved? = null
        render(ReviewMode.NEVER, suggestedName = "Invoice – Acme Traders") { saved = it }
        waitFor("the save") { saved != null }
        assertEquals(null, saved!!.name)
    }

    @Test fun savedPagesKeepTheScannersCropAndTheFolderAndGoToTheScanSave() {
        // Never in the camera (the app saves such scans without it): the check is skipped and the pages are handed on.
        var saved: Saved? = null
        render(ReviewMode.NEVER) { saved = it }
        waitFor("the save") { saved != null }
        val result = saved!!
        assertEquals(2, result.uris.size)
        assertTrue("copied into the camera's own session", result.uris.all { it.path!!.contains(SESSION_ROOT) })
        assertEquals(List(2) { CropQuad.DEFAULT }, result.crops)
        assertEquals("Bills", result.folder)
    }

    // ---- "Images (JPG)" remembered from the last scan ----

    private fun rememberImages() = app.getSharedPreferences("scanner_prefs", 0).edit().putBoolean(LAST_SAVE_AS_IMAGES_KEY, true).commit()

    private fun folderPickerOpened() =
        generateSequence { shadowOf(app).nextStartedActivity }.any { it.action == android.content.Intent.ACTION_OPEN_DOCUMENT_TREE }

    /** The review of Google's pages has no format choice, so Save makes a PDF instead of opening a folder picker. */
    @Test fun rememberedImagesDoNotOpenTheFolderPickerForGooglePages() {
        rememberImages()
        var saved: Saved? = null
        render(ReviewMode.ALWAYS) { saved = it }
        waitFor("the review") { compose.reviewPages(2) > 0 }
        compose.onNodeWithTag(REVIEW_SAVE_BUTTON_TAG).performClick()
        waitFor("the save or the picker") { saved != null || folderPickerOpened() }
        assertEquals(2, saved?.uris?.size)
        assertTrue("the choice stays for the next ordinary scan", app.getSharedPreferences("scanner_prefs", 0).getBoolean(LAST_SAVE_AS_IMAGES_KEY, false))
    }

    /** Fast save: no review showed the format, so nothing asks for a folder. */
    @Test fun rememberedImagesDoNotOpenTheFolderPickerOnFastSave() {
        rememberImages()
        var saved: Saved? = null
        render(ReviewMode.NEVER, askGoogle = false) { saved = it }
        waitFor("the save or the picker") { saved != null || folderPickerOpened() }
        assertEquals(2, saved?.uris?.size)
    }

    /** A review that does show the format still asks for the folder. */
    @Test fun rememberedImagesAskForAFolderWhenTheReviewShowsTheFormat() {
        rememberImages()
        var saved: Saved? = null
        render(ReviewMode.ALWAYS, askGoogle = false) { saved = it }
        waitFor("the review") { compose.reviewPages(2) > 0 }
        compose.onNodeWithTag(REVIEW_SAVE_BUTTON_TAG).performClick()
        var asked = false
        waitFor("the picker") { asked = asked || folderPickerOpened(); asked || saved != null }
        assertTrue(asked)
        assertEquals("nothing is saved until a folder is picked", null, saved)
    }

    /** A folder picker that answers at once with [folder]; null is a picker closed without a choice. */
    private fun folderPicker(folder: Uri?) = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: androidx.core.app.ActivityOptionsCompat?) {
                if (contract is ActivityResultContracts.OpenDocumentTree) dispatchResult(requestCode, folder)
            }
        }
    }

    /** Save as Images (JPG) stopped before anything was saved: the review, which stays open, says why. */
    private fun assertTheReviewSays(message: Int, folder: Uri?) {
        rememberImages()
        var saved: Saved? = null
        render(ReviewMode.ALWAYS, askGoogle = false, picker = folderPicker(folder)) { saved = it }
        waitFor("the review") { compose.reviewPages(2) > 0 }
        compose.onNodeWithTag(REVIEW_SAVE_BUTTON_TAG).performClick()
        waitFor("the message on the review") { compose.onAllNodesWithTextCount(app.getString(message)) > 0 }
        assertTrue("the review stays", compose.reviewPages(2) > 0)
        assertEquals(null, saved)
    }

    @Test fun closingTheFolderPickerIsSaidOnTheReview() = assertTheReviewSays(R.string.scan_save_images_no_folder, null)

    @Test fun aFolderThatTakesNoPicturesIsSaidOnTheReview() =
        assertTheReviewSays(R.string.scan_save_images_failed, Uri.parse("content://no.such.provider/tree/primary%3AScans"))

    /** How many nodes say "Page 1 of [pages]": the review is up with that many pages (the main review's button no longer counts them). */
    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.reviewPages(pages: Int) =
        onAllNodes(androidx.compose.ui.test.hasContentDescription(" of $pages", substring = true)).fetchSemanticsNodes().size

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(text: String) =
        onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size

    @Test fun theGoogleReviewRouteCarriesTheFolder() {
        val route = ScanProDestinations.cameraGoogleReview("Bills & tax")
        assertTrue(route, route.contains("${ScanProDestinations.CAMERA_INCOMING_ARG}=${ScanProDestinations.CAMERA_INCOMING_GOOGLE}"))
        assertTrue(route, route.contains("${ScanProDestinations.CAMERA_FOLDER_ARG}=${Uri.encode("Bills & tax")}"))
        assertFalse(ScanProDestinations.cameraGoogleReview(null).contains(ScanProDestinations.CAMERA_FOLDER_ARG))
    }

    private fun openQuitDialog() {
        render(ReviewMode.ALWAYS)
        waitFor("the review") { compose.reviewPages(2) > 0 }
        compose.onNodeWithContentDescription(app.getString(R.string.common_back)).performClick()
        waitFor("the quit question") { compose.onAllNodesWithTextCount(app.getString(R.string.scan_quit_title)) > 0 }
    }

    /** Quit asks with the number of pages and offers Save n pages, Discard and Keep scanning. */
    @Test fun theQuitQuestionNamesThePagesAndOffersThreeChoices() {
        openQuitDialog()
        val body = app.resources.getQuantityString(R.plurals.scan_quit_body_pages, 2, 2)
        assertTrue(body, body.contains("2"))
        compose.onNodeWithText(body).assertExists()
        compose.onNodeWithText(app.resources.getQuantityString(R.plurals.scan_quit_save_pages, 2, 2)).assertExists()
        compose.onNodeWithText(app.getString(R.string.scan_quit_discard)).assertExists()
        compose.onNodeWithText(app.getString(R.string.scan_quit_discard)).assertExists()
    }

    /** Discard closes the screen and tells the caller the session, which deletes the pages only after its Undo message. */
    @Test fun discardHandsTheSessionToUndoInsteadOfDeletingTheFiles() {
        openQuitDialog()
        compose.onNodeWithText(app.getString(R.string.scan_quit_discard)).performClick()
        waitFor("the discard hand-over") { discards.isNotEmpty() }
        assertEquals(2, discards.single().second)
        assertTrue(closed)
        val session = File(app.filesDir, "$SESSION_ROOT/${discards.single().first}")
        assertTrue("the pages are still on disk for Undo", session.isDirectory && session.listFiles().orEmpty().count { it.name.endsWith(".jpg") } == 2)
    }

    @Test fun savePagesInTheQuitQuestionSavesTheScan() {
        var saved: Saved? = null
        render(ReviewMode.ALWAYS) { saved = it }
        waitFor("the review") { compose.reviewPages(2) > 0 }
        compose.onNodeWithContentDescription(app.getString(R.string.common_back)).performClick()
        waitFor("the quit question") { compose.onAllNodesWithTextCount(app.getString(R.string.scan_quit_title)) > 0 }
        compose.onNodeWithText(app.resources.getQuantityString(R.plurals.scan_quit_save_pages, 2, 2)).performClick()
        waitFor("the save") { saved != null }
        assertEquals(2, saved!!.uris.size)
    }

    /** Owner's decision 2026-12-17: Add page and Retake on Google pages reopen Google's scanner, not the camera. */
    @Test fun addPageAndRetakeOnGooglePagesAskForGoogleNotTheCamera() {
        render(ReviewMode.ALWAYS)
        waitFor("the review") { compose.reviewPages(2) > 0 }
        compose.onNode(androidx.compose.ui.test.hasTestTag(com.example.scanpro.scanner.ui.REVIEW_ACTION_RETAKE_TAG)).performClick()
        waitFor("the retake request") { googleRequests.isNotEmpty() }
        // Google pages open the review at the page that looks wrong (owner, 2026-12-17), so the retake is for that page.
        assertTrue(googleRequests.single() is GoogleReviewRequest.Retake)
        // The review is still there, for whoever cancels in Google's scanner; it used to close and show the app's camera.
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        assertTrue("the review stays", compose.reviewPages(2) > 0)
        googleResult.value = GoogleReviewResult(googleRequests.single(), scannerPages())
        waitFor("the result to be taken") { googleResult.value == null }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        assertTrue("and with the new page in it", compose.reviewPages(2) > 0)
    }

    @Test fun pagesGoogleReturnsForAddPageJoinTheReviewInOrder() {
        render(ReviewMode.ALWAYS)
        waitFor("the review") { compose.reviewPages(2) > 0 }
        googleResult.value = GoogleReviewResult(GoogleReviewRequest.Append(5), scannerPages())
        waitFor("four pages") { compose.reviewPages(4) > 0 }
    }

    @Test fun theFirstPageGoogleReturnsForRetakeReplacesThatPage() {
        render(ReviewMode.ALWAYS)
        waitFor("the review") { compose.reviewPages(2) > 0 }
        googleResult.value = GoogleReviewResult(GoogleReviewRequest.Retake(0), scannerPages())
        waitFor("the result taken") { googleResult.value == null }
        // Still two pages: the one at the retaken position was replaced, not added to.
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(compose.reviewPages(2) > 0)
    }
}
