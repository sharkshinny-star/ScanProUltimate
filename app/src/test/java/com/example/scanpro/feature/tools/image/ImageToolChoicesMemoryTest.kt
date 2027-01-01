package com.example.scanpro.feature.tools.image

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.TOOL_PREFS
import com.example.scanpro.imaging.ImageCompressConfig
import com.example.scanpro.imaging.ImageExportFormat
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
 * R205: Compress, Convert and Resize image start on what was chosen the last time they ran. Convert applies the
 * remembered format only when it differs from the picture's own, so it never starts on "already PNG".
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h900dp-xxhdpi")
class ImageToolChoicesMemoryTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() {
        context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun picture(png: Boolean, w: Int = 2000, h: Int = 1500): Uri {
        val file = File(context.cacheDir, "imgmemory_${System.nanoTime()}.${if (png) "png" else "jpg"}")
        file.outputStream().use {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                .compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, it)
        }
        return Uri.fromFile(file)
    }

    private fun waitForText(text: String) =
        rule.waitUntil(20_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun choice(text: String): SemanticsNodeInteraction = rule.onNode(hasText(text) and hasClickAction())

    private fun tap(node: SemanticsNodeInteraction) {
        runCatching { node.performScrollTo() }
        node.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    private fun click(text: String) { waitForText(text); tap(choice(text)) }

    private fun assertSelected(text: String, selected: Boolean = true) {
        waitForText(text)
        val count = rule.onAllNodes(hasText(text) and isSelected()).fetchSemanticsNodes().size
        assertEquals("'$text' selected", if (selected) 1 else 0, count)
    }

    private fun press(label: String) {
        val button = hasText(label, substring = true) and hasClickAction() and isEnabled()
        rule.waitUntil(20_000) { rule.onAllNodes(button).fetchSemanticsNodes().isNotEmpty() }
        tap(rule.onNode(button))
    }

    private fun remount(page: @Composable () -> Unit, act: () -> Unit) {
        var show by mutableStateOf(true)
        rule.setContent { MaterialTheme { if (show) page() } }
        act()
        rule.runOnUiThread { show = false }
        rule.waitForIdle()
        rule.runOnUiThread { show = true }
        rule.waitForIdle()
    }

    @Test fun compressKeepsModeQualityAndResolution() {
        val uri = picture(png = false)
        val action = context.getString(R.string.tools_compress_img_action)
        var got: ImageCompressConfig? = null
        remount({ CompressImageDialog(context, uri, onDismiss = {}, onCrop = {}, onConfirm = { got = it }) }) {
            click(context.getString(R.string.tools_compress_img_mode_quality))
            click(context.getString(R.string.img_quality_small))
            click("1280 px")
            press(action)
        }
        assertEquals(1280, got?.maxDimension)
        assertSelected(context.getString(R.string.tools_compress_img_mode_quality))
        assertSelected(context.getString(R.string.img_quality_small))
        assertSelected("1280 px")
    }

    @Test fun compressIgnoresASavedSideThatIsNotOffered() {
        val prefs = context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE)
        prefs.edit().putInt("compress_img_max_side", 1234).commit()
        val uri = picture(png = false)
        rule.setContent { MaterialTheme { CompressImageDialog(context, uri, onDismiss = {}, onCrop = {}, onConfirm = {}) } }
        assertSelected(context.getString(R.string.img_res_original, 2000))
    }

    @Test fun convertKeepsFormatAndQuality() {
        val uri = picture(png = false)
        var got: ImageExportFormat? = null
        remount({ ConvertImageDialog(listOf(uri), onDismiss = {}, onCropImage = {}, onConfirm = { f, _ -> got = f }, onConvertToPdf = {}) }) {
            click("WebP")
            press(context.getString(R.string.img_convert_action, "WebP"))
        }
        assertEquals(ImageExportFormat.WEBP, got)
        assertSelected("WebP")
    }

    @Test fun convertDoesNotStartOnAlreadyTheSameFormat() {
        val jpg = picture(png = false)
        val png = picture(png = true)
        var uris by mutableStateOf(listOf(jpg))
        var show by mutableStateOf(true)
        rule.setContent {
            MaterialTheme { if (show) ConvertImageDialog(uris, onDismiss = {}, onCropImage = {}, onConfirm = { _, _ -> }, onConvertToPdf = {}) }
        }
        // JPG source: PNG is the usual choice; run it so that PNG is remembered.
        press(context.getString(R.string.img_convert_action, "PNG"))
        rule.runOnUiThread { show = false }
        rule.waitForIdle()
        rule.runOnUiThread { uris = listOf(png); show = true }
        rule.waitForIdle()
        // A PNG source must not start on PNG with a dead button: it starts on JPG and can be converted.
        // Until the picture has loaded its source is unknown; afterwards the remembered PNG must have been dropped.
        val pngAction = context.getString(R.string.img_convert_action, "PNG")
        rule.waitUntil(20_000) { rule.onAllNodes(hasText(pngAction)).fetchSemanticsNodes().isEmpty() }
        assertSelected("PNG", selected = false)
        press(context.getString(R.string.img_convert_action, "JPG").substringBefore("JPG"))
        // Choosing PNG by hand still shows the reason.
        click("PNG")
        waitForText(context.getString(R.string.img_convert_already, "PNG"))
        assertTrue(rule.onAllNodes(hasText(context.getString(R.string.img_convert_action, "PNG"), substring = true) and isEnabled()).fetchSemanticsNodes().isEmpty())
    }

    @Test fun resizeKeepsPercentModeAndLink() {
        val uri = picture(png = false, w = 800, h = 600)
        remount({ ResizeImageDialog(context, uri, onDismiss = {}, onCrop = {}, onConfirm = {}) }) {
            click("75%")
            press(context.getString(R.string.tools_resize_img_action))
            click(context.getString(R.string.tools_resize_img_mode_dimensions))
            tap(rule.onNode(hasContentDescription(context.getString(R.string.tools_resize_img_lock_aspect))))
            press(context.getString(R.string.tools_resize_img_action))
        }
        assertSelected(context.getString(R.string.tools_resize_img_mode_dimensions))
        waitForText(context.getString(R.string.img_resize_unlinked_hint))
        click(context.getString(R.string.tools_resize_img_mode_percent))
        assertSelected("75%")
    }
}
