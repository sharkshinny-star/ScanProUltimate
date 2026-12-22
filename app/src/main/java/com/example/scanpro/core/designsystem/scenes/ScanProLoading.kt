package com.example.scanpro.core.designsystem.scenes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.testTag
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.DarkChrome
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import kotlinx.coroutines.delay

/** How long work runs before its loading state appears, so quick work shows nothing at all. */
const val LOADING_DELAY_MS = 250L

/** Once shown, how long a loading state stays at least, so it never flashes for a frame or two. */
const val LOADING_MIN_SHOWN_MS = 500L

/** The fade in and out of a loading state (none with animations off). */
const val LOADING_FADE_MS = 150

/**
 * Decides when a loading state is visible: only after [delayMs] of continuous loading, and then for at least
 * [minShownMs] even if the work finishes sooner. A plain state machine on the caller's clock, so it can be tested
 * without Compose. [update] returns the time at which it should be asked again, or null when nothing is pending.
 */
class DelayedVisibility(private val delayMs: Long = LOADING_DELAY_MS, private val minShownMs: Long = LOADING_MIN_SHOWN_MS) {
    var visible: Boolean = false
        private set
    private var loadingSince: Long? = null
    private var shownAt = 0L

    fun update(loading: Boolean, now: Long): Long? {
        if (loading) {
            if (!visible) {
                val since = loadingSince ?: now.also { loadingSince = it }
                if (now - since >= delayMs) {
                    visible = true
                    shownAt = now
                } else {
                    return since + delayMs
                }
            }
        } else {
            loadingSince = null
            if (visible) {
                if (now - shownAt >= minShownMs) visible = false else return shownAt + minShownMs
            }
        }
        return null
    }
}

/** [DelayedVisibility] driven by the frame clock: true while a loading state for [loading] should be on screen. */
@Composable
fun rememberDelayedVisibility(loading: Boolean, delayMs: Long = LOADING_DELAY_MS, minShownMs: Long = LOADING_MIN_SHOWN_MS): Boolean {
    val machine = remember { DelayedVisibility(delayMs, minShownMs) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(loading) {
        while (true) {
            val now = withFrameMillis { it }
            val next = machine.update(loading, now)
            visible = machine.visible
            if (next == null) break
            delay((next - now).coerceAtLeast(1L))
        }
    }
    return visible
}

/** What a loading state stands for, which picks its brand visual and size. */
enum class LoadingKind {
    /** A page or a file being opened: the outline of a page ([FileLoadingState]), 88 dp. */
    Page,

    /** A tool at work: the page with cogs and an optional progress ring ([ProcessingAnimation]), 124 dp. */
    Task,

    /** Busy beside a line of text or over a picture: the small brand ring ([TaskRing]), 24 dp. */
    Inline,

    /** A thumbnail still loading: a small page outline, 40 dp. */
    Thumbnail
}

/**
 * The one loading state for the app. It appears only after [LOADING_DELAY_MS] of [loading], stays at least
 * [LOADING_MIN_SHOWN_MS], and fades in and out over [LOADING_FADE_MS] (at once with animations off). Its size is
 * fixed by [kind] (or [size]) and its [label], so it can sit in a bar, row or slot without stretching.
 *
 * @param progress 0..1 for a [LoadingKind.Task] whose progress is known, null otherwise.
 * @param onDark set on the dark editor and camera screens.
 */
@Composable
fun ScanProLoading(
    loading: Boolean,
    kind: LoadingKind,
    modifier: Modifier = Modifier,
    label: String? = null,
    progress: Float? = null,
    size: Dp? = null,
    onDark: Boolean = false
) {
    val visible = rememberDelayedVisibility(loading)
    val fade = if (rememberMotionEnabled()) LOADING_FADE_MS else 0
    AnimatedVisibility(visible, modifier, enter = fadeIn(tween(fade)), exit = fadeOut(tween(fade))) {
        when (kind) {
            LoadingKind.Page -> FileLoadingState(label, size = size ?: 88.dp, onDark = onDark, delayed = false)
            LoadingKind.Thumbnail -> FileLoadingAnimation(size = size ?: 40.dp, onDark = onDark, delayed = false)
            LoadingKind.Task -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                ProcessingAnimation(progress, size = size ?: 124.dp)
                if (!label.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    LoadingLabel(label, onDark)
                }
            }
            LoadingKind.Inline -> Row(verticalAlignment = Alignment.CenterVertically) {
                TaskRing(Modifier.progressSemantics(), size = size ?: 24.dp)
                if (!label.isNullOrBlank()) {
                    Spacer(Modifier.width(12.dp))
                    LoadingLabel(label, onDark)
                }
            }
        }
    }
}

/**
 * The loading state in the middle, both ways, of the area its content will fill. For a page, an editor or a list that is
 * opening: [ScanProLoading] and [FileLoadingAnimation] are only as large as the drawing, so in a plain Column or a box
 * without an alignment they sit in its corner. For a page on its own, [PageOutlineArea].
 */
@Composable
fun LoadingArea(
    modifier: Modifier = Modifier,
    label: String? = null,
    kind: LoadingKind = LoadingKind.Page,
    size: Dp? = null,
    onDark: Boolean = false
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ScanProLoading(loading = true, kind = kind, modifier = Modifier.testTag(LOADING_AREA_TAG), label = label, size = size, onDark = onDark)
    }
}

/**
 * A page that is opening, in the area it will fill: the largest A4 outline that fits ([PageOutline]), so the page fades
 * in where its outline was. Nothing shows for the first [LOADING_DELAY_MS]. A [label] goes under the outline, which
 * makes room for it, and a [progress] (0..1) under that when the work can be counted.
 *
 * @param alignment where the page will sit when the area is taller than it: the top in the viewer, else the middle.
 */
@Composable
fun PageOutlineArea(
    modifier: Modifier = Modifier,
    label: String? = null,
    progress: Float? = null,
    onDark: Boolean = false,
    alignment: Alignment = Alignment.Center
) {
    val visible = rememberDelayedVisibility(true)
    val fade = if (rememberMotionEnabled()) LOADING_FADE_MS else 0
    Box(modifier.fillMaxSize().testTag(PAGE_OUTLINE_AREA_TAG), contentAlignment = alignment) {
        AnimatedVisibility(visible, enter = fadeIn(tween(fade)), exit = fadeOut(tween(fade))) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PageOutline(Modifier.weight(1f, fill = false).widthIn(max = 720.dp).aspectRatio(1f / 1.414f).testTag(PAGE_OUTLINE_TAG))
                if (!label.isNullOrBlank()) LoadingLabel(label, onDark)
                if (progress != null) LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.width(200.dp), trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, drawStopIndicator = {})
            }
        }
    }
}

const val PAGE_OUTLINE_TAG = "page_outline"
const val PAGE_OUTLINE_AREA_TAG = "page_outline_area"

const val LOADING_AREA_TAG = "loading_area"

@Composable
private fun LoadingLabel(label: String, onDark: Boolean) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = if (onDark) DarkChrome.mutedText else MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}
