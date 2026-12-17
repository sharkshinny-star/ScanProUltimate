package com.example.scanpro.scanner

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.ui.FilterPreviewMemory
import com.example.scanpro.feature.document.AdjustmentsDialog
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanPage
import com.example.scanpro.scanner.ui.PermissionPanel
import com.example.scanpro.scanner.ui.ReviewEnhanceRow
import com.example.scanpro.scanner.ui.ScanReviewScreen
import com.example.scanpro.scanner.ui.decodeReviewAdjustments
import com.example.scanpro.scanner.ui.encodeReviewAdjustments
import com.example.scanpro.scanner.ui.nextReviewAdjustments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** T52: the per-page Enhance switch across Filters and Adjust panels, the preview memory, and the compatibility scanner's button. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class PostScanEnhanceTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private val off = PageAdjustments(enhance = false)

    @Test fun aSliderStepKeepsTheEnhanceSwitch() {
        // Settings say new pages are not enhanced; moving brightness must not turn enhance back on.
        val next = nextReviewAdjustments(20, 0, 0, removeShadows = false, removeFingers = false, enhance = false, newPage = off)
        assertFalse(next!!.enhance)
        // Back to the new-page values: the page keeps no entry.
        assertNull(nextReviewAdjustments(0, 0, 0, false, false, enhance = false, newPage = off))
        // Switching enhance on with untouched sliders is a change from the new-page values.
        assertTrue(nextReviewAdjustments(0, 0, 0, false, false, enhance = true, newPage = off)!!.enhance)
    }

    @Test fun savedReviewAdjustmentsKeepEnhanceAndReadOldStrings() {
        val key = "file:///cache/scan|odd name.jpg"
        val saved = encodeReviewAdjustments(key, PageAdjustments(brightness = 0.2f, removeShadows = true, enhance = false))
        val (k, v) = decodeReviewAdjustments(saved)!!
        assertEquals(key, k)
        assertFalse(v.enhance)
        assertTrue(v.removeShadows)
        assertEquals(0.2f, v.brightness, 1e-6f)
        // A string saved before the switch existed reads as enhanced, as those pages were.
        val (oldKey, old) = decodeReviewAdjustments("0.0|1.0|1.0|false|true|file:///cache/a.jpg")!!
        assertEquals("file:///cache/a.jpg", oldKey)
        assertTrue(old.enhance && old.removeFingers)
        assertNull(decodeReviewAdjustments("garbage"))
    }

    @Test fun theEnhanceRowIsOneBoundedRowAndToggles() {
        var value = true
        var original by androidx.compose.runtime.mutableStateOf(false)
        rule.setContent {
            MaterialTheme { ReviewEnhanceRow(enhance = value, original = original, enabled = true, onChange = { value = it }) }
        }
        val node = rule.onNodeWithTag("review_enhance")
        node.assertIsOn()
        val h = node.fetchSemanticsNode().boundsInRoot.height / rule.density.density
        assertEquals(48f, h, 0.5f)
        node.performClick()
        assertFalse(value)
        // On Original the row says the photo is shown as taken, and stays one row high.
        original = true
        rule.waitForIdle()
        rule.onNodeWithText("Original always shows the photo as taken.").assertExists()
        assertEquals(48f, rule.onNodeWithTag("review_enhance").fetchSemanticsNode().boundsInRoot.height / rule.density.density, 0.5f)
    }

    @Test fun theCleanUpDialogKeepsAndTogglesThePagesEnhanceSwitch() {
        var applied: PageAdjustments? = null
        val page = ScanPage("p1", "d1", 0, "", "", filter = PageFilter.AUTO, adjustments = PageAdjustments(enhance = false))
        rule.setContent { MaterialTheme { AdjustmentsDialog(page = page, onDismiss = {}, onConfirm = { a, _ -> applied = a }) } }
        rule.onNodeWithTag("adjustments_enhance").performClick()
        rule.onNodeWithText("Apply").performClick()
        assertTrue(applied!!.enhance)
    }

    @Test fun permissionPanelHidesTheCompatibilityScannerWithoutPlayServices() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        var fallback by androidx.compose.runtime.mutableStateOf<(() -> Unit)?>(null)
        rule.setContent { MaterialTheme { PermissionPanel(askable = true, onRequest = {}, onFallback = fallback, onClose = {}) } }
        rule.onNodeWithText(app.getString(R.string.scan_permission_allow)).assertExists()
        rule.onNodeWithText(app.getString(R.string.common_cancel)).assertExists()
        rule.onNodeWithText(app.getString(R.string.scan_permission_use_compat)).assertDoesNotExist()
        fallback = {}
        rule.waitForIdle()
        rule.onNodeWithText(app.getString(R.string.scan_permission_use_compat)).assertExists()
    }

    @Test fun previewMemoryReturnsKeptPreviewsAndDropsRecycledOnes() {
        FilterPreviewMemory.clear()
        val bmp = Bitmap.createBitmap(60, 80, Bitmap.Config.ARGB_8888)
        val previews = mapOf(PageFilter.ORIGINAL to bmp)
        val key = listOf("page", 0, null, off)
        FilterPreviewMemory.put(key, previews)
        assertSame(previews, FilterPreviewMemory.get(listOf("page", 0, null, off)))
        assertNull(FilterPreviewMemory.get(listOf("page", 0, null, PageAdjustments.DEFAULT)))
        bmp.recycle()
        assertNull(FilterPreviewMemory.get(key))
    }

    /** Layout rule: the switch inside the real review screen, on both Filters and Adjust panels, at phone size. */
    @Test fun theReviewScreenShowsThePagesEnhanceSwitchInFiltersAndAdjustPanelsAndSavesIt() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val file = folder.newFile("page.jpg")
        Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.LTGRAY) }
            .let { b -> file.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        val page = Uri.fromFile(file)
        val adjustments = mutableStateMapOf<String, PageAdjustments>()
        rule.setContent {
            MaterialTheme {
                ScanReviewScreen(
                    pages = remember { mutableStateListOf(page) },
                    quads = remember { mutableStateMapOf(page.toString() to CropQuad.DEFAULT) },
                    filters = remember { mutableStateMapOf<String, PageFilter>() },
                    adjustments = adjustments,
                    newPageAdjustments = off,
                    defaultFilter = PageFilter.AUTO, onDefaultFilterChange = {},
                    index = 0, processing = false, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {}
                )
            }
        }
        rule.waitUntil(10_000) { runCatching { rule.onNodeWithTag("review_enhance").fetchSemanticsNode() }.isSuccess }
        val row = rule.onNodeWithTag("review_enhance")
        // Settings say new pages are not enhanced, so the page starts with the switch off and no entry of its own.
        row.assertIsOff()
        val b = row.fetchSemanticsNode().boundsInRoot
        val d = rule.density.density
        // A switch chip as tall as the filter tiles beside it (72 dp), no longer a 48 dp row of its own.
        assertEquals(72f, b.height / d, 0.5f)
        assertTrue("row within 360 dp: $b", b.left >= 0f && b.right / d <= 360.5f && b.bottom / d <= 740.5f)
        row.performClick()
        rule.waitForIdle()
        assertTrue(adjustments[page.toString()]!!.enhance)
        rule.onNodeWithTag("review_enhance").assertIsOn()

        // Switch to Adjust panel and toggle Enhance back off from its chip too (matches newPage -> entry removed).
        rule.onNodeWithText(app.getString(R.string.scan_review_adjust)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(app.getString(R.string.scan_review_enhance)).performClick()
        rule.waitForIdle()
        assertFalse((adjustments[page.toString()] ?: off).enhance)
        assertNull(adjustments[page.toString()])
    }
}
