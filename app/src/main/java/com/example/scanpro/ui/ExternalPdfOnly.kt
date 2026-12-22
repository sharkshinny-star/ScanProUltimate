package com.example.scanpro.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.example.scanpro.AppViewModel
import com.example.scanpro.R
import com.example.scanpro.feature.viewer.PdfViewerScreen
import com.example.scanpro.navigation.sharePdf
import com.example.scanpro.data.FilesAccessPrompts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The whole app while ScanPro was started just to show another app's PDF (F481): the viewer on its own, as other PDF
 * apps open a file, with no Home, tabs or first-run prompts built behind it. Back closes ScanPro ([onClose]), returning
 * to the file manager or the app that sent the PDF. "Add to library" ([onAddToLibrary], with the password the viewer was
 * unlocked with) opens the full app on the imported copy.
 */
@Composable
internal fun ExternalPdfOnly(
    request: AppViewModel.ExternalPdfViewRequest,
    onClose: () -> Unit,
    onAddToLibrary: (password: String?) -> Unit
) {
    val context = LocalContext.current
    val title = request.title.ifEmpty { stringResource(R.string.nav_pdf_document) }
    // One of the moments after which the "default PDF viewer" sheet may be offered on Home, as from the viewer route.
    // Off the main thread: on this start nothing else has read that settings file yet, so the first read loads it from
    // disk (audit 13). Nothing here waits for it; Home reads it only after "Add to library" has opened the full app.
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { FilesAccessPrompts.markPdfOpened(context) } }
    // The viewer's own Back handlers (search) are composed later and so come first.
    BackHandler { onClose() }
    // A new PDF sent meanwhile starts a fresh viewer: page, zoom and search belong to the old file.
    key(request.uri) {
        // Tells Android when this start has shown what it was made for, the first page (performance audit 2026-12-22,
        // finding 8): the system then logs "Fully drawn" with the time since the start, the figure to compare between
        // builds (`adb shell am start -W` with a PDF, or logcat tag ActivityTaskManager). Only here, not in the
        // viewer inside the app, where a time since the app was started would mean nothing. Android takes the first
        // report of an activity only, and it is made after the frame with the page has been drawn (the quick, softer
        // picture of it, when there is one: that is when reading can start).
        var firstPageShown by remember { mutableStateOf(false) }
        ReportDrawnWhen { firstPageShown }
        PdfViewerScreen(
            title = title,
            pdfUri = request.uri,
            onBack = onClose,
            onShare = { sharePdf(context, request.uri, title) },
            onAddToLibraryWithPassword = onAddToLibrary,
            onFirstPageShown = { firstPageShown = true }
        )
    }
}
