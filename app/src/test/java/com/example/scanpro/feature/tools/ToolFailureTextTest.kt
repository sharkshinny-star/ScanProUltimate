package com.example.scanpro.feature.tools

import com.example.scanpro.R
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.imaging.OfficeConversionException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.IOException

/** E01: a failed tool shows its own message or the app's, never a library's internal English text. */
class ToolFailureTextTest {
    private val fallback = "Could not compress the PDF"

    @Test fun aLibraryMessageIsReplacedByTheToolsOwnText() {
        assertEquals(fallback, toolFailureText(IOException("Missing root object specification in trailer."), fallback))
        assertEquals(fallback, toolFailureText(IllegalStateException("Error: End-of-File, expected line"), fallback))
        assertEquals(fallback, toolFailureText(NumberFormatException("For input string: \"x\""), fallback))
        assertEquals(fallback, toolFailureText(RuntimeException(), fallback))
    }

    @Test fun theAppsOwnMessagesStillReachTheUser() {
        val ours = UserFacingException(R.string.tools_err_watermark)
        assertEquals(ours.message, toolFailureText(ours, fallback))
        assertNotEquals(fallback, toolFailureText(ours, fallback))
        assertEquals("The file is too large to convert", toolFailureText(OfficeConversionException("The file is too large to convert"), fallback))
    }

    @Test fun theOcrModelDownloadMessageIsTheAppsOwn() {
        // OcrEngine stops Make searchable with this while the text-reading model downloads; it must reach the user.
        val downloading = UserFacingException(R.string.msg_ocr_model_downloading, "Latin")
        assertEquals(downloading.message, toolFailureText(downloading, fallback))
        assertEquals(fallback, toolFailureText(IllegalStateException("Model not available"), fallback))
    }

    @Test fun outOfSpaceWinsOverEverything() {
        assertEquals("Not enough space", toolFailureText(IOException("ENOSPC"), fallback, outOfSpace = "Not enough space"))
        assertEquals("Not enough space", toolFailureText(UserFacingException(R.string.tools_err_watermark), fallback, outOfSpace = "Not enough space"))
    }
}

/** E08: after Save, the message names the copy when the provider gives its name. */
class SavedCopyMessageTest {
    private val named = { name: String -> "Copy saved as “$name”" }

    @Test fun theCopyIsNamed() {
        assertEquals("Copy saved as “Report_compressed.pdf”", savedCopyMessage("Report_compressed.pdf", named, "Saved"))
    }

    @Test fun withoutANameTheGenericMessageStays() {
        assertEquals("Saved", savedCopyMessage(null, named, "Saved"))
        assertEquals("Saved", savedCopyMessage("  ", named, "Saved"))
    }
}
