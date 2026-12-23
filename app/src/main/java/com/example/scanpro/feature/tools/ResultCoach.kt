package com.example.scanpro.feature.tools

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import com.example.scanpro.core.ui.CoachStep
import com.example.scanpro.core.ui.CoachTour

/** Key of the result card's tour in [com.example.scanpro.data.FirstRunHints]: seen once, reset by "Show introductions again". */
internal const val RESULT_TOUR_KEY = "result"

/**
 * The first-time tour of the finished tool's sheet: Share, then Save to device. With several files: Save all, then Share.
 * Call it inside the sheet's own window.
 */
@Composable
internal fun ResultTour(multi: Boolean, ready: Boolean) {
    val share = CoachStep(
        "result-share", stringResource(R.string.guide_share_title), stringResource(R.string.guide_share_body), Icons.Default.Share,
        targetName = stringResource(if (multi) R.string.tools_result_share_all else R.string.common_share)
    )
    val steps = if (multi) listOf(
        CoachStep(
            "result-save-all", stringResource(R.string.guide_save_all_title), stringResource(R.string.guide_save_all_body), Icons.Default.Download,
            targetName = stringResource(R.string.tools_result_save_all)
        ),
        share
    ) else listOf(
        share,
        CoachStep(
            "result-save", stringResource(R.string.guide_save_title), stringResource(R.string.guide_save_body), Icons.Default.Download,
            targetName = stringResource(R.string.tools_results_save)
        )
    )
    CoachTour(RESULT_TOUR_KEY, steps, ready)
}
