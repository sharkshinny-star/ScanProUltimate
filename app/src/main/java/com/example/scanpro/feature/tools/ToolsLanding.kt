package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.edit.flat
import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.ripple
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.clickable
import androidx.compose.material3.SegmentedButton
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.IconTile
import com.example.scanpro.core.designsystem.pressTilt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What the Tools landing remembers between visits: the tools the user pinned (in the order they pinned them) and the
 * last few they used. Kept in one small preferences file inside this package; nothing leaves the phone.
 */
@Stable
internal class ToolsMemory(private val context: Context, private val scope: kotlinx.coroutines.CoroutineScope) {
    // Start from the lists read on an earlier visit (2026-11-18): starting empty made Quick access pop in a frame later
    // on every visit to Tools, pushing every section below it about 90dp down.
    var pinned by mutableStateOf(cached?.pinned ?: emptyList())
        private set
    var recent by mutableStateOf(cached?.recent ?: emptyList())
        private set

    /** The tab last shown (PDF until the user picks Images), and whether Advanced was left open; both are remembered. */
    var tab by mutableStateOf(cached?.tab ?: ToolsTab.PDF)
        private set
    var advancedOpen by mutableStateOf(cached?.advancedOpen ?: false)
        private set

    /** Reads the saved lists off the main thread (the first preferences read is a disk read). */
    suspend fun load() {
        val read = withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            // Rotate, Extract and PDF to Excel lost their tiles but stay in the catalogue as search-only tools, so an
            // existing pin or recent use of them still resolves.
            // The Image tools tile (`image_tools`) went in F430; a pin or recent use of it moves to its closest
            // successor, the Compress or convert images chooser, instead of being dropped (R212).
            fun read(key: String) = prefs.getString(key, "").orEmpty().split(',').map { RENAMED_IDS[it] ?: it }
                .filter { it in KNOWN_IDS }.distinct()
            Saved(
                pinned = read(KEY_PINNED),
                recent = read(KEY_RECENT),
                tab = ToolsTab.entries.firstOrNull { it.key == prefs.getString(KEY_TAB, null) } ?: ToolsTab.PDF,
                advancedOpen = prefs.getBoolean(KEY_ADVANCED_OPEN, false)
            )
        }
        pinned = read.pinned
        recent = read.recent
        tab = read.tab
        advancedOpen = read.advancedOpen
        cached = read
    }

    fun selectTab(value: ToolsTab) {
        if (value == tab) return
        tab = value
        save()
    }

    fun toggleAdvanced() {
        advancedOpen = !advancedOpen
        save()
    }

    fun isPinned(id: String) = id in pinned

    fun togglePin(id: String) {
        pinned = if (id in pinned) pinned - id else pinned + id
        save()
    }

    /** Groups opened with "Show all" while the Tools tab is on screen; not saved, so each visit starts tidy. */
    var openSections by mutableStateOf(emptySet<String>())
        private set

    fun toggleSection(id: String) {
        openSections = if (id in openSections) openSections - id else openSections + id
    }

    /** Called when a tool is opened: it moves to the front of the recent list, which keeps the last four. */
    fun used(id: String) {
        recent = (listOf(id) + recent.filter { it != id }).take(MAX_RECENT)
        save()
    }

    private fun save() {
        val now = Saved(pinned, recent, tab, advancedOpen)
        cached = now
        scope.launch(Dispatchers.IO) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_PINNED, now.pinned.joinToString(","))
                .putString(KEY_RECENT, now.recent.joinToString(","))
                .putString(KEY_TAB, now.tab.key)
                .putBoolean(KEY_ADVANCED_OPEN, now.advancedOpen)
                .apply()
        }
    }

    private data class Saved(val pinned: List<String>, val recent: List<String>, val tab: ToolsTab, val advancedOpen: Boolean)

    companion object {
        /** Tests start from a first visit: the lists kept for this process are dropped. */
        @androidx.annotation.VisibleForTesting
        internal fun forgetForTests() { cached = null }

        private const val PREFS = "tools_ui"
        private const val KEY_PINNED = "pinned"
        private const val KEY_RECENT = "recent"
        private const val KEY_TAB = "tab"
        private const val KEY_ADVANCED_OPEN = "advanced_open"
        private const val MAX_RECENT = 4

        /** The last lists read or saved in this process, so the next visit has them on its first frame. */
        private @Volatile var cached: Saved? = null
        private val RENAMED_IDS: Map<String, String> = mapOf("image_tools" to "image_choice")
        private val KNOWN_IDS: Set<String> by lazy { (ALL_TOOLS + CHOOSER_TILES).map { it.id }.toSet() }
    }
}

@Composable
internal fun rememberToolsMemory(): ToolsMemory {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val memory = remember { ToolsMemory(context, scope) }
    LaunchedEffect(memory) { memory.load() }
    return memory
}

/**
 * Words people actually type for a job, besides the tool's own name ("shrink" finds Compress, "password" finds Protect).
 * English only; the tool names in the user's own language are searched as well.
 */
private val TOOL_KEYWORDS = mapOf(
    "merge" to "join combine put together concatenate",
    "split" to "separate divide cut apart",
    // Organise also rotates and extracts, so it answers for both. Older names (Organise pages, Arrange, Add page
    // numbers, Compress PDF) stay here so search still finds the tools under them (R205).
    "organize" to "organise pages arrange reorder rearrange delete remove pages sort rotate turn flip sideways upside down orientation extract pull out select",
    "delete_pages" to "remove pages erase drop unwanted page discard",
    "add_scan" to "scan camera photo append add pages end attach",
    "rotate" to "turn flip sideways upside down orientation",
    "extract" to "pull out select pages",
    "compress" to "compress pdf shrink reduce smaller size email optimise optimize",
    "page_numbers" to "add page numbers number footer header count paginate numbering",
    "sign" to "signature e-sign autograph initials",
    "watermark" to "stamp draft confidential text overlay copyright brand",
    "img2pdf" to "photos pictures jpg png create make pdf",
    CONVERT_TO_PDF_ID to "photos pictures images jpg png word excel powerpoint docx xlsx pptx office document create make",
    "office" to "word excel powerpoint docx xlsx pptx slides csv document spreadsheet",
    "ocr" to "ocr optical character recognition recognise recognize scan read text searchable image to text",
    "fill" to "form fields sign complete type",
    "pdf2img" to "export pictures jpg png save as images",
    // Excel is a format of PDF to Word, Excel or text, so it answers for it too.
    "pdf2text" to "ocr txt copy words plain text word docx excel xlsx spreadsheet table sheet cells csv",
    "pdf2excel" to "excel xlsx spreadsheet table sheet cells csv",
    "protect" to "password encrypt lock secure",
    "unlock" to "remove password decrypt open",
    "repair" to "fix broken damaged corrupt will not open recover",
    "blank_pages" to "empty white delete remove clean up scan",
    "greyscale" to "grayscale black white monochrome grey gray colour color print ink",
    "edit_pdf" to "edit change text words font bold italic size typo correct fix rewrite modify",
    "invert_pdf" to "invert negative dark mode night reading black background white text colours colors reverse",
    "flatten" to "lock form fields annotations comments stamps uneditable merge layers",
    "crop_pdf" to "crop pdf crop pages trim margins cut edges white space borders auto page size",
    "redact" to "black out hide remove words censor private sensitive erase text names numbers",
    "nup" to "n-up two four pages per sheet print booklet handout grid combine side by side",
    "bookmarks" to "bookmarks outline table of contents toc chapters headings navigation index sections nest",
    "pdfa" to "pdf/a pdfa archive archiving long term preserve iso 19005 embed fonts records library court",
    "compare" to "compare difference diff changes versions revisions track changes redline old new review contract",
    "batch" to "batch many several multiple files bulk all at once chain steps automate repeat compress watermark page numbers protect",
    "redact_box" to "black out draw box area rectangle hide picture photo signature stamp cover region",
    "fill_scan" to "fill scanned form paper form printed form type on lines boxes tick checkbox blanks application flat form no fields write",
    "straighten" to "straighten deskew skew tilt tilted crooked wonky level align rotate slightly scan scanned page fix angle",
    "add_image" to "add image picture photo logo stamp paid approved draft copy received seal insert place overlay signature png",
    "sanitise" to "sanitise sanitize remove hidden data clean metadata privacy strip javascript scripts attachments embedded files layers comments form data thumbnails revisions versions redact",
    "annotate" to "annotate annotation highlight highlighter underline strike through strikeout markup mark up comment note sticky pen draw ink arrow box review",
    "header_footer" to "header footer top bottom title date stamp text every page",
    "extract_images" to "pictures photos jpg png save get images",
    "pdf_info" to "metadata properties details title author privacy remove clean exif producer file info photo picture gps location camera music mp3 tags id3 video codec docx word excel powerpoint epub zip json csv",
    "crop_img" to "trim cut photo",
    "compress_img" to "shrink reduce photo kb mb size",
    "convert_img" to "jpg jpeg png webp format change",
    "resize_img" to "dimensions width height pixels scale passport",
    "enhance_img" to "enhance clean auto colour color black white shadow rotate turn flip mirror photo picture",
    "img2text" to "ocr text read words copy extract photo picture recognise recognize",
    "viewer" to "read open view"
)

internal class SearchHit(val tool: PdfToolCard, val sectionTitle: Int)

private val WORD_BREAK = Regex("[^\\p{L}\\p{M}\\p{N}]+")

/**
 * Whether a typed [word] starts one of the words of [text]. Matching anywhere inside a word made "word" find
 * Protect and Unlock ("pass**word**"); a word start still finds "smaller" from "smal" and "password" from "pass".
 */
internal fun toolSearchMatches(word: String, text: String): Boolean =
    text.split(WORD_BREAK).any { it.startsWith(word) }

private val SPACES_REGEX = Regex("\\s+")

/** One tool's searchable text, lower case: its [name] (title and label) and the [rest] (section and keywords). */
internal class ToolSearchText(val name: String, val rest: String)

/**
 * Words that say nothing about the tool. People type phrases ("combine photos into pdf", "how to compress"), and with
 * every word required one filler word used to leave no result at all (E10). "pdf" counts as filler only next to other
 * words: almost every tool works on a PDF.
 */
private val SEARCH_FILLER = setOf(
    "a", "an", "the", "to", "into", "in", "on", "of", "for", "from", "with", "and", "or", "my", "me", "i", "it", "this",
    "that", "how", "do", "can", "want", "make", "file", "files", "pdf", "pdfs", "please"
)

/**
 * The indices of [texts] that match the typed [words], best first (E10). Filler words are dropped. Tools whose name holds
 * every word come first, then tools whose name, section or keywords hold every word. Within each, tools that hold a
 * typed word whole come before those where it only starts a longer word ("word" puts Office to PDF before the
 * "words" of Edit PDF). When nothing holds every word, the tools that match the most words are offered instead of an
 * empty list.
 */
internal fun rankToolSearch(words: List<String>, texts: List<ToolSearchText>): List<Int> {
    val meaningful = words.filter { it !in SEARCH_FILLER }.ifEmpty { words }
    if (meaningful.isEmpty()) return emptyList()
    fun inName(word: String, t: ToolSearchText) = toolSearchMatches(word, t.name)
    fun anywhere(word: String, t: ToolSearchText) = toolSearchMatches(word, t.name) || toolSearchMatches(word, t.rest)
    fun whole(word: String, t: ToolSearchText) = (t.name.split(WORD_BREAK) + t.rest.split(WORD_BREAK)).any { it == word }
    val full = texts.indices.mapNotNull { i ->
        val t = texts[i]
        val partial = meaningful.count { !whole(it, t) }
        when {
            meaningful.all { inName(it, t) } -> Triple(0, partial, i)
            meaningful.all { anywhere(it, t) } -> Triple(1, partial, i)
            else -> null
        }
    }.sortedWith(compareBy({ it.first }, { it.second })).map { it.third }
    if (full.isNotEmpty()) return full
    return texts.indices
        .map { i -> i to meaningful.count { anywhere(it, texts[i]) } }
        .filter { it.second > 0 }
        .sortedByDescending { it.second }
        .map { it.first }
}

/** Every tool whose name, category or keywords contain every word typed; best (name-first) matches first. */
@Composable
private fun rememberSearchHits(query: String): List<SearchHit> {
    val resources = androidx.compose.ui.platform.LocalResources.current
    return remember(query, resources) { searchTools(query, resources) }
}

/** The search itself: every tool of both tabs, Advanced and the search-only ones included, under its own name. */
internal fun searchTools(query: String, resources: android.content.res.Resources): List<SearchHit> {
    run {
        val words = query.trim().lowercase().split(SPACES_REGEX).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val all = TOOL_SECTIONS.flatMap { section -> section.tools.map { SearchHit(it, section.title) } } +
            SearchHit(VIEWER_TOOL, R.string.tools_section_convert)
        val texts = all.map { hit ->
            ToolSearchText(
                name = resources.getString(hit.tool.title).lowercase() + " " + resources.getString(hit.tool.label).lowercase(),
                rest = resources.getString(hit.sectionTitle).lowercase() + " " + TOOL_KEYWORDS[hit.tool.id].orEmpty()
            )
        }
        return rankToolSearch(words, texts).map { all[it] }
    }
}

/** The search box that heads the landing: filled, pill-shaped, and quiet until it is used. */
@Composable
internal fun ToolSearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.widthIn(max = 488.dp).fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        placeholder = { Text(stringResource(R.string.tools_search_placeholder)) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.tools_search_clear))
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent
        )
    )
}

/** All / Edit / Convert / Secure / Image Tools: one tap narrows the landing to a single short list. */
@Composable
internal fun ToolCategoryChips(selected: String, onSelect: (String) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(selected = selected == ALL_CATEGORIES, onClick = { onSelect(ALL_CATEGORIES) }, label = { Text(stringResource(R.string.tools_category_all)) })
        TOOL_SECTIONS.filter { it.id != IMAGE_SECTION_ID && it.tiles.isNotEmpty() }.forEach { section ->
            FilterChip(selected = selected == section.id, onClick = { onSelect(section.id) }, label = { Text(stringResource(section.title)) })
        }
    }
}

internal const val ALL_CATEGORIES = "all"

/** PDF | Images at the top of the Tools page: two equal segments, each at least 48dp tall. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ToolsTabs(selected: ToolsTab, onSelect: (ToolsTab) -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.material3.SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp)) {
        ToolsTab.entries.forEachIndexed { index, tab ->
            SegmentedButton(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(index, ToolsTab.entries.size),
                modifier = Modifier.heightIn(min = 48.dp).testTag("tools-tab-${tab.key}")
            ) {
                Text(
                    stringResource(if (tab == ToolsTab.PDF) R.string.tools_tab_pdf else R.string.tools_tab_images),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** A list on the Tools tab that Home's "See all" can open it at (F140). */
enum class ToolsFocus(internal val key: String) { RESULTS("results-header"), RECENT_PDFS("recent-header") }

/** One-shot: set by Home just before switching to the Tools tab, taken by the Tools list once it can show it. */
object ToolsFocusRequest {
    val pending = kotlinx.coroutines.flow.MutableStateFlow<ToolsFocus?>(null)
}

/**
 * Scrolls so the row with [key] is at the top. The list lays its rows out lazily, so the key's position is only known once
 * its row has been laid out: start at the end (where Your results and Recent PDFs are) and step back until it shows.
 */
internal suspend fun androidx.compose.foundation.lazy.LazyListState.scrollToKey(key: Any) {
    androidx.compose.runtime.withFrameNanos { }
    scrollToItem((layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
    repeat(40) {
        androidx.compose.runtime.withFrameNanos { }
        layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.let { found ->
            scrollToItem(found.index)
            return
        }
        val first = firstVisibleItemIndex
        if (first == 0) return
        scrollToItem((first - 4).coerceAtLeast(0))
    }
}

/** Which part of a group's panel an item is: the heading on top, rows of tools, the last row. */
internal enum class PanelPart { TOP, MIDDLE, BOTTOM }

private val PanelRadius = 24.dp
private val PanelEdgeWidth = 1.dp

/**
 * Layout revamp (2026-11-18): each group of tools sits on one rounded panel, drawn by its list items in turn (heading,
 * rows, last row), so the page reads as a few tidy blocks instead of a wall of separate grey cards.
 *
 * D2 (2026-12-12): in a dark theme the panel is only about 1.08:1 against the page, so it gets the same 1 dp hairline as
 * the document cards and Settings groups. Each part draws only its share of the outline (the top its top and sides, a
 * middle row its sides, the foot its bottom and sides), so the three read as one outlined card with no line between
 * them. A light theme draws exactly what it did before.
 */
@Composable
private fun Modifier.panel(part: PanelPart): Modifier {
    val shape = when (part) {
        PanelPart.TOP -> RoundedCornerShape(topStart = PanelRadius, topEnd = PanelRadius)
        PanelPart.MIDDLE -> androidx.compose.ui.graphics.RectangleShape
        PanelPart.BOTTOM -> RoundedCornerShape(bottomStart = PanelRadius, bottomEnd = PanelRadius)
    }
    val filled = this.background(MaterialTheme.colorScheme.surfaceContainerLow, shape)
    val edge = panelEdgeColor(MaterialTheme.colorScheme) ?: return filled
    return filled.drawWithCache {
        val stroke = PanelEdgeWidth.toPx()
        val path = panelEdgePath(part, size.width, size.height, PanelRadius.toPx(), stroke)
        val style = Stroke(width = stroke)
        onDrawBehind { drawPath(path, edge, style = style) }
    }
}

/** The panels' hairline: the document cards' and Settings groups' dark edge, or null in a light theme (none drawn). */
internal fun panelEdgeColor(scheme: ColorScheme): Color? =
    if (scheme.surface.luminance() < 0.5f) scheme.outlineVariant.copy(alpha = 0.6f) else null

/**
 * The share of the panel's outline that [part] draws in a [width] by [height] box: an open path, stroked [stroke] wide
 * along a line [stroke] / 2 inside the box so none of it is clipped. The sides run to the very edge where the part
 * meets the next one, so the parts' lines join without a gap or a cross line.
 */
internal fun panelEdgePath(part: PanelPart, width: Float, height: Float, radius: Float, stroke: Float): Path {
    val inset = stroke / 2f
    val left = inset
    val right = width - inset
    val r = radius.coerceAtMost(minOf(width / 2f, height)).coerceAtLeast(inset)
    return Path().apply {
        when (part) {
            PanelPart.TOP -> {
                moveTo(left, height)
                lineTo(left, r)
                arcTo(Rect(left, inset, 2 * r - inset, 2 * r - inset), 180f, 90f, false)
                lineTo(width - r, inset)
                arcTo(Rect(width - 2 * r + inset, inset, right, 2 * r - inset), 270f, 90f, false)
                lineTo(right, height)
            }
            PanelPart.MIDDLE -> {
                moveTo(left, 0f)
                lineTo(left, height)
                moveTo(right, 0f)
                lineTo(right, height)
            }
            PanelPart.BOTTOM -> {
                val bottom = height - inset
                moveTo(left, 0f)
                lineTo(left, height - r)
                arcTo(Rect(left, height - 2 * r + inset, 2 * r - inset, bottom), 180f, -90f, false)
                lineTo(width - r, bottom)
                arcTo(Rect(width - 2 * r + inset, height - 2 * r + inset, right, bottom), 90f, -90f, false)
                lineTo(right, 0f)
            }
        }
    }
}

/**
 * A group's heading at the top of its panel: its name and a few words on what its tools are for, on one line each.
 * Declutter (2026-11-19): the count badge on every panel went; a folded panel's "Show all (n)" says how many there are.
 */
@Composable
private fun PanelHeading(text: String, subtitle: String?) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .panel(PanelPart.TOP)
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() }
        )
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * The heading of the Advanced group, which is also its switch: folded it is the whole panel (rounded all round), open
 * it is the top of the panel like any other heading.
 */
@Composable
private fun FoldingPanelHeading(text: String, subtitle: String, open: Boolean, onToggle: () -> Unit) {
    val shape = if (open) RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp) else RoundedCornerShape(24.dp)
    val action = stringResource(if (open) R.string.tools_advanced_hide else R.string.tools_advanced_show)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClickLabel = action, role = androidx.compose.ui.semantics.Role.Button, onClick = onToggle)
            .testTag("tools-advanced-toggle")
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = if (open) 8.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, modifier = Modifier.size(24.dp))
    }
}

/** How many rows of tiles a group shows before its "Show all (n)" (declutter, 2026-11-19). */
private const val PANEL_ROWS = 2

/** The foot of a folded group's panel: "Show all (n)" opens the rest of its tools, "Show fewer" folds them again. */
@Composable
private fun PanelShowAll(open: Boolean, total: Int, onToggle: () -> Unit) {
    androidx.compose.foundation.layout.Box(
        Modifier
            .fillMaxWidth()
            .panel(PanelPart.BOTTOM)
            .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
    ) {
        TextButton(onClick = onToggle, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(
                if (open) stringResource(R.string.tools_results_show_less) else stringResource(R.string.tools_results_show_all, total),
                style = MaterialTheme.typography.labelLarge
            )
            Spacer(Modifier.width(4.dp))
            Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

/** A heading on the Tools page, with how many tools it holds (F140). */
@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier, count: Int? = null) {
    Row(modifier.padding(top = 18.dp, bottom = 10.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() }
        )
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                count.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
                    .padding(horizontal = 8.dp, vertical = 1.dp)
            )
        }
    }
}

/**
 * One line under each tool's name (F140): what it does, in a few words. The tiles used to be an icon and a name only, so
 * 25 tools read as a wall of names and the less obvious ones (OCR, Repair, Fill form) said nothing about themselves.
 */
internal val TOOL_DESCRIPTIONS: Map<String, Int> = mapOf(
    "merge" to R.string.tools_desc_merge,
    "split" to R.string.tools_desc_split,
    "organize" to R.string.tools_desc_organize,
    "delete_pages" to R.string.tools_desc_delete_pages,
    "add_scan" to R.string.tools_desc_add_scan,
    "redact_choice" to R.string.tools_desc_redact,
    "fill_choice" to R.string.tools_desc_fill,
    "pdf2img_choice" to R.string.tools_desc_pdf2img,
    "headers_choice" to R.string.tools_desc_header_footer,
    "colours_choice" to R.string.tools_desc_greyscale,
    "info_choice" to R.string.tools_desc_pdf_info,
    "image_choice" to R.string.tools_desc_compress_img,
    "rotate" to R.string.tools_desc_rotate,
    "extract" to R.string.tools_desc_extract,
    "compress" to R.string.tools_desc_compress,
    "repair" to R.string.tools_desc_repair,
    "blank_pages" to R.string.tools_desc_blank_pages,
    "greyscale" to R.string.tools_desc_greyscale,
    "edit_pdf" to R.string.tools_desc_edit_pdf,
    "invert_pdf" to R.string.tools_desc_invert_pdf,
    "flatten" to R.string.tools_desc_flatten,
    "crop_pdf" to R.string.tools_desc_crop_pdf,
    "redact" to R.string.tools_desc_redact,
    "nup" to R.string.tools_desc_nup,
    "compare" to R.string.tools_desc_compare,
    "bookmarks" to R.string.tools_desc_bookmarks,
    "pdfa" to R.string.tools_desc_pdfa,
    "batch" to R.string.tools_desc_batch,
    "redact_box" to R.string.tools_desc_redact_box,
    "annotate" to R.string.tools_desc_annotate,
    "fill_scan" to R.string.tools_desc_fill_scan,
    "straighten" to R.string.tools_desc_straighten,
    "add_image" to R.string.tools_desc_add_image,
    "sanitise" to R.string.tools_desc_sanitise,
    "header_footer" to R.string.tools_desc_header_footer,
    "extract_images" to R.string.tools_desc_extract_images,
    "pdf_info" to R.string.tools_desc_pdf_info,
    "page_numbers" to R.string.tools_desc_page_numbers,
    "watermark" to R.string.tools_desc_watermark,
    "sign" to R.string.tools_desc_sign,
    "img2pdf" to R.string.tools_desc_img2pdf,
    CONVERT_TO_PDF_ID to R.string.tools_desc_convert_pdf,
    "office" to R.string.tools_desc_office,
    "ocr" to R.string.tools_desc_ocr,
    "fill" to R.string.tools_desc_fill,
    "pdf2img" to R.string.tools_desc_pdf2img,
    "pdf2text" to R.string.tools_desc_pdf2text,
    "pdf2excel" to R.string.tools_desc_pdf2excel,
    "protect" to R.string.tools_desc_protect,
    "unlock" to R.string.tools_desc_unlock,
    "crop_img" to R.string.tools_desc_crop_img,
    "compress_img" to R.string.tools_desc_compress_img,
    "convert_img" to R.string.tools_desc_convert_img,
    "resize_img" to R.string.tools_desc_resize_img,
    "enhance_img" to R.string.tools_desc_enhance_img,
    "img2text" to R.string.tools_desc_img2text,
    "viewer" to R.string.tools_desc_viewer
)

/**
 * A tool as a card (F140): its icon, its name and one line on what it does. Pressing it shrinks it a touch, so a tap
 * feels answered at once; a long press pins or unpins it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ToolCard(
    tool: PdfToolCard,
    pinned: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    modifier: Modifier = Modifier,
    /** Three or more to a row: the icon and the name, centred. What the tool does is still read out and searchable. */
    compact: Boolean = false
) {
    val name = stringResource(tool.title)
    val description = TOOL_DESCRIPTIONS[tool.id]?.let { stringResource(it) }
    val pinLabel = stringResource(if (pinned) R.string.tools_unpin_action else R.string.tools_pin_action)
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier
            // Tilts towards the finger and springs back, like a physical tile (F197).
            .pressTilt(interaction)
            .clip(RoundedCornerShape(16.dp))
            // On the group's panel a tile has no box of its own, wide or compact (declutter, 2026-11-19: the wide card's
            // own surface made a card inside a card).
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                role = Role.Button,
                onClickLabel = name,
                onClick = onClick,
                onLongClickLabel = pinLabel,
                onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onTogglePin() }
            )
            .semantics {
                // Read once, name then what it does (the texts below are covered by this).
                contentDescription = if (description != null) "$name. $description" else name
                customActions = listOf(CustomAccessibilityAction(pinLabel) { onTogglePin(); true })
            }
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = if (compact) Alignment.CenterHorizontally else Alignment.Start
    ) {
        if (compact) {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                IconTile(tool.icon, tool.tone, size = 48.dp, corner = 15.dp, iconSize = 24.dp)
                if (pinned) {
                    Icon(
                        Icons.Default.PushPin,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.TopEnd).size(14.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                name,
                style = MaterialTheme.typography.labelLarge,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                // Three lines: "PDF to Word, Excel or text" and "Pages per sheet (N-up)" were cut off at two, and the
                // names are longer still in the Indian languages.
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            return@Column
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            IconTile(tool.icon, tool.tone, size = 42.dp, corner = 13.dp, iconSize = 22.dp)
            Spacer(Modifier.weight(1f))
            if (tool.beta) BetaBadge()
            if (pinned) {
                Icon(Icons.Default.PushPin, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (description != null) {
            // One line at most; the whole line is still read out (see the semantics above).
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** A tool on a panel of its own, the full width: icon, name, what it does. A long press pins or unpins it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WideToolRow(tool: PdfToolCard, pinned: Boolean, onClick: () -> Unit, onTogglePin: () -> Unit) {
    val name = stringResource(tool.title)
    val description = TOOL_DESCRIPTIONS[tool.id]?.let { stringResource(it) }
    val pinLabel = stringResource(if (pinned) R.string.tools_unpin_action else R.string.tools_pin_action)
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            // Match the compact tool tiles: the wide row responds to touch with the same gentle physical tilt.
            .pressTilt(interaction)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow, shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f), shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                role = Role.Button,
                onClickLabel = name,
                onClick = onClick,
                onLongClickLabel = pinLabel,
                onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onTogglePin() }
            )
            .semantics {
                contentDescription = if (description != null) "$name. $description" else name
                customActions = listOf(CustomAccessibilityAction(pinLabel) { onTogglePin(); true })
            }
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(tool.icon, tool.tone, size = 48.dp, corner = 15.dp, iconSize = 24.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (description != null) {
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (pinned) Icon(Icons.Default.PushPin, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
    }
}

/** One row of cards, all as tall as the tallest, so a name that wraps doesn't leave its neighbour short. */
@Composable
private fun ToolCardRow(
    tools: List<PdfToolCard>,
    perRow: Int,
    memory: ToolsMemory,
    onLaunch: (PdfToolCard) -> Unit,
    last: Boolean = true,
    /** Names the group in each tile's test tag ("most-used-merge"), since a tool can have a tile in two groups. */
    group: String = "tile"
) {
    Row(
        Modifier
            .fillMaxWidth()
            .panel(if (last) PanelPart.BOTTOM else PanelPart.MIDDLE)
            .padding(horizontal = 8.dp)
            .padding(bottom = if (last) 12.dp else 8.dp)
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        tools.forEach { tool ->
            ToolCard(
                tool = tool,
                pinned = memory.isPinned(tool.id),
                onClick = { memory.used(tool.id); onLaunch(tool) },
                onTogglePin = { memory.togglePin(tool.id) },
                modifier = Modifier.weight(1f).fillMaxHeight().testTag("$group-${tool.id}"),
                compact = perRow >= 3
            )
        }
        // A short last row keeps its cards the same width as the rows above.
        repeat(perRow - tools.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** A pill for the quick-access strip: one tap runs the tool again; a long press pins or unpins it. */
@Composable
private fun QuickToolChip(tool: PdfToolCard, pinned: Boolean, onClick: () -> Unit, onTogglePin: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val pinLabel = stringResource(if (pinned) R.string.tools_unpin_action else R.string.tools_pin_action)
    val name = stringResource(tool.title)
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = name,
                onClick = onClick,
                onLongClickLabel = pinLabel,
                onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onTogglePin() }
            )
            .semantics { customActions = listOf(CustomAccessibilityAction(pinLabel) { onTogglePin(); true }) }
            .padding(start = 8.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(tool.icon, tool.tone, size = 32.dp, corner = 16.dp, iconSize = 18.dp)
        Spacer(Modifier.width(8.dp))
        Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        if (pinned) {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Default.PushPin, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun SearchResultRow(hit: SearchHit, onClick: () -> Unit) {
    val name = stringResource(hit.tool.title)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .combinedClickable(role = Role.Button, onClickLabel = name, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(hit.tool.icon, hit.tool.tone, size = 40.dp, corner = 12.dp, iconSize = 22.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                TOOL_DESCRIPTIONS[hit.tool.id]?.let { stringResource(it) } ?: stringResource(hit.sectionTitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = com.example.scanpro.core.ui.cardTitleLines(),
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * The body of the Tools landing, as list items: search results while a query is typed; otherwise pinned tools, the
 * last few used, and the categories (all of them, or the one chosen). The caller owns the list and the other items.
 */
internal fun androidx.compose.foundation.lazy.LazyListScope.toolsLanding(
    query: String,
    category: String,
    memory: ToolsMemory,
    perRow: Int = 2,
    /** Which tab's tiles to show; a search looks at every tool whatever the tab. */
    tab: ToolsTab = ToolsTab.PDF,
    /** Empties the search, back to every tool (U8, F393); null hides the button. */
    onClearSearch: (() -> Unit)? = null,
    onLaunch: (PdfToolCard) -> Unit
) {
    if (query.isNotBlank()) {
        item(key = "search-results") {
            val hits = rememberSearchHits(query)
            Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.height(4.dp))
                if (hits.isEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.SearchOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.height(12.dp))
                        Text(stringResource(R.string.tools_no_match, query.trim()), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(4.dp))
                        Text(stringResource(R.string.tools_no_match_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        if (onClearSearch != null) {
                            Spacer(Modifier.height(12.dp))
                            androidx.compose.material3.OutlinedButton(onClick = onClearSearch, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.tools_no_match_show_all), textAlign = TextAlign.Center)
                            }
                        }
                    }
                } else {
                    hits.forEach { hit ->
                        SearchResultRow(hit) { memory.used(hit.tool.id); onLaunch(hit.tool) }
                    }
                }
            }
        }
        return
    }

    if (tab == ToolsTab.IMAGES) {
        // The Images tab: the four picture tools as one short group of tiles; nothing else to scroll past.
        val section = TOOL_SECTIONS.first { it.id == IMAGE_SECTION_ID }
        item(key = "section-${section.id}", contentType = "tools-header") { PanelHeading(stringResource(section.title), null) }
        val rows = section.tiles.chunked(perRow)
        rows.forEachIndexed { index, row ->
            item(key = "section-${section.id}-$index", contentType = "tools-row") {
                ToolCardRow(row, perRow, memory, onLaunch, last = index == rows.lastIndex, group = "image")
            }
        }
        return
    }

    val everyTool = ALL_TOOLS + CHOOSER_TILES
    val pinnedTools = memory.pinned.mapNotNull { id -> everyTool.firstOrNull { it.id == id } }
    val recentTools = memory.recent.mapNotNull { id -> everyTool.firstOrNull { it.id == id } }.filter { it !in pinnedTools }

    if (category == ALL_CATEGORIES && (pinnedTools.isNotEmpty() || recentTools.isNotEmpty())) {
        item(key = "quick-access") {
            Column(Modifier.animateContentSize()) {
                SectionTitle(
                    stringResource(
                        when {
                            recentTools.isEmpty() -> R.string.tools_pinned
                            pinnedTools.isEmpty() -> R.string.tools_recent_tools
                            else -> R.string.tools_quick_access
                        }
                    )
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (pinnedTools + recentTools).forEach { tool ->
                        QuickToolChip(
                            tool = tool,
                            pinned = memory.isPinned(tool.id),
                            onClick = { memory.used(tool.id); onLaunch(tool) },
                            onTogglePin = { memory.togglePin(tool.id) }
                        )
                    }
                }
            }
        }
    }

    if (category == ALL_CATEGORIES) {
        // "Most used" (2026-12-06): the eight everyday jobs first; each also keeps its tile in its own group below.
        item(key = "most-used", contentType = "tools-header") { PanelHeading(stringResource(R.string.tools_most_used), null) }
        val rows = toolsById(MOST_USED_TOOL_IDS).chunked(perRow)
        rows.forEachIndexed { index, row ->
            item(key = "most-used-$index", contentType = "tools-row") {
                ToolCardRow(row, perRow, memory, onLaunch, last = index == rows.lastIndex, group = "most-used")
            }
        }
    }

    // F140: a heading and then one list item per row of cards, so only the rows on screen are composed when the tab opens
    // (the whole section used to be one item).
    TOOL_SECTIONS.filter { it.id != IMAGE_SECTION_ID && it.tiles.isNotEmpty() && (category == ALL_CATEGORIES || it.id == category) }.forEach { section ->
        item(key = "section-${section.id}", contentType = "tools-header") {
            PanelHeading(stringResource(section.title), section.subtitle.takeIf { it != 0 }?.let { stringResource(it) })
        }
        // Declutter (2026-11-19): with every group shown, each shows its first two rows (the catalogue lists the
        // most-used tools first) and "Show all (n)" for the rest. A group chosen with its chip shows all of its tools.
        val limit = perRow * PANEL_ROWS
        val foldable = category == ALL_CATEGORIES && section.tiles.size > limit
        val open = !foldable || section.id in memory.openSections
        val rows = (if (open) section.tiles else section.tiles.take(limit)).chunked(perRow)
        rows.forEachIndexed { index, row ->
            item(key = "section-${section.id}-$index", contentType = "tools-row") {
                ToolCardRow(row, perRow, memory, onLaunch, last = !foldable && index == rows.lastIndex)
            }
        }
        if (foldable) {
            item(key = "section-${section.id}-more", contentType = "tools-more") {
                PanelShowAll(open = open, total = section.tiles.size, onToggle = { memory.toggleSection(section.id) })
            }
        }
    }

    if (category == ALL_CATEGORIES) {
        // "Advanced": the jobs few people need, folded until asked for; whether it was left open is remembered.
        item(key = "advanced", contentType = "tools-advanced") {
            FoldingPanelHeading(
                stringResource(R.string.tools_section_advanced),
                stringResource(R.string.tools_subtitle_advanced),
                open = memory.advancedOpen,
                onToggle = { memory.toggleAdvanced() }
            )
        }
        if (memory.advancedOpen) {
            val rows = toolsById(ADVANCED_TOOL_IDS).chunked(perRow)
            rows.forEachIndexed { index, row ->
                item(key = "advanced-$index", contentType = "tools-row") {
                    ToolCardRow(row, perRow, memory, onLaunch, last = index == rows.lastIndex, group = "advanced")
                }
            }
        }
        item(key = "viewer", contentType = "tools-viewer") {
            Column {
                // One tool does not make a group: a panel with a heading and a single tile looked half empty, so the
                // viewer is one wide row saying what it does.
                WideToolRow(
                    tool = VIEWER_TOOL,
                    pinned = memory.isPinned(VIEWER_TOOL.id),
                    onClick = { memory.used(VIEWER_TOOL.id); onLaunch(VIEWER_TOOL) },
                    onTogglePin = { memory.togglePin(VIEWER_TOOL.id) }
                )
                if (memory.pinned.isEmpty()) {
                    Text(
                        stringResource(R.string.tools_pin_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                    )
                }
            }
        }
    }
}

/** Small "Beta" label on a tool whose results depend a lot on the PDF it is given. */
@Composable
internal fun BetaBadge(modifier: Modifier = Modifier) {
    androidx.compose.material3.Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
    ) {
        Text(
            stringResource(R.string.tools_badge_beta),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}
