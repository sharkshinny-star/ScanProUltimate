package com.example.scanpro.feature.tools

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import com.example.scanpro.R
import com.example.scanpro.core.ui.CoachStep
import com.example.scanpro.core.ui.CoachTour

/** Key of the result card's tour in [com.example.scanpro.data.FirstRunHints]: seen once, reset by "Show introductions again". */
internal const val RESULT_TOUR_KEY = "result"

/** Remembers that Save to device has been used once, so the small hint under the buttons can go. Kept apart from the tips, which "Show again" resets. */
internal object ResultSaveHint {
    private const val PREFS = "result_save_hint"
    private const val KEY_USED = "save_to_device_used"
    private fun prefs(context: Context) = (context.applicationContext ?: context).getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun used(context: Context): Boolean = prefs(context).getBoolean(KEY_USED, false)
    fun markUsed(context: Context) = prefs(context).edit { putBoolean(KEY_USED, true) }
}

/**
 * The first-time tour of the result card: Share, then Save to device, which lives in the folded "More" ([openMore]). With
 * several files: Save all, then Share. Call it inside the result's own window.
 */
@Composable
internal fun ResultTour(multi: Boolean, ready: Boolean, openMore: () -> Unit) {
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
            targetName = stringResource(R.string.tools_results_save), reveal = { openMore() }
        )
    )
    CoachTour(RESULT_TOUR_KEY, steps, ready)
}
