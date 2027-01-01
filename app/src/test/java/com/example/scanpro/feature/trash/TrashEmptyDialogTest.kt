package com.example.scanpro.feature.trash

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.FileRecycleBin
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Empty bin also deletes every earlier file version (FileRecycleBin, plan A3), but its confirm dialog counted only
 * documents: with only versions in the bin it said "0 documents will be deleted" and then deleted them all. The real
 * Recycle bin screen is rendered, Empty bin is opened from the top bar, and the dialog must give both counts.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class TrashEmptyDialogTest {
    @get:Rule val rule = createComposeRule()

    private val now = System.currentTimeMillis()
    private fun doc(id: String) = DocumentSummary(
        id = id, title = "Doc $id", createdAt = now, updatedAt = now, pdfPath = "", pageCount = 2, coverPath = null,
        sizeBytes = 2048, isTrashed = true, trashedAt = now - 60_000
    )
    private fun file(id: String) = FileRecycleBin.Entry(
        id = id, name = "Invoice $id.pdf", originalUri = "content://test/$id", trashedAt = now - 60_000,
        file = File("missing-$id.pdf")
    )

    private fun openEmptyDialog(docs: List<DocumentSummary>, files: List<FileRecycleBin.Entry>) {
        rule.setContent {
            MaterialTheme {
                TrashScreen(
                    documents = docs, busy = false, snackbarHostState = remember { SnackbarHostState() },
                    onBack = {}, onRestore = {}, onDeleteForever = {}, onEmptyTrash = {}, files = files
                )
            }
        }
        // The top bar's button is the highest of the "More actions" buttons (the others are on the rows).
        val buttons = rule.onAllNodesWithContentDescription("More actions")
        val top = buttons.fetchSemanticsNodes().withIndex().minBy { it.value.boundsInRoot.top }.index
        buttons[top].performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Empty bin").performClick()
        rule.waitForIdle()
    }

    @Test fun onlyFileVersionsInTheBinAreCountedAndNoZeroDocuments() {
        openEmptyDialog(emptyList(), listOf(file("1"), file("2")))
        rule.onNodeWithText("2 earlier file versions will be deleted for good. This can't be undone.").assertIsDisplayed()
        assertTrue(
            rule.onAllNodesWithText("0 document", substring = true).fetchSemanticsNodes().isEmpty()
        )
    }

    @Test fun documentsAndFileVersionsAreBothCounted() {
        openEmptyDialog(listOf(doc("a")), listOf(file("1"), file("2"), file("3")))
        rule.onNodeWithText(
            "1 document in the recycle bin will be deleted for good. " +
                "3 earlier file versions will be deleted for good. This can't be undone."
        ).assertIsDisplayed()
    }

    @Test fun aVersionWhoseNameWasLostHasAPlainName() {
        rule.setContent {
            MaterialTheme {
                TrashScreen(
                    documents = emptyList(), busy = false, snackbarHostState = remember { SnackbarHostState() },
                    onBack = {}, onRestore = {}, onDeleteForever = {}, onEmptyTrash = {},
                    files = listOf(file("1").copy(name = "", originalUri = ""))
                )
            }
        }
        rule.onNodeWithText("PDF without a name").assertIsDisplayed()
    }
}
