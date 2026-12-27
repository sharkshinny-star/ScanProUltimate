package com.example.scanpro.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/** A short rest after each picture, so a long drag does not keep the preview thread flat out. */
private val LIVE_PICTURE_REST = 16.milliseconds

/**
 * What [draw] makes of [wanted], kept up with it while it changes: a slider's picture moves with the finger. One picture is
 * drawn at a time; when it is done the newest [wanted] is next and the ones in between are skipped. Waiting for a pause
 * first (a delay restarted by every step) showed nothing until the finger stopped: the owner's report on Adjust page.
 * The last picture stays up until the next one is there; [source] is what is drawn from, and a new one starts afresh.
 */
@Composable
internal fun <K, V> rememberLivePicture(source: Any?, wanted: K, draw: suspend (K) -> V?): State<V?> {
    val newest by rememberUpdatedState(wanted)
    val drawNow by rememberUpdatedState(draw)
    return produceState<V?>(initialValue = null, source) {
        snapshotFlow { newest }.collect {
            value = drawNow(it)
            delay(LIVE_PICTURE_REST)
        }
    }
}
