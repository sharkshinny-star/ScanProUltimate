package com.example.scanpro.feature.document

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BrandingWatermark
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoFixOff
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.Output
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.ui.FilterPreviewMemory
import com.example.scanpro.core.ui.FilterStrip
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanPage
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** What each entry of the page options sheet does. The caller closes the sheet first where a dialog follows. */
internal class PageOptionsActions(
    val filter: (PageFilter) -> Unit,
    val filterOnAll: (PageFilter) -> Unit,
    val crop: () -> Unit,
    val adjust: () -> Unit,
    val rotate: () -> Unit,
    val pen: () -> Unit,
    val retake: () -> Unit,
    val duplicate: () -> Unit,
    val sign: () -> Unit,
    val addText: () -> Unit,
    val highlight: () -> Unit,
    val redact: () -> Unit,
    val eraser: () -> Unit,
    val editText: () -> Unit,
    val editMarkup: () -> Unit,
    val editRecognisedText: () -> Unit,
    val removeLast: () -> Unit,
    val reset: () -> Unit,
    val extract: () -> Unit,
    val splitBook: () -> Unit,
    val watermark: () -> Unit,
    val pageNumbers: (Boolean) -> Unit,
    /** The Tools tab with every PDF tool; null leaves the row out. */
    val moreTools: (() -> Unit)?,
    val delete: () -> Unit
)

/** The scrolling page options sheet (layout tests scroll and read it). */
internal const val PAGE_OPTIONS_TAG = "page_options"

/**
 * Everything that can be done to the page on screen, then to all pages: the sheet behind More in the bottom bar and
 * behind a long press on a page. The bar and the chip row hold only the everyday tools, so each tool they have is also
 * here, once. The sheet scrolls, so its length never hides a row.
 */
@Composable
internal fun PageOptionsContent(
    page: ScanPage,
    index: Int,
    pages: List<ScanPage>,
    pageNumbers: Boolean,
    enabled: Boolean,
    actions: PageOptionsActions
) {
    Column(
        Modifier
            .fillMaxWidth()
            .testTag(PAGE_OPTIONS_TAG)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        Text(
            stringResource(R.string.viewer_page_of, index + 1, pages.size),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(Modifier.height(12.dp))
        SheetSection(stringResource(R.string.doc_section_look) + " \u00B7 " + stringResource(R.string.doc_filters))
        Spacer(Modifier.height(8.dp))
        PageFilters(page, pages, enabled, actions)
        Spacer(Modifier.height(8.dp))
        val hasMarkup = page.annotations.isNotEmpty()
        // The six everyday tools as big tiles; the sections below hold the rest, each tool once.
        PageTileGrid(
            listOf(
                PageTile(Icons.Default.Crop, stringResource(R.string.doc_crop), enabled, actions.crop),
                PageTile(Icons.Default.Tune, stringResource(R.string.doc_clean_up), enabled, actions.adjust),
                PageTile(RotateRightIcon, stringResource(R.string.doc_rotate), enabled, actions.rotate),
                PageTile(Icons.Default.Gesture, stringResource(R.string.doc_pen), enabled, actions.pen),
                PageTile(Icons.Default.CameraAlt, stringResource(R.string.doc_retake), enabled, actions.retake),
                PageTile(Icons.Default.FileCopy, stringResource(R.string.doc_duplicate), enabled, actions.duplicate)
            ),
            Modifier.padding(horizontal = 16.dp)
        )
        SheetSection(stringResource(R.string.doc_section_mark_up))
        SheetRow(Icons.Default.Draw, stringResource(R.string.doc_sign), enabled, actions.sign)
        SheetRow(Icons.Default.TextFields, stringResource(R.string.doc_text), enabled, actions.addText)
        SheetRow(Icons.Default.Highlight, stringResource(R.string.doc_highlight), enabled, actions.highlight)
        SheetRow(Icons.Default.VisibilityOff, stringResource(R.string.doc_redact), enabled, actions.redact)
        SheetRow(Icons.Default.AutoFixOff, stringResource(R.string.doc_eraser), enabled, actions.eraser)
        SheetRow(Icons.Default.EditNote, stringResource(R.string.doc_edit_text), enabled, actions.editText)
        SheetRow(Icons.Default.Edit, stringResource(R.string.doc_edit_markup), enabled && hasMarkup, actions.editMarkup)
        SheetRow(Icons.AutoMirrored.Filled.Notes, stringResource(R.string.doc_edit_recognized_text), enabled, actions.editRecognisedText)
        SheetRow(Icons.Default.RemoveCircleOutline, stringResource(R.string.doc_remove_last), enabled && hasMarkup, actions.removeLast)
        SheetSection(stringResource(R.string.doc_section_page))
        SheetRow(Icons.Default.RestartAlt, stringResource(R.string.common_reset), enabled, actions.reset)
        SheetRow(Icons.Default.Output, stringResource(R.string.doc_extract), enabled, actions.extract)
        SheetRow(Icons.AutoMirrored.Filled.MenuBook, stringResource(R.string.doc_split_book), enabled, actions.splitBook)
        // What acts on the whole document keeps its own heading, so a watermark is not mistaken for a one-page tool (S19).
        SheetSection(stringResource(R.string.doc_all_pages))
        SheetRow(Icons.AutoMirrored.Filled.BrandingWatermark, stringResource(R.string.doc_watermark), enabled, actions.watermark)
        Box(Modifier.padding(horizontal = 20.dp)) {
            ToggleRow(stringResource(R.string.doc_page_numbers), stringResource(R.string.doc_page_numbers_hint), pageNumbers, enabled, actions.pageNumbers)
        }
        if (actions.moreTools != null) SheetRow(Icons.Default.Apps, stringResource(R.string.doc_more_tools), enabled, actions.moreTools)
        SheetSection(stringResource(R.string.doc_section_delete))
        SheetRow(Icons.Default.Delete, stringResource(R.string.doc_delete_page), enabled, actions.delete, tint = MaterialTheme.colorScheme.error)
    }
}

/** Each filter previewed on this page, made from the original photo so every look can be compared. */
@Composable
private fun PageFilters(page: ScanPage, pages: List<ScanPage>, enabled: Boolean, actions: PageOptionsActions) {
    val previews by produceState<Map<PageFilter, Bitmap>>(
        emptyMap(), page.id, page.sourcePath, page.crop, page.rotationDegrees, page.adjustments
    ) {
        // Previews already made (this page or one seen before, unchanged) come back at once instead of
        // decoding the photo and running every filter again (T52: several pages are kept, not only the last).
        val key = listOf("doc", page.id, page.sourcePath, page.crop, page.rotationDegrees, page.adjustments)
        FilterPreviewMemory.get(key)?.let { value = it; return@produceState }
        // Tile by tile, from none: the tiles of the page shown before are not left up beside this page's.
        val run = coroutineContext[Job]
        // Handed over to this (the main) thread: the state the strip reads is written here only, never from the preview thread.
        val tiles = Channel<Pair<PageFilter, Bitmap>>(Channel.UNLIMITED)
        val showing = launch {
            var made = emptyMap<PageFilter, Bitmap>()
            for (tile in tiles) { made = made + tile; value = made }
        }
        value = withContext(BackgroundWork.previews) {
            runCatching {
                val photo = ImageProcessor.decodeOrientedScaled(page.sourcePath, 900) ?: return@runCatching emptyMap()
                try {
                    ImageProcessor.filterPreviews(photo, page.crop, page.rotationDegrees, page.adjustments) { filter, tile ->
                        run?.ensureActive(); tiles.trySend(filter to tile)
                    }
                } finally {
                    photo.recycle()
                }
            }.getOrDefault(emptyMap())
        }.also { showing.cancel(); tiles.close(); if (it.isNotEmpty()) FilterPreviewMemory.put(key, it) }
    }
    FilterStrip(
        previews = previews,
        selected = page.filter,
        enabled = enabled,
        onSelect = { filter -> if (filter != page.filter) actions.filter(filter) },
        modifier = Modifier.padding(horizontal = 16.dp)
    )
    if (pages.size > 1 && pages.any { it.filter != page.filter }) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
            TextButton(
                enabled = enabled,
                onClick = { actions.filterOnAll(page.filter) },
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.scan_review_use_on_all, stringResource(page.filter.labelRes)))
            }
        }
    }
}
