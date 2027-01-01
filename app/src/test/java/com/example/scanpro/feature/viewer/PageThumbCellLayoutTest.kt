package com.example.scanpro.feature.viewer

import com.example.scanpro.core.ui.PageThumbCell
import android.app.Application
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F571 follow-up: the viewer's page-strip thumbnails keep a 34 x 46 dp page but give it a 48 dp touch target. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class PageThumbCellLayoutTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun thumbnailCellsAre48dpTargetsAroundThe34x46Page() {
        rule.setContent {
            MaterialTheme {
                Row { for (i in 1..3) PageThumbCell("Page $i of 3", current = i == 2, thumb = null, onJump = {}) }
            }
        }
        val cells = rule.onAllNodes(hasClickAction())
        assertEquals(3, cells.fetchSemanticsNodes().size)
        for (i in 0 until 3) cells[i].assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
            .assertTouchWidthIsEqualTo(48.dp).assertTouchHeightIsEqualTo(48.dp)
        // Three cells side by side take exactly 3 x 48 dp: the strip does not grow sideways beyond that.
        val right = cells[2].fetchSemanticsNode().boundsInRoot.right
        val left = cells[0].fetchSemanticsNode().boundsInRoot.left
        val density = cells[0].fetchSemanticsNode().layoutInfo.density.density
        assertEquals(144f, (right - left) / density, 0.5f)
    }
}
