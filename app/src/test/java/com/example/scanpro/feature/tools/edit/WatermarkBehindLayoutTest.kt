package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.imaging.WatermarkConfig
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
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
 * mark-1: "In front" (as before) or "Behind the text" in the Watermark editor, inside a 360 dp phone at normal and
 * 200 % text. On a scan, a line says the mark would not be seen behind it; on a page of text there is no such line.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
open class WatermarkBehindLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun pdf(scan: Boolean): File = File(context.cacheDir, "wm_behind_${System.nanoTime()}.pdf").also { file ->
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4); doc.addPage(page)
            if (scan) PDPageContentStream(doc, page).use { cs ->
                val bitmap = Bitmap.createBitmap(60, 85, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY); setHasAlpha(false) }
                cs.drawImage(JPEGFactory.createFromImage(doc, bitmap, 0.9f), 0f, 0f, page.mediaBox.width, page.mediaBox.height)
            }
            doc.save(file)
        }
    }

    private fun assertBounded(tag: String) {
        val box = rule.onNodeWithTag(tag).performScrollTo().getBoundsInRoot()
        assertTrue("$tag left ${box.left}", box.left >= 0.dp)
        assertTrue("$tag right ${box.right}", box.right <= 361.dp)
        assertTrue("$tag height ${box.bottom - box.top}", box.bottom - box.top in 12.dp..247.dp)
    }

    private fun check(scan: Boolean, fontScale: Float) {
        var sent: WatermarkConfig? = null
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = fontScale)) {
                MaterialTheme { WatermarkEditor(Uri.fromFile(pdfFile(scan)), onDismiss = {}, onConfirm = { sent = it }, onSwitchMode = {}) }
            }
        }
        rule.waitUntil(15_000) { runCatching { rule.onNodeWithTag("wm_layer").assertExists() }.isSuccess }
        assertBounded("wm_layer")
        rule.onNodeWithTag("wm_layer_hidden").assertDoesNotExist()
        val save = context.getString(R.string.tools_watermark_action)
        rule.onNodeWithText(save).performClick()
        assertEquals(false, sent?.behind)

        rule.onNodeWithText(context.getString(R.string.wm_layer_behind)).performScrollTo().performClick()
        if (scan) {
            rule.waitUntil(15_000) { runCatching { rule.onNodeWithTag("wm_layer_hidden").assertExists() }.isSuccess }
            assertBounded("wm_layer_hidden")
        } else {
            rule.waitForIdle(); Thread.sleep(700); rule.waitForIdle()
            rule.onNodeWithTag("wm_layer_hidden").assertDoesNotExist()
        }
        assertBounded("wm_layer")
        rule.onNodeWithText(save).performClick()
        assertEquals(true, sent?.behind)
    }

    private var made: File? = null
    private fun pdfFile(scan: Boolean): File = made ?: pdf(scan).also { made = it }

    @Test fun textPageFont1() = check(scan = false, fontScale = 1f)
    @Test fun textPageFont2() = check(scan = false, fontScale = 2f)
    @Test fun scanFont1() = check(scan = true, fontScale = 1f)
    @Test fun scanFont2() = check(scan = true, fontScale = 2f)
}

/** [WatermarkBehindLayoutTest] in Tamil. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "ta-w360dp-h740dp-xxhdpi")
class WatermarkBehindLayoutTamilTest : WatermarkBehindLayoutTest()
