package com.example.scanpro.feature.tools.edit

import android.app.Application
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.REDO_ACTION_TAG
import com.example.scanpro.core.ui.UNDO_ACTION_TAG
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** E13 and A7: the Edit PDF bar uses the shared Undo/Redo pair just left of Save, and marks the chosen mode as selected. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class EditModeBarUndoPlacementTest {
    @get:Rule val rule = createComposeRule()

    private fun check() {
        rule.setContent {
            ScanProTheme {
                EditModeBar(EditMode.MARK_UP, onMode = {}, canUndo = true, canRedo = false, onUndo = {}, onRedo = {}, canSave = true, onSave = {})
            }
        }
        val undo = rule.onNodeWithTag(UNDO_ACTION_TAG).getBoundsInRoot()
        val redo = rule.onNodeWithTag(REDO_ACTION_TAG).getBoundsInRoot()
        val save = rule.onNodeWithTag(EDIT_SAVE_TAG).getBoundsInRoot()
        assertTrue("Undo, Redo, then Save: $undo $redo $save", undo.right <= redo.left && redo.right <= save.left && save.right <= 360.dp)
        assertTrue("48 dp: $undo", (undo.right - undo.left) >= 48.dp && (undo.bottom - undo.top) >= 48.dp)
        rule.onNodeWithTag("edit_mode_${EditMode.MARK_UP.name}").assertIsSelected()
        rule.onNodeWithTag("edit_mode_${EditMode.EDIT_TEXT.name}").assertIsNotSelected()
    }

    @Test fun undoRedoSitJustBeforeSave() = check()

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2.0f) fun undoRedoSitJustBeforeSaveInTamilAtLargeText() = check()
}
