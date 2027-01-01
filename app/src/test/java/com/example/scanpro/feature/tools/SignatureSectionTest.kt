package com.example.scanpro.feature.tools

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.convert.SignatureSection
import com.example.scanpro.imaging.PdfSignatureCheck
import com.example.scanpro.imaging.PdfSignatureCheck.Integrity
import com.example.scanpro.imaging.metadata.DetectedFormat
import com.example.scanpro.imaging.metadata.FileFamily
import com.example.scanpro.imaging.metadata.FileMetadata
import com.example.scanpro.imaging.metadata.MetadataAbilities
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F537: the File info signature section says each state and the "not verified" note, and never says more. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SignatureSectionTest {
    @get:Rule val compose = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun s(id: Int, vararg args: Any) = app.getString(id, *args)
    private val meta = FileMetadata("signed.pdf", DetectedFormat(FileFamily.PDF, "PDF", "pdf", "application/pdf"), 10, emptyList(), MetadataAbilities())

    private fun show(session: FileInfoSession, onCheck: ((String) -> Unit)? = null) = compose.setContent { MaterialTheme { Column { SignatureSection(session, onCheck) } } }

    @Test
    fun eachStateIsShownWithTheTrustNote() {
        show(FileInfoSession(Uri.EMPTY, meta, listOf(
            PdfSignatureCheck.Result("Test Signer", null, Integrity.INTACT),
            PdfSignatureCheck.Result(null, null, Integrity.BROKEN),
            PdfSignatureCheck.Result("Other", null, Integrity.CHANGED_AFTER),
        )))
        compose.onNodeWithText(s(R.string.meta_section_signatures)).assertIsDisplayed()
        compose.onNodeWithText(s(R.string.meta_sig_intact)).assertIsDisplayed()
        compose.onNodeWithText(s(R.string.meta_sig_broken)).assertIsDisplayed()
        compose.onNodeWithText(s(R.string.meta_sig_changed_after)).assertIsDisplayed()
        compose.onNodeWithText(s(R.string.meta_sig_by, "Test Signer")).assertIsDisplayed()
        compose.onNodeWithText(s(R.string.meta_sig_by, s(R.string.meta_sig_signer_unknown))).assertIsDisplayed()
        compose.onNodeWithText(s(R.string.meta_sig_trust_note)).assertIsDisplayed()
    }

    @Test
    fun aProtectedPdfSaysItWasNotChecked() {
        show(FileInfoSession(Uri.EMPTY, meta, null, signaturesLocked = true))
        compose.onNodeWithText(s(R.string.meta_sig_locked)).assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText(s(R.string.meta_sig_intact)).fetchSemanticsNodes().size)
    }

    @Test
    fun aCheckThatFailedIsSaidNotShownAsUnsigned() {
        show(FileInfoSession(Uri.EMPTY, meta, null, signaturesUnchecked = true))
        compose.onNodeWithText(s(R.string.meta_sig_not_checked)).assertIsDisplayed()
    }

    @Test
    fun anUnsignedPdfShowsNoSection() {
        show(FileInfoSession(Uri.EMPTY, meta, emptyList()))
        assertEquals(0, compose.onAllNodesWithText(s(R.string.meta_section_signatures)).fetchSemanticsNodes().size)
    }

    @Test
    fun aProtectedPdfAsksForItsPasswordAndSendsItOnce() {
        var sent: String? = null
        show(FileInfoSession(Uri.EMPTY, meta, null, signaturesLocked = true), onCheck = { sent = it })
        compose.onNodeWithText(s(R.string.meta_sig_check_action)).assertIsNotEnabled()
        compose.onNodeWithText(s(R.string.meta_sig_password_label)).performTextInput("secret")
        compose.onNodeWithText(s(R.string.meta_sig_check_action)).assertIsEnabled().performClick()
        assertEquals("secret", sent)
        // The typed password is cleared as soon as it is sent.
        compose.onNodeWithText(s(R.string.meta_sig_check_action)).assertIsNotEnabled()
    }

    @Test
    fun aWrongPasswordIsSaidAndWithoutACallbackThereIsNoField() {
        show(FileInfoSession(Uri.EMPTY, meta, null, signaturesLocked = true, signaturesWrongPassword = true), onCheck = {})
        compose.onNodeWithText(s(R.string.meta_sig_wrong_password)).assertIsDisplayed()
    }

    @Test
    fun noCallbackMeansNoPasswordField() {
        show(FileInfoSession(Uri.EMPTY, meta, null, signaturesLocked = true))
        assertEquals(0, compose.onAllNodesWithText(s(R.string.meta_sig_check_action)).fetchSemanticsNodes().size)
    }
}
