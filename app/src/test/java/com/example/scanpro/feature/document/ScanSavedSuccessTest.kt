package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * U4 (F391): "Scan saved" gives one success haptic, a tick that pops in (still with animations off), and Share as PDF
 * as the full-width first action with Copy text, Save to device and Add pages beside each other under it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ScanSavedSuccessTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    private val document = ScanDocument(
        id = "d1", title = "Electricity bill", createdAt = 0L, updatedAt = 0L, pdfPath = "",
        pages = listOf(ScanPage("p1", "d1", 0, "", "", ocrText = "Total due 1,240.00")), sizeBytes = 240_000L
    )

    private val haptics = mutableListOf<HapticFeedbackType>()
    private val recorder = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { haptics += hapticFeedbackType }
    }
    private var shared = 0
    private var saved = 0

    private fun show(dark: Boolean = false, recompose: (() -> Int)? = null) = compose.setContent {
        recompose?.invoke()
        CompositionLocalProvider(LocalHapticFeedback provides recorder) {
            ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                ScanSavedSheet(
                    document = document, busy = false, onRename = {},
                    onSharePdf = { shared++ }, onShareJpg = {}, onSaveToDevice = { saved++ }, onSaveToDrive = {}, onPrint = {},
                    onDismiss = {}, onCopy = {}, onAddPages = {}, onScanAnother = {}
                )
            }
        }
    }

    private fun bounds(id: Int): Rect = compose.onNodeWithText(app.getString(id)).getBoundsInRoot().let {
        Rect(it.left.value, it.top.value, it.right.value, it.bottom.value)
    }

    @Test
    fun oneSuccessHapticEvenWhenTheSheetRecomposes() {
        var tick by mutableIntStateOf(0)
        show(recompose = { tick })
        compose.waitForIdle()
        tick++
        compose.waitForIdle()
        assertEquals(listOf(HapticFeedbackType.Confirm), haptics)
    }

    @Test
    fun shareAsPdfIsTheFullWidthFirstAction() {
        show()
        val share = bounds(R.string.doc_share_as_pdf)
        val copy = bounds(R.string.doc_saved_copy_text)
        val save = bounds(R.string.doc_save_to_device)
        val add = bounds(R.string.doc_saved_add_pages)
        assertTrue("Share above the others: $share / $copy", share.bottom <= copy.top)
        assertTrue("Copy, Save, Add in one row", copy.top == save.top && save.top == add.top)
        assertTrue("Share at least as wide as the three below", share.width >= (add.right - copy.left) - 1f)
        assertTrue("Share is a full-size target", share.height >= 56f)
        // Save to device is one tap now, not repeated under More.
        compose.onNodeWithText(app.getString(R.string.doc_more_options)).performClick()
        compose.onAllNodesWithText(app.getString(R.string.doc_save_to_device)).let { assertEquals(1, it.fetchSemanticsNodes().size) }
        compose.onNodeWithText(app.getString(R.string.doc_share_as_pdf)).performClick()
        assertEquals(1, shared)
    }

    // Robolectric's font scale: an overridden LocalDensity does not reach the sheet's dialog window.
    @Test
    @Config(fontScale = 2.0f)
    fun fitsAt360dpWithDoubleTextInDark() {
        show(dark = true)
        compose.waitForIdle()
        val share = bounds(R.string.doc_share_as_pdf)
        assertTrue("Share inside the screen: $share", share.left >= 0f && share.right <= 360f)
        // Stacked at this size: each action a full-width row, one under the other, none cut off.
        var above = share.bottom
        for (id in listOf(R.string.doc_saved_copy_text, R.string.doc_save_to_device, R.string.doc_saved_add_pages)) {
            val b = bounds(id)
            assertTrue("${app.getString(id)} inside the screen, below the last: $b", b.left >= 0f && b.right <= 360f && b.top >= above)
            above = b.bottom
        }
        val done = bounds(R.string.common_done)
        assertTrue("Done on one line: $done", done.height < 2 * 14f * 2f)
        val bitmap = compose.onAllNodes(isDialog()).onFirst().captureToImage().asAndroidBitmap()
        File("build/screenshots").apply { mkdirs() }.resolve("scan_saved_u4_dark_2x.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun theTickIsStillWithAnimationsOff() {
        assertEquals(1f, tickStartScale(motion = false), 0f)
        assertTrue(tickStartScale(motion = true) < 1f)
        // And the sheet still shows it with animations off.
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        show()
        compose.onNodeWithTag(SCAN_SAVED_TICK_TAG, useUnmergedTree = true).assertExists()
    }
}
