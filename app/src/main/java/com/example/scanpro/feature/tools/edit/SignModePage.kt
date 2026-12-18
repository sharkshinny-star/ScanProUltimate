package com.example.scanpro.feature.tools.edit

import android.graphics.Bitmap
import android.graphics.Typeface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.core.ui.SignaturePadDialog
import com.example.scanpro.core.ui.rememberPdfPreviewSession
import com.example.scanpro.core.ui.launchOrExplain
import com.example.scanpro.feature.tools.sign.SignPageSurface
import com.example.scanpro.feature.tools.sign.SignPdfViewModel
import com.example.scanpro.feature.tools.sign.SignTextDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val SIGN_MODE_TAG = "edit_sign_mode"
internal const val SIGN_TOOLS_TAG = "edit_sign_tools"
internal const val SIGN_BOTTOM_TAG = "edit_sign_bottom"
internal const val SIGN_PAGE_TAG = "edit_sign_page"
internal const val SIGN_SIZE_TAG = "edit_sign_size"

/** Page pictures in Sign mode are drawn this wide in pixels: sharp on a phone, light on memory. */
private const val SIGN_RENDER_WIDTH = 1100

/** The pages of the PDF Sign mode works on: how many there are and a picture of each. A test hands in its own. */
internal class SignPageSource(val pageCount: Int, val render: suspend (page: Int, width: Int) -> Bitmap?)

/**
 * Sign inside Edit PDF (W2-C): choose a signature (drawn, from the saved ones, typed or from a picture), your initials
 * or today's date, tap the page where it goes, then drag or resize it until Save. The stamps are written by the Sign
 * PDF tool's own engine when the mode is left or the file is saved, and Undo and Redo on the mode bar step through
 * placing, moving, resizing and removing. The page shown is the one the other modes showed ([pageIndex]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SignModePage(
    uri: Uri,
    draft: EditSignDraft,
    pageIndex: Int,
    onClose: () -> Unit,
    host: EditHost,
    /** Null: the PDF is opened for its page pictures; a test passes stand-ins (PdfRenderer does not render under Robolectric). */
    pages: SignPageSource? = null
) {
    val state by draft.state.collectAsStateWithLifecycle()
    val saved by draft.savedSignatures.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val source: SignPageSource? = pages ?: run {
        val opened by rememberPdfPreviewSession(uri)
        opened?.let { open -> remember(open) { SignPageSource(open.pageCount) { page, width -> withContext(Dispatchers.IO) { open.render(page, width) } } } }
    }
    val pageCount = source?.pageCount ?: 0
    val page = if (pageCount > 0) pageIndex.coerceIn(0, pageCount - 1) else 0
    LaunchedEffect(page, pageCount) { if (pageCount > 0) host.onPage(page) }
    val rendered by produceState<Pair<Int, Bitmap?>?>(null, source, page) {
        value = source?.let { page to runCatching { it.render(page, SIGN_RENDER_WIDTH) }.getOrNull() }
    }
    val bitmap = rendered?.takeIf { it.first == page }?.second
    val pageAspect = bitmap?.let { it.height.toFloat() / it.width } ?: 1.414f

    var padOpen by rememberSaveable { mutableStateOf(false) }
    var typeOpen by rememberSaveable { mutableStateOf(false) }
    var askInitials by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { picked -> if (picked != null) draft.addPicture(picked) }

    val selected = state.selected
    val chosen = state.placements.getOrNull(selected)
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize().testTag(SIGN_MODE_TAG), color = MaterialTheme.colorScheme.background) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = {
                            Text(stringResource(R.string.tools_card_edit_pdf), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close)) } }
                    )
                },
                bottomBar = {
                    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
                        Column(Modifier.fillMaxWidth().navigationBarsPadding().testTag(SIGN_BOTTOM_TAG)) {
                            // What to do next, in one or two lines: nothing chosen, a stamp waiting for its tap, or one placed.
                            Row(
                                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    stringResource(
                                        when {
                                            state.armed != null -> R.string.ep2_sign_hint_place
                                            chosen != null -> R.string.ep2_sign_hint_adjust
                                            state.placements.isNotEmpty() -> R.string.ep2_sign_hint_select
                                            else -> R.string.ep2_sign_hint_idle
                                        }
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (state.armed != null) {
                                    TextButton(onClick = draft::disarm, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.common_cancel)) }
                                }
                            }
                            if (chosen != null) {
                                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    val sizeName = stringResource(R.string.sign_size)
                                    Text(sizeName, style = MaterialTheme.typography.labelLarge, maxLines = 1, modifier = Modifier.padding(end = 8.dp))
                                    Slider(
                                        value = chosen.widthFraction,
                                        onValueChange = { draft.resize(selected, it, pageAspect) },
                                        onValueChangeFinished = draft::endChange,
                                        valueRange = SignPdfViewModel.MIN_WIDTH..SignPdfViewModel.MAX_WIDTH,
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag(SIGN_SIZE_TAG).semantics { contentDescription = sizeName }
                                    )
                                    TextButton(
                                        onClick = { draft.remove(selected) },
                                        modifier = Modifier.wrapContentWidth().heightIn(min = 48.dp)
                                    ) { Text(stringResource(R.string.sign_remove), maxLines = 1) }
                                }
                            }
                            if (pageCount > 1) {
                                Row(
                                    Modifier.fillMaxWidth().requiredHeight(48.dp).padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    IconButton(onClick = { host.onPage(page - 1) }, enabled = page > 0) {
                                        Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = stringResource(R.string.sign_previous_page))
                                    }
                                    Text(stringResource(R.string.sign_page_of, page + 1, pageCount), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                                    IconButton(onClick = { host.onPage(page + 1) }, enabled = page < pageCount - 1) {
                                        Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = stringResource(R.string.sign_next_page))
                                    }
                                }
                            }
                            // The five things to put on the page; the row scrolls sideways where they do not fit (Tamil, large text).
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testTag(SIGN_TOOLS_TAG),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SignToolButton(R.string.sign_add_signature, "edit_sign_signature") { padOpen = true }
                                SignToolButton(R.string.ep2_sign_type, "edit_sign_type") { typeOpen = true }
                                SignToolButton(R.string.r5_stamp_initials, "edit_sign_initials") { if (!draft.addInitials()) askInitials = true }
                                SignToolButton(R.string.r5_stamp_date, "edit_sign_date") { draft.addDate() }
                                SignToolButton(R.string.ep2_sign_picture, "edit_sign_picture") { picker.launchOrExplain(context, "image/*") }
                            }
                        }
                    }
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    host.bar(EditorUndo(state.undo.isNotEmpty(), state.redo.isNotEmpty(), draft::undo, draft::redo))
                    if (state.placements.isNotEmpty()) {
                        val onPages = state.placements.map { it.pageIndex }.distinct().size
                        Text(
                            stringResource(
                                R.string.edit_sign_summary,
                                pluralStringResource(R.plurals.edit_sign_stamps, state.placements.size, state.placements.size),
                                pluralStringResource(R.plurals.pdf_outcome_pages, onPages, onPages)
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).testTag(SIGN_PAGE_TAG), contentAlignment = Alignment.Center) {
                        when {
                            source == null || rendered == null -> FileLoadingAnimation()
                            bitmap == null -> Text(stringResource(R.string.annotate_err_preview), style = MaterialTheme.typography.bodyMedium)
                            else -> SignPageSurface(
                                image = bitmap,
                                page = page,
                                placements = state.placements,
                                selected = selected,
                                onBackground = { x, y -> if (!draft.place(page, x, y, pageAspect)) draft.select(-1) },
                                onSelect = draft::select,
                                onMove = { index, dx, dy -> draft.move(index, dx, dy, pageAspect) },
                                onDragStart = { draft.beginChange() },
                                onDragEnd = draft::endChange
                            )
                        }
                    }
                }
            }
        }
    }

    if (padOpen) {
        SignaturePadDialog(
            saved = saved,
            onUseSaved = { file -> draft.addSaved(file); padOpen = false },
            onDeleteSaved = draft::deleteSaved,
            onDismiss = { padOpen = false }
        ) { signature, keep ->
            draft.addDrawn(signature, keep)
            padOpen = false
        }
    }
    if (typeOpen) {
        SignTextDialog(
            onDismiss = { typeOpen = false },
            onConfirm = { text, colour, typeface: Typeface?, _ -> draft.addText(text, colour, typeface); typeOpen = false },
            initial = ""
        )
    }
    if (askInitials) {
        var letters by rememberSaveable { mutableStateOf(state.initials) }
        AlertDialog(
            onDismissRequest = { askInitials = false },
            title = { Text(stringResource(R.string.r5_stamp_initials_title)) },
            text = { StampInitialsFields(letters) { letters = it } },
            confirmButton = {
                TextButton(enabled = letters.isNotBlank(), onClick = { draft.setInitials(letters); askInitials = false }) {
                    Text(stringResource(R.string.sign_text_add))
                }
            },
            dismissButton = { TextButton(onClick = { askInitials = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
    if (state.error != 0) {
        AlertDialog(
            onDismissRequest = draft::dismissError,
            text = { Text(stringResource(state.error)) },
            confirmButton = { TextButton(onClick = draft::dismissError) { Text(stringResource(R.string.common_close)) } }
        )
    }
}

/** One of the things Sign mode puts on the page: a tonal button of at least 48 dp, one line. */
@Composable
private fun SignToolButton(label: Int, tag: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp).testTag(tag)) {
        Text(stringResource(label), maxLines = 1)
    }
}
