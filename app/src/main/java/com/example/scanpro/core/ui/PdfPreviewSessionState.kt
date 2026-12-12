package com.example.scanpro.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import android.net.Uri
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.imaging.PdfPreviewSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.Closeable

/**
 * The preview session for [uri], opened off the main thread and closed (also off the main thread) when the caller
 * leaves composition or [uri] changes. The value is null while opening, for a null [uri], and when the file cannot be
 * opened ([onFailed] is called then). A session whose open finishes after the caller has gone is closed at once.
 */
@Composable
fun rememberPdfPreviewSession(uri: Uri?, onFailed: () -> Unit = {}): State<PdfPreviewSession?> {
    val context = LocalContext.current
    return rememberOpenedCloseable(uri, onFailed) { PdfPreviewSession.open(context, it) }
}

/** The generic form of [rememberPdfPreviewSession] ([open] stands in for the PdfRenderer, which unit tests lack). */
@Composable
internal fun <K : Any, T : Closeable> rememberOpenedCloseable(key: K?, onFailed: () -> Unit, open: suspend (K) -> T): State<T?> {
    val failed by rememberUpdatedState(onFailed)
    return produceState<T?>(null, key) {
        // A new key must not keep showing the previous (by now closed) value.
        value = null
        if (key == null) return@produceState
        val opened = withContext(NonCancellable + Dispatchers.IO) {
            try {
                open(key)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
        }
        if (opened == null) {
            failed()
            return@produceState
        }
        if (!isActive) {
            BackgroundWork.closeInBackground(opened)
            return@produceState
        }
        value = opened
        awaitDispose { BackgroundWork.closeInBackground(opened) }
    }
}
