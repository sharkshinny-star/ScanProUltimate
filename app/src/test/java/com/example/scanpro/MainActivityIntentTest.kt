package com.example.scanpro

import com.example.scanpro.core.util.MimeTypes
import org.junit.Assert.assertEquals
import org.junit.Test

class MainActivityIntentTest {

    @Test
    fun `missing intent type falls back to content resolver provider type`() {
        assertEquals(
            MimeTypes.PDF,
            resolveExternalMimeType(
                intentType = null,
                providerType = MimeTypes.PDF,
                uriString = "content://com.example.docs/item/42"
            )
        )
    }

    @Test
    fun `wildcard intent type prefers specific provider image type`() {
        assertEquals(
            MimeTypes.JPEG,
            resolveExternalMimeType(
                intentType = "*/*",
                providerType = MimeTypes.JPEG,
                uriString = "content://com.example.gallery/media/9"
            )
        )
    }

    @Test
    fun `octet-stream intent type prefers specific provider pdf type`() {
        assertEquals(
            MimeTypes.PDF,
            resolveExternalMimeType(
                intentType = "application/octet-stream",
                providerType = MimeTypes.PDF,
                uriString = "content://com.example.mail/attachment/1"
            )
        )
    }

    @Test
    fun `wildcard or octet-stream resolves pdf extension before query fragment`() {
        assertEquals(
            MimeTypes.PDF,
            resolveExternalMimeType(
                intentType = "*/*",
                providerType = null,
                uriString = "content://com.example.files/download/invoice.PDF?token=abc#page=2"
            )
        )
        assertEquals(
            MimeTypes.PDF,
            resolveExternalMimeType(
                intentType = "application/octet-stream",
                providerType = "application/octet-stream",
                uriString = "content://com.example.files/scan.pdf"
            )
        )
    }

    @Test
    fun `explicit image intent type is kept when provider returns null`() {
        assertEquals(
            MimeTypes.PNG,
            resolveExternalMimeType(
                intentType = MimeTypes.PNG,
                providerType = null,
                uriString = "content://com.example.share/1"
            )
        )
    }

    @Test
    fun `generic non-pdf extension stays non-pdf`() {
        assertEquals(
            "application/octet-stream",
            resolveExternalMimeType(
                intentType = "*/*",
                providerType = "application/octet-stream",
                uriString = "content://com.example.share/archive.bin"
            )
        )
    }

    @Test
    fun `an odd provider type for a PDF does not override the intent's PDF type`() {
        // Audit B1: application/x-pdf (and friends) from a provider, no .pdf in the name, was dropped silently.
        listOf("application/x-pdf", "application/download", "application/unknown", "binary/octet-stream").forEach { odd ->
            assertEquals(
                odd,
                MimeTypes.PDF,
                resolveExternalMimeType(intentType = MimeTypes.PDF, providerType = odd, uriString = "content://mail/attachment/123")
            )
        }
    }

    @Test
    fun `an odd provider type for a picture does not override the intent's image type`() {
        assertEquals(
            "image/png",
            resolveExternalMimeType(intentType = "image/png", providerType = "application/download", uriString = "content://mail/attachment/9")
        )
    }

    @Test
    fun `a specific provider type still wins over a wildcard intent type`() {
        assertEquals(
            MimeTypes.PDF,
            resolveExternalMimeType(intentType = "*/*", providerType = MimeTypes.PDF, uriString = "content://docs/1")
        )
    }

    @Test
    fun openWithThatNamesAPdfNeedsNoProviderCall() {
        // The viewer is queued before the first frame only when the type is known without asking the sender.
        assertEquals(MimeTypes.PDF, typeKnownWithoutProvider(MimeTypes.PDF, "content://files/1"))
        assertEquals(MimeTypes.PDF, typeKnownWithoutProvider("*/*", "content://files/report.pdf"))
        assertEquals("image/jpeg", typeKnownWithoutProvider("image/jpeg", "content://files/2"))
    }

    @Test
    fun openWithOfAnUnknownTypeAsksTheProvider() {
        assertEquals(null, typeKnownWithoutProvider(null, "content://files/3"))
        assertEquals(null, typeKnownWithoutProvider("*/*", "content://files/4"))
        assertEquals(null, typeKnownWithoutProvider("application/octet-stream", "content://files/5"))
    }
}
