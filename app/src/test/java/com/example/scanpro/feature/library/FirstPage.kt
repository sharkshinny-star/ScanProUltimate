package com.example.scanpro.feature.library

import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeTestRule
import kotlin.coroutines.ContinuationInterceptor

/**
 * Waits until the Files list has its first page (the loading outline shows only after a moment, so its absence proves
 * nothing). Paging hands its pages over on Compose's shared UI dispatcher, one object for the whole test run: when a test
 * ends with a hand-over still posted, Robolectric empties the main thread's queue, the dispatcher goes on waiting for
 * it, and no list of any later test ever loads. So the dispatcher's own callback is run here, as the lost post would have.
 */
internal fun ComposeTestRule.awaitFirstPage() = waitUntil(10_000) {
    runUiDispatcher()
    onAllNodes(hasTestTag(LIBRARY_LOADING_TAG)).fetchSemanticsNodes().isEmpty()
}

private fun runUiDispatcher() {
    val dispatcher = AndroidUiDispatcher.Main[ContinuationInterceptor] as AndroidUiDispatcher
    val callback = AndroidUiDispatcher::class.java.getDeclaredField("dispatchCallback").apply { isAccessible = true }.get(dispatcher)
    (callback as Runnable).run()
}
