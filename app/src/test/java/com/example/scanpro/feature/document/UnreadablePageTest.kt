package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanPage
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F937: over a page whose picture is missing or damaged the editors played their loading animation for ever; now they say so. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
open class UnreadablePageTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val missing = "/nonexistent/page.jpg"
    private val page = ScanPage("p1", "d1", 0, missing, missing, filter = PageFilter.AUTO, adjustments = PageAdjustments(enhance = false))

    private fun says(words: Int = R.string.err_could_not_decode_page, screen: @Composable () -> Unit) {
        rule.setContent { ScanProTheme { screen() } }
        val text = context.getString(words)
        rule.waitUntil(20_000) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
        val b = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
        val d = rule.density.density
        assertTrue("inside the screen: $b", b.left >= 0f && b.right / d <= 360.5f && b.top >= 0f && b.bottom / d <= 640.5f)
    }

    @Test fun pen() = says { PenDialog(missing, {}, {}) }
    @Test fun eraser() = says { EraserDialog(missing, {}, {}) }
    @Test fun editText() = says { EditTextDialog(missing, emptyList(), {}, {}) }
    @Test fun markup() = says { MarkupEditorDialog(emptyList(), { File(missing) }, {}, {}) }
    @Test fun adjustments() = says { AdjustmentsDialog(page, 1, {}) { _, _ -> } }
    @Test fun preview() = says { PagePreviewDialog(listOf(page), 0, {}, {}, null) }
    @Test fun signature() = says { SignaturePlacementDialog({ File(missing) }, { Bitmap.createBitmap(200, 80, Bitmap.Config.ARGB_8888) }, {}, {}) }

    @Test fun aSignatureThatCannotBeRead() {
        val file = File(context.cacheDir, "readable.jpg")
        file.outputStream().use { Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        says(R.string.sign_err_image) { SignaturePlacementDialog({ file }, { null }, {}, {}) }
    }
}

/** The same at the largest text, in Tamil, whose words are longer. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2f)
class UnreadablePageLargeTamilTest : UnreadablePageTest()
