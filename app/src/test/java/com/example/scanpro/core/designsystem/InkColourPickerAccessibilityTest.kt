package com.example.scanpro.core.designsystem

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R63: the hexagon colour grid can be used with TalkBack: it says the chosen colour and steps through colours. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class InkColourPickerAccessibilityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun theGridSaysTheChosenColourAndItsActionsChangeIt() {
        var current by mutableStateOf(Color(0xFF123456))
        compose.setContent { HexPalette(selected = current, description = "Colour palette", onPick = { current = it }) }
        val grid = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Colour palette")), useUnmergedTree = true)
        assertEquals("Chosen colour #123456", grid.fetchSemanticsNode().config[SemanticsProperties.StateDescription])

        val actions = grid.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Next colour", "Previous colour"), actions.map { it.label })
        compose.runOnUiThread { actions[0].action() }
        val first = grid.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        assertNotEquals("Chosen colour #123456", first)

        compose.runOnUiThread { grid.fetchSemanticsNode().config[SemanticsActions.CustomActions][0].action() }
        val second = grid.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        assertNotEquals(first, second)

        compose.runOnUiThread { grid.fetchSemanticsNode().config[SemanticsActions.CustomActions][1].action() }
        assertEquals(first, grid.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
    }
}
