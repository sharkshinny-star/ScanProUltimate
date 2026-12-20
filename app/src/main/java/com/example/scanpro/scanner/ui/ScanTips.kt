package com.example.scanpro.scanner.ui

import android.content.Context
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.cappedFontScale
import com.example.scanpro.data.FirstRunHints

/*
 * First-time tips for the scan journey's hidden gestures (UX pass 2026-12-19, P7): a small note with "Got it", shown once
 * ever each (remembered in [FirstRunHints] the moment it appears, so Settings > Show introductions again brings them back).
 * A tip is a strip at an edge of its area, not a dimmed tour: it takes no touches but its own, so it never blocks the
 * shutter, auto capture or the page.
 */

/** Camera, after the first page: tap a thumbnail to check the page, hold it to remove it. */
internal const val SCAN_TIP_CAMERA = "scan_tip_camera_pages"

/** Review, first scan with more than one page: hold and drag a thumbnail to reorder. */
internal const val SCAN_TIP_REORDER = "scan_tip_review_reorder"

/** Review, once the reorder tip has been seen: swipe a thumbnail up to remove that page. */
internal const val SCAN_TIP_SWIPE_REMOVE = "scan_tip_review_swipe_remove"

/** Filters editor, first time: hold Original to compare, double-tap a slider to reset. */
internal const val SCAN_TIP_EDITOR = "scan_tip_editor"

internal const val SCAN_TIP_TAG = "scan_tip"
internal const val SCAN_TIP_GOT_IT_TAG = "scan_tip_got_it"

/**
 * Whether the tip [key] shows in this composition: it had not been seen when the caller first asked. Asking marks it
 * seen, so it never comes back by itself; it stays up until its "Got it" or until its screen goes.
 */
@Composable
internal fun rememberScanTipDue(context: Context, key: String): Boolean {
    val due = remember(key) { FirstRunHints.isUnseen(context, key) }
    LaunchedEffect(key, due) { if (due) FirstRunHints.markSeen(context, key) }
    return due
}

/** One tip: its sentence, whole, and "Got it". At most 360 dp wide and as tall as its text needs (48 dp at least). */
@Composable
internal fun ScanTip(text: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shape = RoundedCornerShape(12.dp),
        shadowElevation = 3.dp,
        modifier = modifier.widthIn(max = 360.dp).testTag(SCAN_TIP_TAG).semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Row(Modifier.heightIn(min = 48.dp).padding(start = 12.dp, top = 2.dp, bottom = 2.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodySmall.cappedFontScale(), modifier = Modifier.weight(1f).padding(vertical = 4.dp))
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.inversePrimary),
                modifier = Modifier.heightIn(min = 48.dp).testTag(SCAN_TIP_GOT_IT_TAG)
            ) { Text(stringResource(R.string.annotate_tip_got_it), style = MaterialTheme.typography.labelLarge.cappedFontScale(), maxLines = 1) }
        }
    }
}
