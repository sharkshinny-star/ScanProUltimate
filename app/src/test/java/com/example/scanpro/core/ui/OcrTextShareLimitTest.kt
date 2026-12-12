package com.example.scanpro.core.ui

import android.app.Activity
import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * BUG-crash-2: a long OCR'd document's text no longer goes over binder in one piece, which threw
 * TransactionTooLargeException and closed the app on Share text or Copy.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class OcrTextShareLimitTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    // The screens share from an Activity; an application context would need FLAG_ACTIVITY_NEW_TASK.
    private val context: Activity = Robolectric.buildActivity(Activity::class.java).setup().get()

    private fun document(pageText: String, pages: Int) = ScanDocument(
        id = "d1", title = "Big book", createdAt = 0L, updatedAt = 0L, pdfPath = "", sizeBytes = 0L,
        pages = List(pages) { i -> ScanPage(id = "p$i", documentId = "d1", position = i, sourcePath = "", imagePath = "", ocrText = pageText) }
    )

    private fun innerIntent(): Intent {
        val chooser = shadowOf(context).nextStartedActivity
        assertNotNull("a chooser was started", chooser)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        return chooser.getParcelableExtra(Intent.EXTRA_INTENT)!!
    }

    @Test
    fun longTextIsSharedAsATextFileNotAnExtra() {
        shareOcrText(context, document("x".repeat(3_000), pages = 200))
        val inner = innerIntent()
        assertNull(inner.getStringExtra(Intent.EXTRA_TEXT))
        @Suppress("DEPRECATION")
        val uri = inner.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        assertNotNull(uri)
        assertTrue(uri.toString().endsWith("Big%20book.txt") || uri.toString().endsWith("Big book.txt"))
        val written = app.cacheDir.resolve("exports").walkTopDown().single { it.name == "Big book.txt" }
        assertEquals(document("x".repeat(3_000), pages = 200).ocrText, written.readText())
    }

    @Test
    fun shortTextStillGoesInline() {
        shareOcrText(context, document("hello", pages = 2))
        val inner = innerIntent()
        assertEquals("hello\n\nhello", inner.getStringExtra(Intent.EXTRA_TEXT))
        @Suppress("DEPRECATION")
        assertNull(inner.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
    }

    @Test
    fun oversizedCopyLeavesTheClipboardAloneAndSaysWhy() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        copyText(context, "y".repeat(MAX_INLINE_TEXT_CHARS + 1))
        assertFalse(clipboard.hasPrimaryClip())
        assertEquals(context.getString(R.string.core_text_too_long_to_copy), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun normalCopyStillWorks() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        copyText(context, "short")
        assertEquals("short", clipboard.primaryClip!!.getItemAt(0).text.toString())
    }
}
