package com.example.scanpro.feature.tools

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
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

    private fun show(session: FileInfoSession) = compose.setContent { MaterialTheme { Column { SignatureSection(session) } } }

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
    fun anUnsignedPdfShowsNoSection() {
        show(FileInfoSession(Uri.EMPTY, meta, emptyList()))
        assertEquals(0, compose.onAllNodesWithText(s(R.string.meta_section_signatures)).fetchSemanticsNodes().size)
    }
}
