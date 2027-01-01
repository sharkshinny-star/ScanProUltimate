package com.example.scanpro.feature.tools.redact

import android.app.Application
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.tools.pages.PAGE_NOT_SHOWN_TAG
import com.example.scanpro.imaging.CropFraction
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Crop PDF pages: a page that cannot be drawn says so, with Try again, instead of loading without an end. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class CropPageBoxFailedTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    @Test
    fun aPageThatCannotBeDrawnOffersTryAgain() {
        var retries = 0
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                PageCropBox(
                    bitmap = null, crop = CropFraction(), minWidth = 0.1f, minHeight = 0.1f, ratio = null, previewing = false,
                    onChange = {}, modifier = Modifier.fillMaxWidth().height(400.dp), failed = true, onRetry = { retries++ }
                )
            }
        }
        rule.onNodeWithTag(PAGE_NOT_SHOWN_TAG).assertIsDisplayed()
        rule.onNodeWithText("Try again").performClick()
        assertEquals(1, retries)
    }
}
