package com.example.scanpro.data

import android.net.Uri
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.model.PdfQuality
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Importing a PDF with a password: only a refused password says "wrong password"; any other failure keeps its own cause. */
class PdfImportUnlockErrorTest : RepositoryTestBase() {
    private fun attempt(file: File, password: String): Throwable? = runBlocking {
        try {
            repository.importPdf(Uri.fromFile(file), PdfQuality.BALANCED, autoTitle = false, password = password)
            null
        } catch (error: Exception) {
            error
        }
    }

    @Test fun aRefusedPasswordIsReportedAsWrong() {
        val plain = File(context.cacheDir, "plain_${System.nanoTime()}.pdf")
        PDDocument().use { it.addPage(PDPage()); it.save(plain) }
        val locked = File(context.cacheDir, "locked_${System.nanoTime()}.pdf")
        PdfSecurity.protect(plain, locked, "securepass123")
        val error = attempt(locked, "not-the-password")
        assertTrue("was $error", error is PdfPasswordRequiredException)
        assertEquals(true, (error as PdfPasswordRequiredException).wrongPassword)
    }

    @Test fun aDamagedFileIsNotCalledAWrongPassword() {
        val damaged = File(context.cacheDir, "damaged_${System.nanoTime()}.pdf").apply { writeText("this is not a pdf at all") }
        val error = attempt(damaged, "anything")
        assertNotNull("a damaged file must not import", error)
        if (error is PdfPasswordRequiredException) fail("a damaged file was reported as a wrong password")
    }
}
