package com.example.scanpro.feature.library

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.ui.FILE_SHEET_TAG
import com.example.scanpro.core.ui.fileSheetRowTag
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The ⋮ quick menu on a document card runs the matching action for that one document. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class DocumentCardMenuTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val doc = DocumentSummary(
        id = "d1", title = "Lease agreement", createdAt = 1L, updatedAt = 1L, pdfPath = "", pageCount = 2,
        coverPath = null, sizeBytes = 1000L, isFavorite = true,
    )
    private val calls = mutableListOf<String>()
    private val menu = DocumentCardMenu(
        onRename = { calls += "rename" },
        onShare = { calls += "share" },
        onMoveToFolder = { calls += "move" },
        onToggleFavourite = { calls += "favourite" },
        onMoveToRecycleBin = { calls += "trash" },
        onOpen = { calls += "open" },
        onSelect = { calls += "select" },
        onDuplicate = { calls += "duplicate" },
        onSaveToDevice = { calls += "save" },
    )

    private fun pick(grid: Boolean, key: String) {
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                if (grid) DocumentGridCard(doc, selected = false, onClick = {}, onLongClick = {}, menu = menu)
                else DocumentListCard(doc, selected = false, onClick = {}, onLongClick = {}, menu = menu)
            }
        }
        compose.onNodeWithContentDescription(app.getString(R.string.lib_cd_more_options)).performClick()
        compose.onNodeWithTag(fileSheetRowTag(key)).performScrollTo().performClick()
    }

    @Test
    fun `every sheet row runs its action`() {
        val expected = mapOf(
            "open" to "open", "select" to "select", "rename" to "rename", "move" to "move", "favourite" to "favourite",
            "duplicate" to "duplicate", "share" to "share", "save" to "save", "trash" to "trash",
        )
        compose.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { DocumentActionsSheet(doc, menu, onDismiss = {}) } }
        expected.forEach { (key, call) ->
            calls.clear()
            compose.onNodeWithTag(fileSheetRowTag(key)).performScrollTo().performClick()
            assertEquals(key, listOf(call), calls)
        }
    }

    @Test
    fun `list card share`() {
        pick(grid = false, "share")
        assertEquals(listOf("share"), calls)
    }

    @Test
    fun `grid card offers Remove from favourites for a favourite`() {
        compose.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { DocumentGridCard(doc, selected = false, onClick = {}, onLongClick = {}, menu = menu) } }
        compose.onNodeWithContentDescription(app.getString(R.string.lib_cd_more_options)).performClick()
        compose.onNodeWithText(app.getString(R.string.lib_menu_remove_from_favorites)).assertExists()
    }

    @Test
    fun `grid card move to recycle bin`() {
        pick(grid = true, "trash")
        assertEquals(listOf("trash"), calls)
    }

    @Test
    fun `long press opens the preview card and does not select`() {
        compose.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { DocumentListCard(doc, selected = false, onClick = { calls += "click" }, onLongClick = { calls += "longpress" }, menu = menu) } }
        compose.onNodeWithText("Lease agreement").performTouchInput { longClick() }
        compose.onNodeWithTag(DOC_PREVIEW_TAG).assertExists()
        compose.onNodeWithTag(FILE_SHEET_TAG).assertDoesNotExist()
        assertEquals(emptyList<String>(), calls)
        // More on the card opens the full sheet, so every action it offered is still reachable.
        compose.onNodeWithTag(docPreviewActionTag("more")).performClick()
        compose.onNodeWithTag(FILE_SHEET_TAG).assertExists()
        compose.onNodeWithTag(DOC_PREVIEW_TAG).assertDoesNotExist()
    }

    @Test
    fun `long press selects while selecting (no menu)`() {
        compose.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { DocumentListCard(doc, selected = true, onClick = {}, onLongClick = { calls += "longpress" }, menu = null) } }
        compose.onNodeWithText("Lease agreement").performTouchInput { longClick() }
        assertEquals(listOf("longpress"), calls)
    }

    @Test
    fun `no menu while selecting`() {
        compose.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { DocumentListCard(doc, selected = true, onClick = {}, onLongClick = {}, menu = null) } }
        compose.onNodeWithContentDescription(app.getString(R.string.lib_cd_more_options)).assertDoesNotExist()
    }
}
