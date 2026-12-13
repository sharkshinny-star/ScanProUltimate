package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** R61: Back or Close in Place signature threw a moved or resized signature away without asking. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class SignaturePlacementDiscardTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    @Test fun onlyAMovedOrResizedSignatureCountsAsAChange() {
        assertFalse(placementChanged(SIGNATURE_START_X, SIGNATURE_START_Y, SIGNATURE_START_WIDTH))
        // Float rounding from a clamp that changed nothing is not a change.
        assertFalse(placementChanged(SIGNATURE_START_X + 0.001f, SIGNATURE_START_Y, SIGNATURE_START_WIDTH))
        assertTrue(placementChanged(0.5f, SIGNATURE_START_Y, SIGNATURE_START_WIDTH))
        assertTrue(placementChanged(SIGNATURE_START_X, 0.5f, SIGNATURE_START_WIDTH))
        assertTrue(placementChanged(SIGNATURE_START_X, SIGNATURE_START_Y, 0.5f))
    }

    @Test fun anUntouchedPlacementClosesWithoutAsking() {
        val page = folder.newFile("page.jpg").also { file ->
            Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
                .let { bitmap -> file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        }
        var dismissed = 0
        rule.setContent {
            MaterialTheme {
                SignaturePlacementDialog(
                    loadPage = { page },
                    loadSignature = { Bitmap.createBitmap(200, 80, Bitmap.Config.ARGB_8888) },
                    onDismiss = { dismissed++ },
                    onSave = {}
                )
            }
        }
        rule.onNodeWithContentDescription(ctx.getString(R.string.common_cancel)).performClick()
        rule.waitForIdle()
        assertEquals(1, dismissed)
        assertEquals(0, rule.onAllNodesWithText(ctx.getString(R.string.doc_discard_edits_title)).fetchSemanticsNodes().size)
    }
}
