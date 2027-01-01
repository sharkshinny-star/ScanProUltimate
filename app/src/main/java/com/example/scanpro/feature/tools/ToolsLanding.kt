package com.example.scanpro.feature.tools

import com.example.scanpro.core.designsystem.MotionTokens
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalLayoutDirection
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import com.example.scanpro.core.designsystem.softLift
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.example.scanpro.feature.tools.edit.flat
import android.content.Context
import com.example.scanpro.data.prefs.ToolUiPrefs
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
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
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
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.IconTile
import com.example.scanpro.core.designsystem.pressTilt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.annotation.VisibleForTesting
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import kotlinx.coroutines.CoroutineScope

/**
 * What the Tools landing remembers between visits: the tools the user pinned (in the order they pinned them, at most
 * [MAX_PINS]) and the usage that ranks "Most used". Kept in one small preferences file inside this package; nothing leaves the phone.
 */
@Stable
internal class ToolsMemory(private val context: Context, private val scope: CoroutineScope) {
    // Start from the lists read on an earlier visit (2026-11-18): starting empty made Quick access pop in a frame later
    // on every visit to Tools, pushing every section below it about 90dp down.
    var pinned by mutableStateOf(cached?.pinned ?: emptyList())
        private set

    /**
     * The usage record as read when the tab was entered. Kept as it was for the whole visit so the Most used tiles do not
     * jump about while the person looks at them; a new visit reads it again.
     */
    var usage by mutableStateOf(ToolUsageStore.latest ?: ToolUsageStore.Snapshot(emptyMap(), 0))
        private set
    private var usageAt = System.currentTimeMillis()

    /** The tiles of Most used on [forTab]: pins first, then the ranking, then the popular tools. */
    fun mostUsed(forTab: ToolsTab): List<String> = mostUsedFor(forTab, pinned, usage, usageAt)

    /** "Based on what you use" once there are enough runs to go on; "Popular tools" before. */
    val personal: Boolean get() = usage.runs >= MostUsed.RUNS_FOR_PERSONAL

    /** Forgets the counts only. Pins stay. */
    fun resetUsage() {
        ToolUsageStore(context).reset()
        usage = ToolUsageStore.Snapshot(emptyMap(), 0)
    }

    /** Whether Advanced was left open; remembered. (The tab is not: each visit to Tools starts on PDF, see [ToolsPlace].) */
    var advancedOpen by mutableStateOf(cached?.advancedOpen ?: false)
        private set

    /** Reads the saved lists off the main thread (the first preferences read is a disk read). */
    suspend fun load() {
        val read = withContext(Dispatchers.IO) {
            // Through the store for `tools_ui` (C6), same file and keys as before.
            val prefs = ToolUiPrefs(context)
            // Rotate, Extract and PDF to Excel lost their tiles but stay in the catalogue as search-only tools, so an
            // existing pin or recent use of them still resolves.
            // The Image tools tile (`image_tools`) went in F430; a pin or recent use of it moves to its closest
            // successor, Compress image, instead of being dropped (R212); so does one of the "Compress and convert" tile.
            fun read(key: String) = prefs.getString(key, "").orEmpty().split(',').map { RENAMED_IDS[it] ?: it }
                .filter { it in KNOWN_IDS }.distinct()
            Saved(
                pinned = read(KEY_PINNED),
                advancedOpen = prefs.getBoolean(KEY_ADVANCED_OPEN, false)
            )
        }
        pinned = read.pinned
        val snapshot = withContext(Dispatchers.IO) { ToolUsageStore(context).read() }
        // Old Add image / Watermark pins and runs keep their half (On a page / Every page) when they became one tile.
        withContext(Dispatchers.IO) {
            val prefs = ToolUiPrefs(context)
            StampModeMemory.migrate(prefs, prefs.getString(KEY_PINNED, "").orEmpty().split(','), snapshot.usage)
        }
        usageAt = System.currentTimeMillis()
        usage = snapshot
        advancedOpen = read.advancedOpen
        cached = read
    }

    fun toggleAdvanced() {
        advancedOpen = !advancedOpen
        save()
    }

    fun isPinned(id: String) = id in pinned

    /** Pins or unpins [id]; a seventh pin is refused with a short message, since Most used has six places. */
    fun togglePin(id: String) {
        if (id !in pinned && pinned.size >= MAX_PINS) {
            android.widget.Toast.makeText(context, R.string.tools_pin_full, android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        pinned = if (id in pinned) pinned - id else pinned + id
        save()
    }

    /** Groups opened with "Show all" while the Tools tab is on screen; not saved, so each visit starts tidy. */
    var openSections by mutableStateOf(emptySet<String>())
        private set

    fun toggleSection(id: String) {
        openSections = if (id in openSections) openSections - id else openSections + id
    }

    private fun save() {
        val now = Saved(pinned, advancedOpen)
        cached = now
        scope.launch(Dispatchers.IO) {
            ToolUiPrefs(context).edit {
                putString(KEY_PINNED, now.pinned.joinToString(","))
                putBoolean(KEY_ADVANCED_OPEN, now.advancedOpen)
            }
        }
    }

    private data class Saved(val pinned: List<String>, val advancedOpen: Boolean)

    companion object {
        /** Tests start from a first visit: the lists kept for this process are dropped. */
        @VisibleForTesting
        internal fun forgetForTests() { cached = null; ToolUsageStore.forgetForTests() }

        private const val KEY_PINNED = "pinned"
        private const val KEY_ADVANCED_OPEN = "advanced_open"
        const val MAX_PINS = 6

        /** The last lists read or saved in this process, so the next visit has them on its first frame. */
        private @Volatile var cached: Saved? = null
        private val RENAMED_IDS: Map<String, String> = mapOf("image_tools" to "compress_img", "image_choice" to "compress_img", "add_image" to STAMP_WATERMARK_ID, "watermark" to STAMP_WATERMARK_ID)
        private val KNOWN_IDS: Set<String> by lazy { (ALL_TOOLS + CHOOSER_TILES).map { it.id }.toSet() }
    }
}

/**
 * Where the user is on the Tools list: its tab, category, search and scroll. Saved, so closing a tool, turning the screen or
 * coming back from the background finds it as it was; a new [visit] (the Tools tab tapped from another tab) starts at the
 * top of PDF with an empty search. The tool that may be open over the list is not part of it.
 */
internal class ToolsPlace(private val visit: Int, tab: ToolsTab = ToolsTab.PDF, category: String = ALL_CATEGORIES, query: String = "", index: Int = 0, offset: Int = 0) {
    var tab by mutableStateOf(tab)
    var category by mutableStateOf(category)
    var query by mutableStateOf(query)
    val list = LazyListState(index, offset)

    /** Back to how a visit starts; false when it is so already. */
    fun startAfresh(): Boolean {
        if (tab == ToolsTab.PDF && category == ALL_CATEGORIES && query.isEmpty()) return false
        tab = ToolsTab.PDF; category = ALL_CATEGORIES; query = ""
        return true
    }

    companion object {
        /** What was saved in an earlier visit is not brought back. */
        fun saver(visit: Int): Saver<ToolsPlace, Any> = listSaver(
            save = { listOf(it.visit, it.tab.name, it.category, it.query, it.list.firstVisibleItemIndex, it.list.firstVisibleItemScrollOffset) },
            restore = { s ->
                if (s[0] != visit) null
                else ToolsPlace(visit, ToolsTab.valueOf(s[1] as String), s[2] as String, s[3] as String, s[4] as Int, s[5] as Int)
            }
        )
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
internal val TOOL_KEYWORDS = mapOf(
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
    "img2pdf" to "photos pictures jpg png create make pdf",
    CONVERT_TO_PDF_ID to "photos pictures images jpg png word excel powerpoint docx xlsx pptx office document create make",
    TRANSLATE_ID to "translate translation language english hindi arabic french spanish german text convert",
    QR_GENERATOR_ID to "qr code barcode generate create make link url wifi contact vcard text share",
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
    "edit_pdf" to "edit change text words font bold italic size typo correct fix rewrite modify border frame",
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
    "stamp_watermark" to "watermark stamp add image picture photo logo paid approved draft confidential copy received seal insert place overlay signature png text copyright brand every page border frame",
    "sanitise" to "sanitise sanitize remove hidden data clean metadata privacy strip javascript scripts attachments embedded files layers comments form data thumbnails revisions versions redact",
    "annotate" to "annotate annotation highlight highlighter underline strike through strikeout markup mark up comment note sticky pen draw ink arrow box review",
    "header_footer" to "header footer top bottom title date stamp text every page",
    "extract_images" to "pictures photos jpg png save get images",
    "pdf_info" to "metadata properties details title author privacy remove clean exif producer file info photo picture gps location camera music mp3 tags id3 video codec docx word excel powerpoint epub zip json csv",
    "crop_img" to "trim cut photo",
    "compress_img" to "shrink reduce photo kb mb size",
    "convert_img" to "jpg jpeg png webp format change",
    "resize_img" to "dimensions width height pixels scale passport",
    PASSPORT_ID to "passport id visa photo size print sheet studio stamp 35x45 2x2 copies 6 9 12 24 online form upload kb pixels",
    "enhance_img" to "enhance clean auto colour color black white shadow rotate turn flip mirror photo picture",
    "img2text" to "ocr text read words copy extract photo picture recognise recognize",
    "viewer" to "read open view"
)

/** PDF | Images at the top of the Tools page: two equal segments, each at least 48dp tall. */
internal const val TOOLS_TABS_TAG = "tools-tabs"

/** PDF or Images: one rounded track with a raised thumb that slides under the chosen side. */
@Composable
internal fun ToolsTabs(selected: ToolsTab, onSelect: (ToolsTab) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val count = ToolsTab.entries.size
    val side = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val at = animateFloatAsState(
        selected.ordinal.toFloat(), if (rememberMotionEnabled()) spring(dampingRatio = 0.82f, stiffness = 520f) else snap(), label = "toolsTab"
    )
    Box(
        modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp).testTag(TOOLS_TABS_TAG).clip(CircleShape).background(scheme.surfaceContainerHigh).padding(4.dp)
    ) {
        Box(
            Modifier.matchParentSize().graphicsLayer { translationX = at.value * size.width / count * side }
        ) {
            Box(
                Modifier.fillMaxHeight().fillMaxWidth(1f / count).softLift(CircleShape, 4.dp)
                    .background(if (dark) scheme.secondaryContainer else scheme.surfaceContainerLow, CircleShape)
            )
        }
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            ToolsTab.entries.forEach { tab ->
                val on = tab == selected
                val ink by animateColorAsState(if (on) scheme.onSecondaryContainer else scheme.onSurfaceVariant, label = "toolsTabInk")
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(1f).clip(CircleShape).selectable(on, role = Role.Tab) { onSelect(tab) }
                        .heightIn(min = 48.dp).padding(horizontal = 12.dp).testTag("tools-tab-${tab.key}")
                ) {
                    Text(
                        stringResource(if (tab == ToolsTab.PDF) R.string.tools_tab_pdf else R.string.tools_tab_images),
                        style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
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
    "stamp_watermark" to R.string.tools_desc_stamp_watermark,
    "sanitise" to R.string.tools_desc_sanitise,
    "header_footer" to R.string.tools_desc_header_footer,
    "extract_images" to R.string.tools_desc_extract_images,
    "pdf_info" to R.string.tools_desc_pdf_info,
    "page_numbers" to R.string.tools_desc_page_numbers,
    "sign" to R.string.tools_desc_sign,
    "img2pdf" to R.string.tools_desc_img2pdf,
    CONVERT_TO_PDF_ID to R.string.tools_desc_convert_pdf,
    "office" to R.string.tools_desc_office,
    TRANSLATE_ID to R.string.tools_desc_translate,
    QR_GENERATOR_ID to R.string.tools_desc_qr,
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
    PASSPORT_ID to R.string.tools_desc_passport,
    "enhance_img" to R.string.tools_desc_enhance_img,
    "img2text" to R.string.tools_desc_img2text,
    "viewer" to R.string.tools_desc_viewer
)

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
                            OutlinedButton(onClick = onClearSearch, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.tools_no_match_show_all), textAlign = TextAlign.Center)
                            }
                        }
                    }
                } else {
                    hits.forEach { hit ->
                        SearchResultRow(hit) { onLaunch(hit.tool) }
                    }
                }
            }
        }
        return
    }

    if (tab == ToolsTab.IMAGES) {
        // The Images tab: the picture tools as one short group of tiles, the pinned ones first. No Most used here: with
        // six tools it listed every one of them a second time (the owner's report).
        val section = TOOL_SECTIONS.first { it.id == IMAGE_SECTION_ID }
        fadingItem(key = "section-${section.id}", contentType = "tools-header") { PanelHeading(stringResource(section.title), null) }
        val rows = section.tiles.sortedBy { tile -> memory.pinned.indexOf(tile.id).let { if (it < 0) Int.MAX_VALUE else it } }.chunked(perRow)
        rows.forEachIndexed { index, row ->
            fadingItem(key = "section-${section.id}-$index", contentType = "tools-row") {
                ToolCardRow(row, perRow, memory, onLaunch, last = index == rows.lastIndex, group = "image")
            }
        }
        return
    }

    if (category == ALL_CATEGORIES) mostUsedSection(memory, tab, perRow, onLaunch)

    // F140: a heading and then one list item per row of cards, so only the rows on screen are composed when the tab opens
    // (the whole section used to be one item).
    TOOL_SECTIONS.filter { it.id != IMAGE_SECTION_ID && it.tiles.isNotEmpty() && (category == ALL_CATEGORIES || it.id == category) }.forEach { section ->
        fadingItem(key = "section-${section.id}", contentType = "tools-header") {
            PanelHeading(stringResource(section.title), section.subtitle.takeIf { it != 0 }?.let { stringResource(it) })
        }
        // Declutter (2026-11-19): with every group shown, each shows its first two rows and "Show all (n)" for the rest,
        // but only when that hides at least FOLD_MIN_HIDDEN tiles (U18: a fold over one or two tiles costs a tap to save
        // a row). A group chosen with its chip shows all of its tools.
        val limit = perRow * PANEL_ROWS
        val foldable = category == ALL_CATEGORIES && section.tiles.size - limit >= FOLD_MIN_HIDDEN
        val open = !foldable || section.id in memory.openSections
        val rows = (if (open) section.tiles else section.tiles.take(limit)).chunked(perRow)
        rows.forEachIndexed { index, row ->
            fadingItem(key = "section-${section.id}-$index", contentType = "tools-row") {
                ToolCardRow(row, perRow, memory, onLaunch, last = !foldable && index == rows.lastIndex)
            }
        }
        if (foldable) {
            fadingItem(key = "section-${section.id}-more", contentType = "tools-more") {
                PanelShowAll(open = open, total = section.tiles.size, onToggle = { memory.toggleSection(section.id) })
            }
        }
    }

    if (category == ALL_CATEGORIES) {
        // "Advanced": the jobs few people need, folded until asked for; whether it was left open is remembered.
        fadingItem(key = "advanced", contentType = "tools-advanced") {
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
                fadingItem(key = "advanced-$index", contentType = "tools-row") {
                    ToolCardRow(row, perRow, memory, onLaunch, last = index == rows.lastIndex, group = "advanced")
                }
            }
        }
        fadingItem(key = "viewer", contentType = "tools-viewer") {
            Column {
                // One tool does not make a group: a panel with a heading and a single tile looked half empty, so the
                // viewer is one wide row saying what it does.
                WideToolRow(
                    tool = VIEWER_TOOL,
                    pinned = memory.isPinned(VIEWER_TOOL.id),
                    onClick = { onLaunch(VIEWER_TOOL) },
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

/** A list item that fades in when another tab, group or "Show all" brings it, instead of popping up (F1049). */
internal fun androidx.compose.foundation.lazy.LazyListScope.fadingItem(key: String, contentType: String, content: @Composable () -> Unit) =
    item(key, contentType) {
        Box(if (rememberMotionEnabled()) Modifier.animateItem(tween(MotionTokens.MEDIUM_MS), placementSpec = null, fadeOutSpec = null) else Modifier) { content() }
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

/**
 * "Most used" at the top of the PDF tab, one row of tiles (more only when more are pinned): the tools the user pinned, in
 * pin order, then the ones they run most (recent runs count more), then popular tools. A tool here also stays in its own
 * group below, so a second row mostly repeated what follows.
 */
internal fun androidx.compose.foundation.lazy.LazyListScope.mostUsedSection(
    memory: ToolsMemory,
    tab: ToolsTab,
    perRow: Int,
    onLaunch: (PdfToolCard) -> Unit
) {
    val everyTool = ALL_TOOLS + CHOOSER_TILES
    val ids = memory.mostUsed(tab)
    val tools = ids.take(maxOf(perRow, ids.count(memory::isPinned))).mapNotNull { id -> everyTool.firstOrNull { it.id == id } }
    if (tools.isEmpty()) return
    fadingItem(key = "most-used-heading", contentType = "tools-header") {
        var menuOpen by remember { mutableStateOf(false) }
        PanelHeading(
            stringResource(R.string.tools_most_used),
            stringResource(if (memory.personal) R.string.tools_most_used_personal else R.string.tools_most_used_popular),
            trailing = if (memory.usage.runs > 0) {
                {
                    Box {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("most-used-menu")) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.tools_most_used_options))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.tools_most_used_reset)) },
                                modifier = Modifier.testTag("most-used-reset"),
                                onClick = { menuOpen = false; memory.resetUsage() }
                            )
                        }
                    }
                }
            } else null
        )
    }
    val rows = tools.chunked(perRow)
    rows.forEachIndexed { index, row ->
        fadingItem(key = "most-used-$index", contentType = "tools-row") {
            ToolCardRow(row, perRow, memory, onLaunch, last = index == rows.lastIndex, group = "most-used")
        }
    }
}
