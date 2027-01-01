package com.example.scanpro.feature.tools

import android.app.Application
import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.BatchStep
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F298: the Batch processing page as the user sees it on a phone: the files, the chains, the step list and its
 * controls; adding a step updates the list; the text fields, focused, keep a bounded size (CLAUDE.md layout rule).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class BatchToolPageTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() {
        context.getSharedPreferences("batch_chains", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun save(name: String) {
        // Only when a folder is given (SCANPRO_SHOTS): never into the source tree.
        val dir = System.getenv("SCANPRO_SHOTS") ?: return
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun heightDp(tag: String, index: Int = 0): Float =
        rule.onAllNodesWithTag(tag)[index].fetchSemanticsNode().boundsInRoot.height / rule.density.density

    @Test fun stepListAndControlsAreOnScreenAndAddingAStepUpdatesIt() {
        var confirmed: Pair<List<BatchStep>, String?>? = null
        rule.setContent {
            MaterialTheme {
                BatchDialog(
                    fileNames = listOf("Invoice March", "Invoice April", "Receipt"),
                    onDismiss = {},
                    onConfirm = { steps, password -> confirmed = steps to password }
                )
            }
        }
        rule.onNodeWithText("3 PDFs picked").assertExists()
        // One row per file instead of a comma list (A2, S8).
        listOf("Invoice March", "Invoice April", "Receipt").forEach { rule.onNodeWithText(it).assertExists() }
        rule.onNodeWithText("Process 3 files").assertIsNotEnabled()

        // A ready-made chain fills the list.
        rule.onNodeWithText("Shrink and number pages").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(2, rule.onAllNodesWithTag(TAG_STEP_ROW).fetchSemanticsNodes().size)
        rule.onNodeWithText("Page numbers").assertExists()
        rule.onNodeWithText("Balanced").assertExists()

        // Adding a step puts it at the end of the list.
        rule.onNodeWithText("Add a step").performScrollTo().performClick()
        rule.onNodeWithText("Rotate all pages").performClick()
        rule.waitForIdle()
        assertEquals(3, rule.onAllNodesWithTag(TAG_STEP_ROW).fetchSemanticsNodes().size)
        rule.onNodeWithText("90° clockwise").assertExists()

        // Each row stays one compact line with fixed-size buttons.
        repeat(3) { i -> assertTrue("row $i is ${heightDp(TAG_STEP_ROW, i)}dp", heightDp(TAG_STEP_ROW, i) in 56f..90f) }
        val remove = rule.onAllNodesWithContentDescription("Remove step")[0].fetchSemanticsNode().boundsInRoot
        assertEquals(48f, remove.width / rule.density.density, 0.5f)
        rule.onAllNodesWithContentDescription("Move up")[0].assertIsNotEnabled()
        rule.onAllNodesWithContentDescription("Move down")[0].assertIsEnabled()

        // Protect asks for the password, which stays bounded while typed into.
        rule.onNodeWithText("Add a step").performScrollTo().performClick()
        rule.onNodeWithText("Protect with password").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Process 3 files").assertIsNotEnabled()
        rule.onNodeWithTag(TAG_PASSWORD).performScrollTo().requestFocus().performTextInput("long enough 1")
        rule.waitForIdle()
        assertTrue("password field ${heightDp(TAG_PASSWORD)}dp", heightDp(TAG_PASSWORD) in 40f..100f)
        save("batch_page")

        // Saving a chain: the name field is bounded too, and the chain then sits with the ready-made ones.
        rule.onNodeWithTag(TAG_CHAIN_NAME).performScrollTo().requestFocus().performTextInput("Weekly")
        rule.waitForIdle()
        assertTrue("name field ${heightDp(TAG_CHAIN_NAME)}dp", heightDp(TAG_CHAIN_NAME) in 40f..100f)
        rule.onNodeWithText("Save").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Chain “Weekly” saved").assertExists()
        // In the name field and on its new chip.
        assertEquals(2, rule.onAllNodesWithText("Weekly").fetchSemanticsNodes().size)

        rule.onNodeWithText("Process 3 files").assertIsEnabled().performClick()
        val (steps, password) = confirmed!!
        assertEquals(listOf("compress", "page_numbers", "rotate", "protect"), steps.map { it.type })
        assertEquals("long enough 1", password)
    }
}
