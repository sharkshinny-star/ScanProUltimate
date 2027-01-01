package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.example.scanpro.feature.tools.FormSession
import com.example.scanpro.imaging.FormField
import com.example.scanpro.imaging.FormFieldKind
import com.example.scanpro.imaging.FormOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** firstuse-2: answer rows were one text line tall and touching, so a tap landed on the neighbouring answer. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h1000dp-xxhdpi")
class FormFillAnswerRowSizeTest {
    @get:Rule val rule = createComposeRule()

    private fun options(vararg names: String) = names.map { FormOption(it, it) }
    private val fields = listOf(
        FormField("size", "Size", FormFieldKind.RADIO, "", options = options("Small", "Medium", "Large")),
        FormField("agree", "I agree", FormFieldKind.CHECKBOX, ""),
        FormField("days", "Days", FormFieldKind.MULTI_CHOICE, "", options = options("Monday", "Tuesday", "Wednesday"))
    )
    private var session by mutableStateOf(FormSession(Uri.parse("file:///form.pdf"), fields, fields.associate { it.name to "" }))

    @Test fun everyAnswerRowIsAFullTouchTargetAndReportsItsOwnAnswer() {
        rule.setContent {
            MaterialTheme {
                FormFillDialog(
                    session, onValueChange = { name, value -> session = session.copy(values = session.values + (name to value)) },
                    onSave = { _, _, _ -> }, onClose = {}
                )
            }
        }

        for (answer in listOf("Small", "Medium", "Large", "I agree", "Monday", "Tuesday", "Wednesday")) {
            val row = rule.onNodeWithText(answer).assert(isAnswerRow)
            // The laid-out height, not the enlarged touch area: a neighbouring row takes the taps in that.
            val height = row.getUnclippedBoundsInRoot().height
            assertTrue("$answer is $height high", height in 47.9.dp..64.dp)
        }

        rule.onNodeWithText("Medium").performClick()
        rule.onNodeWithText("Tuesday").performClick()
        rule.waitForIdle()
        assertEquals(mapOf("size" to "Medium", "agree" to "", "days" to "Tuesday"), session.values)
    }

    private val isAnswerRow = SemanticsMatcher("is a radio button or checkbox row") {
        it.config.getOrNull(SemanticsProperties.Role) in setOf(Role.RadioButton, Role.Checkbox)
    }
}
