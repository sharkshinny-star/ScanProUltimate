package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.PdfTextEditor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** PLAN-edit-2: the selection's actions offer Edit paragraph as a tile at least 48 dp tall that stays on a phone screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class EditPdfParagraphLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    @Test fun editParagraphIsABoundedTileThatAsksForTheBlock() {
        var asked = 0
        val edit = PdfTextEditor.Edit(0, 6, "Line", bold = false, italic = false, size = 12f)
        val target = EditTarget(0, 6, 0)
        compose.setContent {
            ScanProTheme {
                EditPdfWorkspace(
                    EditorState(
                        fileName = "a.pdf", pageIndex = 0, pageCount = 1,
                        page = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888), pageSize = 595f to 842f,
                        boxes = listOf(PageBox(target, 48f, 100f, 300f, 120f, changed = false)),
                        selected = target, current = edit, sheet = EditorSheet.ACTIONS, suggestedName = "a edited"
                    ),
                    EditorCalls(onEditParagraph = { asked++ })
                )
            }
        }
        val label = ApplicationProvider.getApplicationContext<Application>().getString(R.string.tools_edit_paragraph_block)
        compose.onNodeWithText(label).assertExists()
        val tile = compose.onNodeWithTag("edit_paragraph")
        val bounds = tile.getUnclippedBoundsInRoot()
        assertTrue("tile height ${bounds.height}", bounds.height >= 48.dp && bounds.height <= 120.dp)
        assertTrue("tile width ${bounds.width}", bounds.width >= 48.dp && bounds.right <= 360.dp && bounds.left >= 0.dp)
        tile.performClick()
        compose.waitForIdle()
        assertEquals(1, asked)
    }
}
