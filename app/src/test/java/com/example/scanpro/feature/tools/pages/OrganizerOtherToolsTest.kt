package com.example.scanpro.feature.tools.pages

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** MERGE-TOOLS-2: the organiser's menu opens Remove blank pages and Crop pages on the same PDF. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class OrganizerOtherToolsTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun menuOpensBlankPagesAndCropPagesByToolId() {
        val opened = mutableListOf<String>()
        var menuOpen = true
        rule.setContent {
            MaterialTheme {
                OrganizerTopBar(
                    title = "Organise pages",
                    onClose = {},
                    canUndo = false,
                    onUndo = {},
                    menuEnabled = true,
                    menuOpen = menuOpen,
                    onMenuOpenChange = { menuOpen = it },
                    menu = { OrganizerOtherToolItems { opened += it } },
                    saveLabel = "Save (3)",
                    saveEnabled = true,
                    onSave = {}
                )
            }
        }
        rule.onNode(hasText("Remove blank pages") and hasClickAction()).assertHeightIsAtLeast(48.dp).performClick()
        rule.onNode(hasText("Crop PDF pages") and hasClickAction()).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("blank_pages", "crop_pdf"), opened)
    }

    @Test
    fun otherToolsAreToolIdsTheToolsScreenOpens() {
        assertEquals(listOf("blank_pages", "crop_pdf"), ORGANIZER_OTHER_TOOLS.map { it.first })
    }
}
