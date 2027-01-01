package com.example.scanpro.core.ui

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * e2e-ux-7: tapping the delete icon on a saved signature asks before deleting it, and Delete removes that signature. The confirm
 * label is now in the error colour like every other Delete (F427); Compose exposes no semantics for a Text colour, so
 * the colour itself is a device check, not asserted here.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SignaturePadDeleteDialogTest {
    @get:Rule val rule = createComposeRule()

    @Test fun deleteIconThenDeleteRemovesTheSavedSignature() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val file = File(ctx.cacheDir, "sig-test.png").apply { writeBytes(ByteArray(0)) }
        val deleted = mutableListOf<File>()
        rule.setContent {
            MaterialTheme {
                SignaturePadDialog(saved = listOf(file), onDeleteSaved = { deleted += it }, onDismiss = {}, onConfirm = { _, _ -> })
            }
        }
        rule.onNodeWithContentDescription(ctx.getString(R.string.sign_lib_delete)).performClick()
        rule.onNodeWithText(ctx.getString(R.string.doc_delete_saved_signature)).assertIsDisplayed()
        rule.onNodeWithText(ctx.getString(R.string.common_delete)).performClick()
        rule.waitForIdle()
        assertEquals(listOf(file), deleted)
        rule.onNodeWithText(ctx.getString(R.string.doc_delete_saved_signature)).assertDoesNotExist()
    }
}
