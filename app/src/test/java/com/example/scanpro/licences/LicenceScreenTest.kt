package com.example.scanpro.licences

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F417: the offline licences screen opens from the real generated asset, lists a known library and shows its full text. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class LicenceScreenTest {
    @get:Rule val rule = createComposeRule()

    private fun show(loader: (android.content.Context) -> List<LicenceEntry> = LicenceCatalogue::load) {
        rule.setContent {
            MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) { LicencesContent(loader = loader) } }
        }
    }

    @Test fun listsKnownLibraryAndOpensItsFullText() {
        show()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("licence_list").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("com.tom-roush:pdfbox-android", substring = true).performScrollTo().assertIsDisplayed().performClick()
        rule.onNodeWithTag("licence_text").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION", substring = true).assertExists()
    }

    @Test fun assetHasBothModulesBundledNativeCodeAndNoRestrictedLicence() {
        val entries = LicenceCatalogue.load(ApplicationProvider.getApplicationContext())
        assertTrue(entries.size > 200)
        assertTrue(entries.any { it.name.startsWith("com.google.mlkit:translate") })      // :translate module
        assertTrue(entries.any { it.id == "org.opencv" })                          // native
        assertTrue(entries.any { it.id == "font:manrope" })
        assertTrue(entries.none { it.name.contains("jaudiotagger", ignoreCase = true) })    // R187
        val restricted = Regex("GPL|Lesser|Affero|NonCommercial|Non-Commercial", RegexOption.IGNORE_CASE)
        assertTrue(entries.filter { restricted.containsMatchIn(it.licence) }.map { it.name }.isEmpty())
        assertTrue(entries.all { e -> e.texts.all { it.body.length > 200 } })
    }

    @Test fun brokenCatalogueShowsErrorAndRetry() {
        var calls = 0
        show { calls++; if (calls == 1) error("corrupt") else listOf(LicenceEntry("x", "x:x", "1", "Apache-2.0", "", listOf(LicenceText("t", "Apache text ".repeat(30))))) }
        rule.onNodeWithText("The licence list could not be loaded.").assertExists()
        rule.onNodeWithText("Try again").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("licence_list").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2, calls)
    }

    @Test fun parserRejectsMissingTextAndEmptyAndWrongSchema() {
        fun bad(json: String) = try { LicenceCatalogue.parse(json); fail("accepted: $json") } catch (_: Exception) {}
        bad("""{"schema":2,"texts":{},"entries":[]}""")
        bad("""{"schema":1,"texts":{},"entries":[]}""")
        bad("""{"schema":1,"texts":{},"entries":[{"id":"a","name":"a","version":"1","licence":"L","texts":["gone"]}]}""")
        bad("""{"schema":1,"texts":{"t":"  "},"entries":[{"id":"a","name":"a","version":"1","licence":"L","texts":["t"]}]}""")
        assertEquals(1, LicenceCatalogue.parse("""{"schema":1,"texts":{"t":"body"},"entries":[{"id":"a","name":"a","version":"1","licence":"L","texts":["t"]}]}""").size)
    }

    @Test fun longNoticeStaysInsideTheScrollingPage() {
        val long = "Long licence line. ".repeat(2000)
        show { listOf(LicenceEntry("x", "x:x", "1", "Apache-2.0", "", listOf(LicenceText("t", long)))) }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("licence_list").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("x:x", substring = true).performClick()
        val w = rule.onNodeWithTag("licences_content").fetchSemanticsNode().size.width
        val tw = rule.onNodeWithTag("licence_text").fetchSemanticsNode().size.width
        assertTrue("text width $tw exceeds page $w", tw <= w)
    }
}
