package com.example.scanpro

import android.net.Uri
import com.example.scanpro.core.util.MimeTypes

/**
 * Acts on one file from another app, by `Intent.ACTION_VIEW` ("Open with", R95 (1)) or a single-file `ACTION_SEND`: a PDF is opened in the viewer without being copied into
 * the library (the viewer offers "Add to library"), an image goes to [onImportImages] (the scan review, F482). Anything [isAllowed] refuses
 * (`file://` URIs, ScanPro's own providers) is ignored, so another app cannot point ScanPro at its private files.
 */
internal fun dispatchExternalViewIntent(
    uri: Uri,
    isAllowed: (Uri) -> Boolean,
    typeOf: (Uri) -> String,
    onOpenPdf: (Uri) -> Unit,
    onImportImages: (List<Uri>) -> Unit
) {
    if (!isAllowed(uri)) return
    val type = typeOf(uri)
    when {
        type == MimeTypes.PDF -> onOpenPdf(uri)
        type.startsWith(MimeTypes.IMAGE_PREFIX) -> onImportImages(listOf(uri))
    }
}
