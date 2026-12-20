package com.example.scanpro.core.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/** The app's one vibration language: the same action feels the same on every screen. */
enum class AppHapticEvent { Select, ToggleOn, ToggleOff, Confirm, Delete, Reject, Drag }

/**
 * Maps an event to the platform constant for [sdk]: the newer, more specific constants where the API level has them,
 * a constant every level has otherwise. Pure, so it is unit-tested without a device.
 */
fun hapticConstant(event: AppHapticEvent, sdk: Int): Int = when (event) {
    AppHapticEvent.Select -> if (sdk >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
    AppHapticEvent.ToggleOn -> if (sdk >= 34) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.CONTEXT_CLICK
    AppHapticEvent.ToggleOff -> if (sdk >= 34) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.CLOCK_TICK
    AppHapticEvent.Confirm -> if (sdk >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP
    AppHapticEvent.Delete -> HapticFeedbackConstants.LONG_PRESS
    AppHapticEvent.Reject -> if (sdk >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
    AppHapticEvent.Drag -> if (sdk >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK
}

/**
 * Named haptic events. Uses the view's `performHapticFeedback`, which already honours the system "touch feedback"
 * setting, and does nothing when no view is attached (unit tests).
 */
@Immutable
class AppHaptics internal constructor(private val view: View?, private val listener: ((AppHapticEvent) -> Unit)? = null) {
    private fun perform(event: AppHapticEvent) {
        listener?.invoke(event)
        val v = view ?: return
        if (!v.isAttachedToWindow) return
        v.performHapticFeedback(hapticConstant(event, Build.VERSION.SDK_INT))
    }

    /** A choice was picked (a filter, a step, a snap point). */
    fun select() = perform(AppHapticEvent.Select)

    /** A switch or tick-box changed to [on]. */
    fun toggle(on: Boolean = true) = perform(if (on) AppHapticEvent.ToggleOn else AppHapticEvent.ToggleOff)

    /** Something was saved or finished. */
    fun confirm() = perform(AppHapticEvent.Confirm)

    /** Something was deleted or moved to the bin. */
    fun delete() = perform(AppHapticEvent.Delete)

    /** An error, a limit or a refused action. */
    fun reject() = perform(AppHapticEvent.Reject)

    /** One tick while reordering or dragging across items. */
    fun drag() = perform(AppHapticEvent.Drag)
}

/** Told of every haptic event, before the view is asked to vibrate. Null in the app; tests provide one to see which events fire. */
val LocalAppHapticsListener = androidx.compose.runtime.staticCompositionLocalOf<((AppHapticEvent) -> Unit)?> { null }

@Composable
fun rememberAppHaptics(): AppHaptics {
    val view = LocalView.current
    val listener = LocalAppHapticsListener.current
    return remember(view, listener) { AppHaptics(view, listener) }
}
