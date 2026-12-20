package com.example.scanpro.feature.tools.pages

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Predictive back: the back gesture with unapplied organiser edits still asks before closing. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class OrganizerPredictiveBackTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun text(@StringRes id: Int): String = ApplicationProvider.getApplicationContext<Application>().getString(id)

    private fun show(closed: () -> Unit) {
        val missing = File(ApplicationProvider.getApplicationContext<Application>().cacheDir, "no-such-dir/missing.pdf")
        rule.setContent {
            MaterialTheme { PdfPageOrganizerSheet(uri = Uri.fromFile(missing), mode = "organize", onClose = closed, onApply = { _, _, _ -> }, onOpenTool = null) }
        }
        rule.waitUntil(5_000) {
            rule.onAllNodes(hasContentDescription(text(R.string.common_more)) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }

    private fun asking() = rule.onAllNodes(hasText(text(R.string.doc_discard_edits_title))).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun backWithUnsavedEditsAsksAndDoesNotClose() {
        var closes = 0
        show { closes++ }
        rule.onNode(hasContentDescription(text(R.string.common_more)) and hasClickAction()).performClick()
        rule.onNode(hasText(text(R.string.tools_organizer_rotate_all)) and hasClickAction()).performClick()
        rule.waitForIdle()
        back()
        assertTrue(asking())
        assertEquals(0, closes)
        rule.onNode(hasText(text(R.string.decision_discard_changes)) and hasClickAction()).performClick()
        rule.waitForIdle()
        assertEquals(1, closes)
    }

    @Test
    fun backWithNoEditsClosesWithoutAsking() {
        var closes = 0
        show { closes++ }
        back()
        assertEquals(false, asking())
    }
}
