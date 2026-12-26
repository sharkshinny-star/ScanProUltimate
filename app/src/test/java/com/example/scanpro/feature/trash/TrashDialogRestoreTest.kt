package com.example.scanpro.feature.trash

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.scanpro.data.DocumentSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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

    private fun show() = StateRestorationTester(rule).apply {
        setContent {
            MaterialTheme {
                TrashScreen(
                    documents = docs.value.orEmpty(), documentsLoaded = docs.value != null, busy = false,
                    snackbarHostState = remember { SnackbarHostState() },
                    onBack = {}, onRestore = {}, onDeleteForever = { deleted += it }, onEmptyTrash = {}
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
