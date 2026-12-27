package com.example.scanpro.feature.tools.image

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/** The smallest frame: a thin strip of a picture still leaves room for a button on it. */
private val FRAME_MIN_WIDTH = 160.dp
private val FRAME_MIN_HEIGHT = 112.dp

/** The largest size with the shape of a [width] x [height] picture inside [maxWidth] x [maxHeight], never under the smallest frame. */
internal fun pictureFrameSize(width: Int, height: Int, maxWidth: Dp, maxHeight: Dp): DpSize {
    val scale = minOf(maxWidth.value / width, maxHeight.value / height)
    return DpSize(
        (width * scale).dp.coerceAtLeast(FRAME_MIN_WIDTH).coerceAtMost(maxWidth),
        (height * scale).dp.coerceAtLeast(FRAME_MIN_HEIGHT).coerceAtMost(maxHeight)
    )
}

/**
 * A picture's place on a tool page, in the picture's own shape (owner's report, 2026-12-27: a frame of a fixed height left
 * wide chequered bands above and below a photo). [shape] gives that shape; null, while it loads, keeps the full
 * [maxHeight]. The chequerboard only stands behind a picture that really has see-through parts ([seeThrough]).
 */
@Composable
internal fun PictureFrame(shape: Bitmap?, maxHeight: Dp, seeThrough: Boolean, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val size = if (shape == null) DpSize(maxWidth, maxHeight) else pictureFrameSize(shape.width, shape.height, maxWidth, maxHeight)
        val corner = RoundedCornerShape(16.dp)
        Box(
            Modifier
                .requiredSize(size)
                .clip(corner)
                .then(if (seeThrough) Modifier.chequerboard() else Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, corner)
                .then(modifier),
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}
