package com.example.scanpro.feature.tools

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.pages.SplitDialog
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
import org.robolectric.shadows.ShadowDialog

/**
 * R205: on a tool page the action button and the reason above it ride up with the keyboard instead of staying behind
 * it. The real Split page is rendered in its dialog window, the size field focused, and about 280 dp of keyboard
 * insets are delivered to the dialog's view.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi", shadows = [ThreePagePdfRenderer::class])
class ToolPageKeyboardLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun pdf(): Uri {
        val file = File(context.cacheDir, "keyboard_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> repeat(3) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(file) }
        return Uri.fromFile(file)
    }

    private fun waitForText(text: String) =
        rule.waitUntil(15_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun bottomDp(node: SemanticsNodeInteraction) = node.fetchSemanticsNode().boundsInRoot.bottom / rule.density.density
    private fun topDp(node: SemanticsNodeInteraction) = node.fetchSemanticsNode().boundsInRoot.top / rule.density.density
    private fun heightDp(node: SemanticsNodeInteraction) = node.fetchSemanticsNode().boundsInRoot.height / rule.density.density

    private fun showKeyboard(dp: Int) {
        val view = ShadowDialog.getLatestDialog().window!!.decorView
        val px = (dp * context.resources.displayMetrics.density).toInt()
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px))
            .setVisible(WindowInsetsCompat.Type.ime(), true)
            .build()
        rule.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(view, insets) }
        rule.waitForIdle()
    }

    private fun check(fontScale: Float) {
        val uri = pdf()
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                MaterialTheme { SplitDialog(uri, onDismiss = {}, onConfirm = { _, _, _, _, _ -> }) }
            }
        }
        waitForText("By file size")
        rule.onNodeWithText("By file size").performScrollTo().performClick()
        waitForText("Largest file size (MB)")
        val field = rule.onNode(hasSetTextAction())
        field.performScrollTo().performClick()
        rule.waitForIdle()
        showKeyboard(280)
        val button = rule.onNode(hasText("Split PDF") and hasClickAction())
        val bottom = bottomDp(button)
        assertTrue("button bottom $bottom dp is behind the keyboard", bottom <= 360.5f)
        assertTrue("button height ${heightDp(button)} dp", heightDp(button) >= 48f)
        // The field stays above the bar.
        assertTrue("field bottom ${bottomDp(field)} dp under the button top ${topDp(button)} dp", bottomDp(field) <= topDp(button) + 0.5f)
    }

    @Test fun actionBarRidesAboveTheKeyboard() = check(1f)
    @Test fun actionBarRidesAboveTheKeyboardAtDoubleFont() = check(2f)
}
