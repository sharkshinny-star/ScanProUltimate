package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.PdfTextEditor
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** BUG-ui-1: Edit PDF's style and alignment buttons say whether they are on, not only by colour. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class EditPdfToggleSemanticsTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private fun text(id: Int) = ApplicationProvider.getApplicationContext<Application>().getString(id)

    @Test
    fun styleAndAlignmentButtonsReportTheirState() {
        var edit by mutableStateOf(
            PdfTextEditor.Edit(0, 6, "Line", bold = true, italic = false, size = 18f, align = PdfTextEditor.Align.CENTRE)
        )
        val target = EditTarget(0, 6, 0)
        compose.setContent {
            ScanProTheme {
                EditPdfWorkspace(
                    EditorState(
                        fileName = "a.pdf", edits = listOf(edit), canUndo = false, canRedo = false, pageIndex = 0, pageCount = 1,
                        page = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888), pageSize = 595f to 842f,
                        boxes = listOf(PageBox(target, 48f, 100f, 300f, 120f, changed = false)),
                        selected = target, current = edit, originalColour = 0x1E2A4A, sheet = null,
                        before = mapOf(target to "Line"), suggestedName = "a edited"
                    ),
                    EditorCalls(onChange = { change -> edit = change(edit) })
                )
            }
        }
        val bold = compose.onNodeWithContentDescription(text(R.string.tools_edit_bold))
        val italic = compose.onNodeWithContentDescription(text(R.string.tools_edit_italic))
        bold.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState))
        bold.assertIsOn()
        italic.assertIsOff()
        italic.performClick()
        compose.waitForIdle()
        italic.assertIsOn()

        compose.onNodeWithContentDescription(text(R.string.tools_edit_align_centre)).assertIsSelected()
        compose.onNodeWithContentDescription(text(R.string.tools_edit_align_left)).assertIsNotSelected()
        compose.onNodeWithContentDescription(text(R.string.tools_edit_align_right)).assertIsNotSelected()
        compose.onNodeWithContentDescription(text(R.string.tools_edit_align_justify)).assertIsNotSelected()
    }
}
