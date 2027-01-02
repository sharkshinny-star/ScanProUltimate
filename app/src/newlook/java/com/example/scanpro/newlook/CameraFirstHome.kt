package com.example.scanpro.newlook

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.cappedFontScale
import kotlinx.coroutines.launch

/** What the camera-first home asks of the app. Every one is a plain callback, so the screen knows nothing of navigation. */
class CameraFirstActions(
    val openPaper: (String) -> Unit = {},
    /** Null leaves the Share button out of the fan's line. */
    val sharePaper: ((String) -> Unit)? = null,
    val openTool: (String) -> Unit = {},
    val openAllTools: () -> Unit = {},
    val openAllFiles: () -> Unit = {},
    val openSettings: () -> Unit = {},
    val finishUnfinished: () -> Unit = {},
    /** The app's own search, which also reads inside the papers; the drawer's search looks at names only. */
    val searchInside: () -> Unit = {},
    val importPhotos: () -> Unit = {},
    val importPdf: () -> Unit = {},
    val openBin: () -> Unit = {}
)

/**
 * The new look's first screen: the camera, and under it a drawer with the papers fanned out. Pulled up, the drawer
 * holds every paper, the tools and one search for both. The drawer takes the colour of the paper in front.
 *
 * [camera] fills what is left above the drawer's peek; today that is the app's own camera screen, drawn as it is
 * (docs/NEW_LOOK.md says what the second step changes). [thumbnail] draws a paper's first page.
 * [unfinishedPages] above zero shows the line for a scan that was never saved.
 */
@Composable
fun CameraFirstHome(
    papers: List<NewLookPaper>,
    tools: List<NewLookTool>,
    camera: @Composable (Modifier) -> Unit,
    thumbnail: @Composable (NewLookPaper, Modifier) -> Unit,
    actions: CameraFirstActions,
    modifier: Modifier = Modifier,
    unfinishedPages: Int = 0,
    drawer: PullDrawerState = rememberPullDrawerState()
) {
    val scope = rememberCoroutineScope()
    // The fan keeps the newest paper in the middle; a new scan turns the fan to itself.
    val fan = remember(papers) { fanOrder(papers) }
    val pager = rememberPagerState(initialPage = papers.size / 2) { fan.size }
    val newest = papers.firstOrNull()?.id
    LaunchedEffect(newest) { if (fan.isNotEmpty()) pager.scrollToPage(fan.size / 2) }
    val front = fan.getOrNull(pager.currentPage)
    // Room for the phone's own bars: the drawer's peek stands above the bottom one, the open drawer under the top one.
    val bottomBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val topBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // A short screen keeps the camera usable: the peek drops the fan and shows the name and Open only.
    val compact = LocalConfiguration.current.screenHeightDp.dp < NewLookDimens.COMPACT_BELOW
    val peek = (if (compact) NewLookDimens.PEEK_COMPACT else NewLookDimens.PEEK) + bottomBar
    val tone = front?.tone ?: PaperTones.brand
    val colour by animateColorAsState(tone.strong, tween(450), label = "drawer colour")
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var query by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var folder by rememberSaveable { mutableStateOf("") }

    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    Box(modifier.fillMaxSize().background(Color.Black)) {
        camera(Modifier.fillMaxSize().padding(bottom = peek).testTag(NewLookTags.CAMERA))
        val p = drawer.progress
        if (p > 0.01f) {
            // Over the camera while the drawer is up: darkens it and keeps taps away from the shutter underneath.
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f * p))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { scope.launch { drawer.close() } }
            ) {
                if (p > 0.5f) BackToCameraPill(stringResource(R.string.newlook_back_to_camera), { scope.launch { drawer.close() } }, Modifier.align(Alignment.TopCenter).padding(top = topBar + 14.dp))
            }
        }
        PullDrawer(
            state = drawer, colour = colour, peekHeight = peek, topGap = NewLookDimens.TOP_GAP + topBar,
            header = {
                Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    GrabHandle()
                    Row(Modifier.fillMaxWidth().requiredHeight(48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            stringResource(if (drawer.isOpen) R.string.app_name else R.string.newlook_your_papers), Modifier.weight(1f),
                            style = MaterialTheme.typography.titleLarge.cappedFontScale(), fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        if (!drawer.isOpen) PillButton(stringResource(R.string.newlook_see_all), { scope.launch { drawer.open() } }, Modifier.testTag(NewLookTags.SEE_ALL), icon = Icons.Filled.KeyboardArrowUp)
                        RoundIconButton(Icons.Filled.Settings, stringResource(R.string.common_settings), actions.openSettings)
                    }
                }
            },
            peek = {
                Column(Modifier.fillMaxWidth()) {
                    if (front == null) {
                        Box(Modifier.fillMaxWidth().requiredHeight(NewLookDimens.FAN_HEIGHT), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.newlook_empty), Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodyLarge.cappedFontScale(), maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        if (!compact) PaperFan(fan, pager, thumbnail, onTap = { i -> if (i == pager.currentPage) actions.openPaper(fan[i].id) else scope.launch { pager.animateScrollToPage(i) } })
                        Row(Modifier.fillMaxWidth().requiredHeight(52.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(front.title, style = MaterialTheme.typography.titleMedium.cappedFontScale(1.15f), fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(front.meta, style = MaterialTheme.typography.bodySmall.cappedFontScale(1.15f), color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            PillButton(stringResource(R.string.phone_pdfs_open), { actions.openPaper(front.id) }, Modifier.testTag(NewLookTags.OPEN), filled = true, words = colour)
                            actions.sharePaper?.let { share -> RoundIconButton(Icons.Filled.Share, stringResource(R.string.common_share), { share(front.id) }) }
                        }
                    }
                }
            },
            full = {
                Column(Modifier.fillMaxSize()) {
                    SearchPill(query, { query = it }, stringResource(R.string.newlook_search_hint), stringResource(R.string.newlook_clear), Modifier.padding(horizontal = 16.dp))
                    if (query.isBlank()) SegTabs(listOf(stringResource(R.string.newlook_tab_papers), stringResource(R.string.nav_tab_tools)), tab, { tab = it }, colour, Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground,
                        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), modifier = Modifier.padding(top = 14.dp).fillMaxWidth().weight(1f)
                    ) {
                        val q = query.trim()
                        val shownPapers = when {
                            q.isNotEmpty() -> papers.filter { it.title.contains(q, ignoreCase = true) }
                            folder.isNotEmpty() -> papers.filter { it.folder == folder }
                            else -> papers
                        }
                        val shownTools = if (q.isNotEmpty()) tools.filter { it.name.contains(q, ignoreCase = true) } else tools
                        val showPapers = q.isNotEmpty() || tab == 0
                        val showTools = q.isNotEmpty() || tab == 1
                        LazyVerticalGrid(GridCells.Fixed(2), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                            if (q.isEmpty() && tab == 0) {
                                val folders = papers.map { it.folder }.filter { it.isNotBlank() }.distinct()
                                if (folders.isNotEmpty()) item(span = { GridItemSpan(2) }, key = "folders") {
                                    FolderChips(listOf("") + folders, folder, stringResource(R.string.newlook_all), { folder = it })
                                }
                                if (unfinishedPages > 0) item(span = { GridItemSpan(2) }, key = "unfinished") {
                                    UnfinishedRow(stringResource(R.string.newlook_unfinished), stringResource(R.string.newlook_finish), tone, dark, actions.finishUnfinished)
                                }
                            }
                            if (showTools) {
                                val big = if (q.isEmpty()) shownTools.filter { it.featured }.take(4) else emptyList()
                                items(big.size, key = { "big" + big[it].id }) { i -> ToolTile(big[i], PaperTones.all[TILE_TONES[i % TILE_TONES.size]], { actions.openTool(big[i].id) }, Modifier.fillMaxWidth()) }
                                val rest = shownTools - big.toSet()
                                // Under their headings when nothing is searched for; a search shows them in one run.
                                rest.groupBy { if (q.isEmpty()) it.group else "" }.forEach { (heading, group) ->
                                    if (heading.isNotEmpty()) item(span = { GridItemSpan(2) }, key = "group$heading") {
                                        Text(heading, Modifier.padding(start = 6.dp, top = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    items(group, key = { "tool" + it.id }) { t -> ToolRow(t, PaperTones.forKey(t.group), { actions.openTool(t.id) }, Modifier.fillMaxWidth()) }
                                }
                                if (q.isEmpty()) item(span = { GridItemSpan(2) }, key = "alltools") { EndButton(stringResource(R.string.newlook_all_tools), actions.openAllTools) }
                            }
                            if (showPapers) {
                                items(shownPapers, key = { "paper" + it.id }) { paper -> PaperCard(paper, dark, thumbnail, { actions.openPaper(paper.id) }, Modifier.fillMaxWidth()) }
                                if (q.isEmpty()) {
                                    item(span = { GridItemSpan(2) }, key = "allfiles") { EndButton(stringResource(R.string.phone_files_all_files), actions.openAllFiles) }
                                    // What today's Home also offers: bringing in photos or a PDF, and the bin.
                                    item(key = "photos") { EndButton(stringResource(R.string.lib_menu_import_photos), actions.importPhotos) }
                                    item(key = "pdf") { EndButton(stringResource(R.string.lib_menu_import_pdf), actions.importPdf) }
                                    item(span = { GridItemSpan(2) }, key = "bin") { EndButton(stringResource(R.string.lib_menu_recycle_bin), actions.openBin) }
                                }
                            }
                            if (q.isNotEmpty() && shownPapers.isEmpty() && shownTools.isEmpty()) item(span = { GridItemSpan(2) }, key = "none") {
                                Text(stringResource(R.string.newlook_nothing), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (q.isNotEmpty()) item(span = { GridItemSpan(2) }, key = "inside") { EndButton(stringResource(R.string.newlook_search_inside), actions.searchInside) }
                        }
                    }
                }
            }
        )
    }
}

/** The order in which the four large tool tiles take their colours: blue, orange, green, plum. */
private val TILE_TONES = listOf(5, 1, 0, 3)

@Composable
private fun FolderChips(folders: List<String>, chosen: String, allLabel: String, onChoose: (String) -> Unit) {
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(folders.size) { i ->
            val f = folders[i]
            val on = f == chosen
            Box(
                Modifier.requiredHeight(48.dp).clip(RoundedCornerShape(if (on) 24.dp else 14.dp))
                    .background(if (on) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surface)
                    .clickable { onChoose(f) }.padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) { Text(f.ifEmpty { allLabel }, color = if (on) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1) }
        }
    }
}

@Composable
private fun EndButton(text: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().requiredHeight(56.dp).clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surface).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
