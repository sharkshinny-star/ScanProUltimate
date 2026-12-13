package com.example.scanpro.imaging

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

/** R102: the preview opens the provider's seekable descriptor first and copies to the cache only when it must. */
class PdfPreviewSessionSourceTest {
    @Test
    fun aSeekableDescriptorIsUsedWithoutCopying() {
        var copied = false
        val result = PdfPreviewSession.directOrCopy(direct = { "direct" }, copy = { copied = true; "copy" })
        assertEquals("direct", result)
        assertFalse(copied)
    }

    @Test
    fun noDescriptorOrAFailingOneFallsBackToTheCopy() {
        assertEquals("copy", PdfPreviewSession.directOrCopy<String>(direct = { null }, copy = { "copy" }))
        assertEquals("copy", PdfPreviewSession.directOrCopy<String>(direct = { throw IOException("not seekable") }, copy = { "copy" }))
    }

    @Test
    fun aProtectedFileIsNotCopiedToFailAgain() {
        var copied = false
        assertThrows(SecurityException::class.java) {
            PdfPreviewSession.directOrCopy<String>(direct = { throw SecurityException("password") }, copy = { copied = true; "copy" })
        }
        assertFalse(copied)
    }
}
