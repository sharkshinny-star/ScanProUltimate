package com.example.scanpro.core.ui

import android.app.Application
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SharedStreamClipDataTest {
    @Test
    fun `a share that carries its file only in ClipData is still read (audit F1)`() {
        val uri = Uri.parse("content://example.docs/item/7")
        val intent = Intent(Intent.ACTION_SEND).apply { clipData = ClipData.newRawUri("file", uri) }
        assertEquals(uri, sharedStream(intent))
    }

    @Test
    fun `EXTRA_STREAM still wins over ClipData`() {
        val extra = Uri.parse("content://example.docs/item/1")
        val clip = Uri.parse("content://example.docs/item/2")
        val intent = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, extra).apply { clipData = ClipData.newRawUri("f", clip) }
        assertEquals(extra, sharedStream(intent))
    }

    @Test
    fun `a share with neither gives nothing`() {
        assertNull(sharedStream(Intent(Intent.ACTION_SEND)))
    }
}
