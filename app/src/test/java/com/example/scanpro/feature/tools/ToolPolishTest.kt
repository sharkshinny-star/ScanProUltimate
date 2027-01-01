package com.example.scanpro.feature.tools

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.edit.HeaderFooterDialog
import com.example.scanpro.feature.tools.edit.WatermarkEditor
import com.example.scanpro.imaging.PageNumbersConfig
import com.example.scanpro.imaging.PdfHeaderFooterTools
import com.example.scanpro.feature.tools.pages.rememberPageNumberStyle
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Tools polish pass: result names in one style, the last options of Watermark, Header/footer, Page numbers and
 * Merge coming back, Back asking before Header/footer throws edits away, and the QR and Translate tiles.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ToolPolishTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun pdf(): Uri {
        val file = File(context.cacheDir, "polish_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage(PDRectangle.A4)); doc.save(file) }
        return Uri.fromFile(file)
    }

    @Test fun resultNamesAreOneStyle() {
        ToolOutputNames.all().forEach { name ->
            assertFalse("$name has an underscore", '_' in name)
            assertEquals("$name is lower case", name.lowercase(), name)
        }
        assertEquals("resized 800x600", ToolOutputNames.resized(800, 600))
    }

    @Test fun qrAndTranslateAreToolsTilesAndSearchable() {
        val tiles = TOOL_SECTIONS.filter { it.id != IMAGE_SECTION_ID }.flatMap { it.tiles }.map { it.id }
        assertTrue(QR_GENERATOR_ID in tiles && TRANSLATE_ID in tiles)
        assertTrue(TRANSLATE_ID in PDF_TOOLS.map { it.id })
        // The QR generator takes no PDF, so a recent PDF's "Use with a tool" menu never lists it.
        assertFalse(QR_GENERATOR_ID in PDF_TOOLS.map { it.id })
        assertTrue(QR_GENERATOR_ID in TOOL_DESCRIPTIONS && TRANSLATE_ID in TOOL_DESCRIPTIONS)
        val found = { q: String -> searchTools(q, context.resources).map { it.tool.id } }
        assertTrue(QR_GENERATOR_ID in found("qr"))
        assertTrue(TRANSLATE_ID in found("translate"))
    }

    @Test fun savedOptionsComeBackAndBadValuesFallBack() {
        saveToolFloat(context, PREF_WM_SIZE, 72f)
        assertEquals(72f, readToolFloat(context, PREF_WM_SIZE, 54f))
        com.example.scanpro.data.prefs.ToolUiPrefs(context).putString(PREF_WM_SIZE, "NaN")
        assertEquals(54f, readToolFloat(context, PREF_WM_SIZE, 54f))
        saveToolBool(context, PREF_MERGE_INTERLEAVE, true)
        assertTrue(readToolBool(context, PREF_MERGE_INTERLEAVE, false))
        rememberPageNumberStyle(context, PageNumbersConfig(skipFirstPage = true, fontSizePt = 14f, bold = true))
        assertTrue(readToolBool(context, PREF_PN_SKIP_COVER, false))
        assertEquals(14f, readToolFloat(context, PREF_PN_SIZE, 11f))
        assertTrue(readToolBool(context, PREF_PN_BOLD, false))
    }

    private fun clickWhenEnabled(label: String) {
        rule.waitUntil(15_000) { runCatching { rule.onNode(hasText(label) and hasClickAction() and isEnabled()).assertExists() }.isSuccess }
        rule.onNode(hasText(label) and hasClickAction() and isEnabled()).performClick()
        rule.waitForIdle()
    }

    @Test fun watermarkStartsOnTheLastTextAndClosesUntouchedWithoutAsking() {
        val uri = pdf()
        var closed = 0
        var confirmed: String? = null
        var screen by androidx.compose.runtime.mutableIntStateOf(0)
        rule.setContent {
            MaterialTheme {
                androidx.compose.runtime.key(screen) {
                    WatermarkEditor(uri, onDismiss = { closed++ }, onConfirm = { confirmed = it.text })
                }
            }
        }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and hasText("CONFIDENTIAL")).performTextReplacement("DRAFT")
        clickWhenEnabled(context.getString(R.string.tools_watermark_action))
        assertEquals("DRAFT", confirmed)
        screen++
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and hasText("DRAFT")).assertExists()
        rule.onNodeWithContentDescription("Close").performClick()
        rule.waitForIdle()
        assertEquals(1, closed)
    }

    @Test fun headerFooterRemembersItsLastRunAndAsksBeforeDiscarding() {
        val uri = pdf()
        var closed = 0
        var confirmed: String? = null
        var screen by androidx.compose.runtime.mutableIntStateOf(0)
        rule.setContent {
            MaterialTheme {
                androidx.compose.runtime.key(screen) {
                    HeaderFooterDialog(uri, onDismiss = { closed++ }, onConfirm = { confirmed = it.headerText })
                }
            }
        }
        rule.waitForIdle()
        // Untouched: Close just closes.
        rule.onNodeWithContentDescription("Close").performClick()
        rule.waitForIdle()
        assertEquals(1, closed)
        // Typed: Close asks; Keep editing stays.
        rule.onNode(hasSetTextAction() and hasText(context.getString(R.string.tools_hf_header_label))).performTextReplacement("Invoice")
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Close").performClick()
        rule.waitUntil(10_000) { runCatching { rule.onNodeWithText("Save your changes?").assertExists() }.isSuccess }
        assertEquals(1, closed)
        rule.onNodeWithText("Keep editing").performClick()
        rule.waitForIdle()
        // Run it: the header is kept, and a fresh page starts on it and does not ask when closed untouched.
        clickWhenEnabled(context.getString(R.string.tools_hf_action))
        assertEquals("Invoice", confirmed)
        screen++
        rule.waitForIdle()
        rule.onNode(hasText("Invoice") and hasSetTextAction()).assertExists()
        rule.onNodeWithContentDescription("Close").performClick()
        rule.waitForIdle()
        assertEquals(2, closed)
    }

    private val headerField get() = hasSetTextAction() and hasText(context.getString(R.string.tools_hf_header_label))

    /** Types [text] as the header, then lets the 300 ms pause pass and the plan's background read finish. */
    private fun typeHeaderAndPause(field: androidx.compose.ui.test.SemanticsMatcher, text: String, reads: Int) {
        rule.onNode(field).performTextReplacement(text)
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitUntil(10_000) { PdfHeaderFooterTools.planRoomReads.get() >= reads }
        // The read runs on a background thread: give its answer (or its exception) time to come back to the screen.
        repeat(10) { Thread.sleep(30); rule.waitForIdle() }
    }

    @Test fun headerFooterStaysOpenWhenThePdfIsDamaged() {
        val file = File(context.cacheDir, "damaged_${System.nanoTime()}.pdf").apply { writeBytes(kotlin.random.Random(7).nextBytes(4096)) }
        val before = PdfHeaderFooterTools.planRoomReads.get()
        rule.setContent { MaterialTheme { HeaderFooterDialog(Uri.fromFile(file), onDismiss = {}, onConfirm = {}) } }
        rule.waitForIdle()
        typeHeaderAndPause(headerField, "A", before + 1)
        rule.onNode(hasSetTextAction() and hasText("A")).assertExists()
    }

    @Test fun headerFooterReadsThePdfOnceWhileTheHeaderIsTyped() {
        val uri = pdf()
        val before = PdfHeaderFooterTools.planRoomReads.get()
        rule.setContent { MaterialTheme { HeaderFooterDialog(uri, onDismiss = {}, onConfirm = {}) } }
        rule.waitForIdle()
        typeHeaderAndPause(headerField, "A", before + 1)
        typeHeaderAndPause(hasSetTextAction() and hasText("A"), "AB", before + 1)
        typeHeaderAndPause(hasSetTextAction() and hasText("AB"), "ABC", before + 1)
        assertEquals(1, PdfHeaderFooterTools.planRoomReads.get() - before)
    }
}
