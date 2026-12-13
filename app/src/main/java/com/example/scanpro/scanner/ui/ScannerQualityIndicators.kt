package com.example.scanpro.scanner.ui

import com.example.scanpro.core.designsystem.MotionTokens

import com.example.scanpro.scanner.DocumentDetection
import com.example.scanpro.scanner.PageQuality
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import androidx.compose.animation.core.tween

/**
 * Live, compact scan-quality feedback. Indicators enter with a gentle spring and crossfade their
 * success/warning state, so changing camera conditions feel responsive rather than abruptly flipping.
 */
@Composable
internal fun ScannerQualityIndicators(detection: DocumentDetection, modifier: Modifier = Modifier) {
    if (!detection.isConvincingPage) return
    val sharp = !detection.isBlurry
    val glareFree = !PageQuality.isGlare(detection.glareShare)
    val level = !detection.isSkewed
    val sharpLabel = stringResource(if (sharp) R.string.scan_check_sharp else R.string.scan_check_blur)
    val glareLabel = stringResource(if (glareFree) R.string.scan_check_clear else R.string.scan_check_glare)
    val levelLabel = stringResource(if (level) R.string.scan_check_level else R.string.scan_check_tilt)
    val description = stringResource(R.string.scan_check_summary, sharpLabel, glareLabel, levelLabel)
    // Only what needs attention is shown (owner, 2026-12-14): with "Sharp, No glare, Aligned" all passing the row took room
    // from the viewfinder for nothing, and the "Ready" line already says the page is good.
    if (sharp && glareFree && level) return
    Row(
        modifier = modifier
            .animateContentSize(spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium))
            .semantics(mergeDescendants = true) { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!sharp) QualityIndicator(sharpLabel, false)
        if (!glareFree) QualityIndicator(glareLabel, false)
        if (!level) QualityIndicator(levelLabel, false)
    }
}

@Composable
private fun QualityIndicator(label: String, passed: Boolean) {
    val tint by animateColorAsState(
        targetValue = if (passed) Color(0xFF9BF2CE) else Color(0xFFFFCF80),
        animationSpec = tween(MotionTokens.MEDIUM_MS),
        label = "qualityTint"
    )
    Row(
        modifier = Modifier.animateContentSize(spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedContent(
            targetState = passed,
            transitionSpec = {
                (fadeIn(tween(MotionTokens.SMALL_MS)) +
                    scaleIn(initialScale = 0.65f, animationSpec = spring(
                        dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium
                    ))) togetherWith
                    (fadeOut(tween(90)) +
                        scaleOut(targetScale = 0.7f, animationSpec = tween(90)))
            },
            label = "qualityStatus"
        ) { good ->
            Icon(
                imageVector = if (good) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
        }
        Spacer(Modifier.width(4.dp))
        Text(
            label,
            color = tint,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            modifier = Modifier.graphicsLayer { alpha = 0.96f }
        )
    }
}
