package com.example.scanpro.scanner

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.FolderPickerFields
import com.example.scanpro.core.ui.SUGGESTED_FOLDER_CHIP_TAG
import com.example.scanpro.core.ui.SUGGESTED_FOLDER_ROW_TAG
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.ui.FolderSuggestionViewModel
import com.example.scanpro.scanner.ui.REVIEW_SAVE_BUTTON_TAG
import com.example.scanpro.scanner.ui.ScanReviewScreen
import com.example.scanpro.scanner.ui.showFolderSuggestion
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * W5-B: the "Save to Work?" chip under the review's Name and Folder cells: one tap applies an existing folder, it is
 * never offered for a folder that is not on the list, it goes once a folder is chosen, and it stays one bounded line at
 * 320 dp and 200 % text. (The folder dialog holds a text field, which never goes idle in Robolectric, so its list is
 * rendered without the dialog window.)
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ReviewFolderSuggestionTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var folder by mutableStateOf("")
    private var suggested by mutableStateOf<String?>(null)
    private var offered = listOf("Tax", "Work")
    private val chosen = mutableListOf<String>()

    private val pages = mutableStateListOf(Uri.parse("file:///nowhere/a.jpg"))
    private val quads = mutableStateMapOf<String, CropQuad>()
    private val filters = mutableStateMapOf<String, PageFilter>()

    private fun show(changeable: Boolean = true) = compose.setContent {
        ScanProTheme(themeMode = ThemeMode.LIGHT) {
            ScanReviewScreen(
                pages = pages, quads = quads, filters = filters, defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                index = 0, processing = false, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {},
                name = "", onNameChange = if (changeable) ({}) else null,
                folder = folder, folders = offered, suggestedFolder = suggested,
                onFolderChange = if (changeable) ({ chosen += it; folder = it }) else null
            )
        }
    }

    private fun chipText(name: String) = app.getString(R.string.r5_folder_suggest, name)

    @Test fun oneTapAppliesTheSuggestedFolderAndTheChipGoes() {
        suggested = "Work"
        show()
        compose.openReviewSaveStep()
        compose.onNodeWithText(chipText("Work")).assertExists()
        compose.onNodeWithText(chipText("Work")).performClick()
        compose.waitForIdle()
        assertEquals(listOf("Work"), chosen)
        assertEquals("Work", folder)
        compose.onNodeWithText(chipText("Work")).assertDoesNotExist()
        // Nothing was created: the folder list the screen was given is the same.
        assertEquals(listOf("Tax", "Work"), offered)
    }

    @Test fun nothingIsOfferedForAFolderThatDoesNotExistOrIsAlreadyChosen() {
        suggested = "Secret"
        show()
        compose.openReviewSaveStep()
        compose.onNodeWithTag(SUGGESTED_FOLDER_CHIP_TAG).assertDoesNotExist()
        suggested = "Work"
        compose.onNodeWithTag(SUGGESTED_FOLDER_CHIP_TAG).assertExists()
        folder = "Tax"
        compose.onNodeWithTag(SUGGESTED_FOLDER_CHIP_TAG).assertDoesNotExist()
        assertTrue(chosen.isEmpty())
    }

    @Test fun noChipWhenAPageIsShotAgainForASavedDocument() {
        suggested = "Work"
        show(changeable = false)
        compose.onNodeWithTag(SUGGESTED_FOLDER_CHIP_TAG).assertDoesNotExist()
    }

    @Test fun theRuleForShowingIt() {
        val folders = listOf("Tax", "Work")
        assertTrue(showFolderSuggestion("Work", folders, "", false))
        assertFalse(showFolderSuggestion(null, folders, "", false))
        assertFalse(showFolderSuggestion(" ", folders, "", false))
        assertFalse(showFolderSuggestion("Work", folders, "Tax", false))
        assertFalse(showFolderSuggestion("Work", folders, "", true))
        assertFalse(showFolderSuggestion("Locked", folders, "", false))
        assertFalse(showFolderSuggestion("Work", emptyList(), "", false))
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2.0f)
    fun aLongFolderNameStaysOneBoundedChipAt320dpAndDoubleText() {
        val long = "Household bills and insurance papers for the whole family 2026"
        offered = listOf("Tax", long)
        suggested = long
        show()
        compose.openReviewSaveStep()
        compose.waitForIdle()
        val density = app.resources.displayMetrics.density
        val chip = compose.onNodeWithTag(SUGGESTED_FOLDER_CHIP_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("chip inside the screen: $chip", chip.left >= 0f && chip.right <= 320f * density)
        assertTrue("chip is one bounded line: ${chip.height / density} dp", chip.height <= 64f * density)
        val save = compose.onNodeWithTag(REVIEW_SAVE_BUTTON_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("Save is on screen: $save", save.left >= 0f && save.right <= 320f * density && save.bottom <= 640f * density)
    }

    @Test fun theFolderListPutsTheSuggestedFolderFirstAndMarksIt() {
        var picked: String? = null
        compose.setContent {
            MaterialTheme { FolderPickerFields("", {}, listOf("Bills", "Tax", "Work"), onDone = {}, onPick = { picked = it }, suggested = "Work") }
        }
        compose.onNodeWithTag(SUGGESTED_FOLDER_ROW_TAG).assertExists()
        compose.onNodeWithText(app.getString(R.string.r5_folder_suggested)).assertExists()
        val work = compose.onNodeWithText("Work").fetchSemanticsNode().boundsInRoot
        val bills = compose.onNodeWithText("Bills").fetchSemanticsNode().boundsInRoot
        assertTrue("Work above Bills", work.top < bills.top)
        compose.onNodeWithTag(SUGGESTED_FOLDER_ROW_TAG).performClick()
        assertEquals("Work", picked)
    }

    @Test fun anUnknownSuggestedFolderIsNotListedAsAnExtraRow() {
        compose.setContent { MaterialTheme { FolderPickerFields("", {}, listOf("Bills"), onDone = {}, suggested = "Nowhere") } }
        compose.onNodeWithText("Nowhere").assertDoesNotExist()
        compose.onNodeWithTag(SUGGESTED_FOLDER_ROW_TAG).assertDoesNotExist()
    }

    @Test fun theHistoryIsReadOnceAndOnlyFolderTitleAndKindAreKept() {
        var reads = 0
        val vm = FolderSuggestionViewModel {
            reads++
            listOf(DocumentSummary("1", "Rent receipt", 1L, 2L, "", 1, null, 10L, folderName = "Expenses", scanMode = ScanMode.RECEIPT))
        }
        vm.load(); vm.load()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, reads)
        assertEquals(listOf(FolderSuggestion.Sample("Expenses", "Rent receipt", ScanMode.RECEIPT)), vm.samples.value)
        // A history that cannot be read leaves no suggestion and no crash.
        val broken = FolderSuggestionViewModel { error("database closed") }
        broken.load()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(broken.samples.value.isEmpty())
    }

    /** A picture of the chip on the review, written when SCANPRO_SHOTS names a folder (never into the source tree). */
    @Test fun theChipLooksRightOnTheReview() {
        suggested = "Work"
        show()
        compose.openReviewSaveStep()
        compose.waitForIdle()
        val dir = System.getenv("SCANPRO_SHOTS") ?: return
        val shot = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "folder_chip.png").outputStream().use { shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
