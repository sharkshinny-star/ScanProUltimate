package com.example.scanpro.feature.tools

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.SaveAs
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import com.example.scanpro.core.ui.CoachStep
import com.example.scanpro.core.ui.CoachTour
import com.example.scanpro.core.ui.LocalCoachMarks
import com.example.scanpro.data.FirstRunHints

/** One card of a tool's tour: the real control it lights ([target], marked with `coachTarget`) and its two short lines. */
internal class TourStep(
    val target: String,
    @StringRes val title: Int,
    @StringRes val body: Int,
    val icon: ImageVector,
    /** How many pages or files the screen must hold: "drag it" means nothing with one page. */
    val items: IntRange = 1..Int.MAX_VALUE,
    /** Another button for the same thing, lit when [target] has no room for its card. */
    val other: String? = null
)

private val SEVERAL = 2..Int.MAX_VALUE

/**
 * The first-visit tours, by tool: at most three cards each, and only for things people miss. A tool whose page says it all
 * has none. Every target here must exist on that tool's own screen: ToolToursTest opens each one and checks it.
 */
internal val TOOL_TOURS: Map<String, List<TourStep>> = linkedMapOf(
    "img2pdf" to listOf(
        TourStep("img2pdf-add", R.string.tour_img2pdf_add_title, R.string.tour_img2pdf_add_body, Icons.Default.Add, other = "img2pdf-plus"),
        TourStep("img2pdf-page", R.string.tour_img2pdf_page_title, R.string.tour_img2pdf_page_body, Icons.Default.PanTool, SEVERAL),
        TourStep("img2pdf-page", R.string.tour_img2pdf_one_title, R.string.tour_img2pdf_one_body, Icons.Default.TouchApp, 1..1)
    ),
    "merge" to listOf(
        TourStep("merge-add", R.string.tour_merge_add_title, R.string.tour_merge_add_body, Icons.Default.Add, other = "merge-plus"),
        TourStep("merge-file", R.string.tour_merge_file_title, R.string.tour_merge_file_body, Icons.Default.TouchApp),
        TourStep("merge-preview", R.string.tour_merge_preview_title, R.string.tour_merge_preview_body, Icons.Default.Visibility)
    ),
    "split" to listOf(
        TourStep("split-size", R.string.tour_split_size_title, R.string.tour_split_size_body, Icons.AutoMirrored.Filled.CallSplit),
        TourStep("split-separate", R.string.tour_split_separate_title, R.string.tour_split_separate_body, Icons.Default.PhotoLibrary)
    ),
    "organize" to listOf(
        TourStep("pages-first", R.string.tour_organize_drag_title, R.string.tour_organize_drag_body, Icons.Default.PanTool, SEVERAL),
        TourStep("pages-add", R.string.tour_organize_add_title, R.string.tour_organize_add_body, Icons.Default.Add),
        TourStep("pages-view", R.string.tour_organize_view_title, R.string.tour_organize_view_body, Icons.Default.Visibility)
    ),
    "rotate" to listOf(
        TourStep("pages-first", R.string.tour_rotate_tap_title, R.string.tour_rotate_tap_body, Icons.AutoMirrored.Filled.RotateRight),
        TourStep("pages-chips", R.string.tour_rotate_chips_title, R.string.tour_rotate_chips_body, Icons.Default.DoneAll)
    ),
    "extract" to listOf(
        TourStep("pages-chips", R.string.tour_pick_chips_title, R.string.tour_pick_chips_body, Icons.Default.DoneAll),
        TourStep("pages-first", R.string.tour_pick_range_title, R.string.tour_pick_range_body, Icons.Default.TouchApp)
    ),
    "delete_pages" to listOf(
        TourStep("pages-chips", R.string.tour_pick_chips_title, R.string.tour_pick_chips_body, Icons.Default.DoneAll),
        TourStep("pages-first", R.string.tour_pick_range_title, R.string.tour_pick_range_body, Icons.Default.TouchApp)
    ),
    "compress" to listOf(
        TourStep("compress-size", R.string.tour_compress_size_title, R.string.tour_compress_size_body, Icons.Default.Tune),
        TourStep("tool-output-name", R.string.tour_compress_name_title, R.string.tour_compress_name_body, Icons.Default.SaveAs)
    ),
    "edit_pdf" to listOf(
        TourStep("edit-words", R.string.tour_edit_words_title, R.string.tour_edit_words_body, Icons.Default.EditNote),
        TourStep("edit-modes", R.string.tour_edit_modes_title, R.string.tour_edit_modes_body, Icons.Default.Edit)
    ),
    "annotate" to listOf(
        TourStep("annotate-select", R.string.tour_annotate_select_title, R.string.tour_annotate_select_body, Icons.Default.PanTool)
    ),
    "sign" to listOf(
        TourStep("sign-signature", R.string.tour_sign_draw_title, R.string.tour_sign_draw_body, Icons.Default.Draw),
        TourStep("sign-picture", R.string.tour_sign_picture_title, R.string.tour_sign_picture_body, Icons.Default.AddPhotoAlternate)
    ),
    "stamp_watermark" to listOf(
        TourStep("watermark-presets", R.string.tour_watermark_presets_title, R.string.tour_watermark_presets_body, Icons.Default.AutoAwesome),
        TourStep("watermark-remove", R.string.tour_watermark_remove_title, R.string.tour_watermark_remove_body, Icons.Default.Visibility)
    ),
    "page_numbers" to listOf(
        TourStep("numbers-more", R.string.tour_skip_first_title, R.string.tour_skip_first_body, Icons.Default.SkipNext)
    ),
    "header_footer" to listOf(
        TourStep("footer-quick", R.string.tour_footer_quick_title, R.string.tour_footer_quick_body, Icons.Default.AutoAwesome),
        TourStep("footer-more", R.string.tour_skip_first_title, R.string.tour_skip_first_body, Icons.Default.SkipNext)
    ),
    "redact" to listOf(
        TourStep("redact-find", R.string.tour_redact_find_title, R.string.tour_redact_find_body, Icons.Default.PersonSearch)
    ),
    "redact_box" to listOf(
        TourStep("redact-peek", R.string.tour_redact_peek_title, R.string.tour_redact_peek_body, Icons.Default.Visibility)
    ),
    "crop_pdf" to listOf(
        TourStep("crop-mode", R.string.tour_crop_mode_title, R.string.tour_crop_mode_body, Icons.Default.CropFree)
    ),
    "fill_scan" to listOf(
        TourStep("fill-kinds", R.string.tour_fill_kinds_title, R.string.tour_fill_kinds_body, Icons.Default.Check)
    ),
    "pdf2img" to listOf(
        TourStep("pdf2img-pages", R.string.tour_pdf2img_pages_title, R.string.tour_pdf2img_pages_body, Icons.Default.TouchApp)
    ),
    "compare" to listOf(
        TourStep("compare-swap", R.string.tour_compare_swap_title, R.string.tour_compare_swap_body, Icons.Default.SwapVert)
    ),
    "batch" to listOf(
        TourStep("batch-chains", R.string.tour_batch_chains_title, R.string.tour_batch_chains_body, Icons.Default.AutoAwesome),
        TourStep("batch-add", R.string.tour_batch_add_title, R.string.tour_batch_add_body, Icons.Default.PlaylistAdd)
    ),
    "blank_pages" to listOf(
        TourStep("blank-strict", R.string.tour_blank_strict_title, R.string.tour_blank_strict_body, Icons.Default.Tune),
        TourStep("blank-page", R.string.tour_blank_page_title, R.string.tour_blank_page_body, Icons.Default.TouchApp)
    ),
    "protect" to listOf(
        TourStep("protect-restrict", R.string.tour_protect_restrict_title, R.string.tour_protect_restrict_body, Icons.Default.Lock)
    ),
    "enhance_img" to listOf(
        TourStep("enhance-compare", R.string.tour_enhance_compare_title, R.string.tour_enhance_compare_body, Icons.Default.Compare)
    ),
    "pdf_info" to listOf(
        TourStep("info-personal", R.string.tour_info_personal_title, R.string.tour_info_personal_body, Icons.Default.PersonSearch)
    )
)

/** Whether the tour of [id] will show on this visit; a screen then leaves out its own first-time note. */
@Composable
internal fun rememberTourDue(id: String): Boolean {
    val on = LocalCoachMarks.current != null
    val context = LocalContext.current
    return remember(id) { on && FirstRunHints.mayStartTour(context, id) }
}

/**
 * The first-visit tour of the tool [id]. Call it inside the tool's own window, before its "How it works" card. [ready] is
 * false while the page loads or works, and once something has been changed. [reveal] scrolls a lazy list to a target;
 * [items] is how many pages or files are on the screen.
 */
@Composable
internal fun ToolTour(id: String, ready: Boolean, reveal: Map<String, suspend () -> Unit> = emptyMap(), items: Int = Int.MAX_VALUE) {
    val steps = (TOOL_TOURS[id] ?: return).filter { items.coerceAtLeast(1) in it.items }
    val context = LocalContext.current
    val due = rememberTourDue(id)
    // The tour takes the place of "How it works" opening by itself on a first visit; that card stays, folded.
    remember(id) { if (due) FirstRunHints.markSeen(context, FirstRunHints.demoKey(id)); true }
    CoachTour(
        id,
        steps.map { CoachStep(it.target, stringResource(it.title), stringResource(it.body), it.icon, otherKey = it.other, reveal = reveal[it.target]) },
        ready
    )
}
