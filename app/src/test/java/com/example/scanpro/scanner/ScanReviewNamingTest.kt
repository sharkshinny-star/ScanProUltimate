package com.example.scanpro.scanner

import com.example.scanpro.scanner.ui.REVIEW_SAVE_BUTTON_TAG
import com.example.scanpro.scanner.ui.ScanReviewScreen
import com.example.scanpro.scanner.ui.reviewNameShown
import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The review screen's Name row: "Automatic" by default, the typed name once there is one, absent for a retake. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ScanReviewNamingTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val automatic = app.getString(R.string.scan_review_name_auto)
    private var name by mutableStateOf("")
    private var suggested by mutableStateOf<String?>(null)
    private var folder by mutableStateOf("")
    private val noFolder = app.getString(R.string.lib_no_folder)

    private val pages = mutableStateListOf(Uri.parse("file:///nowhere/a.jpg"))
    private val quads = mutableStateMapOf<String, CropQuad>()
    private val filters = mutableStateMapOf<String, PageFilter>()

    private fun show(nameable: Boolean = true) = compose.setContent {
        ScanProTheme(themeMode = ThemeMode.LIGHT) {
            ScanReviewScreen(
                pages = pages, quads = quads,
                filters = filters, defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                index = 0, processing = false, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {},
                name = name, suggestedName = suggested, onNameChange = if (nameable) ({ name = it }) else null,
                folder = folder, folders = listOf("Tax", "Work"), onFolderChange = if (nameable) ({ folder = it }) else null
            )
        }
    }

    // Typing into the name dialog is not tested here: under Robolectric, Compose never goes idle once any dialog with a
    // text field is open (a plain Material AlertDialog + OutlinedTextField hangs too), so that step needs a device.
    // The trimming and blank handling of the typed name are covered by ImportTitleTest.

    @Test
    fun `the row reads Automatic until there is a name, then shows the name`() {
        show()
        compose.openReviewSaveStep()
        compose.onNodeWithText(automatic).assertExists()
        name = "Tax return 2026"
        compose.onNodeWithText("Tax return 2026").assertExists()
        compose.onNodeWithText(automatic).assertDoesNotExist()
    }

    /** The automatic name is visible before saving, for camera and Google AI Scanner pages alike (they share this screen). */
    @Test
    fun `the row shows the automatic name once it is known, and a typed name still wins`() {
        show()
        compose.openReviewSaveStep()
        compose.onNodeWithText(automatic).assertExists()
        suggested = "Invoice – Acme Traders – 2026-12-16"
        compose.onNodeWithText("Invoice – Acme Traders – 2026-12-16").assertExists()
        compose.onNodeWithText(automatic).assertDoesNotExist()
        name = "Tax return 2026"
        compose.onNodeWithText("Tax return 2026").assertExists()
        compose.onNodeWithText("Invoice – Acme Traders – 2026-12-16").assertDoesNotExist()
        // Cleared again: back to the automatic name, not to a blank row.
        name = ""
        compose.onNodeWithText("Invoice – Acme Traders – 2026-12-16").assertExists()
    }

    @Test
    fun `what the row reads and what is saved follow the same order`() {
        assertEquals("Typed", reviewNameShown("Typed", "Suggested", "Automatic"))
        assertEquals("Suggested", reviewNameShown("", "Suggested", "Automatic"))
        assertEquals("Automatic", reviewNameShown("", null, "Automatic"))
        assertEquals("Automatic", reviewNameShown("", "  ", "Automatic"))
        // Saved: the typed name, else the name the row showed, else none (named when it is saved, as before).
        assertEquals("Typed", reviewedScanName("  Typed ", "Suggested"))
        assertEquals("Suggested", reviewedScanName("   ", " Suggested "))
        assertNull(reviewedScanName("", null))
        assertNull(reviewedScanName(" ", " "))
    }

    /**
     * The smallest phone at twice the text size with a long automatic name: the Name cell keeps its half of the row,
     * stays inside the 320 dp width, and its name stays on one line, so Save is not pushed off the screen.
     */
    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2.0f)
    fun `a long automatic name stays inside its cell at 320 dp and double text`() {
        suggested = "Statement – The Hongkong and Shanghai Banking Corporation – 2026-12-16"
        show()
        compose.openReviewSaveStep()
        compose.waitForIdle()
        val density = app.resources.displayMetrics.density
        val width = 320f * density
        // The texts themselves, not the cells they are merged into for TalkBack.
        val nameCell = compose.onNodeWithText(suggested!!, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val folderCell = compose.onNodeWithText(noFolder, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("name inside the screen: $nameCell", nameCell.left >= 0f && nameCell.right <= width)
        // Side by side where they fit; stacked (Name above Folder) at 200 % text, where two cells would be cut to a few letters.
        assertTrue("name ends before the folder cell starts, or lies above it: $nameCell / $folderCell", nameCell.right <= folderCell.left || nameCell.bottom <= folderCell.top)
        // One line of body text at 200 %, not the four or five the full name would need.
        assertTrue("name on one line: $nameCell", nameCell.height <= 60f * density)
        val save = compose.onNodeWithTag(REVIEW_SAVE_BUTTON_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("Save is on screen: $save", save.left >= 0f && save.right <= width && save.bottom <= 640f * density)
    }

    @Test
    fun `the folder reads No folder until one is chosen, then shows it`() {
        show()
        compose.openReviewSaveStep()
        compose.onNodeWithText(noFolder).assertExists()
        folder = "Tax"
        compose.onNodeWithText("Tax").assertExists()
        compose.onNodeWithText(noFolder).assertDoesNotExist()
    }

    @Test
    fun `no Name or Folder when a page is shot again for a saved document`() {
        show(nameable = false)
        compose.onNodeWithText(automatic).assertDoesNotExist()
        compose.onNodeWithText(noFolder).assertDoesNotExist()
    }
}
