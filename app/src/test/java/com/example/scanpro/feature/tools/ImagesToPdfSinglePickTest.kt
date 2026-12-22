package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.image.ImagesToPdfEditor
import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R140: one picture picked in the system picker (a list of one) opens the order screen like several do, and
 * the button hands that one picture on.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class ImagesToPdfSinglePickTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test fun aSinglePickOpensTheOrderScreenAndContinues() {
        val file = File(context.cacheDir, "single_pick.jpg")
        file.outputStream().use { Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        var confirmed: List<Uri>? = null
        rule.setContent {
            MaterialTheme {
                ImagesToPdfEditor(
                    initialUris = listOf(Uri.fromFile(file)),
                    displayName = { "single_pick.jpg" },
                    onDismiss = {},
                    onConfirm = { confirmed = it }
                )
            }
        }
        val title = context.getString(com.example.scanpro.R.string.tools_img2pdf_title_one)
        val next = context.getString(com.example.scanpro.R.string.tools_img2pdf_next)
        rule.waitUntil(timeoutMillis = 15_000) {
            rule.onAllNodesWithTextCount(context.resources.getQuantityString(com.example.scanpro.R.plurals.core_pages, 1, 1)) > 0
        }
        rule.onNodeWithText(title).assertExists()
        // One page: what a tap does, not how to reorder.
        rule.onNodeWithText(context.getString(com.example.scanpro.R.string.tools_img2pdf_one_hint)).assertExists()
        rule.onNodeWithText(context.getString(com.example.scanpro.R.string.tools_img2pdf_drag_hint)).assertDoesNotExist()
        rule.onNodeWithText(next).performClick()
        assertEquals("one picture continues", 1, confirmed?.size)
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(text: String): Int =
        onAllNodesWithText(text).fetchSemanticsNodes().size
}
