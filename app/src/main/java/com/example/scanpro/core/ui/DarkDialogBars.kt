package com.example.scanpro.core.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.luminance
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

/**
 * Clock, battery and navigation icons that suit the app's theme, for a full-screen dialog drawn in the theme's own colours.
 * The dialog's window takes them from the phone's light or dark setting on Android 11 and older, not from the app's: with
 * the app dark on a light phone the icons were dark on dark, and light on light the other way round (F800). Call it first
 * inside the Dialog.
 */
@Composable
fun ThemedDialogBars() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val light = MaterialTheme.colorScheme.background.luminance() > 0.5f
    SideEffect {
        WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}
