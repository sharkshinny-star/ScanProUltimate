package com.example.scanpro.imaging

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.text.UserFacingException
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A file Protect cannot read gives the plain translated reason, never the library's English message (copy-locales-2). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PdfSecurityProtectFailureTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun corruptPdfFailsWithThePlainUnsupportedMessage() {
        PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
        val source = temp.newFile("broken.pdf").apply { writeText("%PDF-1.4\nthis is not a real PDF body") }
        val destination = File(temp.root, "out.pdf")
        try {
            PdfSecurity.protect(source, destination, "longenough1")
            fail("A corrupt PDF must not be protected")
        } catch (error: UserFacingException) {
            assertEquals(R.string.err_could_not_protect_pdf_unsupported, error.messageRes)
            assertEquals(0, error.args.size)
            assertNotNull("The library failure stays in the cause for logs", error.cause)
            assertFalse(destination.exists())
        }
    }
}
