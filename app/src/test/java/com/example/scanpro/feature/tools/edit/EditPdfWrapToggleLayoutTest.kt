package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.PdfTextEditor
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** a11y-adaptive-1: the Text tab's (opened) wrap on/off pill is a 48 dp switch that reports its state, also at 200% text. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class EditPdfWrapToggleLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private fun text(id: Int) = ApplicationProvider.getApplicationContext<Application>().getString(id)

    private fun check(fontScale: Float) {
        var edit by mutableStateOf(PdfTextEditor.Edit(0, 6, "Line", bold = false, italic = false, size = 18f, wrap = false))
        val target = EditTarget(0, 6, 0)
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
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
        }
        // W4-C: the wrapping switch is under the toolbar row's chevron, folded until it is opened.
        compose.onNodeWithTag("edit_toolbar_more").performClick()
        compose.waitForIdle()
        val toggle = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        toggle.assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.tools_edit_wrapping))))
        val bounds = toggle.getUnclippedBoundsInRoot()
        assertTrue("toggle height ${bounds.height} at fontScale $fontScale", bounds.height >= 48.dp)
        assertTrue("toggle width ${bounds.width} at fontScale $fontScale", bounds.width >= 48.dp)
        toggle.assertIsOff()
        toggle.performClick()
        compose.waitForIdle()
        toggle.assertIsOn()
        assertTrue(edit.wrap)
    }

    @Test fun wrapToggleIsA48dpSwitch() = check(1f)

    @Test fun wrapToggleIsA48dpSwitchAtDoubleText() = check(2f)
}
