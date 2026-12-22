package com.example.scanpro.core.ui

import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.scanpro.data.FirstRunHints
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * One stop of a tour: the button it lights ([targetKey], marked with [coachTarget]), a [title] of a few words that says
 * what you get, and one short [body] sentence.
 */
class CoachStep(
    val targetKey: String,
    val title: String,
    val body: String,
    val icon: ImageVector,
    /** What TalkBack calls the lit button; the title when null. */
    val targetName: String? = null,
    /** A second button that does the same, lit when the first has no room (a big cell on a small screen with large text). */
    val otherKey: String? = null,
    /** Brings the target into being first: opens the fold it is in, or scrolls a lazy list to it. */
    val reveal: (suspend () -> Unit)? = null
)

/** Which of the two card colours a tour uses: lavender for a tool, peach for something new in the app. */
enum class CoachTone { Tool, NewFeature }

/** A composable that a tour can light: where it is, and how to scroll it into view. */
internal class CoachTarget(val view: View, val requester: BringIntoViewRequester) {
    var coordinates: LayoutCoordinates? = null

    /** The target's rectangle on the screen, or null when it is not laid out. [Seen.fraction] is how much of it is not cut off. */
    fun measure(): Seen? {
        val at = coordinates?.takeIf { it.isAttached && it.size.width > 0 && it.size.height > 0 } ?: return null
        if (!view.isAttachedToWindow || !view.isShown) return null
        val a = at.localToWindow(Offset.Zero)
        val b = at.localToWindow(Offset(at.size.width.toFloat(), at.size.height.toFloat()))
        val full = Rect(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y))
        if (full.width < 1f || full.height < 1f) return null
        val cut = at.boundsInWindow()
        val window = windowOnScreen(view)
        return Seen(
            full.translate(window).rounded(),
            (max(0f, cut.width) * max(0f, cut.height)) / (full.width * full.height)
        )
    }

    data class Seen(val rect: Rect, val fraction: Float)
}

private fun Rect.rounded() = Rect(left.roundToInt().toFloat(), top.roundToInt().toFloat(), right.roundToInt().toFloat(), bottom.roundToInt().toFloat())

/** Where the window of [view] starts on the screen (a dialog's window does not start at its corner). */
internal fun windowOnScreen(view: View): Offset {
    val screen = IntArray(2).also(view::getLocationOnScreen)
    val window = IntArray(2).also(view::getLocationInWindow)
    return Offset((screen[0] - window[0]).toFloat(), (screen[1] - window[1]).toFloat())
}

/** The buttons tours can light, and the one tour that may run. One for the whole app ([CoachHost]), so there are never two tours at once. */
@Stable
class CoachMarksState {
    internal val targets = mutableStateMapOf<String, CoachTarget>()

    /** The tour that has the screen, or null. */
    internal var owner by mutableStateOf<Any?>(null)

    /** Whether a tour has the screen now. */
    val running: Boolean get() = owner != null
}

@Composable
fun rememberCoachMarksState(): CoachMarksState = remember { CoachMarksState() }

/** The app's [CoachMarksState]. Null outside [CoachHost]: then [coachTarget] does nothing and no tour ever starts. */
val LocalCoachMarks = compositionLocalOf<CoachMarksState?> { null }

/** Lets the tours inside [content] run. Put once, round the whole app. */
@Composable
fun CoachHost(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalCoachMarks provides rememberCoachMarksState(), content = content)
}

/** Marks a composable as something a tour step can light: its place is tracked, and it is scrolled into view on demand. */
fun Modifier.coachTarget(key: String): Modifier = composed {
    val state = LocalCoachMarks.current ?: return@composed Modifier
    Modifier.coachTarget(state, key)
}

/** [coachTarget] for a [state] of one's own. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.coachTarget(state: CoachMarksState, key: String): Modifier = composed {
    val view = LocalView.current
    val target = remember(view) { CoachTarget(view, BringIntoViewRequester()) }
    DisposableEffect(state, key, target) {
        state.targets[key] = target
        onDispose { if (state.targets[key] === target) state.targets.remove(key) }
    }
    this.semantics { coachTargetKey = key }.bringIntoViewRequester(target.requester).onGloballyPositioned { target.coordinates = it }
}

/** Which tour key a button carries, so a test can find the real button behind a lit hole. */
internal val CoachTargetKey = SemanticsPropertyKey<String>("CoachTarget", mergePolicy = { parent, _ -> parent })
private var SemanticsPropertyReceiver.coachTargetKey by CoachTargetKey

/** How long a step waits for its target to appear before it is left out. */
internal const val COACH_APPEAR_MS = 700L

/** How much longer it may take when the target is there but still scrolling or unfolding. */
private const val COACH_SETTLE_MS = 1_500L

/** How long the target must stand still before its card shows. */
private const val COACH_STILL_MS = 80L

/** How much of a target must be on the screen. */
internal const val COACH_MIN_VISIBLE = 0.9f

/** Least width of a card that stands beside its target on a wide screen, arrow and margin included, in dp. */
private const val COACH_BESIDE_DP = 284f

/**
 * Whether a card that needs [need] pixels of height fits above, below or, on a wide screen, beside [rect]. The screen is
 * [width] by [height] pixels, of which the system bars take [bars] (top and bottom).
 */
internal fun coachHasRoom(rect: Rect, width: Float, height: Float, density: Float, need: Float, bars: Pair<Float, Float> = 0f to 0f): Boolean =
    rect.top - bars.first >= need || height - bars.second - rect.bottom >= need ||
        (width > height && maxOf(rect.left, width - rect.right) >= COACH_BESIDE_DP * density && need <= height - bars.first - bars.second)

/** The system bars and cut-out over [view]'s window: top and bottom, in pixels. */
private fun systemBars(view: View): Pair<Float, Float> {
    val insets = ViewCompat.getRootWindowInsets(view)?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
    return (insets?.top ?: 0).toFloat() to (insets?.bottom ?: 0).toFloat()
}

/**
 * Waits until [step]'s target is laid out, standing still, on the screen (scrolling to it when it is not) and has room for
 * its card, which is [need] pixels high. False when that does not happen in time: the step is then left out.
 */
@OptIn(ExperimentalFoundationApi::class)
private suspend fun CoachMarksState.find(step: CoachStep, need: Float, key: String = step.targetKey): Boolean = coroutineScope {
    val reveal: Job? = step.reveal?.let { launch { it() } }
    var scroll: Job? = null
    var scrolls = 0
    var last: CoachTarget.Seen? = null
    var stillSince = 0L
    val begin = withFrameMillis { it }
    var limit = begin + COACH_APPEAR_MS
    var found = false
    while (!found) {
        val now = withFrameMillis { it }
        val target = targets[key]
        val seen = target?.measure()
        if (seen == null || seen != last) { last = seen; stillSince = now }
        if (seen != null) limit = begin + COACH_APPEAR_MS + COACH_SETTLE_MS
        if (seen != null && now - stillSince >= COACH_STILL_MS && scroll?.isActive != true) {
            val screen = target.view.resources.displayMetrics
            // A button cut by a list's edge is scrolled in whole when it can be; 90 % is enough when it cannot.
            val shown = seen.fraction >= if (scrolls == 0) 0.995f else COACH_MIN_VISIBLE
            if (shown && coachHasRoom(seen.rect, screen.widthPixels.toFloat(), screen.heightPixels.toFloat(), screen.density, need, systemBars(target.view))) {
                found = true
            } else if (scrolls < 4) {
                scrolls++
                stillSince = now
                val margin = 12 * screen.density
                val size = target.coordinates?.size
                // In view but without room for the card: scroll on until there is room below it, or else above it.
                val under = if (shown && scrolls % 2 == 1) need else margin
                val over = if (shown && scrolls % 2 == 0) need else margin
                scroll = launch {
                    if (size == null) target.requester.bringIntoView()
                    else target.requester.bringIntoView(Rect(-margin, -over, size.width + margin, size.height + under))
                }
            }
        }
        if (now >= limit) break
    }
    scroll?.cancel()
    reveal?.cancel()
    found
}

/**
 * A guided tour: dims the whole screen, lights one real button through a hole and puts a card with an arrow beside it.
 * A tap on the lit button does what the button does and ends the tour; so do Back, Skip, the last step's button and a tap
 * anywhere else. [onFinish] is called then.
 *
 * A card is only ever drawn for a target that is really on the screen ([find]); a step whose target is not there is left
 * out. When no step can be shown, [onNothingShown] is called and nothing was drawn. Nothing starts until [ready] is true,
 * this window is the one in front (no dialog, sheet or menu over it) and the keyboard is down. Call it inside the window
 * its targets are in.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CoachMarks(
    state: CoachMarksState,
    steps: List<CoachStep>,
    onFinish: () -> Unit,
    ready: Boolean = true,
    tone: CoachTone = CoachTone.Tool,
    onShown: () -> Unit = {},
    onNothingShown: () -> Unit = {}
) {
    if (steps.isEmpty()) return
    val token = remember { Any() }
    DisposableEffect(state, token) { onDispose { if (state.owner === token) state.owner = null } }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var started by rememberSaveable { mutableStateOf(false) }
    var lit by remember { mutableStateOf<Lit?>(null) }
    var lost by remember { mutableIntStateOf(0) }
    var over by remember { mutableStateOf(false) }
    val finish by rememberUpdatedState(onFinish)
    val shown by rememberUpdatedState(onShown)
    val nothing by rememberUpdatedState(onNothingShown)
    val latestSteps by rememberUpdatedState(steps)

    val cardHeight by rememberUpdatedState(rememberCoachCardHeight())
    val mayStart = ready && windowInFront() && !WindowInsets.isImeVisible
    val free = state.owner == null || state.owner === token
    val go = !over && free && (started || mayStart)
    LaunchedEffect(go, index, lost) {
        // Asked again here: two screens' tours can both be composed while the screen is still free.
        if (!go || lit?.index == index || (state.owner != null && state.owner !== token)) return@LaunchedEffect
        state.owner = token
        try {
            for (i in index..latestSteps.lastIndex) {
                val step = latestSteps[i]
                val key = if (state.find(step, cardHeight(step))) step.targetKey else step.otherKey?.takeIf { state.find(step, cardHeight(step), it) } ?: continue
                val target = state.targets[key] ?: continue
                val rect = target.measure()?.rect ?: continue
                if (!started) { started = true; shown() }
                lit = Lit(i, target, rect)
                index = i
                return@LaunchedEffect
            }
        } finally {
            if (!started && state.owner === token) state.owner = null
        }
        lit = null
        state.owner = null
        over = true
        if (started) finish() else nothing()
    }

    // Follows the button while it is lit: every time its window draws, not only when it is laid out again (a scroll, the
    // keyboard, a turned phone, a larger font). A button that goes away puts the card away with it.
    val now = lit
    DisposableEffect(now?.target) {
        val target = now?.target ?: return@DisposableEffect onDispose { }
        val look = {
            val held = lit
            if (held != null && held.target === target) {
                val seen = target.measure()
                if (seen == null || seen.fraction < COACH_MIN_VISIBLE) { lit = null; lost++ }
                else if (seen.rect != held.rect) lit = held.copy(rect = seen.rect)
            }
        }
        val onDraw = ViewTreeObserver.OnPreDrawListener { look(); true }
        val observer = target.view.viewTreeObserver
        observer.addOnPreDrawListener(onDraw)
        onDispose { (if (observer.isAlive) observer else target.view.viewTreeObserver).removeOnPreDrawListener(onDraw) }
    }

    if (!started || over) return
    val end = { if (!over) { over = true; lit = null; state.owner = null; finish() } }
    CoachOverlay(
        lit = now?.let { it.copy(step = latestSteps.getOrNull(it.index)) },
        count = steps.size,
        tone = tone,
        onNext = {
            if (index >= latestSteps.lastIndex) end() else if (lit?.index == index) index += 1
        },
        onEnd = end,
        onPress = { event -> now?.target?.press(event, now.rect) },
        onTap = { now?.target?.tap(now.rect); end() }
    )
}

/**
 * Whether the window this is in is the one in front: a dialog, sheet or menu over it takes the focus away. Asked of the
 * window itself, so inside a dialog it answers for the dialog.
 */
@Composable
private fun windowInFront(): Boolean {
    val view = LocalView.current
    var focused by remember(view) { mutableStateOf(view.hasWindowFocus()) }
    DisposableEffect(view) {
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { focused = it }
        val observer = view.viewTreeObserver
        observer.addOnWindowFocusChangeListener(listener)
        focused = view.hasWindowFocus()
        onDispose { (if (observer.isAlive) observer else view.viewTreeObserver).removeOnWindowFocusChangeListener(listener) }
    }
    return focused
}

/** The step on show: which one, its button and where the button is on the screen. */
internal data class Lit(val index: Int, val target: CoachTarget, val rect: Rect, val step: CoachStep? = null)

/** Hands a touch at ([MotionEvent.getX], y) measured from the top left of [rect] to the real button's own window. */
private fun CoachTarget.press(event: MotionEvent, rect: Rect) {
    val at = IntArray(2).also(view::getLocationOnScreen)
    val copy = MotionEvent.obtain(event)
    copy.offsetLocation(rect.left - at[0], rect.top - at[1])
    view.dispatchTouchEvent(copy)
    copy.recycle()
}

/** A tap in the middle of the real button, for TalkBack's double tap on the lit button. */
private fun CoachTarget.tap(rect: Rect) {
    val down = SystemClock.uptimeMillis()
    listOf(MotionEvent.ACTION_DOWN to down, MotionEvent.ACTION_UP to down + 40).forEach { (action, time) ->
        val event = MotionEvent.obtain(down, time, action, rect.width / 2, rect.height / 2, 0)
        press(event, rect)
        event.recycle()
    }
}

/** Makes the overlay's window cover the whole screen, bars and cut-out included, with no dimming of its own. */
internal fun android.view.Window.coverScreen() {
    clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    setDimAmount(0f)
    setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
    setWindowAnimations(0)
    if (Build.VERSION.SDK_INT >= 28) {
        attributes = attributes.apply {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }
}

/**
 * The first-visit tour [id] of a screen, shown once ever (Settings > Show introductions again brings it back) and at most
 * one per app session after the first ([FirstRunHints.mayStartTour]). Seen only counts when a card was really shown.
 * [ready] must be false while the screen loads, works, has something open or holds changes that are not saved.
 */
@Composable
fun CoachTour(id: String, steps: List<CoachStep>, ready: Boolean = true, tone: CoachTone = CoachTone.Tool, onEnd: () -> Unit = {}) {
    val state = LocalCoachMarks.current ?: return
    val context = LocalContext.current
    var due by rememberSaveable(id) { mutableStateOf(FirstRunHints.mayStartTour(context, id)) }
    if (!due) return
    CoachMarks(
        state = state,
        steps = steps,
        ready = ready,
        tone = tone,
        onShown = { FirstRunHints.tourStarted(context, id) },
        onFinish = { FirstRunHints.tourSeen(context, id); due = false; onEnd() },
        onNothingShown = { due = false; onEnd() }
    )
}

/** Whether TalkBack (touch exploration) is on. */
fun isTalkBackOn(context: android.content.Context): Boolean =
    (context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager)
        ?.isTouchExplorationEnabled == true
