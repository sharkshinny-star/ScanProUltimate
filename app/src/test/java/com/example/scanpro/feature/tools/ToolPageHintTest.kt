package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.tools.image.CompressImageDialog
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F878: the note above a tool's button is grey while the page waits for something, and red once something is wrong. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class ToolPageHintTest {
    @get:Rule val rule = createComposeRule()
    private var red = Color.Unspecified
    private val fixture by lazy { ToolScreenFixture(rule).also { PDFBoxResourceLoader.init(it.app) } }

    private fun show(screen: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) { red = MaterialTheme.colorScheme.error; Box(Modifier.fillMaxSize()) { screen() } }
        }
    }

    private fun noteIsRed(): Boolean {
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithTag(TOOL_PAGE_SUPPORT_TAG).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        return layouts.single().layoutInput.style.color == red
    }

    @Test fun aSmallPictureOpensOnQualityReadyToGo() {
        show { CompressImageDialog(fixture.app, fixture.picture, onDismiss = {}, onCrop = {}, onConfirm = {}) }
        rule.waitUntil(20_000) { runCatching { rule.onNodeWithTag("tool-page-action").assertIsEnabled() }.isSuccess }
        // The size worked out on another thread adds lines above the choice, which can move it from under the tap (R442).
        rule.waitUntil(20_000) {
            rule.onNodeWithText(fixture.app.getString(R.string.tools_compress_img_mode_target)).performScrollTo().performClick()
            rule.waitForIdle()
            runCatching { rule.onNodeWithTag("tool-page-action").assertIsNotEnabled() }.isSuccess
        }
        assertEquals("an empty box is only waiting", false, noteIsRed())
        val box = rule.onNodeWithText(fixture.app.getString(R.string.tools_compress_img_target_kb))
        box.performScrollTo().performTextInput("0")
        rule.waitForIdle()
        assertEquals("0 kB cannot be a size", true, noteIsRed())
        box.performTextReplacement("2")
        rule.waitForIdle()
        rule.onNodeWithTag("tool-page-action").assertIsEnabled()
    }
}
