package com.example.scanpro.core.ui

import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import org.robolectric.shadows.ShadowDialog

/**
 * The system Back as a phone delivers it: to the window on top. A tool's page is a dialog window with a dispatcher of its
 * own, so pressing Back on the activity alone would skip it. Call on the main thread.
 */
internal fun pressSystemBack(activity: ComponentActivity?) {
    val dialog = ShadowDialog.getShownDialogs().lastOrNull { it.isShowing }
    when {
        dialog is ComponentDialog -> dialog.onBackPressedDispatcher.onBackPressed()
        dialog != null -> @Suppress("DEPRECATION") dialog.onBackPressed()
        else -> requireNotNull(activity) { "no window to press Back on" }.onBackPressedDispatcher.onBackPressed()
    }
}
