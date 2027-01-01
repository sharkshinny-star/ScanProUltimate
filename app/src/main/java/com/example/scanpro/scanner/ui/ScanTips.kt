package com.example.scanpro.scanner.ui

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import com.example.scanpro.core.designsystem.HintTimeout
import com.example.scanpro.core.designsystem.HandMove
import com.example.scanpro.core.designsystem.GestureHand
import android.content.Context
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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

/** Filters editor, first time: the page can be zoomed (F1010). */
internal const val SCAN_TIP_ZOOM = "scan_tip_editor_zoom"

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

/** A first-time tip over the camera or the review: a small hand showing [move], a few words, and a button that closes it (48 dp). */
@Composable
internal fun ScanTip(text: String, move: HandMove, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    HintTimeout(onDismiss)
    Surface(
        color = Color(0xF21B1F2A),
        contentColor = Color.White,
        shape = RoundedCornerShape(28.dp),
        shadowElevation = 3.dp,
        modifier = modifier.widthIn(max = 360.dp).testTag(SCAN_TIP_TAG).semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Row(Modifier.heightIn(min = 56.dp).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            GestureHand(move, Modifier.requiredSize(56.dp), handSize = 24.dp)
            Text(text, style = MaterialTheme.typography.labelLarge.cappedFontScale(), modifier = Modifier.weight(1f, fill = false).padding(horizontal = 4.dp, vertical = 6.dp))
            val close = stringResource(R.string.annotate_tip_got_it)
            IconButton(onClick = onDismiss, modifier = Modifier.requiredSize(48.dp).testTag(SCAN_TIP_GOT_IT_TAG).semantics { contentDescription = close }) {
                Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.requiredSize(18.dp))
            }
        }
    }
}
