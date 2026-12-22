package com.example.scanpro.navigation

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation.NavHostController
import kotlinx.coroutines.launch

/** In a tab's saved state: how many times it was opened by a tap from another tab. Each new number is a fresh visit. */
internal const val TAB_VISIT_KEY = "tab_visit"

/**
 * What a tap on a bottom tab (or the side rail, or the widget's Tools and Files) does. From another tab the tab opens
 * fresh, on its own first screen: Tools at the top of its PDF list, Files at its first folder level, Home at the top,
 * Settings on its main list. On the tab already open it scrolls to the top, and a second tap resets it.
 *
 * Everything else keeps the place, because it does not come through here: closing a tool or a document, Back, a turn of
 * the screen, the background and the system ending the app ([navigateToTopLevel] and the saved state).
 *
 * Tools comes back with its view model and its open tool, so a job goes on and unfinished work is still there; only its
 * list is new ([TAB_VISIT_KEY]). Files is a new entry: its folder, search and filters live in view models of its own,
 * and its jobs run outside them.
 */
fun NavHostController.openTab(route: String, taps: TabTaps? = null) {
    if (currentDestination?.route == route) {
        taps?.tappedAgain()
        return
    }
    if (route == ScanProDestinations.FILES) clearBackStack(route)
    navigateToTopLevel(route)
    // The tab's saved stack came back with what stood on it (a viewer): the tap asked for the tab itself.
    if (currentDestination?.route != route) popBackStack(route, inclusive = false)
    // Leaving Search for Files saved the Files under it just now: dropped too, or it would come back at the next return.
    if (route == ScanProDestinations.FILES) clearBackStack(route)
    currentBackStackEntry?.takeIf { it.destination.route == route }?.savedStateHandle?.let { state ->
        state[TAB_VISIT_KEY] = (state.get<Int>(TAB_VISIT_KEY) ?: 0) + 1
        // The way back of an earlier hand-over ended when the user went to another tab.
        if (route == ScanProDestinations.TOOLS) state[ScanProDestinations.TOOLS_ORIGIN_KEY] = null
    }
}

/** [content] with new saved state (scroll, search, open rows) at each new [visit], and the same state within one. */
@Composable
internal fun FreshEachVisit(visit: Int, content: @Composable () -> Unit) {
    val holder = rememberSaveableStateHolder()
    holder.SaveableStateProvider(visit) { content() }
    DisposableEffect(visit) {
        holder.removeState(visit - 1)
        onDispose { }
    }
}

/** What the screen on show does when its own tab is tapped: the innermost that has something to do takes the tap. */
class TabTaps {
    private val handlers = ArrayList<() -> Boolean>()
    internal fun add(handler: () -> Boolean) { handlers += handler }
    internal fun remove(handler: () -> Boolean) { handlers -= handler }
    fun tappedAgain(): Boolean = handlers.toList().asReversed().any { it() }
}

val LocalTabTaps = staticCompositionLocalOf { TabTaps() }

/** [onTap] runs when the tab that is open is tapped again; it returns whether it did anything (else the next one is asked). */
@Composable
fun OnTabTappedAgain(onTap: () -> Boolean) {
    val taps = LocalTabTaps.current
    val current by rememberUpdatedState(onTap)
    DisposableEffect(taps) {
        val handler = { current() }
        taps.add(handler)
        onDispose { taps.remove(handler) }
    }
}

/** A list in a tab goes to its top when the tab is tapped again; already there, the tap is the next handler's. */
@Composable
fun TopOnTabTap(state: LazyListState) {
    val scope = rememberCoroutineScope()
    OnTabTappedAgain { state.canScrollBackward.also { if (it) scope.launch { state.animateScrollToItem(0) } } }
}

@Composable
fun TopOnTabTap(state: LazyGridState) {
    val scope = rememberCoroutineScope()
    OnTabTappedAgain { state.canScrollBackward.also { if (it) scope.launch { state.animateScrollToItem(0) } } }
}
