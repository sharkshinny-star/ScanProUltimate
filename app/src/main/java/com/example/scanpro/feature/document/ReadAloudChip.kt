package com.example.scanpro.feature.document

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Stop
import com.example.scanpro.core.designsystem.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import com.example.scanpro.core.speech.ReadAloudController
import com.example.scanpro.core.speech.ReadAloudState

/** The voice and what it is doing, held by the document screen; see [rememberReadAloud]. */
@Stable
internal class ReadAloudHolder(context: Context) {
    var state by mutableStateOf(ReadAloudState.IDLE)
    private val reader = ReadAloudController(context) { state = it }
    val listening get() = state == ReadAloudState.SPEAKING || state == ReadAloudState.STARTING

    fun speak(text: String) = reader.speak(text)
    fun stop() = reader.stop()
    fun shutdown() = reader.shutdown()
}

/**
 * Call it outside the Text tab's lazy list: a list item's effects end when it scrolls out of view, which stopped the
 * voice as soon as the user scrolled down to follow the text. The voice is shut down when [key] changes or the screen
 * leaves. The messages are shown from here too, so they are not lost while the chip is scrolled away.
 */
@Composable
internal fun rememberReadAloud(key: Any?): ReadAloudHolder {
    val context = LocalContext.current
    val holder = remember(key) { ReadAloudHolder(context) }
    DisposableEffect(holder) { onDispose { holder.shutdown() } }
    val unavailable = stringResource(R.string.doc_read_aloud_unavailable)
    val languageMissing = stringResource(R.string.doc_read_aloud_language)
    // Collected, not read in composition, which would recompose the whole screen at every change.
    LaunchedEffect(holder, unavailable, languageMissing) {
        snapshotFlow { holder.state }.collect { state ->
            val message = when (state) {
                ReadAloudState.UNAVAILABLE -> unavailable
                ReadAloudState.LANGUAGE_MISSING -> languageMissing
                else -> return@collect
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            holder.state = ReadAloudState.IDLE
        }
    }
    return holder
}

/** R154: "Read aloud" / "Stop reading" chip of the Text tab. Speech starts only on a tap; see [ReadAloudController]. */
@Composable
internal fun ReadAloudChip(text: String, enabled: Boolean, readAloud: ReadAloudHolder) {
    val listening = readAloud.listening
    AssistChip(
        onClick = { if (listening) readAloud.stop() else readAloud.speak(text) },
        enabled = enabled,
        label = { Text(stringResource(if (listening) R.string.doc_read_aloud_stop else R.string.doc_read_aloud)) },
        leadingIcon = {
            Icon(
                if (listening) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)
            )
        }
    )
}
