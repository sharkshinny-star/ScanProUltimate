package com.example.scanpro.core.designsystem

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.data.FirstRunHints
import com.example.scanpro.feature.document.ScanSavedSheet
import com.example.scanpro.feature.feedback.RateExperienceSheet
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F1028: confetti over the first saved scan and after four or five stars; never otherwise, and not with animations off. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class ConfettiTest {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private fun shown() = rule.onAllNodes(hasTestTag(CONFETTI_TAG)).fetchSemanticsNodes().size

    private fun saved(motion: Boolean = true) {
        rule.mainClock.autoAdvance = false
        val document = ScanDocument(id = "d1", title = "Garden list", createdAt = 0L, updatedAt = 0L, pdfPath = "", pages = listOf(ScanPage("p1", "d1", 0, "", "", ocrText = "Seeds")), sizeBytes = 1_000L)
        rule.setContent {
            CompositionLocalProvider(LocalMotionEnabled provides motion) {
                ScanProTheme {
                    ScanSavedSheet(document, busy = false, onRename = {}, onSharePdf = {}, onShareJpg = {}, onSaveToDevice = {}, onSaveToDrive = {}, onPrint = {}, onDismiss = {})
                }
            }
        }
        rule.mainClock.advanceTimeBy(1_200)
    }

    @Test fun theFirstSavedScanHasItOverTheWholeScreenAndItEnds() {
        saved()
        assertEquals(1, shown())
        val picture = rule.onNodeWithTag(CONFETTI_TAG).captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        assertTrue("${picture.width} x ${picture.height}", picture.width == 720 && picture.height >= 1_200)
        assertFalse("only once", FirstRunHints.isUnseen(app, FirstRunHints.FIRST_SCAN_CONFETTI))
        rule.mainClock.advanceTimeBy(4_000)
        assertEquals(0, shown())
    }

    @Test fun aLaterScanHasNone() {
        FirstRunHints.markSeen(app, FirstRunHints.FIRST_SCAN_CONFETTI)
        saved()
        assertEquals(0, shown())
    }

    @Test fun noneWithAnimationsOff() {
        saved(motion = false)
        assertEquals(0, shown())
    }

    private fun rate(label: Int, stars: Int) {
        rule.setContent { CompositionLocalProvider(LocalMotionEnabled provides true) { ScanProTheme { RateExperienceSheet(onClose = {}) } } }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription(app.getString(R.string.feedback_face_description, app.getString(label), stars)).performSemanticsAction(SemanticsActions.OnClick)
        repeat(15) { rule.mainClock.advanceTimeBy(100); rule.waitForIdle() }
        // The thanks are there, so what is or is not falling over them means something.
        rule.onNodeWithText(app.getString(if (stars >= 4) R.string.feedback_thanks_rating_title else R.string.feedback_thanks_title)).assertExists()
    }

    @Test fun fiveStarsHaveIt() { rate(com.example.scanpro.feature.feedback.Mood.of(5)!!.label, 5); assertEquals(1, shown()) }
    @Test fun fourStarsHaveIt() { rate(com.example.scanpro.feature.feedback.Mood.of(4)!!.label, 4); assertEquals(1, shown()) }
    @Test fun threeStarsDoNot() { rate(com.example.scanpro.feature.feedback.Mood.of(3)!!.label, 3); assertEquals(0, shown()) }
}
