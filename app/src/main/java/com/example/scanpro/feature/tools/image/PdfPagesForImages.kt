package com.example.scanpro.feature.tools.image

import com.example.scanpro.core.designsystem.barTonalElevation
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.core.ui.rememberPdfPreviewSession
import com.example.scanpro.feature.tools.WORKING_COPY_DIR
import com.example.scanpro.feature.tools.edit.PageSetSaver
import com.example.scanpro.feature.tools.edit.PasswordPurpose
import com.example.scanpro.feature.tools.edit.SourcePasswordDialog
import com.example.scanpro.feature.tools.edit.SourcePasswordRequest
import com.example.scanpro.feature.tools.pages.PageRangePicker
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.PdfToolsEngine
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.scanpro.core.designsystem.MainButton
import com.example.scanpro.core.designsystem.bottomBarPadding

/** How sharp a PDF page is drawn when it joins the pictures, and its longest side at most, in pixels. */
internal const val PDF_PAGE_DPI = 220
internal const val PDF_PAGE_MAX_SIDE = 3_000

/** The width in pixels a page of [widthPt] by [heightPt] points is drawn at: [PDF_PAGE_DPI], within [PDF_PAGE_MAX_SIDE]. */
internal fun pdfPagePixelWidth(widthPt: Int, heightPt: Int): Int {
    val longest = maxOf(widthPt, heightPt).coerceAtLeast(1)
    val scale = minOf(PDF_PAGE_DPI / 72f, PDF_PAGE_MAX_SIDE.toFloat() / longest)
    return (widthPt * scale).toInt().coerceAtLeast(1)
}

/** Draws [pages] (0-based) of [session] as pictures in [dir], in order. A page that cannot be drawn is left out. */
internal suspend fun drawPdfPages(session: PdfPreviewSession, pages: List<Int>, dir: File): List<Pair<Int, File>> =
    withContext(BackgroundWork.tools) {
        val drawn = mutableListOf<Pair<Int, File>>()
        try {
            for (page in pages) {
                val size = session.pageSizePoints(page) ?: continue
                val bitmap = session.render(page, pdfPagePixelWidth(size.first, size.second)) ?: continue
                val file = File(dir, "pdf_page_${UUID.randomUUID()}.jpg")
                drawn += page to file
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                kotlinx.coroutines.yield()
            }
        } catch (stopped: Throwable) {
            drawn.forEach { it.second.delete() }
            throw stopped
        }
        drawn
    }

/** What opening the chosen PDF came to. */
internal sealed interface PickedPdf {
    data object Opening : PickedPdf
    data class Locked(val wrong: Boolean) : PickedPdf
    data object Unreadable : PickedPdf
    /** [copy] is the unlocked copy of a protected file; it is deleted when the page closes. */
    data class Open(val uri: Uri, val copy: File? = null) : PickedPdf
    /** [open] can be read, but the PDF forbids copying: its permissions password is asked for first, as the converting tools do (F908). */
    data class Limited(val open: Open, val wrong: Boolean) : PickedPdf
}

/** [open] when the PDF at [uri], opened with [password], lets its pages be copied; else the question for its permissions password. */
internal suspend fun allowed(context: Context, uri: Uri, open: PickedPdf.Open, password: String?): PickedPdf =
    if (withContext(Dispatchers.IO) { PdfSecurity.limits(context, uri, password) }.canCopy) open else PickedPdf.Limited(open, wrong = false)

/**
 * Pages from a PDF for Images to PDF: asks for the password of a protected file, and for the permissions password of one that
 * forbids copying its pages, then shows its pages (all chosen) so
 * only the wanted ones are added; a file of one page is added at once. [onPages] gets pictures drawn in the folder [dirFor]
 * gives, which is told whether the PDF is a protected one: its pages and its unlocked copy never go where work is kept.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PdfPagesForImages(uri: Uri, name: String, dirFor: (locked: Boolean) -> File, onDismiss: () -> Unit, onPages: (pages: List<Pair<Int, File>>, locked: Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember(uri) { mutableStateOf<PickedPdf>(PickedPdf.Opening) }
    var attempt by remember(uri) { mutableIntStateOf(0) }
    LaunchedEffect(uri) {
        if (state == PickedPdf.Opening) state = if (PdfToolsEngine.needsOpenPassword(context, uri)) PickedPdf.Locked(false) else allowed(context, uri, PickedPdf.Open(uri), null)
    }
    val now = state
    val held = ((now as? PickedPdf.Limited)?.open ?: now as? PickedPdf.Open)?.copy
    DisposableEffect(held) { onDispose { held?.let { copy -> BackgroundWork.closeInBackground { copy.delete() } } } }
    val session by rememberPdfPreviewSession((now as? PickedPdf.Open)?.uri) { state = PickedPdf.Unreadable }
    val pages = session?.pageCount ?: 0
    // Every page until the person chooses.
    var chosen by rememberSaveable(uri, stateSaver = PageSetSaver) { mutableStateOf<Set<Int>>(emptySet()) }
    var choosing by rememberSaveable(uri) { mutableStateOf(false) }
    var drawing by remember { mutableStateOf(false) }
    val add: (List<Int>) -> Unit = { list ->
        val open = session
        val locked = (state as? PickedPdf.Open)?.copy != null
        if (open != null && !drawing) {
            drawing = true
            scope.launch {
                val drawn = try {
                    drawPdfPages(open, list, dirFor(locked))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    emptyList()
                }
                drawing = false
                if (drawn.isEmpty()) state = PickedPdf.Unreadable else onPages(drawn, locked)
            }
        }
    }
    LaunchedEffect(session) { if (pages == 1) add(listOf(0)) }

    when (now) {
        is PickedPdf.Locked -> SourcePasswordDialog(
            request = SourcePasswordRequest(name, now.wrong, attempt, PasswordPurpose.INSERT),
            onDismiss = onDismiss,
            onConfirm = { password ->
                state = PickedPdf.Opening
                attempt++
                scope.launch {
                    // Emptied at the next start, so the copy is gone even when the app is ended while the pages are chosen.
                    val copy = File(File(context.cacheDir, WORKING_COPY_DIR), "unlocked_${UUID.randomUUID()}.pdf")
                    state = try {
                        withContext(Dispatchers.IO) { copy.parentFile?.mkdirs() }
                        if (PdfToolsEngine.decryptCopy(context, uri, password, copy)) allowed(context, uri, PickedPdf.Open(Uri.fromFile(copy), copy), password) else PickedPdf.Locked(true)
                    } catch (cancelled: CancellationException) {
                        copy.delete()
                        throw cancelled
                    } catch (_: Throwable) {
                        PickedPdf.Unreadable
                    }
                }
            }
        )
        is PickedPdf.Limited -> SourcePasswordDialog(
            request = SourcePasswordRequest(name, now.wrong, attempt, PasswordPurpose.COPY),
            onDismiss = onDismiss,
            onConfirm = { password ->
                attempt++
                scope.launch {
                    val right = withContext(Dispatchers.IO) { PdfSecurity.isPermissionsPassword(context, uri, password) }
                    state = if (right) now.open else PickedPdf.Limited(now.open, wrong = true)
                }
            }
        )
        PickedPdf.Unreadable -> AlertDialog(
            onDismissRequest = onDismiss,
            text = { Text(stringResource(R.string.edit_err_cannot_read)) },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) } }
        )
        else -> Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false)
        ) {
            val picked = if (choosing) chosen else (0 until pages).toSet()
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = { Text(stringResource(R.string.tools_add_more_pdf), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close)) } }
                    )
                },
                bottomBar = {
                    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp, tonalElevation = barTonalElevation()) {
                        MainButton(
                            onClick = { add(picked.sorted()) },
                            enabled = pages > 1 && picked.isNotEmpty() && !drawing,
                            modifier = Modifier.fillMaxWidth().bottomBarPadding().padding(horizontal = 16.dp, vertical = 10.dp).testTag("pdf_pages_add")
                        ) { Text(pluralStringResource(R.plurals.tools_add_more_pages_action, picked.size, picked.size)) }
                    }
                }
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                    if (pages <= 1 || drawing) FileLoadingAnimation(Modifier.padding(top = 80.dp), size = 96.dp)
                    else PageRangePicker(
                        pageCount = pages,
                        selected = picked,
                        onSelectedChange = { chosen = it; choosing = true },
                        modifier = Modifier.fillMaxSize(),
                        thumbnail = { page -> session?.render(page, 240) }
                    )
                }
            }
        }
    }
}
