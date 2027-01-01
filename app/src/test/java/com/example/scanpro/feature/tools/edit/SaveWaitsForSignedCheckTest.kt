package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.image.AddImagePageContent
import com.example.scanpro.feature.tools.image.loadPdfFactsFor
import com.example.scanpro.feature.tools.PdfFacts
import com.example.scanpro.feature.tools.FormSession
import com.example.scanpro.feature.tools.SAVE_SHEET_NEW_TAG
import com.example.scanpro.feature.tools.SAVE_SHEET_REPLACE_TAG
import com.example.scanpro.feature.tools.SAVE_SHEET_SAVE_TAG
import com.example.scanpro.feature.tools.SaveRequest
import com.example.scanpro.feature.tools.SaveTarget
import com.example.scanpro.imaging.FormField
import com.example.scanpro.imaging.FormFieldKind
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.SIGNATURE_CHECK_TIMEOUT_MS
import com.example.scanpro.imaging.SignatureState
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private val source = Uri.parse("file:///signed form.pdf")
    private val saved = mutableListOf<Pair<SaveRequest, Uri?>>()
    private fun text(id: Int) = context.getString(id)
    private fun shown(id: Int) = rule.onAllNodesWithText(text(id)).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(id: Int) = rule.waitUntil(10_000) { shown(id) }

    /** Fill form with one answer changed, on a PDF the check finds [state]. */
    private fun fillForm(state: SignatureState) {
        val field = FormField("name", "Name", FormFieldKind.TEXT, "")
        val session = FormSession(source, listOf(field), mapOf("name" to "Ravi"))
        rule.setContent {
            MaterialTheme {
                FormFillDialog(
                    session, onValueChange = { _, _ -> }, onSave = { _, request, original -> saved += request to original },
                    canReplaceFor = { it }, signatureCheck = { state }, onClose = {}
                )
            }
        }
        rule.waitForIdle()
    }

    private fun chooseSave(target: String) {
        rule.onNodeWithText(context.resources.getQuantityString(R.plurals.tools_form_save_changes, 1, 1)).performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag(target).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag(target).performClick()
        rule.onNodeWithTag(SAVE_SHEET_SAVE_TAG).performClick()
    }

    // edit-pdf-3: Fill form replaced a signed original without a word about its signature.
    @Test fun fillFormAsksBeforeReplacingASignedOriginal() {
        fillForm(SignatureState.SIGNED)
        chooseSave(SAVE_SHEET_REPLACE_TAG)
        waitFor(R.string.edit_session_signed_title)
        rule.onNodeWithText(text(R.string.edit_session_signed_body)).assertExists()
        assertEquals("nothing is saved before the answer", 0, saved.size)

        rule.onNodeWithText(text(R.string.common_cancel)).performClick()
        rule.waitForIdle()
        assertEquals("Cancel saves nothing", 0, saved.size)
        rule.onNodeWithText("Ravi").assertExists()

        chooseSave(SAVE_SHEET_REPLACE_TAG)
        waitFor(R.string.edit_session_signed_title)
        rule.onNodeWithText(text(R.string.edit_session_signed_confirm)).performClick()
        rule.waitForIdle()
        assertEquals(listOf<Uri?>(source), saved.map { it.second })
        assertFalse(shown(R.string.edit_session_signed_title))
    }

    @Test fun fillFormSavesAnUnsignedPdfAtOnce() {
        fillForm(SignatureState.NOT_SIGNED)
        chooseSave(SAVE_SHEET_NEW_TAG)
        rule.waitUntil(10_000) { saved.isNotEmpty() }
        rule.waitForIdle()
        assertEquals(listOf(SaveTarget.NEW_FILE to null), saved.map { it.first.target to it.second })
        assertFalse(shown(R.string.edit_session_signed_title))
    }

    // Fill scanned form uses the same two pieces around its review page.
    @Test fun aNewFileOfASignedPdfIsAskedAboutToo() {
        val request = SaveRequest(SaveTarget.NEW_FILE, "Form filled", null, null)
        var saves = 0
        rule.setContent { MaterialTheme { SignedSaveQuestion(request, rememberSignatureState(source) { SignatureState.SIGNED }, onSave = { saves++ }, onCancel = {}) } }
        waitFor(R.string.ep1_signed_copy_body)
        assertEquals(0, saves)
        rule.onNodeWithText(text(R.string.ep1_signed_copy_confirm)).performClick()
        rule.waitForIdle()
        assertEquals(1, saves)
    }

    @Test fun aCheckThatNeverAnswersWaitsAndThenWarnsThatThePdfMightBeSigned() {
        val never = CountDownLatch(1)
        val request = SaveRequest(SaveTarget.REPLACE_ORIGINAL, "Form filled", null, null)
        var saves = 0
        try {
            rule.mainClock.autoAdvance = false
            rule.setContent {
                MaterialTheme {
                    SignedSaveQuestion(request, rememberSignatureState(source) { never.await(); SignatureState.NOT_SIGNED }, onSave = { saves++ }, onCancel = {})
                }
            }
            rule.mainClock.advanceTimeBy(SIGNATURE_CHECK_TIMEOUT_MS / 2)
            rule.onNodeWithText(text(R.string.cvt_repair_checking)).assertExists()
            rule.mainClock.advanceTimeBy(SIGNATURE_CHECK_TIMEOUT_MS)
            rule.onNodeWithText(text(R.string.ep2_fix_signed_unsure_title)).assertExists()
            rule.onNodeWithText(text(R.string.ep2_fix_signed_unsure_body)).assertExists()
            assertEquals(0, saves)
        } finally {
            never.countDown()
        }
    }
}

private class StateBox(initial: Boolean) {
    private val state = androidx.compose.runtime.mutableStateOf(initial)
    var value: Boolean
        get() = state.value
        set(v) { state.value = v }
}


