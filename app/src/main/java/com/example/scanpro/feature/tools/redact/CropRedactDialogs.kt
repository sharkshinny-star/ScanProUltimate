package com.example.scanpro.feature.tools.redact

import com.example.scanpro.core.designsystem.onPaperAccent
import com.example.scanpro.feature.tools.PdfFacts
import com.example.scanpro.feature.tools.PdfOutcome
import com.example.scanpro.feature.tools.PdfOutcomeRow
import com.example.scanpro.feature.tools.PdfResultPreview
import com.example.scanpro.feature.tools.PickedFileRow
import com.example.scanpro.feature.tools.SegmentedChoice
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.edit.dimOutside
import com.example.scanpro.feature.tools.edit.drawCropFrame
import com.example.scanpro.feature.tools.edit.drawOnPage
import com.example.scanpro.feature.tools.edit.flat
import com.example.scanpro.feature.tools.edit.kind
import com.example.scanpro.feature.tools.edit.rememberPagePictureBytes
import com.example.scanpro.feature.tools.image.ImageToolNotice
import com.example.scanpro.feature.tools.rememberPdfFacts
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.Canvas
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.core.ui.rememberPdfPreviewSession
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import android.graphics.RectF
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.example.scanpro.imaging.SensitiveDataFinder
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.feature.tools.ToolTour
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.imaging.CropFraction
import com.example.scanpro.imaging.CropPlan
import com.example.scanpro.imaging.PdfCropTools
import com.example.scanpro.imaging.PdfRedactTools
import com.example.scanpro.imaging.PdfToTextEngine
import androidx.compose.runtime.saveable.listSaver
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * Auto trim's content box on the first page, once looked for; [box] is null for a blank page. [marks] are its stamps,
 * comments and form fields, which the page picture leaves out and the tool keeps.
 */
private class FoundContent(val box: RectF?, val marks: List<RectF>)

internal fun encodeCropPlan(plan: CropPlan): List<Any> = buildList {
    add(plan.all.left)
    add(plan.all.top)
    add(plan.all.right)
    add(plan.all.bottom)
    plan.pages.forEach { (index, crop) ->
        add(index)
        add(crop.left)
        add(crop.top)
        add(crop.right)
        add(crop.bottom)
    }
}

internal fun decodeCropPlan(flat: List<Any>): CropPlan {
    if (flat.size < 4) return CropPlan()
    val all = CropFraction(flat[0] as Float, flat[1] as Float, flat[2] as Float, flat[3] as Float)
    val pages = flat.drop(4).chunked(5).associate { chunk ->
        (chunk[0] as Int) to CropFraction(chunk[1] as Float, chunk[2] as Float, chunk[3] as Float, chunk[4] as Float)
    }
    return CropPlan(all, pages)
}

/**
 * Crop PDF pages (F172, page F212, by hand F241). Auto trim: the first page with the crop frame drawn where it will
 * fall (auto-trim finds the content exactly as the tool does) and the page size before and after. By hand: a frame to
 * drag on any page, kept the same on every page or set page by page, with a preview of the page as it will come out
 * ([ManualCropSection]). The button is held back, with the reason, while nothing would change.
 */
@Composable
internal fun CropPdfDialog(
    uri: Uri,
    onDismiss: () -> Unit,
    onConfirm: (PdfCropTools.CropOptions) -> Unit,
    onConfirmPlan: (CropPlan) -> Unit
) {
    var auto by rememberSaveable { mutableStateOf(true) }
    var padding by rememberSaveable { mutableFloatStateOf(3f) }
    // By hand: the crop of every page, whether a drag changes all pages or this one, and the page shown.
    // Saved: turning the phone used to reset every hand-drawn crop while By hand stayed chosen (F290).
    var plan by rememberSaveable(uri, stateSaver = CropPlanSaver) { mutableStateOf(CropPlan()) }
    var allPages by rememberSaveable { mutableStateOf(true) }
    var pageIndex by rememberSaveable { mutableIntStateOf(0) }
    val facts by rememberPdfFacts(uri)
    val f = facts
    val context = LocalContext.current
    val widthPt = f?.pageWidthPt?.toFloat() ?: 0f
    val heightPt = f?.pageHeightPt?.toFloat() ?: 0f
    val known = widthPt > 0f && heightPt > 0f
    // Auto-trim on the first page, found the way the tool finds it (pixels darker than paper, and the stamps, comments and
    // form fields, which are not among those pixels), without padding: the
    // padding is added below, so moving its slider does not start the search again.
    val found by produceState<FoundContent?>(null, f) {
        val page = f?.firstPage ?: return@produceState
        if (!known) return@produceState
        val box = withContext(BackgroundWork.tools) { PdfCropTools.contentBounds(page, widthPt, heightPt, 0f) }
        val marks = if (box == null) emptyList() else try {
            PdfCropTools.firstPageAnnotations(context, uri)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
        value = FoundContent(box, marks)
    }
    // Null while looking; a null box once looked means a blank first page.
    val content = found?.box

    val keep: RectF? = if (!known || !auto) null else content?.let { c ->
        PdfCropTools.autoFrame(c, padding * PdfCropTools.PT_PER_MM, found?.marks.orEmpty(), widthPt, heightPt)
    }
    val pages = f?.pageCount
    // By hand: Review shows every page as it will come out before anything is written (the Save is in that view).
    var reviewing by rememberSaveable { mutableStateOf(false) }
    val nothingChosen = !auto && (pages == null || plan.croppedCount(pages) == 0)

    ToolPage(
        title = stringResource(R.string.tools_card_crop_pdf),
        onClose = onDismiss,
        unsaved = !auto && (!plan.isEmpty || plan.pages.isNotEmpty()),
        actionLabel = stringResource(if (auto) R.string.tools_crop_pdf_action else R.string.orgp_review),
        onAction = {
            if (auto) onConfirm(PdfCropTools.CropOptions(PdfCropTools.Mode.AUTO, paddingMm = padding)) else reviewing = true
        },
        actionEnabled = pages != null && !nothingChosen,
        actionSupport = when {
            f != null && pages == null -> stringResource(R.string.edit_err_cannot_read)
            nothingChosen && pages != null -> stringResource(R.string.edit_crop_nothing_chosen)
            else -> null
        },
        actionSupportIsHint = nothingChosen && pages != null,
        demoToolId = "crop_pdf"
    ) {
        if (reviewing && !auto && pages != null) {
            CropReviewDialog(
                uri = uri, pageCount = pages, plan = plan,
                onAdjust = { page -> reviewing = false; pageIndex = page.coerceIn(0, pages - 1) },
                onSave = { reviewing = false; onConfirmPlan(plan) },
                onDismiss = { reviewing = false }
            )
        }
        PickedFileRow(uri)
        ToolTour("crop_pdf", ready = f != null && auto)
        // How first: the two ways look different enough that the rest of the page follows from it.
        // No heading: the two choices say what they do, and the page area below gets the height.
        SegmentedChoice(
            options = listOf(true to stringResource(R.string.tools_crop_pdf_mode_auto), false to stringResource(R.string.edit_crop_mode_manual)),
            selected = auto,
            onSelect = { auto = it },
            modifier = Modifier.coachTarget("crop-mode")
        )
        if (auto) {
            val frame = onPaperAccent()
            val marks: (DrawScope.(Rect, Int) -> Unit)? = if (keep == null) null else fun DrawScope.(page: Rect, _: Int) {
                val s = page.width / widthPt
                val kept = Rect(page.left + keep.left * s, page.top + keep.top * s, page.left + keep.right * s, page.top + keep.bottom * s)
                dimOutside(page, kept, Color.Black.copy(alpha = 0.5f))
                drawCropFrame(kept, frame)
            }
            PdfResultPreview(f, result = marks, uri = uri, resultOnEveryPage = true)
            if (known && keep != null) {
                Text(
                    stringResource(R.string.edit_crop_size_change, mmSize(widthPt, heightPt), mmSize(keep.width(), keep.height())),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (found != null && content == null) {
                ToolHint(stringResource(R.string.edit_crop_first_blank))
            }
            MillimetreSlider(stringResource(R.string.tools_crop_pdf_padding), padding, 0f..15f) { padding = it }
            ToolHint(stringResource(R.string.edit_crop_auto_hint))
        } else if (pages != null && pages > 0) {
            ManualCropSection(
                uri = uri,
                pageCount = pages,
                plan = plan,
                onPlanChange = { plan = it },
                allPages = allPages,
                onAllPagesChange = { allPages = it },
                pageIndex = pageIndex,
                onPageChange = { pageIndex = it.coerceIn(0, pages - 1) }
            )
        }
        if (f != null) {
            PdfOutcomeRow(f, f.pageCount?.let { PdfOutcome(it, f.sizeBytes, approximate = true) })
        }
        ToolSection(stringResource(R.string.edit_section_what_happens)) {
            ToolHint(stringResource(R.string.tools_crop_pdf_body))
            ImageToolNotice(stringResource(R.string.edit_crop_not_redaction))
        }
    }
}

/** "210 × 297 mm" for a size in points. */
@Composable
private fun mmSize(widthPt: Float, heightPt: Float): String =
    stringResource(R.string.edit_size_mm, (widthPt / PdfCropTools.PT_PER_MM).roundToInt(), (heightPt / PdfCropTools.PT_PER_MM).roundToInt())

@Composable
private fun MillimetreSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.tools_crop_pdf_mm, value.roundToInt()), style = MaterialTheme.typography.labelLarge)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = { onChange(it.roundToInt().toFloat()) },
            valueRange = range,
            modifier = Modifier.semantics { contentDescription = label }
        )
    }
}

/** The words typed into Redact: one per line or separated by commas or semicolons, trimmed, each once. */
internal fun splitRedactTerms(text: String): List<String> =
    text.split('\n', ',', ';').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

/** The document's text as read for Redact; [index] is null when it could not be read. */
private class RedactLoad(val index: PdfRedactTools.TextIndex?)

/** A finished count and the words and case setting it was made for. */
private class RedactCount(
    val terms: List<String>, val matchCase: Boolean, val wholeWords: Boolean, val search: PdfRedactTools.RedactSearch,
    /** With whole words on: how many more matches lie inside longer words and stay readable (T55-07). */
    val insideLongerWords: Int = 0
)

/** The matches a whole-word search leaves out: those of the same words found anywhere, less the whole-word ones. */
internal fun matchesInsideLongerWords(index: PdfRedactTools.TextIndex, terms: List<String>, matchCase: Boolean, wholeWordCount: Int): Int =
    (PdfRedactTools.search(index, terms, matchCase, wholeWords = false).occurrences - wholeWordCount).coerceAtLeast(0)

/**
 * Redact text (F172, page F212). The document's text is read once when the page opens; every change to the words is
 * then searched at once (after a short pause in typing), so the page shows, before anything runs, how many places
 * match on how many pages, each word's own count, the first page with its matches blacked out, and the size the
 * file will have once those pages are pictures. The search is the one the tool runs, so what is counted is what goes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RedactDialog(
    uri: Uri,
    onDismiss: () -> Unit,
    onConfirm: (terms: List<String>, matchCase: Boolean, wholeWords: Boolean, kept: Set<Int>) -> Unit,
    /** E21: opens Make searchable on this file, for a scan without text; null hides the offer. */
    onRunOcr: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    var matchCase by rememberSaveable { mutableStateOf(false) }
    // B01: on by default, so "Ann" does not black out part of "Annual"; the tool and its file check use the same rule.
    var wholeWords by rememberSaveable { mutableStateOf(true) }
    val terms = remember(text) { splitRedactTerms(text) }
    val facts by rememberPdfFacts(uri)
    val load by produceState<RedactLoad?>(null, uri) {
        value = try {
            RedactLoad(PdfRedactTools.loadIndex(context, uri))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            RedactLoad(null)
        }
    }
    val index = load?.index
    // The last count is kept while the next one is worked out, so the numbers change in place instead of blinking.
    var counted by remember { mutableStateOf<RedactCount?>(null) }
    LaunchedEffect(index, terms, matchCase, wholeWords) {
        if (index == null || terms.isEmpty()) {
            counted = null
            return@LaunchedEffect
        }
        delay(250)
        counted = withContext(BackgroundWork.tools) {
            val result = PdfRedactTools.search(index, terms, matchCase, wholeWords)
            val inside = if (wholeWords) matchesInsideLongerWords(index, terms, matchCase, result.occurrences) else 0
            RedactCount(terms, matchCase, wholeWords, result, inside)
        }
    }
    val last = counted
    // Only a count of exactly these words decides the button; an older one may still be shown below it.
    val current = last?.takeIf { it.terms == terms && it.matchCase == matchCase && it.wholeWords == wholeWords }
    val found = current?.search
    val leftOut = current?.insideLongerWords ?: 0
    val shown = last?.search
    // E21: places the person chose to keep readable, by their number in the search, and the order they were changed
    // in for Undo. A new search numbers the places afresh, so both start again when the words or switches change.
    val kept = rememberSaveable(terms, matchCase, wholeWords, saver = IntListSaver) { mutableStateListOf<Int>() }
    val keptHistory = rememberSaveable(terms, matchCase, wholeWords, saver = IntListSaver) { mutableStateListOf<Int>() }
    val keptSet = kept.toSet()
    val toggleKept: (Int) -> Unit = { occurrence ->
        if (!kept.remove(occurrence)) kept.add(occurrence)
        keptHistory.add(occurrence)
    }
    var previewPage by rememberSaveable { mutableStateOf<Int?>(null) }
    val f = facts
    val perPage by rememberPagePictureBytes(f, PdfRedactTools.REDACT_DPI, PdfRedactTools.REDACT_JPEG_QUALITY, PdfRedactTools.REDACT_MAX_SIDE)
    val outcome = redactOutcome(f, shown, perPage)

    val reason: String? = when {
        load != null && index == null -> stringResource(R.string.edit_err_cannot_read)
        index != null && !index.hasText -> stringResource(R.string.edit_redact_no_text)
        terms.isEmpty() -> stringResource(R.string.edit_redact_need_words)
        found != null && found.occurrences == 0 -> stringResource(R.string.tools_redact_err_no_matches)
        found != null && kept.size >= found.occurrences -> stringResource(R.string.tools_redact_all_kept)
        else -> null
    }
    ToolPage(
        title = stringResource(R.string.tools_card_redact),
        onClose = onDismiss,
        unsaved = text.isNotBlank(),
        actionLabel = stringResource(R.string.tools_redact_action),
        onAction = { onConfirm(terms, matchCase, wholeWords, keptSet) },
        actionEnabled = reason == null && found != null && found.occurrences > 0,
        actionSupport = reason ?: shown?.let {
            val going = (it.occurrences - kept.size).coerceAtLeast(0)
            stringResource(
                R.string.edit_redact_found,
                pluralStringResource(R.plurals.edit_redact_matches, going, going),
                pluralStringResource(R.plurals.pdf_outcome_pages, it.pages, it.pages)
            )
        },
        // Nothing typed yet, or the words are still being counted.
        actionSupportIsHint = (load == null || index?.hasText == true) && (terms.isEmpty() || found == null),
        demoToolId = "redact"
    ) {
        PickedFileRow(uri)
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(stringResource(R.string.tools_redact_terms_label)) },
            placeholder = { Text(stringResource(R.string.tools_redact_terms_hint)) },
            minLines = 2,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth()
        )
        // The switches carry the row's words as their name (R277), so TalkBack says "Match upper and lower case, switch, off".
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.tools_redact_match_case), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 12.dp))
            val matchCaseName = stringResource(R.string.tools_redact_match_case)
            Switch(checked = matchCase, onCheckedChange = { matchCase = it }, modifier = Modifier.semantics { contentDescription = matchCaseName })
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(stringResource(R.string.tools_redact_whole_words), style = MaterialTheme.typography.bodyMedium)
                if (!wholeWords) Text(
                    stringResource(R.string.tools_redact_whole_words_off),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // Under-redaction must not pass unseen: part of a number or a name inside a longer word stays readable.
                if (wholeWords && leftOut > 0) Text(
                    pluralStringResource(R.plurals.tools_redact_inside_longer_words, leftOut, leftOut),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    // T54-15: a polite live region, so TalkBack reads the notice out when it appears or its count changes.
                    modifier = Modifier.testTag("redact_left_out").semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            val wholeWordsName = stringResource(R.string.tools_redact_whole_words)
            Switch(
                checked = wholeWords, onCheckedChange = { wholeWords = it },
                modifier = Modifier.testTag("redact_whole_words").semantics { contentDescription = wholeWordsName }
            )
        }
        // Each word with its own count, so a typo shows at once as a 0.
        if (terms.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                terms.forEachIndexed { i, term ->
                    val count = found?.perTerm?.getOrNull(i)
                    TermCount(term, count)
                }
            }
        }
        // Shown once, while the text is read; while typing, the words wait without a count instead (no line that
        // comes and goes with every key and moves the page below it).
        if (load == null) ToolHint(stringResource(R.string.edit_redact_reading))
        // E21: a scan has no words to find until Make searchable has read them; offer it here rather than a dead end.
        // F924: in a file that mixes typed and scanned pages, a word on a scanned page stays readable: said before it
        // runs, with the pages named.
        val unreadPages = remember(index) { index?.takeIf { it.hasText }?.unreadPages.orEmpty() }
        if (unreadPages.isNotEmpty()) Text(
            pluralStringResource(R.plurals.tools_redact_unread_pages, unreadPages.size, PdfToTextEngine.pageList(unreadPages)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.fillMaxWidth().testTag("redact_unread_pages").semantics { liveRegion = LiveRegionMode.Polite }
        )
        if (index != null && (!index.hasText || unreadPages.isNotEmpty()) && onRunOcr != null) {
            OutlinedButton(onClick = onRunOcr, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("redact_run_ocr")) {
                Text(stringResource(R.string.tools_redact_run_ocr_first))
            }
        }

        // E10: personal details found in the text, for the user to tick and add to the words above.
        if (index != null && index.hasText) {
            var findOpen by rememberSaveable { mutableStateOf(false) }
            val unticked = rememberSaveable(saver = StringListSaver) { mutableStateListOf<String>() }
            val findings by produceState<List<SensitiveDataFinder.Finding>?>(null, index, findOpen) {
                value = if (findOpen) withContext(BackgroundWork.tools) { SensitiveDataFinder.find(index) } else null
            }
            ToolTour("redact", ready = !findOpen && text.isBlank())
            PersonalDetailsPanel(
                open = findOpen,
                findings = findings?.filter { found -> terms.none { it.equals(found.text, ignoreCase = true) } },
                unticked = unticked,
                onOpen = { unticked.clear(); findOpen = true },
                onToggle = { value -> if (!unticked.remove(value)) unticked.add(value) },
                onAdd = { chosen ->
                    text = appendRedactTerms(text, chosen)
                    findOpen = false
                },
                onClose = { findOpen = false }
            )
        }

        val firstPage = shown?.boxesOn(0).orEmpty()
        val marks: (DrawScope.(Rect, Int) -> Unit)? = if (f == null || shown == null) null
        else fun DrawScope.(page: Rect, index: Int) { drawOnPage(page, f, shown.boxesOn(index, keptSet), Color.Black) }
        PdfResultPreview(f, result = if (shown?.occurrences == 0) null else marks, uri = uri, resultOnEveryPage = true)
        if (shown != null && shown.occurrences > 0 && firstPage.isEmpty()) ToolHint(stringResource(R.string.edit_redact_none_on_first))
        // B01: every page with a match, with its boxes, so what goes beyond the first page is seen before it runs.
        if (shown != null && shown.occurrences > 0) {
            // E21: said plainly, next to the boxes: the words go from the file, they are not hidden under a layer.
            ToolHint(stringResource(R.string.tools_redact_removed_note))
            MatchedPagesStrip(uri, shown, keptSet) { page -> previewPage = page }
            if (kept.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    pluralStringResource(R.plurals.tools_redact_kept, kept.size, kept.size),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f).testTag("redact_kept_count")
                )
                TextButton(onClick = { kept.clear(); keptHistory.clear() }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.tools_redact_keep_none))
                }
            }
        }
        val openPage = previewPage
        if (openPage != null && index != null && shown != null && shown.occurrences > 0) {
            RedactMatchesPreview(
                uri = uri,
                index = index,
                search = shown,
                startPage = openPage,
                kept = keptSet,
                canUndo = keptHistory.isNotEmpty(),
                onToggle = toggleKept,
                onUndo = {
                    val last = keptHistory.removeAt(keptHistory.lastIndex)
                    if (!kept.remove(last)) kept.add(last)
                },
                onClose = { previewPage = null }
            )
        }
        if (f != null) PdfOutcomeRow(f, outcome)

        ToolSection(stringResource(R.string.edit_section_what_happens)) {
            ToolHint(stringResource(R.string.tools_redact_body))
            ToolHint(stringResource(R.string.edit_redact_search_rules))
        }
    }
}

/**
 * The pages with matches, small, side by side, each with its black boxes (B01): the large preview shows only the first
 * page, so matches further on (a short name inside longer words, say) went unseen until the copy was opened. Pages
 * are drawn when scrolled to; each thumbnail has a fixed size, so the row never grows with the page.
 */
@Composable
private fun MatchedPagesStrip(uri: Uri, search: PdfRedactTools.RedactSearch, kept: Set<Int>, onOpen: (Int) -> Unit) {
    val pages = search.matchedPages
    if (pages.isEmpty()) return
    val context = LocalContext.current
    val session by rememberPdfPreviewSession(uri)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            pluralStringResource(R.plurals.tools_redact_matched_pages, pages.size, pages.size),
            style = MaterialTheme.typography.labelLarge
        )
        LazyRow(
            Modifier.fillMaxWidth().requiredHeight(MATCHED_THUMB_HEIGHT).testTag("redact_matched_pages"),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(pages, key = { it }) { page -> MatchedPageThumb(session, page, search.boxesOn(page, kept)) { onOpen(page) } }
        }
        // E21: the full-screen review, where a place can be kept; a thumbnail opens it at its own page.
        OutlinedButton(onClick = { onOpen(pages.first()) }, modifier = Modifier.heightIn(min = 48.dp).testTag("redact_review_matches")) {
            Text(stringResource(R.string.tools_redact_preview_open))
        }
    }
}

@Composable
private fun MatchedPageThumb(session: PdfPreviewSession?, page: Int, boxes: List<RectF>, onOpen: () -> Unit) {
    val shot by produceState<Pair<android.graphics.Bitmap, Pair<Int, Int>>?>(null, session, page) {
        val open = session ?: return@produceState
        value = withContext(Dispatchers.IO) {
            val bitmap = open.render(page, MATCHED_THUMB_RENDER_WIDTH)
            val size = open.pageSizePoints(page)
            if (bitmap != null && size != null) bitmap to size else null
        }
    }
    val label = stringResource(R.string.viewer_page_of, page + 1, session?.pageCount ?: (page + 1))
    val pageColour = MaterialTheme.colorScheme.outlineVariant
    Box(
        Modifier
            .requiredSize(MATCHED_THUMB_WIDTH, MATCHED_THUMB_HEIGHT)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onOpen)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        val loaded = shot
        if (loaded == null) {
            Text("${page + 1}", style = MaterialTheme.typography.labelLarge)
        } else {
            val (bitmap, size) = loaded
            val image = remember(bitmap) { bitmap.asImageBitmap() }
            Canvas(Modifier.fillMaxSize().padding(4.dp)) {
                val scale = minOf(this.size.width / bitmap.width, this.size.height / bitmap.height)
                val w = bitmap.width * scale
                val h = bitmap.height * scale
                val left = (this.size.width - w) / 2f
                val top = (this.size.height - h) / 2f
                drawImage(image, dstOffset = IntOffset(left.toInt(), top.toInt()), dstSize = IntSize(w.toInt(), h.toInt()))
                drawRect(pageColour, Offset(left, top), Size(w, h), style = Stroke(1f))
                if (size.first > 0) {
                    val k = w / size.first
                    boxes.forEach { r -> drawRect(Color.Black, Offset(left + r.left * k, top + r.top * k), Size(r.width() * k, r.height() * k)) }
                }
            }
        }
    }
}

private val MATCHED_THUMB_WIDTH = 92.dp
private val MATCHED_THUMB_HEIGHT = 130.dp
private const val MATCHED_THUMB_RENDER_WIDTH = 276

/** [text] with [values] added one per line, leaving out any already there (the case ignored). */
internal fun appendRedactTerms(text: String, values: List<String>): String {
    val present = splitRedactTerms(text).map { it.lowercase() }.toMutableSet()
    val fresh = values.map { it.trim() }.filter { it.isNotEmpty() && present.add(it.lowercase()) }
    if (fresh.isEmpty()) return text
    val base = text.trimEnd()
    return (if (base.isEmpty()) "" else base + "\n") + fresh.joinToString("\n")
}

private val IntListSaver = listSaver<SnapshotStateList<Int>, Int>(
    save = { it.toList() },
    restore = { it.toMutableStateList() }
)

private val StringListSaver = listSaver<SnapshotStateList<String>, String>(
    save = { it.toList() },
    restore = { mutableStateListOf(*it.toTypedArray()) }
)

/**
 * Redact suggestions (E10): a button that looks through the PDF's text for email addresses, phone numbers, card and
 * ID numbers, then lists them by kind with a tick each (all ticked at first). "Add" puts the ticked ones into the words
 * to black out, where each gets its own count like a typed word. Nothing is redacted from here.
 */
@Composable
private fun PersonalDetailsPanel(
    open: Boolean,
    findings: List<SensitiveDataFinder.Finding>?,
    unticked: List<String>,
    onOpen: () -> Unit,
    onToggle: (String) -> Unit,
    onAdd: (List<String>) -> Unit,
    onClose: () -> Unit
) {
    if (!open) {
        OutlinedButton(onClick = onOpen, shape = RoundedCornerShape(14.dp), modifier = Modifier.coachTarget("redact-find").fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(Icons.Default.PersonSearch, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.tools_redact_find_title), style = MaterialTheme.typography.labelLarge)
                Text(stringResource(R.string.tools_redact_find_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
            when {
                findings == null -> ToolHint(stringResource(R.string.tools_redact_find_busy))
                findings.isEmpty() -> {
                    Text(stringResource(R.string.tools_redact_find_none), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onClose, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.common_close)) }
                }
                else -> {
                    Text(stringResource(R.string.tools_redact_find_review), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    findings.groupBy { it.kind }.forEach { (kind, items) ->
                        Text(
                            stringResource(
                                when (kind) {
                                    SensitiveDataFinder.Kind.EMAIL -> R.string.tools_redact_find_kind_email
                                    SensitiveDataFinder.Kind.PHONE -> R.string.tools_redact_find_kind_phone
                                    SensitiveDataFinder.Kind.CARD -> R.string.tools_redact_find_kind_card
                                    SensitiveDataFinder.Kind.ID -> R.string.tools_redact_find_kind_id
                                }
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 10.dp, bottom = 2.dp).semantics { heading() }
                        )
                        items.forEach { found ->
                            val ticked = found.text !in unticked
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                                    .toggleable(value = ticked, role = Role.Checkbox, onValueChange = { onToggle(found.text) })
                            ) {
                                Checkbox(checked = ticked, onCheckedChange = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    pluralStringResource(R.plurals.tools_redact_find_times, found.count, found.text, found.count),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    val chosen = findings.map { it.text }.filter { it !in unticked }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onClose) { Text(stringResource(R.string.common_close)) }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { onAdd(chosen) }, enabled = chosen.isNotEmpty()) {
                            Text(pluralStringResource(R.plurals.tools_redact_find_add, chosen.size, chosen.size))
                        }
                    }
                }
            }
        }
    }
}

/** A typed word and how often it was found; no count yet while searching, and the error colour for none. */
@Composable
private fun TermCount(term: String, count: Int?) {
    val none = count == 0
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (none) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            if (count == null) term else stringResource(R.string.edit_redact_term_count, term, count),
            style = MaterialTheme.typography.labelLarge,
            color = if (none) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

/**
 * The redacted file: the same pages; pages with a match become pictures (about [perPage] bytes each), the others keep
 * their share of the original size.
 */
private fun redactOutcome(facts: PdfFacts?, found: PdfRedactTools.RedactSearch?, perPage: Long?): PdfOutcome? {
    if (facts == null || found == null || perPage == null) return null
    val pages = facts.pageCount ?: return null
    if (pages <= 0) return null
    val pictured = found.pages.coerceAtMost(pages)
    val kept = (facts.sizeBytes * (pages - pictured).toDouble() / pages).toLong()
    return PdfOutcome(pages, kept + pictured * perPage, approximate = true)
}

/** A [CropPlan] as numbers: the all-pages crop, then page index and crop for each page with its own. */
private val CropPlanSaver = Saver<CropPlan, FloatArray>(
    save = { plan ->
        val out = ArrayList<Float>(4 + plan.pages.size * 5)
        fun add(c: CropFraction) { out += c.left; out += c.top; out += c.right; out += c.bottom }
        add(plan.all)
        plan.pages.forEach { (index, crop) -> out += index.toFloat(); add(crop) }
        out.toFloatArray()
    },
    restore = { a ->
        if (a.size < 4 || (a.size - 4) % 5 != 0) CropPlan() else {
            fun at(i: Int) = CropFraction(a[i], a[i + 1], a[i + 2], a[i + 3])
            CropPlan(at(0), (4 until a.size step 5).associate { i -> a[i].toInt() to at(i + 1) })
        }
    }
)
