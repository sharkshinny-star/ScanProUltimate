package com.example.scanpro.feature.settings

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentDialog
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.SheetGestures
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.feedback.FeedbackDraft
import com.example.scanpro.feature.feedback.IssueCategory
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** A report closed by accident is still there when its form is opened again, and gone once it has been sent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class SupportFormDraftTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val typed = "The scanner closes when I turn the phone"

    private val gestures = SheetGestures(compose)
    private val day = 24L * 60 * 60 * 1000
    private val folder = File(context.cacheDir, "exports/feedback")

    @Before
    fun forgetTheLastTestsFolders() {
        // FileProvider remembers its folders for the whole process, and each Robolectric test has its own cache folder.
        FileProvider::class.java.getDeclaredField("sCache").run {
            isAccessible = true
            (get(null) as MutableMap<*, *>).clear()
        }
    }

    /** The unsent reports are kept as long as the app runs (F912), so also from one test to the next. */
    @org.junit.After
    fun forgetTheUnsentReports() = com.example.scanpro.feature.feedback.FeedbackFormKind.entries.forEach { FeedbackDraft.of(it).clear() }

    /** A photo picker that hands back one picture at once. */
    private val photoPicker = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                val picture = Uri.parse("content://photos/1")
                val png = ByteArrayOutputStream().also { Bitmap.createBitmap(40, 80, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
                shadowOf(context.contentResolver).registerInputStreamSupplier(picture) { png.toByteArray().inputStream() }
                dispatchResult(requestCode, listOf(picture))
            }
        }
    }

    /** Taps "Attach screenshots" and returns the copy the app made, dated two days ago. */
    private fun attachOldScreenshot(): File {
        compose.onNodeWithText(context.getString(R.string.feedback_attach)).performScrollTo().performClick()
        compose.waitUntil(5_000) { screenshotsShown() == 1 }
        val file = folder.listFiles()!!.single()
        assertTrue(file.setLastModified(System.currentTimeMillis() - 2 * day))
        return file
    }

    private fun screenshotsShown() =
        compose.onAllNodesWithContentDescription(context.getString(R.string.feedback_attach_remove, 1), useUnmergedTree = true).fetchSemanticsNodes().size

    /** An old file no draft shows: once it has gone, the clean-up of the form just opened has run. */
    private fun leftover(name: String) = File(folder, name).apply {
        writeText("x")
        setLastModified(System.currentTimeMillis() - 2 * day)
    }

    private fun waitForCleanUpOf(file: File) = compose.waitUntil(5_000) { !file.exists() }

    private fun assertClosed() = compose.onNode(hasSetTextAction()).assertDoesNotExist()

    private fun show() {
        compose.setContent {
            ScanProTheme {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides photoPicker) {
                    Column(Modifier.verticalScroll(rememberScrollState())) { SupportPage(remember { SnackbarHostState() }) }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun open(row: Int) {
        compose.onNodeWithText(context.getString(row)).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertExists()
    }

    private fun back() {
        compose.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun aReportClosedWithBackIsStillThereWhenOpenedAgain() {
        show()
        open(R.string.settings_report_issue_title)
        compose.onNodeWithText(context.getString(R.string.feedback_cat_crash)).performClick()
        compose.onNode(hasSetTextAction()).performTextInput(typed)
        back()

        open(R.string.settings_request_features)
        compose.onNodeWithText(typed).assertDoesNotExist()
        back()

        open(R.string.settings_report_issue_title)
        compose.onNodeWithText(typed).assertExists()
        compose.onNodeWithText(context.getString(R.string.feedback_cat_crash)).assertIsSelected()
    }

    @Test
    fun aSentFormOpensEmpty() {
        show()
        open(R.string.settings_request_features)
        compose.onNode(hasSetTextAction()).performTextInput(typed)
        compose.onNodeWithText(context.getString(R.string.feedback_form_submit)).performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() }

        open(R.string.settings_request_features)
        compose.onNodeWithText(typed).assertDoesNotExist()
    }

    @Test
    fun theTextAndCategoriesSurviveSavingTheScreen() {
        val draft = FeedbackDraft(listOf(IssueCategory.QUALITY, IssueCategory.CRASH), typed)
        val saved = with(FeedbackDraft.Saver) { SaverScope { true }.save(draft) }
        val restored = FeedbackDraft.Saver.restore(saved!!)!!
        assertEquals(typed, restored.text)
        assertEquals(draft.categories, restored.categories)
    }

    @Test
    fun aReportClosedWithASwipeOrATapOutsideKeepsItsTextAndScreenshot() {
        show()
        open(R.string.settings_report_issue_title)
        compose.onNode(hasSetTextAction()).performTextInput(typed)
        val screenshot = attachOldScreenshot()

        // The other form's clean-up takes what nobody shows, not the closed report's screenshot.
        val issueHeading = context.getString(R.string.feedback_form_issue_heading)
        compose.onNodeWithText(issueHeading).performScrollTo()
        gestures.swipeDown(issueHeading)
        assertClosed()
        val unused = leftover("screenshot_unused.png")
        open(R.string.settings_request_features)
        waitForCleanUpOf(unused)
        assertEquals("the other form has no screenshot of its own", 0, screenshotsShown())
        gestures.tapOutside(context.getString(R.string.feedback_form_feature_heading))
        assertClosed()

        repeat(2) {
            open(R.string.settings_report_issue_title)
            compose.onNodeWithText(typed).assertExists()
            assertEquals(1, screenshotsShown())
            assertTrue(screenshot.exists())
            gestures.tapOutside(issueHeading)
            assertClosed()
        }
    }

    @Test
    fun sendingGivesAnOldScreenshotAnotherDay() {
        show()
        open(R.string.settings_request_features)
        compose.onNode(hasSetTextAction()).performTextInput(typed)
        val screenshot = attachOldScreenshot()
        compose.onNodeWithText(context.getString(R.string.feedback_form_submit)).performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() }

        val sent = shadowOf(context).nextStartedActivity
        assertEquals(screenshot.name, sent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)?.lastPathSegment)
        assertTrue("dated again when it was sent", System.currentTimeMillis() - screenshot.lastModified() < day / 2)

        // No draft shows it any more, so only its new date keeps it from the next form's clean-up.
        val unused = leftover("screenshot_unused.png")
        open(R.string.settings_report_issue_title)
        waitForCleanUpOf(unused)
        assertEquals(0, screenshotsShown())
        assertTrue(screenshot.exists())
    }
}
