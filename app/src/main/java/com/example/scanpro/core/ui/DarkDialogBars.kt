package com.example.scanpro.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

/**
 * Light clock, battery and navigation icons for a full-screen dialog that is always dark. A Dialog has its own window that
 * ignores the app's bar style, so in the light theme the icons came out dark on dark. Call it first inside the Dialog.
 */
@Composable
fun DarkDialogBars() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
    }
}
