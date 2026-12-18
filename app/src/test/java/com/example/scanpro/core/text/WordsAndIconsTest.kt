package com.example.scanpro.core.text

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * U9 to U11 (UX round 3, W1-F): one word and one icon per action, one glossary, and the Edit and Convert tool groups
 * named with different verbs in every language. Read straight from the string files, so no Android runtime is needed.
 */
class WordsAndIconsTest {
    private val locales = listOf("values", "values-hi", "values-te", "values-kn", "values-ta", "values-ml")

    private fun strings(locale: String): Map<String, String> {
        val map = HashMap<String, String>()
        File("src/main/res/$locale").listFiles { f -> f.name.startsWith("strings") && f.name.endsWith(".xml") }!!.forEach { file ->
            Regex("<string name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL).findAll(file.readText())
                .forEach { map[it.groupValues[1]] = it.groupValues[2] }
        }
        return map
    }

    private fun all() = locales.associateWith { strings(it) }

    @Test fun noLabelSaysSharePdfAnyMore() {
        for ((locale, s) in all()) {
            assertNotEquals("$locale doc_share_pdf", "Share PDF", s["doc_share_pdf"])
            assertNotEquals("$locale core_share_pdf", "Share PDF", s["core_share_pdf"])
            assertEquals("$locale: the export sheet row and the saved sheet button read the same", s["doc_share_as_pdf"], s["doc_share_pdf"])
            assertEquals("$locale: the chooser title reads the same too", s["doc_share_as_pdf"], s["core_share_pdf"])
        }
    }

    @Test fun theExportSheetTitleStartsWithShare() {
        val all = all()
        assertTrue(all["values"]!!["doc_export_title"]!!.startsWith("Share "))
        val verb = mapOf("values-hi" to "शेयर", "values-te" to "షేర్", "values-kn" to "ಹಂಚಿಕೊಳ್ಳಿ", "values-ta" to "பகிர்", "values-ml" to "പങ്കിടുക")
        verb.forEach { (locale, word) ->
            assertTrue("$locale export title uses the share verb: ${all[locale]!!["doc_export_title"]}", word in all[locale]!!["doc_export_title"]!!)
        }
    }

    @Test fun toolsScreenAndInsightsTabUseTheShortWords() {
        for ((locale, s) in all()) {
            assertEquals("$locale Tools screen title matches the Tools tab", s["nav_tab_tools"], s["tools_screen_title"])
            assertEquals("$locale Insights tab is Details", s["doc_details"], s["doc_tab_insights"])
        }
        assertEquals("Tools", all()["values"]!!["tools_screen_title"])
        assertEquals("Details", all()["values"]!!["doc_tab_insights"])
    }

    @Test fun glossaryIsFilesScansMadeWithToolsOnThisPhone() {
        val en = all()["values"]!!
        assertEquals("Files", en["lib_title_files"])
        assertEquals("Scans", en["phone_files_tab_mine"])
        assertEquals("Made with tools", en["phone_files_processed"])
        assertEquals("Made with tools", en["tools_results_title"])
        assertEquals("On this phone", en["phone_files_tab_phone"])
        for ((locale, s) in all()) {
            assertEquals("$locale Files", s["nav_tab_files"], s["lib_title_files"])
            assertEquals("$locale Scans", s["home_recent_scans"], s["phone_files_tab_mine"])
            assertEquals("$locale Made with tools: one name in both places", s["phone_files_processed"], s["tools_results_title"])
        }
    }

    @Test fun theHomeBannerHasNoSmartScanLabel() {
        for ((locale, strings) in all()) {
            val hits = strings.filterValues { it.trim().equals("SMART SCAN", ignoreCase = true) }.keys
            assertTrue("$locale still has a SMART SCAN label: $hits", hits.isEmpty())
        }
        assertFalse("the eyebrow string is gone", all()["values"]!!.containsKey("lib_hero_eyebrow"))
        assertFalse("the banner no longer draws an eyebrow", File("src/main/java/com/example/scanpro/feature/library/LibraryScreenParts.kt").readText().contains("lib_hero_eyebrow"))
    }

    @Test fun editAndConvertGroupsDoNotShareAVerb() {
        for ((locale, s) in all()) {
            val convert = s["tools_section_convert"]!!.trim()
            val edit = s["tools_section_edit_sign"]!!.trim()
            val editVerb = edit.split(" ", ",").first { it.isNotBlank() }
            val convertVerb = convert.split(" ", ",").first { it.isNotBlank() }
            assertNotEquals("$locale: Edit and Convert use the same verb ($convert / $edit)", convertVerb, editVerb)
            assertFalse("$locale: the Edit group contains the Convert word ($convert / $edit)", edit.contains(convert))
        }
        val s = all()
        assertEquals("संपादित करें और साइन करें", s["values-hi"]!!["tools_section_edit_sign"])
        assertEquals("సవరించండి, సంతకం చేయండి", s["values-te"]!!["tools_section_edit_sign"])
        assertEquals("തിരുത്തുക, ഒപ്പിടുക", s["values-ml"]!!["tools_section_edit_sign"])
    }

    @Test fun retakeUsesTheCameraIconOnTheDocumentPageAndInReview() {
        val doc = File("src/main/java/com/example/scanpro/feature/document/DocumentScreen.kt").readLines().first { "R.string.doc_retake" in it }
        assertTrue("Document page Retake row: $doc", "Icons.Default.CameraAlt" in doc)
        val review = File("src/main/java/com/example/scanpro/scanner/ui/ScanReviewScreen.kt").readText()
        assertTrue("Review Retake uses the camera icon", Regex("CameraAlt[\\s\\S]{0,200}scan_review_action_retake|scan_review_action_retake[\\s\\S]{0,200}CameraAlt").containsMatchIn(review))
    }
}
