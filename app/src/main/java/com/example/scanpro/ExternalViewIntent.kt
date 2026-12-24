package com.example.scanpro

import android.net.Uri
import com.example.scanpro.core.util.MimeTypes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Acts on one file from another app, by `Intent.ACTION_VIEW` ("Open with", R95 (1)) or a single-file `ACTION_SEND`: a PDF is opened in the viewer without being copied into
 * the library (the viewer offers "Add to library"), an image goes to [onImportImages] (the scan review, F482). Anything [isAllowed] refuses
 * (`file://` URIs, ScanPro's own providers) is ignored, so another app cannot point ScanPro at its private files. Any
 * other kind of file goes to [onUnsupported]: a sender that says only "a file" is offered ScanPro for a spreadsheet too.
 */
internal fun dispatchExternalViewIntent(
    uri: Uri,
    isAllowed: (Uri) -> Boolean,
    typeOf: (Uri) -> String,
    onOpenPdf: (Uri) -> Unit,
    onImportImages: (List<Uri>) -> Unit,
    onUnsupported: () -> Unit
) {
    if (!isAllowed(uri)) return
    val type = typeOf(uri)
    when {
        type == MimeTypes.PDF -> onOpenPdf(uri)
        type.startsWith(MimeTypes.IMAGE_PREFIX) -> onImportImages(listOf(uri))
        else -> onUnsupported()
    }
}

/**
 * Asks [typeOf] for each of [uris] on [io] (each can be a call into the sending app's provider, which may be slow,
 * starting or hostile, and must not hold the main thread at launch), then runs [then] in this scope with the answers.
 */
internal fun CoroutineScope.resolveTypesThen(
    uris: List<Uri>,
    typeOf: (Uri) -> String,
    io: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
    then: ((Uri) -> String) -> Unit
): Job = launch {
    val known = withContext(io) { uris.distinct().associateWith { uri -> runCatching { typeOf(uri) }.getOrDefault("") } }
    then { uri -> known[uri].orEmpty() }
}
