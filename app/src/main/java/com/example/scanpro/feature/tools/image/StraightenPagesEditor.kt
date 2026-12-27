package com.example.scanpro.feature.tools.image

import androidx.compose.ui.text.style.TextAlign
import com.example.scanpro.core.designsystem.scenes.PageOutlineArea
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.designsystem.barTonalElevation
import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.ui.LeaveQuestion
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.BoxWithConstraints
import com.example.scanpro.core.designsystem.bottomBarPadding
import com.example.scanpro.core.designsystem.centredWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.toolActionLabel
import com.example.scanpro.feature.tools.edit.ToolDemoHelpButton
import com.example.scanpro.feature.tools.pages.actions
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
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
import com.example.scanpro.core.ui.rememberPdfPreviewSession
import com.example.scanpro.imaging.PdfStraightenTools
import com.example.scanpro.imaging.PdfStraightenTools.PageSkew
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalConfiguration
import com.example.scanpro.core.designsystem.MainButton

/** One measured page as the list shows it: its tilt. Its small picture is drawn by the row while it is on screen. */
internal class StraightenRow(val skew: PageSkew)

/** The rows' small page pictures are drawn this wide. */
private const val THUMBNAIL_WIDTH = 132

/** The user's choice for each page as "page:1" / "page:0" pairs, kept in saved state; pages not listed follow the rule. */
private fun parseChoices(saved: String): Map<Int, Boolean> = saved.split(';').mapNotNull { part ->
    val (page, on) = part.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
    page.toIntOrNull()?.let { it to (on == "1") }
}.toMap()

/** The angle maths of the detail view, pure so it can be tested. */
internal object StraightenMath {
    const val STEP = 0.5f

    /** [angle] nudged by [delta] degrees, kept to one decimal and inside the engine's limit (±15°). */
    fun nudge(angle: Float, delta: Float): Float = clamp(Math.round((angle + delta) * 10f) / 10f)

    fun clamp(angle: Float): Float = angle.coerceIn(-PdfStraightenTools.MAX_ANGLE, PdfStraightenTools.MAX_ANGLE)

    /** A slider value as an angle: one decimal, inside the limit. */
    fun fromSlider(value: Float): Float = clamp(Math.round(value * 10f) / 10f)

    /** "All" turns on every page that can be turned (a page with text only when [includeText]); "none" turns every page off. */
    fun choicesFor(rows: List<PageSkew>, on: Boolean, includeText: Boolean = false): Map<Int, Boolean> =
        rows.associate { it.page to (on && ((!it.hasText && it.angle != null && abs(it.angle) >= 0.01f) || (includeText && it.hasText))) }

    fun parseAngles(saved: String): Map<Int, Float> = saved.split(';').mapNotNull { part ->
        val bits = part.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
        val page = bits[0].toIntOrNull() ?: return@mapNotNull null
        val angle = bits[1].toFloatOrNull() ?: return@mapNotNull null
        page to angle
    }.toMap()

    fun encodeAngles(angles: Map<Int, Float>): String = angles.entries.joinToString(";") { "${it.key}:${it.value}" }
}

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
        // A file the renderer cannot open says so, instead of measuring for ever.
        val session by rememberPdfPreviewSession(uri, onFailed = { failed = true })
        // On the low-priority thumbnail threads: rows draw their pictures as they scroll into view, and a request whose
        // row has already scrolled away is dropped before it starts.
        session?.let { open -> remember(open) { AnnotatePageImages { page, width -> withContext(BackgroundWork.thumbnails) { open.render(page, width) } } } }
    }
    val rows = remember(uri) { mutableStateListOf<StraightenRow>() }
    var pageCount by remember(uri) { mutableIntStateOf(-1) }
    var auto by rememberSaveable(uri) { mutableStateOf(true) }
    var choices by rememberSaveable(uri) { mutableStateOf("") }
    // Angles the person set by hand in the detail view, "page:angle" pairs; the measured angle applies to the rest.
    var overrides by rememberSaveable(uri) { mutableStateOf("") }
    // The page open in the large before/after view, -1 when none.
    var detail by rememberSaveable(uri) { mutableIntStateOf(-1) }
    val scope = rememberCoroutineScope()
    // Back or Close after changing the page choices asks first (E07); with the defaults untouched it just closes.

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
    val angleMap = StraightenMath.parseAngles(overrides)
    /** The angle a page would be turned by: the hand-set one, else the measured one. */
    fun angleOf(skew: PageSkew): Float? = angleMap[skew.page] ?: skew.angle
    fun isOn(skew: PageSkew): Boolean {
        val angle = angleOf(skew)
        // A page with real text is skipped unless the person chose "Straighten anyway".
        if (skew.hasText) return chosenMap[skew.page] == true && angle != null && abs(angle) >= 0.01f
        if (angle == null || abs(angle) < 0.01f) return false
        return chosenMap[skew.page] ?: (auto && PdfStraightenTools.straightenByDefault(skew))
    }
    val chosen = rows.filter { isOn(it.skew) }
    val save = { onConfirm(chosen.associate { it.skew.page to angleOf(it.skew)!! }) }
    val measuring = pageCount < 0 || rows.size < pageCount
    val guard = rememberLeaveGuard(
        {
            // A page switched off and on again, or put back to its measured angle, is no change.
            !auto || rows.any { row ->
                val skew = row.skew
                val before = !skew.hasText && skew.angle != null && abs(skew.angle) >= 0.01f && PdfStraightenTools.straightenByDefault(skew)
                isOn(skew) != before || (before && angleOf(skew) != skew.angle)
            } || (measuring && (choices.isNotEmpty() || overrides.isNotEmpty()))
        },
        onDismiss, onSave = save.takeIf { chosen.isNotEmpty() }, changedPages = { chosen.size }
    )
    val close = guard::close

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
                    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp, tonalElevation = barTonalElevation()) {
                        Column(Modifier.bottomBarPadding()) {
                            MainButton(
                                onClick = save,
                                enabled = chosen.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).centredWidth().testTag("straighten_save")
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(toolActionLabel("straighten", chosen.size))
                            }
                        }
                    }
                }
            ) { padding ->
                val head = @Composable {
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
                    if (rows.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { choices = encodeChoices(StraightenMath.choicesFor(rows.map { it.skew }, true)) }, modifier = Modifier.heightIn(min = 48.dp).testTag("straighten_all")) {
                                Text(stringResource(R.string.r7_st_all), maxLines = 2)
                            }
                            TextButton(onClick = { choices = encodeChoices(StraightenMath.choicesFor(rows.map { it.skew }, false)) }, modifier = Modifier.heightIn(min = 48.dp).testTag("straighten_none")) {
                                Text(stringResource(R.string.r7_st_none), maxLines = 2)
                            }
                        }
                    }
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
                }
                BoxWithConstraints(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                    // A phone on its side: the switch and the note scroll with the pages, or the pages get a strip.
                    val tight = maxHeight < 320.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                    Column(Modifier.fillMaxSize()) {
                        if (!tight || failed) {
                            head()
                            HorizontalDivider(Modifier.padding(top = 6.dp))
                        }
                        if (failed) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Text(stringResource(R.string.annotate_err_preview), style = MaterialTheme.typography.bodyMedium)
                            }
                        } else {
                            LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("straighten_list")) {
                                if (tight) item(key = "head") { Column(Modifier.fillMaxWidth()) { head() } }
                                items(rows, key = { it.skew.page }) { row ->
                                    StraightenPageRow(row, isOn(row.skew), angleOf(row.skew), pageImages, onOpen = { detail = row.skew.page }) { on ->
                                        choices = encodeChoices(chosenMap + (row.skew.page to on))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            rows.firstOrNull { it.skew.page == detail }?.let { row ->
                val skew = row.skew
                StraightenDetail(
                    page = skew.page,
                    images = pageImages,
                    angle = angleOf(skew) ?: 0f,
                    measured = skew.angle,
                    hasText = skew.hasText,
                    textOn = chosenMap[skew.page] == true,
                    onAngle = { value ->
                        overrides = StraightenMath.encodeAngles(angleMap + (skew.page to value))
                        choices = encodeChoices(chosenMap + (skew.page to (abs(value) >= 0.01f)))
                    },
                    onStraightenAnyway = {
                        // Measures the page now (a page with text was skipped), then turns it on at that angle.
                        scope.launch {
                            val bitmap = pageImages?.let { runCatching { it.render(skew.page, PdfStraightenTools.MEASURE_WIDTH) }.getOrNull() }
                            val found = bitmap?.let { b -> withContext(Dispatchers.Default) { runCatching { PdfStraightenTools.estimateSkew(b) }.getOrNull() } } ?: 0f
                            overrides = StraightenMath.encodeAngles(angleMap + (skew.page to found))
                            choices = encodeChoices(chosenMap + (skew.page to true))
                        }
                    },
                    onUseText = { choices = encodeChoices(chosenMap + (skew.page to false)) },
                    onClose = { detail = -1 }
                )
            }
            LeaveQuestion(guard)
        }
    }
}

/** One page: a small picture (shown turned straight when chosen), its number and tilt, and its switch. */
@Composable
private fun StraightenPageRow(row: StraightenRow, on: Boolean, angle: Float?, images: AnnotatePageImages?, onOpen: () -> Unit, onChange: (Boolean) -> Unit) {
    val skew = row.skew
    val canChoose = !skew.hasText && angle != null && abs(angle) >= 0.01f
    // Drawn while the row is on screen; the session keeps the latest ones in its own bounded cache. A page with vector
    // text has no picture, as before.
    val thumbnail by produceState<Bitmap?>(null, images, skew.page, skew.hasText) {
        if (images == null) return@produceState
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
            .heightIn(min = 80.dp)
            .clickable(onClick = onOpen)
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
                    skew.hasText -> stringResource(if (on) R.string.r7_st_text_forced else R.string.r7_st_text_skipped)
                    angle == null -> stringResource(R.string.straighten_unmeasured)
                    abs(angle) < 0.05f -> stringResource(R.string.straighten_straight)
                    else -> stringResource(R.string.straighten_tilt, String.format(LocalConfiguration.current.locales[0], "%.1f", angle))
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        Switch(checked = on, onCheckedChange = onChange, enabled = canChoose || (skew.hasText && on))
    }
}

/**
 * The large before/after view of one page (T6): the page as scanned beside the page turned by [angle], a slider and
 * ±0.5° buttons to set the angle by hand, and "Use the measured angle". A page with text says why it was skipped and
 * offers "Straighten anyway". The view scrolls, so it stays usable at 200 % text on a small phone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StraightenDetail(
    page: Int,
    images: AnnotatePageImages?,
    angle: Float,
    measured: Float?,
    hasText: Boolean,
    textOn: Boolean,
    onAngle: (Float) -> Unit,
    onStraightenAnyway: () -> Unit,
    onUseText: () -> Unit,
    onClose: () -> Unit
) {
    var pictureFailed by remember(images, page) { mutableStateOf(false) }
    val picture by produceState<Bitmap?>(null, images, page) {
        value = if (images == null) null else try { images.render(page, 600) } catch (cancelled: CancellationException) { throw cancelled } catch (_: Throwable) { null }
        pictureFailed = images != null && value == null
    }
    val locale = LocalConfiguration.current.locales[0]
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize().testTag("straighten_detail"), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close)) }
                    Text(stringResource(R.string.straighten_page, page + 1), style = MaterialTheme.typography.titleLarge, maxLines = 1, modifier = Modifier.weight(1f))
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(0f to R.string.r7_st_before, angle to R.string.r7_st_after).forEachIndexed { i, (turn, label) ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.fillMaxWidth().requiredHeight(220.dp).clipToBounds().background(Color.White), contentAlignment = Alignment.Center) {
                                    picture?.let { bmp ->
                                        Image(
                                            bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize().rotate(if (i == 1) -turn else 0f)
                                        )
                                    } ?: if (pictureFailed) {
                                        // The box is white paper in both themes, so the words are ink (F945: two empty boxes).
                                        Text(
                                            stringResource(R.string.orgp_page_not_shown), style = MaterialTheme.typography.bodyMedium,
                                            color = ScanProTheme.colors.ink, textAlign = TextAlign.Center, modifier = Modifier.padding(8.dp)
                                        )
                                    } else {
                                        PageOutlineArea()
                                    }
                                }
                                Text(stringResource(label), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                    if (hasText && !textOn) {
                        Text(stringResource(R.string.r7_st_text_why), style = MaterialTheme.typography.bodyMedium)
                        MainButton(onClick = onStraightenAnyway, modifier = Modifier.fillMaxWidth().testTag("straighten_anyway")) {
                            Text(stringResource(R.string.r7_st_anyway), maxLines = 2)
                        }
                    } else {
                        val angleLabel = stringResource(R.string.r7_st_angle, String.format(locale, "%.1f", angle))
                        Text(
                            angleLabel,
                            style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("straighten_angle")
                        )
                        Slider(
                            value = angle, onValueChange = { onAngle(StraightenMath.fromSlider(it)) },
                            valueRange = -PdfStraightenTools.MAX_ANGLE..PdfStraightenTools.MAX_ANGLE,
                            modifier = Modifier.fillMaxWidth().testTag("straighten_slider")
                                .semantics { stateDescription = angleLabel }
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton(onClick = { onAngle(StraightenMath.nudge(angle, -StraightenMath.STEP)) }, modifier = Modifier.heightIn(min = 48.dp).testTag("straighten_minus")) {
                                Text(stringResource(R.string.r7_st_minus), maxLines = 1)
                            }
                            OutlinedButton(onClick = { onAngle(StraightenMath.nudge(angle, StraightenMath.STEP)) }, modifier = Modifier.heightIn(min = 48.dp).testTag("straighten_plus")) {
                                Text(stringResource(R.string.r7_st_plus), maxLines = 1)
                            }
                            if (measured != null) {
                                TextButton(onClick = { onAngle(measured) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text(stringResource(R.string.r7_st_measured, String.format(locale, "%.1f", measured)), maxLines = 2)
                                }
                            }
                        }
                        if (hasText) {
                            TextButton(onClick = onUseText, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.r7_st_keep_text), maxLines = 2) }
                        }
                    }
                }
                MainButton(onClick = onClose, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(stringResource(R.string.common_done), maxLines = 1)
                }
            }
        }
    }
}
