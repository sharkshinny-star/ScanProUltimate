package com.example.scanpro.feature.tools.image

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.TOOL_PREFS
import com.example.scanpro.imaging.PassportPaper
import com.example.scanpro.imaging.PassportSheetConfig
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

/** Passport photos (F993): the real page. The frame and the sheet have bounded sizes, and Save hands over what is shown. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class PassportPhotosPageTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private var saved: PassportSheetConfig? = null

    @Before fun setUp() {
        context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun show() {
        val file = File(context.cacheDir, "passport_page.jpg")
        file.outputStream().use { Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        rule.setContent {
            MaterialTheme {
                PassportPhotosPage(context, Uri.fromFile(file), onDismiss = {}, onConfirm = { saved = it }, lookFn = { b, _, _, _ -> b.copy(Bitmap.Config.ARGB_8888, true) })
            }
        }
        rule.waitUntil(20_000) { rule.onAllNodes(hasText("Make photo sheet") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    private fun save(): PassportSheetConfig {
        rule.onNodeWithText("Make photo sheet").performClick()
        rule.waitForIdle()
        return saved!!
    }

    /** Pinned under the title on a tall screen; among the choices, and scrolled to, on a low one or in large text. */
    private fun frame() = rule.onNodeWithTag("passport-frame").also { if (!pinned()) it.performScrollTo() }

    private fun pinned() = context.resources.configuration.let { it.screenHeightDp >= 560 && it.fontScale <= 1.3f }

    private fun sizes() {
        val window = frame().getUnclippedBoundsInRoot()
        assertTrue("frame ${window.width} x ${window.height}", window.height in 150.dp..340.dp && window.width in 120.dp..300.dp)
        assertEquals(35f / 45f, window.width / window.height, 0.01f)
        val sheet = rule.onNodeWithTag("passport-sheet").performScrollTo().getUnclippedBoundsInRoot()
        assertTrue("sheet ${sheet.width} x ${sheet.height}", sheet.height <= 301.dp && sheet.width <= 301.dp)
        listOf("passport-rotate", "passport-mirror", "passport-reset", "passport-count-6", "passport-count-24", "passport-lines").forEach {
            rule.onNodeWithTag(it).performScrollTo().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
    }

    @Test fun sizesOnAPhone() { show(); sizes() }

    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    @Test fun sizesOnItsSide() { show(); sizes() }

    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2f)
    @Test fun noDefaultsAreLostInTamilAndLargeText() {
        val file = File(context.cacheDir, "passport_page.jpg")
        file.outputStream().use { Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        rule.setContent { MaterialTheme { PassportPhotosPage(context, Uri.fromFile(file), onDismiss = {}, onConfirm = {}, lookFn = { b, _, _, _ -> b.copy(Bitmap.Config.ARGB_8888, true) }) } }
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("passport-sheet").fetchSemanticsNodes().isNotEmpty() }
        sizes()
    }

    @Test fun thePhotoStaysInViewWhileItsColoursAreSet() {
        show()
        val before = rule.onNodeWithTag("passport-frame").getUnclippedBoundsInRoot()
        val slider = rule.onNodeWithTag("passport-contrast").performScrollTo().getUnclippedBoundsInRoot()
        val after = rule.onNodeWithTag("passport-frame").getUnclippedBoundsInRoot()
        assertEquals(before, after)
        assertTrue("the slider is under the photo", slider.top >= after.bottom)
    }

    @Test fun draggingMovesThePictureAndTheChoicesReachSave() {
        show()
        frame().performTouchInput { swipe(center, center + Offset(width / 4f, 0f), 300) }
        rule.onNodeWithTag("passport-mirror").performScrollTo().performClick()
        rule.onNodeWithTag("passport-count-24").performScrollTo().performClick()
        rule.onNodeWithText("Thick").performScrollTo().performClick()
        rule.onNodeWithTag("colour-dot-ff000000").performScrollTo().assertHeightIsAtLeast(48.dp).assertIsSelected()
        rule.waitForIdle()
        val config = save()
        assertEquals(com.example.scanpro.imaging.PassportBorder.THICK to 0xFF000000.toInt(), config.border to config.borderColour)
        assertEquals(24, config.count)
        assertTrue(config.look.flipHorizontal)
        // Dragged right shows more of the left; mirrored, that part is right of the middle.
        val middle = (config.crop.left + config.crop.right) / 2f
        assertTrue("middle $middle", middle > 0.55f)
        assertEquals(35f / 45f, (config.crop.right - config.crop.left) * 1600 / ((config.crop.bottom - config.crop.top) * 1200), 0.01f)
    }

    @Test fun aSmallPaperOffersOnlyWhatFitsAndSavesThat() {
        show()
        rule.onNodeWithTag("passport-count-24").performScrollTo().performClick()
        rule.onNodeWithText("4 × 6 inch").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("passport-count-24").performScrollTo().assertIsNotEnabled()
        rule.onNodeWithTag("passport-count-6").assertIsSelected()
        val config = save()
        assertEquals(PassportPaper.INCH_4_6, config.paper)
        assertEquals(6, config.count)
    }

    private fun formMode() {
        rule.onNodeWithText("Online form").performScrollTo().performClick()
        rule.waitForIdle()
    }

    /** F1047: the sheet's choices are away, the chips are big enough, and what is chosen reaches Save. */
    @Test fun onePhotoForAFormHasItsOwnChoices() {
        show(); formMode()
        rule.onAllNodesWithTag("passport-count-6").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        listOf("passport-form-MM_35_45", "passport-form-own", "passport-form-kb-20", "passport-form-kb-own").forEach {
            rule.onNodeWithTag(it).performScrollTo().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
        rule.onNodeWithTag("passport-form-INCH_2_2").performScrollTo().performClick()
        rule.onNodeWithTag("passport-form-kb-20").performScrollTo().performClick()
        rule.onNodeWithText("Make photo").performClick(); rule.waitForIdle()
        assertEquals(com.example.scanpro.imaging.PassportForm(600, 600, 20), saved!!.form)
    }

    @Test fun aFormsOwnSizeShapesTheFrameAndHalfTypedOnesAreNotMade() {
        show(); formMode()
        rule.onNodeWithTag("passport-form-own").performScrollTo().performClick()
        rule.onNodeWithText("Make photo").assertIsNotEnabled()
        rule.onNodeWithTag("passport-form-width").performScrollTo().performTextInput("300")
        rule.onNodeWithTag("passport-form-height").performScrollTo().performTextInput("200")
        rule.waitForIdle()
        val fields = listOf("passport-form-width", "passport-form-height").map { rule.onNodeWithTag(it).getUnclippedBoundsInRoot() }
        assertTrue("$fields", fields.all { it.height in 48.dp..90.dp && it.width >= 120.dp })
        val frame = frame().getUnclippedBoundsInRoot()
        assertEquals(1.5f, frame.width / frame.height, 0.01f)
        rule.onNodeWithText("Make photo").performClick(); rule.waitForIdle()
        assertEquals(com.example.scanpro.imaging.PassportForm(300, 200, 50), saved!!.form)
    }
}
