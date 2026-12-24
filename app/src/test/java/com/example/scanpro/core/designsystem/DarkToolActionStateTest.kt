package com.example.scanpro.core.designsystem

import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A switching tool in a dark editor bar, such as Curve, says whether it is on or off in the chosen language. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "hi-w411dp-h891dp-xxhdpi")
class DarkToolActionStateTest {
    @get:Rule val compose = createComposeRule()

    private fun stateOf(label: String): String? =
        compose.onNodeWithText(label).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    private fun show() = compose.setContent {
        Row {
            DarkToolAction(Icons.Default.Gesture, "A", highlighted = true) {}
            DarkToolAction(Icons.Default.Gesture, "B", highlighted = false) {}
            DarkToolAction(Icons.Default.Gesture, "C") {}
        }
    }

    @Test fun aToolThatIsOnSaysSoInHindi() {
        show()
        assertEquals("चालू", stateOf("A"))
    }

    @Test fun aToolThatIsOffSaysSoInHindi() {
        show()
        assertEquals("बंद", stateOf("B"))
    }

    @Test fun aPlainActionSaysNoState() {
        show()
        assertEquals(null, stateOf("C"))
    }
}
