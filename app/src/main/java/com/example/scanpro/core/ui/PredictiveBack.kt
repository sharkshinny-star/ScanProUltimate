package com.example.scanpro.core.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.CancellationException

/**
 * A back handler that takes part in the system back-swipe preview. [onBack] runs only when the gesture completes (or
 * back is pressed), never when it is cancelled, so a handler that asks "Discard changes?" still asks first.
 */
@Composable
fun PreviewedBackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val current by rememberUpdatedState(onBack)
    PredictiveBackHandler(enabled = enabled) { progress ->
        try {
            progress.collect { }
        } catch (e: CancellationException) {
            return@PredictiveBackHandler
        }
        current()
    }
}
