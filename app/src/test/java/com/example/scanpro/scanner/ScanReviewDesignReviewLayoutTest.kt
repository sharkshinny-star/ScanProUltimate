package com.example.scanpro.scanner

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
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
 * Design review 2026-12-16 on the real review screen: Save's label is shown whole on a small phone, in Tamil and at
 * 200 % text, on a 48 dp target; the Enhance caption is not cut at 200 %; the four tool tabs draw their labels at one
 * size; in landscape the filter tiles are not cut by the save panel.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ScanReviewDesignReviewLayoutTest {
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

    private fun show(pageCount: Int = 3) {
        val pages = (0 until pageCount).map { photo("p$it") }
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ScanReviewScreen(
                    pages = remember { mutableStateListOf(*pages.toTypedArray()) },
                    quads = remember { mutableStateMapOf<String, CropQuad>().apply { pages.forEach { put(it.toString(), CropQuad.DEFAULT) } } },
                    filters = remember { mutableStateMapOf<String, PageFilter>() },
                    defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                    index = 0, processing = false, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {}, onRetake = {},
                    name = "", onNameChange = {}, folder = "Work", folders = listOf("Work"), onFolderChange = {}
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

    private fun assertWhole(label: String, node: SemanticsNodeInteraction) {
        val l = layoutOf(node)
        val cut = (0 until l.lineCount).any { l.isLineEllipsized(it) }
        assertFalse("\"$label\" cut short: ${l.lineCount} lines, overflow ${l.hasVisualOverflow}", cut || l.hasVisualOverflow)
    }

    private fun assertSaveLabelWhole() {
        val label = app.getString(R.string.scan_review_save_all, 3)
        val button = compose.onNode(hasTestTag(REVIEW_SAVE_BUTTON_TAG)).getUnclippedBoundsInRoot()
        assertTrue("Save target ${button.bottom - button.top} high", button.bottom - button.top >= 47.5.dp)
        val text = compose.onNode(hasText(label), useUnmergedTree = true)
        assertWhole(label, text)
        val t = text.getUnclippedBoundsInRoot()
        assertTrue("label $t inside the button $button", t.left >= button.left && t.right <= button.right && t.top >= button.top && t.bottom <= button.bottom)
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        assertTrue("Save $button on screen $root", button.bottom <= root.bottom && button.right <= root.right)
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun saveLabelIsWholeOnASmallPhone() {
        show()
        assertSaveLabelWhole()
    }

    @Test
    @Config(qualifiers = "ta-w360dp-h800dp-xxhdpi")
    fun saveLabelIsWholeInTamil() {
        show()
        assertSaveLabelWhole()
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi", fontScale = 2.0f)
    fun saveLabelIsWholeOnASmallPhoneAtLargeText() {
        show()
        assertSaveLabelWhole()
    }

    // The caption had four lines beside "Enhance" and ended "photo as t…"; it now takes its own line when narrow.
    @Test
    @Config(fontScale = 2.0f)
    fun enhanceCaptionIsWholeAtLargeText() {
        show()
        val caption = app.getString(R.string.scan_review_enhance_original)
        val node = compose.onNode(hasText(caption), useUnmergedTree = true)
        assertWhole(caption, node)
        val c = node.getUnclippedBoundsInRoot()
        val row = compose.onNode(hasTestTag("review_enhance"), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("caption $c inside the Enhance row $row", c.top >= row.top && c.bottom <= row.bottom && c.right <= row.right)
        assertTrue("caption on its own wide line: ${c.right - c.left}", c.right - c.left >= 250.dp)
    }

    // "Reorder" alone shrank to fit at 200 %, so it read smaller than the other three tabs.
    @Test
    @Config(fontScale = 2.0f)
    fun toolTabLabelsShareOneSizeAtLargeText() {
        show()
        val labels = listOf(R.string.doc_crop, R.string.doc_filters, R.string.scan_review_adjust, R.string.scan_review_reorder).map { app.getString(it) }
        val sizes = labels.map { label ->
            val node = compose.onNode(hasText(label), useUnmergedTree = true)
            assertWhole(label, node)
            layoutOf(node).layoutInput.style.fontSize.value
        }
        assertEquals("tab label sizes $sizes", 1, sizes.distinct().size)
    }

    // The Name and Folder panel took the right column's room and cut the filter tiles in half.
    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xxhdpi")
    fun landscapeFilterTilesAreNotCutBySavePanel() {
        show()
        val area = compose.onNode(hasTestTag("review_save_area")).getUnclippedBoundsInRoot()
        val tile = compose.onNode(hasText(app.getString(R.string.data_filter_auto)), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("filter tile label $tile ends above the save panel $area", tile.bottom <= area.top)
        assertSaveLabelWhole()
    }
}
