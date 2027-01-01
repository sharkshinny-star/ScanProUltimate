package com.example.scanpro.feature.tools.redact

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.PdfRedactTools
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * UI-3 for E21 at 360 x 640 dp, text scale 1 and 2, English and Tamil: the full-screen review of Redact text's matches.
 * Close, the page and Undo all fit on screen; tapping a black box keeps that place (the count says so) and Undo puts
 * it back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class RedactMatchesPreviewLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    private fun check(fontScale: Float) {
        PDFBoxResourceLoader.init(ctx)
        val file = folder.newFile("names.pdf")
        PDDocument().use { doc ->
            val page = PDPage().also { doc.addPage(it) }
            PDPageContentStream(doc, page).use {
                it.beginText()
                it.setFont(PDType1Font.HELVETICA, 24f)
                it.newLineAtOffset(60f, 700f)
                it.showText("Alice paid Alice and Alice")
                it.endText()
            }
            doc.save(file)
        }
        val index = PDDocument.load(file).use { PdfRedactTools.buildIndex(it) }
        val search = PdfRedactTools.search(index, listOf("Alice"), matchCase = false)
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    val kept = remember { mutableStateListOf<Int>() }
                    val history = remember { mutableStateListOf<Int>() }
                    RedactMatchesPreview(
                        uri = Uri.fromFile(file),
                        index = index,
                        search = search,
                        startPage = 0,
                        kept = kept.toSet(),
                        canUndo = history.isNotEmpty(),
                        onToggle = { o -> if (!kept.remove(o)) kept.add(o); history.add(o) },
                        onUndo = { val o = history.removeAt(history.lastIndex); if (!kept.remove(o)) kept.add(o) },
                        onClose = {}
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(REDACT_PREVIEW_TAG).assertIsDisplayed()
        val close = rule.onNodeWithContentDescription(ctx.getString(R.string.common_close)).getUnclippedBoundsInRoot()
        val undo = rule.onNodeWithTag(REDACT_PREVIEW_UNDO_TAG).assertIsDisplayed().assertIsNotEnabled().getUnclippedBoundsInRoot()
        assertTrue("close off screen: $close", close.left >= 0.dp && close.top >= 0.dp && close.bottom <= 120.dp)
        assertTrue("undo off screen: $undo", undo.bottom <= 640.dp && undo.right <= 360.dp && undo.bottom - undo.top >= 48.dp)
        for (o in 0 until 3) {
            val box = rule.onNodeWithTag(redactBoxTag(o)).getUnclippedBoundsInRoot()
            assertTrue("box $o off the page: $box", box.left >= 0.dp && box.right <= 360.dp && box.top > close.bottom)
            assertTrue("box $o too small to tap: $box", box.right - box.left >= 24.dp && box.bottom - box.top >= 24.dp)
        }

        rule.onNodeWithTag(redactBoxTag(1)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(ctx.resources.getQuantityString(R.plurals.tools_redact_kept, 1, 1)).assertIsDisplayed()
        rule.onNodeWithTag(redactBoxTag(1)).assertExists()
        rule.onNodeWithContentDescription(ctx.getString(R.string.tools_redact_box_kept)).assertExists()
        rule.onNodeWithTag(REDACT_PREVIEW_UNDO_TAG).assertIsEnabled().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(ctx.resources.getQuantityString(R.plurals.tools_redact_kept, 1, 1)).assertDoesNotExist()
        rule.onNodeWithContentDescription(ctx.getString(R.string.tools_redact_box_kept)).assertDoesNotExist()
    }

    @Test fun `english scale 1`() = check(1f)
    @Test fun `english scale 2`() = check(2f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun `tamil scale 1`() = check(1f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun `tamil scale 2`() = check(2f)
}
