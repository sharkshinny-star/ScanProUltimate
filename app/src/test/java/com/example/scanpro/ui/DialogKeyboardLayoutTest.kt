package com.example.scanpro.ui

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.CONFIRM_DIALOG_BUTTON_TAG
import com.example.scanpro.core.designsystem.ConfirmDialog
import com.example.scanpro.core.ui.FOLDER_NAME_FIELD_TAG
import com.example.scanpro.core.ui.FolderPickerFields
import com.example.scanpro.feature.tools.PasswordDialog
import com.example.scanpro.feature.tools.TOOL_PASSWORD_CONFIRM_FIELD_TAG
import com.example.scanpro.feature.tools.TOOL_PASSWORD_FIELD_TAG
import com.example.scanpro.feature.viewer.JUMP_PAGE_FIELD_TAG
import com.example.scanpro.feature.viewer.JumpToPageFields
import com.example.scanpro.feature.viewer.jumpTarget
import com.example.scanpro.feature.viewer.PdfPasswordFields
import com.example.scanpro.feature.viewer.VIEWER_PASSWORD_FIELD_TAG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F427: the keyboard's action key submits the password, go-to-page and folder dialogs exactly as their button does;
 * password dialogs have a show/hide eye; a destructive confirmation is drawn in the error colour. The real dialogs
 * (for the four pop-ups: their real bodies, without the dialog window, because a Material dialog holding a text field
 * never goes idle in Robolectric, see BUILD_AND_TEST.md) are rendered on a 360 dp phone at 2x font: each field must
 * stay inside the screen and keep a 48 dp height. The dialogs' own two-line wiring of Done is not exercised here.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class DialogKeyboardLayoutTest {
    @get:Rule val rule = createComposeRule()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private val density get() = ctx.resources.displayMetrics.density

    private fun show(content: @Composable () -> Unit) {
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) { MaterialTheme { content() } }
        }
    }

    private fun assertFieldFits(tag: String) {
        val box = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        assertTrue("$tag $box leaves the 360 dp screen", box.left >= 0f && box.right <= 360f * density + 1f)
        assertTrue("$tag $box is lower than 48 dp", box.height >= 48f * density - 1f)
        assertTrue("$tag $box stretched over the screen", box.height < 200f * density)
    }

    private fun imeActionOf(tag: String): ImeAction? =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ImeAction)

    /** What the field draws: dots while the password is hidden, the typed text once the eye is tapped. */
    private fun shownText(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()

    @Test fun importPasswordDoneImportsAndTheEyeShowsTheText() {
        var imported: String? = null
        show {
            var typed by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
            PdfImportPasswordFields(typed, { typed = it }, wrongPassword = true, onDone = { if (typed.isNotEmpty()) imported = typed })
        }
        assertFieldFits(IMPORT_PASSWORD_FIELD_TAG)
        // Nothing typed: Done must not import an empty password (the button is disabled too).
        rule.onNodeWithTag(IMPORT_PASSWORD_FIELD_TAG).performImeAction()
        assertNull(imported)
        rule.onNodeWithTag(IMPORT_PASSWORD_FIELD_TAG).performTextInput("secret")
        assertTrue("the password is drawn in clear before the eye is tapped", shownText(IMPORT_PASSWORD_FIELD_TAG) != "secret")
        rule.onNodeWithContentDescription(ctx.getString(R.string.tools_password_toggle_visibility)).performClick()
        assertEquals("the eye did not show the password", "secret", shownText(IMPORT_PASSWORD_FIELD_TAG))
        assertFieldFits(IMPORT_PASSWORD_FIELD_TAG)
        rule.onNodeWithTag(IMPORT_PASSWORD_FIELD_TAG).performImeAction()
        assertEquals("secret", imported)
    }

    /** The longer question (limits) at 200 % text: the field is reached by scrolling and keeps its size. */
    @Test fun importPermissionsPasswordFieldFits() {
        show { PdfImportPasswordFields("", {}, wrongPassword = true, permissions = true, onDone = {}) }
        rule.onNodeWithText(ctx.getString(R.string.ui_pdf_password_permissions_body)).assertExists()
        rule.onNodeWithText(ctx.getString(R.string.ui_pdf_password_wrong)).performScrollTo()
        rule.onNodeWithTag(IMPORT_PASSWORD_FIELD_TAG).performScrollTo()
        assertFieldFits(IMPORT_PASSWORD_FIELD_TAG)
    }

    @Test fun viewerPasswordDoneOpens() {
        var opened: String? = null
        show {
            var typed by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
            PdfPasswordFields(typed, { typed = it }, error = "Wrong password", onDone = { if (typed.isNotEmpty()) opened = typed })
        }
        assertFieldFits(VIEWER_PASSWORD_FIELD_TAG)
        rule.onNodeWithTag(VIEWER_PASSWORD_FIELD_TAG).performImeAction()
        assertNull(opened)
        rule.onNodeWithTag(VIEWER_PASSWORD_FIELD_TAG).performTextInput("pw")
        rule.onNodeWithContentDescription(ctx.getString(R.string.tools_password_toggle_visibility)).performClick()
        assertEquals("pw", shownText(VIEWER_PASSWORD_FIELD_TAG))
        rule.onNodeWithTag(VIEWER_PASSWORD_FIELD_TAG).performImeAction()
        assertEquals("pw", opened)
    }

    @Test fun goToPageDoneJumpsAndRefusesAPageThatDoesNotExist() {
        var jumped: Int? = null
        show {
            var typed by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("3") }
            JumpToPageFields(typed, { typed = it }, isError = true, pageCount = 12, onDone = { jumped = jumpTarget(typed, 12) })
        }
        assertFieldFits(JUMP_PAGE_FIELD_TAG)
        assertEquals(ImeAction.Done, imeActionOf(JUMP_PAGE_FIELD_TAG))
        rule.onNodeWithTag(JUMP_PAGE_FIELD_TAG).performTextReplacement("99")
        rule.onNodeWithTag(JUMP_PAGE_FIELD_TAG).performImeAction()
        assertNull("page 99 of 12 was accepted", jumped)
        rule.onNodeWithTag(JUMP_PAGE_FIELD_TAG).performTextReplacement("7")
        rule.onNodeWithTag(JUMP_PAGE_FIELD_TAG).performImeAction()
        assertEquals(7, jumped)
    }

    @Test fun folderNameDoneConfirmsTheTrimmedName() {
        var chosen: String? = null
        show {
            var typed by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
            FolderPickerFields(typed, { typed = it }, folders = listOf("Bills", "Work"), onDone = { if (typed.isNotBlank()) chosen = typed.trim() })
        }
        assertFieldFits(FOLDER_NAME_FIELD_TAG)
        rule.onNodeWithTag(FOLDER_NAME_FIELD_TAG).performImeAction()
        assertNull("an empty folder name was confirmed", chosen)
        rule.onNodeWithTag(FOLDER_NAME_FIELD_TAG).performTextInput(" Tax 2026 ")
        rule.onNodeWithTag(FOLDER_NAME_FIELD_TAG).performImeAction()
        assertEquals("Tax 2026", chosen)
    }

    @Test fun protectPasswordGoesNextThenDoneRunsTheSameChecksAsTheButton() {
        var confirmed: String? = null
        show { PasswordDialog(isProtect = true, onDismiss = {}, onConfirm = { confirmed = it }) }
        rule.waitForIdle()
        assertFieldFits(TOOL_PASSWORD_FIELD_TAG)
        assertFieldFits(TOOL_PASSWORD_CONFIRM_FIELD_TAG)
        assertEquals(ImeAction.Next, imeActionOf(TOOL_PASSWORD_FIELD_TAG))
        rule.onNodeWithTag(TOOL_PASSWORD_FIELD_TAG).performTextInput("correct horse")
        rule.onNodeWithTag(TOOL_PASSWORD_CONFIRM_FIELD_TAG).performTextInput("different")
        rule.onNodeWithTag(TOOL_PASSWORD_CONFIRM_FIELD_TAG).performImeAction()
        assertNull("a mismatched confirmation was accepted", confirmed)
        rule.onNodeWithTag(TOOL_PASSWORD_CONFIRM_FIELD_TAG).performTextReplacement("correct horse")
        rule.onNodeWithTag(TOOL_PASSWORD_CONFIRM_FIELD_TAG).performImeAction()
        assertEquals("correct horse", confirmed)
    }

    @Test fun unlockPasswordDoneSubmits() {
        var confirmed: String? = null
        show { PasswordDialog(isProtect = false, onDismiss = {}, onConfirm = { confirmed = it }) }
        rule.waitForIdle()
        assertEquals(ImeAction.Done, imeActionOf(TOOL_PASSWORD_FIELD_TAG))
        rule.onNodeWithTag(TOOL_PASSWORD_FIELD_TAG).performImeAction()
        assertNull(confirmed)
        rule.onNodeWithTag(TOOL_PASSWORD_FIELD_TAG).performTextInput("x")
        rule.onNodeWithTag(TOOL_PASSWORD_FIELD_TAG).performImeAction()
        assertEquals("x", confirmed)
    }

    @Test fun aDestructiveConfirmationIsDrawnInTheErrorColour() {
        var error = Color.Unspecified
        var plain = Color.Unspecified
        var destructive by androidx.compose.runtime.mutableStateOf(true)
        show {
            error = MaterialTheme.colorScheme.error
            plain = MaterialTheme.colorScheme.primary
            ConfirmDialog(title = "Delete?", message = "This cannot be undone.", confirmLabel = "Delete", onDismiss = {}, destructive = destructive, onConfirm = {})
        }
        val button = rule.onNodeWithTag(CONFIRM_DIALOG_BUTTON_TAG).fetchSemanticsNode().boundsInRoot
        // Material's text button is drawn 40 dp high and padded to a 48 dp touch target; the drawn box is what is read here.
        assertTrue("confirm button $button is lower than 40 dp", button.height >= 40f * density - 1f)
        assertTrue("confirm button $button leaves the screen", button.right <= 360f * density + 1f)
        assertTrue(error != plain)
        assertEquals(error, textColourOf(CONFIRM_DIALOG_BUTTON_TAG))
        destructive = false
        rule.waitForIdle()
        assertEquals(plain, textColourOf(CONFIRM_DIALOG_BUTTON_TAG))
    }

    private fun textColourOf(tag: String): Color {
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        val node = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
            n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            n.children.forEach(::walk)
        }
        walk(node)
        return results.first().layoutInput.style.color
    }
}
