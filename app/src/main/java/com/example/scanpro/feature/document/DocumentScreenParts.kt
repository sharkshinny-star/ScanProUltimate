@file:Suppress("SpellCheckingInspection")

package com.example.scanpro.feature.document

import com.example.scanpro.core.designsystem.bottomBarPadding
import com.example.scanpro.core.designsystem.sideBarsPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.systemBarsPadding
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import com.example.scanpro.core.designsystem.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.scanpro.core.designsystem.sharedDocumentTitle
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.scanpro.R
import com.example.scanpro.core.ui.AddMoreThumb
import com.example.scanpro.core.designsystem.Eyebrow
import com.example.scanpro.core.designsystem.IconTile
import com.example.scanpro.core.designsystem.PageThumbnail
import com.example.scanpro.core.designsystem.THUMBNAIL_GRID
import com.example.scanpro.core.designsystem.TileTone
import com.example.scanpro.core.designsystem.TopBarWithProgress
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.intelligence.BusinessCard
import com.example.scanpro.intelligence.DocumentInsights
import com.example.scanpro.intelligence.DocumentIntelligenceEngine
import com.example.scanpro.navigation.isWideWindow
import android.graphics.BitmapFactory
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.unit.LayoutDirection
import com.example.scanpro.core.designsystem.FitText
import com.example.scanpro.core.designsystem.FitTextLines
import com.example.scanpro.core.security.LocalDeviceUnlock
import com.example.scanpro.intelligence.DocumentKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The 52 dp bar from the design: back, the title (with the running task under it while busy) and the actions. */
@Composable
internal fun DocumentTopBar(
    title: String,
    status: String?,
    onBack: () -> Unit,
    documentId: String? = null,
    /** A tap on the title renames the document (U31); null while it cannot be renamed. */
    onTitleClick: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val renameLabel = stringResource(R.string.common_rename)
    // Large text (over 130 %): the name gets a line of its own under the bar, the whole width and up to three lines.
    // Beside the back arrow, the star and the menu it had about 40 % of the bar and read "Acme Sup…" (UX audit
    // 2026-12-19, item 1). A tap still renames, so the small pencil is not needed there.
    val ownLine = LocalDensity.current.fontScale > 1.3f
    val titleBlock: @Composable (Modifier) -> Unit = { modifier ->
        Row(
            modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .then(if (onTitleClick != null) Modifier.clickable(role = Role.Button, onClickLabel = renameLabel, onClick = onTitleClick) else Modifier)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f, fill = false)) {
                com.example.scanpro.core.designsystem.FileNameText(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    // One line while the running task stands under it: with two, the task's words were cut off by the bar (F1016).
                    maxLines = if (ownLine) 3 else if (status.isNullOrBlank()) 2 else 1,
                    tooltip = false,
                    // The title arrives from the Files card it was tapped on (U7, F397).
                    modifier = (if (documentId != null) Modifier.sharedDocumentTitle(documentId) else Modifier).testTag(DOC_TITLE_TAG).semantics { heading() }
                )
                if (!status.isNullOrBlank()) {
                    Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // The pencil says the name can be changed here (Genius Scan, TapScanner and Tiny Scanner do the same).
            if (onTitleClick != null && !ownLine) {
                Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp).size(14.dp))
            }
        }
    }
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
            if (ownLine) Spacer(Modifier.weight(1f)) else titleBlock(Modifier.weight(1f).padding(end = 4.dp))
            actions()
        }
        if (ownLine) titleBlock(Modifier.fillMaxWidth().padding(horizontal = 8.dp))
    }
}

/** The document's name in the top bar (layout tests measure it). */
internal const val DOC_TITLE_TAG = "doc_title"

/** Pages · Text · Insights, with the design's 3 dp underline on the selected tab. */
@Composable
internal fun DocumentTabs(selected: Int, onSelect: (Int) -> Unit) {
    SecondaryTabRow(
        selectedTabIndex = selected,
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.primary,
        indicator = {
            TabRowDefaults.SecondaryIndicator(
                Modifier.tabIndicatorOffset(selected, matchContentSize = false),
                height = 3.dp,
                color = MaterialTheme.colorScheme.primary
            )
        },
        divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)) }
    ) {
        DocumentTab.entries.forEachIndexed { index, item ->
            val isSelected = index == selected
            Tab(
                selected = isSelected,
                onClick = { onSelect(index) },
                // One line that shrinks to fit: "நுண்ணறிவு" used to wrap in the middle of the word (R46).
                text = { FitText(stringResource(item.labelRes), fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium, minScale = 0.5f) },
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun MoveButton(icon: ImageVector, label: String, enabled: Boolean, onClick: (() -> Unit)?) {
    val active = enabled && onClick != null
    // A button that cannot act says why (R132: it was announced as dimmed with no reason, e.g. on a 1-page document).
    val unavailable = stringResource(R.string.doc_move_unavailable)
    IconButton(
        onClick = onClick ?: {},
        enabled = active,
        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { if (!active) stateDescription = unavailable }
    ) {
        // An explicit tint overrides the button's disabled colour, so the dimming is applied here.
        val tint = MaterialTheme.colorScheme.onSurfaceVariant.let { if (active) it else it.copy(alpha = 0.3f) }
        Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp), tint = tint)
    }
}

/** A tool chip: an icon and a short label, with an optional trailing icon for chips that open a menu. */
@Composable
internal fun ActionChip(icon: ImageVector, label: String, enabled: Boolean, trailing: ImageVector? = null, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        enabled = enabled,
        label = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
        trailingIcon = trailing?.let { { Icon(it, contentDescription = null, modifier = Modifier.size(18.dp)) } }
    )
}

/** One way out of the app in the export sheet: what it makes and, under it, what that is. */
@Composable
internal fun ExportRow(icon: ImageVector, title: String, subtitle: String?, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.38f)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(icon, TileTone.Indigo, size = 40.dp, corner = 12.dp, iconSize = 20.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * The document screen's bottom bar on a phone (U6, F396): Share (the export sheet), Add page (camera or photos), Sign
 * and More (the page options sheet, which has every tool). Each is a 48 dp target with its label; the bar keeps clear
 * of the navigation bar.
 */
@Composable
internal fun DocumentActionBar(
    enabled: Boolean,
    canEditPage: Boolean,
    onShare: () -> Unit,
    onAddWithCamera: (() -> Unit)?,
    onAddPhotos: () -> Unit,
    onSign: () -> Unit,
    onMore: () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .bottomBarPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .testTag(DOC_ACTION_BAR_TAG),
            horizontalArrangement = Arrangement.SpaceEvenly,
            // Top, with each action's content from the top too: when a large font wraps one label onto two lines,
            // the icons still sit in one line (design review 2026-12-16).
            verticalAlignment = Alignment.Top
        ) {
            BarAction(Icons.Default.IosShare, stringResource(R.string.common_share), enabled, Modifier.weight(1f), onClick = onShare)
            Box(Modifier.weight(1f)) {
                var choose by remember { mutableStateOf(false) }
                BarAction(Icons.Default.Add, stringResource(R.string.doc_add_page), enabled, Modifier.fillMaxWidth()) {
                    if (onAddWithCamera != null) choose = true else onAddPhotos()
                }
                // The camera first, as on the Pages tab, then photos.
                DropdownMenu(expanded = choose, onDismissRequest = { choose = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.doc_add_page_camera)) },
                        leadingIcon = { Icon(Icons.Default.PhotoCamera, contentDescription = null) },
                        onClick = { choose = false; onAddWithCamera?.invoke() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.doc_add_page_photos)) },
                        leadingIcon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                        onClick = { choose = false; onAddPhotos() }
                    )
                }
            }
            // The short name the edit bars use: Tamil's full word for a signature does not fit a quarter of a phone at 200 %.
            BarAction(Icons.Default.Draw, stringResource(R.string.edit_mode_short_sign), enabled && canEditPage, Modifier.weight(1f), onClick = onSign)
            // A screen reader hears what More opens, as the top bar has a "More options" too.
            BarAction(Icons.Default.MoreHoriz, stringResource(R.string.common_more), enabled && canEditPage, Modifier.weight(1f), stringResource(R.string.doc_page_options), onMore)
        }
    }
}

internal const val DOC_ACTION_BAR_TAG = "docActionBar"

/** Each action's icon in the bottom bar (the icons sit in one line at any font size). */
internal const val DOC_BAR_ICON_TAG = "docBarIcon"

/** Each page cell in the Pages grid (audit row 10 layout test counts columns by it). */
internal const val DOC_PAGE_CELL_TAG = "docPageCell"

@Composable
private fun BarAction(icon: ImageVector, label: String, enabled: Boolean, modifier: Modifier, clickLabel: String? = null, onClick: () -> Unit) {
    Column(
        modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = clickLabel, onClick = onClick)
            .alpha(if (enabled) 1f else 0.38f)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp).testTag(DOC_BAR_ICON_TAG))
        Spacer(Modifier.height(2.dp))
        // Two lines, and smaller before a word is broken or cut: a quarter of a phone is narrow for a long word at 200 %.
        FitTextLines(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, minScale = 0.6f)
    }
}

/** One tool in the per-page sheet. */
@Composable
internal fun SheetRow(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit, tint: Color = MaterialTheme.colorScheme.onSurface) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.38f)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}

/** A card on the Insights tab: a small uppercase mono header over its content. */
@Composable
internal fun InsightCard(header: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 13.dp)) {
            MonoHeader(header)
            Spacer(Modifier.height(6.dp))
            content()
        }
    }
}

/** Small uppercase mono label, as the design uses over cards and page headers. */
@Composable
internal fun MonoHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        letterSpacing = 1.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.semantics { heading() }
    )
}

/** "Label · value" in the Found in the text card; the value in mono so numbers line up. */
@Composable
internal fun FactRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(88.dp))
        SelectionContainer(Modifier.weight(1f)) {
            Text(value, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** A small group label above a row of chips ("This page", "All pages"). */
@Composable
internal fun SubHeaderSmall(value: String) {
    Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { heading() })
}

@Composable
internal fun SubHeader(value: String) {
    Spacer(Modifier.height(16.dp))
    Eyebrow(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(8.dp))
}

@Composable
internal fun MenuItem(label: String, icon: ImageVector, enabled: Boolean = true, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        enabled = enabled,
        onClick = onClick
    )
}

@Composable
internal fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit
) {
    // The whole row is the switch, so a screen reader hears the title, hint and state as one control.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = null)
    }
}

/** True when some page hides content of the original photo: redaction, erasing, or text typed over the old words. */
internal fun ScanDocument.hidesContent(): Boolean = pages.any { page ->
    page.annotations.any {
        it.type == AnnotationType.REDACT || it.type == AnnotationType.ERASE || (it.type == AnnotationType.TEXT && it.background != null)
    }
}

/** A signature waiting to be placed: freshly drawn (and maybe to be kept), or one of the saved ones. */
internal sealed interface PendingSignature {
    /**
     * A drawn signature. [file] is the scratch PNG that keeps it across turning the phone; it is written off the main
     * thread ([writePendingSignature]) when the signature is drawn. After a restore [bitmap] is null until [load] reads
     * the file again, which the placement dialog does on the IO dispatcher (PLAN-perf-3).
     */
    class Drawn(bitmap: Bitmap?, val keep: Boolean, val file: java.io.File) : PendingSignature {
        @Volatile var bitmap: Bitmap? = bitmap
            private set

        /** The signature, read from [file] if it is not in memory. Call it off the main thread. */
        fun load(): Bitmap? = bitmap ?: BitmapFactory.decodeFile(file.absolutePath)
            ?.let { it.copy(Bitmap.Config.ARGB_8888, false) }
            ?.also { bitmap = it }
    }
    class Saved(val file: java.io.File) : PendingSignature
}

/**
 * A new scratch file for one drawn signature in [dir]. Each drawing gets its own name, so a restore never finds the
 * PNG of an earlier signature in place of the one just drawn.
 */
internal fun newSignatureScratch(dir: java.io.File) = java.io.File(dir, "$SIGNATURE_SCRATCH_PREFIX${System.nanoTime()}.png")

private const val SIGNATURE_SCRATCH_PREFIX = "pending_signature"

/**
 * Writes a freshly drawn signature to the scratch file the saver restores it from, off the main thread. It is written
 * to a temporary file and renamed only when complete, so a half-written PNG is never found under [scratch]'s name.
 * Scratch files of earlier signatures in the same folder are removed (cache files of this screen only).
 */
internal suspend fun writePendingSignature(bitmap: Bitmap, scratch: java.io.File) =
    withContext(Dispatchers.IO) {
        val part = java.io.File(scratch.parentFile, scratch.name + ".part")
        val written = runCatching {
            part.outputStream().use { if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) error("compress failed") }
            if (!part.renameTo(scratch)) error("rename failed")
        }.isSuccess
        part.delete()
        scratch.parentFile?.listFiles { f -> f.name.startsWith(SIGNATURE_SCRATCH_PREFIX) && f.name != scratch.name && !f.name.endsWith(".part") }
            ?.forEach { it.delete() }
        written
    }

/**
 * Keeps only a path or a flag: no PNG is compressed or decoded here, as save and restore run on the main thread.
 * A drawn signature keeps the path of its own scratch file, which must be inside [scratchDir] and complete; when the
 * phone turned before it was written, nothing is restored rather than an older signature.
 */
internal fun pendingSignatureSaver(scratchDir: java.io.File) = Saver<PendingSignature?, String>(
    save = { pending ->
        when (pending) {
            null -> ""
            is PendingSignature.Saved -> "S|" + pending.file.absolutePath
            is PendingSignature.Drawn -> "D|" + pending.keep + "|" + pending.file.absolutePath
        }
    },
    restore = { saved ->
        when {
            saved.startsWith("S|") -> java.io.File(saved.removePrefix("S|")).takeIf { it.isFile }?.let { PendingSignature.Saved(it) }
            saved.startsWith("D|") -> {
                val parts = saved.removePrefix("D|").split("|", limit = 2)
                parts.getOrNull(1)?.let { java.io.File(it) }
                    ?.takeIf { it.isFile && it.parentFile?.absolutePath == scratchDir.absolutePath && it.name.startsWith(SIGNATURE_SCRATCH_PREFIX) }
                    ?.let { PendingSignature.Drawn(null, parts[0].toBoolean(), it) }
            }
            else -> null
        }
    }
)

/**
 * What the document screen shows while its pages are read: the same bar and tabs as the loaded screen, on the
 * normal background, with the title and cover the library already had (when it had them), so opening a document
 * from Recent feels instant instead of sliding in a blank page.
 */
@Composable
internal fun DocumentLoadingScreen(title: String?, coverPath: String?, coverVersion: Any?, unavailable: Boolean, onBack: () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            // The same 4dp progress strip as the loaded screen, so its pages don't move down 4dp when they arrive.
            TopBarWithProgress(busy = false) {
                Column(Modifier.sideBarsPadding()) {
                    DocumentTopBar(title = title.orEmpty(), status = null, onBack = onBack)
                    DocumentTabs(selected = DocumentTab.PAGES.ordinal, onSelect = {})
                }
            }
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding).consumeWindowInsets(padding)
                .padding(start = 16.dp, end = 16.dp, top = 12.dp)
        ) {
            if (unavailable) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.doc_unavailable)) }
                return@Column
            }
            val opening = stringResource(R.string.doc_opening_document)
            // Stands in for the chip row, so nothing jumps when the document arrives.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) {
                    Box(
                        Modifier
                            .size(width = 84.dp, height = 32.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            // The first row of the grid: the cover where the first page will be, blank cells beside it.
            val columns = if (isWideWindow()) 4 else 2
            Row(
                Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = opening },
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                repeat(columns) { index ->
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 26.dp)
                    ) {
                        if (index == 0 && coverPath != null) {
                            PageThumbnail(
                                coverPath,
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(210f / 297f),
                                THUMBNAIL_GRID,
                                version = coverVersion,
                                shape = RoundedCornerShape(4.dp),
                                background = MaterialTheme.colorScheme.surfaceContainerLowest,
                                contentDescription = null
                            )
                        } else {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(210f / 297f)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Shown instead of a document whose folder is locked and not opened this session. */
@Composable
internal fun LockedFolderGate(folder: String, onBack: () -> Unit, onUnlocked: () -> Unit) {
    val unlock = LocalDeviceUnlock.current
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.doc_locked_folder_title, folder), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.doc_locked_folder_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = { unlock(onUnlocked) }) { Text(stringResource(R.string.doc_unlock)) }
            TextButton(onClick = onBack) { Text(stringResource(R.string.common_back)) }
        }
    }
}

/**
 * The scan's smart action for the "scan saved" sheet: a business card with contact details, or a receipt or invoice
 * whose total was found; null for anything else.
 */
internal fun scanHighlight(insights: DocumentInsights, card: BusinessCard?, text: String): ScanHighlight? {
    // A receipt or invoice with a total shows the total, even when its text also has a phone number or an email.
    val isBill = insights.kind == DocumentKind.RECEIPT || insights.kind == DocumentKind.INVOICE
    val bill = if (isBill) DocumentIntelligenceEngine.total(text)?.let { ScanHighlight.Bill(insights.kind, it, insights.dates.firstOrNull()) } else null
    return bill ?: card?.let { ScanHighlight.Contact(it.name, it.company ?: it.phones.firstOrNull() ?: it.emails.firstOrNull()) }
}

/** Test tag on the document screen's row of mark-up chips. */
internal const val DOC_MARKUP_ROW_TAG = "doc_markup_row"
internal const val DOC_ALL_PAGES_ROW_TAG = "doc_all_pages_row"

/** Whether a scrolling row fades its end edge because more items lie beyond it (E20); read by tests. */
internal val FadesEnd = SemanticsPropertyKey<Boolean>("FadesEnd")

/**
 * Fades the last 32 dp of a horizontal row to transparent while [active]: the cut-off item then reads as "more this
 * way". The fade sits at the end in the reading direction (the right in English, the left in right-to-left languages).
 */
internal fun Modifier.endFade(active: Boolean): Modifier = if (!active) this else this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fade = 32.dp.toPx().coerceAtMost(size.width / 3f)
        val rtl = layoutDirection == LayoutDirection.Rtl
        val startX = if (rtl) fade else size.width - fade
        val endX = if (rtl) 0f else size.width
        drawRect(
            brush = Brush.horizontalGradient(
                listOf(Color.Black, Color.Transparent),
                startX = startX,
                endX = endX
            ),
            topLeft = androidx.compose.ui.geometry.Offset(if (rtl) 0f else size.width - fade, 0f),
            size = androidx.compose.ui.geometry.Size(fade, size.height),
            blendMode = BlendMode.DstIn
        )
    }

/** The empty page at the end of the page strip: Add page, with the camera first and photos second, as in the bar below. */
@Composable
internal fun AddPageCell(enabled: Boolean, onAddWithCamera: (() -> Unit)?, onAddPhotos: () -> Unit) {
    var choose by remember { mutableStateOf(false) }
    Box {
        AddMoreThumb(stringResource(R.string.doc_add_page), enabled, onClick = { if (onAddWithCamera != null) choose = true else onAddPhotos() })
        DropdownMenu(expanded = choose, onDismissRequest = { choose = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.doc_add_page_camera)) },
                leadingIcon = { Icon(Icons.Default.PhotoCamera, contentDescription = null) },
                onClick = { choose = false; onAddWithCamera?.invoke() }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.doc_add_page_photos)) },
                leadingIcon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                onClick = { choose = false; onAddPhotos() }
            )
        }
    }
}
