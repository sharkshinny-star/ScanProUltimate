package com.example.scanpro.scanner

import com.example.scanpro.scanner.ui.ScanReviewScreen
import com.example.scanpro.scanner.ui.swipeTurn
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The review screen points out a blurred, glary or dark page with a Retake button, and marks it in the strip. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ScanReviewQualityTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun photo(name: String): Uri {
        val file = folder.newFile("$name.jpg")
        val bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    private var retakes = 0

    // 2026-12-17: the notes are a small chip in the top bar; tapping it opens the details and the actions.
    private val chipTag = com.example.scanpro.scanner.ui.REVIEW_NOTE_CHIP_TAG
    private fun chip() = compose.onNode(androidx.compose.ui.test.hasTestTag(chipTag), useUnmergedTree = true)
    private fun waitForChip() = compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag(chipTag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    private fun openChip() {
        waitForChip()
        chip().performClick()
        compose.waitForIdle()
    }

    private fun show(quality: Map<String, Set<PageIssue>>, pages: List<Uri>, index: Int = 0, retake: Boolean = true) =
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ScanReviewScreen(
                    pages = remember { mutableStateListOf(*pages.toTypedArray()) },
                    quads = remember { mutableStateMapOf<String, CropQuad>().apply { pages.forEach { put(it.toString(), CropQuad.DEFAULT) } } },
                    filters = remember { mutableStateMapOf<String, PageFilter>() },
                    quality = quality,
                    defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                    index = index, processing = false, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {},
                    onRetake = if (retake) ({ retakes++ }) else null
                )
            }
        }

    @Test
    fun aFlaggedPageSaysWhatIsWrongAndOffersRetake() {
        val page = photo("a")
        show(mapOf(page.toString() to setOf(PageIssue.GLARE, PageIssue.BLURRY)), listOf(page))
        openChip()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.getString(R.string.scan_quality_blurry), substring = true).fetchSemanticsNodes().isNotEmpty() }
        // Most serious first, both listed.
        compose.onNodeWithText(app.getString(R.string.scan_quality_glare), substring = true).assertExists()
        // For a person to look at: app/build/screenshots/review_quality_notice.png
        compose.onRoot().captureToImage().asAndroidBitmap().let { bitmap ->
            java.io.File("build/screenshots").apply { mkdirs() }.resolve("review_quality_notice.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        compose.onNode(androidx.compose.ui.test.hasText(app.getString(R.string.scan_quality_retake)) and androidx.compose.ui.test.hasClickAction()).performClick()
        assertEquals(1, retakes)
        compose.onAllNodesWithContentDescription(app.getString(R.string.scan_quality_page_flagged, 1)).assertCountEquals(1)
    }

    @Test
    fun aGoodPageShowsNothing() {
        val good = photo("good")
        val bad = photo("bad")
        show(mapOf(good.toString() to emptySet(), bad.toString() to setOf(PageIssue.DARK)), listOf(good, bad))
        compose.waitForIdle()
        compose.onAllNodesWithText(app.getString(R.string.scan_quality_retake)).assertCountEquals(0)
        compose.onAllNodesWithText(app.getString(R.string.scan_quality_dark)).assertCountEquals(0)
        // The strip still marks the other page.
        compose.onAllNodesWithContentDescription(app.getString(R.string.scan_quality_page_flagged, 2)).assertCountEquals(1)
        compose.onAllNodesWithContentDescription(app.getString(R.string.scan_review_page_n, 1)).assertCountEquals(1)
    }

    /** R177: a page whose check failed says so in review, with Retake, and is marked in the strip like a flagged one. */
    @Test
    fun aPageThatCouldNotBeCheckedSaysSo() {
        val page = photo("unread")
        show(mapOf(page.toString() to setOf(PageIssue.NOT_CHECKED)), listOf(page))
        openChip()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.getString(R.string.scan_quality_not_checked)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(app.getString(R.string.scan_quality_retake)).assertExists()
        compose.onAllNodesWithContentDescription(app.getString(R.string.scan_quality_page_flagged, 1)).assertCountEquals(1)
        compose.onRoot().captureToImage().asAndroidBitmap().let { bitmap ->
            java.io.File("build/screenshots").apply { mkdirs() }.resolve("review_quality_not_checked.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test
    fun withoutRetakeTheNoticeStillExplains() {
        val page = photo("c")
        show(mapOf(page.toString() to setOf(PageIssue.DARK)), listOf(page), retake = false)
        openChip()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(app.getString(R.string.scan_quality_dark)).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText(app.getString(R.string.scan_quality_retake)).assertCountEquals(0)
    }

    @Test
    fun aLateResultFadesInTheChipWithinBoundedSize() {
        // R61: the check finishes after the page is shown. The notice must sit above the stage, wrap its text and
        // stay within 420 dp, not stretch over the page.
        val page = photo("late")
        val quality = mutableStateMapOf<String, Set<PageIssue>>()
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ScanReviewScreen(
                    pages = remember { mutableStateListOf(page) },
                    quads = remember { mutableStateMapOf(page.toString() to CropQuad.DEFAULT) },
                    filters = remember { mutableStateMapOf<String, PageFilter>() },
                    quality = quality,
                    defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                    index = 0, processing = false, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {},
                    onRetake = { retakes++ }
                )
            }
        }
        compose.waitForIdle()
        compose.onAllNodes(androidx.compose.ui.test.hasTestTag(chipTag), useUnmergedTree = true).assertCountEquals(0)
        quality[page.toString()] = setOf(PageIssue.DARK)
        waitForChip()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        val density = app.resources.displayMetrics.density
        val bounds = chip().fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("chip $bounds is inside the screen", bounds.left >= 0f && bounds.right <= 360f * density + 1f)
        org.junit.Assert.assertTrue("chip $bounds stays a small chip, not a box", bounds.height <= 40f * density && bounds.width <= 240f * density)
        // The sentence is behind the chip, not over the page.
        compose.onAllNodesWithText(app.getString(R.string.scan_quality_dark)).assertCountEquals(0)
        // The same chip goes when a retake clears the issues.
        quality[page.toString()] = emptySet()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onAllNodes(androidx.compose.ui.test.hasTestTag(chipTag), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun shortSwipesDoNotTurnThePageAndLongOnesStopAtTheEnds() {
        assertEquals(0, swipeTurn(-119f, 0, 2, blocked = false))
        assertEquals(1, swipeTurn(-121f, 0, 2, blocked = false))
        assertEquals(-1, swipeTurn(121f, 1, 2, blocked = false))
        assertEquals(0, swipeTurn(500f, 0, 2, blocked = false))
        assertEquals(0, swipeTurn(-500f, 2, 2, blocked = false))
        assertEquals(0, swipeTurn(-500f, 0, 2, blocked = true))
    }
}
