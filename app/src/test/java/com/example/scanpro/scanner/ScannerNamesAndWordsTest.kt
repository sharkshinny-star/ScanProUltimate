package com.example.scanpro.scanner

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T54-01 and T54-04: the scanner messages use exactly the Settings names, and a word count is never "1 words". */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ScannerNamesAndWordsTest {
    private val res = File("src/main/res")
    private val locales = listOf("values", "values-hi", "values-kn", "values-ml", "values-ta", "values-te")
    private val messageKeys = listOf(
        "main_compat_scanner_no_pages", "main_compat_scanner_unavailable", "main_compat_scanner_no_play_services",
        "main_compat_scanner_downloading", "main_compat_scanner_download_failed", "main_compat_scanner_download_pending",
        "main_compat_scanner_progress_label", "scan_compat_scanner", "scan_permission_use_compat", "scan_error_camera_open",
        "scan_error_detector_unavailable", "scan_error_camera_stopped"
    )
    /** The old names the messages must not use, in English and in each language. */
    private val forbidden = listOf(
        "ompatibility", "built-in", "कम्पैटिबिलिटी", "इन-बिल्ट", "ಹೊಂದಾಣಿಕೆ", "ಅಂತರ್ನಿರ್ಮಿತ", "കോംപാറ്റിബിലിറ്റി", "ബിൽറ്റ്-ഇൻ",
        "இணக்க", "உள்ளமைந்த", "కంపాటిబిలిటీ", "అంతర్నిర్మిత"
    )

    private fun strings(dir: String): Map<String, String> {
        val text = File(res, "$dir/strings_scanner.xml").readText()
        return Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL).findAll(text)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test fun everyLanguageNamesTheScannersExactlyAsSettingsDoes() {
        for (dir in locales) {
            val all = strings(dir)
            val mlKit = all.getValue("settings_scanner_engine_mlkit")
            val native = all.getValue("settings_scanner_engine_native")
            for (key in messageKeys) {
                val text = all.getValue(key)
                assertTrue("$dir/$key must name \"$mlKit\" (or \"$native\"): $text", mlKit in text || native in text)
                forbidden.forEach { assertFalse("$dir/$key still says \"$it\": $text", it in text) }
            }
            // The messages that point to the other choice name it exactly.
            for (key in listOf("main_compat_scanner_unavailable", "main_compat_scanner_no_play_services", "main_compat_scanner_download_failed")) {
                assertTrue("$dir/$key must name \"$native\": ${all.getValue(key)}", native in all.getValue(key))
            }
            assertTrue("$dir/scan_native_used_no_play must name \"$native\"", native in all.getValue("scan_native_used_no_play"))
        }
    }

    @Test fun aSingleWordIsNeverCalledWords() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertEquals("1 word", app.resources.getQuantityString(R.plurals.tools_pdf2text_words, 1, 1))
        assertEquals("2 words", app.resources.getQuantityString(R.plurals.tools_pdf2text_words, 2, 2))
        val words = app.resources.getQuantityString(R.plurals.tools_pdf2text_words, 1, 1)
        assertEquals("Extracted 1 word across 1 page (3 KB)", app.resources.getQuantityString(R.plurals.tools_pdf2text_success, 1, words, 1, "3 KB"))
        val many = app.resources.getQuantityString(R.plurals.tools_pdf2text_words, 1200, 1200)
        assertEquals("Extracted 1200 words across 4 pages (9 KB)", app.resources.getQuantityString(R.plurals.tools_pdf2text_success, 4, many, 4, "9 KB"))
    }
}
