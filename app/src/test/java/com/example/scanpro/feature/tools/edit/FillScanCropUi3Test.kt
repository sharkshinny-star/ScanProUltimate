package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.image.ImageCropEditor
import com.example.scanpro.imaging.PdfFillScanToolsTest
import com.example.scanpro.imaging.SyntheticPages
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** UI-3: Fill scan and the crop editor at 360x640, font scale 1 and 2, English and Tamil: bounded sizes, nothing off screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class FillScanCropUi3Test {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private var vm: FillScanViewModel? = null

    @After fun tearDown() { vm?.close() }

    private fun boundsDp(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.let {
        val d = rule.density.density
        Rect(it.left / d, it.top / d, it.right / d, it.bottom / d)
    }

    private fun fill(fontScale: Float, lang: String) {
        if (lang != "en") RuntimeEnvironment.setQualifiers("+$lang")
        PDFBoxResourceLoader.init(context)
        val file = File(context.cacheDir, "ui3_fill_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage(PDRectangle.A4)); doc.save(file) }
        val model = FillScanViewModel(context, SavedStateHandle()).also { vm = it }
        model.open(Uri.fromFile(file))
        val blank = AnnotatePageImages { _, _ -> SyntheticPages.Page(PdfFillScanToolsTest.W, PdfFillScanToolsTest.H).bitmap() }
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                MaterialTheme { FillScanEditor(model, onDismiss = {}, onConfirm = { _, _ -> }, images = blank) }
            }
        }
        rule.waitUntil(60_000) { model.state.value.pageSizes.isNotEmpty() && model.state.value.fields[0] != null }
        rule.waitForIdle()
        for (tag in listOf("fill_scan_mode_text", "fill_scan_mode_tick", "fill_scan_stamp_cross")) {
            val b = boundsDp(tag)
            assertEquals("$tag $b", 72f, b.height, 0.5f)
            assertTrue("$tag $b", b.width <= 92.5f)
        }
        assertEquals(92f, boundsDp("fill_scan_mode_text").width, 0.5f)
        val row = boundsDp("fill_scan_mode")
        assertTrue("row $row", row.width <= 360f && Math.abs(row.height - 80f) < 0.5f)
        val save = boundsDp("fill_scan_save")
        assertTrue("save $save on screen", save.bottom <= 640f && save.top >= row.bottom - 0.5f)
        val page = boundsDp("fill_scan_page")
        assertTrue("page $page visible", page.height >= 150f && page.bottom <= row.top + 0.5f)
        for (tag in listOf(com.example.scanpro.core.ui.REDO_ACTION_TAG)) {
            val b = boundsDp(tag)
            assertTrue("$tag $b", b.right <= 360f && b.left >= 0f && b.height <= 64f)
        }
    }

    private fun crop(fontScale: Float, lang: String) {
        if (lang != "en") RuntimeEnvironment.setQualifiers("+$lang")
        val file = File(context.cacheDir, "ui3_crop_${System.nanoTime()}.png")
        file.outputStream().use { Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                MaterialTheme { ImageCropEditor(file.absolutePath, onDismiss = {}, onConfirm = {}) }
            }
        }
        rule.waitForIdle()
        for (tag in listOf("crop_undo", "crop_redo")) {
            val b = boundsDp(tag)
            assertEquals("$tag $b", 48f, b.height, 0.5f)
            assertEquals("$tag $b", 48f, b.width, 0.5f)
            assertTrue("$tag $b on screen", b.right <= 360f && b.left >= 0f)
        }
    }

    @Test fun fillEnglishScale1() = fill(1f, "en")
    @Test fun fillEnglishScale2() = fill(2f, "en")
    @Test fun fillTamilScale1() = fill(1f, "ta")
    @Test fun fillTamilScale2() = fill(2f, "ta")
    @Test fun cropEnglishScale1() = crop(1f, "en")
    @Test fun cropEnglishScale2() = crop(2f, "en")
    @Test fun cropTamilScale1() = crop(1f, "ta")
    @Test fun cropTamilScale2() = crop(2f, "ta")
}
