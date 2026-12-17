package com.example.scanpro.feature.phonepdfs

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.R
import com.example.scanpro.data.RecentPdf
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.feature.tools.ProcessedFilesViewModel
import com.example.scanpro.feature.tools.RecentPdfRow
import com.example.scanpro.feature.tools.RecentPdfsHeader
import com.example.scanpro.feature.tools.ToolOpenRequest
import com.example.scanpro.feature.tools.ToolResultActions
import com.example.scanpro.feature.tools.ToolResultRow
import com.example.scanpro.feature.tools.ToolUseRequest
import com.example.scanpro.feature.tools.rememberToolResultActions
import kotlinx.coroutines.launch

/** Which full list Files > Processed opens on: what the tools made, or the PDFs opened in ScanPro. */
enum class ProcessedKind {
    RESULTS, OPENED;

    companion object {
        /** The kind named in a navigation argument; anything else opens the results. */
        fun fromArg(name: String?): ProcessedKind = entries.firstOrNull { it.name == name } ?: RESULTS
    }
}

/**
 * The full lists that used to sit at the bottom of the Tools tab ("Made with tools", "Recent PDFs"), now in Files: Home's
 * "See all" for Results and Opened and the "Made in ScanAnyTime" tile open here. Every file keeps what the Tools rows had:
 * Open, Share, Save to device, Use with a tool and Delete (with a confirm and Undo) for results; Open, Use with a tool and
 * Remove from recent (and Clear) for opened PDFs.
 */
@Composable
fun ProcessedFilesRoute(
    initialKind: ProcessedKind,
    onBack: () -> Unit,
    onOpenPdf: (Uri, String) -> Unit,
    onOpenTools: () -> Unit,
    viewModel: ProcessedFilesViewModel = hiltViewModel()
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val results by viewModel.items.collectAsStateWithLifecycle()
    val opened by viewModel.recentPdfs.collectAsStateWithLifecycle()
    val actions = rememberToolResultActions(snackbarHostState, onOpenPdf, onOpenTools, viewModel)
    val unavailable = stringResource(R.string.tools_recent_unavailable)
    ProcessedFilesScreen(
        initialKind = initialKind,
        results = results,
        opened = opened,
        actions = actions,
        onOpenRecent = { pdf ->
            scope.launch {
                if (viewModel.checkRecent(pdf.uri)) onOpenPdf(pdf.uri, pdf.name) else snackbarHostState.showSnackbar(unavailable)
            }
        },
        onUseRecentWithTool = { pdf, tool ->
            scope.launch {
                if (viewModel.checkRecent(pdf.uri)) {
                    ToolUseRequest.pending.value = ToolOpenRequest(tool, pdf.uri)
                    onOpenTools()
                } else {
                    snackbarHostState.showSnackbar(unavailable)
                }
            }
        },
        onForgetRecent = { viewModel.forgetRecent(it.uri) },
        onClearRecent = viewModel::clearRecent,
        onBack = onBack,
        snackbarHostState = snackbarHostState
    )
}

/** The lists themselves, with no view model, so a test can render them with plain data. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProcessedFilesScreen(
    initialKind: ProcessedKind,
    results: List<ToolResultFile>,
    opened: List<RecentPdf>,
    actions: ToolResultActions,
    onOpenRecent: (RecentPdf) -> Unit,
    onUseRecentWithTool: (RecentPdf, String) -> Unit,
    onForgetRecent: (RecentPdf) -> Unit,
    onClearRecent: () -> Unit,
    onBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    var kind by rememberSaveable { mutableStateOf(initialKind) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(stringResource(R.string.phone_files_processed), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.fillMaxSize().widthIn(max = 900.dp)) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = kind == ProcessedKind.RESULTS,
                        onClick = { kind = ProcessedKind.RESULTS },
                        label = { Text(stringResource(R.string.tools_results_title)) },
                        modifier = Modifier.testTag("processed-chip-results")
                    )
                    FilterChip(
                        selected = kind == ProcessedKind.OPENED,
                        onClick = { kind = ProcessedKind.OPENED },
                        label = { Text(stringResource(R.string.home_recent_opened)) },
                        modifier = Modifier.testTag("processed-chip-opened")
                    )
                }
                val empty = if (kind == ProcessedKind.RESULTS) results.isEmpty() else opened.isEmpty()
                if (empty) {
                    Text(
                        stringResource(if (kind == ProcessedKind.RESULTS) R.string.processed_empty_results else R.string.processed_empty_opened),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(32.dp).testTag("processed-empty")
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                        modifier = Modifier.fillMaxSize().testTag("processed-list")
                    ) {
                        if (kind == ProcessedKind.RESULTS) {
                            items(results, key = { "result:" + it.file.path }, contentType = { "tool_result" }) { item ->
                                // A deleted result fades out while the rest glide up (F146).
                                Box(Modifier.animateItem().testTag("processed-row")) {
                                    ToolResultRow(
                                        item = item,
                                        onOpen = { actions.open(item) },
                                        onShare = { actions.share(item) },
                                        onSave = { actions.save(item) },
                                        onUseWith = { tool -> actions.useWithTool(item, tool) },
                                        onDelete = { actions.delete(item) }
                                    )
                                }
                            }
                        } else {
                            item(key = "opened-header") { RecentPdfsHeader(onClear = onClearRecent) }
                            items(opened, key = { it.uri.toString() }, contentType = { "recent_pdf" }) { pdf ->
                                Box(Modifier.animateItem().testTag("processed-row")) {
                                    RecentPdfRow(
                                        pdf = pdf,
                                        onOpen = { onOpenRecent(pdf) },
                                        onUseWith = { tool -> onUseRecentWithTool(pdf, tool) },
                                        onRemove = { onForgetRecent(pdf) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
