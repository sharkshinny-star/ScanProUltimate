package com.example.scanpro.feature.trash

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.scanpro.R
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.FileRecycleBin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * small-2 (R379): after the app was killed and restored, the bin's list starts empty, and the open View and Delete
 * permanently dialogs closed on the first frame. They must wait until the list has loaded, come back if their document
 * is in it, and close for good if it is not.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class TrashDialogRestoreTest {
    @get:Rule val rule = createComposeRule()

    private val now = System.currentTimeMillis()
    private val doc = DocumentSummary(
        id = "x", title = "Old scan", createdAt = now, updatedAt = now, pdfPath = "", pageCount = 1, coverPath = null,
        sizeBytes = 2048, isTrashed = true, trashedAt = now - 60_000
    )
    private val docs = mutableStateOf<List<DocumentSummary>?>(listOf(doc))
    private val deleted = mutableListOf<String>()
    private val version = FileRecycleBin.Entry("v", "Invoice.pdf", "content://test/v", now - 60_000, java.io.File("missing.pdf"))
    private val files = mutableStateOf<List<FileRecycleBin.Entry>?>(emptyList())

    private fun show() = StateRestorationTester(rule).apply {
        setContent {
            MaterialTheme {
                TrashScreen(
                    documents = docs.value.orEmpty(), documentsLoaded = docs.value != null, busy = false,
                    snackbarHostState = remember { SnackbarHostState() },
                    onBack = {}, onRestore = {}, onDeleteForever = { deleted += it }, onEmptyTrash = {},
                    files = files.value.orEmpty(), filesLoaded = files.value != null, onDeleteFile = { deleted += it.id }
                )
            }
        }
    }

    /** The app is killed and restored: saved state comes back, the list has not been read yet. */
    private fun StateRestorationTester.restart() {
        docs.value = null
        emulateSavedInstanceStateRestore()
        rule.waitForIdle()
    }

    @Test fun theDeleteQuestionIsStillThereOnceTheListHasLoaded() {
        val tester = show()
        rule.onNodeWithTag(TRASH_ROW_TAG_PREFIX + "x").performClick()
        rule.onNodeWithText("Delete permanently").performClick()
        tester.restart()
        rule.onNodeWithText("Delete permanently?").assertDoesNotExist() // never without its document's name

        docs.value = listOf(doc)
        rule.onNodeWithText("Delete permanently?").assertIsDisplayed()
        rule.onNodeWithText("Delete").performClick()
        rule.waitForIdle()
        assertEquals(listOf("x"), deleted)
    }

    @Test fun theViewDialogIsStillThereOnceTheListHasLoaded() {
        val tester = show()
        rule.onNodeWithTag(TRASH_ROW_TAG_PREFIX + "x").performClick()
        tester.restart()
        rule.onNodeWithText("Delete permanently").assertDoesNotExist()

        docs.value = listOf(doc)
        rule.onNodeWithText("Delete permanently").assertIsDisplayed()
    }

    /** The same for an earlier version of a file, whose list is read on its own. */
    @Test fun theQuestionAboutAFileVersionIsStillThereOnceItsListHasLoaded() {
        docs.value = emptyList()
        files.value = listOf(version)
        val tester = show()
        val confirm = RuntimeEnvironment.getApplication().getString(R.string.trash_file_delete_confirm)
        rule.onNode(hasClickAction() and (hasText("Delete") or hasContentDescription("Delete", substring = true))).performClick()
        rule.onNodeWithText(confirm).assertIsDisplayed()
        files.value = null
        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        rule.onNodeWithText(confirm).assertDoesNotExist()

        files.value = listOf(version)
        rule.onNodeWithText(confirm).assertIsDisplayed()
        files.value = emptyList()
        rule.waitForIdle()
        files.value = listOf(version)
        rule.waitForIdle()
        rule.onNodeWithText(confirm).assertDoesNotExist()
        assertTrue(deleted.isEmpty())
    }

    @Test fun theDeleteQuestionClosesForGoodWhenItsDocumentIsGone() {
        val tester = show()
        rule.onNodeWithTag(TRASH_ROW_TAG_PREFIX + "x").performClick()
        rule.onNodeWithText("Delete permanently").performClick()
        tester.restart()

        docs.value = emptyList()
        rule.waitForIdle()
        docs.value = listOf(doc) // back later, for example its folder was opened: the old question does not return
        rule.waitForIdle()
        rule.onNodeWithText("Delete permanently?").assertDoesNotExist()
        assertTrue(deleted.isEmpty())
    }
}
