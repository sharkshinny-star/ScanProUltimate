package com.example.scanpro.feature.tools

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.scanpro.R

internal const val STAMP_MODE_SWITCH_TAG = "stamp_mode_switch"

/**
 * The switch at the top of the merged Stamp & watermark tool: "On a page" (a stamp or picture placed on the page shown,
 * page by page) or "Every page" (one mark on every page or a range). Both halves show it, so one tap changes half.
 */
@Composable
internal fun StampModeSwitch(mode: StampMode, onMode: (StampMode) -> Unit, modifier: Modifier = Modifier) {
    ChoiceCards(
        listOf(
            ChoiceOption(StampMode.ON_PAGE, stringResource(R.string.stamp_mode_on_page)),
            ChoiceOption(StampMode.EVERY_PAGE, stringResource(R.string.stamp_mode_every_page))
        ),
        mode,
        onMode,
        modifier.padding(vertical = 4.dp).testTag(STAMP_MODE_SWITCH_TAG)
    )
}

/** What "Every page" would do, held while its real result is shown in the preview before saving. */
internal sealed interface StampReview {
    class Text(val config: com.example.scanpro.imaging.WatermarkConfig) : StampReview
    class Picture(val options: com.example.scanpro.imaging.PdfAddImageTools.Options) : StampReview
}

/**
 * Which half of the merged Stamp & watermark tool a pin or a recent use came from. An old Add image pin or run stood for
 * "On a page", an old Watermark one for "Every page"; the merged tool has one tile, so each is remembered as its own
 * mode (pin and recent separately) and the tile opens that half instead of whichever half was open last. Kept in the
 * Tools page's own preferences, on the phone only; "Reset" of Most used does not touch the pin's.
 */
internal object StampModeMemory {
    private const val KEY_PIN = "stamp_pin_mode"
    private const val KEY_RECENT = "stamp_recent_mode"
    private const val KEY_PINNED = "pinned"

    /** The half an old pinned id stood for (the first old id in the list), or null when none is an old id. */
    fun legacyPinMode(rawPinned: List<String>): StampMode? = rawPinned.firstNotNullOfOrNull { stampModeForLegacyId(it) }

    /** The half of the most recently run old tool id in [usage], or null when neither old tool was ever run. */
    fun legacyRecentMode(usage: Map<String, MostUsed.Entry>): StampMode? =
        usage.filterKeys { it in LEGACY_STAMP_IDS }.maxByOrNull { it.value.at }?.key?.let(::stampModeForLegacyId)

    /** Which half the tile opens: the pin's when the tool is pinned, else the last run's, else the other one, else null. */
    fun modeFor(pinned: Boolean, pinMode: StampMode?, recentMode: StampMode?): StampMode? =
        if (pinned) pinMode ?: recentMode else recentMode ?: pinMode

    private fun read(prefs: com.example.scanpro.data.prefs.ToolUiPrefs, key: String): StampMode? =
        StampMode.entries.firstOrNull { it.name == prefs.getString(key, null) }

    /** Stores the halves of old pins and runs once, the first time they are seen; never overwrites a stored half. */
    fun migrate(prefs: com.example.scanpro.data.prefs.ToolUiPrefs, rawPinned: List<String>, usage: Map<String, MostUsed.Entry>) {
        if (read(prefs, KEY_PIN) == null) legacyPinMode(rawPinned)?.let { prefs.putString(KEY_PIN, it.name) }
        if (read(prefs, KEY_RECENT) == null) legacyRecentMode(usage)?.let { prefs.putString(KEY_RECENT, it.name) }
    }

    /** A finished Every page run, or an old tool id's run, in [mode]. */
    fun rememberRun(prefs: com.example.scanpro.data.prefs.ToolUiPrefs, mode: StampMode) = prefs.putString(KEY_RECENT, mode.name)

    /** The half to open [STAMP_WATERMARK_ID] in, or null when nothing is remembered (the current half stays). */
    fun opening(prefs: com.example.scanpro.data.prefs.ToolUiPrefs): StampMode? {
        val pinned = STAMP_WATERMARK_ID in prefs.getString(KEY_PINNED, "").orEmpty().split(',')
        return modeFor(pinned, read(prefs, KEY_PIN), read(prefs, KEY_RECENT))
    }
}
