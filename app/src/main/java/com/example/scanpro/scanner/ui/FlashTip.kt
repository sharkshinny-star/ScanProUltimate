package com.example.scanpro.scanner.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.GestureHand
import com.example.scanpro.core.designsystem.HandMove
import com.example.scanpro.core.designsystem.HintLabel
import com.example.scanpro.core.designsystem.HintTimeout
import com.example.scanpro.data.FirstRunHints
import com.example.scanpro.scanner.DocumentDetection
import kotlinx.coroutines.delay

internal const val FLASH_TIP_TAG = "flash_tip"
private const val FLASH_TIP_KEY = "hand_camera_flash"

/** A page this dim reads better with light: white paper in an ordinary room is 170 and up. */
internal const val DIM_PAGE = 140.0

/** A view with no page found in it is only called dim when it nearly is dark. */
internal const val DIM_VIEW = 70.0

/** How long it must stay dim: a hand's shadow passing over the page is no reason for a tip. */
private const val DIM_FOR_MS = 1_200L

internal fun isDimFor(detection: DocumentDetection?): Boolean =
    detection != null && detection.brightness < if (detection.quad != null) DIM_PAGE else DIM_VIEW

/**
 * The first time a page is scanned in poor light with the flash off (F1022): a hand taps the flash button ([button]) with a few words under it. A tap on the words turns the light on; it goes by itself after a few seconds.
 * [allowed] is false while something else has the camera's attention.
 */
@Composable
internal fun FlashTipHost(detection: DocumentDetection?, allowed: Boolean, button: Rect?, onShowing: (Boolean) -> Unit, onTurnOn: () -> Unit) {
    val context = LocalContext.current
    // 0: not shown yet, 1: on screen, 2: over, for good.
    var step by rememberSaveable { mutableStateOf(if (FirstRunHints.isUnseen(context, FLASH_TIP_KEY)) 0 else 2) }
    val dim = step == 0 && allowed && button != null && isDimFor(detection)
    LaunchedEffect(dim) {
        if (dim) {
            delay(DIM_FOR_MS)
            FirstRunHints.markSeen(context, FLASH_TIP_KEY)
            step = 1
        }
    }
    // Light switched on, or the camera busy with something else: the tip has nothing more to say.
    LaunchedEffect(allowed, step) { if (step == 1 && !allowed) step = 2 }
    val shown = step == 1 && allowed && button != null
    DisposableEffect(shown) { onShowing(shown); onDispose { onShowing(false) } }
    if (shown) FlashTip(button, onTurnOn = { step = 2; onTurnOn() }, onEnd = { step = 2 })
}

/** The hand lies over [button] (in this screen's own place) and takes no touches: the button itself stays the thing to tap. */
@Composable
internal fun FlashTip(button: Rect, onTurnOn: () -> Unit, onEnd: () -> Unit) {
    HintTimeout(onEnd)
    Layout(
        modifier = Modifier.fillMaxSize().testTag(FLASH_TIP_TAG),
        content = {
            GestureHand(HandMove.TAP, Modifier.requiredSize(72.dp), handSize = 34.dp)
            HintLabel(stringResource(R.string.flash_tip), onTurnOn)
        }
    ) { (hand, label), constraints ->
        val edge = 12.dp.roundToPx()
        val finger = hand.measure(Constraints())
        val words = label.measure(Constraints(maxWidth = minOf(260.dp.roundToPx(), constraints.maxWidth - 2 * edge).coerceAtLeast(0), maxHeight = constraints.maxHeight))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = button.center.x.toInt(); val y = button.center.y.toInt()
            finger.place(x - finger.width / 2, y - finger.height / 2)
            // Under the button and the hand; above them where the button is in the lower half (a phone on its side).
            val under = maxOf(button.bottom.toInt(), y + finger.height / 2) + 4.dp.roundToPx()
            val top = if (under + words.height <= constraints.maxHeight - edge) under else minOf(button.top.toInt(), y - finger.height / 2) - words.height
            words.place(
                (x - words.width / 2).coerceIn(edge, maxOf(edge, constraints.maxWidth - edge - words.width)),
                top.coerceIn(0, maxOf(0, constraints.maxHeight - words.height))
            )
        }
    }
}
