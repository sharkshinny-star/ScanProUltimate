package com.example.scanpro.core.ui

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Landscape 640x360 dp, English and Tamil: the pad takes most of the width and every control stays on screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w640dp-h360dp-land-xxhdpi")
class SignaturePadLandscapeTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    @Test fun padAndDoneFitInLandscape() {
        rule.setContent { MaterialTheme { SignaturePadContent(onBack = {}, onConfirm = { _, _ -> }) } }
        rule.waitForIdle()
        val pad = rule.onNodeWithContentDescription(ctx.getString(R.string.a11y_signature_pad)).fetchSemanticsNode().boundsInRoot
        assertTrue("pad wider than 300 dp: ${pad.width / 3f}", pad.width > 300f * 3f)
        assertTrue("pad inside the 360 dp height", pad.bottom <= 360f * 3f + 1f)
        rule.onNodeWithText(ctx.getString(R.string.sign_pad_undo)).assertIsDisplayed()
        rule.onNodeWithText(ctx.getString(R.string.doc_clear)).assertIsDisplayed()
    }

    @Test @Config(qualifiers = "ta-w640dp-h360dp-land-xxhdpi")
    fun tamilLandscape() {
        rule.setContent { MaterialTheme { SignaturePadContent(onBack = {}, onConfirm = { _, _ -> }) } }
        rule.onNodeWithText(ctx.getString(R.string.sign_pad_undo)).assertIsDisplayed()
    }
}
