package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.OcrWord
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Edit text on a scan: a tap on the page while a line is being retyped never drops the typed words unasked. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi")
class EditTextDialogSwitchLineTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val folder = TemporaryFolder()
    private val page = ApplicationProvider.getApplicationContext<Application>().getString(R.string.a11y_page_preview)
    private val applied = mutableListOf<TextEdit>()
    private var words by mutableStateOf(listOf(OcrWord("First", 0.1f, 0.1f, 0.5f, 0.16f), OcrWord("Second", 0.1f, 0.7f, 0.5f, 0.76f)))

    @Before fun open() {
        val file = folder.newFile("page.jpg")
        val bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                EditTextDialog(file.path, words, onDismiss = {}, onApply = { applied += it })
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription(page).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tapLine(y: Float) {
        rule.onNodeWithContentDescription(page).performTouchInput { down(Offset(width * 0.3f, height * y)); up() }
        rule.waitForIdle()
    }
    private fun tapFirst() = tapLine(0.13f)
    private fun tapSecond() = tapLine(0.73f)
    private val field get() = rule.onNode(hasSetTextAction())
    private fun retypeFirst() { tapFirst(); field.assertTextContains("First"); field.performTextReplacement("new words") }
    private fun answer(tag: String) { rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }
    private fun assertNotAsked() = rule.onNodeWithTag("decision_title").assertDoesNotExist()

    @Test fun anUnchangedLineSwitchesAtOnce() {
        tapFirst()
        tapSecond()
        assertNotAsked()
        field.assertTextContains("Second")
    }

    @Test fun theSameLineAgainKeepsTheTypedWords() {
        retypeFirst()
        tapFirst()
        assertNotAsked()
        field.assertTextContains("new words")
    }

    @Test fun anotherLineAsksAndDiscardMovesOn() {
        retypeFirst()
        tapSecond()
        field.assertTextContains("new words")
        answer("decision_discard")
        assertNotAsked()
        field.assertTextContains("Second")
    }

    @Test fun keepEditingLeavesTheTypedWords() {
        retypeFirst()
        tapSecond()
        answer("decision_keep")
        assertNotAsked()
        field.assertTextContains("new words")
    }

    @Test fun saveReplacesTheLineBeingRetyped() {
        retypeFirst()
        tapSecond()
        answer("decision_save")
        assertEquals(listOf(TextEdit(0.1f, 0.1f, 0.5f, 0.16f, "new words")), applied)
    }

    /** F966: the page's text is read again while the line is being retyped, now with one line more above it. */
    @Test fun aNewReadingDoesNotMoveTheEditToAnotherLine() {
        retypeFirst()
        rule.runOnIdle { words = listOf(OcrWord("Header", 0.1f, 0.02f, 0.5f, 0.06f)) + words }
        rule.waitForIdle()
        field.assertTextContains("new words")
        tapSecond()
        answer("decision_save")
        assertEquals(listOf(TextEdit(0.1f, 0.1f, 0.5f, 0.16f, "new words")), applied)
    }
}
