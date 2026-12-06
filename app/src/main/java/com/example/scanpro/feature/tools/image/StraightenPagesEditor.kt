package com.example.scanpro.feature.tools.image

import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.edit.ToolDemoHelpButton
import com.example.scanpro.feature.tools.pages.actions
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.imaging.PdfStraightenTools
import com.example.scanpro.imaging.PdfStraightenTools.PageSkew
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One measured page as the list shows it: its tilt. Its small picture is drawn by the row while it is on screen. */
internal class StraightenRow(val skew: PageSkew)

/** The rows' small page pictures are drawn this wide. */
private const val THUMBNAIL_WIDTH = 132

/** The user's choice for each page as "page:1" / "page:0" pairs, kept in saved state; pages not listed follow the rule. */
private fun parseChoices(saved: String): Map<Int, Boolean> = saved.split(';').mapNotNull { part ->
    val (page, on) = part.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
    page.toIntOrNull()?.let { it to (on == "1") }
}.toMap()

private fun encodeChoices(choices: Map<Int, Boolean>) = choices.entries.joinToString(";") { "${it.key}:${if (it.value) 1 else 0}" }

/**
 * Straighten pages (N9): measures each page's tilt and lists the pages with their angle and a switch each. "Straighten
 * pages whose tilt is over 0.3°" turns on every page past that; a page with vector text is already straight and is
 * shown but cannot be chosen. Save hands back the chosen pages' angles. Page pictures come from [images] (tests) or
 * the PDF renderer; [textPages] says which pages have vector text (PDFBox by default).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StraightenPagesEditor(
    uri: Uri,
    onDismiss: () -> Unit,
    onConfirm: (Map<Int, Float>) -> Unit,
    images: AnnotatePageImages? = null,
    textPages: (suspend () -> List<Boolean>)? = null
) {
    val context = LocalContext.current
    var failed by remember(uri) { mutableStateOf(false) }
    val pageImages: AnnotatePageImages? = images ?: run {
        val session by produceState<PdfPreviewSession?>(null, uri) {
            // open() copies on the IO threads and closes what it built when cancelled; wrapped in a second withContext,
            // a cancel landing as it returned lost the open session.
            val ready = try {
                PdfPreviewSession.open(context, uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
            // A file the renderer cannot open says so, instead of measuring for ever.
            if (ready == null) failed = true
            value = ready
            awaitDispose { ready?.close() }
        }
        // On the low-priority thumbnail threads: rows draw their pictures as they scroll into view, and a request whose
        // row has already scrolled away is dropped before it starts.
        session?.let { open -> remember(open) { AnnotatePageImages { page, width -> withContext(BackgroundWork.thumbnails) { open.render(page, width) } } } }
    }
    val rows = remember(uri) { mutableStateListOf<StraightenRow>() }
    var pageCount by remember(uri) { mutableIntStateOf(-1) }
    var auto by rememberSaveable(uri) { mutableStateOf(true) }
    var choices by rememberSaveable(uri) { mutableStateOf("") }
    // Back or Close after changing the page choices asks first (E07); with the defaults untouched it just closes.
    var askDiscard by rememberSaveable(uri) { mutableStateOf(false) }
    val close: () -> Unit = { if (choices.isNotEmpty() || !auto) askDiscard = true else onDismiss() }

    LaunchedEffect(uri, pageImages) {
        val renderer = pageImages ?: return@LaunchedEffect
        rows.clear()
        val text = try {
            textPages?.invoke() ?: PdfStraightenTools.pagesWithText(context, uri)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
        if (text == null || text.isEmpty()) { failed = true; return@LaunchedEffect }
        pageCount = text.size
        for (page in text.indices) {
            if (text[page]) { rows += StraightenRow(PageSkew(page, null, hasText = true)); continue }
            val bitmap = try {
                renderer.render(page, PdfStraightenTools.MEASURE_WIDTH)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
            // Only the angle is kept: a small picture held for every row came to about 50 MB on a 500-page scan.
            val angle = bitmap?.let { b -> withContext(Dispatchers.Default) { runCatching { PdfStraightenTools.estimateSkew(b) }.getOrNull() } }
            rows += StraightenRow(PageSkew(page, angle, hasText = false))
        }
    }

    val chosenMap = parseChoices(choices)
    fun isOn(skew: PageSkew): Boolean {
        if (skew.hasText || skew.angle == null || abs(skew.angle) < 0.01f) return false
        return chosenMap[skew.page] ?: (auto && PdfStraightenTools.straightenByDefault(skew))
    }
    val chosen = rows.filter { isOn(it.skew) }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = { Text(stringResource(R.string.tools_card_straighten), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        navigationIcon = { IconButton(onClick = close) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close)) } },
                        actions = { ToolDemoHelpButton("straighten") }
                    )
                },
                bottomBar = {
                    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
                        Column(Modifier.navigationBarsPadding()) {
                            Button(
                                onClick = { onConfirm(chosen.associate { it.skew.page to it.skew.angle!! }) },
                                enabled = chosen.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).heightIn(min = 52.dp).testTag("straighten_save")
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.straighten_save, chosen.size), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .requiredHeight(56.dp)
                            .clickable { auto = !auto; choices = "" }
                            .padding(horizontal = 16.dp)
                            .testTag("straighten_auto"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.straighten_auto),
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(checked = auto, onCheckedChange = { auto = it; choices = "" })
                    }
                    Text(
                        stringResource(R.string.straighten_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                    val measuring = pageCount < 0 || rows.size < pageCount
                    if (measuring && !failed) {
                        Text(
                            if (pageCount > 0) stringResource(R.string.straighten_measuring, rows.size + 1, pageCount) else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)
                        )
                        LinearProgressIndicator(
                            progress = { if (pageCount > 0) rows.size.toFloat() / pageCount else 0f },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).requiredHeight(4.dp)
                        )
                    }
                    HorizontalDivider(Modifier.padding(top = 6.dp))
                    if (failed) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.annotate_err_preview), style = MaterialTheme.typography.bodyMedium)
                        }
                    } else {
                        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("straighten_list")) {
                            items(rows, key = { it.skew.page }) { row ->
                                StraightenPageRow(row, isOn(row.skew), pageImages) { on ->
                                    choices = encodeChoices(chosenMap + (row.skew.page to on))
                                }
                            }
                        }
                    }
                }
            }
            if (askDiscard) {
                AlertDialog(
                    onDismissRequest = { askDiscard = false },
                    title = { Text(stringResource(R.string.straighten_discard_title)) },
                    text = { Text(stringResource(R.string.straighten_discard_body)) },
                    confirmButton = { TextButton(onClick = { askDiscard = false; onDismiss() }) { Text(stringResource(R.string.annotate_discard)) } },
                    dismissButton = { TextButton(onClick = { askDiscard = false }) { Text(stringResource(R.string.annotate_keep_editing)) } }
                )
            }
        }
    }
}

/** One page: a small picture (shown turned straight when chosen), its number and tilt, and its switch. */
@Composable
private fun StraightenPageRow(row: StraightenRow, on: Boolean, images: AnnotatePageImages?, onChange: (Boolean) -> Unit) {
    val skew = row.skew
    val angle = skew.angle
    val canChoose = !skew.hasText && angle != null && abs(angle) >= 0.01f
    // Drawn while the row is on screen; the session keeps the latest ones in its own bounded cache. A page with vector
    // text has no picture, as before.
    val thumbnail by produceState<Bitmap?>(null, images, skew.page, skew.hasText) {
        if (images == null || skew.hasText) return@produceState
        value = try {
            images.render(skew.page, THUMBNAIL_WIDTH)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .requiredHeight(80.dp)
            .clickable(enabled = canChoose) { onChange(!on) }
            .padding(horizontal = 16.dp)
            .testTag("straighten_row_${skew.page}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.requiredSize(48.dp, 64.dp).clipToBounds().background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            thumbnail?.let { thumb ->
                Image(
                    thumb.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.requiredSize(48.dp, 64.dp).rotate(if (on && angle != null) -angle else 0f)
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.straighten_page, skew.page + 1), style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(
                when {
                    skew.hasText -> stringResource(R.string.straighten_has_text)
                    angle == null -> stringResource(R.string.straighten_unmeasured)
                    abs(angle) < 0.05f -> stringResource(R.string.straighten_straight)
                    else -> stringResource(R.string.straighten_tilt, String.format(androidx.compose.ui.platform.LocalConfiguration.current.locales[0], "%.1f", angle))
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Switch(checked = on, onCheckedChange = onChange, enabled = canChoose)
    }
}
