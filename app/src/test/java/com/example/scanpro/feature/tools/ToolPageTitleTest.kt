package com.example.scanpro.feature.tools

import android.app.Application
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F892: a tool's name stands on one line where a slightly smaller letter allows it, and is never cut. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class ToolPageTitleTest {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private var title by mutableStateOf("")

    /** The room a 360 dp phone leaves between the way out and one button. */
    private fun start() = rule.setContent {
        ScanProTheme(themeMode = ThemeMode.LIGHT) { Box(Modifier.width(248.dp)) { ToolPageTitle(title) } }
    }

    private fun layoutOf(text: String): TextLayoutResult {
        title = text
        rule.waitForIdle()
        val out = mutableListOf<TextLayoutResult>()
        rule.onNode(isHeading()).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.first()
    }

    /** True when words are left out or run over the edge. */
    private fun cut(laid: TextLayoutResult) = laid.multiParagraph.didExceedMaxLines ||
        (0 until laid.lineCount).any { laid.isLineEllipsized(it) || laid.getLineRight(it) > laid.layoutInput.constraints.maxWidth + 0.5f }

    @Test fun aNameThatJustMissesIsMadeALittleSmaller() {
        start()
        val short = layoutOf("Page numbers")
        val full = short.layoutInput.style.fontSize.value
        assertEquals(1, short.lineCount)
        val stamp = layoutOf(app.getString(R.string.tools_card_stamp_watermark))
        assertEquals("one line", 1, stamp.lineCount)
        assertFalse("nothing left out", cut(stamp))
        assertTrue("at ${stamp.layoutInput.style.fontSize}", stamp.layoutInput.style.fontSize.value >= full * 0.8f)
        // Far too long for that: full size, on as many lines as it takes.
        val long = layoutOf("Add a stamp or a watermark to every page of the PDF")
        assertEquals(full, long.layoutInput.style.fontSize.value, 0.01f)
        assertTrue(long.lineCount > 1)
    }

    @Test fun noToolsNameIsCutInAnyLanguage() {
        start()
        for (language in listOf("en", "hi", "kn", "ml", "ta", "te")) {
            val there = app.createConfigurationContext(Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) })
            for (name in listOf(R.string.tools_card_stamp_watermark, R.string.tools_card_page_numbers, R.string.tools_card_header_footer, R.string.tools_card_enhance_img)) {
                val laid = layoutOf(there.getString(name))
                assertFalse("$language: ${there.getString(name)}", cut(laid))
            }
        }
    }
}
