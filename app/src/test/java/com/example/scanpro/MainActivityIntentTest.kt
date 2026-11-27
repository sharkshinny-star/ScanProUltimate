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
}
