package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.image.AddImagePageContent
import com.example.scanpro.feature.tools.image.loadPdfFactsFor
import com.example.scanpro.feature.tools.PdfFacts
import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** m10: Save a copy and Save to the original wait for the signed-PDF check, so no warning is skipped by a fast tap. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SaveWaitsForSignedCheckTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    @Test fun saveWaitsForTheSignedCheckAndThenAsksFirstWhenSigned() {
        assertEquals(SaveStep.WAIT, saveStepFor(signedChecking = true, originalSigned = false))
        assertEquals("not even a signed answer arrives early", SaveStep.WAIT, saveStepFor(signedChecking = true, originalSigned = true))
        assertEquals(SaveStep.WARN, saveStepFor(signedChecking = false, originalSigned = true))
        assertEquals(SaveStep.SAVE, saveStepFor(signedChecking = false, originalSigned = false))
    }

    // The Save dialog itself holds a text field, and a Material dialog with one never goes idle in Robolectric (see
    // DialogKeyboardLayoutTest): the dialog's own two buttons are wired to saveStepFor and to this flag; the wiring is
    // for a phone check. Save to the original's button is testable on its own.
    @Test fun saveToTheOriginalIsOffWhileTheCheckRuns() {
        val checking = StateBox(true)
        var chosen = 0
        rule.setContent { MaterialTheme { SaveToOriginalChoice(enabled = !checking.value, onClick = { chosen++ }) } }
        rule.onNodeWithTag(EDIT_SAVE_ORIGINAL_TAG).assertIsNotEnabled()
        checking.value = false
        rule.waitForIdle()
        rule.onNodeWithTag(EDIT_SAVE_ORIGINAL_TAG).assertIsEnabled()
        rule.onNodeWithTag(EDIT_SAVE_ORIGINAL_TAG).performClick()
        assertEquals(1, chosen)
    }

    // m-c: a check that timed out or met a password warns that the PDF might be signed, for both Save buttons.
    @Test fun anUnsureCheckWarnsThatThePdfMightBeSigned() {
        val unsure = StateBox(true)
        rule.setContent { MaterialTheme { SignedCopyWarning(onConfirm = {}, onDismiss = {}, unsure = unsure.value) } }
        rule.onNodeWithText(context.getString(com.example.scanpro.R.string.ep2_fix_signed_unsure_title)).assertExists()
        rule.onNodeWithText(context.getString(com.example.scanpro.R.string.ep2_fix_signed_unsure_copy_body)).assertExists()
        unsure.value = false
        rule.waitForIdle()
        rule.onNodeWithText(context.getString(com.example.scanpro.R.string.edit_session_signed_title)).assertExists()
    }


}

private class StateBox(initial: Boolean) {
    private val state = androidx.compose.runtime.mutableStateOf(initial)
    var value: Boolean
        get() = state.value
        set(v) { state.value = v }
}


