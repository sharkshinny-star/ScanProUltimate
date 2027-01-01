package com.example.scanpro.core.designsystem

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.feature.library.DocumentListCard
import com.example.scanpro.feature.trash.TRASH_ROW_TAG_PREFIX
import com.example.scanpro.feature.trash.TrashScreen
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val LONG = "RESUME KALYANI new signed merged scan of the very long agreement for the flat in Bengaluru 2026.pdf"

/** UI-3 for A2 (R1-b): Library row, Trash row and rename dialog at 360 x 640 dp; one class per language. */
abstract class FileNameComponentsBase {
    @get:Rule val compose = createComposeRule()
    private val now = System.currentTimeMillis()
    private fun doc(title: String = LONG) = DocumentSummary(
        id = "a", title = title, createdAt = now, updatedAt = now, pdfPath = "", pageCount = 2, coverPath = null,
        sizeBytes = 2048, isTrashed = true, trashedAt = now - 60_000
    )

    private fun show(scale: Float, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) { Box(Modifier.width(360.dp).height(640.dp)) { content() } }
            }
        }
        compose.waitForIdle()
    }

    private fun checkName(maxLines: Int = 2) {
        val node = compose.onAllNodesWithTag("file-name", useUnmergedTree = true)[0].fetchSemanticsNode()
        val text = node.config[SemanticsProperties.Text].joinToString("")
        assertTrue("extension visible: $text", text.endsWith(".pdf"))
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        assertTrue("at most $maxLines lines", results.first().lineCount <= maxLines)
        assertEquals(LONG, node.config[SemanticsProperties.ContentDescription].joinToString(""))
    }

    private fun tooltip() {
        compose.onAllNodesWithTag("file-name", useUnmergedTree = true)[0].performTouchInput { longClick() }
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("file-name-tip"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        val tip = compose.onAllNodes(hasTestTag("file-name-tip"), useUnmergedTree = true)[0].fetchSemanticsNode()
        assertEquals(LONG, tip.config[SemanticsProperties.Text].joinToString(""))
    }

    private fun library(scale: Float) {
        show(scale) { DocumentListCard(doc(), selected = false, onClick = {}, onLongClick = {}) }
        // The Files list keeps its large-text rule (U10: more lines at 200 %, so a name is read whole); at 100 % it is 2.
        checkName(if (scale > 1.5f) 4 else 2)
        tooltip()
    }

    private fun trash(scale: Float) {
        show(scale) {
            TrashScreen(
                documents = listOf(doc()), busy = false, snackbarHostState = remember { SnackbarHostState() },
                onBack = {}, onRestore = {}, onDeleteForever = {}, onEmptyTrash = {}
            )
        }
        checkName()
        val px = compose.density.density
        val row = compose.onNodeWithTag(TRASH_ROW_TAG_PREFIX + "a").fetchSemanticsNode()
        assertTrue("row >= 48 dp", row.size.height / px >= 48f)
        tooltip()
    }

    /**
     * The rename dialog's body (TextInputDialog with fileExtension): the dialog window itself is not rendered here because
     * Robolectric never goes idle under a focused dialog field (the plain dialog does the same), so the field is.
     */
    private fun rename(scale: Float) {
        show(scale) {
            var v by remember { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(LONG.removeSuffix(".pdf"))) }
            FileNameField(v, { v = it }, "Name")
        }
        val px = compose.density.density
        compose.onNodeWithTag("file-name-ext", useUnmergedTree = true).fetchSemanticsNode()
        val field = compose.onNodeWithTag("file-name-field").fetchSemanticsNode()
        assertTrue("field >= 48 dp", field.size.height / px >= 48f)
        val saved = compose.onNodeWithTag("file-name-saved-as").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("")
        assertTrue("saved as line ends with .pdf: $saved", saved.endsWith(".pdf"))
    }

    @Test fun libraryNormal() = library(1f)
    @Test fun libraryDouble() = library(2f)
    @Test fun trashNormal() = trash(1f)
    @Test fun trashDouble() = trash(2f)
    @Test fun renameNormal() = rename(1f)
    @Test fun renameDouble() = rename(2f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
class FileNameComponentsEnTest : FileNameComponentsBase()

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ta-w360dp-h640dp-xxhdpi", application = Application::class)
class FileNameComponentsTaTest : FileNameComponentsBase()
