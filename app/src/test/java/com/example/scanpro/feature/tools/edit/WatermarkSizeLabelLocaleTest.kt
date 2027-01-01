package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Watermark text size line is one formatted string per language (label, colon, number and unit), not a translated
 * word joined to a hard-coded English ": N pt". The size slider reads the same text, so TalkBack hears the unit.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "ta-w360dp-h740dp-xxhdpi")
class WatermarkSizeLabelLocaleTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun pdf(): File {
        val file = File(context.cacheDir, "wm_size_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage(PDRectangle.A4)); doc.save(file) }
        return file
    }

    @Test fun sizeLineAndSliderUseTheTranslatedFormattedString() {
        // 54 pt is the default size on a fresh install.
        val expected = context.getString(R.string.tools_watermark_size_value, 54)
        assertTrue("Tamil string not picked: $expected", expected.startsWith("உரை அளவு"))
        rule.setContent { MaterialTheme { WatermarkEditor(Uri.fromFile(pdf()), onDismiss = {}, onConfirm = {}) } }
        rule.waitUntil(15_000) { runCatching { rule.onNodeWithText(expected).assertExists() }.isSuccess }
        rule.onNodeWithText(expected).assertExists()
        rule.onNodeWithContentDescription(expected).assertExists()
    }

    @Test fun everyLanguageDefinesTheSizeValueWithOneNumber() {
        val folders = File("src/main/res").listFiles { f -> f.isDirectory && f.name.matches(Regex("values(-(hi|kn|ml|ta|te))?")) }!!
        assertEquals(6, folders.size)
        folders.forEach { dir ->
            val xml = File(dir, "strings_tools.xml").readText()
            val value = Regex("<string name=\"tools_watermark_size_value\">([^<]*)</string>").find(xml)?.groupValues?.get(1)
            assertTrue("${dir.name} has no tools_watermark_size_value", value != null)
            assertEquals("${dir.name}: $value", 1, Regex("%1\\\$d").findAll(value!!).count())
            assertEquals("${dir.name}: $value", 1, Regex("%").findAll(value).count())
        }
    }
}
