package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.convert.ComparePdfsPage
import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Compare PDFs (F296): the options page on a phone-sized screen, with its controls on screen and wired up. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ComparePdfsPageTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val older = Uri.parse("file:///nowhere/contract-v1.pdf")
    private val newer = Uri.parse("file:///nowhere/contract-v2.pdf")

    private fun names(uri: Uri) = uri.lastPathSegment!!.removeSuffix(".pdf")

    /** The node is laid out inside the dialog window's visible area, not only present in the tree. */
    private fun SemanticsNodeInteraction.assertOnScreen() {
        val bounds = fetchSemanticsNode().boundsInRoot
        // The dialog's own window is the last root.
        val root = rule.onAllNodes(isRoot()).fetchSemanticsNodes().last().boundsInRoot
        assertTrue("$bounds outside $root", bounds.top >= root.top && bounds.bottom <= root.bottom && bounds.left >= root.left && bounds.right <= root.right)
        assertTrue("$bounds has no size", bounds.width > 0f && bounds.height > 0f)
    }

    @Test
    fun bothFilesSwapAndIgnoreCaseReachTheAction() {
        var files by mutableStateOf<List<Uri?>>(listOf(older, newer))
        var confirmed: Triple<Uri, Uri, Boolean>? = null
        rule.setContent {
            MaterialTheme {
                ComparePdfsPage(
                    files = files,
                    displayName = ::names,
                    onPick = {},
                    onSwap = { files = files.reversed() },
                    onDismiss = {},
                    onConfirm = { a, b, ignore -> confirmed = Triple(a, b, ignore) }
                )
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("contract-v1")).fetchSemanticsNodes().isNotEmpty() }
        listOf(
            "Original (older)", "Changed (newer)", "contract-v1", "contract-v2", "Swap", "Ignore case"
        ).forEach { rule.onNodeWithText(it).assertOnScreen() }
        rule.onNodeWithText("Compare").assertOnScreen()
        rule.onNodeWithText("Compare").assertIsEnabled()

        rule.onNodeWithText("Swap").performClick()
        rule.onNodeWithText("Ignore case").performClick()
        rule.onNodeWithText("Compare").performClick()
        assertEquals(Triple(newer, older, true), confirmed)
    }

    @Test
    fun aMissingFileAsksForItAndKeepsTheActionOff() {
        var picked = -1
        rule.setContent {
            MaterialTheme {
                ComparePdfsPage(
                    files = listOf(older, null),
                    displayName = ::names,
                    onPick = { picked = it },
                    onSwap = {},
                    onDismiss = {},
                    onConfirm = { _, _, _ -> }
                )
            }
        }
        rule.onNodeWithText("Choose a PDF").assertOnScreen()
        rule.onNodeWithText("Choose both PDFs to compare them.").assertOnScreen()
        rule.onNodeWithText("Compare").assertIsNotEnabled()
        rule.onNodeWithText("Choose a PDF").performClick()
        assertEquals(1, picked)
        assertTrue(context.getString(com.example.scanpro.R.string.tools_compare_choose) == "Choose a PDF")
    }
}
