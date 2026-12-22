package com.example.scanpro.scanner

import com.example.scanpro.scanner.ui.ScanReviewScreen
import android.app.Application
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The review sliders' Reset and "Apply to all pages" actions. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ScanReviewSlidersTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val a = Uri.parse("file:///nowhere/a.jpg")
    private val b = Uri.parse("file:///nowhere/b.jpg")
    private val c = Uri.parse("file:///nowhere/c.jpg")
    private val pages = mutableStateListOf(a, b, c)
    private val quads = mutableStateMapOf<String, CropQuad>()
    private val filters = mutableStateMapOf<String, PageFilter>()
    private val adjustments = mutableStateMapOf<String, PageAdjustments>()
    private val brighter = reviewAdjustments(20, 10, 0)

    private fun show(openAdjust: Boolean = true) {
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ScanReviewScreen(
                    pages = pages, quads = quads, filters = filters,
                    adjustments = adjustments, defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {}, index = 0,
                    processing = false, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {}
                )
            }
        }
        if (openAdjust) {
            // The pages here are not real photos, so the side sliders never appear: only the editor's own controls are used.
            compose.waitForReviewPage()
            compose.onNode(androidx.compose.ui.test.hasTestTag(com.example.scanpro.scanner.ui.REVIEW_ACTION_FILTERS_TAG)).performClick()
            compose.waitForIdle()
        }
    }

    @Test
    fun `apply to all pages copies this page's sliders to every page`() {
        adjustments[a.toString()] = brighter
        show()
        compose.onNodeWithText(app.getString(R.string.scan_review_scope_all)).performClick()
        compose.runOnIdle { listOf(a, b, c).forEach { assertEquals(brighter, adjustments[it.toString()]) } }
        // The choice stays on screen (2026-12-19: it no longer comes and goes).
        compose.onNodeWithText(app.getString(R.string.scan_review_scope_all)).assertExists()
    }

    @Test
    fun `reset clears this page's sliders and leaves the others`() {
        adjustments[a.toString()] = brighter
        adjustments[b.toString()] = brighter
        show()
        compose.onNodeWithContentDescription(app.getString(R.string.common_reset)).performClick()
        compose.runOnIdle {
            assertNull(adjustments[a.toString()])
            assertEquals(brighter, adjustments[b.toString()])
        }
    }

    @Test
    fun `nothing to offer when no slider has moved on any page`() {
        show()
        // Reset keeps its place (coming and going it made the picture jump) but does nothing yet.
        compose.onNodeWithContentDescription(app.getString(R.string.common_reset)).assertIsNotEnabled()
        compose.onNodeWithText(app.getString(R.string.scan_review_apply_all)).assertDoesNotExist()
    }

    @Test
    fun `the saturation row stays out of the main review until the Filters editor is opened`() {
        show(openAdjust = false)
        compose.onNodeWithText(app.getString(R.string.doc_saturation)).assertDoesNotExist()
        compose.onNode(hasText(app.getString(R.string.doc_filters), substring = true) and hasClickAction()).performClick()
        compose.onNodeWithText(app.getString(R.string.doc_saturation)).assertExists()
    }
}
