package com.example.scanpro.scanner

import com.example.scanpro.scanner.ui.ScanReviewScreen
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * review-after-scan-1: the real review screen's tool tabs, crop buttons and Name/Folder rows take taps on at least
 * 48 dp, and Save stays on screen at 200% font and in landscape.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ScanReviewTouchTargetLayoutTest {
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

    private fun show() {
        val pages = listOf(photo("a"), photo("b"))
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ScanReviewScreen(
                    pages = remember { mutableStateListOf(*pages.toTypedArray()) },
                    quads = remember { mutableStateMapOf<String, CropQuad>().apply { pages.forEach { put(it.toString(), CropQuad.DEFAULT) } } },
                    filters = remember { mutableStateMapOf<String, PageFilter>() },
                    defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                    index = 0, processing = false, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {},
                    name = "", onNameChange = {}, folder = "", folders = listOf("Tax"), onFolderChange = {}
                )
            }
        }
        compose.waitForIdle()
    }

    private fun button(text: String) = compose.onNode(hasText(text, substring = true) and hasClickAction(), useUnmergedTree = false)

    // The laid-out size, not touchBoundsInRoot: Compose's hit test already stretches small targets towards 48 dp when
    // nothing else is nearer, but a 38 dp tab beside other controls still looks and behaves like a small one.
    private fun assertTarget(label: String) {
        val b = button(label).getUnclippedBoundsInRoot()
        val h = b.bottom - b.top
        assertTrue("$label height $h", h >= 47.5.dp)
    }

    private fun assertSaveOnScreen() {
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val save = button(app.getString(R.string.scan_review_save_all, 2)).getUnclippedBoundsInRoot()
        assertTrue("Save $save outside $root", save.top >= root.top && save.bottom <= root.bottom && save.left >= root.left && save.right <= root.right)
    }

    @Test
    fun toolTabsCropButtonsAndSaveRowsTakeTapsOn48dp() {
        show()
        listOf(R.string.doc_crop, R.string.doc_filters, R.string.scan_review_adjust).forEach { assertTarget(app.getString(it)) }
        assertTarget(app.getString(R.string.scan_review_name_label))
        assertTarget(app.getString(R.string.scan_review_folder_label))
        assertSaveOnScreen()
        button(app.getString(R.string.doc_crop)).performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(app.getString(R.string.scan_review_auto_detect), substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertTarget(app.getString(R.string.scan_review_auto_detect))
        assertTarget(app.getString(R.string.scan_review_no_crop))
        assertTarget(app.getString(R.string.scan_review_curve))
        assertSaveOnScreen()
    }

    @Test
    @Config(fontScale = 2.0f)
    fun saveStaysOnScreenAtLargeFont() {
        show()
        assertTarget(app.getString(R.string.doc_crop))
        assertTarget(app.getString(R.string.scan_review_name_label))
        assertSaveOnScreen()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xxhdpi")
    fun saveStaysOnScreenInLandscape() {
        show()
        assertTarget(app.getString(R.string.doc_crop))
        assertTarget(app.getString(R.string.scan_review_name_label))
        assertSaveOnScreen()
    }
}
