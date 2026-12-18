package com.example.scanpro.feature.library

import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.TextButton
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import com.example.scanpro.navigation.ScanButtonRaise
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.heading
import com.example.scanpro.core.designsystem.IconTile
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.designsystem.SectionHeader
import com.example.scanpro.core.designsystem.TileTone
import com.example.scanpro.core.designsystem.drawScanGlyph
import com.example.scanpro.R
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.model.ScanMode
import com.example.scanpro.navigation.ScanProDestinations
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.input.ImeAction
import com.example.scanpro.core.designsystem.FitText
import com.example.scanpro.core.designsystem.FitTextLines
import com.example.scanpro.core.designsystem.THUMBNAIL_MEDIUM
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import com.example.scanpro.core.ui.openFile
import com.example.scanpro.core.ui.pagesLabel
import com.example.scanpro.data.RecentPdf
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.feature.tools.HomeFileActions
import com.example.scanpro.feature.tools.fileRecentItems
import com.example.scanpro.feature.tools.mimeFor
import com.example.scanpro.feature.tools.recentTime
import com.example.scanpro.navigation.isWideWindow

// ---------------------------------------------------------------------------------------------
// Files and search pieces
// ---------------------------------------------------------------------------------------------

/** The tags in use as chips, one selectable, plus All tags to clear the filter (R35). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TagFilterSheet(tags: List<String>, selected: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            Text(stringResource(R.string.lib_filter_tags), style = MaterialTheme.typography.titleLarge)
            FlowRow(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = selected.isBlank(), onClick = { onSelect("") }, label = { Text(stringResource(R.string.lib_filter_all_tags)) })
                tags.forEach { t ->
                    FilterChip(selected = t.equals(selected, ignoreCase = true), onClick = { onSelect(t) }, label = { Text(t, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                }
            }
        }
    }
}

@Composable
internal fun LibraryChip(selected: Boolean, label: String, icon: ImageVector? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = icon?.let { { Icon(it, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) } },
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            // In dark the soft outline was about 1.6:1 against the page, nearly invisible (audit 2026-12-11, D4).
            borderColor = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) MaterialTheme.colorScheme.outline
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
            selectedBorderColor = Color.Transparent
        )
    )
}

@Composable
internal fun SearchField(query: String, onQueryChange: (String) -> Unit, onSubmit: (String) -> Unit, focusRequester: FocusRequester, modifier: Modifier = Modifier) {
    // An empty field is announced by its placeholder's words (R132: a screen reader said only "edit box"); once something
    // is typed, the typed text is what it reads.
    val fieldName = stringResource(R.string.lib_search_field_placeholder)
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth().focusRequester(focusRequester)
            .semantics { if (query.isEmpty()) contentDescription = fieldName },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { if (query.isNotBlank()) onSubmit(query) }),
        placeholder = { Text(stringResource(R.string.lib_search_field_placeholder)) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Clear, contentDescription = stringResource(R.string.lib_cd_clear_search))
                }
            }
        },
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent
        )
    )
}

@Composable
internal fun EmptyLibrary(
    query: String,
    favoritesOnly: Boolean,
    folder: String,
    tag: String,
    busy: Boolean,
    onStartScan: () -> Unit,
    onImportImages: () -> Unit,
    onImportPdf: () -> Unit,
    /** Clears the search, Favourites and the tag (not the folder, which is a place, not a filter). */
    onClearFilters: () -> Unit = {},
    /** An empty folder (W4-A): "Move documents here" opens the picker; null leaves the old text-only state. */
    onMoveHere: (() -> Unit)? = null,
    /** True for a search that found nothing even though no words were typed (a filter alone asked for the browse). */
    browsing: Boolean = false,
    /** Search only: how many scans are still being read, whose text may match in a moment. */
    scansStillReading: Int = 0,
    /** Search only: opens Files > On this phone, offered when that part was not searched. Null leaves it out. */
    onSearchOnPhone: (() -> Unit)? = null
) {
    val searching = query.isNotBlank() || browsing
    // An empty folder offers its two ways in: scan straight into it, or move documents here.
    val emptyFolder = onMoveHere != null && folder.isNotBlank() && !searching && !favoritesOnly && tag.isBlank()
    // A tag is a filter like the others: with one chosen, "nothing here" means nothing matches, not an empty library.
    val fresh = !searching && !favoritesOnly && folder.isBlank() && tag.isBlank()
    Box(Modifier.fillMaxSize().padding(horizontal = 32.dp), contentAlignment = Alignment.Center) {
        // Scrolls when it doesn't fit (a phone on its side, a 2x font): the buttons at the bottom were cut off.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.widthIn(max = 360.dp).verticalScroll(rememberScrollState()).padding(vertical = 16.dp)
        ) {
            EmptyIllustration(
                when {
                    searching -> Icons.Rounded.Search
                    favoritesOnly -> Icons.Rounded.Star
                    folder.isNotBlank() -> Icons.Rounded.Folder
                    tag.isNotBlank() -> Icons.Rounded.Tag
                    else -> Icons.Rounded.Description
                }
            )
            Spacer(Modifier.height(20.dp))
            Text(
                when {
                    searching -> stringResource(R.string.lib_empty_no_matching)
                    favoritesOnly -> stringResource(R.string.lib_empty_no_favorites_yet)
                    folder.isNotBlank() -> stringResource(R.string.lib_empty_folder_is_empty)
                    tag.isNotBlank() -> stringResource(R.string.lib_empty_no_matching)
                    else -> stringResource(R.string.lib_empty_library_is_empty)
                },
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )
            // A tag alone has no hint of its own; the library's "scan something" hint would be wrong for it.
            val hint = when {
                searching -> stringResource(R.string.lib_search_hint)
                favoritesOnly -> stringResource(R.string.lib_empty_favorites_hint)
                emptyFolder -> stringResource(R.string.r4f_empty_folder_hint)
                folder.isNotBlank() -> stringResource(R.string.lib_empty_folder_hint)
                tag.isNotBlank() -> null
                else -> stringResource(R.string.lib_empty_hint)
            }
            if (hint != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    hint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            if (fresh) {
                Spacer(Modifier.height(20.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = onStartScan, enabled = !busy) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.files_empty_scan_cta))
                    }
                    FilledTonalButton(onClick = onImportImages, enabled = !busy) { Text(stringResource(R.string.lib_photos)) }
                    FilledTonalButton(onClick = onImportPdf, enabled = !busy) { Text(stringResource(R.string.lib_pdf)) }
                }
                PrivacyLine(Modifier.padding(top = 20.dp))
            }
            if (emptyFolder) {
                Spacer(Modifier.height(20.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = onStartScan, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.r4f_empty_scan_into, folder), textAlign = TextAlign.Center)
                    }
                    FilledTonalButton(onClick = onMoveHere!!, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.r4f_empty_move_here), textAlign = TextAlign.Center)
                    }
                }
            }
            if (scansStillReading > 0) {
                Spacer(Modifier.height(12.dp))
                Text(
                    pluralStringResource(R.plurals.r4s_still_reading, scansStillReading, scansStillReading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag(SEARCH_STILL_READING_TAG)
                )
            }
            if (onSearchOnPhone != null) {
                Spacer(Modifier.height(16.dp))
                FilledTonalButton(onClick = onSearchOnPhone, modifier = Modifier.heightIn(min = 48.dp).testTag(SEARCH_ON_PHONE_TAG)) {
                    Text(stringResource(R.string.r4s_no_results_phone), textAlign = TextAlign.Center)
                }
            }
            // A search or filter that matches nothing gets a way out (U8, F393), not just a message.
            if (searching || favoritesOnly || tag.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                OutlinedButton(onClick = onClearFilters, modifier = Modifier.heightIn(min = 48.dp)) {
                    // Named for what it does: with only a search typed there is no filter to clear (design review 2026-12-16).
                    val onlySearch = !favoritesOnly && tag.isBlank() && !browsing
                    Text(stringResource(if (onlySearch) R.string.lib_cd_clear_search else R.string.lib_empty_clear_filters), textAlign = TextAlign.Center)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Home
// ---------------------------------------------------------------------------------------------


/** Home tab: search, four shortcuts and a grid of the most recent documents; the scan card only while the library is empty. */
@Composable
internal fun HomeDashboard(
    overview: LibraryOverview,
    trashCount: Int,
    busy: Boolean,
    selected: List<String>,
    onStartScan: () -> Unit,
    onImportImages: () -> Unit,
    onImportPdf: () -> Unit,
    onQuickScan: (String) -> Unit,
    onOpenTools: () -> Unit,
    onSearch: () -> Unit,
    onSeeAll: () -> Unit,
    onOpenDocument: (String) -> Unit,
    onToggleSelection: (String) -> Unit,
    keptScanCount: Int = 0,
    onKeptScans: () -> Unit = {},
    showTips: Boolean = false,
    onHideTips: () -> Unit = {},
    onTipAction: (TipAction) -> Unit = {},
    recentPdfs: List<RecentPdf> = emptyList(),
    toolResults: List<ToolResultFile> = emptyList(),
    onOpenPdfViewer: (Uri, String) -> Unit = { _, _ -> },
    fileActions: HomeFileActions? = null,
    /** The one-time backup card (U23); null while it is not due. */
    backupCard: (@Composable () -> Unit)? = null
) {
    val recent = overview.recent
    val documentCount = overview.documentCount
    val wide = isWideWindow()
    // R42: a plain `remember`, not the saved state LazyColumn creates by default. Coming back to Home from another
    // tab restored a scroll offset of about 14 dp that hid the search pill's top; Home now always opens at the top.
    val listState = remember { LazyListState() }

    // Keep the search launcher unclipped at the top unless the user has actively scrolled.
    // An item entering at the bottom (e.g. tips card) must never pull the list down.
    // Not saved, like the list state: Home opens at the top on each visit, so the safety net below is armed again too.
    var userScrolled by remember { mutableStateOf(false) }
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) userScrolled = true
    }
    LaunchedEffect(showTips, documentCount, recent.size) {
        if (!userScrolled && listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset > 0) {
            listState.scrollToItem(0, 0)
        }
    }
    // Not remember(selected): the list is one SnapshotStateList instance, so that key never changes and the
    // set stayed empty, leaving selected cards unhighlighted. Reading it here re-runs this on every change.
    val selectedSet = selected.toSet()
    // One short list of the newest items of any kind (scans, what the tools made, PDFs opened): no chips, no carousel.
    val appContext = LocalContext.current.applicationContext
    val recentEntries = remember(recent, toolResults, recentPdfs) {
        val filesDir = appContext.filesDir
        val authority = appContext.packageName + ".files"
        homeRecentMix(recent, toolResults, recentPdfs, fileKey = { fileKeyOf(it, filesDir, authority) })
    }
    // One clock per visit to Home, so the captions don't change under the reader's eye.
    val now = remember { System.currentTimeMillis() }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().widthIn(max = if (wide) 1100.dp else 720.dp),
        // The raised scan button stands ScanButtonRaise above the bar: the last row ends clear of it, titles included.
        contentPadding = PaddingValues(top = 8.dp, bottom = if (wide) 32.dp else 48.dp + ScanButtonRaise),
        verticalArrangement = Arrangement.spacedBy(if (wide) 16.dp else 12.dp)
    ) {
        item(key = "search", contentType = "search") {
            SearchLauncher(onClick = onSearch, modifier = Modifier.padding(horizontal = 16.dp))
        }
        if (keptScanCount > 0) {
            item(key = "kept_scans", contentType = "kept_scans") {
                KeptScansBanner(count = keptScanCount, onClick = onKeptScans, modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
        // Home redesign (2026-11-16): scanning is what the app is for, so the brand card that starts a scan is always
        // the first thing on Home, with every scan mode one tap away inside it. It used to appear only while the library
        // was empty, which left returning users a page of pale tiles. Once there are documents it is the compact form.
        item(key = "hero", contentType = "hero") {
            ScanHeroCard(
                onStartScan = onStartScan,
                enabled = !busy,
                // Compact until the first library read too: it started full size and shrank on every cold start.
                compact = documentCount > 0 || overview.revision == 0L,
                onQuickScan = onQuickScan,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        // With nothing to list yet the shortcuts come straight after the card, as before; otherwise Recent comes first.
        if (recentEntries.isEmpty()) quickActionsItem(busy, onImportImages, onImportPdf, onOpenTools)
        // An empty library left two thirds of Home blank (audit 2026-12-11, U8): the Files tab's own words say why and
        // what to do. Not before the first library read, or it would flash on every cold start.
        if (documentCount == 0 && recentEntries.isEmpty() && overview.revision != 0L) {
            item(key = "empty_home", contentType = "empty_home") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp).testTag("home_empty"),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        stringResource(R.string.lib_empty_library_is_empty),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() }
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.lib_empty_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        // One "Recent" section (UX round 3, U28): the five newest items of any kind as a short vertical list under the
        // card, so the first three are in view without scrolling; See all opens Files.
        if (recentEntries.isNotEmpty()) {
            item(key = "recent_header", contentType = "recent_header") {
                SectionHeader(
                    stringResource(R.string.lib_sort_recent),
                    modifier = Modifier.padding(horizontal = 20.dp),
                    actionLabel = stringResource(R.string.lib_see_all),
                    onAction = { FilesSegmentRequest.forRecent(recentEntries.firstOrNull()); onSeeAll() }
                )
            }
            homeRecentItems(
                entries = recentEntries,
                selected = selectedSet,
                selecting = selected.isNotEmpty(),
                now = now,
                onOpenDocument = onOpenDocument,
                onToggleSelection = onToggleSelection,
                onOpenPdf = onOpenPdfViewer,
                actions = fileActions
            )
            quickActionsItem(busy, onImportImages, onImportPdf, onOpenTools)
        }
        if (backupCard != null) {
            item(key = "backup_card", contentType = "backup_card") { backupCard() }
        }
        if (showTips) {
            item(key = "tips", contentType = "tips") {
                HomeTipCard(
                    onAction = onTipAction,
                    onHide = onHideTips,
                    modifier = Modifier.padding(horizontal = 16.dp).animateItem(placementSpec = null)
                )
            }
        }
    }
}

/** The shortcuts for what is not a scan: bringing files in, and the PDF tools. */
private fun LazyListScope.quickActionsItem(busy: Boolean, onImportImages: () -> Unit, onImportPdf: () -> Unit, onOpenTools: () -> Unit) {
    item(key = "quick_actions", contentType = "quick_actions") {
        QuickActions(
            enabled = !busy,
            actions = listOf(
                QuickAction(Icons.Rounded.Image, stringResource(R.string.lib_menu_import_photos), TileTone.Indigo) { onImportImages() },
                QuickAction(Icons.Rounded.PictureAsPdf, stringResource(R.string.lib_menu_import_pdf), TileTone.Coral) { onImportPdf() },
                QuickAction(Icons.Rounded.Handyman, stringResource(R.string.lib_quick_pdf_tools), TileTone.Slate) { onOpenTools() }
            ),
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}

/** Shown on Home while a camera scan could not be saved; its photos wait under "Unsaved scans". */
@Composable
private fun KeptScansBanner(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    // A one-line pill (Home polish 2026-12-11): the two-line red block outweighed the scan card for a problem that is
    // safe to deal with later (the photos are kept). Screen readers still hear the whole message, body included.
    val title = pluralStringResource(R.plurals.kept_banner_title, count, count)
    val body = stringResource(R.string.kept_banner_body)
    // A visible action word (design review 2026-12-16): a lone chevron did not say the pill could be tapped.
    val action = stringResource(R.string.lib_card_open)
    Surface(
        onClick = onClick,
        // Rounded, not a full pill: at a 200 % font size the title takes two lines (WCAG 1.4.4, 200 % renders 2026-12-11).
        shape = RoundedCornerShape(24.dp),
        // In dark the error container is a saturated red slab, louder than the scan card below it (audit D1): it is
        // toned down over the page colour there; the light pink of the light theme stays.
        color = MaterialTheme.colorScheme.errorContainer.let { red ->
            if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) red.copy(alpha = HERO_NOTICE_DARK_ALPHA).compositeOver(MaterialTheme.colorScheme.surface) else red
        },
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clearAndSetSemantics {
                contentDescription = "$title. $body"
                role = Role.Button
                // TalkBack says "double-tap to open"; clearing the semantics also dropped the Surface's own click action.
                onClick(label = action) { onClick(); true }
            }
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                action,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onErrorContainer,
                maxLines = 1
            )
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(20.dp))
        }
    }
}


/** A search pill that opens the search screen. Looks like a field; acts like a button. */
@Composable
private fun SearchLauncher(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        // At least 52dp, taller if the font needs it; one line, so at a large font size the hint ends in … instead
        // of wrapping and having its second line cut off by a fixed height.
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp)
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.lib_home_search_launcher),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** The app's promise, kept visible: everything is done and kept on this phone. */
@Composable
private fun PrivacyLine(modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            stringResource(R.string.lib_privacy_line),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}


/** How dark the scan-mode pills on the light hero card are, so their white text passes WCAG AA ([ContrastTest]). */
internal const val HERO_PILL_SCRIM_ALPHA = 0.14f

/** How much of the error red the unsaved-scan notice keeps in dark themes ([ContrastTest] checks its text). */
internal const val HERO_NOTICE_DARK_ALPHA = 0.45f

/** The dark scan card: how strongly the brand gradient shows over the card colour, at its start and end (audit D3). */
internal const val HERO_DARK_START_ALPHA = 0.55f
internal const val HERO_DARK_END_ALPHA = 0.38f

/** The hero: primary entry point on the home screen, on the brand gradient with the mark as a motif. */
@Composable
private fun ScanHeroCard(
    onStartScan: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    /** With documents in the library: no eyebrow or tagline, just the headline, the button and the modes. */
    compact: Boolean = false,
    /** Opens the camera in a mode (a [ScanMode] name or "QR"); null leaves the mode pills out. */
    onQuickScan: ((String) -> Unit)? = null
) {
    val brand = ScanProTheme.colors
    val surface = MaterialTheme.colorScheme.surface
    val isDark = surface.luminance() < 0.5f
    val surfaceContainerHigh = MaterialTheme.colorScheme.surfaceContainerHigh
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val outline = MaterialTheme.colorScheme.outline
    // A scan beam sweeps down the page glyph and back, like the scanner finding a page. Read while drawing,
    // so it never recomposes the card; still when animations are off.
    val motion = rememberMotionEnabled()
    // Overhaul 2026-11-18: the beam sweeps down and back once when Home appears, then rests at the top.
    val beam = remember { Animatable(0f) }
    LaunchedEffect(motion) {
        if (!motion) return@LaunchedEffect
        val sweep = tween<Float>(1_400, easing = FastOutSlowInEasing)
        beam.snapTo(0f)
        beam.animateTo(1f, sweep)
        beam.animateTo(0f, sweep)
    }
    Box(
        modifier
            .fillMaxWidth()
            .testTag(HOME_HERO_TAG)
            .clip(MaterialTheme.shapes.large)
            .then(
                if (isDark) Modifier.border(1.dp, outlineVariant.copy(alpha = 0.35f), MaterialTheme.shapes.large)
                else Modifier
            )
            .drawWithCache {
                val gradient = if (isDark) {
                    Brush.linearGradient(
                        // Stronger than the first 0.38 and 0.22, which left the card a flat grey-indigo in dark (audit D3).
                        listOf(brand.gradientStart.copy(alpha = HERO_DARK_START_ALPHA), brand.gradientEnd.copy(alpha = HERO_DARK_END_ALPHA)),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                } else {
                    Brush.linearGradient(
                        listOf(brand.gradientStart, brand.gradientEnd),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                }
                onDrawBehind {
                    if (isDark) {
                        drawRect(surfaceContainerHigh)
                        drawRect(gradient)
                        // Soft ambient brand glow in dark mode instead of blinding white
                        drawCircle(
                            Brush.radialGradient(
                                listOf(brand.gradientStart.copy(alpha = 0.16f), Color.Transparent),
                                center = Offset(size.width * 0.1f, 0f),
                                radius = size.width * 0.5f
                            ),
                            radius = size.width * 0.5f,
                            center = Offset(size.width * 0.1f, 0f)
                        )
                    } else {
                        drawRect(gradient)
                        // Soft highlight in the top-left corner.
                        drawCircle(
                            Brush.radialGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent), center = Offset(size.width * 0.1f, 0f), radius = size.width * 0.5f),
                            radius = size.width * 0.5f,
                            center = Offset(size.width * 0.1f, 0f)
                        )
                    }
                    // The brand glyph, faint and whole, in the right third of the full card. The compact card with pills has
                    // no glyph drawn here: it is the last item of the pill row (a real layout element, so the pills wrap
                    // around it and nothing can cover it; owner, 2026-12-18).
                    if (!(compact && onQuickScan != null)) {
                        val area = heroGlyphRect(size.width, size.height, onQuickScan != null, density)
                        drawHeroGlyph(area.left, area.top, area.width, isDark, brand, motion, beam.value)
                    }
                }
            }
            .padding(vertical = if (compact) 10.dp else 12.dp)
    ) {
      Column(Modifier.fillMaxWidth()) {
        // The headline and the button: stacked in the full card; in the compact one (with documents) side by side while
        // both fit on a line, wrapping to the stacked form when they do not (a long headline in another language, a
        // large text size). That saves the height the Recent list needs.
        val startButton: @Composable () -> Unit = {
            val btnInteraction = remember { MutableInteractionSource() }
            val btnPressed by btnInteraction.collectIsPressedAsState()
            val btnScale by androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (btnPressed && motion) 0.94f else 1.0f,
                animationSpec = spring(dampingRatio = 0.55f, stiffness = 600f),
                label = "heroBtnScale"
            )
            Button(
                onClick = onStartScan,
                enabled = enabled,
                interactionSource = btnInteraction,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.graphicsLayer {
                    scaleX = btnScale
                    scaleY = btnScale
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDark) MaterialTheme.colorScheme.primary else Color.White,
                    contentColor = if (isDark) MaterialTheme.colorScheme.onPrimary else brand.gradientStart,
                    disabledContainerColor = (if (isDark) MaterialTheme.colorScheme.primary else Color.White).copy(alpha = 0.6f),
                    disabledContentColor = (if (isDark) MaterialTheme.colorScheme.onPrimary else brand.gradientStart).copy(alpha = 0.6f)
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                FitText(
                    stringResource(R.string.lib_hero_start_scanning),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        if (compact) {
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.lib_hero_title),
                    // A size down beside the button, so "Perfectly captured." keeps to one line.
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) MaterialTheme.colorScheme.onSurface else brand.onGradient
                )
                startButton()
            }
        } else {
            Column(Modifier.fillMaxWidth(HERO_TEXT_WIDTH).padding(horizontal = 16.dp)) {
                // The headline stays in both forms (owner, 2026-12-11: F596 had dropped it from the compact card).
                Text(
                    stringResource(R.string.lib_hero_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) MaterialTheme.colorScheme.onSurface else brand.onGradient
                )
                Spacer(Modifier.height(8.dp))
                startButton()
            }
        }
        if (onQuickScan != null) {
            Spacer(Modifier.height(10.dp))
            // Every other way to scan, as frosted pills on the gradient. They wrap onto a second row when they do not fit
            // (design review 2026-12-16): a sideways-scrolling row cut the last pill mid-word in Tamil and at 200 % text.
            FlowRow(
                Modifier
                    .fillMaxWidth()
                    .padding(start = if (compact) 12.dp else 16.dp, end = if (compact) 12.dp else 16.dp),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val modes = listOf(
                    ScanMode.ID_CARD.name to stringResource(ScanMode.ID_CARD.labelRes),
                    ScanMode.BOOK.name to stringResource(ScanMode.BOOK.labelRes),
                    ScanProDestinations.CAMERA_QR to stringResource(R.string.scan_qr_code)
                )
                modes.forEach { (mode, label) ->
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isDark) MaterialTheme.colorScheme.onSurface else brand.onGradient,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (isDark) MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
                                // A dark tint, not a white one (contrast check 2026-12-11): white text on a white-frosted pill
                                // was 3.1 to 4.0:1 in the light themes; on this tint it is at least 6:1 (WCAG AA is 4.5:1).
                                else Color.Black.copy(alpha = if (enabled) HERO_PILL_SCRIM_ALPHA else 0.06f)
                            )
                            .border(
                                1.dp,
                                if (isDark) outline.copy(alpha = 0.30f)
                                else Color.White.copy(alpha = 0.50f),
                                CircleShape
                            )
                            .clickable(enabled = enabled, role = Role.Button) { onQuickScan(mode) }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = if (compact) 8.dp else 12.dp)
                            .wrapContentHeight(Alignment.CenterVertically)
                    )
                }
                if (compact) {
                    // The scan glyph and its beam, the last item of the row: it takes what is left of the last line and keeps
                    // to its end, so the pills wrap before it instead of a fixed strip being kept free for it. It has no
                    // minimum width, so it never pushes a line of pills onto another (Tamil, whose pills fill the line, would
                    // grow the card by a row); it is drawn as large as the space allows, up to HERO_GLYPH_SIZE.
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = HERO_GLYPH_SIZE)
                            .testTag(HOME_HERO_GLYPH_TAG)
                            .drawBehind {
                                val side = minOf(size.width, size.height, HERO_GLYPH_SIZE.toPx())
                                if (side >= HERO_GLYPH_MIN_SIZE.toPx()) drawHeroGlyph(size.width - side, (size.height - side) / 2f, side, isDark, brand, motion, beam.value)
                            }
                    )
                }
            }
        }
      }
    }
}

private class QuickAction(val icon: ImageVector, val label: String, val tone: TileTone, val onClick: () -> Unit)

/** One-tap shortcuts for the jobs people do most, each opening the right mode or tool directly. */
@Composable
private fun QuickActions(enabled: Boolean, actions: List<QuickAction>, modifier: Modifier = Modifier) {
    // All on screen in rows of four (eight on wide windows): a sideways-scrolling row hid shortcuts with no hint.
    val perRow = minOf(if (isWideWindow()) 8 else 4, actions.size.coerceAtLeast(1))
    val motion = rememberMotionEnabled()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.chunked(perRow).forEach { row ->
            // The tiles of a row share the height of the tallest one. A restrained border and press spring make
            // shortcuts read as individual actions without adding another layer of nested cards.
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { action ->
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val scale by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (enabled && pressed && motion) 0.965f else 1f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 650f),
                        label = "quickActionScale"
                    )
                    val shape = RoundedCornerShape(18.dp)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        // Top, not centre: icons stay on one line when the labels of a row take one and two lines.
                        verticalArrangement = Arrangement.Top,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 88.dp)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                alpha = if (enabled) 1f else 0.55f
                            }
                            .clip(shape)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow, shape)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f), shape)
                            .clickable(
                                interactionSource = interaction,
                                indication = ripple(bounded = true),
                                enabled = enabled,
                                role = Role.Button,
                                onClick = action.onClick
                            )
                            // 88 dp and a 40 dp icon (Home polish 2026-12-11): the 100 dp tiles had more air than content.
                            .padding(vertical = 10.dp, horizontal = 6.dp)
                    ) {
                        IconTile(action.icon, action.tone, size = 40.dp, corner = 12.dp)
                        Spacer(Modifier.height(7.dp))
                        // Up to three lines, shrinking a little rather than cutting a word in two or ending in "…"
                        // (long Tamil labels, design review 2026-12-16).
                        FitTextLines(
                            action.label,
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center,
                            maxLines = 3
                        )
                    }
                }
                // A short last row keeps its cells the same width as the rows above.
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Picks an existing folder, types a new one, or takes the documents out of any folder. */
@Composable
private fun MoveToFolderDialog(folders: List<String>, count: Int, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.lib_move_documents_title, count, count)) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    label = { Text(stringResource(R.string.lib_rename_folder_label)) },
                    placeholder = { Text(stringResource(R.string.lib_folder_name_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (folders.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.heightIn(max = 240.dp)) {
                        items(folders, key = { it }) { existing ->
                            TextButton(onClick = { name = existing }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Rounded.Folder, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(existing, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.lib_move)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onConfirm("") }) { Text(stringResource(R.string.lib_no_folder)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
            }
        }
    )
}

/** The share of the hero card's width the headline and Start scanning may take; the scan glyph has the rest. */
internal const val HERO_TEXT_WIDTH = 0.70f

const val HOME_HERO_TAG = "home_hero"

/** The scan glyph of the compact hero card, in the pill row; small enough not to make that row taller than its pills. */
internal val HERO_GLYPH_SIZE = 48.dp

/** Below this width the glyph is left out rather than drawn as a speck. */
private val HERO_GLYPH_MIN_SIZE = 20.dp

const val HOME_HERO_GLYPH_TAG = "home_hero_glyph"

/**
 * Where the full hero card draws its scan glyph and beam, in the card's pixels: the right third, beside the text column
 * ([HERO_TEXT_WIDTH]). The compact card has the glyph as a layout element at the end of its pill row instead.
 */
internal fun heroGlyphRect(width: Float, height: Float, pills: Boolean, density: Float): androidx.compose.ui.geometry.Rect {
    val margin = 8f * density
    val glyphArea = height - if (pills) 48f * density else 0f
    val glyph = minOf(glyphArea * 0.90f, width * 0.28f)
    val top = (glyphArea - glyph) / 2f
    return androidx.compose.ui.geometry.Rect(width - glyph - margin, top, width - margin, top + glyph)
}

/** The brand glyph, faint and whole, with the scan beam sweeping down it when [motion] is on; [glyph] is its side in pixels. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHeroGlyph(
    left: Float, top: Float, glyph: Float, isDark: Boolean, brand: com.example.scanpro.core.designsystem.ScanProColors, motion: Boolean, beam: Float
) {
    translate(left = left, top = top) {
        drawScanGlyph(
            glyph,
            // A light page in dark too: drawn in the dark page colour it nearly disappeared (audit D3).
            paper = if (isDark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.16f),
            ink = if (isDark) brand.scanLine.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.22f),
            // With motion the moving beam below replaces the glyph's fixed line.
            line = if (motion) Color.Transparent else brand.scanLine.copy(alpha = 0.85f),
            bracket = if (isDark) brand.scanLine.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.28f)
        )
    }
    if (motion) {
        val u = glyph / 108f
        val y = top + (30f + 48f * beam) * u
        // A soft wake behind the beam, then the beam itself across the page.
        drawRect(
            Brush.verticalGradient(
                listOf(Color.Transparent, brand.scanLine.copy(alpha = 0.28f)),
                startY = y - 14f * u,
                endY = y
            ),
            topLeft = Offset(left + 30f * u, y - 14f * u),
            size = androidx.compose.ui.geometry.Size(48f * u, 14f * u)
        )
        drawLine(
            brand.scanLine.copy(alpha = 0.9f),
            Offset(left + 24f * u, y),
            Offset(left + 84f * u, y),
            strokeWidth = 5f * u,
            cap = StrokeCap.Round
        )
    }
}
