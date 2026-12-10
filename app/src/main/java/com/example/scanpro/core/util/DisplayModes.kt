package com.example.scanpro.core.util

import android.app.Activity
import android.os.Build
import android.view.Display

/** One display mode reduced to what the choice needs, so the choice can be tested without a real display. */
data class DisplayModeInfo(val id: Int, val width: Int, val height: Int, val refreshRate: Float)

/**
 * Picks the mode with the same resolution as [current] and the highest refresh rate, or null when no such mode is
 * faster than [current] (nothing to ask for). Never changes resolution: that would rescale the whole screen.
 */
fun chooseHighestRefreshMode(current: DisplayModeInfo, modes: List<DisplayModeInfo>): DisplayModeInfo? =
    modes.filter { it.width == current.width && it.height == current.height }
        .maxByOrNull { it.refreshRate }
        ?.takeIf { it.refreshRate > current.refreshRate + 0.5f }

private fun Display.Mode.toInfo() = DisplayModeInfo(modeId, physicalWidth, physicalHeight, refreshRate)

/**
 * Asks the system for the display's highest refresh rate at the current resolution (e.g. 90 or 120 Hz instead of
 * 60 Hz), so scrolling and animations are smoother on phones that offer it. No permission is needed; the system may
 * still lower the rate (battery saver, thermal limits).
 */
fun Activity.preferHighestRefreshRate() {
    runCatching {
        @Suppress("DEPRECATION")
        val display = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else windowManager.defaultDisplay)
            ?: return
        val best = chooseHighestRefreshMode(display.mode.toInfo(), display.supportedModes.map { it.toInfo() })
            ?: return
        val attrs = window.attributes
        if (attrs.preferredDisplayModeId != best.id) {
            attrs.preferredDisplayModeId = best.id
            window.attributes = attrs
        }
    }
}
