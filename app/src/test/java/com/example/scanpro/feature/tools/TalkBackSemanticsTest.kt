package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.feature.library.DocumentGridCard
import com.example.scanpro.feature.library.DocumentListCard
import com.example.scanpro.feature.tools.edit.AnnotateTool
import com.example.scanpro.feature.tools.edit.AnnotateUiState
import com.example.scanpro.feature.tools.edit.OptionsRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R257: what TalkBack announces for controls on the main screens. Document cards are buttons that report whether they are
 * selected; the Annotate colour and width choices are radio buttons with a 48 dp touch target.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class TalkBackSemanticsTest {
    @get:Rule val rule = createComposeRule()

    private val doc = DocumentSummary("d1", "Invoice", 0L, 0L, "", 2, null, 1000L)

    private fun role(r: Role) = SemanticsMatcher("role $r") { it.config.getOrNull(SemanticsProperties.Role) == r }
    private fun selectedIs(v: Boolean) = SemanticsMatcher("selected=$v") { it.config.getOrNull(SemanticsProperties.Selected) == v }

    @Test
    fun documentCardsAreButtonsThatReportSelection() {
        rule.setContent {
            MaterialTheme {
                Box(Modifier.width(340.dp)) { DocumentListCard(doc, selected = true, onClick = {}, onLongClick = {}) }
            }
        }
        rule.onNode(hasClickAction() and role(Role.Button) and selectedIs(true)).assertExists()
    }

    @Test
    fun gridDocumentCardIsAButtonThatReportsItIsNotSelected() {
        rule.setContent {
            MaterialTheme {
                Box(Modifier.width(170.dp)) { DocumentGridCard(doc, selected = false, onClick = {}, onLongClick = {}) }
            }
        }
        rule.onNode(hasClickAction() and role(Role.Button) and selectedIs(false)).assertExists()
    }

    @Test
    fun annotateColourAndWidthChoicesAreRadioButtonsWithA48dpTarget() {
        rule.setContent {
            MaterialTheme { Box(Modifier.requiredWidth(640.dp)) { OptionsRow(AnnotateUiState(tool = AnnotateTool.PEN), {}, {}, {}, {}) } }
        }
        val radios = rule.onAllNodes(role(Role.RadioButton))
        val count = radios.fetchSemanticsNodes().size
        assertTrue("colour and width choices found: $count", count == 9)
        for (i in 0 until count) radios[i].assertTouchHeightIsEqualTo(48.dp).assertTouchWidthIsEqualTo(48.dp)
        val chosen = rule.onAllNodes(role(Role.RadioButton) and selectedIs(true)).fetchSemanticsNodes().size
        assertEquals("one colour and one width are selected", 2, chosen)
    }
}
