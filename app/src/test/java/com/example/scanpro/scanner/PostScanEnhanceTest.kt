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
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.ui.FilterPreviewMemory
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanPage
import com.example.scanpro.scanner.ui.PermissionPanel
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

    @Test fun aSliderStepKeepsPenInkAndAGoneEnhanceStaysOff() {
        val inked = off.copy(penInk = com.example.scanpro.model.PenInk.BLUE)
        val next = nextReviewAdjustments(20, 0, 0, removeShadows = false, removeFingers = false, now = inked, newPage = off)
        assertFalse(next!!.enhance)
        assertEquals(com.example.scanpro.model.PenInk.BLUE, next.penInk)
        // Back to the new-page values: the page keeps no entry.
        assertNull(nextReviewAdjustments(0, 0, 0, false, false, now = off, newPage = off))
    }

    @Test fun savedReviewAdjustmentsReadOldStringsWithEnhanceOff() {
        val key = "file:///cache/scan|odd name.jpg"
        val saved = encodeReviewAdjustments(key, PageAdjustments(brightness = 0.2f, removeShadows = true))
        val (k, v) = decodeReviewAdjustments(saved)!!
        assertEquals(key, k)
        assertFalse(v.enhance)
        assertTrue(v.removeShadows)
        assertEquals(0.2f, v.brightness, 1e-6f)
        // Strings saved with enhance on (by an older build), or before the switch existed, still load, with it off.
        val (_, onBefore) = decodeReviewAdjustments("v2|0.0|1.0|1.0|false|false|true|file:///cache/b.jpg")!!
        assertFalse(onBefore.enhance)
        val (oldKey, old) = decodeReviewAdjustments("0.0|1.0|1.0|false|true|file:///cache/a.jpg")!!
        assertEquals("file:///cache/a.jpg", oldKey)
        assertTrue(!old.enhance && old.removeFingers)
        assertNull(decodeReviewAdjustments("garbage"))
    }

    @Test fun savedPagesAndSessionsHoldingEnhanceTrueLoadWithItOff() {
        val page = com.example.scanpro.data.JsonCodec.decodeAdjustments("{\"brightness\":0.1,\"contrast\":1.0,\"saturation\":1.0,\"enhance\":true}")
        assertFalse(page.enhance)
        assertEquals(0.1f, page.brightness, 1e-6f)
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
        assertNull(FilterPreviewMemory.get(listOf("page", 0, null, PageAdjustments(brightness = 0.3f))))
        bmp.recycle()
        assertNull(FilterPreviewMemory.get(key))
    }
}
