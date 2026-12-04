package com.example.scanpro.imaging

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T53b: the results of Watermark, Page numbers and PDF to text say "1 page", not "1 pages". */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CountedMessagesTest {
    private val resources = ApplicationProvider.getApplicationContext<Application>().resources

    @Test fun watermarkSaysPageForOne() {
        assertEquals("Watermark added to 1 page", resources.getQuantityString(R.plurals.tools_watermark_success, 1, 1))
        assertEquals("Watermark added to 3 pages", resources.getQuantityString(R.plurals.tools_watermark_success, 3, 3))
    }

    @Test fun pageNumbersSayPageForOne() {
        assertEquals("Page numbers added to 1 page", resources.getQuantityString(R.plurals.tools_page_numbers_success, 1, 1))
        assertEquals("Page numbers added to 2 pages", resources.getQuantityString(R.plurals.tools_page_numbers_success, 2, 2))
    }

    @Test fun textExtractionSaysPageForOne() {
        // The word count is its own plural now (T54-04), so one word is never "1 words".
        fun words(n: Int) = resources.getQuantityString(R.plurals.tools_pdf2text_words, n, n)
        assertEquals("Extracted 40 words across 1 page (2 kB)", resources.getQuantityString(R.plurals.tools_pdf2text_success, 1, words(40), 1, "2 kB"))
        assertEquals("Extracted 400 words across 5 pages (9 kB)", resources.getQuantityString(R.plurals.tools_pdf2text_success, 5, words(400), 5, "9 kB"))
    }
}
