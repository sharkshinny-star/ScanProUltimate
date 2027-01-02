package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.FirstRunHints
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F1026: a tap on the picked file shows it; a hand says so the first time, and the row keeps its size and its Change button. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class PickedFilePreviewTest(private val scale: Float, private val language: String) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "font={0} {1}")
        fun params() = listOf(arrayOf<Any>(1f, "en"), arrayOf<Any>(2f, "en"), arrayOf<Any>(1f, "ta"), arrayOf<Any>(2f, "ta"))
    }

    @get:Rule val rule = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    private fun show(name: String = "Garden plan.png") {
        RuntimeEnvironment.setQualifiers("+$language")
        val file = File(context.cacheDir, name)
        file.outputStream().use { Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        // The clock goes on by hand: left to itself it ran 13 s ahead while a busy computer read the file, past the hand's own end.
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale), LocalReturnToFileStep provides {}) {
                ScanProTheme {
                    ToolPage(title = "Tool", onClose = {}, actionLabel = "Go", onAction = {}, windowed = false) { PickedFileRow(Uri.fromFile(file)) }
                }
            }
        }
        // The picture and not the symbol: that one stands there while the file is still being read.
        rule.waitUntil(20_000) { rule.mainClock.advanceTimeByFrame(); count("picked-file-picture") > 0 }
        rule.mainClock.advanceTimeBy(200)
        rule.waitForIdle()
    }

    private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size
    private val words get() = context.getString(R.string.tools_picked_tap_to_preview)

    @Test fun theHandShowsOnceAndATapOpensTheFile() {
        show()
        assertEquals(1, count(FILE_PREVIEW_HAND_TAG))
        val text = rule.onNodeWithText(words, useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        val hand = rule.onNodeWithTag(FILE_PREVIEW_HAND_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val change = rule.onNodeWithTag("picked-file-change").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("$hand $change", hand.right - hand.left <= 65.dp && change.right <= 360.dp && change.bottom - change.top >= 47.5.dp)
        assertTrue("$text $change", text.right <= change.left || text.bottom <= change.top)
        assertTrue("seen", !FirstRunHints.isUnseen(context, FILE_PREVIEW_HAND))

        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag("picked-file-preview").performClick()
        rule.waitUntil(20_000) { rule.onAllNodesWithText(context.getString(R.string.orgp_page_of, 1, 1)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(context.getString(R.string.orgp_page_of, 1, 1)).assertIsDisplayed()
        assertEquals("the hand is over once the card was tapped", 0, count(FILE_PREVIEW_HAND_TAG))
    }

    @Test fun theHandGoesByItselfAndDoesNotComeBack() {
        show()
        rule.mainClock.advanceTimeBy(60_000)
        rule.waitForIdle()
        assertEquals(0, count(FILE_PREVIEW_HAND_TAG))
        rule.onNodeWithText(words, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun aFileThatCannotBeShownIsNotAButton() {
        show(name = "Notes.docx")
        assertEquals(0, count("picked-file-preview"))
        assertEquals(0, count(FILE_PREVIEW_HAND_TAG))
    }
}
