package com.example.scanpro.feature.tools.convert

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.TranslationOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Translate PDF's page: what to make fits a small phone, and the language pack is asked for before anything runs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class TranslatePdfPageLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val asked = mutableListOf<Pair<String, TranslationOutput>>()

    private fun show(fontScale: Float) {
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme { TranslatePdfPage(Uri.parse("file:///none.pdf"), onDismiss = {}, onTranslate = { target, output, _ -> asked += target to output }) }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("translate_as_PDF").performScrollTo().assertIsSelected()
        for (output in TranslationOutput.entries) {
            val b = rule.onNodeWithTag("translate_as_${output.name}").performScrollTo().assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot()
            assertTrue("$output leaves the page: $b", b.left >= 0.dp && b.right <= 360.dp)
        }
    }

    @Test fun normalText() {
        show(1f)
        rule.onNodeWithTag("translate_as_WORD").performClick()
        rule.onNodeWithText("Translate").performClick()
        rule.waitForIdle()
        assertEquals("the download is asked for first", emptyList<Any>(), asked)
        rule.onNodeWithText("Download and translate").performClick()
        rule.waitForIdle()
        assertEquals(listOf("en" to TranslationOutput.WORD), asked)
    }

    @Test fun largeText() = show(2f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun tamil() = show(1f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun tamilLargeText() = show(2f)
}
