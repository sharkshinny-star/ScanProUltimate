package com.example.scanpro.feature.tools.kept

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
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

/** The "Continue editing" card and its questions at 360×640 dp, normal and double text, English and Tamil. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class KeptWorkCardLayoutTest(private val language: String, private val scale: Float) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} x{1}")
        fun cases() = listOf("en", "ta").flatMap { l -> listOf(1f, 2f).map { arrayOf<Any>(l, it) } }
    }

    @get:Rule val rule = createComposeRule()

    private fun work(i: Int) = KeptWork("w$i", KeptKind.EDIT, "edit_pdf", "content://x/$i", if (i == 2) null else "Quarterly report for the residents' association $i.pdf", i + 1, 100L - i, null)

    private fun show(content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("+$language")
        RuntimeEnvironment.setFontScale(scale)
        rule.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { content() } }
        rule.waitForIdle()
    }

    private fun shot(name: String, tag: String) {
        val dir = System.getenv("SCANPRO_SHOTS") ?: return
        // A sheet is a window of its own, which captureToImage does not reach: its view is drawn instead.
        val sheet = org.robolectric.shadows.ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView
        val picture = if (sheet == null) rule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        else rule.runOnUiThread<android.graphics.Bitmap> {
            android.graphics.Bitmap.createBitmap(sheet.width, sheet.height, android.graphics.Bitmap.Config.ARGB_8888).also { sheet.draw(android.graphics.Canvas(it)) }
        }
        File(dir, "kept_${name}_${language}_$scale.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** A sheet taller than the screen (double text) scrolls: each of its buttons can be brought into view whole. */
    private fun inside(vararg tags: String, scrolls: Boolean = false) = tags.forEach { tag ->
        if (scrolls && scale > 1f) { rule.onNodeWithTag(tag).performScrollTo(); rule.waitForIdle() }
        val b = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        assertTrue("$tag $b is at least 48 dp high", b.bottom - b.top >= 47.5.dp)
        assertTrue("$tag $b is inside the screen", b.left >= 0.dp && b.right <= 360.5.dp && b.top >= 0.dp && b.bottom <= 640.5.dp)
    }

    @Test fun theCardIsSmallAndItsButtonsWork() {
        var went = ""
        show { Box(Modifier.fillMaxWidth().padding(16.dp)) { KeptWorkCard(listOf(work(0)), { went = "continue ${it.id}" }, { went = "remove ${it.id}" }) } }
        inside(KEPT_CONTINUE_TAG, KEPT_REMOVE_TAG)
        val card = rule.onNodeWithTag(KEPT_CARD_TAG).getUnclippedBoundsInRoot()
        assertTrue("one small card: $card", card.bottom - card.top <= if (scale == 1f) 170.dp else 420.dp)
        shot("card", KEPT_CARD_TAG)
        rule.onNodeWithTag(KEPT_CONTINUE_TAG).performClick(); assertEquals("continue w0", went)
        rule.onNodeWithTag(KEPT_REMOVE_TAG).performClick(); assertEquals("remove w0", went)
    }

    @Test fun aPrivateNameIsNowhere() {
        val hidden = work(0).copy(isPrivate = true)
        val named = androidx.compose.ui.test.hasText("Quarterly", substring = true)
        val what = androidx.compose.runtime.mutableIntStateOf(0)
        show {
            when (what.intValue) {
                0 -> KeptWorkCard(listOf(hidden), {}, {})
                1 -> RemoveKeptSheet(hidden, {}, {})
                2 -> OriginalMissingSheet(hidden, OriginalState.GONE, {}, {}, {}, {}, {})
                3 -> OriginalMissingSheet(hidden, OriginalState.CHANGED, {}, {}, {}, {}, {})
                else -> TooManyKeptSheet(hidden, {}, {})
            }
        }
        val words = RuntimeEnvironment.getApplication().createConfigurationContext(RuntimeEnvironment.getApplication().resources.configuration).getString(com.example.scanpro.R.string.kept_private_name)
        for (i in 0..4) {
            what.intValue = i; rule.waitForIdle()
            assertEquals("name shown in $i", 0, rule.onAllNodes(named).fetchSemanticsNodes().size)
            assertTrue("said in $i", rule.onAllNodes(androidx.compose.ui.test.hasText(words, substring = true, ignoreCase = true)).fetchSemanticsNodes().isNotEmpty())
        }
    }

    @Test fun moreThanOneShowsTheNewestAndTheOthersOnRequest() {
        show { Box(Modifier.fillMaxWidth().padding(16.dp)) { KeptWorkCard(listOf(work(0), work(1)), {}, {}) } }
        inside(KEPT_CONTINUE_TAG, KEPT_ALL_TAG)
        rule.onNodeWithTag(KEPT_ALL_TAG).performClick(); rule.waitForIdle()
        assertEquals(2, rule.onAllNodes(hasTestTag(KEPT_CONTINUE_TAG)).fetchSemanticsNodes().size)
        shot("all", KEPT_CARD_TAG)
    }

    @Test fun theRemoveQuestion() {
        show { RemoveKeptSheet(work(0), {}, {}) }
        shot("remove", "decision_title"); inside("kept_keep", "kept_remove_confirm", scrolls = true)
    }

    @Test fun theMissingOriginal() {
        show { OriginalMissingSheet(work(0), OriginalState.GONE, {}, {}, {}, {}, {}) }
        shot("gone", "decision_title"); inside("kept_use_copy", "kept_choose_again", "kept_remove_gone", scrolls = true)
    }

    @Test fun tooMany() {
        show { TooManyKeptSheet(work(4), {}, {}) }
        shot("many", "decision_title"); inside("kept_keep_all", "kept_remove_oldest", scrolls = true)
    }

    @Test fun theLeaveQuestion() {
        show {
            androidx.compose.runtime.CompositionLocalProvider(com.example.scanpro.core.ui.LocalEditedFile provides com.example.scanpro.core.ui.EditedFile("Report.pdf", canBeKept = false)) {
                com.example.scanpro.core.ui.UnsavedChangesSheet(body = com.example.scanpro.core.ui.unsavedBody(2), onDiscard = {}, onKeepEditing = {}, onSave = {})
            }
        }
        shot("leave", "decision_title"); inside("decision_save", "decision_keep", "decision_discard", scrolls = true)
    }

    /** Home's line (F1048): never more than one slim line, whatever the name, the language or the text size. */
    @Test fun homesLineIsOneSlimLine() {
        var went = 0
        show { Box(Modifier.fillMaxWidth().padding(16.dp)) { KeptHomeRow(work(0), onClick = { went++ }) } }
        inside(KEPT_HOME_TAG)
        val row = rule.onNodeWithTag(KEPT_HOME_TAG).getUnclippedBoundsInRoot()
        assertTrue("slim: $row", row.bottom - row.top <= if (scale == 1f) 49.dp else 76.dp)
        shot("home", KEPT_HOME_TAG)
        rule.onNodeWithTag(KEPT_HOME_TAG).performClick(); assertEquals(1, went)
    }
}
