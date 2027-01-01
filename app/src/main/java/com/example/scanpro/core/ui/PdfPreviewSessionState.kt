package com.example.scanpro.core.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import android.net.Uri
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.imaging.PdfPreviewSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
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
        // Held outside the coroutine that opens it: left meanwhile, that one's result is thrown away, and with it the only
        // reference to an open file and its copy (F962).
        var made: T? = null
        try {
            val opened = try {
                withContext(Dispatchers.IO) { open(key).also { made = it } }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
            if (opened == null) {
                failed()
                return@produceState
            }
            value = opened
            awaitCancellation()
        } finally {
            made?.let(BackgroundWork::closeInBackground)
        }
    }
}

/**
 * Draws a page of [uri] for a preview: waits until the file is open, then gives the page, or null when the file or the
 * page cannot be shown. A page list asks for its first pages at once, usually before the file has opened; asking the
 * session directly then gave nothing, and those pages stayed grey for good (Crop PDF pages, seen on a phone).
 */
@Composable
fun rememberPdfPageRender(uri: Uri?): suspend (index: Int, width: Int) -> Bitmap? {
    var failed by remember(uri) { mutableStateOf(false) }
    val session = rememberPdfPreviewSession(uri) { failed = true }
    return remember(uri, session) { { index, width -> awaitOpened(opened = { session.value }, failed = { failed })?.render(index, width) } }
}

/** The value of [opened] as soon as there is one, or null once [failed] says there will be none. Both read snapshot state. */
internal suspend fun <T : Any> awaitOpened(opened: () -> T?, failed: () -> Boolean): T? =
    snapshotFlow { opened() to failed() }.first { (value, gone) -> value != null || gone }.first
