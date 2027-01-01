package com.example.scanpro.feature.tools

import com.example.scanpro.R
import com.example.scanpro.feature.tools.image.ImagesToPdfEditor
import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    private fun picture(name: String) = File(context.cacheDir, name).also { file ->
        file.outputStream().use { Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    private fun broken() = File(context.cacheDir, "broken.jpg").apply { writeBytes(Random(7).nextBytes(2_000)) }

    /** Opens the order screen at twice the text size and waits until the header counts [pages] pages. */
    private fun open(vararg files: File, pages: Int) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                MaterialTheme {
                    ImagesToPdfEditor(files.map(Uri::fromFile), displayName = { it.lastPathSegment.orEmpty() }, onDismiss = {}, onConfirm = {})
                }
            }
        }
        val ready = if (pages == 0) context.getString(R.string.tools_err_no_images)
        else context.resources.getQuantityString(R.plurals.core_pages, pages, pages)
        rule.waitUntil(timeoutMillis = 15_000) { rule.onAllNodesWithTextCount(ready) > 0 }
        rule.waitForIdle()
    }

    private val leftOutOne get() = context.resources.getQuantityString(R.plurals.cvt_img2pdf_unreadable, 1, 1)

    @Test fun aPictureThatCannotBeReadIsSaidAboveTheGrid() {
        open(picture("good.jpg"), broken(), pages = 1)
        val notice = rule.onNodeWithText(leftOutOne).assertIsDisplayed().getUnclippedBoundsInRoot()
        val grid = rule.onNode(hasScrollToIndexAction()).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("the notice wraps its text: $notice", notice.height < 160.dp)
        assertTrue("the notice is above the grid: $notice, $grid", notice.bottom <= grid.top)
        assertTrue("the grid keeps room for the pages: $grid", grid.height > 120.dp)
    }

    @Test fun whenNoPictureCanBeReadTheEmptyScreenSaysWhy() {
        open(broken(), pages = 0)
        rule.onNodeWithText(leftOutOne).assertIsDisplayed()
        // The top bar has the same words only as an icon description, so this is the button under the notice.
        val button = rule.onNodeWithText(context.getString(R.string.tools_add_more)).performScrollTo().assertIsDisplayed()
        assertTrue("the button keeps its height", button.getUnclippedBoundsInRoot().height >= 24.dp)
    }

    @Test fun readablePicturesBringNoNotice() {
        open(picture("good.jpg"), picture("good_two.jpg"), pages = 2)
        rule.onNodeWithText(leftOutOne).assertDoesNotExist()
        rule.onNodeWithText("couldn't be read", substring = true).assertDoesNotExist()
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(text: String): Int =
        onAllNodesWithText(text).fetchSemanticsNodes().size
}
