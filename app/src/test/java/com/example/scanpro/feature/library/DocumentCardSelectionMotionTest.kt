package com.example.scanpro.feature.library

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.compose.ui.unit.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A selected document card settles in a little (visual scale only) and keeps its layout size, in the list and the grid. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class DocumentCardSelectionMotionTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private val doc = DocumentSummary(
        id = "d1", title = "Lease agreement", createdAt = 1L, updatedAt = 1L, pdfPath = "", pageCount = 2,
        coverPath = null, sizeBytes = 1000L,
    )

    @Test fun targetScaleOnlyWhenSelectedAndMotionIsOn() {
        assertEquals(SELECTED_CARD_SCALE, selectedCardScaleTarget(selected = true, motionEnabled = true), 0f)
        assertEquals(1f, selectedCardScaleTarget(selected = true, motionEnabled = false), 0f)
        assertEquals(1f, selectedCardScaleTarget(selected = false, motionEnabled = true), 0f)
        assertTrue("a gentle change, not a jump", SELECTED_CARD_SCALE in 0.95f..0.999f)
    }

    @Test fun selectingKeepsTheLayoutSizeOfBothCards() {
        var selected by androidx.compose.runtime.mutableStateOf(false)
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                Column {
                    androidx.compose.foundation.layout.Box(Modifier.testTag("list")) {
                        DocumentListCard(doc, selected = selected, onClick = {}, onLongClick = {}, menu = null)
                    }
                    androidx.compose.foundation.layout.Box(Modifier.testTag("grid")) {
                        DocumentGridCard(doc, selected = selected, onClick = {}, onLongClick = {}, menu = null)
                    }
                }
            }
        }
        compose.waitForIdle()
        val before = listOf("list", "grid").associateWith { compose.onNodeWithTag(it).getUnclippedBoundsInRoot() }
        before.values.forEach { assertTrue("a bounded card width", it.width <= 360.dp && it.width > 0.dp) }
        compose.onNodeWithTag("list").assertHeightIsAtLeast(48.dp)
        compose.runOnIdle { selected = true }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        listOf("list", "grid").forEach { tag ->
            val after = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertEquals("$tag keeps its width", before.getValue(tag).width.value, after.width.value, 0.5f)
            assertEquals("$tag keeps its height", before.getValue(tag).height.value, after.height.value, 0.5f)
        }
    }
}
