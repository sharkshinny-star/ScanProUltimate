package com.example.scanpro.feature.document

import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import com.example.scanpro.core.speech.ReadAloudController
import com.example.scanpro.core.speech.ReadAloudState

/** R154: "Read aloud" / "Stop reading" chip of the Text tab. Speech starts only on a tap; see [ReadAloudController]. */
@Composable
internal fun ReadAloudChip(text: String, enabled: Boolean) {
    val context = LocalContext.current
    var state by remember { mutableStateOf(ReadAloudState.IDLE) }
    val reader = remember { ReadAloudController(context) { state = it } }
    DisposableEffect(reader) { onDispose { reader.shutdown() } }
    val listening = state == ReadAloudState.SPEAKING || state == ReadAloudState.STARTING
    AssistChip(
        onClick = { if (listening) reader.stop() else reader.speak(text) },
        enabled = enabled,
        label = { Text(stringResource(if (listening) R.string.doc_read_aloud_stop else R.string.doc_read_aloud)) },
        leadingIcon = {
            Icon(
                if (listening) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)
            )
        }
    )
    if (state == ReadAloudState.UNAVAILABLE || state == ReadAloudState.LANGUAGE_MISSING) {
        val message = stringResource(if (state == ReadAloudState.LANGUAGE_MISSING) R.string.doc_read_aloud_language else R.string.doc_read_aloud_unavailable)
        LaunchedEffect(state) {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            state = ReadAloudState.IDLE
        }
    }
}
