package com.example.scanpro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.PhoneScanArt
import android.app.Activity

/**
 * Shown once on first launch (U1 in UX_PLAN.md, camera first): one page, a large picture over a bold headline and a
 * line with its key word in bold, then "Scan your first page", which opens the camera, and "Not now", which opens
 * Home. Nothing is asked for here: the camera asks for its permission itself (with its own explanation panel), and
 * notifications are asked for once after the first scan is saved, when the reason is clear.
 */
@Composable
fun WelcomeScreen(onGetStarted: () -> Unit, onScanFirst: () -> Unit = onGetStarted) {
    val background = MaterialTheme.colorScheme.background
    // The picture sits under the status bar on a dark desk: light status-bar icons while the welcome is up.
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val before = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = false
        onDispose { if (before != null) controller.isAppearanceLightStatusBars = before }
    }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(background)
            // Taps on empty parts of the welcome must not reach the app drawn underneath it.
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        val artHeight = maxHeight * (if (maxHeight < 620.dp) 0.38f else 0.5f)
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(artHeight)) {
                PhoneScanArt(Modifier.fillMaxSize(), dark = background.luminance() < 0.5f)
                // The picture fades into the page below it.
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(56.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, background)))
                )
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 28.dp)
            ) {
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.intro_welcome_scan_title),
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() }
                )
                Spacer(Modifier.height(14.dp))
                val keyword = stringResource(R.string.intro_welcome_scan_keyword)
                val body = stringResource(R.string.intro_welcome_scan_body, keyword)
                val onSurface = MaterialTheme.colorScheme.onSurface
                Text(
                    buildAnnotatedString {
                        append(body)
                        val at = body.indexOf(keyword)
                        if (at >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = onSurface), at, at + keyword.length)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Button(
                    onClick = onScanFirst,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                ) {
                    Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        stringResource(R.string.welcome_scan_first),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                TextButton(onClick = onGetStarted, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.ui_permissions_not_now), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
