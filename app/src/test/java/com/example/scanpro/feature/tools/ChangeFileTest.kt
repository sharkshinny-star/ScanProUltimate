package com.example.scanpro.feature.tools

import android.app.Application
import android.net.Uri
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** F789: the file a tool will change shows its picture, and Change leads to the tool's first page, asking when work would be lost. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class ChangeFileTest(private val scale: Float, private val language: String) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "font={0} {1}")
        fun params() = listOf(arrayOf<Any>(1f, "en"), arrayOf<Any>(2f, "en"), arrayOf<Any>(1f, "ta"), arrayOf<Any>(2f, "ta"))
    }

    @get:Rule val rule = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val log = mutableListOf<String>()

    private fun file(dir: String): Uri = Uri.fromFile(
        File(context.cacheDir, dir).apply { mkdirs() }.resolve("A rather long invoice name for March 2026.pdf").apply { writeBytes(ByteArray(2_000)) }
    )

    private fun show(unsaved: Boolean, fileStep: Boolean, dir: String = "plain", onPreview: (() -> Unit)? = null) {
        RuntimeEnvironment.setQualifiers("+$language")
        val uri = file(dir)
        rule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, scale),
                LocalReturnToFileStep provides if (fileStep) ({ log += "file step"; Unit }) else null
            ) {
                ScanProTheme {
                    ToolPage(title = "Tool", onClose = { log += "closed" }, actionLabel = "Go", onAction = {}, unsaved = unsaved, windowed = false) {
                        PickedFileRow(uri, onPreview = onPreview)
                        Text("options")
                    }
                }
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("picked-file-picture") or hasTestTag("picked-file-symbol"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size

    @Test fun changeGoesToTheFirstPageAndFitsTheRow() {
        show(unsaved = false, fileStep = true, onPreview = {})
        val b = rule.onNodeWithTag("picked-file-change").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val d = rule.density.density
        assertTrue("Change ${b.left / d}..${b.right / d}, ${b.height / d} tall", b.left >= 0f && b.right / d <= 360.5f && b.height / d >= 47.5f)
        rule.onNodeWithTag("picked-file-change").performClick()
        assertEquals(listOf("file step", "closed"), log)
    }

    @Test fun changeAsksWhenSomethingWasSetUpAndCloseLaterIsAPlainClose() {
        show(unsaved = true, fileStep = true)
        rule.onNodeWithTag("picked-file-change").performClick()
        rule.waitForIdle()
        assertEquals("nothing is left before the answer", emptyList<String>(), log)
        rule.onNodeWithTag("decision_keep").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription(context.getString(R.string.common_close)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("decision_discard").performClick()
        rule.waitForIdle()
        assertEquals("Close after a Change that was called off goes where Close goes", listOf("closed"), log)
    }

    @Test fun noChangeForAHandedOverFileAndNoPictureOfAnUnlockedCopy() {
        show(unsaved = false, fileStep = false, dir = WORKING_COPY_DIR)
        assertEquals(0, count("picked-file-change"))
        assertEquals(0, count("picked-file-picture"))
        assertEquals(1, count("picked-file-symbol"))
        rule.onNodeWithText("options").assertExists()
    }
}
