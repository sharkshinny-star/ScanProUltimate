package com.example.scanpro.imaging

import android.app.Application
import android.content.res.Configuration
import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Redact and N-up counts never read "1 areas" or "1 matches on 1 pages" (tools-convert-security-2). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RedactAndNupCountsTest {
    private fun res(tag: String): Resources {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val config = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        return app.createConfigurationContext(config).resources
    }

    private fun Resources.redact(matches: Int, pages: Int) = getString(
        R.string.tools_redact_done,
        getQuantityString(R.plurals.tools_redact_matches, matches, matches),
        getQuantityString(R.plurals.tools_redact_pages, pages, pages)
    )

    private fun Resources.boxes(areas: Int, pages: Int) = getString(
        R.string.tools_redact_box_done,
        getQuantityString(R.plurals.tools_redact_areas, areas, areas),
        getQuantityString(R.plurals.tools_redact_pages, pages, pages)
    )

    private fun Resources.nup(pages: Int, sheets: Int) = getString(
        R.string.tools_nup_done,
        getQuantityString(R.plurals.tools_nup_pages, pages, pages),
        getQuantityString(R.plurals.tools_nup_sheets, sheets, sheets)
    )

    private fun Resources.apply(n: Int) = getQuantityString(R.plurals.tools_redact_box_apply, n, n)

    @Test fun englishUsesTheSingularForOne() {
        val en = res("en")
        assertEquals("Blacked out 1 match on 1 page", en.redact(1, 1))
        assertEquals("Blacked out 3 matches on 2 pages", en.redact(3, 2))
        assertEquals("Redact 1 area", en.apply(1))
        assertEquals("Redact 3 areas", en.apply(3))
        assertEquals("Blacked out 1 area on 1 page", en.boxes(1, 1))
        assertEquals("Blacked out 3 areas on 2 pages", en.boxes(3, 2))
        assertEquals("Placed 1 page on 1 sheet", en.nup(1, 1))
        assertEquals("Placed 4 pages on 2 sheets", en.nup(4, 2))
    }

    @Test fun everyLanguageFillsEveryCount() {
        for (tag in listOf("en", "hi", "kn", "ml", "ta", "te")) {
            val r = res(tag)
            for ((a, b) in listOf(1 to 1, 3 to 2)) {
                for (text in listOf(r.redact(a, b), r.boxes(a, b), r.nup(a, b), r.apply(a))) {
                    assertFalse("$tag leaves a placeholder: $text", '%' in text)
                    assertFalse("$tag drops a count: $text", a.toString() !in text)
                }
                for (text in listOf(r.redact(a, b), r.boxes(a, b), r.nup(a, b))) {
                    assertFalse("$tag drops the page count: $text", b.toString() !in text)
                }
            }
        }
    }
}
