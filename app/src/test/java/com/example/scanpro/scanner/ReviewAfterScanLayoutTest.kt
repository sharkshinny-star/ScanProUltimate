package com.example.scanpro.scanner

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.ui.REVIEW_SAVE_BUTTON_TAG
import com.example.scanpro.scanner.ui.ScanReviewScreen
import com.example.scanpro.scanner.ui.reviewPageDescription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The review opened because a page was flagged: "Save anyway (n)" with Retake beside it, whole at 200 % text on a 320 dp
 * phone; and what TalkBack reads for the page shown. Real screen, no OpenCV.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ReviewAfterScanLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun photo(name: String): Uri {
        val file = folder.newFile("$name.jpg")
        val bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    private fun show(pageCount: Int, saveAnyway: Boolean, issues: Set<PageIssue> = emptySet()) {
        val pages = (0 until pageCount).map { photo("p$it") }
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ScanReviewScreen(
                    pages = remember { mutableStateListOf(*pages.toTypedArray()) },
                    quads = remember { mutableStateMapOf<String, CropQuad>().apply { pages.forEach { put(it.toString(), CropQuad.DEFAULT) } } },
                    filters = remember { mutableStateMapOf<String, PageFilter>() },
                    quality = pages.associate { it.toString() to issues },
                    defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                    index = 0, processing = false, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {}, onRetake = {},
                    name = "", onNameChange = {}, folder = "", folders = emptyList(), onFolderChange = {},
                    saveAnyway = saveAnyway
                )
            }
        }
        compose.waitForIdle()
    }

    private fun layoutOf(node: SemanticsNodeInteraction): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        return layouts.first()
    }

    private fun assertSaveAnywayWhole(count: Int) {
        val label = app.getString(R.string.scan_review_save_anyway, count)
        val button = compose.onNode(hasTestTag(REVIEW_SAVE_BUTTON_TAG)).getUnclippedBoundsInRoot()
        assertTrue("Save target ${button.bottom - button.top} high", button.bottom - button.top >= 47.5.dp)
        val text = compose.onNode(hasText(label), useUnmergedTree = true)
        val l = layoutOf(text)
        assertFalse("\"$label\" cut short", (0 until l.lineCount).any { l.isLineEllipsized(it) } || l.hasVisualOverflow)
        val t = text.getUnclippedBoundsInRoot()
        assertTrue("label $t inside the button $button", t.left >= button.left && t.right <= button.right && t.top >= button.top && t.bottom <= button.bottom)
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        assertTrue("Save $button on screen $root", button.bottom <= root.bottom && button.right <= root.right)
        // Retake sits beside it, on screen and left of Save.
        val retake = compose.onNode(androidx.compose.ui.test.hasContentDescription(app.getString(R.string.scan_review_retake_page)), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("Retake $retake beside Save $button", retake.right <= button.left && retake.bottom <= root.bottom)
    }

    @Test fun saveAnywayShowsWithRetakeBesideIt() {
        show(3, saveAnyway = true, issues = setOf(PageIssue.BLURRY))
        compose.onNode(hasText(app.getString(R.string.scan_review_save_anyway, 3)), useUnmergedTree = true).assertExists()
        compose.onNode(hasText(app.getString(R.string.scan_review_save_all, 3)), useUnmergedTree = true).assertDoesNotExist()
        assertSaveAnywayWhole(3)
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi", fontScale = 2.0f)
    fun saveAnywayIsWholeAt200PercentTextOn320dp() {
        show(3, saveAnyway = true, issues = setOf(PageIssue.BLURRY))
        assertSaveAnywayWhole(3)
    }

    @Test fun withoutAFlaggedPageTheButtonIsSaveAllAsBefore() {
        show(3, saveAnyway = false)
        compose.onNode(hasText(app.getString(R.string.scan_review_save_all, 3)), useUnmergedTree = true).assertExists()
    }

    @Test fun talkBackReadsThePageNumberAndWhatNeedsALook() {
        assertEquals("Page 2 of 3", reviewPageDescription(app.resources, 1, 3, emptySet()))
        assertEquals("Page 2 of 3, needs a look: blurred", reviewPageDescription(app.resources, 1, 3, setOf(PageIssue.BLURRY)))
        assertEquals("Page 1 of 2, needs a look: blurred, too dark", reviewPageDescription(app.resources, 0, 2, setOf(PageIssue.DARK, PageIssue.BLURRY)))
    }

    @Test fun theShownPageIsAPoliteLiveRegionWithThatDescription() {
        show(3, saveAnyway = false, issues = setOf(PageIssue.GLARE))
        val expected = reviewPageDescription(app.resources, 0, 3, setOf(PageIssue.GLARE))
        val node = compose.onNode(
            androidx.compose.ui.test.SemanticsMatcher("live page description") {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(expected) == true &&
                    it.config.getOrNull(SemanticsProperties.LiveRegion) == LiveRegionMode.Polite
            },
            useUnmergedTree = true
        )
        node.assertExists()
    }
}
