package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.edit.kind
import android.net.Uri
import com.example.scanpro.core.util.formatBytes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.animateColorAsState
import android.text.format.DateUtils
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.data.RecentPdf
import com.example.scanpro.data.ToolResultFile
import androidx.annotation.StringRes
import com.example.scanpro.core.ui.cardTitleLines

/**
 * What Home's one "Recent" section shows (F140). Home used to stack a "Recent files" strip (opened PDFs and tool
 * results, with its own chips) on top of the "Recent" scans grid: two recent sections, one under the other. Now there is
 * one heading and these chips pick the kind; only kinds that have something get a chip.
 */
enum class HomeRecentKind(@StringRes val label: Int) {
    SCANS(R.string.home_recent_scans),
    OPENED(R.string.home_recent_opened),
    RESULTS(R.string.tools_results_title)
}

@Composable
fun HomeRecentKindChips(
    kinds: List<HomeRecentKind>,
    selected: HomeRecentKind,
    onSelect: (HomeRecentKind) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        kinds.forEach { kind ->
            FilterChip(selected = kind == selected, onClick = { onSelect(kind) }, label = { Text(stringResource(kind.label)) })
        }
    }
}

/** One card of Home's Recent row (F140): a scan, an opened PDF or a tool result, all drawn the same way. */
class HomeRecentItem(
    val key: String,
    val title: String,
    val caption: String,
    val badge: String? = null,
    val selected: Boolean = false,
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)? = null,
    /**
     * A menu opened by a long-press (an opened PDF's or a tool result's actions); drawn inside the card's own box so it
     * opens beside it. When set, it takes the long-press from [onLongClick].
     */
    val menu: (@Composable (expanded: Boolean, onDismiss: () -> Unit) -> Unit)? = null,
    val thumbnail: @Composable (Modifier) -> Unit
)

/**
 * What Home's file cards can do beyond opening: the menu of a tool result (Open, Share, Save to device, Use with a tool,
 * Delete), of an opened PDF (Open, Use with a tool, Remove from recent, Clear recent PDFs), and where "See all" for results
 * goes (Files > Processed). These lists used to be on the Tools tab.
 */
class HomeFileActions internal constructor(
    internal val results: ToolResultActions,
    val onUseRecentWithTool: (RecentPdf, String) -> Unit,
    val onForgetRecent: (RecentPdf) -> Unit,
    val onClearRecent: () -> Unit,
    val onSeeAllResults: () -> Unit
)

/**
 * Card size: portrait, like a page; two and a half fit across a phone, so the row reads as one that scrolls. Smaller than
 * the first 130 x 175 dp (UI pass 2026-12-11, item 2), which put every card's name below the fold on Home.
 */
private val RecentCardWidth = 116.dp
internal val RecentThumbHeight = 150.dp
private val RecentCardShape = RoundedCornerShape(16.dp)
private val RecentOuterShape = RoundedCornerShape(18.dp)

/**
 * Home's Recent row (F140): one sideways row of identical portrait cards whichever chip is chosen, the way iLovePDF's home
 * shows recent files. Scans used to be a two-column grid and files a smaller row, so the layout jumped when the chip
 * changed, and a single scan left half the grid empty.
 */
@Composable
fun HomeRecentRow(items: List<HomeRecentItem>, modifier: Modifier = Modifier) {
    LazyRow(
        modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(items, key = { it.key }, contentType = { "home_recent_card" }) { HomeRecentCard(it) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeRecentCard(item: HomeRecentItem) {
    var menuOpen by remember { mutableStateOf(false) }
    val outline by animateColorAsState(
        if (item.selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        label = "recentOutline"
    )
    val hasMenu = item.menu != null
    val longClickLabel = when {
        hasMenu -> stringResource(R.string.home_recent_more_actions)
        item.onLongClick != null -> stringResource(if (item.selected) R.string.lib_card_deselect else R.string.lib_card_select)
        else -> null
    }
    val onLongClick: (() -> Unit)? = if (hasMenu) ({ menuOpen = true }) else item.onLongClick
    Box {
        Column(
            Modifier
                .width(RecentCardWidth)
                .clip(RecentOuterShape)
                .combinedClickable(
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.tools_recent_open),
                    onClick = item.onClick,
                    onLongClickLabel = longClickLabel,
                    onLongClick = onLongClick
                )
                // Only cards that can be selected (long-press) say whether they are; opened PDFs and results said "not selected".
                .semantics { if (item.onLongClick != null) selected = item.selected }
                .padding(bottom = 4.dp)
        ) {
            Box(
                Modifier
                    .size(width = RecentCardWidth, height = RecentThumbHeight)
                    .clip(RecentCardShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(if (item.selected) 2.5.dp else 1.dp, outline, RecentCardShape)
            ) {
                item.thumbnail(Modifier.fillMaxSize())
                item.badge?.let { TypeBadge(it, Modifier.align(Alignment.TopStart).padding(8.dp)) }
                if (item.selected) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        shadowElevation = 2.dp,
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = stringResource(R.string.lib_cd_selected),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            // The whole name on up to two lines: a middle ellipsis on a narrow card left only "ed.pdf" of every result.
            Text(
                item.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = cardTitleLines(),
                // Every card the same height: the row is as tall as its tallest visible card, so it grew and shrank while
                // scrolled sideways past one- and two-line titles, moving everything below it.
                minLines = cardTitleLines(),
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            Text(
                item.caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 1.dp)
            )
        }
        item.menu?.invoke(menuOpen) { menuOpen = false }
    }
}

/** The file type on a card's corner, in the colour people know it by, so an Office or zip result isn't a blank page. */
@Composable
private fun TypeBadge(label: String, modifier: Modifier = Modifier) {
    Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = Color.White,
        modifier = modifier
            .background(typeColour(label), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

private fun typeColour(label: String): Color = when (label) {
    "PDF" -> Color(0xFFC62828)
    "DOCX", "DOC" -> Color(0xFF2B579A)
    "XLSX", "XLS", "CSV" -> Color(0xFF1E7145)
    "PPTX", "PPT" -> Color(0xFFB7472A)
    "ZIP" -> Color(0xFF6D4C41)
    "JPG", "JPEG", "PNG", "WEBP", "HEIC" -> Color(0xFF00796B)
    else -> Color(0xFF455A64)
}

/**
 * "2 min. ago", "3 hours ago", "Yesterday" or a short date ("9 Oct", "Oct 9"; "Oct 2025" for an earlier year): when,
 * the way the phone says it in its own language. Short because a full date ("October 9, 2026") was always cut on the
 * narrow cards.
 */
internal fun recentTime(time: Long, now: Long): String {
    val year = java.util.Calendar.getInstance()
    year.timeInMillis = time
    val then = year.get(java.util.Calendar.YEAR)
    year.timeInMillis = now
    if (now - time >= DateUtils.WEEK_IN_MILLIS && then != year.get(java.util.Calendar.YEAR)) {
        // The context is only read for times of day, which this does not show.
        return DateUtils.formatDateTime(
            null,
            time,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_MONTH_DAY or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_YEAR
        )
    }
    return DateUtils.getRelativeTimeSpanString(
        time,
        now,
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE or DateUtils.FORMAT_ABBREV_MONTH
    ).toString()
}

/** Opened PDFs or tool results as Home cards: name without its extension, a caption, and the type on the corner. */
@Composable
fun fileRecentItems(
    kind: HomeRecentKind,
    recentPdfs: List<RecentPdf>,
    toolResults: List<ToolResultFile>,
    onOpenPdf: (Uri, String) -> Unit,
    onOpenResult: (ToolResultFile) -> Unit,
    now: Long,
    actions: HomeFileActions? = null
): List<HomeRecentItem> {
    val context = LocalContext.current
    val opened = stringResource(R.string.home_recent_opened)
    return if (kind == HomeRecentKind.RESULTS) {
        toolResults.take(STRIP_MAX).map { r ->
            HomeRecentItem(
                key = "r:" + r.file.path,
                title = r.file.nameWithoutExtension,
                caption = listOfNotNull(
                    r.sizeBytes.takeIf { it > 0 }?.let { formatBytes(context, it) },
                    recentTime(r.modifiedAt, now)
                ).joinToString(" · "),
                badge = r.file.extension.uppercase().ifBlank { null },
                onClick = { onOpenResult(r) },
                menu = actions?.let { a -> { expanded, dismiss -> ToolResultMenu(r, a.results, expanded, dismiss) } },
                thumbnail = { m ->
                    FileThumbnail(r.file, r.file.extension, "${r.file.path}|${r.modifiedAt}|card", m, renderHeight = RecentThumbHeight)
                }
            )
        }
    } else {
        recentPdfs.take(STRIP_MAX).map { p ->
            HomeRecentItem(
                key = "p:" + p.uri,
                title = p.name.substringBeforeLast('.', p.name).ifBlank { p.name },
                caption = "$opened · ${recentTime(p.openedAt, now)}",
                badge = "PDF",
                onClick = { onOpenPdf(p.uri, p.name) },
                menu = actions?.let { a ->
                    { expanded, dismiss ->
                        RecentPdfMenu(
                            name = p.name,
                            expanded = expanded,
                            onDismiss = dismiss,
                            onOpen = { onOpenPdf(p.uri, p.name) },
                            onUseWithTool = { tool -> a.onUseRecentWithTool(p, tool) },
                            onRemove = { a.onForgetRecent(p) },
                            onClear = a.onClearRecent
                        )
                    }
                },
                thumbnail = { m -> FileThumbnail(p.uri, "pdf", "${p.uri}|${p.openedAt}|card", m, renderHeight = RecentThumbHeight) }
            )
        }
    }
}

/** Home shows this many; Files > Processed lists every result. */
private const val STRIP_MAX = 12
