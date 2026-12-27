package com.example.scanpro.feature.tools.image

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.ProtectRequest
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F908: Images to PDF took pages out of a PDF that forbids copying without asking for its permissions password. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
internal class PdfPagesPermissionTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val plain get() = File(app.cacheDir, "plain.pdf")

    @Before fun makeThePdf() {
        PDFBoxResourceLoader.init(app)
        PDDocument().use { doc -> repeat(3) { doc.addPage(PDPage()) }; doc.save(plain) }
    }

    private fun limited(open: String?): Uri {
        val made = File(app.cacheDir, "limited.pdf")
        PdfSecurity.protect(plain, made, ProtectRequest(openPassword = open, permissionsPassword = "owner-pass"))
        return Uri.fromFile(made)
    }

    private fun given(uri: Uri, password: String?) = runBlocking { allowed(app, uri, PickedPdf.Open(uri), password) }
    private fun question(uri: Uri) = PickedPdf.Limited(PickedPdf.Open(uri), wrong = false)

    @Test fun aPdfThatForbidsCopyingAsksForItsPermissionsPassword() {
        val uri = limited(open = null)
        assertEquals(question(uri), given(uri, null))
    }

    @Test fun onlyThePermissionsPasswordIsEnoughForAProtectedOne() {
        val uri = limited(open = "open-pass")
        assertEquals(question(uri), given(uri, "open-pass"))
        assertEquals(PickedPdf.Open(uri), given(uri, "owner-pass"))
    }

    @Test fun aPdfWithoutLimitsAsksNothing() {
        val uri = Uri.fromFile(plain)
        assertEquals(PickedPdf.Open(uri), given(uri, null))
    }
}
