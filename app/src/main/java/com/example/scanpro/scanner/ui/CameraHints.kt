package com.example.scanpro.scanner.ui

import com.example.scanpro.core.designsystem.MotionTokens
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.scanner.EdgeDirection
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp

/**
 * The camera's live hint pill. In a dark room with the torch off it is also a button that turns the torch on
 * ([tapTurnsOnTorch]); only then does it carry the "Turn on the torch" click label (flash-3).
 */
@Composable
internal fun CameraHintPill(
    tapTurnsOnTorch: Boolean,
    found: Boolean,
    onTurnOnTorch: () -> Unit,
    content: @Composable () -> Unit,
) {
    val clickLabel = stringResource(R.string.scan_hint_turn_on_torch)
    Surface(
        onClick = onTurnOnTorch,
        enabled = tapTurnsOnTorch,
        modifier = if (tapTurnsOnTorch) Modifier.semantics { onClick(label = clickLabel) { onTurnOnTorch(); true } } else Modifier,
        shape = RoundedCornerShape(16.dp),
        color = if (found) HintFound else Color.Black.copy(alpha = 0.6f),
        content = content,
    )
}

/**
 * The icon and the hint text inside the live hint pill. The text takes the width left after the icon and wraps instead of
 * being cut off, and the change animation does not clip it (R190: in landscape the hint was cut off, "…the image is blu").
 */
@Composable
internal fun GuidancePillRow(icon: ImageVector, guidance: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        AnimatedContent(
            targetState = guidance,
            modifier = Modifier.weight(1f, fill = false),
            transitionSpec = {
                (fadeIn(tween(MotionTokens.SMALL_MS)) + slideInVertically(tween(MotionTokens.SMALL_MS)) { it / 3 })
                    .togetherWith(fadeOut(tween(120)))
                    .using(SizeTransform(clip = false))
            },
            label = "guidance"
        ) { text ->
            // Read out as it changes, so TalkBack users hear "page found" and the other hints (Lens and
            // Genius Scan speak their framing guidance too).
            Text(
                text,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

/**
 * The live hint pill ([pill]) with the "Retaking page N" label under it, top centre over the camera. One column, so the
 * label always sits below the pill however tall the pill grows (quality dots, two-line hints, large fonts); it used to
 * sit at a fixed 108 dp and overlapped a taller pill. With the spirit level on, the column keeps clear of the 44 dp level
 * bubble at the top end. The pill fades in and out when a short status message takes its place, rather than swapping in
 * a single frame (R61). It starts [top] below the status bar ([cameraHintTop]). Wraps its content: it is laid over the camera Box, never stretched.
 */
@Composable
internal fun CameraHintStack(
    showPill: Boolean,
    levelShowing: Boolean,
    panelClearance: Dp,
    retakeLabel: String?,
    modifier: Modifier = Modifier,
    top: Dp = CAMERA_HINT_MIN_TOP,
    pill: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .padding(top = top, end = panelClearance)
            .padding(horizontal = if (levelShowing) LEVEL_BUBBLE_CLEARANCE else 16.dp)
            .widthIn(max = 480.dp)
            .wrapContentSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AnimatedVisibility(
            visible = showPill,
            enter = fadeIn(tween(MotionTokens.SMALL_MS)),
            exit = fadeOut(tween(120))
        ) { pill() }
        if (retakeLabel != null) {
            Surface(shape = RoundedCornerShape(50), color = CameraGlass) {
                Text(retakeLabel, color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
    }
}

/** Room the hint pill leaves at each side for the 44 dp spirit-level bubble and its 16 dp margin. */
private val LEVEL_BUBBLE_CLEARANCE = 68.dp

/**
 * W2-B: the hint that names the cut-off edge and the way to move the phone ([EdgeDirection] by [direction] ordinal, -1 for
 * none), or null. Only with a screen reader on (a sighted person sees the outline run off the frame), and not in the dark,
 * where "more light" comes first.
 */
internal fun edgeGuidanceRes(talkBackOn: Boolean, dark: Boolean, direction: Int): Int? =
    if (!talkBackOn || dark) null else EdgeDirection.entries.getOrNull(direction)?.labelRes

/** The hints never start higher than this below the status bar: the 48 dp buttons end 56 dp down. */
internal val CAMERA_HINT_MIN_TOP = 62.dp
/** Space between the top edge of the camera picture and a hint on it. */
internal val CAMERA_HINT_GAP = 8.dp

/** Where the camera picture starts, in px from the top of a portrait screen: the 4:3 frame is centred in its box ([PreviewInsets]). */
internal fun cameraPictureTop(width: Int, height: Int, insets: PreviewInsets): Float {
    val box = height - insets.top - insets.bottom
    return insets.top + ((box - (width + 2 * insets.side) * 4f / 3f) / 2f).coerceAtLeast(0f)
}

/**
 * Where the hint pill, the status message and the spirit level start, below the status bar: just inside the picture's top
 * edge, so they no longer lie half on the bar and half on the picture, and never up among the buttons where the picture
 * itself starts behind them (short phones, landscape).
 */
internal fun cameraHintTop(pictureTop: Dp, statusBar: Dp): Dp = maxOf(CAMERA_HINT_MIN_TOP, pictureTop - statusBar + CAMERA_HINT_GAP)
