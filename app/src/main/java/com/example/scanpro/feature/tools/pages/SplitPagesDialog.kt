package com.example.scanpro.feature.tools.pages

import com.example.scanpro.feature.tools.ChoiceCard
import com.example.scanpro.feature.tools.ChoiceGroup
import com.example.scanpro.feature.tools.PdfOutcome
import com.example.scanpro.feature.tools.PdfOutcomeRow
import com.example.scanpro.feature.tools.PickedFileRow
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.image.ImageToolNotice
import com.example.scanpro.feature.tools.rememberPdfFacts
import androidx.compose.ui.text.style.TextOverflow
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import com.example.scanpro.feature.tools.PREF_SPLIT_MODE
import com.example.scanpro.feature.tools.PREF_SPLIT_OUTPUT
import com.example.scanpro.imaging.SplitOutput
import com.example.scanpro.feature.tools.readToolChoice
import com.example.scanpro.feature.tools.saveToolChoice
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.feature.tools.ToolTour
import com.example.scanpro.R
import com.example.scanpro.imaging.PageRanges
import com.example.scanpro.imaging.SplitMode
import kotlinx.coroutines.flow.first
import android.os.Build
import android.text.format.Formatter
import com.example.scanpro.imaging.PdfSplitPlans

/** "About 1.2 MB" for an estimate that scales with the share of pages kept: [bytes] × [part] / [whole]. */
internal fun shareOf(bytes: Long, part: Int, whole: Int): Long? =
    if (bytes <= 0L || whole <= 0) null else (bytes.toDouble() * part.coerceAtLeast(0) / whole).toLong()

/** The pages of each file Split makes, from 1, as the engine makes them; empty while that cannot be known. */
internal fun splitParts(mode: SplitMode, pages: Int?, everyN: Int?, ranges: List<IntRange>?): List<IntRange> = when (mode) {
    SplitMode.SINGLE_PAGES -> if (pages != null) (1..pages).map { it..it } else emptyList()
    SplitMode.EVERY_N_PAGES ->
        if (pages != null && everyN != null && everyN >= 1) (1..pages step everyN).map { it..minOf(it + everyN - 1, pages) } else emptyList()
    SplitMode.PAGE_RANGES -> ranges.orEmpty()
    // Known only once the bookmarks are read (passed in as ranges), or after the run (size).
    SplitMode.BY_BOOKMARKS -> ranges.orEmpty()
    SplitMode.BY_SIZE -> emptyList()
}

/** Attachment limits people meet most (in MB), offered as one-tap choices for Split by size. */
private val SPLIT_SIZE_CHOICES = listOf(1, 2, 5, 10, 20, 25)

/**
 * Bytes in a megabyte as this phone writes sizes (C09): Android 8 and later count 1,000,000, Android 7 counted 1,048,576.
 * Split by size takes and shows megabytes the way the phone's own size labels do, so "10 MB" means the same everywhere.
 */
internal fun phoneMegabyte(sdk: Int = Build.VERSION.SDK_INT): Long = if (sdk >= 26) 1_000_000L else 1_048_576L

/** The size typed for Split by size, in bytes; null when it is not a positive number of megabytes. */
internal fun splitSizeLimit(typed: String, megabyte: Long = phoneMegabyte()): Long? =
    typed.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 && it <= 100_000.0 }?.let { (it * megabyte).toLong() }

/** A first guess for the size field: the largest common limit below the file's size, so the file is cut at least once. */
internal fun defaultSplitSize(fileBytes: Long, megabyte: Long = phoneMegabyte()): String {
    val megabytes = fileBytes / megabyte.toDouble()
    return (SPLIT_SIZE_CHOICES.lastOrNull { it < megabytes } ?: SPLIT_SIZE_CHOICES.first()).toString()
}

/** "4" or "1–3": a range of pages as people write it. */
private fun rangeLabel(range: IntRange): String = if (range.first == range.last) "${range.first}" else "${range.first}–${range.last}"

// ---------------------------------------------------------------------------------------------------------------
// Split
// ---------------------------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SplitDialog(
    uri: Uri,
    onDismiss: () -> Unit,
    onPreview: (() -> Unit)? = null,
    onConfirm: (SplitMode, String, Int, Long, SplitOutput) -> Unit
) {
    val context = LocalContext.current
    val facts by rememberPdfFacts(uri)
    var mode by rememberSaveable { mutableStateOf(readToolChoice(context, PREF_SPLIT_MODE, SplitMode.SINGLE_PAGES)) }
    var output by rememberSaveable { mutableStateOf(readToolChoice(context, PREF_SPLIT_OUTPUT, SplitOutput.ZIP)) }
    var rangesText by rememberSaveable { mutableStateOf("") }
    var chunkText by rememberSaveable { mutableStateOf("") }
    var sizeText by rememberSaveable { mutableStateOf("") }
    val loaded = facts
    val pages = loaded?.pageCount
    // Sensible starting values once the page count is known: two halves, and files of about a quarter each.
    LaunchedEffect(pages) {
        if (pages != null && pages > 1) {
            if (rangesText.isEmpty()) rangesText = "1-${(pages + 1) / 2}, ${(pages + 1) / 2 + 1}-$pages"
            if (chunkText.isEmpty()) chunkText = (pages / 4).coerceIn(1, pages - 1).toString()
        }
    }
    LaunchedEffect(loaded?.sizeBytes) {
        val bytes = loaded?.sizeBytes ?: return@LaunchedEffect
        if (sizeText.isEmpty() && bytes > 0L) sizeText = defaultSplitSize(bytes)
    }
    // The chapters, read once the user chooses By bookmarks (E9); null while reading.
    var chapters by remember(uri) { mutableStateOf<List<PdfSplitPlans.Part>?>(null) }
    LaunchedEffect(uri, mode == SplitMode.BY_BOOKMARKS) {
        if (mode == SplitMode.BY_BOOKMARKS && chapters == null) {
            chapters = runCatching { PdfSplitPlans.readBookmarkParts(context, uri) }.getOrElse { emptyList() }
        }
    }
    val everyN = chunkText.toIntOrNull()
    val sizeLimit = splitSizeLimit(sizeText)
    val parsed = remember(rangesText, pages) { PageRanges.parse(rangesText, pages ?: Int.MAX_VALUE) }
    val parts = splitParts(mode, pages, everyN, if (mode == SplitMode.BY_BOOKMARKS) chapters?.map { it.pages } else parsed.getOrNull())
    val outPages = parts.sumOf { it.last - it.first + 1 }

    val problem: String? = when {
        loaded == null -> stringResource(R.string.pages_reading_pdf)
        pages != null && pages <= 1 -> stringResource(R.string.tools_split_single_page_desc)
        mode == SplitMode.BY_BOOKMARKS && chapters == null -> stringResource(R.string.tools_split_reading_bookmarks)
        mode == SplitMode.BY_BOOKMARKS && chapters.isNullOrEmpty() -> stringResource(R.string.tools_split_no_bookmarks)
        mode == SplitMode.BY_SIZE && sizeLimit == null -> stringResource(R.string.tools_split_enter_size)
        mode == SplitMode.BY_SIZE && sizeLimit != null && loaded.sizeBytes in 1..sizeLimit ->
            stringResource(R.string.tools_split_size_already_under, Formatter.formatShortFileSize(context, sizeLimit))
        mode == SplitMode.EVERY_N_PAGES && (everyN == null || everyN < 1) -> stringResource(R.string.tools_split_enter_count)
        mode == SplitMode.EVERY_N_PAGES && pages != null && everyN != null && everyN >= pages ->
            pluralStringResource(R.plurals.tools_split_whole_document, pages, pages)
        mode == SplitMode.PAGE_RANGES -> parsed.exceptionOrNull()?.message
            ?: if (pages != null && parts.size == 1 && parts[0].first == 1 && parts[0].last == pages) pluralStringResource(R.plurals.tools_split_whole_document, pages, pages) else null
        else -> null
    }

    // Asked only when there will be two or more files; a single output is just a PDF. By size cannot know the count before
    // the run, but is made to produce several, so it asks too.
    val asksHowToSave = problem == null && (parts.size > 1 || mode == SplitMode.BY_SIZE)

    // Not inside ToolPage(…): see CompressPdfDialog (F1003).
    val support = when {
        problem != null -> problem
        mode == SplitMode.BY_SIZE && sizeLimit != null && loaded != null && loaded.sizeBytes > 0L -> {
            val about = ((loaded.sizeBytes + sizeLimit - 1) / sizeLimit).toInt().coerceAtLeast(2)
            pluralStringResource(R.plurals.tools_split_size_estimate, about, about, Formatter.formatShortFileSize(context, sizeLimit))
        }
        parts.size > 1 && output == SplitOutput.SEPARATE -> pluralStringResource(R.plurals.pages_split_separate_hint, parts.size, parts.size)
        parts.size > 1 -> pluralStringResource(R.plurals.pages_split_zip_hint, parts.size, parts.size)
        else -> null
    }

    ToolPage(
        title = stringResource(R.string.tools_card_split),
        onClose = onDismiss,
        unsaved = mode == SplitMode.PAGE_RANGES && rangesText.isNotBlank(),
        actionLabel = stringResource(R.string.tools_split_pdf),
        actionIcon = Icons.AutoMirrored.Filled.CallSplit,
        onAction = {
            saveToolChoice(context, PREF_SPLIT_MODE, mode)
            if (asksHowToSave) saveToolChoice(context, PREF_SPLIT_OUTPUT, output)
            onConfirm(mode, rangesText, if (mode == SplitMode.EVERY_N_PAGES) everyN ?: 1 else 1, if (mode == SplitMode.BY_SIZE) sizeLimit ?: 0L else 0L, output)
        },
        actionEnabled = problem == null,
        actionSupportIsHint = loaded == null || pages != 1 && when (mode) {
            SplitMode.BY_BOOKMARKS -> chapters == null
            SplitMode.BY_SIZE -> sizeText.isBlank()
            SplitMode.EVERY_N_PAGES -> everyN == null
            SplitMode.PAGE_RANGES -> rangesText.isBlank()
            else -> false
        },
        actionSupport = support,
        demoToolId = "split"
    ) {
        PickedFileRow(uri, onPreview = onPreview)
        if (loaded != null && pages == null) ImageToolNotice(stringResource(R.string.pages_count_unknown))
        if (pages != null && pages <= 1) {
            ImageToolNotice(stringResource(R.string.tools_split_single_page_desc))
            return@ToolPage
        }

        ToolTour("split", ready = pages != null)
        ToolSection(stringResource(R.string.pages_split_how)) {
            ChoiceGroup {
                SplitMode.entries.forEach { item ->
                    Box(if (item == SplitMode.BY_SIZE) Modifier.coachTarget("split-size") else Modifier) {
                        ChoiceCard(
                            selected = mode == item,
                            title = stringResource(item.labelRes),
                            subtitle = stringResource(item.descriptionRes),
                            onClick = { mode = item }
                        )
                    }
                }
            }
            when (mode) {
                SplitMode.PAGE_RANGES -> OutlinedTextField(
                    value = rangesText,
                    onValueChange = { rangesText = it },
                    label = { Text(stringResource(R.string.tools_split_ranges_example)) },
                    singleLine = true,
                    isError = parsed.isFailure && rangesText.isNotBlank(),
                    supportingText = { Text(parsed.exceptionOrNull()?.message ?: stringResource(R.string.pages_split_ranges_hint)) },
                    modifier = Modifier.fillMaxWidth()
                )
                SplitMode.EVERY_N_PAGES -> {
                    if (pages != null) {
                        val suggestions = listOf(2, 3, 5, 10, 20).filter { it < pages }
                        if (suggestions.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                suggestions.forEach { n ->
                                    FilterChip(
                                        selected = everyN == n,
                                        onClick = { chunkText = n.toString() },
                                        label = { Text(pluralStringResource(R.plurals.pdf_outcome_pages, n, n)) }
                                    )
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = chunkText,
                        onValueChange = { typed -> if (typed.length <= 5) chunkText = typed.filter(Char::isDigit) },
                        label = { Text(stringResource(R.string.tools_split_pages_per_file)) },
                        singleLine = true,
                        isError = problem != null && loaded != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                SplitMode.BY_SIZE -> {
                    val fileMegabytes = (loaded?.sizeBytes ?: 0L) / phoneMegabyte().toDouble()
                    val suggestions = SPLIT_SIZE_CHOICES.filter { it < fileMegabytes }
                    if (suggestions.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            suggestions.forEach { megabytes ->
                                FilterChip(
                                    selected = sizeText.trim() == megabytes.toString(),
                                    onClick = { sizeText = megabytes.toString() },
                                    label = { Text(stringResource(R.string.tools_split_size_chip, megabytes)) }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = sizeText,
                        onValueChange = { typed -> if (typed.length <= 7) sizeText = typed.filter { it.isDigit() || it == '.' || it == ',' } },
                        label = { Text(stringResource(R.string.tools_split_size_label)) },
                        singleLine = true,
                        isError = sizeLimit == null && sizeText.isNotEmpty(),
                        supportingText = { Text(stringResource(R.string.tools_split_size_hint)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    // Email makes an attachment about a third larger, and its limit counts that (A04).
                    Text(
                        stringResource(R.string.tools_split_size_email_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                SplitMode.BY_BOOKMARKS, SplitMode.SINGLE_PAGES -> Unit
            }
        }

        if (asksHowToSave) {
            ToolSection(stringResource(R.string.pages_split_save_as)) {
                ChoiceGroup {
                    ChoiceCard(
                        selected = output == SplitOutput.ZIP,
                        title = stringResource(R.string.pages_split_save_zip),
                        subtitle = stringResource(R.string.pages_split_save_zip_desc),
                        onClick = { output = SplitOutput.ZIP }
                    )
                    Box(Modifier.coachTarget("split-separate")) {
                        ChoiceCard(
                            selected = output == SplitOutput.SEPARATE,
                            title = stringResource(R.string.pages_split_save_separate),
                            subtitle = stringResource(R.string.pages_split_save_separate_desc),
                            onClick = { output = SplitOutput.SEPARATE }
                        )
                    }
                }
            }
        }

        // The estimate follows the choice it depends on.
        if (loaded != null) {
            PdfOutcomeRow(
                loaded,
                if (problem != null || parts.isEmpty()) null
                else PdfOutcome(pages = outPages, bytes = shareOf(loaded.sizeBytes, outPages, pages ?: 0), files = parts.size)
            )
        }
        if (problem == null && mode == SplitMode.BY_BOOKMARKS && !chapters.isNullOrEmpty()) {
            ToolSection(pluralStringResource(R.plurals.pdf_outcome_files, chapters!!.size, chapters!!.size)) {
                ChapterList(chapters!!)
            }
        } else if (problem == null && parts.isNotEmpty()) {
            ToolSection(pluralStringResource(R.plurals.pdf_outcome_files, parts.size, parts.size)) {
                SplitFileList(parts)
                // A file that repeats pages of another: fine, but say so, since it is easy to type by mistake.
                val overlapping = parts.sortedBy { it.first }.zipWithNext().any { (a, b) -> b.first <= a.last }
                if (overlapping) ToolHint(stringResource(R.string.pages_split_overlap))
            }
        }
    }
}

/** The chapters Split by bookmarks will make: the bookmark's title (or "Before the first chapter") and its pages. */
@Composable
private fun ChapterList(chapters: List<PdfSplitPlans.Part>) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val shown = if (chapters.size <= 8) chapters else chapters.take(7)
            shown.forEachIndexed { index, chapter ->
                val count = chapter.pages.last - chapter.pages.first + 1
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(width = 18.dp, height = 24.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (index % 2 == 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.75f) else MaterialTheme.colorScheme.tertiary.copy(alpha = 0.75f))
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            chapter.title ?: stringResource(R.string.tools_split_before_first_chapter),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            pluralStringResource(R.plurals.tools_split_chapter_pages, count, rangeLabel(chapter.pages), count),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (shown.size < chapters.size) {
                val more = chapters.size - shown.size
                Text(
                    pluralStringResource(R.plurals.pages_split_more_files, more, more),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** The files Split will make, one line each (the first few, then how many more). */
@Composable
private fun SplitFileList(parts: List<IntRange>) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val shown = if (parts.size <= 6) parts else parts.take(5)
            shown.forEachIndexed { index, range ->
                val count = range.last - range.first + 1
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(width = 18.dp, height = 24.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (index % 2 == 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.75f) else MaterialTheme.colorScheme.tertiary.copy(alpha = 0.75f))
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        pluralStringResource(R.plurals.pages_split_file_line, count, index + 1, rangeLabel(range), count),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            if (shown.size < parts.size) {
                val more = parts.size - shown.size
                Text(
                    pluralStringResource(R.plurals.pages_split_more_files, more, more),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Page numbers
// ---------------------------------------------------------------------------------------------------------------
