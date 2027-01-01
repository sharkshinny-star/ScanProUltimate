package com.example.scanpro.feature.trash

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.scanpro.data.DocumentSummary
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * document-library-3: the Delete permanently confirm stayed open (it is saved state) after the document's folder was
 * re-locked and the document left the list, with no name or cover, and Delete still wiped the hidden document. The real
 * Recycle bin screen is rendered, the dialog opened, and the document then removed from the list: the dialog must close.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class TrashDeleteDialogLockTest {
    @get:Rule val rule = createComposeRule()

    private val now = System.currentTimeMillis()
    private val doc = DocumentSummary(
        id = "x", title = "Secret scan", createdAt = now, updatedAt = now, pdfPath = "", pageCount = 1, coverPath = null,
        sizeBytes = 2048, isTrashed = true, trashedAt = now - 60_000
    )

    @Test fun theDeleteDialogClosesWhenItsDocumentIsHidden() {
        val docs = mutableStateOf(listOf(doc))
        val deleted = mutableListOf<String>()
        rule.setContent {
            MaterialTheme {
                TrashScreen(
                    documents = docs.value, busy = false, snackbarHostState = remember { SnackbarHostState() },
                    onBack = {}, onRestore = {}, onDeleteForever = { deleted += it }, onEmptyTrash = {}
                )
            }
        }
        rule.onNodeWithTag(TRASH_ROW_TAG_PREFIX + "x").performClick()
        rule.onNodeWithText("Delete permanently").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Delete permanently?").assertIsDisplayed()

        docs.value = emptyList() // the folder was re-locked while the dialog stayed open
        rule.waitForIdle()
        rule.onNodeWithText("Delete permanently?").assertDoesNotExist()
        assertTrue(deleted.isEmpty())
    }
}
