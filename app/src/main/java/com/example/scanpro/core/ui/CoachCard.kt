package com.example.scanpro.core.ui

import android.view.MotionEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.GuideColors
import com.example.scanpro.core.designsystem.LocalMotionEnabled
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.designsystem.readMotionEnabled
import kotlin.math.max
import kotlin.math.roundToInt

private val HOLE_PAD = 6.dp
private val HOLE_EDGE = 4.dp
private val HOLE_CORNER = 16.dp
private val CARD_CORNER = 22.dp
private val CARD_MARGIN = 10.dp
private val CARD_WIDTH = 380.dp
private val ARROW_WIDTH = 24.dp
private val ARROW_LENGTH = 12.dp
private val CARD_START = 16.dp
private val CARD_END = 12.dp
private val CARD_TOP = 14.dp
private val CARD_BOTTOM = 8.dp
private val WORDS_END = 4.dp
private val BUTTONS_TOP = 8.dp
private val ICON_SIZE = 44.dp
private val ICON_GAP = 12.dp

/** From this text size on, the icon goes and the words get the whole width of the card. */
private const val LARGE_TEXT = 1.5f

/** The dim drawn over everything but the lit button. */
internal val COACH_DIM = Color(0xB812142A)

/**
 * What a tour draws, in a window of its own over the whole screen: a dialog's own window is only as big as the dialog, so a
 * dim drawn in it left a grey block in the middle of a bright card. With nothing [lit] (the next button is being scrolled
 * to) there is the dim alone, never a card.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun CoachOverlay(
    lit: Lit?,
    count: Int,
    tone: CoachTone,
    onNext: () -> Unit,
    onEnd: () -> Unit,
    onPress: (MotionEvent) -> Unit,
    onTap: () -> Unit
) {
    val colours = if (tone == CoachTone.NewFeature) ScanProTheme.colors.guideNew else ScanProTheme.colors.guide
    val context = LocalContext.current
    val motion = LocalMotionEnabled.current ?: remember { readMotionEnabled(context) }
    Dialog(
        onDismissRequest = onEnd,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)
    ) {
        val view = LocalView.current
        val window = (view.parent as? DialogWindowProvider)?.window
        SideEffect { window?.coverScreen() }
        val fade = remember { Animatable(if (motion) 0f else 1f) }
        LaunchedEffect(Unit) { fade.animateTo(1f, tween(if (motion) 180 else 0)) }
        // Pressed: the tour steps aside at once, so the button is seen reacting (and a page can be held and dragged).
        var pressed by remember { mutableStateOf(false) }
        // Where this window starts on the screen: the targets are measured on the screen.
        var origin by remember { mutableStateOf<IntArray?>(null) }
        Box(
            Modifier.fillMaxSize().testTag("coach-overlay")
                .onGloballyPositioned {
                    val at = IntArray(2).also(view::getLocationOnScreen)
                    if (origin?.contentEquals(at) != true) origin = at
                }
                .graphicsLayer { alpha = if (pressed) 0f else fade.value }
        ) {
            val from = origin
            val density = LocalDensity.current
            val hole = if (lit == null || from == null) null else with(density) {
                val pad = HOLE_PAD.toPx()
                // A row as wide as the screen: its hole stops short of the edges, so the ring shows on every side.
                val edge = HOLE_EDGE.toPx()
                val screen = view.resources.displayMetrics
                Rect(
                    max(edge, lit.rect.left - pad), max(edge, lit.rect.top - pad),
                    minOf(screen.widthPixels - edge, lit.rect.right + pad), minOf(screen.heightPixels - edge, lit.rect.bottom + pad)
                ).translate(-from[0].toFloat(), -from[1].toFloat())
            }
            Canvas(
                Modifier.fillMaxSize().testTag("coach-dim")
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .pointerInput(Unit) { detectTapGestures { onEnd() } }
            ) {
                drawRect(COACH_DIM)
                if (hole != null) drawRoundRect(Color.Black, hole.topLeft, hole.size, CornerRadius(HOLE_CORNER.toPx()), blendMode = BlendMode.Clear)
            }
            val step = lit?.step
            if (hole != null && step != null) {
                CoachRing(hole, colours.ring, motion)
                val name = step.targetName ?: step.title
                Box(
                    Modifier.place(hole).testTag("coach-hole")
                        .semantics {
                            contentDescription = name
                            role = Role.Button
                            onClick { onTap(); true }
                            traversalIndex = 1f
                        }
                        .pointerInteropFilter { event ->
                            // The hole is the button and a rim round it; the button's own window gets the whole gesture.
                            val inTarget = MotionEvent.obtain(event).apply { offsetLocation(hole.left + from!![0] - lit.rect.left, hole.top + from[1] - lit.rect.top) }
                            if (event.actionMasked == MotionEvent.ACTION_DOWN) pressed = true
                            onPress(inTarget)
                            inTarget.recycle()
                            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) onEnd()
                            true
                        }
                )
                CoachPlacement(hole, colours) { CoachCard(step, lit.index, count, colours, onNext, onEnd) }
            }
        }
    }
}

/** The soft ring that breathes out from the lit button; a still ring with animations off. */
@Composable
private fun CoachRing(hole: Rect, colour: Color, motion: Boolean) {
    val beat: () -> Float = if (motion) {
        val transition = rememberInfiniteTransition(label = "coachRing")
        val value = transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1_700, easing = LinearOutSlowInEasing), RepeatMode.Restart), label = "coachRing")
        ({ value.value })
    } else ({ 0f })
    Canvas(Modifier.fillMaxSize()) {
        val stroke = 3.dp.toPx()
        fun ring(grow: Float, alpha: Float) {
            val out = stroke / 2 + grow
            drawRoundRect(
                colour.copy(alpha = alpha), hole.topLeft - androidx.compose.ui.geometry.Offset(out, out),
                Size(hole.width + 2 * out, hole.height + 2 * out), CornerRadius(HOLE_CORNER.toPx() + out), style = Stroke(stroke)
            )
        }
        ring(0f, 1f)
        val b = beat()
        if (b > 0f) ring(b * 14.dp.toPx(), 0.7f * (1f - b))
    }
}

/**
 * How much height a step's card needs on its side of the button, in pixels: its words at this text size, its buttons, the
 * arrow and the margins. Asked before a card is shown, so one whose words would be cut is never drawn.
 */
@Composable
internal fun rememberCoachCardHeight(): (CoachStep) -> Float {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val title = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold)
    val body = MaterialTheme.typography.bodyMedium
    val button = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
    val screen = LocalResources.current.displayMetrics.widthPixels
    val next = stringResource(R.string.coach_next)
    return { step ->
        with(density) {
            val card = minOf(screen - 2 * CARD_MARGIN.roundToPx(), CARD_WIDTH.roundToPx())
            val icon = if (fontScale >= LARGE_TEXT) 0.dp else ICON_SIZE + ICON_GAP
            val width = Constraints(maxWidth = max(1, card - (CARD_START + CARD_END + WORDS_END + icon).roundToPx()))
            val words = measurer.measure(step.title, title, constraints = width).size.height + measurer.measure(step.body, body, constraints = width).size.height + 2.dp.toPx()
            val buttons = max(48.dp.toPx(), measurer.measure(next, button).size.height + 16.dp.toPx())
            max(words, if (fontScale >= LARGE_TEXT) 0f else ICON_SIZE.toPx()) + buttons +
                (CARD_TOP + CARD_BOTTOM + BUTTONS_TOP + ARROW_LENGTH + CARD_MARGIN + HOLE_PAD).toPx() + 4.dp.toPx()
        }
    }
}

/** What the card says: an icon, a title, one sentence, the dots, Skip and Next (or Got it). */
@Composable
private fun CoachCard(step: CoachStep, index: Int, count: Int, colours: GuideColors, onNext: () -> Unit, onSkip: () -> Unit) {
    val last = index >= count - 1
    val focus = remember { FocusRequester() }
    // TalkBack's focus moves to the words of each card as it comes, so nothing on the screen is silent.
    LaunchedEffect(index) { runCatching { focus.requestFocus() } }
    val stepOf = stringResource(R.string.coach_step_of, index + 1, count)
    val large = LocalDensity.current.fontScale >= LARGE_TEXT
    Column(Modifier.padding(start = CARD_START, end = CARD_END, top = CARD_TOP, bottom = CARD_BOTTOM)) {
        Row(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(end = WORDS_END)
                .focusRequester(focus).focusable()
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite; if (count > 1) stateDescription = stepOf }
                .testTag("coach-words")
        ) {
            // At a large text size the words get the whole width.
            if (!large) {
                Box(Modifier.size(ICON_SIZE).clip(RoundedCornerShape(14.dp)).background(colours.tile), contentAlignment = Alignment.Center) {
                    Icon(step.icon, contentDescription = null, tint = colours.title, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(ICON_GAP))
            }
            Column(Modifier.weight(1f)) {
                Text(step.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = colours.title)
                Spacer(Modifier.size(2.dp))
                Text(step.body, style = MaterialTheme.typography.bodyMedium, color = colours.body)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = BUTTONS_TOP), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (count > 1) repeat(count) { dot ->
                    val on = dot == index
                    Box(
                        Modifier.size(width = if (on) 22.dp else 8.dp, height = 8.dp).clip(CircleShape)
                            .background(if (on) MaterialTheme.colorScheme.primary else colours.body.copy(alpha = 0.35f))
                    )
                }
            }
            if (!last) TextButton(onClick = onSkip, modifier = Modifier.heightIn(min = 48.dp).testTag("coach-skip")) {
                Text(stringResource(R.string.coach_skip), color = colours.body, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            Button(onClick = onNext, modifier = Modifier.heightIn(min = 48.dp).testTag("coach-next")) {
                Text(stringResource(if (last) R.string.coach_got_it else R.string.coach_next), fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

private fun Modifier.place(rect: Rect): Modifier = this.layout { measurable, _ ->
    val placed = measurable.measure(Constraints.fixed(max(0, rect.width.roundToInt()), max(0, rect.height.roundToInt())))
    layout(placed.width, placed.height) { placed.place(rect.left.roundToInt(), rect.top.roundToInt()) }
}

/** Which side of its button a card is on. */
internal enum class CoachSide { Below, Above, Right, Left }

/**
 * The side a card of [cardHeight] (and [sideHeight] when it stands beside) goes: below or above the button, whichever has
 * the room, below first. On a wide screen it stands beside a button that leaves it [sideWidth]. When it fits nowhere, the
 * roomier of above and below, where its words scroll.
 */
internal fun coachSide(
    wide: Boolean, spaceBelow: Int, spaceAbove: Int, spaceRight: Int, spaceLeft: Int, spaceBeside: Int,
    cardHeight: Int, sideWidth: Int, sideHeight: Int
): CoachSide {
    val beside = if (!wide || sideHeight > spaceBeside) null else when {
        spaceRight >= sideWidth && spaceRight >= spaceLeft -> CoachSide.Right
        spaceLeft >= sideWidth -> CoachSide.Left
        else -> null
    }
    return when {
        beside != null -> beside
        cardHeight <= spaceBelow -> CoachSide.Below
        cardHeight <= spaceAbove -> CoachSide.Above
        spaceBelow >= spaceAbove -> CoachSide.Below
        else -> CoachSide.Above
    }
}

/** Puts the card and its arrow beside [hole]: the arrow's tip on the button's side, the card inside the safe part of the screen. */
@Composable
private fun CoachPlacement(hole: Rect, colours: GuideColors, content: @Composable () -> Unit) {
    var side by remember { mutableStateOf(CoachSide.Below) }
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    val background = Brush.verticalGradient(0f to colours.top, 0.8f to colours.bottom)
    Layout(
        modifier = Modifier.fillMaxSize().semantics { isTraversalGroup = true; traversalIndex = -1f },
        content = {
            val title = stringResource(R.string.coach_pane)
            Box(
                Modifier.testTag("coach-bubble").semantics { paneTitle = title }
                    .shadow(12.dp, RoundedCornerShape(CARD_CORNER))
                    .background(background, RoundedCornerShape(CARD_CORNER))
                    // A tap on the card itself does nothing: only a tap outside it ends the tour.
                    .pointerInput(Unit) { detectTapGestures { } }
            ) { content() }
            Canvas(Modifier.testTag("coach-arrow")) {
                val w = size.width
                val h = size.height
                val p = Path()
                when (side) {
                    CoachSide.Below -> { p.moveTo(0f, h); p.lineTo(w / 2, 0f); p.lineTo(w, h) }
                    CoachSide.Above -> { p.moveTo(0f, 0f); p.lineTo(w / 2, h); p.lineTo(w, 0f) }
                    CoachSide.Right -> { p.moveTo(w, 0f); p.lineTo(0f, h / 2); p.lineTo(w, h) }
                    CoachSide.Left -> { p.moveTo(0f, 0f); p.lineTo(w, h / 2); p.lineTo(0f, h) }
                }
                p.close()
                drawPath(p, when (side) { CoachSide.Below -> colours.top; CoachSide.Above -> colours.bottom; else -> colours.top })
            }
        }
    ) { measurables, constraints ->
        fun Dp.px() = roundToPx()
        val left = insets.calculateLeftPadding(direction).px() + CARD_MARGIN.px()
        val right = constraints.maxWidth - insets.calculateRightPadding(direction).px() - CARD_MARGIN.px()
        val top = insets.calculateTopPadding().px() + CARD_MARGIN.px()
        val bottom = constraints.maxHeight - insets.calculateBottomPadding().px() - CARD_MARGIN.px()
        val long = ARROW_LENGTH.px()
        // The arrow sinks a pixel into the card, so no line shows between them.
        val reach = long - 1
        val holeTop = hole.top.roundToInt()
        val holeBottom = hole.bottom.roundToInt()
        val holeLeft = hole.left.roundToInt()
        val holeRight = hole.right.roundToInt()
        val below = max(0, bottom - holeBottom - reach)
        val above = max(0, holeTop - reach - top)
        val toRight = max(0, right - holeRight - reach)
        val toLeft = max(0, holeLeft - reach - left)
        val width = minOf(right - left, CARD_WIDTH.px()).coerceAtLeast(0)
        val sideWidth = minOf(max(toRight, toLeft), CARD_WIDTH.px())
        val chosen = coachSide(
            wide = constraints.maxWidth > constraints.maxHeight, spaceBelow = below, spaceAbove = above, spaceRight = toRight, spaceLeft = toLeft,
            spaceBeside = bottom - top, cardHeight = measurables[0].maxIntrinsicHeight(width), sideWidth = 260.dp.px(),
            sideHeight = measurables[0].maxIntrinsicHeight(sideWidth)
        )
        side = chosen
        val upright = chosen == CoachSide.Below || chosen == CoachSide.Above
        val cardWidth = if (upright) width else sideWidth
        val room = when (chosen) { CoachSide.Below -> below; CoachSide.Above -> above; else -> bottom - top }
        val card = measurables[0].measure(Constraints(minWidth = cardWidth, maxWidth = cardWidth, maxHeight = room))
        val arrow = measurables[1].measure(
            if (upright) Constraints.fixed(ARROW_WIDTH.px(), long) else Constraints.fixed(long, ARROW_WIDTH.px())
        )
        // The arrow stays off the card's round corners, and points at the middle of the button as far as that allows.
        val keep = 14.dp.px()
        fun along(centre: Float, size: Int, start: Int, length: Int): Int =
            (centre - size / 2f).roundToInt().coerceIn(start + keep, max(start + keep, start + length - keep - size))
        val x: Int
        val y: Int
        val arrowX: Int
        val arrowY: Int
        if (upright) {
            x = (hole.center.x - cardWidth / 2f).roundToInt().coerceIn(left, max(left, right - cardWidth))
            y = if (chosen == CoachSide.Below) holeBottom + reach else holeTop - reach - card.height
            arrowX = along(hole.center.x, arrow.width, x, cardWidth)
            arrowY = if (chosen == CoachSide.Below) holeBottom else holeTop - long
        } else {
            x = if (chosen == CoachSide.Right) holeRight + reach else holeLeft - reach - cardWidth
            y = (hole.center.y - card.height / 2f).roundToInt().coerceIn(top, max(top, bottom - card.height))
            arrowX = if (chosen == CoachSide.Right) holeRight else holeLeft - long
            arrowY = along(hole.center.y, arrow.height, y, card.height)
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            card.place(x, y)
            arrow.place(arrowX, arrowY)
        }
    }
}
