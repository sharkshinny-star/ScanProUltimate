package com.example.scanpro.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.FilesIntroArt
import com.example.scanpro.core.designsystem.PrivateToolsIntroArt
import com.example.scanpro.core.designsystem.ScanIntroArt
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import kotlinx.coroutines.delay
import com.example.scanpro.core.designsystem.MainButton

/**
 * The first screens a new user sees, before the language picker (owner's request 2026-12-11, bringing back the three
 * pages of the original first run with new pictures): Scan, Files and PDF tools. "Skip" calls [onDone]; the last page ends
 * with "Scan your first page" ([onScanFirst], H22). The language is a small button at the top ([onPickLanguage], H14: the
 * picker is no longer a screen of its own before the camera). Nothing is asked for here.
 */
@Composable
fun IntroPagerScreen(onDone: () -> Unit, onScanFirst: () -> Unit = onDone, languageName: String? = null, onPickLanguage: (() -> Unit)? = null) {
    val background = MaterialTheme.colorScheme.background
    val dark = background.luminance() < 0.5f
    val pager = rememberPagerState { 3 }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == 2
    val motion = rememberMotionEnabled()
    // How far each page's title and line have glided up. Kept here, not in the page, so a page arrives once: a swipe
    // that turned back half-way, or a return to a page already seen, played it again over words in view (F941).
    val arrivals = remember { List(3) { Animatable(if (motion) 0f else 1f) to Animatable(if (motion) 0f else 1f) } }
    BoxWithConstraints(Modifier.fillMaxSize().background(background).pointerInput(Unit) { detectTapGestures { } }) {
        val artHeight = maxHeight * (if (maxHeight < 620.dp) 0.36f else 0.46f)
        Column(Modifier.fillMaxSize()) {
            HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f)) { page ->
                // Pages from the middle, to the right positive. Read only while a layer is drawn, so a swipe does not recompose the page.
                fun offset() = pager.getOffsetDistanceInPages(page).coerceIn(-1f, 1f)
                // The title and then the line glide up when the page first settles (still with animations off).
                val (titleIn, bodyIn) = arrivals[page]
                val settled = pager.currentPage == page
                LaunchedEffect(settled, motion) {
                    if (!motion) {
                        titleIn.snapTo(1f); bodyIn.snapTo(1f)
                    } else if (settled && bodyIn.value < 1f) {
                        launch { titleIn.animateTo(1f, spring(0.8f, 260f)) }
                        delay(110)
                        bodyIn.animateTo(1f, spring(0.85f, 240f))
                    }
                }
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxWidth().requiredHeight(artHeight)
                        // The picture slides a little slower than the text, either way: a light parallax.
                        .graphicsLayer { alpha = 1f - offset().absoluteValue * 0.6f; translationX = -offset() * 16.dp.toPx() }) {
                        when (page) {
                            0 -> ScanIntroArt(dark = dark)
                            1 -> FilesIntroArt(dark = dark)
                            else -> PrivateToolsIntroArt(dark = dark)
                        }
                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(48.dp).background(Brush.verticalGradient(listOf(Color.Transparent, background))))
                    }
                    val (title, bodyId, keyword) = when (page) {
                        0 -> Triple(R.string.intro_welcome_scan_title, R.string.intro_welcome_scan_body, R.string.intro_welcome_scan_keyword)
                        1 -> Triple(R.string.intro_welcome_files_title, R.string.intro_welcome_files_body, R.string.intro_welcome_files_keyword)
                        else -> Triple(R.string.intro_welcome_tools_title, R.string.intro_welcome_tools_body, R.string.intro_welcome_tools_keyword)
                    }
                    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 28.dp).graphicsLayer { alpha = 1f - offset().absoluteValue }) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(title), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() }.graphicsLayer { alpha = titleIn.value.coerceIn(0f, 1f); translationY = (1f - titleIn.value) * 24.dp.toPx() }
                        )
                        Spacer(Modifier.height(12.dp))
                        val key = stringResource(keyword)
                        val body = stringResource(bodyId, key)
                        val onSurface = MaterialTheme.colorScheme.onSurface
                        Text(
                            buildAnnotatedString {
                                append(body)
                                val at = body.indexOf(key)
                                if (at >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = onSurface), at, at + key.length)
                            },
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Normal, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.graphicsLayer { alpha = bodyIn.value.coerceIn(0f, 1f); translationY = (1f - bodyIn.value) * 24.dp.toPx() }
                        )
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(3) { i ->
                        val selected = pager.currentPage == i
                        val w = animateDpAsState(if (selected) 28.dp else 10.dp, label = "dotWidth").value
                        // Inactive dots in the outline colour, at least 3:1 on the page (outlineVariant was about 1.4:1).
                        val colour = animateColorAsState(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, label = "dotColour").value
                        Box(Modifier.width(w).height(10.dp).clip(CircleShape).background(colour))
                    }
                }
                MainButton(
                    onClick = { if (last) onScanFirst() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (last) {
                        Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(stringResource(if (last) R.string.welcome_scan_first else R.string.hint_next), style = MaterialTheme.typography.titleMedium)
                    if (!last) {
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null)
                    }
                }
            }
        }
        if (onPickLanguage != null && languageName != null) {
            TextButton(onClick = onPickLanguage, modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(start = 12.dp, top = 4.dp).heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(languageName, fontWeight = FontWeight.SemiBold)
            }
        }
        if (!last) {
            TextButton(onClick = onDone, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(end = 12.dp, top = 4.dp).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.hint_skip), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
