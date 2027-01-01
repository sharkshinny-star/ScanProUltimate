package com.example.scanpro.feature.document

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.example.scanpro.core.designsystem.LocalMotionEnabled
import com.example.scanpro.core.designsystem.MotionTokens
import com.example.scanpro.model.ScanPage
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/**
 * The quarter turns asked for (F1016): a page turns on the screen the moment Rotate is tapped, and its picture is saved behind it.
 * Until the saved picture is on the screen, the old one is shown turned.
 */
class PageTurns {
    /** [quarters] turns asked for since the page's picture was number [from]. */
    internal data class Turn(val from: Int, val quarters: Int)

    private val turns = mutableStateMapOf<String, Turn>()

    internal operator fun get(pageId: String): Turn? = turns[pageId]

    fun tapped(page: ScanPage) {
        val now = turns[page.id]
        turns[page.id] = if (now == null || page.imageRevision - now.from >= now.quarters) Turn(page.imageRevision, 1) else now.copy(quarters = now.quarters + 1)
    }

    /** The last turn could not be saved: the page turns back. */
    fun failed(pageId: String) {
        turns[pageId]?.let { turns[pageId] = it.copy(quarters = it.quarters - 1) }
    }
}

/** What the page's picture needs to follow its turns: [modifier] for the picture, [onShown] when a picture is on the screen. */
internal class TurningPicture(val modifier: Modifier, val onShown: (aspect: Float) -> Unit)

@Composable
internal fun rememberTurning(page: ScanPage, turns: PageTurns): TurningPicture {
    val turn = turns[page.id]
    var shown by remember(page.id) { mutableIntStateOf(page.imageRevision) }
    var aspect by remember(page.id) { mutableFloatStateOf(0f) }
    val angle = remember(page.id, turn?.from) { Animatable(0f) }
    val motion = LocalMotionEnabled.current != false
    LaunchedEffect(angle, turn?.quarters) {
        val to = (turn?.quarters ?: 0) * 90f
        if (motion) angle.animateTo(to, tween(MotionTokens.MEDIUM_MS)) else angle.snapTo(to)
    }
    val modifier = Modifier.graphicsLayer {
        // The turns the picture on the screen already has in it; later edits redraw the page too, but turn nothing.
        val done = if (turn == null) 0 else min(shown - turn.from, turn.quarters)
        val degrees = if (turn == null) 0f else angle.value - done * 90f
        rotationZ = degrees
        // On its side the picture fits the other way round.
        if (degrees != 0f && aspect > 0f && size.width > 0f && size.height > 0f) {
            val upright = min(size.width / aspect, size.height)
            val sideways = min(size.width, size.height / aspect)
            val fit = 1f + (sideways / upright - 1f) * abs(sin(Math.toRadians(degrees.toDouble()))).toFloat()
            scaleX = fit
            scaleY = fit
        }
    }
    return TurningPicture(modifier) { a -> shown = page.imageRevision; aspect = a }
}
