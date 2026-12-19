package com.example.scanpro.scanner

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.performClick
import com.example.scanpro.scanner.ui.REVIEW_ACTION_FILTERS_TAG
import com.example.scanpro.scanner.ui.REVIEW_EDITOR_DONE_TAG
import com.example.scanpro.scanner.ui.REVIEW_NEXT_BUTTON_TAG

/** Helpers for tests of the review's three steps (main review, Filters editor, Save step). */
internal fun ComposeContentTestRule.waitForReviewPage() {
    waitUntil(10_000) {
        val node = onAllNodes(hasTestTag(REVIEW_ACTION_FILTERS_TAG)).fetchSemanticsNodes().firstOrNull()
        node != null && SemanticsProperties.Disabled !in node.config
    }
    // The page is decoded a moment after the screen appears.
    waitForIdle()
}

/** Opens the Filters editor from the main review (waits for the page to be decoded first). */
internal fun ComposeContentTestRule.openReviewEditor() {
    waitForReviewPage()
    onNode(hasTestTag(REVIEW_ACTION_FILTERS_TAG)).performClick()
    waitForIdle()
    // The sliders appear once the photo is decoded.
    waitUntil(10_000) { onAllNodes(hasTestTag(com.example.scanpro.scanner.ui.REVIEW_SIDE_BRIGHTNESS_TAG)).fetchSemanticsNodes().isNotEmpty() }
}

internal fun ComposeContentTestRule.closeReviewEditor() {
    onNode(hasTestTag(REVIEW_EDITOR_DONE_TAG)).performClick()
    waitForIdle()
}

/** Goes from the main review to the Save step by the summary line above Save (name · folder · format). */
internal fun ComposeContentTestRule.openReviewSaveStep() {
    onNode(hasTestTag(REVIEW_NEXT_BUTTON_TAG)).performClick()
    waitForIdle()
}

/** The Retake button in the page-note sheet ("Retake page 2"), not the main review's Retake action. */
internal fun sheetRetake(@Suppress("UNUSED_PARAMETER") app: android.app.Application) =
    androidx.compose.ui.test.hasTestTag(com.example.scanpro.scanner.ui.REVIEW_NOTE_RETAKE_TAG)

/** Whether the top bar's Undo (or Redo) can be pressed now. */
internal fun ComposeContentTestRule.reviewBarButtonEnabled(tag: String): Boolean {
    val node = onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().firstOrNull() ?: return false
    return SemanticsProperties.Disabled !in node.config
}
