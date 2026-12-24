package com.example.scanpro.a11y

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R236 (c): a hint that sends the reader to another tool calls it by the name that tool shows in the same language, not
 * by its English name, which appears nowhere on a Hindi, Kannada, Malayalam, Tamil or Telugu screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ToolNamesInHintsLocalesTest {
    /** Each hint with the tools it names. */
    private val hints = mapOf(
        R.string.tools_edit_hidden_text to listOf(R.string.tools_card_redact_box, R.string.edit_mode_short_add_text),
        R.string.edit_redact_no_text to listOf(R.string.tools_card_ocr, R.string.tools_card_redact_box),
        R.string.edit_flatten_what_happens to listOf(R.string.tools_tile_redact),
        R.string.edit_crop_not_redaction to listOf(R.string.tools_tile_redact),
        R.string.ep2_cover_inside_drawing to listOf(R.string.tools_tile_redact),
        R.string.ep2_fix_shared_drawing to listOf(R.string.tools_tile_redact),
        R.string.ep2_fix_shared_drawing_elsewhere to listOf(R.string.tools_tile_redact),
        R.string.ep2_fix_shared_drawing_notice to listOf(R.string.tools_tile_redact),
    )
    private val english = listOf("Redact", "Add text", "Make searchable")

    @Test fun hintsNameToolsInTheReadersLanguage() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val faults = ArrayList<String>()
        for (language in listOf("hi", "kn", "ml", "ta", "te")) {
            val config = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
            val context = app.createConfigurationContext(config)
            hints.forEach { (hint, tools) ->
                val name = context.resources.getResourceEntryName(hint)
                val text = context.getString(hint)
                tools.map { context.getString(it) }.filter { "“$it”" !in text }.forEach { faults += "$language $name lacks “$it”" }
                english.filter { it in text }.forEach { faults += "$language $name says \"$it\" in English" }
            }
        }
        assertEquals("hints that name a tool in the wrong words", emptyList<String>(), faults)
    }
}
