package com.example.scanpro.scanner

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentDialog
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.ScanHistoryStore
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.feature.qr.QrScanViewModel
import com.example.scanpro.imaging.IdShare
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.ReviewMode
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.ui.CameraScannerScreen
import com.example.scanpro.scanner.ui.FolderSuggestionViewModel
import com.example.scanpro.scanner.ui.ID_COPIES_MESSAGE_TAG
import com.example.scanpro.scanner.ui.ID_COPIES_NO_TAG
import com.example.scanpro.scanner.ui.ID_COPIES_YES_TAG
import com.example.scanpro.scanner.ui.REVIEW_ACTION_FILTERS_TAG
import com.example.scanpro.scanner.ui.REVIEW_ACTION_RETAKE_TAG
import com.example.scanpro.scanner.ui.REVIEW_CARD_LAYOUT_TAG
import com.example.scanpro.scanner.ui.REVIEW_RETAKE_FRONT_TAG
import com.example.scanpro.scanner.ui.REVIEW_SAVE_BUTTON_TAG
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/**
 * The owner's ID card flow on the real camera screen (2026-12-22): both sides captured, Done, "two copies?", then one page
 * with the front left and the back right in the review, where it can be laid out again. The scan is a session picked up
 * again (two solid-colour photos with their outlines), as no camera runs here.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xxhdpi", application = Application::class)
class IdCardTwoSidesFlowTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temp = TemporaryFolder()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val sessionId = UUID.randomUUID().toString()
    private val session get() = File(scannerSessionRoot(app), sessionId)
    private var saved: List<Uri>? = null
    private lateinit var restoration: StateRestorationTester

    private fun open(sides: Int = 2, kind: String = "BOTH_SIDES", mode: ScanMode = ScanMode.ID_CARD, reviewMode: ReviewMode = ReviewMode.ALWAYS) {
        session.mkdirs()
        val names = (0 until sides).map { "raw_side$it.jpg" }
        names.forEachIndexed { i, name ->
            val bitmap = Bitmap.createBitmap(856, 540, Bitmap.Config.ARGB_8888).apply { eraseColor(if (i == 0) Color.RED else Color.BLUE) }
            File(session, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        }
        writeSessionPageOrder(session, names)
        writeSessionReviewState(session, SessionReviewState(pages = names.associateWith { SessionPageReview(CropQuad.DEFAULT) }, mode = mode, idKind = kind))
        val qrScans = QrScanViewModel(ScanHistoryStore(File(temp.root, "history.bin")), SettingsStore(app))
        val folders = FolderSuggestionViewModel { emptyList() }
        restoration = StateRestorationTester(compose)
        restoration.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                CameraScannerScreen(
                    initialMode = mode.name, reviewMode = reviewMode, onClose = {}, onFallbackScanner = {},
                    onComplete = { uris, _, _, _, _, _, _, _ -> saved = uris },
                    resumeSessionId = sessionId, qrScans = qrScans, folderSuggestions = folders, compatScannerAvailable = false
                )
            }
        }
        waitFor("the review") { count(hasTestTag(REVIEW_ACTION_FILTERS_TAG)) > 0 }
        compose.waitForReviewPage()
    }

    private fun count(matcher: androidx.compose.ui.test.SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().size
    private fun asked() = count(hasTestTag(ID_COPIES_MESSAGE_TAG)) > 0

    private fun waitFor(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 60_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "timed out waiting for $what" }
            compose.mainClock.advanceTimeBy(200)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(50)
        }
    }

    private fun done() {
        compose.openReviewSaveStep()
        compose.onNodeWithTag(REVIEW_SAVE_BUTTON_TAG).performClick()
        compose.waitForIdle()
    }

    private fun composites() = session.listFiles().orEmpty().filter { it.name.startsWith("id_") && it.extension == "jpg" }

    /** The one page made: both sides (rows times over) where the layout puts them, white around them. */
    private fun assertPage(copies: Int) {
        val page = BitmapFactory.decodeFile(composites().single().path)
        val sheet = IdShare.Sheet(IdShare.Layout.SIDE_BY_SIDE, IdShare.Size.FILL, copies = copies)
        assertEquals(IdShare.pagePixels(IdShare.SIDE_BY_SIDE_DPI), page.width to page.height)
        val scale = IdShare.pxPerMm(IdShare.SIDE_BY_SIDE_DPI)
        IdShare.place(sheet.copy(copies = 2), listOf(856f / 540, 856f / 540)).forEach { p ->
            val r = IdShare.toPx(p.rect, scale)
            val pixel = page.getPixel(r.centerX(), r.centerY())
            when {
                p.copy >= copies -> assertTrue("no second row", Color.red(pixel) > 250 && Color.blue(pixel) > 250)
                p.side == 0 -> assertTrue("front left", Color.red(pixel) > 200 && Color.blue(pixel) < 60)
                else -> assertTrue("back right", Color.blue(pixel) > 200 && Color.red(pixel) < 60)
            }
        }
    }

    private fun waitForComposite() = waitFor("the composed page in the review") { count(hasTestTag(REVIEW_CARD_LAYOUT_TAG)) > 0 }

    private fun assertNoPreview() = assertEquals("the old A4 preview must not show", 0, count(hasTestTag("idPreviewConfirm")))

    @Test fun noPutsOneRowOnOnePageAndOpensTheReviewWithoutThePreview() {
        open()
        assertFalse(asked())
        done()
        assertTrue(asked())
        assertEquals("nothing made before the answer", 0, composites().size)
        compose.onNodeWithTag(ID_COPIES_NO_TAG).performClick()
        waitForComposite()
        assertNoPreview()
        assertFalse(asked())
        assertPage(1)
        assertTrue("the side photos are kept", idSidesOnFile(session))
        assertEquals(listOf(CropQuad.DEFAULT, CropQuad.DEFAULT), idSideCrops(session))
        // One page, saved as one page.
        done()
        waitFor("the save") { saved != null }
        assertEquals(composites().map { Uri.fromFile(it) }, saved)
    }

    @Test fun yesPutsTheSameTwoSidesOnThePageTwiceAndADoubleTapMakesOnePage() {
        open()
        done()
        val yes = compose.onNodeWithTag(ID_COPIES_YES_TAG).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!
        compose.runOnUiThread { yes(); yes() }
        waitForComposite()
        assertNoPreview()
        assertEquals(1, composites().size)
        assertPage(2)
    }

    @Test fun backOnTheQuestionKeepsBothSidesAndMakesNothingAndItIsAskedAgain() {
        open()
        done()
        compose.runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        waitFor("the question to close") { !asked() }
        assertEquals(0, composites().size)
        assertEquals(listOf("raw_side0.jpg", "raw_side1.jpg"), sessionPhotos(session).map { it.name })
        assertEquals(null, saved)
        compose.onNodeWithTag(REVIEW_SAVE_BUTTON_TAG).performClick()
        waitFor("the question again") { asked() }
    }

    @Test fun theQuestionSurvivesRecreation() {
        open()
        done()
        assertTrue(asked())
        restoration.emulateSavedInstanceStateRestore()
        waitFor("the question after recreation") { asked() }
        compose.onNodeWithTag(ID_COPIES_YES_TAG).performClick()
        waitForComposite()
        assertPage(2)
    }

    /** "Check pages before saving" on Never: the question still comes, then the page is saved as every scan is. */
    @Test fun fastSaveAsksTooAndSavesTheOnePage() {
        open(reviewMode = ReviewMode.NEVER)
        done()
        assertTrue(asked())
        compose.onNodeWithTag(ID_COPIES_NO_TAG).performClick()
        waitFor("the save") { saved != null }
        assertEquals(1, saved!!.size)
        assertPage(1)
    }

    @Test fun cardLayoutChangesTheLayoutWithoutScanningAgain() {
        open()
        done()
        compose.onNodeWithTag(ID_COPIES_NO_TAG).performClick()
        waitForComposite()
        val first = composites().single()
        compose.onNodeWithTag(REVIEW_CARD_LAYOUT_TAG).performClick()
        waitFor("the layout choices") { count(hasTestTag("idPreviewCopies")) > 0 }
        compose.onNodeWithText(app.getString(R.string.id_preview_side_by_side)).assertExists()
        compose.onNodeWithText(app.getString(R.string.id_preview_front_above_back)).assertExists()
        compose.onNodeWithTag("idPreviewCopies").performScrollTo().performClick()
        compose.onNodeWithTag("idPreviewConfirm").performClick()
        waitFor("the new page") { composites().let { it.size == 1 && it.single() != first } && count(hasTestTag("idPreviewConfirm")) == 0 }
        assertPage(2)
        assertTrue(idSidesOnFile(session))
        // Separate pages, then back: the page is replaced each time, never added to.
        waitForComposite()
        compose.waitForReviewPage()
        compose.onNodeWithTag(REVIEW_CARD_LAYOUT_TAG).performClick()
        waitFor("the layout choices") { count(hasTestTag("idPreviewCopies")) > 0 }
        compose.onNodeWithText(app.getString(R.string.id_preview_separate)).performScrollTo().performClick()
        compose.onNodeWithTag("idPreviewConfirm").performClick()
        waitFor("two pages") { composites().size == 2 && count(hasContentDescription(" of 2", substring = true)) > 0 }
        assertEquals(1, count(hasTestTag(REVIEW_CARD_LAYOUT_TAG)))
    }

    /**
     * "Retake front" takes the page apart into its two sides, and the pair is asked about and put on a page again. There is
     * no camera permission here, so the review stays up in place of the camera (as it does for photos from another app).
     */
    @Test fun aSideShotAgainIsAskedAboutAgain() {
        open()
        done()
        compose.onNodeWithTag(ID_COPIES_NO_TAG).performClick()
        waitForComposite()
        compose.waitForReviewPage()
        compose.onNodeWithTag(REVIEW_ACTION_RETAKE_TAG).performClick()
        compose.onNodeWithTag(REVIEW_RETAKE_FRONT_TAG).performClick()
        waitFor("the two sides") { composites().isEmpty() && count(hasTestTag(REVIEW_CARD_LAYOUT_TAG)) == 0 }
        assertEquals(listOf("raw_side0.jpg", "raw_side1.jpg"), sessionPhotos(session).map { it.name })
        assertFalse("the page is gone, so nothing is kept beside it", idSidesOnFile(session))
        compose.waitForReviewPage()
        done()
        assertTrue(asked())
        compose.onNodeWithTag(ID_COPIES_YES_TAG).performClick()
        waitForComposite()
        assertPage(2)
    }

    @Test fun oneSideIsNotAsked() {
        open(sides = 1, kind = "ONE_SIDE")
        assertEquals(0, count(hasTestTag(REVIEW_CARD_LAYOUT_TAG)))
        done()
        waitFor("the save") { saved != null }
        assertFalse(asked())
        assertEquals(listOf("raw_side0.jpg"), saved!!.map { File(it.path!!).name })
    }

    @Test fun aPassportIsNotAsked() {
        open(kind = "PASSPORT")
        done()
        waitFor("the save") { saved != null }
        assertFalse(asked())
        assertEquals(2, saved!!.size)
    }

    @Test fun aTwoPageDocumentIsNotAsked() {
        open(mode = ScanMode.DOCUMENT)
        assertEquals(0, count(hasTestTag(REVIEW_CARD_LAYOUT_TAG)))
        done()
        waitFor("the save") { saved != null }
        assertFalse(asked())
        assertEquals(2, saved!!.size)
        assertEquals(0, count(hasText(app.getString(R.string.id_copies_message))))
    }
}
