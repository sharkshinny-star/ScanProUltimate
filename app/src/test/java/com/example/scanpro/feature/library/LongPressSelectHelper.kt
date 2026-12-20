package com.example.scanpro.feature.library

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput

/** A long-press on a card opens the preview card; "Select" in it starts multi-select with that document. */
internal fun ComposeTestRule.selectViaSheet(card: SemanticsNodeInteraction) {
    card.performTouchInput { longClick() }
    onNodeWithTag(docPreviewActionTag("select")).performClick()
    waitForIdle()
}
