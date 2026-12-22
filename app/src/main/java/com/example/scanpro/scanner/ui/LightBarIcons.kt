package com.example.scanpro.scanner.ui

import android.view.Window
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.scanpro.core.util.findActivity

/**
 * Light clock, battery and navigation icons while a dark screen of the scanner is shown. The camera is dark whatever the
 * app's theme, but the bars follow the theme, so in the light theme the clock was black on black. When the screen goes
 * (closed, or replaced by the review, which has the theme's own background) the bars get the theme's icons back. The
 * theme's answer is worked out rather than remembered, so a theme that changed meanwhile is not undone.
 */
@Composable
internal fun LightBarIcons() {
    val view = LocalView.current
    val lightTheme = MaterialTheme.colorScheme.background.luminance() > 0.5f
    DisposableEffect(view, lightTheme) {
        val window = view.context.findActivity()?.window
        window?.setDarkBarIcons(false)
        onDispose { window?.setDarkBarIcons(lightTheme) }
    }
}

private fun Window.setDarkBarIcons(dark: Boolean) {
    WindowCompat.getInsetsController(this, decorView).run {
        isAppearanceLightStatusBars = dark
        isAppearanceLightNavigationBars = dark
    }
}
