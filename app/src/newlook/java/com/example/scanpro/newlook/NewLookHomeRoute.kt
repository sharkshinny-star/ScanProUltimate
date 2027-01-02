package com.example.scanpro.newlook

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.PageThumbnail
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.feature.library.LibraryViewModel
import com.example.scanpro.feature.tools.TOOL_SECTIONS
import java.text.DateFormat
import java.util.Date

/**
 * What the app lends the camera-first home: the camera to show, and where each button leads. The app's navigation fills
 * it in when the new look is switched on (`switch-on.patch`); the debug preview fills it in with hand-overs to the app.
 */
class NewLookHost(
    val camera: @Composable (Modifier) -> Unit,
    val openDocument: (String) -> Unit,
    /** Shares a paper straight from the fan; null (no such entry in the app yet) leaves the button out. */
    val shareDocument: ((String) -> Unit)? = null,
    val openTools: () -> Unit,
    val openFiles: () -> Unit,
    val openSearch: () -> Unit,
    val openSettings: () -> Unit,
    val openUnfinished: () -> Unit,
    /** Today's Home can bring in photos and a PDF and leads to the bin; the drawer keeps those ways. */
    val importPhotos: () -> Unit = {},
    val importPdf: () -> Unit = {},
    val openBin: () -> Unit = {}
)

/** The four tools with a large tile of their own. */
private val FEATURED_TOOLS = setOf("merge", "compress", "edit_pdf", "sign")

/** The papers the drawer shows: the recent ones, never one from a locked folder (hidden folders are already left out). */
internal fun newLookPapers(recent: List<DocumentSummary>, lockedFolders: Set<String>, meta: (DocumentSummary) -> String): List<NewLookPaper> =
    recent.filter { it.folderName !in lockedFolders }.map { NewLookPaper(it.id, it.title, meta(it), it.coverPath, it.folderName) }

/**
 * The camera-first home with the app's own data: the recent papers, every tool of the tools catalogue under its
 * heading, and the count of scans that were never saved. A tool opens the Tools screen, where its file is chosen.
 */
@Composable
fun NewLookHomeRoute(host: NewLookHost, library: LibraryViewModel = hiltViewModel()) {
    val overview by library.overview.collectAsStateWithLifecycle()
    val locked by library.lockedFolders.collectAsStateWithLifecycle()
    val unfinished by library.keptScanCount.collectAsStateWithLifecycle()
    val resources = LocalContext.current.resources
    // The language and text size in use: a change of either makes the words again.
    val configuration = LocalConfiguration.current
    val date = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val papers = remember(overview.recent, locked, configuration) {
        newLookPapers(overview.recent, locked) {
            resources.getQuantityString(R.plurals.newlook_pages, it.pageCount, it.pageCount) + ", " + date.format(Date(it.updatedAt))
        }
    }
    val tools = remember(configuration) {
        TOOL_SECTIONS.flatMap { section ->
            val heading = resources.getString(section.title)
            section.tools.map { NewLookTool(it.id, resources.getString(it.title), heading, featured = it.id in FEATURED_TOOLS, icon = it.icon) }
        }
    }
    CameraFirstHome(
        papers = papers, tools = tools, camera = host.camera,
        thumbnail = { paper, m -> PageThumbnail(path = paper.coverPath, modifier = m, shape = RoundedCornerShape(0.dp), contentDescription = null) },
        actions = CameraFirstActions(
            openPaper = host.openDocument, sharePaper = host.shareDocument, openTool = { host.openTools() }, openAllTools = host.openTools,
            openAllFiles = host.openFiles, openSettings = host.openSettings, finishUnfinished = host.openUnfinished, searchInside = host.openSearch,
            importPhotos = host.importPhotos, importPdf = host.importPdf, openBin = host.openBin
        ),
        unfinishedPages = unfinished
    )
}
