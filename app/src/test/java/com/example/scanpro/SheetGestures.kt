package com.example.scanpro

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe

/** Closes a bottom sheet the two ways that are not Back or a button, with real touches on the sheet's own window. */
internal class SheetGestures(private val compose: ComposeTestRule) {
    private fun window(shownText: String) = compose.onNode(isRoot() and hasAnyDescendant(hasText(shownText)))
    private fun top(shownText: String) = compose.onNode(hasText(shownText)).fetchSemanticsNode().boundsInRoot.center

    /** Drags the sheet from its line [shownText], which has to be near its top, down to the bottom of the screen. */
    fun swipeDown(shownText: String) {
        val from = top(shownText)
        window(shownText).performTouchInput { swipe(from, Offset(from.x, height - 1f), durationMillis = 200) }
        compose.waitForIdle()
    }

    /** Taps the dimmed screen above the sheet that shows [shownText]. */
    fun tapOutside(shownText: String) {
        val from = top(shownText)
        window(shownText).performTouchInput {
            val above = Offset(width / 2f, 40f)
            check(from.y > above.y * 3) { "the sheet leaves no room above it to tap" }
            down(above)
            up()
        }
        compose.waitForIdle()
    }
}
