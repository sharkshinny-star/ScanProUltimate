package com.example.scanpro.feature.tools.image

import com.example.scanpro.feature.tools.LayoutAudit
import com.example.scanpro.R
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.TOOL_PREFS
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

/** The owner's report on Enhance photo, 2026-12-27: no empty bands round the photo, and no chequers behind one that is not see-through. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class PictureFrameTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() {
        context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun red(width: Int, height: Int): Uri {
        val file = File(context.cacheDir, "frame_${System.nanoTime()}.jpg")
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        return Uri.fromFile(file)
    }

    /** The share of the frame [tag] that is the red photo: all of it but the rounded corners and the thin line round it. */
    private fun photoShare(tag: String): Float {
        val b = rule.onNodeWithTag(tag).captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        val all = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        return all.count { Color.red(it) > 200 && Color.green(it) < 80 && Color.blue(it) < 80 } / all.size.toFloat()
    }

    private fun waitForPhoto(tag: String) = rule.waitUntil(20_000) {
        rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() && photoShare(tag) > 0.3f
    }

    @Test fun enhancePhotoHugsAWidePhotoAndATurnedOne() {
        rule.setContent {
            MaterialTheme { EnhanceImagePage(context, red(1600, 900), onDismiss = {}, onConfirm = {}, lookFn = { b, _, _, _ -> b.copy(Bitmap.Config.ARGB_8888, true) }) }
        }
        waitForPhoto("enhance-preview")
        val wide = rule.onNodeWithTag("enhance-preview").getUnclippedBoundsInRoot()
        assertEquals("the whole width", 328f, wide.width.value, 0.5f)
        assertEquals("and only as high as the photo", 328f * 9 / 16, wide.height.value, 1f)
        assertTrue("photo ${photoShare("enhance-preview")} of the frame", photoShare("enhance-preview") > 0.97f)
        rule.onNodeWithTag("enhance-rotate").performScrollTo().performClick()
        rule.waitUntil(20_000) { rule.onNodeWithTag("enhance-preview").getUnclippedBoundsInRoot().height > 280.dp }
        val tall = rule.onNodeWithTag("enhance-preview").getUnclippedBoundsInRoot()
        assertEquals("288 dp at most", 288f, tall.height.value, 0.5f)
        assertEquals(288f * 9 / 16, tall.width.value, 1f)
        assertEquals("in the middle", 180f, (tall.left.value + tall.right.value) / 2, 1f)
    }

    @Test fun imageToTextHugsAWidePhoto() {
        rule.setContent { MaterialTheme { ImageToTextPage(context, red(1600, 900), onDismiss = {}, onConfirm = {}) } }
        waitForPhoto("img2text-preview")
        val b = rule.onNodeWithTag("img2text-preview").getUnclippedBoundsInRoot()
        assertEquals(16f / 9, b.width / b.height, 0.02f)
        assertTrue("photo ${photoShare("img2text-preview")} of the frame", photoShare("img2text-preview") > 0.97f)
    }

    @Test fun theOtherImageToolsHugAWidePhoto() {
        val bitmap = Bitmap.createBitmap(800, 450, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val meta = com.example.scanpro.imaging.ImageMetadata(fileName = "a", width = 800, height = 450, sizeBytes = 1, mimeType = "image/jpeg")
        rule.setContent { MaterialTheme { ImagePreviewCard(LoadedImage(meta, null, bitmap, false, 800, 450), null, onCrop = null) } }
        rule.waitForIdle()
        val b = rule.onNodeWithTag("image-preview").getUnclippedBoundsInRoot()
        assertEquals(16f / 9, b.width / b.height, 0.02f)
        assertTrue("photo ${photoShare("image-preview")} of the frame", photoShare("image-preview") > 0.97f)
    }

    /** F992: while the result is worked out its words stood beside Crop, too narrow for a Tamil word in the largest text. */
    @Config(qualifiers = "ta-rIN-w360dp-h640dp-xhdpi")
    @Test fun theWordsWhileAResultIsMadeAreWholeAndCropStaysPut() {
        val bitmap = Bitmap.createBitmap(800, 450, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val meta = com.example.scanpro.imaging.ImageMetadata(fileName = "a", width = 800, height = 450, sizeBytes = 1, mimeType = "image/jpeg")
        val image = LoadedImage(meta, null, bitmap, false, 800, 450)
        var loading by mutableStateOf(true)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                MaterialTheme { Box(Modifier.width(328.dp)) { ImagePreviewCard(image, if (loading) null else ImageEstimate(1, 800, 450, bitmap, false), onCrop = {}, loading = loading) } }
            }
        }
        rule.onNodeWithText(context.getString(R.string.img_tool_estimating)).assertExists()
        assertEquals(emptyList<String>(), LayoutAudit(rule).defects().filter { "word broken" in it || "text cut" in it })
        val before = rule.onNodeWithTag("image-crop").getUnclippedBoundsInRoot()
        loading = false
        rule.onNodeWithText(context.getString(R.string.img_tool_estimating)).assertDoesNotExist()
        assertEquals(before, rule.onNodeWithTag("image-crop").getUnclippedBoundsInRoot())
    }

    /** Compress, Convert and Resize: the result stays up and keeps coming while a slider moves; it used to go at each step. */
    @Test fun theResultFollowsAQualitySlider() {
        var quality by mutableIntStateOf(80)
        val made = java.util.Collections.synchronizedList(mutableListOf<Int>())
        var gone = 0
        var shown: ImageEstimate? = null
        rule.setContent {
            val estimate by rememberEstimate("picture", quality) { made += quality; ImageEstimate(quality.toLong(), 1, 1, null, false) }
            shown = estimate
            if (made.isNotEmpty() && estimate == null) gone++
        }
        rule.waitUntil(5_000) { shown?.bytes == 80L }
        gone = 0
        rule.mainClock.autoAdvance = false
        repeat(40) {
            rule.runOnUiThread { quality -= 1 }
            rule.mainClock.advanceTimeByFrame()
            Thread.sleep(5)
            rule.waitForIdle()
        }
        assertTrue("results while the slider moves: $made", made.size >= 6)
        assertEquals("the result never goes away meanwhile", 0, gone)
        rule.mainClock.autoAdvance = true
        rule.waitUntil(5_000) { shown?.bytes == 40L }
    }

    /** Crop used to stand on the picture's corner: a tall picture's narrow frame broke its word in large text. */
    @Test fun cropStandsUnderATallPicture() {
        val bitmap = Bitmap.createBitmap(300, 1200, Bitmap.Config.ARGB_8888)
        val meta = com.example.scanpro.imaging.ImageMetadata(fileName = "a", width = 300, height = 1200, sizeBytes = 1, mimeType = "image/jpeg")
        rule.setContent { MaterialTheme { ImagePreviewCard(LoadedImage(meta, null, bitmap, false, 300, 1200), null, onCrop = {}, loading = true) } }
        val picture = rule.onNodeWithTag("image-preview").getUnclippedBoundsInRoot()
        val crop = rule.onNodeWithTag("image-crop").getUnclippedBoundsInRoot()
        assertTrue("crop $crop under $picture", crop.top >= picture.bottom && crop.right <= 360.dp && crop.height >= 48.dp)
    }

    @Test fun aThinStripStillLeavesRoomForAButton() {
        assertEquals(112f, pictureFrameSize(4_000, 200, 328.dp, 260.dp).height.value, 0.01f)
        assertEquals(160f, pictureFrameSize(200, 4_000, 328.dp, 260.dp).width.value, 0.01f)
        assertEquals(100f, pictureFrameSize(10, 4_000, 100.dp, 260.dp).width.value, 0.01f)
    }

    /** F1051: "Working out the result…" took two lines and the result one, so what is below came up when the result was there. */
    private fun theRowKeepsItsHeight() {
        val bitmap = Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888)
        val meta = com.example.scanpro.imaging.ImageMetadata(fileName = "a", width = 4000, height = 3000, sizeBytes = 4_000_000, mimeType = "image/jpeg")
        val image = LoadedImage(meta, com.example.scanpro.imaging.ImageExportFormat.JPEG, bitmap, false, 4000, 3000)
        var after by mutableStateOf<ImageEstimate?>(null)
        var width by mutableIntStateOf(288)
        rule.setContent {
            MaterialTheme {
                Box(Modifier.width(width.dp).testTag("row")) { BeforeAfterRow(context, image, after, com.example.scanpro.imaging.ImageExportFormat.JPEG) }
            }
        }
        for (w in listOf(288, 328, 380, 560)) {
            width = w; after = null
            val waiting = rule.onNodeWithTag("row").getUnclippedBoundsInRoot().height
            for (result in listOf(ImageEstimate(400_000, 4000, 3000, null, true), ImageEstimate(90_000, 640, 480, null, true), ImageEstimate(4_000_000, 4000, 3000, null, false))) {
                after = result
                assertEquals("${result.width} px wide in $w dp", waiting, rule.onNodeWithTag("row").getUnclippedBoundsInRoot().height)
            }
        }
    }

    @Test fun nothingBelowTheResultMovesWhenItIsThere() = theRowKeepsItsHeight()

    @Config(qualifiers = "ta-rIN-w640dp-h640dp-xhdpi")
    @Test fun norInTamil() = theRowKeepsItsHeight()
}
