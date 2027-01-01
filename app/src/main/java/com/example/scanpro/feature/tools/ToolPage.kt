package com.example.scanpro.feature.tools

import com.example.scanpro.core.designsystem.cappedFontScale
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.sp
import com.example.scanpro.core.ui.ThemedDialogBars
import com.example.scanpro.core.designsystem.barTonalElevation
import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.ui.LeaveQuestion
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import com.example.scanpro.core.designsystem.isLargeText
import com.example.scanpro.core.designsystem.bottomBarPadding
import com.example.scanpro.core.designsystem.centredWidth
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.consumeWindowInsets
import com.example.scanpro.feature.tools.edit.target
import com.example.scanpro.feature.tools.pages.actions
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.R
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.input.TextFieldValue
import com.example.scanpro.core.designsystem.FileNameField
import androidx.compose.foundation.ScrollState
import com.example.scanpro.core.designsystem.MainButton
import androidx.compose.runtime.CompositionLocalProvider

/**
 * The one page every tool's options step uses, the way iLovePDF and Acrobat lay out a tool: the file(s) at the top,
 * the choices as cards below, and one sticky button at the bottom that names what will happen ("Compress PDF").
 * Replaces the AlertDialogs that crammed a dozen controls into a pop-up, hid the button below the fold on small
 * phones and clipped at large font sizes.
 *
 * [actionSupport] sits just above the button: an estimate ("About 1.2 MB") or, when [actionEnabled] is false, the
 * reason, so a disabled button is never a silent dead end.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ToolPage(
    title: String,
    onClose: () -> Unit,
    actionLabel: String,
    onAction: () -> Unit,
    actionEnabled: Boolean = true,
    actionIcon: ImageVector? = null,
    /** The action removes something: its button is red. */
    actionDanger: Boolean = false,
    actionSupport: String? = null,
    /**
     * The note above a disabled button is a plain hint, not a complaint: the file is still being read, or nothing has been
     * typed or chosen yet (F878). Red is for what is wrong: a file that cannot be read, a value that cannot be used.
     */
    actionSupportIsHint: Boolean = false,
    topBarActions: @Composable RowScope.() -> Unit = {},
    /** The tool's id: shows its "How it works" demonstration (F195), folded at the foot of the page, when it has one. */
    demoToolId: String? = null,
    /**
     * A longer word on what the tool does, kept in the folded "How it works" card in place of the tool's one-line
     * introduction, so the page does not explain the same thing twice at full weight.
     */
    about: String? = null,
    /** The page's scroll, for a tool that must bring something to the top (F295). */
    scrollState: ScrollState? = null,
    /** Drawn instead of the title bar and not scrolled: the Edit PDF screen's own bars (P2-1). It keeps clear of the status bar itself. */
    barInstead: (@Composable () -> Unit)? = null,
    /** Drawn under the title bar and not scrolled: a preview that stays in view while the choices scroll. */
    header: (@Composable () -> Unit)? = null,
    /** False draws the page in place instead of in a window of its own: for a test that takes a picture of it. */
    windowed: Boolean = true,
    /** Something here was typed or set and would be lost: Back and Close then ask first, with the page's action as Save. */
    unsaved: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val toFileStep = LocalReturnToFileStep.current
    // Change on the file's row closes the page as Close does, question included, but on to the tool's first page.
    var changingFile by rememberSaveable { mutableStateOf(false) }
    val guard = rememberLeaveGuard({ unsaved }, { if (changingFile) toFileStep?.invoke(); onClose() }, onSave = onAction.takeIf { actionEnabled })
    val close = { changingFile = false; guard.close() }
    val frame: @Composable (@Composable () -> Unit) -> Unit = { body ->
        if (windowed) {
            Dialog(
                onDismissRequest = close,
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
                content = { ThemedDialogBars(); body() }
            )
        } else body()
    }
    val changeFile: (() -> Unit)? = if (toFileStep == null) null else { { changingFile = true; guard.close() } }
    frame {
      CompositionLocalProvider(LocalChangeFile provides changeFile) {
        LeaveQuestion(guard)
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    Column {
                        if (barInstead != null) barInstead() else TopAppBar(
                            title = { ToolPageTitle(title) },
                            navigationIcon = {
                                IconButton(onClick = close) {
                                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close))
                                }
                            },
                            actions = topBarActions,
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                        )
                        // W4-B: a tool that has a page of its own says in one line what it does, under its name, where
                        // the first-use introduction dialog used to.
                        LocalToolPageHeader.current?.let { ToolPageDescription(it.description) }
                        header?.invoke()
                    }
                },
                bottomBar = {
                    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp, tonalElevation = barTonalElevation()) {
                        Column(Modifier.fillMaxWidth().bottomBarPadding().imePadding().padding(horizontal = 16.dp, vertical = 10.dp).centredWidth()) {
                            LocalToolOutputName.current?.let { ToolOutputNameLine(it) }
                            if (!actionSupport.isNullOrBlank()) {
                                Text(
                                    actionSupport,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (actionEnabled || actionSupportIsHint) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp)
                                        .testTag(TOOL_PAGE_SUPPORT_TAG)
                                        .semantics { liveRegion = LiveRegionMode.Polite }
                                )
                            }
                            MainButton(
                                onClick = onAction,
                                enabled = actionEnabled,
                                danger = actionDanger,
                                modifier = Modifier.fillMaxWidth().testTag("tool-page-action")
                            ) {
                                if (actionIcon != null) {
                                    Icon(actionIcon, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(actionLabel, textAlign = TextAlign.Center, maxLines = 2)
                            }
                        }
                    }
                }
            ) { padding ->
                val scroll = scrollState ?: rememberScrollState()
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(padding).consumeWindowInsets(padding)
                        .moreBelowFade(scroll, MaterialTheme.colorScheme.background)
                        .verticalScroll(scroll)
                        // The end padding lets the last line clear the button bar and its shadow.
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)
                        .centredWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Declutter (2026-11-19): the file, the main choice and the estimate lead; the demonstration sits
                    // folded below them, one row until it is opened.
                    content()
                    if (demoToolId != null || about != null) ToolDemoCard(demoToolId, about)
                }
            }
        }
      }
    }
}

/**
 * A tool's name in its bar, beside the way out: one line that gets smaller, down to 14 sp, before it is cut. A plain
 * one-line title lost its last letters where Undo, Redo or Help leave it little room on a 360 dp phone.
 */
@Composable
internal fun ToolBarTitle(text: String, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.titleLarge.cappedFontScale()
    Text(
        text, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = style.fontSize),
        modifier = modifier.semantics { heading() }
    )
}

/** How much smaller a tool page's name may get to stay on one line. */
private val PAGE_TITLE_SIZES = listOf(1f, 0.91f, 0.82f)

/**
 * The name of a tool page: a little smaller where that keeps it on one line ("Add stamp or watermark" broke after "or" on a
 * 360 dp phone), and at its full size on more lines where it does not, never cut.
 */
@Composable
internal fun ToolPageTitle(text: String) = BoxWithConstraints {
    val style = MaterialTheme.typography.titleLarge
    val measurer = rememberTextMeasurer()
    val room = constraints.maxWidth
    val part = remember(text, room, style, measurer) {
        PAGE_TITLE_SIZES.firstOrNull { measurer.measure(text, style.copy(fontSize = style.fontSize * it), softWrap = false, maxLines = 1).size.width <= room }
    }
    Text(text, style = style.copy(fontSize = style.fontSize * (part ?: 1f)), maxLines = if (part != null) 1 else 4, modifier = Modifier.semantics { heading() })
}

/** True on a scrolling page while [moreBelowFade] shows that it goes on below the bar; read by the layout tests. */
internal val MoreBelowKey = SemanticsPropertyKey<Boolean>("MoreBelow")

/**
 * Fades the foot of a scrolling page into [background] while there is more below, so a line cut by the button bar
 * reads as "scroll on" and not as a fault. Goes before `verticalScroll` in the chain. Drawn only: it takes no space
 * and no touches, and is gone at the end of the page.
 */
internal fun Modifier.moreBelowFade(scroll: ScrollableState, background: Color): Modifier = this
    .semantics { this[MoreBelowKey] = scroll.canScrollForward }
    .drawWithContent {
        drawContent()
        if (scroll.canScrollForward) {
            val height = MORE_BELOW_FADE.toPx().coerceAtMost(size.height)
            val top = size.height - height
            drawRect(
                Brush.verticalGradient(listOf(background.copy(alpha = 0f), background), startY = top, endY = size.height),
                topLeft = Offset(0f, top), size = Size(size.width, height)
            )
        }
    }

private val MORE_BELOW_FADE = 40.dp

/** A titled group of controls on a [ToolPage]. */
@Composable
internal fun ToolSection(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() }
        )
        content()
    }
}

/**
 * One option of a single choice, as a card: the whole card is the touch target and TalkBack reads it once ("Balanced,
 * radio button, selected"). The old rows had a clickable row holding a clickable RadioButton: two focus stops each.
 * Put the cards in a [ChoiceGroup].
 */
@Composable
internal fun ChoiceCard(
    selected: Boolean,
    title: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            // Large text needs the card's whole width: what stands at its end then stands under the words.
            val under = isLargeText()
            RadioButton(selected = selected, onClick = null, enabled = enabled)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (trailing != null && under) Box(Modifier.padding(top = 6.dp)) { trailing() }
            }
            if (trailing != null && !under) {
                Spacer(Modifier.width(8.dp))
                trailing()
            }
        }
    }
}

/** Holds [ChoiceCard]s so accessibility services treat them as one group of options. */
@Composable
internal fun ChoiceGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/**
 * A short single choice, e.g. JPG / PNG / WebP. Now built on [ChoiceCards] (A1): fill-only selection, labels up to two
 * lines, and a column of option cards at four or more options or when text is larger than 115 %.
 */
@Composable
internal fun <T> SegmentedChoice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    ChoiceCards(options.map { (value, label) -> ChoiceOption(value, label) }, selected, onSelect, modifier)
}

/**
 * Options most people leave as they are, folded under one "More options" row so a tool page leads with its main
 * choice. Folded when the page opens; whatever is chosen inside still applies while it is folded. No box of its own,
 * so cards placed inside are not nested in another card.
 */
@Composable
internal fun MoreOptions(
    modifier: Modifier = Modifier,
    /** What is chosen inside, shown on the folded row (e.g. "JPG"), so nothing that applies is out of sight. */
    summary: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val stateText = stringResource(if (open) R.string.tool_demo_shown else R.string.tool_demo_hidden)
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button) { open = !open }
                .semantics { stateDescription = stateText }
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            val under = isLargeText()
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.tools_more_options),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (under && !summary.isNullOrBlank() && !open) {
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (!under && !summary.isNullOrBlank() && !open) {
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp).widthIn(max = 160.dp)
                )
            }
            Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
        }
    }
}

/** A quiet explanation under a section: what an option does, or a warning that is not an error. */
@Composable
internal fun ToolHint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

/** "Will be saved as Invoice compressed.pdf" with a pencil; tapping it opens [FileNameField] to choose another name. */
@Composable
internal fun ToolOutputNameLine(preview: ToolOutputNamePreview, modifier: Modifier = Modifier) {
    var editing by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = stringResource(R.string.tool_output_rename_cd)) { editing = true }
            .padding(horizontal = 4.dp).coachTarget("tool-output-name").testTag(TOOL_OUTPUT_NAME_TAG),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(R.string.tool_output_will_save_as, preview.name),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 8.dp).size(18.dp))
    }
    if (editing) {
        val start = preview.name.substringBeforeLast('.')
        var value by remember { mutableStateOf(TextFieldValue(start, TextRange(start.length))) }
        val done = { editing = false; preview.onRename(value.text.trim()) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(stringResource(R.string.tool_output_rename_title)) },
            text = {
                FileNameField(
                    value = value, onValueChange = { value = it }, label = stringResource(R.string.save_sheet_name_label),
                    extension = "." + preview.name.substringAfterLast('.', "pdf"), onDone = { if (value.text.isNotBlank()) done() }
                )
            },
            confirmButton = { TextButton(onClick = done, enabled = value.text.isNotBlank()) { Text(stringResource(R.string.common_save)) } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}

/** The note above a tool page's button ([ToolPage]'s actionSupport). */
internal const val TOOL_PAGE_SUPPORT_TAG = "tool-page-support"

internal const val TOOL_OUTPUT_NAME_TAG = "tool-output-name"
