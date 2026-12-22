package com.example.scanpro.feature.tools.edit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.cappedFontScale
import com.example.scanpro.core.ui.UndoRedoActions
import com.example.scanpro.feature.viewer.JumpToPageDialog
import kotlin.math.roundToInt

internal const val EDIT_PAGE_COUNTER_TAG = "edit_page_counter"
internal const val EDIT_TITLE_TAG = "edit_bar_title"
internal const val EDIT_MORE_TAG = "edit_bar_more"

/** How long the mode row takes to slide away when typing starts, and back when it ends. */
private const val SLIDE_MILLIS = 180

/**
 * The bars of the Edit PDF screen at the top of an editor's window: the one place that keeps them clear of the status
 * bar (and, sideways, of a cut-out or the navigation bar), so every mode has the same bars in the same place.
 */
@Composable
internal fun EditHostBar(host: EditHost, undo: EditorUndo) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) { host.bar(undo) }
    }
}

/** Whether the keyboard is open in this window. Recomposes when that changes, not for each step of its way up. */
@Composable
internal fun rememberKeyboardOpen(): State<Boolean> {
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    return remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
}

/**
 * A bar that slides up out of the way while [hidden], giving its room to what is under it. [onSlide] is told by how many
 * pixels its height changes on each frame (negative on the way out), so a scrolling page can be held still meanwhile.
 */
@Composable
internal fun SlideAway(hidden: Boolean, onSlide: ((Int) -> Unit)?, content: @Composable () -> Unit) {
    val shown = remember { Animatable(if (hidden) 0f else 1f) }
    val full = remember { intArrayOf(0) }
    val slide by rememberUpdatedState(onSlide)
    LaunchedEffect(hidden) {
        var last = (full[0] * shown.value).roundToInt()
        shown.animateTo(if (hidden) 0f else 1f, tween(SLIDE_MILLIS)) {
            val now = (full[0] * value).roundToInt()
            if (now != last) slide?.invoke(now - last)
            last = now
        }
    }
    val gone by remember { derivedStateOf { shown.value == 0f } }
    // Nothing is left of it once it is away: TalkBack must not find buttons that are not on the screen.
    if (hidden && gone) return
    Box(
        Modifier.clipToBounds().layout { measurable, constraints ->
            val bar = measurable.measure(constraints)
            full[0] = bar.height
            val height = (bar.height * shown.value).roundToInt()
            layout(bar.width, height) { bar.place(0, height - bar.height) }
        }
    ) { content() }
}

/** What an editor puts in the bars besides Undo and Redo: the way out, the page it shows and how to go to another. */
internal class EditLead(
    val onBack: () -> Unit,
    /** The page shown, from 0. */
    val page: Int = 0,
    /** 0 while the PDF is being read: no counter yet. */
    val pageCount: Int = 0,
    /** Goes to a page (from 0); null while the page may not be turned. */
    val onPage: ((Int) -> Unit)? = null,
    /** One 48 dp button right beside the title: how the mode works, or what else it offers. */
    val beside: (@Composable () -> Unit)? = null,
    /** The way out is drawn as a cross and called Close, for an editor that is a tool of its own. */
    val closes: Boolean = false
)

/**
 * The one 56 dp top bar of the PDF editors: the way out, the [titles] with a button right beside it, Undo, Redo, the page
 * shown of how many ("11 / 14", a tap asks which page to go to) and [trailing], which is Save. The buttons and the page
 * are always whole; the title has the rest and gives way to them: the first of [titles] that fits on one line, then the
 * last of them on two or a little smaller, and where neither fits it is left out (the chosen mode is named right below).
 */
@Composable
internal fun EditTopRow(
    titles: List<String>,
    lead: EditLead?,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(modifier.fillMaxWidth().requiredHeight(56.dp).testTag(EDIT_MODE_BAR_TAG), verticalAlignment = Alignment.CenterVertically) {
        if (lead != null) IconButton(onClick = lead.onBack, modifier = Modifier.requiredSize(48.dp)) {
            if (lead.closes) Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close))
            else Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            val density = LocalDensity.current
            val measurer = rememberTextMeasurer()
            val style = MaterialTheme.typography.labelLarge.cappedFontScale().copy(fontWeight = FontWeight.SemiBold)
            val small = MaterialTheme.typography.labelMedium.cappedFontScale(1f).copy(fontWeight = FontWeight.SemiBold)
            val room = constraints.maxWidth - with(density) { (if (lead?.beside != null) 52.dp else 4.dp).roundToPx() }
            val title = remember(titles, style, small, room, density) {
                titles.firstOrNull { measurer.fits(it, style, room, lines = 1) }?.let { it to style }
                    ?: titles.lastOrNull()?.let { last -> listOf(style, small).firstOrNull { measurer.fits(last, it, room, lines = 2) }?.let { last to it } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (title != null) Text(
                    title.first, style = title.second, maxLines = 2,
                    modifier = Modifier.weight(1f, fill = false).padding(start = 4.dp).semantics { heading() }.testTag(EDIT_TITLE_TAG)
                )
                lead?.beside?.let { Box(Modifier.requiredSize(48.dp), contentAlignment = Alignment.Center) { it() } }
            }
        }
        // The shared pair (A7), always just before the page and Save.
        UndoRedoActions(canUndo = canUndo, canRedo = canRedo, onUndo = onUndo, onRedo = onRedo, enabled = enabled)
        if (lead != null && lead.pageCount > 0) EditPageCounter(lead.page, lead.pageCount, lead.onPage)
        trailing?.invoke()
    }
}

/** [EditTopRow] for an editor that is a tool of its own: clear of the status bar, a cross to leave, no Save in it. */
@Composable
internal fun EditToolBar(title: String, lead: EditLead, canUndo: Boolean, canRedo: Boolean, onUndo: () -> Unit, onRedo: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier, color = MaterialTheme.colorScheme.background) {
        EditTopRow(
            listOf(title), lead, canUndo, canRedo, onUndo, onRedo,
            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        )
    }
}

/** Whether [text] fits [room] pixels in at most [lines] lines without a word being broken. */
internal fun TextMeasurer.fits(text: String, style: TextStyle, room: Int, lines: Int): Boolean {
    if (room <= 0) return false
    val laid = measure(text, style, constraints = Constraints(maxWidth = room))
    return laid.lineCount <= lines && laid.multiParagraph.intrinsics.minIntrinsicWidth <= room
}

/** "11 / 14": the page shown and how many there are, on one line whatever the text size. A tap asks which page to go to. */
@Composable
internal fun EditPageCounter(page: Int, pageCount: Int, onPage: ((Int) -> Unit)?) {
    var asking by rememberSaveable { mutableStateOf(false) }
    val spoken = stringResource(R.string.scan_a11y_page_of, page + 1, pageCount)
    val goTo = stringResource(R.string.viewer_go_to_page)
    val long = pageCount >= 100
    // Three figures each side leave less for the title: no spaces and the nominal text size.
    val words = if (long) "${page + 1}/$pageCount" else "${page + 1} / $pageCount"
    Box(
        Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .then(if (pageCount > 1 && onPage != null) Modifier.clickable(role = Role.Button, onClickLabel = goTo) { asking = true } else Modifier)
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .padding(horizontal = if (long) 2.dp else 4.dp)
            .testTag(EDIT_PAGE_COUNTER_TAG),
        contentAlignment = Alignment.Center
    ) {
        Text(
            words, style = MaterialTheme.typography.labelLarge.cappedFontScale(if (long) 1f else 1.3f),
            fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false
        )
    }
    if (asking) JumpToPageDialog(
        pageCount = pageCount, currentPage = page + 1, onDismiss = { asking = false },
        onJump = { wanted -> asking = false; if (wanted != page + 1) onPage?.invoke(wanted - 1) }
    )
}

/** A ⋮ button with a menu; each entry calls the function it is given to close it. */
@Composable
internal fun EditMoreButton(entries: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.requiredSize(48.dp).testTag(EDIT_MORE_TAG)) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.common_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) { entries { open = false } }
    }
}
