package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.scanpro.feature.tools.edit.HeaderFooterRoomRow
import com.example.scanpro.imaging.RoomMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The "Space for header/footer" row on a 360 dp phone: all four choices reachable, nothing wider than the screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class HeaderFooterRoomRowLayoutTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun fourChoicesFitAndAreTappable() {
        var picked = RoomMode.AUTO
        rule.setContent { MaterialTheme { HeaderFooterRoomRow(picked) { picked = it } } }
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue("row is ${root.width} px wide", root.width <= 360f * 3f + 1f)
        for (label in listOf("Auto", "Shrink page", "Add margin", "Overlay")) {
            rule.onNode(hasText(label)).assertExists().assertHeightIsAtLeast(32.dp)
        }
        rule.onNode(hasText("Overlay")).performClick()
        rule.waitForIdle()
        assertTrue(picked == RoomMode.OVERLAY)
    }

}
