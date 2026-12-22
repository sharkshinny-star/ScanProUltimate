package com.example.scanpro.feature.tools.kept

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

/** Where the open editor's unfinished work is kept. */
internal class WorkKeeping(
    val store: KeptWorkStore,
    val id: String,
    val kind: KeptKind,
    val tool: String,
    val uri: String,
    val name: String?
) {
    /** Writes the work as it stands now; false when there is nothing to keep. Set by [KeepWork]. */
    var flush: () -> Boolean = { false }
        internal set

    /** False while the editor still reads its file, so it cannot say yet what was changed. */
    var ready: Boolean = false
        internal set
}

/** Null while nothing may be kept: a protected PDF, or an editor shown outside the Tools tab. */
internal val LocalWorkKeeping = compositionLocalOf<WorkKeeping?> { null }

/** How long after the last change the work is written: typing does not write a file for every letter. */
private const val KEEP_MS = 500L

/**
 * Keeps the open editor's work on the phone while it changes: [draft] is written [KEEP_MS] after the last change of [keys],
 * and at once when the app goes to the background or the editor leaves the screen. A null draft means nothing is changed.
 */
@Composable
internal fun KeepWork(vararg keys: Any?, ready: Boolean = true, draft: () -> WorkDraft?) {
    val keeping = LocalWorkKeeping.current ?: return
    val latest by rememberUpdatedState(draft)
    val readyNow by rememberUpdatedState(ready)
    val write = {
        if (!readyNow) false
        else latest().let { work ->
            keeping.store.put(keeping.id, keeping.kind, keeping.tool, keeping.uri, keeping.name, work)
            work != null
        }
    }
    LaunchedEffect(keeping, ready, *keys) {
        delay(KEEP_MS)
        write()
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(keeping, lifecycle) {
        keeping.flush = write
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) write() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); write() }
    }
    SideEffect { keeping.ready = ready }
}
