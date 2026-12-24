package com.example.scanpro.release

import com.example.scanpro.feature.tools.CONVERT_TO_PDF_ID
import com.example.scanpro.feature.tools.PDF_TOOLS
import com.example.scanpro.model.MAX_PAGES
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The store listing may only promise what the app does: documents stop at [MAX_PAGES] pages, and the tools can be counted. */
class StoreListingClaimsTest {
    private val listing = File("../store/listing")

    /** Each listing language with the words that would promise documents of any length. */
    private val noPageLimit = mapOf(
        "en-GB" to "page limit",
        "hi-IN" to "पन्नों की कोई सीमा",
        "kn-IN" to "ಪುಟಗಳ ಮಿತಿ",
        "ml-IN" to "പേജ് പരിധി",
        "ta-IN" to "பக்க வரம்பு",
        "te-IN" to "పేజీల పరిమితి",
    )

    private fun full(locale: String) = File(listing, "$locale/full.txt").readText()

    @Test fun `every listing language is checked`() {
        assertEquals(noPageLimit.keys, listing.listFiles().orEmpty().filter { it.isDirectory }.map { it.name }.toSet())
    }

    @Test fun `no language promises documents without a page limit`() {
        noPageLimit.forEach { (locale, phrase) ->
            assertFalse("$locale: the app refuses more than $MAX_PAGES pages", full(locale).contains(phrase, ignoreCase = true))
        }
    }

    @Test fun `the listing says more than a number of PDF tools the app really exceeds`() {
        // The Convert to PDF tile only leads to other tools, so it is not one more tool.
        val tools = PDF_TOOLS.count { it.id != CONVERT_TO_PDF_ID }
        noPageLimit.keys.forEach { locale ->
            val claimed = full(locale).lines().firstNotNullOf { Regex("""^• \D*?(\d+)\D* PDF """).find(it) }.groupValues[1].toInt()
            assertTrue("$locale: claims more than $claimed PDF tools, the app has $tools", tools > claimed)
        }
    }

    @Test fun `the launch guide holds the same English text`() {
        assertTrue(File("../docs/playstore-release/LAUNCH_GUIDE.md").readText().contains(full("en-GB").trim()))
    }
}
