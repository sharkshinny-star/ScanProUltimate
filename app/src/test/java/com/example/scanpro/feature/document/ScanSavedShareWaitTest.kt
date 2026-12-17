package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * W2-I: Share as PDF right after a scan is saved waits (up to 10 s) for the text still being read, so the shared PDF is
 * searchable: "Adding text…" with a "Share now" choice; at once when no text is coming.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ScanSavedShareWaitTest {
    @Suppress("DEPRECATION")
    @get:Rule val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val shared = mutableListOf<String>()
    private var dismissed = 0
    private var reading by mutableStateOf(false)

    private val document = ScanDocument(
        id = "d1", title = "Scan 17 Dec", createdAt = 0L, updatedAt = 0L, pdfPath = "",
        pages = listOf(ScanPage("p1", "d1", 0, "", "", ocrText = "")), sizeBytes = 182_000L
    )

    private fun show() = compose.setContent {
        ScanProTheme(themeMode = ThemeMode.LIGHT) {
            ScanSavedSheet(
                document = document, busy = false, onRename = {}, readingText = reading,
                onSharePdf = { shared += it }, onShareJpg = {}, onSaveToDevice = {}, onSaveToDrive = {}, onPrint = {},
                onDismiss = { dismissed++ }
            )
        }
    }

    private fun tapShare() {
        compose.onNodeWithTag(SCAN_SAVED_SHARE_TAG).performClick()
        compose.waitForIdle()
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val bitmap = compose.onAllNodes(isDialog()).onFirst().captureToImage().asAndroidBitmap()
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // ---- the rules -------------------------------------------------------------------------------------------------

    @Test fun textDoneSharesAtOnceAndPendingOrReadingWaits() {
        assertEquals(ShareMove.SHARE, shareMoveOnTap(textUnfinished = false))
        assertEquals(ShareMove.WAIT, shareMoveOnTap(textUnfinished = true))
    }

    @Test fun aWaitingShareGoesWhenTheTextIsReadyOrShareNowOrTenSeconds() {
        assertFalse(shareReady(textUnfinished = true, waitedMs = 0, shareNowChosen = false))
        assertFalse(shareReady(textUnfinished = true, waitedMs = SHARE_TEXT_WAIT_MS - 1, shareNowChosen = false))
        assertTrue(shareReady(textUnfinished = false, waitedMs = 100, shareNowChosen = false))
        assertTrue(shareReady(textUnfinished = true, waitedMs = SHARE_TEXT_WAIT_MS, shareNowChosen = false))
        assertTrue(shareReady(textUnfinished = true, waitedMs = 0, shareNowChosen = true))
        assertEquals(10_000L, SHARE_TEXT_WAIT_MS)
    }

    @Test fun textIsUnfinishedWhileReadingOrPendingUnlessARunEndedWithPagesLeft() {
        assertTrue(textUnfinished(reading = true, pending = true, runEnded = false))
        assertTrue("saved, worker not started yet", textUnfinished(reading = false, pending = true, runEnded = false))
        assertFalse("text finished: no marker", textUnfinished(reading = false, pending = false, runEnded = true))
        assertFalse("never had text to read", textUnfinished(reading = false, pending = false, runEnded = false))
        assertFalse("a run ended, pages left for a later retry: do not wait", textUnfinished(reading = false, pending = true, runEnded = true))
        assertTrue("a retry started", textUnfinished(reading = true, pending = true, runEnded = true))
    }

    // ---- the sheet -------------------------------------------------------------------------------------------------

    @Test fun textReadySharesImmediatelyAndNothingWaits() {
        reading = false
        show()
        tapShare()
        assertEquals(listOf("Scan 17 Dec"), shared)
        assertEquals(1, dismissed)
        compose.onAllNodesWithTag(SCAN_SAVED_SHARE_NOW_TAG).assertCountEquals(0)
    }

    @Test fun pendingThenReadyWaitsThenSharesOnceTheTextArrives() {
        reading = true
        show()
        tapShare()
        compose.onNodeWithText(app.getString(R.string.ux3_share_adding_text)).assertExists()
        compose.onNodeWithTag(SCAN_SAVED_SHARE_NOW_TAG).assertExists()
        assertTrue("nothing shared while the text is being read", shared.isEmpty())
        assertEquals(0, dismissed)
        capture("share_waits_for_text")
        // The text lands: the share goes, once.
        reading = false
        compose.waitForIdle()
        assertEquals(listOf("Scan 17 Dec"), shared)
        assertEquals(1, dismissed)
        compose.mainClock.advanceTimeBy(SHARE_TEXT_WAIT_MS + 1_000)
        assertEquals("the timer does not share a second time", 1, shared.size)
    }

    @Test fun shareNowSharesTheCurrentPdfAtOnce() {
        reading = true
        show()
        tapShare()
        compose.onNodeWithTag(SCAN_SAVED_SHARE_NOW_TAG).performClick()
        compose.waitForIdle()
        assertEquals(1, shared.size)
        assertEquals(1, dismissed)
    }

    @Test fun tenSecondsWithoutTheTextSharesTheCurrentPdf() {
        reading = true
        show()
        tapShare()
        compose.mainClock.advanceTimeBy(SHARE_TEXT_WAIT_MS - 1_500)
        assertTrue("still waiting at 8.5 s", shared.isEmpty())
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        assertEquals(1, shared.size)
        assertEquals(1, dismissed)
    }

    private fun assertWaitingBounded(limitDp: Float) {
        compose.onNodeWithTag(SCAN_SAVED_SHARE_TAG).performScrollTo()
        compose.onNodeWithTag(SCAN_SAVED_SHARE_NOW_TAG).performScrollTo()
        val share = compose.onNodeWithTag(SCAN_SAVED_SHARE_TAG).getUnclippedBoundsInRoot()
        val now = compose.onNodeWithTag(SCAN_SAVED_SHARE_NOW_TAG).getUnclippedBoundsInRoot()
        val root = compose.onAllNodes(isDialog()).onFirst().getUnclippedBoundsInRoot()
        assertTrue("Share $share inside $root", share.left >= root.left && share.right <= root.right)
        assertTrue("Share Now $now inside $root", now.left >= root.left && now.right <= root.right)
        assertTrue("Share is ${share.bottom - share.top} tall", share.bottom - share.top in 56.dp..limitDp.dp)
        assertTrue("Share now is ${now.bottom - now.top} tall", now.bottom - now.top in 48.dp..80.dp)
        assertTrue("Share now sits under Share", now.top >= share.bottom - 1.dp)
    }

    @Test fun theWaitingStateIsBoundedAt360dp() {
        reading = true
        show()
        tapShare()
        assertWaitingBounded(96f)
    }

    @Test @Config(fontScale = 2.0f)
    fun theWaitingStateIsBoundedAt200PercentText() {
        reading = true
        show()
        tapShare()
        assertWaitingBounded(140f)
        capture("share_waits_for_text_200pc")
    }

    @Test @Config(qualifiers = "ta-w320dp-h568dp-xhdpi", fontScale = 2.0f)
    fun theWaitingStateIsBoundedInTamilAt200PercentOnASmallPhone() {
        reading = true
        show()
        tapShare()
        assertWaitingBounded(170f)
    }
}
