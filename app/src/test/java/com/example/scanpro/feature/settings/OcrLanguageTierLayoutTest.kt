package com.example.scanpro.feature.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ReviewMode
import com.example.scanpro.ocr.OcrTier
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R168: the OCR language picker on Settings › Scanning shows a measured tier after each language only when one is
 * given, and the longest label still fits a phone-width menu item of normal height. Renders the real Scanning page.
 * The tiers passed here are made up for the layout check; the app itself has none until a phone run (`OcrLanguageTiers`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class OcrLanguageTierLayoutTest {
    @get:Rule val rule = createComposeRule()

    private fun render(tierOf: (OcrScript) -> OcrTier?) {
        rule.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ScanningPage(
                        defaultScanMode = "DOCUMENT", onDefaultScanModeChange = {},
                        defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                        reviewMode = ReviewMode.entries.first(), onReviewModeChange = {},
                        pdfQuality = PdfQuality.entries.first(), onPdfQualityChange = {},
                        autoTitle = true, onAutoTitleChange = {},
                        namePattern = "", onNamePatternChange = {},
                        defaultOcrScript = OcrScript.LATIN, onDefaultOcrScriptChange = {},
                        ocrTierOf = tierOf
                    )
                }
            }
        }
        rule.onNodeWithText("Text recognition script").performScrollTo().performClick()
        rule.waitForIdle()
    }

    private fun assertBounded(text: String) {
        val bounds = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
        val d = rule.density.density
        assertTrue("$text: width ${bounds.width / d}", bounds.width / d in 20f..411f)
        assertTrue("$text: height ${bounds.height / d}", bounds.height / d in 10f..60f)
    }

    @Test fun noTiersShowsPlainNames() {
        render { null }
        listOf("Latin", "Devanagari", "Chinese", "Japanese", "Korean").forEach {
            rule.onNodeWithText(it).assertExists()
            assertBounded(it)
        }
        rule.onNodeWithText("Latin · ", substring = true).assertDoesNotExist()
    }

    @Test fun measuredTiersAreShownAndFit() {
        val tiers = mapOf(OcrScript.LATIN to OcrTier.FULLY_SUPPORTED, OcrScript.DEVANAGARI to OcrTier.EXPERIMENTAL, OcrScript.KOREAN to OcrTier.UNSUPPORTED)
        render { tiers[it] }
        listOf("Latin · Fully supported", "Devanagari · Experimental", "Korean · Not supported yet", "Chinese").forEach {
            rule.onNodeWithText(it).assertExists()
            assertBounded(it)
        }
    }
}
