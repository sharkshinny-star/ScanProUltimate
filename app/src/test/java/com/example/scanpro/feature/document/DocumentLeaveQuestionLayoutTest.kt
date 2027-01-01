package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.model.WatermarkSize
import com.example.scanpro.model.WatermarkStyle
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

/** R368 (a), UI-3: the question over Book split at 360x640, text size 1 and 2, English and Tamil, and over the document watermark. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DocumentLeaveQuestionLayoutTest {
    @get:Rule val rule = createComposeRule()
    private fun text(id: Int) = ApplicationProvider.getApplicationContext<Application>().getString(id)

    private fun asks(content: @Composable () -> Unit, change: () -> Unit, close: () -> Unit) {
        rule.setContent { MaterialTheme { content() } }
        rule.waitForIdle()
        change(); rule.waitForIdle()
        close(); rule.waitForIdle()
        for (tag in listOf("decision_save", "decision_keep", "decision_discard")) {
            val b = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag at least 48 dp tall: $b", b.height >= 47.5.dp)
            assertTrue("$tag inside 360x640: $b", b.left >= 0.dp && b.right <= 360.5.dp && b.top >= 0.dp && b.bottom <= 640.5.dp)
        }
    }

    private fun bookSplit() = asks(
        { BookSplitEditor(Bitmap.createBitmap(600, 420, Bitmap.Config.ARGB_8888), false, 0.42f, {}, {}) },
        { rule.onNode(hasContentDescription(text(R.string.doc_split_position))).performSemanticsAction(SemanticsActions.SetProgress) { it(0.7f) } },
        { rule.onNodeWithTag("split-close").performClick() }
    )

    /**
     * The document watermark brings the same question. On a big screen only: under Robolectric a Material dialog with a text
     * field that is taller than the window never settles (BUILD_AND_TEST.md), so at 360x640 only the question itself is
     * measured, in [com.example.scanpro.core.ui.DecisionSheetLayoutTest].
     */
    @Config(sdk = [35], application = Application::class, qualifiers = "w800dp-h1200dp-xhdpi")
    @Test fun theWatermarkAsksOnceSomethingChanged() {
        var left = 0
        val saved = mutableListOf<WatermarkStyle>()
        rule.setContent { MaterialTheme { WatermarkDialog(onDismiss = { left++ }, onConfirm = { saved += it }) } }
        fun cancel() { rule.onNode(hasText(text(R.string.common_cancel)) and hasClickAction()).performClick(); rule.waitForIdle() }
        fun size(size: WatermarkSize) { rule.onNode(hasText(text(size.labelRes)) and hasClickAction()).performClick(); rule.waitForIdle() }
        fun choose(tag: String) { rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick); rule.waitForIdle() }
        cancel()
        assertEquals("nothing changed, nothing asked", 1, left)
        size(WatermarkSize.LARGE); size(WatermarkSize.MEDIUM); cancel()
        assertEquals("changed back", 2, left)
        size(WatermarkSize.LARGE); cancel()
        choose("decision_keep")
        assertEquals(2, left)
        cancel(); choose("decision_save")
        assertEquals(WatermarkSize.LARGE, saved.single().size)
        assertEquals(2, left)
        cancel(); choose("decision_discard")
        assertEquals(3, left)
    }

    @Config(sdk = [35], application = Application::class, qualifiers = "w800dp-h1200dp-xhdpi")
    @Test fun aLongWatermarkIsNotCutInTheMiddleOfAnEmoji() {
        val saved = mutableListOf<WatermarkStyle>()
        rule.setContent { MaterialTheme { WatermarkDialog(onDismiss = {}, onConfirm = { saved += it }) } }
        rule.onNode(hasSetTextAction()).performTextReplacement("x".repeat(79) + "\uD83D\uDE00" + "y")
        rule.onNode(hasText(text(R.string.common_apply)) and hasClickAction()).performClick()
        rule.waitForIdle()
        assertEquals("x".repeat(79), saved.single().text)
    }

    @Config(sdk = [35], application = Application::class, qualifiers = EN) @Test fun splitEnglish1() = bookSplit()
    @Config(sdk = [35], application = Application::class, qualifiers = EN, fontScale = 2f) @Test fun splitEnglish2() = bookSplit()
    @Config(sdk = [35], application = Application::class, qualifiers = TA) @Test fun splitTamil1() = bookSplit()
    @Config(sdk = [35], application = Application::class, qualifiers = TA, fontScale = 2f) @Test fun splitTamil2() = bookSplit()
}
