package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The text-mode colour swatches of the Watermark editor are a radio group: each has a 48 dp touch target round its
 * 36 dp circle, and TalkBack reads which colour is chosen (selected state), not only a 3 dp border.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class WatermarkSwatchA11yTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun pdf(): File {
        val file = File(context.cacheDir, "wm_swatch_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage(PDRectangle.A4)); doc.save(file) }
        return file
    }

    @Test fun swatchesAre48dpTargetsAndReportTheChosenColour() {
        rule.setContent { MaterialTheme { WatermarkEditor(Uri.fromFile(pdf()), onDismiss = {}, onConfirm = {}) } }
        val names = listOf("Red", "Grey", "Blue", "Black")
        rule.waitUntil(15_000) { runCatching { rule.onNodeWithContentDescription("Grey").assertExists() }.isSuccess }

        names.forEach { name ->
            val node = rule.onNodeWithContentDescription(name).performScrollTo().fetchSemanticsNode()
            val touch = node.touchBoundsInRoot
            val minPx = with(node.layoutInfo.density) { 48.dp.toPx() } - 0.5f
            assertTrue("$name touch area ${touch.width} x ${touch.height} px is under 48 dp", touch.width >= minPx && touch.height >= minPx)
        }
        // Grey is the default colour on a fresh install.
        names.forEach { name ->
            val node = rule.onNodeWithContentDescription(name)
            if (name == "Grey") node.assertIsSelected() else node.assertIsNotSelected()
        }

        rule.onNodeWithContentDescription("Blue").performScrollTo().performClick()
        rule.waitForIdle()
        names.forEach { name ->
            val node = rule.onNodeWithContentDescription(name)
            if (name == "Blue") node.assertIsSelected() else node.assertIsNotSelected()
        }
    }
}
