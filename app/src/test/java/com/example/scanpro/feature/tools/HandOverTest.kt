package com.example.scanpro.feature.tools

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.ui.LocalUnsavedWork
import com.example.scanpro.core.ui.UnsavedWorkRegistry
import com.example.scanpro.core.ui.rememberLeaveGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val EN = "w360dp-h640dp-xxhdpi"
private const val TA = "ta-w360dp-h640dp-xxhdpi"

/** R368 (b, c): what waits for a save opens on the saved PDF, and with two changed editors Save works from the top one down. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = EN)
class HandOverTest {
    @get:Rule val rule = createComposeRule()
    private val registry = UnsavedWorkRegistry()
    private val saves = mutableListOf<String>()
    private var topOpen by mutableStateOf(true)
    private var underChanged by mutableStateOf(true)
    private var saving by mutableStateOf<SavingOnTop?>(null)
    private var asked by mutableStateOf(true)
    private var busy = false

    @Test fun onlyTheWaitingPlaceIsFilledWithTheSavedFile() {
        val saved = Uri.parse("file:///out/Report.pdf")
        assertEquals(listOf("extract", "file:///out/Report.pdf"), handOverOn(listOf("extract", ON_SAVED_RESULT), saved))
        val other = listOf("merge", "content://a", "content://b")
        assertEquals(other, handOverOn(other, saved))
    }

    @Composable private fun Editor(name: String, changed: () -> Boolean, onSaved: () -> Unit) {
        rememberLeaveGuard(changed, onLeave = {}, onSave = { saves += name; onSaved() })
    }

    /** As the Tools screen does it: an editor over another one, and the question. */
    private fun show() {
        rule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalUnsavedWork provides registry) {
                    Editor("under", { underChanged }) {}
                    if (topOpen) Editor("top", { true }) { topOpen = false }
                }
                if (asked) HandOverQuestion(
                    registry,
                    onSave = { top -> asked = false; saving = SavingOnTop(top, registry.open - top); top.onSave?.invoke() },
                    onDiscard = {}, onKeepEditing = {}
                )
                AskAboutTheRest(saving, registry, { busy }) { saving = null; asked = true }
            }
        }
        rule.waitForIdle()
    }

    private fun save() { rule.onNodeWithTag("decision_save").performClick(); rule.waitForIdle() }
    private fun question() = rule.onAllNodes(hasTestTag("decision_save")).fetchSemanticsNodes().isNotEmpty()

    @Test fun saveWithTwoChangedEditorsSavesTheTopOneThenAsksAboutTheOther() {
        show()
        save()
        assertEquals(listOf("top"), saves)
        rule.waitUntil(5_000) { question() }
        save()
        assertEquals(listOf("top", "under"), saves)
    }

    @Test fun nothingIsAskedWhenTheOtherHasNoChanges() {
        underChanged = false
        show(); save()
        rule.mainClock.advanceTimeBy(6_000); rule.waitForIdle()
        assertTrue(!question())
    }

    @Test fun whileTheSaveRunsItsResultIsWaitedFor() {
        busy = true
        show(); save()
        rule.mainClock.advanceTimeBy(6_000); rule.waitForIdle()
        assertTrue(!question())
        assertEquals(listOf("top"), saves)
    }

    private fun fits() {
        show()
        for (tag in listOf("decision_save", "decision_keep", "decision_discard")) {
            val b = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag at $b", b.bottom - b.top >= 47.5.dp && b.left >= 0.dp && b.right <= 360.5.dp && b.top >= 0.dp && b.bottom <= 640.5.dp)
        }
    }

    @Test fun fitsEnglish1() = fits()
    @Config(fontScale = 2f) @Test fun fitsEnglish2() = fits()
    @Config(qualifiers = TA) @Test fun fitsTamil1() = fits()
    @Config(qualifiers = TA, fontScale = 2f) @Test fun fitsTamil2() = fits()
}
